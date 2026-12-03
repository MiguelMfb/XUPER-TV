package com.xupertv.plus.tv;

import java.util.*;
import org.json.*;

/** A small guide working set, without retaining unrelated channels or weeks of programming. */
final class GuideCache {
    static final long TTL=5*60*1000L;
    static final int MAX_CHANNELS=24;
    final LinkedHashMap<String,Entry> cache=new LinkedHashMap<>(16,.75f,true);
    static final class Entry { final long at; final String data; Entry(long at,String data){this.at=at;this.data=data;} }
    synchronized JSONObject get(String key,long now)throws Exception{Entry e=cache.get(key);if(e==null)return null;if(now<e.at||now-e.at>=TTL){cache.remove(key);return null;}return new JSONObject(e.data);}
    synchronized JSONObject put(String key,JSONObject data,long now)throws Exception {
        JSONArray source=data.optJSONArray("epg_listings"),rows=new JSONArray();
        if(source!=null)for(int i=0;i<source.length()&&rows.length()<48;i++){
            JSONObject r=source.optJSONObject(i);if(r==null)continue;
            long start=r.optLong("start_timestamp",0)*1000,end=r.optLong("stop_timestamp",0)*1000;
            if(end>0&&end<now-2*60*60*1000L||start>now+48*60*60*1000L)continue;
            JSONObject compact=new JSONObject();
            for(String f:new String[]{"id","title","description","start","end","start_timestamp","stop_timestamp","now_playing"})if(r.has(f))compact.put(f,r.opt(f) instanceof String?((String)r.opt(f)).substring(0,Math.min(((String)r.opt(f)).length(),f.equals("description")?4096:512)):r.opt(f));
            rows.put(compact);
        }
        JSONObject out=new JSONObject().put("epg_listings",rows);
        cache.put(key,new Entry(now,out.toString()));while(cache.size()>MAX_CHANNELS)cache.remove(cache.keySet().iterator().next());return out;
    }
    synchronized void clear(){cache.clear();}
}
