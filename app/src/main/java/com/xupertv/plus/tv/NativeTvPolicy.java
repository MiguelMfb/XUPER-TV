package com.xupertv.plus.tv;
import org.json.*;
import java.util.*;

final class NativeTvPolicy {
 static long nextMidnight(long now,TimeZone zone){Calendar c=Calendar.getInstance(zone);c.setTimeInMillis(now);c.add(Calendar.DATE,1);c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);return c.getTimeInMillis();}
 static JSONArray continuation(JSONArray history,JSONArray hidden)throws JSONException{
  List<JSONObject> sorted=new ArrayList<>();if(history!=null)for(int i=0;i<history.length();i++){JSONObject item=history.optJSONObject(i);if(item!=null)sorted.add(item);}
  sorted.sort((a,b)->Long.compare(b.optLong("updated"),a.optLong("updated")));Map<String,Long> suppressed=new HashMap<>();if(hidden!=null)for(int i=0;i<hidden.length();i++){JSONObject marker=hidden.optJSONObject(i);if(marker!=null)suppressed.merge(marker.optString("key"),marker.optLong("updated"),Math::max);}
  Set<String> seen=new HashSet<>();JSONArray result=new JSONArray();for(JSONObject item:sorted){String key=item.optBoolean("episode")?"series:"+item.optString("seriesId"):item.optString("kind")+":"+item.optString("id");if(!seen.add(key)||item.optBoolean("completed")||suppressed.getOrDefault(key,0L)>=item.optLong("updated"))continue;result.put(item);}return result;
 }
 static JSONArray recommendations(JSONArray catalog,long seed,int limit)throws JSONException{
  Map<String,List<JSONObject>> groups=new LinkedHashMap<>();if(catalog!=null)for(int i=0;i<catalog.length();i++){JSONObject item=catalog.optJSONObject(i);if(item!=null)groups.computeIfAbsent(item.optString("kind")+":"+item.optString("category"),k->new ArrayList<>()).add(item);}
  Random random=new Random(seed);List<List<JSONObject>> categories=new ArrayList<>(groups.values());Collections.shuffle(categories,random);for(List<JSONObject> items:categories)Collections.shuffle(items,random);
  JSONArray out=new JSONArray();int round=0;boolean more=true;while(out.length()<limit&&more){more=false;for(List<JSONObject> items:categories)if(round<items.size()){out.put(items.get(round));more=true;if(out.length()==limit)break;}round++;}return out;
 }
}
