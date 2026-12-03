package com.xupertv.plus.tv;
import org.json.JSONObject;
/** Only the same authorised movie or live preview session can be promoted; unrelated playback opens normally. */
final class PreviewPromotion {
    static boolean matches(JSONObject current,JSONObject next,long session,boolean preview,boolean closed){
        String kind=current.optString("kind");
        return preview&&!closed&&next.optLong("promoteSession",-1)==session&&session>=0
            &&(kind.equals("movie")||kind.equals("live"))&&kind.equals(next.optString("kind"))
            &&!current.optString("id").isEmpty()&&current.optString("id").equals(next.optString("id"))
            &&(kind.equals("live")||current.optString("extension","mp4").equals(next.optString("extension","mp4")))
            &&!current.optString("profileId").isEmpty()&&current.optString("profileId").equals(next.optString("profileId"));
    }
}
