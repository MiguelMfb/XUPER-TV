package com.xupertv.plus.tv;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

/** A device-local grant, excluded from account/cloud snapshots. Contains no PIN. */
final class ProfileSession {
    static final String KEY = "active-profile-session-v1";
    static String fingerprint(String account, JSONObject profile) throws Exception {
        String value = new org.json.JSONArray().put(account).put(profile.getString("id"))
            .put(profile.optString("pinHash")).put(profile.optLong("pinUpdated")).toString();
        return ProfilePin.hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }
    static JSONObject grant(String account, JSONObject profile) throws Exception {
        return new JSONObject().put("account", account).put("profile", profile.getString("id"))
            .put("fingerprint", fingerprint(account, profile));
    }
    static boolean matches(String encoded, String account, JSONObject profile) {
        try {
            JSONObject grant = new JSONObject(encoded);
            return grant.optString("account").equals(account)
                && grant.optString("profile").equals(profile.getString("id"))
                && MessageDigest.isEqual(grant.optString("fingerprint").getBytes(StandardCharsets.UTF_8),
                    fingerprint(account, profile).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { return false; }
    }
}
