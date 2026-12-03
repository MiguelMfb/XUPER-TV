package com.xupertv.plus.tv
import org.json.JSONObject
internal object SportsSourcePolicy {
 private fun words(value:String)=normalized(value).split(' ').filter{it.length>2&&it !in setOf("club","deportivo","football","versus")}
 fun named(event:JSONObject,item:TvItem,now:Long=System.currentTimeMillis()):Boolean{
  val label=item.originalName.ifBlank{item.name};if(!Regex("\\b(evento|event|ppv)\\b").containsMatchIn(normalized(label)))return false
  val home=words(event.optJSONObject("home")?.optString("name").orEmpty());val away=words(event.optJSONObject("away")?.optString("name").orEmpty());val tokens=normalized(label).split(' ').toSet()
  if(home.isEmpty()||away.isEmpty()||!home.all{it in tokens}||!away.all{it in tokens})return false
  val at=event.optLong("timestamp")*1000L;if(at<=0||now<at-90*60000L||now>at+4*3600000L)return false
  val stamp=Regex("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-]\\d{2,4})?\\b").find(label)
  if(stamp!=null){val day=java.util.Calendar.getInstance().apply{timeInMillis=at};if(stamp.groupValues[1].toInt()!=day.get(java.util.Calendar.DAY_OF_MONTH)||stamp.groupValues[2].toInt()!=day.get(java.util.Calendar.MONTH)+1)return false}
  return true
 }
}
