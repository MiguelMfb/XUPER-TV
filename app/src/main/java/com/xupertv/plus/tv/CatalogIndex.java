package com.xupertv.plus.tv;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;
import java.text.Normalizer;
import java.util.*;
import org.json.*;

/** Independent Nook implementation. Streaming imports, atomic diffs and bounded indexed queries. */
final class CatalogIndex implements AutoCloseable {
    final SQLiteDatabase db;
    static final int BATCH = 128;
    CatalogIndex(File directory) {
        db = SQLiteDatabase.openOrCreateDatabase(new File(directory, "catalog-index.db"), null);
        db.enableWriteAheadLogging();
        db.execSQL("CREATE TABLE IF NOT EXISTS titles(owner TEXT,kind TEXT,id TEXT,name TEXT,poster TEXT,category TEXT,extension TEXT,search TEXT,fingerprint TEXT,position INTEGER,PRIMARY KEY(owner,kind,id))");
        db.execSQL("CREATE INDEX IF NOT EXISTS category_page ON titles(owner,kind,category,position)");
        db.execSQL("CREATE INDEX IF NOT EXISTS catalog_page ON titles(owner,kind,position)");
        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS title_search USING fts4(grams)");
        db.execSQL("CREATE TABLE IF NOT EXISTS sources(owner TEXT,kind TEXT,path TEXT,modified INTEGER,bytes INTEGER,PRIMARY KEY(owner,kind))");
        Set<String> columns=new HashSet<>();
        try(Cursor c=db.rawQuery("PRAGMA table_info(titles)",null)){while(c.moveToNext())columns.add(c.getString(1));}
        if(!columns.contains("year")){
            db.beginTransaction();
            try {
                db.execSQL("ALTER TABLE titles ADD COLUMN year INTEGER DEFAULT 0");
                db.execSQL("ALTER TABLE titles ADD COLUMN rating REAL DEFAULT 0");
                // Re-index the existing compact files locally, without fetching the catalogue.
                db.execSQL("DELETE FROM sources");
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS metadata(owner TEXT,kind TEXT,id TEXT,year INTEGER,rating REAL,genres TEXT,PRIMARY KEY(owner,kind,id))");
        if(!columns.contains("origin"))db.execSQL("ALTER TABLE titles ADD COLUMN origin TEXT DEFAULT 'provider'");
        if(!columns.contains("categories")){
            db.beginTransaction();
            try{
                db.execSQL("ALTER TABLE titles ADD COLUMN categories TEXT DEFAULT ''");
                db.execSQL("DELETE FROM sources");
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }

    }
    static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }
    static String gram(String s) {
        StringBuilder out = new StringBuilder("g");
        for (int i = 0; i < s.length(); i++) out.append("0000".substring(Integer.toHexString(s.charAt(i)).length())).append(Integer.toHexString(s.charAt(i)));
        return out.toString();
    }
    static String grams(String text) {
        Set<String> words = new LinkedHashSet<>();
        for (String word : text.split("[^\\p{L}\\p{N}]+"))
            for (int i = 0; i + 3 <= word.length(); i++) words.add(gram(word.substring(i, i + 3)));
        return String.join(" ", words);
    }
    static String searchGram(String query) {
        for (String word : query.split("[^\\p{L}\\p{N}]+")) if (word.length() >= 3) return gram(word.substring(0, 3));
        return "";
    }
    boolean ready(String owner, String kind) {
        try (Cursor c = db.rawQuery("SELECT 1 FROM sources WHERE owner=? AND kind=?", new String[]{owner,kind})) { return c.moveToFirst(); }
    }
    /** A failure rolls back both rows and search index, retaining the previous working catalogue. */
    synchronized int[] importFile(String owner, String kind, File source, java.util.function.IntConsumer progress) throws Exception {
        try (Cursor c = db.rawQuery("SELECT path,modified,bytes FROM sources WHERE owner=? AND kind=?", new String[]{owner,kind})) {
            if (c.moveToFirst() && c.getString(0).equals(source.getCanonicalPath()) && c.getLong(1)==source.lastModified() && c.getLong(2)==source.length()) return new int[]{0,0,0};
        }
        int seen=0, changed=0, removed=0;
        db.beginTransactionNonExclusive();
        try {
            db.execSQL("CREATE TEMP TABLE IF NOT EXISTS seen_ids(id TEXT PRIMARY KEY)");
            db.execSQL("DELETE FROM seen_ids");
            try (JsonReader reader = new JsonReader(new InputStreamReader(new FileInputStream(source), "UTF-8"))) {
                reader.beginArray();
                while (reader.hasNext()) {
                    Map<String,String> item=new HashMap<>();
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String key=reader.nextName(); JsonToken type=reader.peek();
                        if (Arrays.asList("stream_id","series_id","name","stream_icon","cover","category_id","categories","container_extension","year","rating","rating_5based").contains(key) && (type==JsonToken.STRING||type==JsonToken.NUMBER)) item.put(key,reader.nextString()); else reader.skipValue();
                    }
                    reader.endObject();
                    String id=item.getOrDefault(kind.equals("series")?"series_id":"stream_id","");
                    if (!id.matches("[0-9]+")||id.equals("0")) continue;
                    ContentValues marker=new ContentValues(); marker.put("id",id);
                    if (db.insertWithOnConflict("seen_ids",null,marker,SQLiteDatabase.CONFLICT_IGNORE)<0) continue;
                    String name=item.getOrDefault("name",""),poster=item.getOrDefault(kind.equals("series")?"cover":"stream_icon",""),category=item.getOrDefault("category_id",""),categories=item.getOrDefault("categories",""),extension=item.getOrDefault("container_extension","mp4");
                    if(categories.isEmpty()&&!category.isEmpty())categories="|"+category+"|";
                    String normalized=normalize(name);
                    int year=year(item.getOrDefault("year",""),name);double rating=number(item.getOrDefault("rating","0"));if(rating<=0)rating=number(item.getOrDefault("rating_5based","0"))*2;rating=Math.max(0,Math.min(10,rating));
                    String fingerprint=new JSONArray(Arrays.asList(name,poster,category,categories,extension,year,rating)).toString();
                    long row=-1; boolean same=false; int oldPosition=-1;
                    try (Cursor c=db.rawQuery("SELECT rowid,fingerprint,position FROM titles WHERE owner=? AND kind=? AND id=?",new String[]{owner,kind,id})) {
                        if(c.moveToFirst()){row=c.getLong(0);same=fingerprint.equals(c.getString(1));oldPosition=c.getInt(2);}
                    }
                    if (!same) {
                        ContentValues v=new ContentValues(); v.put("owner",owner);v.put("kind",kind);v.put("id",id);v.put("name",name);v.put("poster",poster);v.put("category",category);v.put("categories",categories);v.put("extension",extension);v.put("search",normalized);v.put("fingerprint",fingerprint);v.put("position",seen);v.put("year",year);v.put("rating",rating);
                        if(row<0) row=db.insertOrThrow("titles",null,v); else db.update("titles",v,"rowid=?",new String[]{String.valueOf(row)});
                        db.execSQL("DELETE FROM title_search WHERE rowid=?",new Object[]{row});
                        db.execSQL("INSERT INTO title_search(rowid,grams) VALUES(?,?)",new Object[]{row,grams(normalized)});
                        changed++;
                    } else if(oldPosition!=seen) {
                        db.execSQL("UPDATE titles SET position=? WHERE rowid=?",new Object[]{seen,row});
                    }
                    seen++;
                    if(seen%BATCH==0){if(progress!=null)progress.accept(seen);Thread.yield();}
                }
                reader.endArray();
                if(reader.peek()!=JsonToken.END_DOCUMENT) throw new IOException("Catálogo incompleto.");
            }
            // Never replace a working list with an anomalous empty provider response.
            if(seen==0 && ready(owner,kind)) throw new IOException("El catálogo anterior se conserva: respuesta vacía.");
            db.execSQL("DELETE FROM title_search WHERE rowid IN (SELECT rowid FROM titles WHERE owner=? AND kind=? AND origin!='public-fast' AND id NOT IN (SELECT id FROM seen_ids))",new Object[]{owner,kind});
            removed=db.delete("titles","owner=? AND kind=? AND origin!='public-fast' AND id NOT IN (SELECT id FROM seen_ids)",new String[]{owner,kind});
            ContentValues sourceValues=new ContentValues();sourceValues.put("owner",owner);sourceValues.put("kind",kind);sourceValues.put("path",source.getCanonicalPath());sourceValues.put("modified",source.lastModified());sourceValues.put("bytes",source.length());
            db.insertWithOnConflict("sources",null,sourceValues,SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        if(progress!=null)progress.accept(seen);
        return new int[]{seen,changed,removed};
    }
    static double number(String value){try{return Double.parseDouble(value);}catch(Exception ignored){return 0;}}
    static int year(String value,String title){
        int year=(int)number(value);
        if(year>=1800&&year<=2100)return year;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\((18|19|20)\\d{2}\\)").matcher(title);
        return m.find()?Integer.parseInt(m.group().substring(1,5)):0;
    }
    JSONArray page(String owner,String kind,String category,String query,int offset,int limit)throws Exception{
        return page(owner,kind,category,query,offset,limit,new JSONObject());
    }
    JSONArray page(String owner,String kind,String category,String query,int offset,int limit,JSONObject filter)throws Exception{
        limit=Math.max(1,Math.min(128,limit));offset=Math.max(0,offset);
        String normalized=normalize(query.trim()),token=searchGram(normalized);
        String year="COALESCE(NULLIF(m.year,0),t.year)",rating="COALESCE(NULLIF(m.rating,0),t.rating)";
        String sql="SELECT t.kind,t.id,t.name,t.poster,t.category,t.extension,"+year+","+rating+",m.genres FROM titles t LEFT JOIN metadata m ON m.owner=t.owner AND m.kind=t.kind AND m.id=t.id WHERE t.owner=? AND t.kind=?";
        List<String> args=new ArrayList<>(Arrays.asList(owner,kind));
        if(!category.isEmpty()){sql+=" AND (t.category=? OR instr(t.categories,?)>0)";args.add(category);args.add("|"+category+"|");}
        if(!normalized.isEmpty()){
            if(!token.isEmpty()){sql+=" AND t.rowid IN (SELECT rowid FROM title_search WHERE title_search MATCH ?)";args.add(token);}
            sql+=" AND t.search LIKE ? ESCAPE '\\'";args.add("%"+normalized.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%");
        }
        int wantedYear=filter.optInt("year");double minimum=Math.max(0,Math.min(10,filter.optDouble("minRating",0)));
        if(wantedYear>0){sql+=" AND "+year+"=CAST(? AS INTEGER)";args.add(String.valueOf(wantedYear));}
        if(minimum>0){sql+=" AND "+rating+">=CAST(? AS REAL)";args.add(String.valueOf(minimum));}
        String genre=normalize(filter.optString("genre").trim());
        if(!genre.isEmpty()){sql+=" AND instr(m.genres,?)>0";args.add("|"+genre+"|");}
        String order=filter.optString("sort");
        sql+=" ORDER BY "+(order.equals("year")?year+" DESC,t.position":order.equals("rating")?rating+" DESC,t.position":order.equals("name")?"t.search,t.position":"t.position")+" LIMIT ? OFFSET ?";
        args.add(String.valueOf(limit));args.add(String.valueOf(offset));
        JSONArray result=new JSONArray();
        try(Cursor c=db.rawQuery(sql,args.toArray(new String[0]))){while(c.moveToNext())result.put(row(c));}
        return result;
    }
    synchronized void enrich(String owner,String kind,String id,JSONObject data){
        ContentValues v=new ContentValues();v.put("owner",owner);v.put("kind",kind);v.put("id",id);
        v.put("year",data.optInt("year"));v.put("rating",Math.max(0,Math.min(10,data.optDouble("rating",0))));
        JSONArray genres=data.optJSONArray("genres");StringBuilder names=new StringBuilder("|");
        if(genres!=null)for(int i=0;i<genres.length();i++){String genre=normalize(genres.optString(i).trim());if(!genre.isEmpty())names.append(genre.replace("|","")).append('|');}
        v.put("genres",names.toString());db.insertWithOnConflict("metadata",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    JSONObject filters(String owner,String kind)throws Exception{
        JSONArray years=new JSONArray(),genres=new JSONArray();Set<String> unique=new TreeSet<>();
        try(Cursor c=db.rawQuery("SELECT DISTINCT COALESCE(NULLIF(m.year,0),t.year) AS y FROM titles t LEFT JOIN metadata m ON m.owner=t.owner AND m.kind=t.kind AND m.id=t.id WHERE t.owner=? AND t.kind=? AND y>0 ORDER BY y DESC",new String[]{owner,kind})){while(c.moveToNext())years.put(c.getInt(0));}
        try(Cursor c=db.rawQuery("SELECT DISTINCT genres FROM metadata WHERE owner=? AND kind=?",new String[]{owner,kind})){while(c.moveToNext())if(!c.isNull(0))for(String genre:c.getString(0).split("\\|"))if(!genre.isEmpty())unique.add(genre);}
        for(String genre:unique)genres.put(genre);
        return new JSONObject().put("years",years).put("genres",genres);
    }
    JSONObject content(String owner,String kind,String id) throws Exception {
        try(Cursor c=db.rawQuery("SELECT kind,id,name,poster,category,extension FROM titles WHERE owner=? AND kind=? AND id=?",new String[]{owner,kind,id})){return c.moveToFirst()?row(c):null;}
    }
    JSONObject row(Cursor c)throws Exception{JSONObject row=new JSONObject().put("kind",c.getString(0)).put("id",c.getString(1)).put("name",c.getString(2)).put("poster",c.getString(3)).put("category",c.getString(4)).put("extension",c.getString(5));if(c.getColumnCount()>6)row.put("year",c.getInt(6)).put("rating",c.getDouble(7)).put("genres",c.isNull(8)?"":c.getString(8));return row;}
    synchronized void clear(){db.execSQL("DELETE FROM titles");db.execSQL("DELETE FROM sources");db.execSQL("DELETE FROM title_search");db.execSQL("DELETE FROM metadata");}
    @Override public synchronized void close(){db.close();}
}
