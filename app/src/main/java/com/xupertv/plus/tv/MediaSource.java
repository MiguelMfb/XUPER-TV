package com.xupertv.plus.tv;
import org.json.*;
final class MediaSource {
 static double duration(Object value){if(value==null||value==JSONObject.NULL)return 0;try{String s=value.toString();double result=0;for(String piece:s.split(":"))result=result*60+Double.parseDouble(piece);return Double.isFinite(result)&&result>0?result:0;}catch(Exception e){return 0;}}
 static JSONObject metadata(JSONObject info,JSONObject item)throws Exception{JSONObject data=info.optJSONObject("info");if(data==null)data=info;double seconds=duration(data.opt("duration_secs"));if(seconds==0)seconds=duration(data.opt("duration"));if(seconds==0)seconds=duration(item.opt("duration"));return new JSONObject().put("duration",seconds).put("bytes",0).put("bitrate",0);}
}
