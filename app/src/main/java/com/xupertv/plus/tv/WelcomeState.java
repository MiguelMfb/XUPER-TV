package com.xupertv.plus.tv;
import org.json.*;import java.util.*;
final class WelcomeState {
 static JSONObject clean(JSONObject v)throws Exception{if(v==null)v=new JSONObject();String status=v.optString("status","legacy");if(!Arrays.asList("pending","complete","legacy").contains(status))status="legacy";JSONArray out=new JSONArray(),input=v.optJSONArray("selections");Set<String> seen=new HashSet<>();Map<String,Integer> counts=new HashMap<>();if(input!=null)for(int n=0;n<Math.min(100,input.length());n++){JSONObject i=input.optJSONObject(n);if(i==null)continue;String kind=i.optString("kind"),id=i.optString("id");if(!Arrays.asList("series","live","movie").contains(kind)||!id.matches("[0-9]+")||!seen.add(kind+":"+id)||counts.getOrDefault(kind,0)>=3)continue;counts.put(kind,counts.getOrDefault(kind,0)+1);out.put(new JSONObject(i.toString()));}return new JSONObject().put("version",1).put("status",status).put("updated",Math.max(0,v.optLong("updated"))).put("step",Math.max(0,Math.min(2,v.optInt("step")))).put("selections",out);}
 static int rank(String s){return s.equals("complete")?2:s.equals("legacy")?1:0;}
 static JSONObject merge(JSONObject a,JSONObject b)throws Exception{a=clean(a);b=clean(b);int first=rank(a.getString("status")),second=rank(b.getString("status"));if(first!=second)return first>second?a:b;return b.getLong("updated")>a.getLong("updated")?b:a;}
}
