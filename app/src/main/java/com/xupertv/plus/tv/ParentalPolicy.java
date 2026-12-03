package com.xupertv.plus.tv;
import org.json.*;
import java.text.Normalizer;
import java.util.Locale;
final class ParentalPolicy {
 static boolean adult(String text){String value=Normalizer.normalize(text==null?"":text,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);return value.matches(".*(?:\\badult[oa]?s?\\b|\\bxxx\\b|\\b18\\s*\\+|\\bporn[oa]?\\b|\\berotic[oa]s?\\b|\\bsexo?\\b|\\bonlyfans\\b).* ".trim());}
 static boolean contains(JSONArray list,String id){if(list==null)return false;for(int i=0;i<list.length();i++)if(id.equals(list.optString(i)))return true;return false;}
 static boolean blocked(JSONObject policy,JSONObject item){if(!policy.optBoolean("enabled"))return false;String kind=item.optString("kind"),id=item.optString("id");if(kind.equals("live")&&contains(policy.optJSONArray("blockedChannels"),id))return true;JSONObject categories=policy.optJSONObject("blockedCategories");if(categories!=null&&contains(categories.optJSONArray(kind),item.optString("category")))return true;return policy.optBoolean("blockAdult",true)&&(adult(item.optString("name"))||adult(item.optString("categoryName")));}
 static JSONArray ids(JSONArray input)throws Exception{JSONArray out=new JSONArray();if(input!=null){if(input.length()>1000)throw new Exception("Selecciona como máximo 1000 bloqueos.");for(int i=0;i<input.length();i++){String id=input.getString(i);if(!id.matches("[0-9]+"))throw new Exception("Categoría o canal inválido.");if(!contains(out,id))out.put(id);}}return out;}
 static JSONObject categories(JSONObject input)throws Exception{JSONObject out=new JSONObject();for(String kind:new String[]{"live","movie","series"})out.put(kind,ids(input==null?null:input.optJSONArray(kind)));return out;}
}
