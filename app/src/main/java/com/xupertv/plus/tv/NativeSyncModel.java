package com.xupertv.plus.tv;

import org.json.*;
import java.util.*;

/** Timestamp merge compatible with the existing desktop/mobile documents. No Android dependency. */
final class NativeSyncModel {
 static JSONObject copy(JSONObject source)throws JSONException{return new JSONObject(source==null?"{}":source.toString());}
 static JSONArray union(JSONArray local,JSONArray remote,String key,int limit)throws JSONException{
  Map<String,JSONObject> values=new LinkedHashMap<>();
  for(JSONArray input:new JSONArray[]{local,remote})if(input!=null)for(int i=0;i<input.length();i++){
   JSONObject item=input.optJSONObject(i);if(item==null)continue;
   String id=key.equals("history")?item.optString("kind")+":"+item.optString("id"):item.optString(key);
   JSONObject old=values.get(id);if(!id.isEmpty()&&(old==null||item.optLong("updated")>old.optLong("updated")))values.put(id,copy(item));
  }
  List<JSONObject> sorted=new ArrayList<>(values.values());sorted.sort((a,b)->Long.compare(b.optLong("updated"),a.optLong("updated")));
  JSONArray out=new JSONArray();for(int i=0;i<Math.min(limit,sorted.size());i++)out.put(sorted.get(i));return out;
 }
 static JSONObject profile(JSONObject local,JSONObject remote)throws Exception{
  if(remote==null)return copy(local);JSONObject out=copy(local);
  for(String group:new String[]{"profileUpdated","pinUpdated","favoritesUpdated","settingsUpdated"})if(remote.optLong(group)>local.optLong(group)){
   String[] fields=group.equals("profileUpdated")?new String[]{"name","avatar","profileUpdated"}:group.equals("pinUpdated")?new String[]{"hasPin","pinHash","pinUpdated"}:group.equals("favoritesUpdated")?new String[]{"favorites","favoritesUpdated"}:new String[]{"autoplay","volume","bufferMs","renderMode","subtitlesOff","midnightRefresh","settingsUpdated"};
   for(String field:fields)if(remote.has(field))out.put(field,remote.get(field));
  }
  out.put("history",union(local.optJSONArray("history"),remote.optJSONArray("history"),"history",80));
  out.put("continuationHidden",union(local.optJSONArray("continuationHidden"),remote.optJSONArray("continuationHidden"),"key",160));
  out.put("onboarding",WelcomeState.merge(local.optJSONObject("onboarding"),remote.optJSONObject("onboarding")));
  JSONObject football=remote.optJSONObject("football"),old=local.optJSONObject("football");if(football!=null&&(old==null||football.optLong("updated")>old.optLong("updated")))out.put("football",copy(football));
  return out;
 }
 static boolean deleted(JSONObject root,JSONObject profile){JSONArray markers=root.optJSONArray("deletedProfiles");if(markers!=null)for(int i=0;i<markers.length();i++){JSONObject marker=markers.optJSONObject(i);if(marker!=null&&marker.optString("id").equals(profile.optString("id"))&&marker.optLong("updated")>=profile.optLong("profileUpdated"))return true;}return false;}
 static JSONObject root(JSONObject local,JSONObject remote)throws Exception{
  JSONObject out=copy(remote);JSONArray tombstones=union(local.optJSONArray("deletedProfiles"),remote.optJSONArray("deletedProfiles"),"id",160);out.put("deletedProfiles",tombstones);
  Map<String,JSONObject> profiles=new LinkedHashMap<>();for(JSONArray list:new JSONArray[]{remote.optJSONArray("profiles"),local.optJSONArray("profiles")})if(list!=null)for(int i=0;i<list.length();i++){JSONObject item=list.optJSONObject(i);if(item==null)continue;String id=item.optString("id");JSONObject old=profiles.get(id);if(!deleted(out,item)&&(old==null||item.optLong("profileUpdated")>old.optLong("profileUpdated")))profiles.put(id,copy(item));}
  JSONArray list=new JSONArray();for(JSONObject p:profiles.values())if(list.length()<5&&!deleted(out,p))list.put(p);if(list.length()==0)throw new Exception("Conserva al menos un perfil.");out.put("profiles",list);
  JSONObject l=local.optJSONObject("parental"),r=remote.optJSONObject("parental");if(l!=null&&(r==null||l.optLong("updated")>r.optLong("updated")))out.put("parental",copy(l));
  out.put("schema",2).put("updatedAt",System.currentTimeMillis());return out;
 }
}
