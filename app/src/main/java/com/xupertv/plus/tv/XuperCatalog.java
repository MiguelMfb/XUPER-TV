package com.xupertv.plus.tv;
import org.json.*;
import java.util.*;
import java.io.*;

/** Translates the XUPER portal into the existing native Nook catalog model. */
final class XuperCatalog {
    final XuperPortal portal;
    final Map<String,JSONObject> trees=new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String,String> categoryColumnCodes=new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String,String> episodeParents=new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String,String> aliases=new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String,Set<String>> seasonGroups=new java.util.concurrent.ConcurrentHashMap<>();
    final File aliasFile;
    final File seasonGroupFile;
    volatile boolean liveComplete;

    private static final long SEARCH_TTL_MS = 180_000L;
    private static final class SearchCacheEntry {
        final long at;
        final JSONObject value;
        SearchCacheEntry(long at, JSONObject value) { this.at = at; this.value = value; }
    }
    private final Map<String, SearchCacheEntry> searchCache = new LinkedHashMap<String, SearchCacheEntry>(24, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, SearchCacheEntry> eldest) { return size() > 24; }
    };

    interface PageSink {void accept(JSONArray rows)throws Exception;}
    XuperCatalog(XuperPortal portal,File directory){
        this.portal=portal;
        aliasFile=new File(directory,"xuper-identities.json");
        seasonGroupFile=new File(directory,"xuper-season-groups.json");
        try{JSONObject saved=new JSONObject(read(aliasFile));for(Iterator<String> keys=saved.keys();keys.hasNext();){String key=keys.next();aliases.put(key,saved.getString(key));}}catch(Exception ignored){}
        try{JSONObject saved=new JSONObject(read(seasonGroupFile));for(Iterator<String> keys=saved.keys();keys.hasNext();){String key=keys.next();JSONArray arr=saved.optJSONArray(key);if(arr!=null){Set<String> set=new LinkedHashSet<>();for(int i=0;i<arr.length();i++){String v=arr.optString(i);if(!v.isEmpty())set.add(v);}if(set.size()>1)seasonGroups.put(key,set);}}}catch(Exception ignored){}
    }
    synchronized void saveSeasonGroups(){
        try{
            JSONObject out=new JSONObject();
            for(Map.Entry<String,Set<String>> e:seasonGroups.entrySet()){
                if(e.getValue()!=null&&e.getValue().size()>1)out.put(e.getKey(),new JSONArray(e.getValue()));
            }
            File temp=new File(seasonGroupFile+".tmp");
            try(Writer w=new OutputStreamWriter(new FileOutputStream(temp),"UTF-8")){w.write(out.toString());}
            java.nio.file.Files.move(temp.toPath(),seasonGroupFile.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }catch(Exception ignored){}
    }
    void registerSeasonGroup(String primaryId,Collection<String> memberIds){
        if(primaryId==null||primaryId.isEmpty()||memberIds==null||memberIds.size()<=1)return;
        Set<String> merged=seasonGroups.computeIfAbsent(primaryId,k->java.util.Collections.synchronizedSet(new LinkedHashSet<>()));
        merged.add(primaryId);
        for(String id:memberIds)if(id!=null&&!id.isEmpty())merged.add(id);
        saveSeasonGroups();
    }
    static String read(File file)throws Exception{try(InputStream in=new FileInputStream(file)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>8*1024*1024)throw new IOException("Archivo local demasiado grande");bytes.write(buffer,0,n);}return bytes.toString("UTF-8");}}
    synchronized void saveAliases()throws Exception{File temp=new File(aliasFile+".tmp");try(Writer out=new OutputStreamWriter(new FileOutputStream(temp),"UTF-8")){out.write(new JSONObject(aliases).toString());}java.nio.file.Files.move(temp.toPath(),aliasFile.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
    String remember(String raw)throws Exception{String local=NativeCore.contentId(raw);String prior=aliases.putIfAbsent(local,raw);if(prior!=null&&!prior.equals(raw))throw new IOException("Identidad de catálogo duplicada.");return local;}
    String raw(String local)throws Exception{String raw=aliases.get(local);if(raw==null)throw new IOException("Actualiza el catálogo para recuperar este título.");return raw;}
    static JSONObject object(JSONArray a,int i){return a==null?null:a.optJSONObject(i);}
    static JSONArray array(JSONObject o,String name){JSONArray value=o==null?null:o.optJSONArray(name);return value==null?new JSONArray():value;}

    static boolean isSeriesAsset(JSONObject raw){
        if(raw==null)return false;
        String pt=raw.optString("programType","").trim().toLowerCase(Locale.ROOT);
        if(pt.equals("teleplay")||pt.equals("series")||pt.equals("tv"))return true;
        int vol=raw.optInt("volumnCount",raw.optInt("volumeCount",0));
        return vol>1;
    }

    JSONObject tree(String kind)throws Exception {
        return treeByCode("masnew_"+(kind.equals("movie")?"movies":kind));
    }

    JSONObject treeByCode(String columnCode)throws Exception {
        JSONObject cached=trees.get(columnCode);if(cached!=null)return cached;
        JSONArray combined=new JSONArray();
        Set<String> seenCols=new HashSet<>();
        int maxPages=columnCode.equals("masnew_live")?1:4;
        for(int page=1;page<=maxPages;page++){
            JSONObject resp;
            try{
                resp=portal.call("getNextColumns",new JSONObject().put("columnCode",columnCode).put("pageNum",page).put("pageSize",60).put("version",""));
            }catch(Exception e){
                if(page==1)throw e;
                break;
            }
            JSONArray rows=array(resp,"recommendList");
            if(rows.length()==0)break;
            int added=0;
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null)continue;
                String cid=row.optString("columnId","").trim();
                String code=row.optString("code",row.optString("columnCode","")).trim();
                String dedupKey=!cid.isEmpty()?cid:!code.isEmpty()?code:("p"+page+"_"+i+"_"+row.optString("name"));
                if(seenCols.add(dedupKey)){
                    combined.put(row);
                    added++;
                    if(!cid.isEmpty()&&!code.isEmpty()&&!code.equals(columnCode)){
                        categoryColumnCodes.put(cid,code);
                    }
                }
            }
            if(added==0||rows.length()<60)break;
        }
        JSONObject merged=new JSONObject().put("recommendList",combined);
        trees.put(columnCode,merged);return merged;
    }

    private JSONArray extraRootsFor(String kind){
        JSONArray codes=new JSONArray();
        if(kind.equals("movie")||kind.equals("series")){
            codes.put("masnew_explorar");
            codes.put("masnew_free");
            codes.put("masnew_kids");
            codes.put("masnew_anime");
            codes.put("masnew_featured");
        }
        return codes;
    }

    JSONArray categories(String kind)throws Exception{
        JSONArray out=new JSONArray(),rows=array(tree(kind),"recommendList");Set<String> seen=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String id=row.optString("columnId",Integer.toString(i+1));
            if(id.isEmpty())id=Integer.toString(i+1);
            if(seen.add(id))out.put(new JSONObject().put("category_id",id).put("category_name",row.optString("name").equals("ChannelList")?"Todos":row.optString("name","Catálogo")));
        }
        // Include extra Kids / Anime / Featured categories that contain items matching this kind.
        if(kind.equals("movie")||kind.equals("series")){
            boolean wantSeries=kind.equals("series");
            JSONArray extras=extraRootsFor(kind);
            for(int e=0;e<extras.length();e++){
                String code=extras.optString(e);
                try{
                    JSONArray extraRows=array(treeByCode(code),"recommendList");
                    for(int i=0;i<extraRows.length();i++){
                        JSONObject row=extraRows.getJSONObject(i);
                        JSONArray assets=array(row,"assetList");
                        boolean hasMatch=false;
                        for(int j=0;j<assets.length();j++){
                            if(isSeriesAsset(assets.optJSONObject(j))==wantSeries){hasMatch=true;break;}
                        }
                        if(!hasMatch)continue;
                        String id=row.optString("columnId",code+"_"+(i+1));
                        if(id.isEmpty())id=code+"_"+(i+1);
                        String label=row.optString("name","").trim();
                        if(label.isEmpty())label=code.equals("masnew_anime")?"Anime":code.equals("masnew_kids")?"Infantil y Animación":code.equals("masnew_explorar")?"Explorar":code.equals("masnew_free")?"Gratis":"Destacados";
                        if(seen.add(id))out.put(new JSONObject().put("category_id",id).put("category_name",label));
                    }
                }catch(Exception ignored){}
            }
        }
        if(out.length()==0&&kind.equals("live"))out.put(new JSONObject().put("category_id","76182").put("category_name","Todos"));
        return out;
    }

    JSONArray list(String kind,java.util.function.IntConsumer progress)throws Exception {return list(kind,progress,false);}
    JSONArray list(String kind,java.util.function.IntConsumer progress,boolean complete)throws Exception {return list(kind,progress,complete,null);}
    JSONArray list(String kind,java.util.function.IntConsumer progress,boolean complete,PageSink sink)throws Exception {
        JSONArray out=new JSONArray();Set<String> seen=new HashSet<>();
        if(kind.equals("live")){
            liveComplete=complete;
            JSONArray cats=categories(kind);
            final int pageSize=250;
            for(int c=0;c<Math.min(cats.length(),complete?cats.length():1);c++){
            String category=cats.getJSONObject(c).getString("category_id");
            Set<String> categorySeen=new HashSet<>();
            for(int page=1;page<=(complete?100:1);page++){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                JSONObject result;
                try{result=portal.call("v6/getLiveData",new JSONObject().put("columnId",Long.parseLong(category)).put("dataVersion","").put("pageSize",pageSize).put("pageNum",page).put("expireTimeStr",""));}
                catch(InterruptedIOException interrupted){throw interrupted;}
                catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new InterruptedIOException();}
                catch(Exception unavailable){liveComplete=false;break;}
                JSONArray raw=array(result,"channelList");int before=out.length(),previousCategory=categorySeen.size();
                for(int r=0;r<raw.length();r++)categorySeen.add(raw.getJSONObject(r).optString("channelCode"));
                append(out,seen,new JSONArray(NativeCore.mapAssets(kind,raw.toString(),category)),kind);
                if(progress!=null)progress.accept(out.length());
                if(sink!=null&&out.length()>before){saveAliases();sink.accept(out);}
                if(raw.length()<pageSize||categorySeen.size()==previousCategory)break;
                if(page==100&&complete)liveComplete=false;
            }
            }
        }else{
            Map<String,JSONObject> byId=new LinkedHashMap<>();
            JSONArray rows=array(tree(kind),"recommendList");
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);String category=row.optString("columnId",Integer.toString(i+1));
                appendMultiCategory(out,byId,new JSONArray(NativeCore.mapAssets(kind,array(row,"assetList").toString(),category)),kind,category);
                if(progress!=null)progress.accept(out.length());
            }
            // Merge matching items from Kids, Anime, and Featured portal trees so series like animation/anime appear in browse too.
            boolean wantSeries=kind.equals("series");
            JSONArray extras=extraRootsFor(kind);
            for(int e=0;e<extras.length();e++){
                String code=extras.optString(e);
                try{
                    JSONArray extraRows=array(treeByCode(code),"recommendList");
                    for(int i=0;i<extraRows.length();i++){
                        JSONObject row=extraRows.getJSONObject(i);
                        String category=row.optString("columnId",code+"_"+(i+1));
                        JSONArray rawAssets=array(row,"assetList");
                        JSONArray filtered=new JSONArray();
                        for(int j=0;j<rawAssets.length();j++){
                            JSONObject item=rawAssets.optJSONObject(j);
                            if(item!=null&&isSeriesAsset(item)==wantSeries)filtered.put(item);
                        }
                        if(filtered.length()>0){
                            appendMultiCategory(out,byId,new JSONArray(NativeCore.mapAssets(kind,filtered.toString(),category)),kind,category);
                            if(progress!=null)progress.accept(out.length());
                        }
                    }
                }catch(Exception ignored){}
            }
            // Hydrate deeper titles from XUPER's full VOD index (v3/searchByName with filter=movie|teleplay)
            // because getNextColumns shelves only include ~10 preview assets per category.
            String portalFilter=wantSeries?"teleplay":"movie";
            String[] shards=new String[]{"a","e","o","i","u"};
            for(String shard:shards){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                try{
                    JSONObject resp=portal.call("v3/searchByName",new JSONObject()
                        .put("value",shard).put("type","1").put("columnId","").put("filter",portalFilter)
                        .put("pageNum",1).put("pageSize",100));
                    List<JSONObject> found=extractSearchAssets(resp);
                    JSONArray filtered=new JSONArray();
                    for(JSONObject item:found){
                        if(item!=null&&isSeriesAsset(item)==wantSeries)filtered.put(item);
                    }
                    if(filtered.length()>0){
                        appendMultiCategory(out,byId,new JSONArray(NativeCore.mapAssets(kind,filtered.toString(),"")),kind,"");
                        if(progress!=null)progress.accept(out.length());
                    }
                }catch(InterruptedIOException interrupted){throw interrupted;}
                catch(Exception ignored){}
            }
        }
        if(out.length()==0)throw new IOException("El portal no devolvió títulos para esta sección.");
        if(kind.equals("series")){
            Map<String,Set<String>> grouped=new LinkedHashMap<>();
            out=SeriesSeasonGrouping.groupCatalogSeries(out,grouped);
            for(Map.Entry<String,Set<String>> e:grouped.entrySet())registerSeasonGroup(e.getKey(),e.getValue());
        }
        saveAliases();return out;
    }

    /**
     * Global cloud search across the entire XUPER portal database (v3/searchByName).
     * Discovers movies and series not present in the curated home/browse shelves (e.g. Los Simpson, South Park).
     */
    JSONObject search(String rawQuery,int pageNum,int pageSize)throws Exception{
        String q=rawQuery==null?"":rawQuery.trim();
        if(q.isEmpty())return new JSONObject().put("items",new JSONArray()).put("hasMore",false).put("total",0);
        int page=Math.max(1,pageNum);
        int size=Math.max(10,Math.min(60,pageSize));
        String cacheKey=q.toLowerCase(Locale.ROOT)+":p"+page+":s"+size;
        synchronized(searchCache){
            SearchCacheEntry hit=searchCache.get(cacheKey);
            if(hit!=null&&(System.currentTimeMillis()-hit.at)<SEARCH_TTL_MS){
                return new JSONObject(hit.value.toString());
            }
        }
        portal.beginForeground();
        try{
            JSONObject resp=portal.call("v3/searchByName",new JSONObject()
                .put("value",q).put("type","1").put("columnId","").put("filter","")
                .put("pageNum",page).put("pageSize",size));
            List<JSONObject> rawAssets=extractSearchAssets(resp);
            // Some portals separate results by type="0" vs type="1"; fallback if empty on page 1.
            if(rawAssets.isEmpty()&&page==1){
                try{
                    JSONObject alt=portal.call("v3/searchByName",new JSONObject()
                        .put("value",q).put("type","0").put("columnId","").put("filter","")
                        .put("pageNum",page).put("pageSize",size));
                    rawAssets=extractSearchAssets(alt);
                    if(!rawAssets.isEmpty())resp=alt;
                }catch(Exception ignored){}
            }
            JSONArray rawMovies=new JSONArray(),rawSeries=new JSONArray();
            List<String> orderKeys=new ArrayList<>();
            Map<String,String> rawKinds=new HashMap<>();
            for(JSONObject asset:rawAssets){
                String cid=asset.optString("contentId",asset.optString("id","")).trim();
                if(cid.isEmpty()||rawKinds.containsKey(cid))continue;
                boolean isSer=isSeriesAsset(asset);
                rawKinds.put(cid,isSer?"series":"movie");
                orderKeys.add(cid);
                if(isSer)rawSeries.put(asset); else rawMovies.put(asset);
            }
            Map<String,JSONObject> mappedByRawId=new HashMap<>();
            if(rawMovies.length()>0){
                JSONArray mapped=new JSONArray(NativeCore.mapAssets("movie",rawMovies.toString(),""));
                for(int i=0;i<mapped.length();i++){
                    JSONObject m=mapped.getJSONObject(i);
                    String rawId=m.getString("xuper_id");
                    String localId=remember(rawId);
                    mappedByRawId.put(rawId,new JSONObject()
                        .put("kind","movie")
                        .put("id",localId)
                        .put("name",m.optString("name"))
                        .put("poster",m.optString("stream_icon"))
                        .put("category","")
                        .put("extension",m.optString("container_extension","mp4"))
                        .put("year",CatalogIndex.year(m.optString("year",""),m.optString("name","")))
                        .put("rating",CatalogIndex.number(m.optString("rating","0"))));
                }
            }
            if(rawSeries.length()>0){
                JSONArray mapped=new JSONArray(NativeCore.mapAssets("series",rawSeries.toString(),""));
                for(int i=0;i<mapped.length();i++){
                    JSONObject s=mapped.getJSONObject(i);
                    String rawId=s.getString("xuper_id");
                    String localId=remember(rawId);
                    mappedByRawId.put(rawId,new JSONObject()
                        .put("kind","series")
                        .put("id",localId)
                        .put("name",s.optString("name"))
                        .put("poster",s.optString("cover"))
                        .put("category","")
                        .put("extension","mp4")
                        .put("year",CatalogIndex.year(s.optString("year",""),s.optString("name","")))
                        .put("rating",CatalogIndex.number(s.optString("rating","0"))));
                }
            }
            JSONArray ordered=new JSONArray();
            JSONArray seriesToGroup=new JSONArray();
            List<Integer> seriesSlots=new ArrayList<>();
            for(String cid:orderKeys){
                JSONObject item=mappedByRawId.get(cid);
                if(item!=null){
                    if("series".equals(item.optString("kind"))){
                        seriesToGroup.put(item);
                    }else{
                        ordered.put(item);
                    }
                }
            }
            if(seriesToGroup.length()>0){
                Map<String,Set<String>> grouped=new LinkedHashMap<>();
                JSONArray groupedSeries=SeriesSeasonGrouping.groupCatalogSeries(seriesToGroup,grouped);
                for(Map.Entry<String,Set<String>> e:grouped.entrySet())registerSeasonGroup(e.getKey(),e.getValue());
                // Put grouped series before movies so searching a show like "Los Simpson" highlights the series first.
                JSONArray combined=new JSONArray();
                for(int i=0;i<groupedSeries.length();i++)combined.put(groupedSeries.getJSONObject(i));
                for(int i=0;i<ordered.length();i++)combined.put(ordered.getJSONObject(i));
                ordered=combined;
            }
            if(ordered.length()>0)saveAliases();
            int total=resp.optInt("totalSize",ordered.length());
            boolean hasMore=ordered.length()>=size||(total>page*size&&ordered.length()>0);
            JSONObject out=new JSONObject()
                .put("items",ordered)
                .put("hasMore",hasMore)
                .put("total",Math.max(total,ordered.length()));
            synchronized(searchCache){
                searchCache.put(cacheKey,new SearchCacheEntry(System.currentTimeMillis(),out));
            }
            return new JSONObject(out.toString());
        }finally{
            portal.endForeground();
        }
    }

    private static List<JSONObject> extractSearchAssets(JSONObject resp){
        List<JSONObject> out=new ArrayList<>();
        if(resp==null)return out;
        JSONArray groups=resp.optJSONArray("searchItemList");
        if(groups!=null){
            for(int i=0;i<groups.length();i++){
                JSONObject g=groups.optJSONObject(i);
                if(g==null)continue;
                JSONArray list=g.optJSONArray("itemList");
                if(list!=null){
                    for(int j=0;j<list.length();j++){
                        JSONObject item=list.optJSONObject(j);
                        if(item!=null)out.add(item);
                    }
                }else if(!g.optString("contentId","").isEmpty()){
                    out.add(g);
                }
            }
        }
        if(out.isEmpty()){
            for(String key:new String[]{"itemList","assetList","dataList"}){
                JSONArray list=resp.optJSONArray(key);
                if(list!=null){
                    for(int j=0;j<list.length();j++){
                        JSONObject item=list.optJSONObject(j);
                        if(item!=null)out.add(item);
                    }
                }
            }
        }
        return out;
    }

    void recover(File source)throws Exception{
        JSONArray rows=new JSONArray(read(source));for(int i=0;i<rows.length();i++){String raw=rows.getJSONObject(i).optString("xuper_id");if(!raw.isEmpty())remember(raw);}saveAliases();
    }
    void append(JSONArray out,Set<String> seen,JSONArray incoming,String kind)throws Exception{
        for(int i=0;i<incoming.length();i++){JSONObject item=incoming.getJSONObject(i);remember(item.getString("xuper_id"));if(seen.add(item.optString(kind.equals("series")?"series_id":"stream_id")))out.put(item);}
    }
    /** Preserves multi-category membership so titles shared with "Destacados" still appear in Acción, Comedia, Anime, etc. */
    void appendMultiCategory(JSONArray out,Map<String,JSONObject> byId,JSONArray incoming,String kind,String category)throws Exception{
        String idField=kind.equals("series")?"series_id":"stream_id";
        for(int i=0;i<incoming.length();i++){
            JSONObject item=incoming.getJSONObject(i);
            remember(item.getString("xuper_id"));
            String id=item.optString(idField);
            JSONObject existing=byId.get(id);
            if(existing==null){
                if(!category.isEmpty())item.put("categories","|"+category+"|");
                byId.put(id,item);
                out.put(item);
            }else if(!category.isEmpty()){
                String cats=existing.optString("categories","");
                if(cats.isEmpty()){
                    String first=existing.optString("category_id","");
                    cats=first.isEmpty()?"|":"|"+first+"|";
                }
                if(!cats.contains("|"+category+"|")){
                    existing.put("categories",cats+category+"|");
                }
            }
        }
    }

    /**
     * Expands a selected Movie or Series category directly from the XUPER portal
     * (sub-columns via getNextColumns + portal search by columnId / category keyword).
     */
    JSONObject expandCategory(String kind,String categoryId,String categoryName,int pageNum)throws Exception{
        int page=Math.max(1,pageNum);
        String safeCatId=categoryId==null?"":categoryId.trim();
        String safeCatName=categoryName==null?"":categoryName.trim();
        String cacheKey="cat:"+kind+":"+safeCatId+":"+safeCatName.toLowerCase(Locale.ROOT)+":p"+page;
        synchronized(searchCache){
            SearchCacheEntry hit=searchCache.get(cacheKey);
            if(hit!=null&&(System.currentTimeMillis()-hit.at)<SEARCH_TTL_MS){
                return new JSONObject(hit.value.toString());
            }
        }
        boolean wantSeries=kind.equals("series");
        List<JSONObject> rawAssets=new ArrayList<>();
        Set<String> seenRaw=new HashSet<>();
        portal.beginForeground();
        try{
            // 1. If the category has its own columnCode, query its sub-columns directly!
            String colCode=safeCatId.isEmpty()?null:categoryColumnCodes.get(safeCatId);
            if(colCode!=null&&!colCode.isEmpty()){
                try{
                    JSONObject sub=portal.call("getNextColumns",new JSONObject().put("columnCode",colCode).put("pageNum",page).put("pageSize",60).put("version",""));
                    JSONArray rows=array(sub,"recommendList");
                    for(int i=0;i<rows.length();i++){
                        JSONArray list=array(rows.optJSONObject(i),"assetList");
                        for(int j=0;j<list.length();j++){
                            JSONObject a=list.optJSONObject(j);
                            if(a!=null&&isSeriesAsset(a)==wantSeries){
                                String cid=a.optString("contentId",a.optString("id",""));
                                if(!cid.isEmpty()&&seenRaw.add(cid))rawAssets.add(a);
                            }
                        }
                    }
                    JSONArray direct=array(sub,"assetList");
                    for(int j=0;j<direct.length();j++){
                        JSONObject a=direct.optJSONObject(j);
                        if(a!=null&&isSeriesAsset(a)==wantSeries){
                            String cid=a.optString("contentId",a.optString("id",""));
                            if(!cid.isEmpty()&&seenRaw.add(cid))rawAssets.add(a);
                        }
                    }
                }catch(Exception ignored){}
            }
            // 2. Query v3/searchByName with filter=movie|teleplay (empty value returns 0 on XUPER portal).
            boolean hasMore=false;
            String portalFilter=wantSeries?"teleplay":"movie";
            String keyword=cleanCategoryKeyword(safeCatName);
            String genreTag=canonicalGenreTag(safeCatName);
            String yearTag=extractYearTag(safeCatName);
            String[] shards=new String[]{"a","e","o","i","u"};
            if(!genreTag.isEmpty()||!yearTag.isEmpty()||keyword.isEmpty()){
                boolean isAllUnfiltered=safeCatId.isEmpty()&&genreTag.isEmpty()&&yearTag.isEmpty();
                int effectivePage=isAllUnfiltered?(page+shards.length):page;
                int idx=(effectivePage-1)%shards.length;
                int shardPage=((effectivePage-1)/shards.length)+1;
                try{
                    JSONObject resp=portal.call("v3/searchByName",new JSONObject()
                        .put("value",shards[idx]).put("type","1").put("columnId","").put("filter",portalFilter)
                        .put("pageNum",shardPage).put("pageSize",100));
                    List<JSONObject> found=extractSearchAssets(resp);
                    int total=resp.optInt("totalSize",found.size());
                    if(found.size()>=90||(shardPage*100<total&&!found.isEmpty()))hasMore=true;
                    for(JSONObject a:found){
                        if(isSeriesAsset(a)!=wantSeries)continue;
                        if(!genreTag.isEmpty()){
                            String tags=(a.optString("tags","")+" "+a.optString("categoryName","")).toLowerCase(Locale.ROOT);
                            if(!tags.contains(genreTag))continue;
                        }
                        if(!yearTag.isEmpty()&&!a.optString("releaseTime",a.optString("releaseDate","")).startsWith(yearTag))continue;
                        String cid=a.optString("contentId",a.optString("id",""));
                        if(!cid.isEmpty()&&seenRaw.add(cid))rawAssets.add(a);
                    }
                }catch(Exception ignored){}
            }else{
                try{
                    JSONObject resp=portal.call("v3/searchByName",new JSONObject()
                        .put("value",keyword).put("type","1").put("columnId","").put("filter",portalFilter)
                        .put("pageNum",page).put("pageSize",100));
                    List<JSONObject> found=extractSearchAssets(resp);
                    int total=resp.optInt("totalSize",found.size());
                    if(found.size()>=90||(page*100<total&&!found.isEmpty()))hasMore=true;
                    for(JSONObject a:found){
                        if(isSeriesAsset(a)==wantSeries){
                            String cid=a.optString("contentId",a.optString("id",""));
                            if(!cid.isEmpty()&&seenRaw.add(cid))rawAssets.add(a);
                        }
                    }
                }catch(Exception ignored){}
            }
            JSONArray mappedOut=new JSONArray();
            if(!rawAssets.isEmpty()){
                JSONArray rawArr=new JSONArray();
                for(JSONObject a:rawAssets)rawArr.put(a);
                JSONArray mapped=new JSONArray(NativeCore.mapAssets(kind,rawArr.toString(),categoryId==null?"":categoryId));
                for(int i=0;i<mapped.length();i++){
                    JSONObject row=mapped.getJSONObject(i);
                    String rawId=row.getString("xuper_id");
                    String localId=remember(rawId);
                    mappedOut.put(new JSONObject()
                        .put("kind",kind)
                        .put("id",localId)
                        .put("name",row.optString("name"))
                        .put("poster",row.optString(wantSeries?"cover":"stream_icon"))
                        .put("category",categoryId==null?"":categoryId)
                        .put("extension",row.optString("container_extension","mp4"))
                        .put("year",CatalogIndex.year(row.optString("year",""),row.optString("name","")))
                        .put("rating",CatalogIndex.number(row.optString("rating","0"))));
                }
                if(wantSeries&&mappedOut.length()>1){
                    Map<String,Set<String>> grouped=new LinkedHashMap<>();
                    mappedOut=SeriesSeasonGrouping.groupCatalogSeries(mappedOut,grouped);
                    for(Map.Entry<String,Set<String>> e:grouped.entrySet())registerSeasonGroup(e.getKey(),e.getValue());
                }
                saveAliases();
            }
            JSONObject out=new JSONObject().put("items",mappedOut).put("hasMore",hasMore);
            synchronized(searchCache){
                searchCache.put(cacheKey,new SearchCacheEntry(System.currentTimeMillis(),out));
            }
            return new JSONObject(out.toString());
        }finally{
            portal.endForeground();
        }
    }

    private static String cleanCategoryKeyword(String label){
        if(label==null)return "";
        String cleaned=label.replaceAll("(?i)\\b(pel[ií]culas?|movies?|series?|de|del|la|las|el|los|en|y|para|colecci[oó]n|todos|todas|cat[aá]logo|all|free|gratis|explorar|recientes|populares|destacados|estrenos|top)\\b"," ")
            .replaceAll("[^\\p{L}\\p{N}\\s]"," ")
            .replaceAll("\\s{2,}"," ")
            .trim();
        if(cleaned.length()<3)return "";
        String[] parts=cleaned.split("\\s+");
        return parts.length>0?parts[0]:"";
    }
    private static String canonicalGenreTag(String label){
        if(label==null)return "";
        String n=label.toLowerCase(Locale.ROOT);
        if(n.contains("acci")||n.contains("action"))return "action";
        if(n.contains("comedi")||n.contains("comedy"))return "comedy";
        if(n.contains("drama"))return "drama";
        if(n.contains("terror")||n.contains("horror"))return "horror";
        if(n.contains("suspens")||n.contains("thriller"))return "thriller";
        if(n.contains("ficci")||n.contains("sci"))return "science fiction";
        if(n.contains("animaci")||n.contains("animation")||n.contains("anime"))return "animation";
        if(n.contains("aventur")||n.contains("adventure"))return "adventure";
        if(n.contains("romanc"))return "romance";
        if(n.contains("crimen")||n.contains("crime"))return "crime";
        if(n.contains("fantas"))return "fantasy";
        if(n.contains("famil")||n.contains("infantil")||n.contains("kids"))return "family";
        if(n.contains("misteri")||n.contains("mystery"))return "mystery";
        if(n.contains("documental")||n.contains("documentary"))return "documentary";
        if(n.contains("guerra")||n.contains("war"))return "war";
        return "";
    }
    private static String extractYearTag(String label){
        if(label==null)return "";
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\b(19|20)\\d{2}\\b").matcher(label);
        return m.find()?m.group():"";
    }
    JSONObject asset(String id)throws Exception{return asset(id,true);}
    JSONObject asset(String id,boolean series)throws Exception{
        String primaryType=series?"0":"1";
        String fallbackType=series?"1":"0";
        try{
            JSONObject response=portal.call("v4/getItemData",new JSONObject().put("contentId",id).put("type",primaryType).put("sortType","0").put("language","en").put("macAddr","02:00:00:00:00:00"));
            JSONObject asset=response.optJSONObject("assetData");
            if(asset!=null&&asset.length()>0)return asset;
        }catch(InterruptedIOException interrupted){throw interrupted;}
        catch(Exception firstFail){
            JSONObject response=portal.call("v4/getItemData",new JSONObject().put("contentId",id).put("type",fallbackType).put("sortType","0").put("language","en").put("macAddr","02:00:00:00:00:00"));
            JSONObject asset=response.optJSONObject("assetData");
            if(asset!=null)return asset;
            throw firstFail;
        }
        JSONObject response=portal.call("v4/getItemData",new JSONObject().put("contentId",id).put("type",fallbackType).put("sortType","0").put("language","en").put("macAddr","02:00:00:00:00:00"));
        JSONObject asset=response.optJSONObject("assetData");
        return asset==null?new JSONObject():asset;
    }
    JSONObject info(String id,boolean series)throws Exception{
        portal.beginForeground();
        try{
            String rawId=raw(id);
            JSONObject asset=asset(rawId,series),info=new JSONObject().put("name",asset.optString("name")).put("plot",asset.optString("description",asset.optString("synopsis"))).put("rating",asset.optString("score")).put("releasedate",asset.optString("releaseTime",asset.optString("releaseDate"))).put("genre",asset.optString("categoryName")).put("cast",asset.optString("actors",asset.optString("actorDisplay")));
            JSONArray mapped=new JSONArray(NativeCore.mapAssets(series?"series":"movie",new JSONArray().put(asset).toString(),""));
            if(mapped.length()>0){JSONObject row=mapped.getJSONObject(0);info.put("movie_image",row.optString(series?"cover":"stream_icon")).put("cover",row.optString(series?"cover":"stream_icon"));}
            JSONObject out=new JSONObject().put("info",info).put("movie_data",new JSONObject().put("stream_id",id).put("container_extension","mp4"));
            if(series){
                JSONObject episodes=new JSONObject();
                Set<String> loadedRawIds=new HashSet<>();
                loadedRawIds.add(rawId);
                int primarySeason=asset.optInt("seasonNumber",0);
                if(primarySeason<=0)primarySeason=SeriesSeasonGrouping.extractSeasonNumber(asset.optString("name"),1);
                addEpisodes(episodes,asset,id,primarySeason);
                JSONArray seasons=array(asset,"sameSeasonSeriesList");
                // Supports long-running series (e.g. Los Simpson 35+ seasons, South Park 26+ seasons).
                for(int i=0;i<Math.min(40,seasons.length());i++){
                    JSONObject season=seasons.getJSONObject(i);String seasonId=season.optString("contentId");
                    if(!seasonId.isEmpty()&&loadedRawIds.add(seasonId)){
                        try{
                            JSONObject sAsset=asset(seasonId,true);
                            int sNum=season.optInt("seasonNumber",0);
                            if(sNum<=0)sNum=sAsset.optInt("seasonNumber",0);
                            if(sNum<=0)sNum=SeriesSeasonGrouping.extractSeasonNumber(sAsset.optString("name",season.optString("name")),nextFreeSeason(episodes,i+1));
                            addEpisodes(episodes,sAsset,id,sNum);
                        }catch(Exception ignored){}
                    }
                }
                // Merge any additional sibling seasons grouped by SeriesSeasonGrouping (from browse or v3/searchByName).
                Set<String> siblings=seasonGroups.get(id);
                if(siblings!=null&&siblings.size()>1){
                    List<String> copy=new ArrayList<>(siblings);
                    for(String sibLocalId:copy){
                        if(sibLocalId.equals(id)||loadedRawIds.size()>=42)continue;
                        String sibRaw=aliases.get(sibLocalId);
                        if(sibRaw==null||sibRaw.isEmpty()||!loadedRawIds.add(sibRaw))continue;
                        try{
                            JSONObject sibAsset=asset(sibRaw,true);
                            int sNum=sibAsset.optInt("seasonNumber",0);
                            if(sNum<=0)sNum=SeriesSeasonGrouping.extractSeasonNumber(sibAsset.optString("name"),nextFreeSeason(episodes,loadedRawIds.size()));
                            addEpisodes(episodes,sibAsset,id,sNum);
                            // Also inspect sibling's sameSeasonSeriesList in case it links additional seasons!
                            JSONArray subSeasons=array(sibAsset,"sameSeasonSeriesList");
                            for(int j=0;j<Math.min(40,subSeasons.length())&&loadedRawIds.size()<42;j++){
                                JSONObject sub=subSeasons.getJSONObject(j);
                                String subRaw=sub.optString("contentId");
                                if(!subRaw.isEmpty()&&loadedRawIds.add(subRaw)){
                                    try{
                                        JSONObject subAsset=asset(subRaw,true);
                                        int subNum=sub.optInt("seasonNumber",0);
                                        if(subNum<=0)subNum=subAsset.optInt("seasonNumber",0);
                                        if(subNum<=0)subNum=SeriesSeasonGrouping.extractSeasonNumber(subAsset.optString("name"),nextFreeSeason(episodes,j+1));
                                        addEpisodes(episodes,subAsset,id,subNum);
                                    }catch(Exception ignored){}
                                }
                            }
                        }catch(Exception ignored){}
                    }
                }
                String cleanTitle=SeriesSeasonGrouping.parse(info.optString("name")).baseTitle;
                if(!cleanTitle.isEmpty())info.put("name",cleanTitle);
                out.put("episodes",episodes);
            }
            saveAliases();return out;
        }finally{
            portal.endForeground();
        }
    }
    private static int nextFreeSeason(JSONObject episodes,int start){
        int n=Math.max(1,start);
        while(episodes.has(Integer.toString(n))&&n<99)n++;
        return n;
    }
    void addEpisodes(JSONObject out,JSONObject asset,String parent,int season)throws Exception{
        JSONArray rows=array(asset,"simpleProgramList"),result=new JSONArray();
        String key=Integer.toString(Math.max(1,season));
        JSONArray existing=out.optJSONArray(key);
        Set<String> seenEp=new HashSet<>();
        if(existing!=null){
            for(int i=0;i<existing.length();i++){
                JSONObject e=existing.optJSONObject(i);
                if(e!=null){seenEp.add(e.optString("id"));result.put(e);}
            }
        }
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);String raw=row.optString("contentId");if(raw.isEmpty())continue;
            String id=remember(raw);
            if(!seenEp.add(id))continue;
            String seasonParent=asset.optString("contentId");
            episodeParents.put(id,seasonParent.isEmpty()?raw(parent):seasonParent);
            result.put(new JSONObject().put("id",id).put("title",row.optString("name","Episodio "+(i+1))).put("episode_num",row.optInt("seriesNumber",i+1)).put("container_extension","mp4"));
        }
        if(result.length()>0)out.put(key,result);
    }
}
