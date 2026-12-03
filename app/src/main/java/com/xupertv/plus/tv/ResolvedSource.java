package com.xupertv.plus.tv;

import org.json.*;
import java.net.URI;
import java.util.*;

/** Validated result of a direct/addon or sports stream resolver; never accepts a local file. */
final class ResolvedSource {
    final String url, mime, sourceId;
    final Map<String, String> headers = new HashMap<>();
    final JSONArray subtitles;
    final String drmScheme;
    final String drmLicenseUrl;
    final String drmClearKeyJson;
    final Map<String, String> drmClearKeys = new LinkedHashMap<>();
    final Map<String, String> drmHeaders = new HashMap<>();

    ResolvedSource(JSONObject data) throws Exception {
        if (!data.optString("sourceType").equals("addon") || !data.optString("sourceId").matches("[a-f0-9]{24}"))
            throw new Exception("Origen no válido.");
        sourceId = data.getString("sourceId");
        url = https(data.getString("url"));
        mime = data.optString("mime", "video/mp4");
        JSONObject raw = data.optJSONObject("headers");
        if (raw != null) {
            Iterator<String> keys = raw.keys();
            while (keys.hasNext()) {
                String key = keys.next(), value = raw.optString(key);
                if (Arrays.asList("user-agent", "referer", "origin").contains(key.toLowerCase(Locale.ROOT))
                        && value.length() <= 2000 && !value.contains("\r") && !value.contains("\n")) {
                    headers.put(key, value);
                }
            }
        }
        subtitles = new JSONArray();
        JSONArray rows = data.optJSONArray("subtitles");
        if (rows != null) {
            for (int n = 0; n < Math.min(30, rows.length()); n++) {
                try {
                    JSONObject row = rows.getJSONObject(n);
                    https(row.getString("url"));
                    subtitles.put(row);
                } catch (Exception ignored) {}
            }
        }
        drmScheme = "";
        drmLicenseUrl = "";
        drmClearKeyJson = "";
    }

    private ResolvedSource(
            String url,
            String mime,
            String sourceId,
            Map<String, String> headers,
            String drmScheme,
            String drmLicenseUrl,
            String drmClearKeyJson,
            Map<String, String> drmClearKeys,
            Map<String, String> drmHeaders
    ) {
        this.url = url;
        this.mime = mime;
        this.sourceId = sourceId;
        this.headers.putAll(headers);
        this.subtitles = new JSONArray();
        this.drmScheme = drmScheme;
        this.drmLicenseUrl = drmLicenseUrl;
        this.drmClearKeyJson = drmClearKeyJson;
        this.drmClearKeys.putAll(drmClearKeys);
        this.drmHeaders.putAll(drmHeaders);
    }

    boolean hasDrm() {
        return !drmScheme.isEmpty() && (!drmLicenseUrl.isEmpty() || !drmClearKeys.isEmpty() || !drmClearKeyJson.isEmpty());
    }

    static ResolvedSource sports(JSONObject data) throws Exception {
        String cleanUrl = httpOrHttps(data.optString("url", ""));
        String mime = data.optString("mime", "");
        Map<String, String> headers = new LinkedHashMap<>();
        JSONObject rawHeaders = data.optJSONObject("headers");
        if (rawHeaders != null) {
            Iterator<String> keys = rawHeaders.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                String value = rawHeaders.optString(key, "");
                String low = key.toLowerCase(Locale.ROOT);
                if (Arrays.asList("user-agent", "referer", "origin", "cookie", "authorization", "accept", "x-forwarded-for").contains(low)
                        && value.length() <= 4000 && !value.contains("\r") && !value.contains("\n")) {
                    headers.put(key, value);
                }
            }
        }
        String scheme = "";
        String licenseUrl = "";
        String clearKeyJson = "";
        Map<String, String> clearKeys = new LinkedHashMap<>();
        Map<String, String> drmHeaders = new LinkedHashMap<>();
        JSONObject drm = data.optJSONObject("drm");
        if (drm != null) {
            scheme = drm.optString("scheme", "").trim().toLowerCase(Locale.ROOT);
            String rawLic = drm.optString("licenseUrl", "").trim();
            if (!rawLic.isEmpty()) {
                licenseUrl = httpOrHttps(rawLic);
            }
            clearKeyJson = drm.optString("clearKeyJson", "").trim();
            JSONObject keysObj = drm.optJSONObject("clearKeys");
            if (keysObj != null) {
                Iterator<String> it = keysObj.keys();
                while (it.hasNext()) {
                    String kid = it.next().trim();
                    String key = keysObj.optString(kid, "").trim();
                    if (!kid.isEmpty() && !key.isEmpty()) {
                        clearKeys.put(kid, key);
                    }
                }
            }
            JSONObject rawDrmHeaders = drm.optJSONObject("headers");
            if (rawDrmHeaders != null) {
                Iterator<String> it = rawDrmHeaders.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    String v = rawDrmHeaders.optString(k, "");
                    if (!v.isEmpty() && v.length() <= 4000 && !v.contains("\r") && !v.contains("\n")) {
                        drmHeaders.put(k, v);
                    }
                }
            }
        }
        return new ResolvedSource(cleanUrl, mime, "sports", headers, scheme, licenseUrl, clearKeyJson, clearKeys, drmHeaders);
    }

    static String https(String value) throws Exception {
        URI u = new URI(value);
        String host = u.getHost();
        if (value.length() > 2500 || !"https".equals(u.getScheme()) || host == null
                || u.getRawUserInfo() != null || u.getFragment() != null || host.contains(":")
                || isPrivateHost(host)) {
            throw new Exception("La extensión no entregó una señal HTTPS pública.");
        }
        return u.toASCIIString();
    }

    static String httpOrHttps(String value) throws Exception {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 4000) {
            throw new Exception("La señal deportiva no tiene una dirección válida.");
        }
        URI u = URI.create(trimmed.replace(" ", "%20"));
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        String host = u.getHost();
        if ((!"http".equals(scheme) && !"https".equals(scheme)) || host == null || host.isEmpty() || isPrivateHost(host)) {
            throw new Exception("La señal deportiva no apunta a un servidor público válido.");
        }
        return trimmed;
    }

    private static boolean isPrivateHost(String host) {
        return host.matches("(?i)(?:localhost|.*\\.local|.*\\.internal|.*\\.localhost)")
                || host.matches("(?i)(?:0|10|127)\\..*|169\\.254\\..*|192\\.168\\..*|172\\.(?:1[6-9]|2[0-9]|3[01])\\..*");
    }
}
