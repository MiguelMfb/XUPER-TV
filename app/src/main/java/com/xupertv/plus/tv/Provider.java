package com.xupertv.plus.tv;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
final class Provider {
    static final String[] IDS={"xuper"},NAMES={"XUPER TV · automático"},URLS={"https://"+XuperPortal.HOSTS[0]};
    final XuperPortal portal=new XuperPortal();final XuperCatalog xuper;final XuperStreams streams;final NookMetadataClient tmdb;
    JSONObject localEntry()throws Exception{selected=0;username="local";return portal.localEntry();}
    JSONObject metadata(String path,JSONObject data)throws Exception{return tmdb.query(path,data);}
    void bootstrapLive(android.content.Context context)throws Exception {
        File marker=new File(catalogDir,"bundled-live-v1");
        if(marker.isFile()&&database().ready(indexOwner(),"live"))return;
        if(!needsLiveExpansion()&&database().ready(indexOwner(),"live")){marker.createNewFile();return;}
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(InputStream input=context.getAssets().open("xuper-live-bootstrap.json")){byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1){if(bytes.size()+n>2*1024*1024)throw new IOException("Catálogo inicial inválido.");bytes.write(buffer,0,n);}}
        JSONObject bundled=new JSONObject(bytes.toString("UTF-8"));JSONArray rows=bundled.getJSONArray("channels");
        for(int i=0;i<rows.length();i++)xuper.remember(rows.getJSONObject(i).getString("xuper_id"));xuper.saveAliases();
        cacheCatalog(selected,"get_live_categories",bundled.getJSONArray("categories"));
        publishLiveCatalog(rows);marker.createNewFile();
    }
    JSONArray cachedLiveCategories()throws Exception{Object rows=cachedCatalog(selected,"get_live_categories");return rows instanceof JSONArray?(JSONArray)rows:new JSONArray();}
    int liveCount(){try(android.database.Cursor cursor=database().db.rawQuery("SELECT COUNT(*) FROM titles WHERE owner=? AND kind='live'",new String[]{indexOwner()})){return cursor.moveToFirst()?cursor.getInt(0):0;}}
    boolean completeCatalog=false;
    boolean needsLiveExpansion(){File marker=new File(catalogDir,"xuper-live-complete-v2");return !marker.isFile()||System.currentTimeMillis()-marker.lastModified()>CATALOG_TTL;}
    void publishLiveCatalog(JSONArray rows)throws Exception{
        File source=new File(catalogDir,"xuper-get_live_streams.json");
        android.util.AtomicFile atomic=new android.util.AtomicFile(source);FileOutputStream output=null;
        try{output=atomic.startWrite();output.write(rows.toString().getBytes("UTF-8"));atomic.finishWrite(output);output=null;}finally{if(output!=null)atomic.failWrite(output);}
        database().importFile(indexOwner(),"live",source,null);
    }
    void expandLiveCatalog(java.util.function.IntConsumer progress)throws Exception{expandLiveCatalog(progress,()->false);}
    void expandLiveCatalog(java.util.function.IntConsumer progress,java.util.function.BooleanSupplier playing)throws Exception{
        if(!needsLiveExpansion())return;
        JSONArray fresh=xuper.list("live",null,true,rows->{while(playing.getAsBoolean()||portal.hasForegroundWork()){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();Thread.sleep(250);}});
        if(!xuper.liveComplete)throw new IOException("Algunas categorías no respondieron. Se conservaron los canales recibidos.");
        publishLiveCatalog(fresh);if(progress!=null)progress.accept(fresh.length());
        File marker=new File(catalogDir,"xuper-live-complete-v2");marker.createNewFile();marker.setLastModified(System.currentTimeMillis());
    }

    volatile java.util.function.IntConsumer catalogProgress;
    volatile int selected=0;volatile String username="local",password="";final Map<String,Object> cache=new HashMap<>();final Map<String,JSONObject> contentIndex=new java.util.concurrent.ConcurrentHashMap<>();final Map<String,String> categoryNames=new java.util.concurrent.ConcurrentHashMap<>(),episodeParents=new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.concurrent.ConcurrentHashMap<String,java.util.concurrent.CompletableFuture<JSONObject>> guidePending=new java.util.concurrent.ConcurrentHashMap<>(); final GuideCache guideCache=new GuideCache(); volatile CatalogIndex indexed;
    static final long CATALOG_TTL=12L*60*60*1000;final File catalogDir;volatile File pinnedSnapshot;volatile boolean snapshotChecked=false;
    Provider(File directory){this(directory,false);}
    Provider(File directory,boolean includePublic){catalogDir=new File(directory,"catalog");catalogDir.mkdirs();tmdb=new NookMetadataClient(catalogDir);xuper=new XuperCatalog(portal,catalogDir);streams=new XuperStreams(portal,xuper);cleanCatalog(-1);migrateExpandedVod();}
    private void migrateExpandedVod(){
        File marker=new File(catalogDir,"xuper-vod-expanded-v3");
        if(marker.isFile())return;
        for(String action:new String[]{"get_vod_categories","get_series_categories","get_vod_streams","get_series"}){
            new File(catalogDir,"xuper-"+action+".json").delete();
        }
        try{marker.createNewFile();}catch(Exception ignored){}
    }
    JSONObject searchPortal(String query,String kindFilter,int page)throws Exception{
        JSONObject raw=xuper.search(query,page,50);
        JSONArray items=raw.optJSONArray("items");
        JSONArray filtered=new JSONArray();
        if(items!=null){
            for(int i=0;i<items.length();i++){
                JSONObject item=items.optJSONObject(i);
                if(item==null)continue;
                String kind=item.optString("kind");
                String id=item.optString("id");
                contentIndex.put(kind+":"+id,new JSONObject().put("kind",kind).put("id",id).put("name",item.optString("name")).put("category",item.optString("category")));
                if(kindFilter==null||kindFilter.isEmpty()||kindFilter.equals("all")||kindFilter.equals(kind)){
                    filtered.put(item);
                }
            }
        }
        return new JSONObject().put("items",filtered).put("hasMore",raw.optBoolean("hasMore")).put("total",raw.optInt("total",filtered.length()));
    }
    JSONObject expandCategory(String kind,String categoryId,String categoryName,int page)throws Exception{
        JSONObject raw=xuper.expandCategory(kind,categoryId,categoryName,page);
        JSONArray items=raw.optJSONArray("items");
        if(items!=null){
            for(int i=0;i<items.length();i++){
                JSONObject item=items.optJSONObject(i);
                if(item==null)continue;
                String id=item.optString("id");
                contentIndex.put(kind+":"+id,new JSONObject().put("kind",kind).put("id",id).put("name",item.optString("name")).put("category",categoryId==null?"":categoryId));
            }
        }
        return raw;
    }
    boolean catalogAction(String action){return Arrays.asList("get_live_streams","get_vod_streams","get_series","get_live_categories","get_vod_categories","get_series_categories").contains(action);}
    void cleanCatalog(int server){File[] files=catalogDir.listFiles();if(files!=null)for(File f:files)if(f.getName().matches("(xuper|xuper-b|xuper-c)-get_[a-z_]+\\.json(?:\\.tmp)?")&&(f.getName().endsWith(".tmp")||(server>=0&&!f.getName().startsWith(IDS[server]+"-"))))f.delete();}
    Object cachedCatalog(int server,String action){if(!catalogAction(action))return null;if(!snapshotChecked){synchronized(this){if(!snapshotChecked){pinnedSnapshot=CatalogSnapshot.resolve(catalogDir,username,server);snapshotChecked=true;}}}File f=new File(pinnedSnapshot!=null?pinnedSnapshot:catalogDir,IDS[server]+"-"+action+".json");if(!f.exists())return null;try(InputStream input=new FileInputStream(f)){if(Arrays.asList("get_live_streams","get_vod_streams","get_series").contains(action))return catalog(input);Reader reader=new InputStreamReader(input,"UTF-8");StringBuilder text=new StringBuilder();char[] buffer=new char[8192];int n;while((n=reader.read(buffer))!=-1)text.append(buffer,0,n);return new JSONTokener(text.toString()).nextValue();}catch(Exception e){f.delete();return null;}}
    void cacheCatalog(int server,String action,Object data){if(!catalogAction(action))return;File f=new File(catalogDir,IDS[server]+"-"+action+".json"),temp=new File(f.getPath()+".tmp");try(Writer writer=new OutputStreamWriter(new FileOutputStream(temp),"UTF-8")){writer.write(data.toString());}catch(Exception e){temp.delete();return;}if(!temp.renameTo(f)){f.delete();temp.renameTo(f);}}
    void reloadCatalogMemory(){synchronized(cache){cache.clear();}pinnedSnapshot=null;snapshotChecked=false;}
    void clearCatalog(){xuper.trees.clear();streams.clearCache();new File(catalogDir,"xuper-live-complete").delete();new File(catalogDir,"xuper-live-complete-v2").delete();new File(catalogDir,"bundled-live-v1").delete();guideCache.clear();if(indexed!=null)indexed.clear();CatalogSnapshot.invalidate(catalogDir);pinnedSnapshot=null;snapshotChecked=false;File[] files=catalogDir.listFiles();if(files!=null)for(File f:files)if(f.getName().matches("(xuper|xuper-b|xuper-c)-get_[a-z_]+\\.json(?:\\.tmp)?"))f.delete();synchronized(cache){cache.clear();}}
    JSONArray servers() throws Exception {JSONArray a=new JSONArray();for(int i=0;i<IDS.length;i++)a.put(server(i));return a;}
    JSONObject server(int i) throws Exception {return new JSONObject().put("id",IDS[i]).put("name",NAMES[i]).put("url",URLS[i]);}
    String encode(String s) throws Exception {return URLEncoder.encode(s,"UTF-8").replace("+","%20");}
    Object read(int i,String user,String pass,String action,JSONObject params)throws Exception {
        switch(action){
            case "get_live_categories":return xuper.categories("live");
            case "get_vod_categories":return xuper.categories("movie");
            case "get_series_categories":return xuper.categories("series");
            case "get_live_streams":return xuper.list("live",catalogProgress);
            case "get_vod_streams":return xuper.list("movie",catalogProgress);
            case "get_series":return xuper.list("series",catalogProgress);
            case "get_vod_info":return xuper.info(params.getString("vod_id"),false);
            case "get_series_info":return xuper.info(params.getString("series_id"),true);
            case "get_short_epg":return new JSONObject().put("epg_listings",new JSONArray());
            default:return portal.localEntry();
        }
    }
    // Provider lists contain large unused plots/metadata. Parse incrementally and
    // retain only fields consumed by the shared catalog, even on low-memory TVs.
    JSONArray catalog(InputStream stream) throws Exception {
        Set<String> fields=new HashSet<>(Arrays.asList("stream_id","series_id","name","stream_icon","cover","category_id","categories","container_extension","rating","added","last_modified","year"));JSONArray result=new JSONArray();
        try(android.util.JsonReader reader=new android.util.JsonReader(new InputStreamReader(stream,"UTF-8"))){reader.beginArray();while(reader.hasNext()){JSONObject item=new JSONObject();reader.beginObject();while(reader.hasNext()){String key=reader.nextName();android.util.JsonToken token=reader.peek();if(fields.contains(key)&&(token==android.util.JsonToken.STRING||token==android.util.JsonToken.NUMBER||token==android.util.JsonToken.BOOLEAN)){if(token==android.util.JsonToken.BOOLEAN)item.put(key,reader.nextBoolean());else item.put(key,reader.nextString());}else reader.skipValue();}reader.endObject();result.put(item);java.util.function.IntConsumer progress=catalogProgress;if(progress!=null&&result.length()%500==0)progress.accept(result.length());}reader.endArray();}return result;
    }
    JSONObject probe(int i,String user,String pass)throws Exception{long start=System.currentTimeMillis();portal.call("getNextColumns",new JSONObject().put("columnCode","masnew_live").put("pageNum",1).put("pageSize",1).put("version",""));return portal.localEntry().put("latency",System.currentTimeMillis()-start);}
    synchronized JSONObject login(String mode,String user,String pass)throws Exception{return localEntry();}
    String sessionOwner(String user,String pass)throws Exception{return ProfilePin.hex(java.security.MessageDigest.getInstance("SHA-256").digest((user.trim().toLowerCase(java.util.Locale.ROOT)+"\n"+pass).getBytes("UTF-8")));}
    JSONObject cachedSession(String mode,String user,String pass)throws Exception{
        try{JSONObject saved=new JSONObject(CatalogSnapshot.read(new File(catalogDir,"session-cache")));int pick=Arrays.asList(IDS).indexOf(saved.optString("server"));JSONObject result=saved.getJSONObject("result"),account=result.getJSONObject("account");long age=System.currentTimeMillis()-saved.optLong("checkedAt"),expires=account.optLong("expiresAt");
            if(pick>=0&&(mode.equals("auto")||mode.equals(IDS[pick]))&&saved.optString("owner").equals(sessionOwner(user,pass))&&age>=0&&age<CATALOG_TTL&&(expires==0||expires>System.currentTimeMillis())){bindCatalogAccount(user);selected=pick;username=user.trim();password=pass;reloadCatalogMemory();return result;}
        }catch(Exception ignored){}
        return null;
    }
    JSONObject restoreSession(String mode,String user,String pass)throws Exception{JSONObject result=cachedSession(mode,user,pass);return result!=null?result:login(mode,user,pass);}
    void rememberSession(JSONObject result){try{JSONObject data=new JSONObject().put("owner",sessionOwner(username,password)).put("server",IDS[selected]).put("checkedAt",System.currentTimeMillis()).put("result",result);android.util.AtomicFile file=new android.util.AtomicFile(new File(catalogDir,"session-cache"));FileOutputStream out=null;try{out=file.startWrite();out.write(data.toString().getBytes("UTF-8"));file.finishWrite(out);}catch(Exception e){if(out!=null)file.failWrite(out);}}catch(Exception ignored){}}
    File cachedFile(int server,String action){File snapshot=CatalogSnapshot.resolve(catalogDir,username,server);File flat=new File(catalogDir,IDS[server]+"-"+action+".json"),generation=snapshot==null?null:new File(snapshot,IDS[server]+"-"+action+".json");return generation!=null&&generation.isFile()&&(!flat.isFile()||generation.lastModified()>=flat.lastModified())?generation:flat;}
    boolean hasCatalog(String kind){String prefix=kind.equals("movie")?"vod":kind;return selected>=0&&cachedFile(selected,"get_"+prefix+"_categories").isFile()&&cachedFile(selected,kind.equals("series")?"get_series":"get_"+prefix+"_streams").isFile();}
    void bindCatalogAccount(String user) throws Exception {String owner=ProfilePin.hex(java.security.MessageDigest.getInstance("SHA-256").digest(user.trim().toLowerCase(java.util.Locale.ROOT).getBytes("UTF-8")));File ownerFile=new File(catalogDir,"account-owner");String previousOwner="";try(InputStream input=new FileInputStream(ownerFile)){byte[] bytes=new byte[64];int n=input.read(bytes);if(n==64)previousOwner=new String(bytes,"UTF-8");}catch(IOException ignored){}if(!owner.equals(previousOwner)){clearCatalog();try(OutputStream output=new FileOutputStream(ownerFile)){output.write(owner.getBytes("UTF-8"));}catch(IOException ignored){}}}
    Object api(String action,JSONObject params) throws Exception {if(selected<0)throw new IOException("Inicia sesión primero.");if(!Arrays.asList("get_live_categories","get_vod_categories","get_series_categories","get_live_streams","get_vod_streams","get_series","get_vod_info","get_series_info","get_short_epg").contains(action))throw new IOException("Solicitud no permitida.");String key=indexOwner()+":"+action+params.toString();if(action.equals("get_short_epg")){return guide(key,params);}synchronized(cache){if(!action.equals("get_short_epg")&&cache.containsKey(key))return cache.get(key);}Object data=cachedCatalog(selected,action);if(data==null){data=read(selected,username,password,action,params);cacheCatalog(selected,action,data);}index(action,params,data);synchronized(cache){if(!action.equals("get_short_epg"))cache.put(key,data);}return data;}
    void index(String action,JSONObject params,Object data)throws Exception{String kind=action.contains("vod")?"movie":action.contains("series")?"series":"live";if(action.endsWith("_categories")&&data instanceof JSONArray){JSONArray list=(JSONArray)data;for(int i=0;i<list.length();i++){JSONObject c=list.getJSONObject(i);categoryNames.put(kind+":"+c.optString("category_id"),c.optString("category_name"));}}else if(catalogAction(action)&&data instanceof JSONArray){JSONArray list=(JSONArray)data;for(int i=0;i<list.length();i++){JSONObject x=list.getJSONObject(i);String id=x.optString(kind.equals("series")?"series_id":"stream_id");contentIndex.put(kind+":"+id,new JSONObject().put("kind",kind).put("id",id).put("name",x.optString("name")).put("category",x.optString("category_id")));}}else if(action.equals("get_series_info")&&data instanceof JSONObject){JSONObject episodes=((JSONObject)data).optJSONObject("episodes");if(episodes!=null)for(Iterator<String> keys=episodes.keys();keys.hasNext();){JSONArray list=episodes.optJSONArray(keys.next());if(list!=null)for(int i=0;i<list.length();i++)episodeParents.put(list.getJSONObject(i).optString("id"),params.optString("series_id"));}}}
    JSONObject episodeContent(String id,String seriesId)throws Exception{if(!seriesId.matches("[1-9][0-9]*"))throw new Exception("No se pudo verificar el capítulo.");if(!episodeParents.containsKey(id))api("get_series_info",new JSONObject().put("series_id",seriesId));if(!seriesId.equals(episodeParents.get(id)))throw new Exception("El capítulo no pertenece a la serie anunciada.");return content("series",id);}
    JSONObject content(String kind,String id)throws Exception{String parent=kind.equals("series")?episodeParents.getOrDefault(id,id):id;JSONObject item=contentIndex.get(kind+":"+parent);if(item==null&&indexed!=null)item=indexed.content(indexOwner(),kind,parent);if(item==null&&xuper.aliases.containsKey(parent))item=new JSONObject().put("kind",kind).put("id",parent).put("name","").put("category","");if(item==null)throw new Exception("Este contenido no está en el catálogo actual. Actualiza el catálogo.");JSONObject out=new JSONObject(item.toString());out.put("categoryName",categoryNames.getOrDefault(kind+":"+item.optString("category"),""));return out;}

    JSONObject guide(String key,JSONObject params)throws Exception{
        JSONObject cached=guideCache.get(key,System.currentTimeMillis());if(cached!=null)return cached;
        java.util.concurrent.CompletableFuture<JSONObject> future=new java.util.concurrent.CompletableFuture<>(),existing=guidePending.putIfAbsent(key,future);
        if(existing!=null)return new JSONObject(existing.get(60,java.util.concurrent.TimeUnit.SECONDS).toString());
        try{JSONObject saved=guideCache.get(key,System.currentTimeMillis());if(saved==null){JSONObject limited=new JSONObject(params.toString()).put("limit",Math.min(48,Math.max(1,params.optInt("limit",30))));saved=guideCache.put(key,(JSONObject)read(selected,username,password,"get_short_epg",limited),System.currentTimeMillis());}future.complete(saved);return new JSONObject(saved.toString());}
        catch(Exception e){future.completeExceptionally(e);throw e;}finally{guidePending.remove(key,future);}
    }
    String indexOwner(){return username.trim().toLowerCase(java.util.Locale.ROOT)+":"+selected;}
    synchronized CatalogIndex database(){if(indexed==null)indexed=new CatalogIndex(catalogDir);return indexed;}
    boolean indexedReady(String kind){return indexed!=null&&indexed.ready(indexOwner(),kind);}
    JSONArray catalogPage(String kind,String category,String query,int offset,int limit)throws Exception{return database().page(indexOwner(),kind,category,query,offset,limit);}
    void prepareCatalogIndex(String kind,java.util.function.IntConsumer progress)throws Exception{
        if(selected<0)throw new IOException("Inicia sesión primero.");
        String owner=indexOwner();String action=kind.equals("series")?"get_series":"get_"+(kind.equals("movie")?"vod":kind)+"_streams";
        File source=cachedFile(selected,action);
        if(!source.isFile())downloadCatalog(action,source,progress);
        if(!owner.equals(indexOwner()))throw new IOException("Sesión cambiada.");
        xuper.recover(source);
        database().importFile(owner,kind,source,progress);
        contentIndex.keySet().removeIf(key->key.startsWith(kind+":"));
    }
    // First import also streams to disk one compact row at a time. No list-sized JSON string/array.
    void downloadCatalog(String action,File source,java.util.function.IntConsumer progress)throws Exception{
        String kind=action.equals("get_series")?"series":action.contains("vod")?"movie":"live";
        JSONArray data=xuper.list(kind,progress,completeCatalog);
        android.util.AtomicFile file=new android.util.AtomicFile(source);FileOutputStream output=null;
        try{output=file.startWrite();output.write(data.toString().getBytes("UTF-8"));file.finishWrite(output);output=null;}
        finally{if(output!=null)file.failWrite(output);}
    }
    String stream(String kind,String id,String ext)throws Exception{
        String key=kind+":"+id;
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper()){
            String prepared=streams.prepared.get(key);if(prepared==null)throw new IOException("La señal aún no está preparada. Reintenta.");return prepared;
        }
        return streams.stream(kind,id);
    }
}
