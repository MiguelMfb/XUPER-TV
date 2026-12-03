package com.xupertv.plus.tv;

import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Native Android backend for XUPER TV "Partidos" (GEE SPORTS service).
 * Handles Remote Config host discovery, AES-128-CBC payload decoding, event/sports catalog caching,
 * M3U & encrypted stream lists, tokenApi signing (ls, json, sp, embed), and ClearKey/Widevine DRM.
 */
final class GeeSportsClient {
    static final String DEFAULT_HOST = "https://hello-how.pages.dev/";
    static final String REMOTE_CONFIG_URL =
            "https://firebaseremoteconfig.googleapis.com/v1/projects/723237950983/namespaces/firebase:fetch";
    static final String REMOTE_CONFIG_API_KEY = "AIzaSyDzfPo4ElrL-uZViIScGwfBnpJ-pADNJ5U";
    static final String REMOTE_CONFIG_APP_ID = "1:723237950983:android:84dfd1ce9f6664417bfca2";
    static final String REMOTE_CONFIG_PACKAGE = "com.live.geesports";
    static final String CERT_SHA256 = "NBTVCpw3n8eXFlfdwycU/iZZN7ZwE6hyMmoIqVpQsvE=";
    static final String DEFAULT_LS_IP_API = "https://ip-api.streamingucms.com/";
    static final String DEFAULT_LS_STRING = "9HY(#b1q6";
    static final String PLAYER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    static final byte[] NATIVE_KEY = deriveNativeKey(CERT_SHA256);

    static final List<String> EVENT_CATEGORY_ORDER = Arrays.asList(
            "Football", "Boxing", "Basketball", "Baseball", "UFC", "Wrestling",
            "Formula 1", "MotoGP", "Tennis", "Cricket", "Hockey", "American Football",
            "Volleyball", "Rugby", "Handball", "Cycling", "Golf", "Badminton",
            "Table Tennis", "Snooker", "Darts", "Motorsports", "Athletics", "Others"
    );

    private static final long CATALOG_TTL_MS = 30_000L;
    private static final long STREAMS_TTL_MS = 45_000L;
    private static final long HOST_TTL_MS = 15 * 60_000L;

    interface EmbedResolver {
        JSONObject resolve(String pageUrl, Map<String, String> headers, String mediaHost) throws Exception;
    }

    private final File cacheDir;
    private final EmbedResolver embedResolver;
    private final ExecutorService ioPool = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "xuper-sports-io");
        t.setDaemon(true);
        return t;
    });

    private volatile String cachedHost = null;
    private volatile long cachedHostAt = 0L;
    private volatile JSONObject cachedCatalog = null;
    private volatile long cachedCatalogAt = 0L;
    private final ConcurrentHashMap<String, CacheEntry<JSONArray>> streamCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CacheEntry<JSONArray>> channelCache = new ConcurrentHashMap<>();

    private static final class CacheEntry<T> {
        final T value;
        final long at;
        CacheEntry(T value, long at) { this.value = value; this.at = at; }
    }

    GeeSportsClient(File cacheDir) {
        this(cacheDir, null);
    }

    GeeSportsClient(File cacheDir, EmbedResolver embedResolver) {
        this.cacheDir = cacheDir;
        this.embedResolver = embedResolver;
    }

    /* =========================== CRYPTO & DECODING =========================== */

    static String swapPairs(String s) {
        if (s == null || s.length() < 2) return s == null ? "" : s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i += 2) {
            if (i + 1 < s.length()) {
                sb.append(s.charAt(i + 1)).append(s.charAt(i));
            } else {
                sb.append(s.charAt(i));
            }
        }
        return sb.toString();
    }

    static String reverse(String s) {
        if (s == null) return "";
        return new StringBuilder(s).reverse().toString();
    }

    static byte[] deriveNativeKey(String certSha256) {
        String transformed = swapPairs(reverse(certSha256));
        String encoded = Base64.getEncoder().encodeToString(transformed.getBytes(StandardCharsets.UTF_8));
        byte[] ascii = encoded.getBytes(StandardCharsets.ISO_8859_1);
        return Arrays.copyOf(ascii, 16);
    }

    static byte[] base64Decode(String input) {
        if (input == null) return new byte[0];
        String cleaned = input.replaceAll("\\s+", "")
                .replace('-', '+')
                .replace('_', '/');
        int mod = cleaned.length() % 4;
        if (mod == 2) cleaned += "==";
        else if (mod == 3) cleaned += "=";
        else if (mod == 1) cleaned = cleaned.substring(0, cleaned.length() - 1);
        return Base64.getDecoder().decode(cleaned);
    }

    static String base64UrlNoPad(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String aesDecrypt(byte[] cipherBytes, byte[] keyBytes, String ivText) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
        IvParameterSpec ivSpec = new IvParameterSpec(ivText.getBytes(StandardCharsets.ISO_8859_1));
        cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec);
        byte[] plain = cipher.doFinal(cipherBytes);
        return new String(plain, StandardCharsets.UTF_8);
    }

    static Object decodePayload(String rawText) throws Exception {
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) throw new Exception("Respuesta vacía del servicio deportivo.");
        if (text.startsWith("{") || text.startsWith("[")) {
            return parseJsonValue(text);
        }
        Exception lastErr = null;
        // Attempt 1: b64 -> utf8 -> swapPairs -> reverse -> b64 -> AES(NATIVE_KEY, "bkmlmKnk9i5Khs9n")
        try {
            String s1 = new String(base64Decode(text), StandardCharsets.UTF_8);
            byte[] c1 = base64Decode(reverse(swapPairs(s1)));
            String plain1 = aesDecrypt(c1, NATIVE_KEY, "bkmlmKnk9i5Khs9n").trim();
            if (plain1.startsWith("{") || plain1.startsWith("[")) return parseJsonValue(plain1);
        } catch (Exception e) {
            lastErr = e;
        }
        // Attempt 2: b64 -> AES(NATIVE_KEY, "9Kkmbnli5hKsNm9k") -> swapPairs -> reverse -> b64 -> utf8
        try {
            byte[] c2 = base64Decode(text);
            String d2 = aesDecrypt(c2, NATIVE_KEY, "9Kkmbnli5hKsNm9k");
            String plain2 = new String(base64Decode(reverse(swapPairs(d2))), StandardCharsets.UTF_8).trim();
            if (plain2.startsWith("{") || plain2.startsWith("[")) return parseJsonValue(plain2);
        } catch (Exception e) {
            lastErr = e;
        }
        // Attempt 3: b64 -> AES("l9K5bT5xC1wP7pK1", "k5K4nN7oU8hL6l19")
        try {
            byte[] c3 = base64Decode(text);
            String plain3 = aesDecrypt(c3, "l9K5bT5xC1wP7pK1".getBytes(StandardCharsets.ISO_8859_1), "k5K4nN7oU8hL6l19").trim();
            if (plain3.startsWith("{") || plain3.startsWith("[")) return parseJsonValue(plain3);
        } catch (Exception e) {
            lastErr = e;
        }
        throw new Exception("No se pudo descifrar el catálogo deportivo.", lastErr);
    }

    private static Object parseJsonValue(String text) throws JSONException {
        Object val = new JSONTokener(text).nextValue();
        if (val instanceof JSONObject || val instanceof JSONArray) return val;
        throw new JSONException("JSON raíz inválido.");
    }

    /* =========================== HOST & HTTP =========================== */

    String resolveHost(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && cachedHost != null && (now - cachedHostAt) < HOST_TTL_MS) {
            return cachedHost;
        }
        try {
            byte[] rnd = new byte[16];
            new SecureRandom().nextBytes(rnd);
            String instanceId = base64UrlNoPad(rnd);
            JSONObject body = new JSONObject()
                    .put("appId", REMOTE_CONFIG_APP_ID)
                    .put("appInstanceId", instanceId)
                    .put("appVersion", "3.9")
                    .put("appBuild", "12")
                    .put("packageName", REMOTE_CONFIG_PACKAGE)
                    .put("sdkVersion", "23.0.1")
                    .put("countryCode", "CO")
                    .put("languageCode", "es-CO")
                    .put("platformVersion", "35")
                    .put("timeZone", TimeZone.getDefault().getID())
                    .put("analyticsUserProperties", new JSONObject());
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Content-Type", "application/json");
            headers.put("X-Goog-Api-Key", REMOTE_CONFIG_API_KEY);
            headers.put("X-Android-Package", REMOTE_CONFIG_PACKAGE);
            headers.put("User-Agent", "okhttp/4.12.0");
            String resp = httpRequest("POST", REMOTE_CONFIG_URL, headers, body.toString(), 9000);
            JSONObject json = new JSONObject(resp);
            JSONObject entries = json.optJSONObject("entries");
            String apiUrl = entries != null ? entries.optString("api_url", "").trim() : "";
            if (apiUrl.startsWith("http://") || apiUrl.startsWith("https://")) {
                cachedHost = ensureTrailingSlash(apiUrl);
                cachedHostAt = now;
                return cachedHost;
            }
        } catch (Exception ignored) {
            // Fallback to default host cleanly
        }
        cachedHost = ensureTrailingSlash(cachedHost != null ? cachedHost : DEFAULT_HOST);
        cachedHostAt = now;
        return cachedHost;
    }

    static String ensureTrailingSlash(String url) {
        if (url == null || url.trim().isEmpty()) return DEFAULT_HOST;
        String clean = url.trim();
        return clean.endsWith("/") ? clean : (clean + "/");
    }

    static String resolveUrl(String baseHost, String path) {
        if (path == null) return "";
        String p = path.trim();
        if (p.isEmpty()) return "";
        if (p.startsWith("http://") || p.startsWith("https://")) return p;
        try {
            return URI.create(ensureTrailingSlash(baseHost)).resolve(p.startsWith("/") ? p.substring(1) : p).toString();
        } catch (Exception e) {
            return ensureTrailingSlash(baseHost) + (p.startsWith("/") ? p.substring(1) : p);
        }
    }

    static String httpRequest(String method, String urlStr, Map<String, String> headers, String body, int timeoutMs) throws Exception {
        String current = urlStr;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestMethod(method);
            conn.setRequestProperty("Cache-Control", "no-cache, no-store");
            conn.setRequestProperty("Pragma", "no-cache");
            boolean hasUa = false;
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    if (entry.getKey().equalsIgnoreCase("user-agent")) hasUa = true;
                    conn.setRequestProperty(entry.getKey(), entry.getValue());
                }
            }
            if (!hasUa) {
                conn.setRequestProperty("User-Agent", PLAYER_UA);
            }
            conn.setRequestProperty("Accept", "*/*");
            if (body != null && ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method))) {
                conn.setDoOutput(true);
                byte[] out = body.getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(out);
                }
            }
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.trim().isEmpty()) throw new IOException("Redirección sin destino.");
                current = new URL(new URL(current), loc.trim()).toString();
                if (code == 303) {
                    method = "GET";
                    body = null;
                }
                continue;
            }
            InputStream stream = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(stream);
            conn.disconnect();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            return text;
        }
        throw new IOException("Demasiadas redirecciones.");
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > 8 * 1024 * 1024) break;
            out.write(buf, 0, n);
        }
        in.close();
        return out.toString("UTF-8");
    }

    /* =========================== CATALOG LOADING =========================== */

    JSONObject loadCatalog(boolean force) throws Exception {
        long now = System.currentTimeMillis();
        if (!force && cachedCatalog != null && (now - cachedCatalogAt) < CATALOG_TTL_MS) {
            return refreshCatalogStatuses(cachedCatalog, now);
        }
        try {
            String host = resolveHost(force);
            String bust = "?_t=" + now;
            Future<Object> eventsFut = ioPool.submit(() -> fetchDecoded(resolveUrl(host, "events.txt") + bust));
            Future<Object> catsFut = ioPool.submit(() -> {
                try { return fetchDecoded(resolveUrl(host, "event_cats.txt") + bust); } catch (Exception e) { return new JSONObject(); }
            });
            Future<Object> sportsFut = ioPool.submit(() -> {
                try { return fetchDecoded(resolveUrl(host, "sports.txt") + bust); } catch (Exception e) { return new JSONArray(); }
            });

            Object rawEvents = eventsFut.get(20, TimeUnit.SECONDS);
            Object rawCats = catsFut.get(15, TimeUnit.SECONDS);
            Object rawSports = sportsFut.get(15, TimeUnit.SECONDS);

            JSONObject catLogos = (rawCats instanceof JSONObject) ? (JSONObject) rawCats : new JSONObject();
            JSONArray events = normalizeEvents(rawEvents, catLogos, host, now);
            JSONArray eventCategories = buildEventCategories(events, catLogos);
            JSONArray sportGroups = normalizeChannelGroups(rawSports, host);

            JSONObject catalog = new JSONObject()
                    .put("host", host)
                    .put("fetchedAt", now)
                    .put("events", events)
                    .put("eventCategories", eventCategories)
                    .put("sportsChannels", sportGroups);

            cachedCatalog = catalog;
            cachedCatalogAt = now;
            writeDiskCache(catalog);
            return catalog;
        } catch (Exception netErr) {
            JSONObject fallback = cachedCatalog != null ? cachedCatalog : readDiskCache();
            if (fallback != null) {
                cachedCatalog = fallback;
                return refreshCatalogStatuses(fallback, now).put("stale", true);
            }
            throw new Exception("No se pudieron cargar los partidos. Comprueba tu conexión e intenta de nuevo.", netErr);
        }
    }

    private Object fetchDecoded(String url) throws Exception {
        String raw = httpRequest("GET", url, null, null, 15000);
        return decodePayload(raw);
    }

    private File cacheFile() {
        return cacheDir == null ? null : new File(cacheDir, "gee-sports-catalog.json");
    }

    private void writeDiskCache(JSONObject catalog) {
        File file = cacheFile();
        if (file == null) return;
        try {
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(catalog.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(file)) {
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    fos.write(catalog.toString().getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (Exception ignored) {}
    }

    private JSONObject readDiskCache() {
        File file = cacheFile();
        if (file == null || !file.isFile()) return null;
        try (FileInputStream fis = new FileInputStream(file)) {
            String text = readAll(fis);
            return new JSONObject(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    static JSONObject refreshCatalogStatuses(JSONObject catalog, long nowMs) {
        try {
            JSONObject copy = new JSONObject(catalog.toString());
            JSONArray events = copy.optJSONArray("events");
            if (events != null) {
                List<JSONObject> list = new ArrayList<>(events.length());
                for (int i = 0; i < events.length(); i++) {
                    JSONObject ev = events.optJSONObject(i);
                    if (ev == null) continue;
                    long startMs = ev.optLong("startMs", 0L);
                    long endMs = ev.optLong("endMs", 0L);
                    ev.put("status", computeEventStatus(startMs, endMs, nowMs));
                    list.add(ev);
                }
                sortEvents(list);
                copy.put("events", new JSONArray(list));
            }
            return copy;
        } catch (Exception e) {
            return catalog;
        }
    }

    static long parseEventDate(String dateStr, String timeStr) {
        if (dateStr == null || dateStr.trim().isEmpty()) return 0L;
        if (timeStr == null || timeStr.trim().isEmpty()) return 0L;
        String d = dateStr.trim();
        String t = timeStr.trim();
        String[] parts = d.split("[/\\-]");
        if (parts.length != 3) return 0L;
        try {
            int p0 = Integer.parseInt(parts[0].trim());
            int p1 = Integer.parseInt(parts[1].trim());
            int p2 = Integer.parseInt(parts[2].trim());
            int day, month, year;
            if (p0 > 1900) {
                year = p0; month = p1; day = p2;
            } else {
                day = p0; month = p1; year = p2;
            }
            String[] tParts = t.split(":");
            if (tParts.length < 2) return 0L;
            int hour = Integer.parseInt(tParts[0].trim());
            int min = Integer.parseInt(tParts[1].trim());
            int sec = tParts.length > 2 ? Integer.parseInt(tParts[2].trim()) : 0;
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            cal.clear();
            cal.set(year, month - 1, day, hour, min, sec);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return 0L;
        }
    }

    static String computeEventStatus(long startMs, long endMs, long nowMs) {
        if (endMs > 0L && nowMs >= endMs) return "ended";
        if (startMs > 0L && nowMs < startMs) return "upcoming";
        if (startMs > 0L) {
            long effectiveEnd = (endMs > startMs) ? endMs : (startMs + 2L * 3600_000L);
            return nowMs < effectiveEnd ? "live" : "ended";
        }
        return "upcoming";
    }

    static String spanishCategoryName(String rawCategory) {
        String c = rawCategory == null ? "" : rawCategory.trim();
        switch (c) {
            case "Football": return "Fútbol";
            case "Boxing": return "Boxeo";
            case "Basketball": return "Baloncesto";
            case "Baseball": return "Béisbol";
            case "Wrestling": return "Lucha Libre";
            case "Tennis": return "Tenis";
            case "American Football": return "Fútbol Americano";
            case "Volleyball": return "Voleibol";
            case "Handball": return "Balonmano";
            case "Cycling": return "Ciclismo";
            case "Table Tennis": return "Tenis de Mesa";
            case "Motorsports": return "Automovilismo";
            case "Athletics": return "Atletismo";
            case "Others":
            case "": return "Otros";
            default: return c;
        }
    }

    static JSONArray normalizeEvents(Object rawEvents, JSONObject catLogos, String host, long nowMs) {
        List<JSONObject> out = new ArrayList<>();
        if (!(rawEvents instanceof JSONArray)) return new JSONArray();
        JSONArray arr = (JSONArray) rawEvents;
        for (int i = 0; i < arr.length(); i++) {
            try {
                Object rowObj = arr.opt(i);
                JSONObject row = (rowObj instanceof JSONObject) ? (JSONObject) rowObj : null;
                if (row == null) continue;
                Object inner = row.opt("event");
                JSONObject ev;
                if (inner instanceof JSONObject) {
                    ev = (JSONObject) inner;
                } else if (inner instanceof String && ((String) inner).trim().startsWith("{")) {
                    ev = new JSONObject((String) inner);
                } else {
                    ev = row;
                }
                if (ev.has("visible") && !ev.optBoolean("visible", true)) continue;

                String teamA = ev.optString("teamAName", "").trim();
                String teamB = ev.optString("teamBName", "").trim();
                String eventName = ev.optString("eventName", "").trim();
                String title;
                if (!teamA.isEmpty() && !teamB.isEmpty() && !teamA.equalsIgnoreCase(teamB)) {
                    title = teamA + " vs " + teamB;
                } else if (!eventName.isEmpty()) {
                    title = eventName;
                } else if (!teamA.isEmpty()) {
                    title = teamA;
                } else {
                    title = "Evento deportivo";
                }
                String category = ev.optString("category", "Others").trim();
                if (category.isEmpty()) category = "Others";

                String dateStr = ev.optString("date", "").trim();
                String timeStr = ev.optString("time", "").trim();
                String endDateStr = ev.optString("end_date", "").trim();
                String endTimeStr = ev.optString("end_time", "").trim();
                long startMs = parseEventDate(dateStr, timeStr);
                long endMs = (!endDateStr.isEmpty() && !endTimeStr.isEmpty())
                        ? parseEventDate(endDateStr, endTimeStr)
                        : (!endTimeStr.isEmpty() ? parseEventDate(dateStr, endTimeStr) : 0L);
                if (endMs > 0L && startMs > 0L && endMs < startMs && endDateStr.isEmpty()) {
                    endMs += 24L * 3600_000L;
                }
                String status = computeEventStatus(startMs, endMs, nowMs);

                String linksUrl = resolveUrl(host, ev.optString("links", "").trim());
                String catLogo = catLogos != null ? catLogos.optString(category, "").trim() : "";
                String eventLogo = resolveUrl(host, ev.optString("eventLogo", "").trim());
                if (eventLogo.isEmpty() && !catLogo.isEmpty()) eventLogo = resolveUrl(host, catLogo);
                String teamAFlag = resolveUrl(host, ev.optString("teamAFlag", "").trim());
                String teamBFlag = resolveUrl(host, ev.optString("teamBFlag", "").trim());
                String id = ev.optString("id", "").trim();
                if (id.isEmpty()) {
                    id = "ev-" + Integer.toHexString((title + "|" + dateStr + "|" + timeStr + "|" + linksUrl).hashCode());
                }

                JSONObject item = new JSONObject()
                        .put("id", id)
                        .put("title", title)
                        .put("eventName", eventName.isEmpty() ? spanishCategoryName(category) : eventName)
                        .put("teamAName", teamA)
                        .put("teamBName", teamB)
                        .put("teamAFlag", teamAFlag)
                        .put("teamBFlag", teamBFlag)
                        .put("eventLogo", eventLogo)
                        .put("category", category)
                        .put("categoryLabel", spanishCategoryName(category))
                        .put("date", dateStr)
                        .put("time", timeStr)
                        .put("startMs", startMs)
                        .put("endMs", endMs)
                        .put("status", status)
                        .put("priority", ev.optInt("priority", -1))
                        .put("links", linksUrl)
                        .put("linkNames", ev.opt("link_names") != null ? ev.opt("link_names") : JSONObject.NULL);
                out.add(item);
            } catch (Exception ignored) {}
        }
        sortEvents(out);
        return new JSONArray(out);
    }

    private static void sortEvents(List<JSONObject> list) {
        list.sort((a, b) -> {
            int ra = statusRank(a.optString("status", "upcoming"));
            int rb = statusRank(b.optString("status", "upcoming"));
            if (ra != rb) return Integer.compare(ra, rb);
            // Match original GeeSports APK (ed/f.java): only priority == 1 pins featured non-ended events
            int pa = (ra < 2 && a.optInt("priority", -1) == 1) ? 1 : 0;
            int pb = (rb < 2 && b.optInt("priority", -1) == 1) ? 1 : 0;
            if (pa != pb) return Integer.compare(pb, pa);
            long sa = a.optLong("startMs", 0L);
            long sb = b.optLong("startMs", 0L);
            if (ra == 0) {
                // LIVE: most recently started FIRST (exact match with GeeSports ed/f.java z10=true!)
                return Long.compare(sb, sa);
            }
            if (ra == 2) {
                // ENDED: most recent first
                return Long.compare(sb, sa);
            }
            // UPCOMING: earliest kick-off FIRST (exact chronological order by hour!)
            if (sa == 0L) sa = Long.MAX_VALUE;
            if (sb == 0L) sb = Long.MAX_VALUE;
            return Long.compare(sa, sb);
        });
    }

    private static int statusRank(String status) {
        if ("live".equals(status)) return 0;
        if ("upcoming".equals(status)) return 1;
        return 2;
    }

    static JSONArray buildEventCategories(JSONArray events, JSONObject catLogos) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Integer> liveCounts = new LinkedHashMap<>();
        for (int i = 0; i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            if (ev == null) continue;
            String cat = ev.optString("category", "Others");
            counts.put(cat, counts.getOrDefault(cat, 0) + 1);
            if ("live".equals(ev.optString("status"))) {
                liveCounts.put(cat, liveCounts.getOrDefault(cat, 0) + 1);
            }
        }
        List<String> keys = new ArrayList<>(counts.keySet());
        keys.sort((a, b) -> {
            int ia = EVENT_CATEGORY_ORDER.indexOf(a);
            int ib = EVENT_CATEGORY_ORDER.indexOf(b);
            if (ia < 0) ia = 999;
            if (ib < 0) ib = 999;
            if (ia != ib) return Integer.compare(ia, ib);
            return a.compareToIgnoreCase(b);
        });
        JSONArray out = new JSONArray();
        for (String key : keys) {
            try {
                out.put(new JSONObject()
                        .put("key", key)
                        .put("label", spanishCategoryName(key))
                        .put("logo", catLogos != null ? catLogos.optString(key, "") : "")
                        .put("count", counts.getOrDefault(key, 0))
                        .put("liveCount", liveCounts.getOrDefault(key, 0)));
            } catch (Exception ignored) {}
        }
        return out;
    }

    static JSONArray normalizeChannelGroups(Object rawGroups, String host) {
        List<JSONObject> out = new ArrayList<>();
        if (!(rawGroups instanceof JSONArray)) return new JSONArray();
        JSONArray arr = (JSONArray) rawGroups;
        for (int i = 0; i < arr.length(); i++) {
            try {
                JSONObject row = arr.optJSONObject(i);
                if (row == null) continue;
                Object inner = row.opt("cat");
                JSONObject cat;
                if (inner instanceof JSONObject) cat = (JSONObject) inner;
                else if (inner instanceof String && ((String) inner).trim().startsWith("{")) cat = new JSONObject((String) inner);
                else cat = row;
                if (cat.has("visible") && !cat.optBoolean("visible", true)) continue;
                String name = cat.optString("name", "").trim();
                String api = resolveUrl(host, cat.optString("api", "").trim());
                if (name.isEmpty() || api.isEmpty()) continue;
                String id = cat.optString("id", "grp-" + i);
                out.add(new JSONObject()
                        .put("id", id)
                        .put("name", name)
                        .put("logo", resolveUrl(host, cat.optString("logo", "").trim()))
                        .put("type", cat.optString("type", "custom").trim().toLowerCase(Locale.ROOT))
                        .put("api", api)
                        .put("orderIndex", cat.optInt("order_index", i)));
            } catch (Exception ignored) {}
        }
        out.sort(Comparator.comparingInt(o -> o.optInt("orderIndex", 0)));
        return new JSONArray(out);
    }

    /* =========================== CHANNELS & STREAMS =========================== */

    JSONArray loadChannels(JSONObject category, boolean force) throws Exception {
        String api = category.optString("api", "").trim();
        if (api.isEmpty()) throw new Exception("Grupo deportivo sin dirección de canales.");
        String type = category.optString("type", "custom").trim().toLowerCase(Locale.ROOT);
        String cacheKey = type + "|" + api;
        long now = System.currentTimeMillis();
        CacheEntry<JSONArray> cached = channelCache.get(cacheKey);
        if (!force && cached != null && (now - cached.at) < CATALOG_TTL_MS) {
            return cached.value;
        }
        String raw = httpRequest("GET", api, null, null, 15000);
        String trimmed = raw.replace("\uFEFF", "").trim();
        String groupName = category.optString("name", "Deportes");
        JSONArray channels;
        if ("m3u".equals(type) || trimmed.startsWith("#EXTM3U") || trimmed.contains("#EXTINF:")) {
            if (trimmed.startsWith("[")) {
                channels = parseJsonPlaylist(new JSONArray(trimmed), groupName);
            } else if (trimmed.startsWith("#EXTM3U") || trimmed.contains("#EXTINF:")) {
                channels = parseM3u(trimmed, groupName);
            } else {
                Object decoded = decodePayload(trimmed);
                if (decoded instanceof JSONArray) {
                    JSONArray fromJson = parseJsonPlaylist((JSONArray) decoded, groupName);
                    channels = fromJson.length() > 0 ? fromJson : normalizeChannelItems(decoded, groupName);
                } else {
                    channels = normalizeChannelItems(decoded, groupName);
                }
            }
        } else {
            Object decoded = decodePayload(trimmed);
            channels = normalizeChannelItems(decoded, groupName);
        }
        channelCache.put(cacheKey, new CacheEntry<>(channels, now));
        return channels;
    }

    static JSONArray parseJsonPlaylist(JSONArray rows, String groupName) {
        JSONArray out = new JSONArray();
        if (rows == null) return out;
        for (int i = 0; i < rows.length(); i++) {
            try {
                JSONObject item = rows.optJSONObject(i);
                if (item == null) continue;
                Map<String, Object> fields = new HashMap<>();
                Iterator<String> keys = item.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    Object v = item.opt(k);
                    if (v == null || v == JSONObject.NULL) continue;
                    String normK = k.toLowerCase(Locale.ROOT).replaceAll("[-_]", "");
                    fields.put(normK, v instanceof String ? ((String) v).trim() : v);
                }
                String link = String.valueOf(fields.getOrDefault("link", fields.getOrDefault("url", ""))).trim();
                if (!link.startsWith("http://") && !link.startsWith("https://")) continue;
                JSONObject headers = new JSONObject();
                if (fields.containsKey("cookie")) headers.put("Cookie", String.valueOf(fields.get("cookie")));
                if (fields.containsKey("origin")) headers.put("Origin", String.valueOf(fields.get("origin")));
                if (fields.containsKey("referer")) headers.put("Referer", String.valueOf(fields.get("referer")));
                else if (fields.containsKey("referrer")) headers.put("Referer", String.valueOf(fields.get("referrer")));
                if (fields.containsKey("useragent")) headers.put("User-Agent", String.valueOf(fields.get("useragent")));
                String name = String.valueOf(fields.getOrDefault("name", "Canal " + (i + 1))).trim();
                if (name.isEmpty()) name = "Canal " + (i + 1);
                String logo = String.valueOf(fields.getOrDefault("logo", fields.getOrDefault("tvglogo", ""))).trim();
                String grp = String.valueOf(fields.getOrDefault("grouptitle", fields.getOrDefault("category", groupName))).trim();
                String drmKey = String.valueOf(fields.getOrDefault("drmlicense", fields.getOrDefault("licensekey", fields.getOrDefault("api", "")))).trim();
                String drmScheme = String.valueOf(fields.getOrDefault("drmscheme", fields.getOrDefault("licensetype", fields.getOrDefault("scheme", "")))).trim();
                ParsedUrl parsed = splitUrl(link);
                JSONObject mergedHdr = mergeHeaders(headers, parsed.headers);
                JSONObject rawObj = new JSONObject()
                        .put("name", name)
                        .put("url", parsed.url)
                        .put("rawUrl", link)
                        .put("headers", mergedHdr);
                if (!drmKey.isEmpty()) {
                    rawObj.put("api", drmKey);
                    rawObj.put("scheme", drmScheme);
                }
                out.put(new JSONObject()
                        .put("id", "jpl-" + i + "-" + Integer.toHexString(parsed.url.hashCode()))
                        .put("name", name)
                        .put("logo", logo)
                        .put("group", grp.isEmpty() ? groupName : grp)
                        .put("url", parsed.url)
                        .put("raw", rawObj));
            } catch (Exception ignored) {}
        }
        return out;
    }

    private JSONArray normalizeChannelItems(Object decoded, String groupName) {
        JSONArray out = new JSONArray();
        JSONArray list = null;
        if (decoded instanceof JSONArray) list = (JSONArray) decoded;
        else if (decoded instanceof JSONObject) {
            JSONObject obj = (JSONObject) decoded;
            list = obj.optJSONArray("channels");
            if (list == null) list = obj.optJSONArray("data");
            if (list == null) list = obj.optJSONArray("links");
        }
        if (list == null) return out;
        String host = resolveHost(false);
        for (int i = 0; i < list.length(); i++) {
            try {
                JSONObject row = list.optJSONObject(i);
                if (row == null) continue;
                Object inner = row.opt("channel");
                JSONObject ch = (inner instanceof JSONObject) ? (JSONObject) inner
                        : (inner instanceof String && ((String) inner).trim().startsWith("{")) ? new JSONObject((String) inner)
                        : row;
                if (ch.has("visible") && !ch.optBoolean("visible", true)) continue;
                String name = ch.optString("name", ch.optString("title", "Canal " + (i + 1))).trim();
                String logo = resolveUrl(host, ch.optString("logo", ch.optString("icon", "")).trim());
                String links = resolveUrl(host, ch.optString("links", ch.optString("api", "")).trim());
                String directUrl = ch.optString("link", ch.optString("url", "")).trim();
                JSONObject item = new JSONObject()
                        .put("id", "sch-" + Integer.toHexString((groupName + "|" + name + "|" + i).hashCode()))
                        .put("name", name)
                        .put("logo", logo)
                        .put("group", groupName)
                        .put("links", links)
                        .put("url", directUrl)
                        .put("raw", ch);
                out.put(item);
            } catch (Exception ignored) {}
        }
        return out;
    }

    JSONArray resolveStreams(JSONObject item) throws Exception {
        String linksUrl = item.optString("links", "").trim();
        String directUrl = item.optString("url", item.optString("link", "")).trim();
        if (linksUrl.isEmpty() && !directUrl.isEmpty()) {
            JSONObject raw = item.optJSONObject("raw") != null ? item.optJSONObject("raw") : item;
            JSONArray one = new JSONArray();
            one.put(normalizeStreamEntry(raw, 0, item.optString("name", "Señal 1")));
            return one;
        }
        if (linksUrl.isEmpty()) {
            throw new Exception("Este evento aún no tiene señales disponibles.");
        }
        long now = System.currentTimeMillis();
        CacheEntry<JSONArray> cached = streamCache.get(linksUrl);
        if (cached != null && (now - cached.at) < STREAMS_TTL_MS) {
            return cached.value;
        }
        String rawText = httpRequest("GET", linksUrl, null, null, 15000);
        JSONArray streams = new JSONArray();
        if (rawText.trim().startsWith("#EXTM3U")) {
            JSONArray m3u = parseM3u(rawText, item.optString("title", "Señal"));
            for (int i = 0; i < m3u.length(); i++) {
                JSONObject ch = m3u.optJSONObject(i);
                if (ch != null) streams.put(normalizeStreamEntry(ch.optJSONObject("raw") != null ? ch.optJSONObject("raw") : ch, i, ch.optString("name")));
            }
        } else {
            Object decoded = decodePayload(rawText);
            JSONArray rawList = extractStreamArray(decoded);
            for (int i = 0; i < rawList.length(); i++) {
                JSONObject row = rawList.optJSONObject(i);
                if (row == null) continue;
                Object inner = row.opt("link");
                JSONObject entry = (inner instanceof JSONObject) ? (JSONObject) inner : row;
                if (entry.has("visible") && !entry.optBoolean("visible", true)) continue;
                JSONObject norm = normalizeStreamEntry(entry, streams.length(), null);
                if (norm != null) streams.put(norm);
            }
        }
        if (streams.length() == 0) {
            throw new Exception("Aún no hay señales activas para este partido. Intenta unos minutos antes del inicio.");
        }
        streamCache.put(linksUrl, new CacheEntry<>(streams, now));
        return streams;
    }

    private static JSONArray extractStreamArray(Object decoded) {
        if (decoded instanceof JSONArray) return (JSONArray) decoded;
        if (decoded instanceof JSONObject) {
            JSONObject obj = (JSONObject) decoded;
            for (String k : new String[]{"links", "streams", "data", "channels"}) {
                JSONArray a = obj.optJSONArray(k);
                if (a != null) return a;
            }
            JSONArray single = new JSONArray();
            single.put(obj);
            return single;
        }
        return new JSONArray();
    }

    static JSONObject normalizeStreamEntry(JSONObject raw, int index, String fallbackName) throws JSONException {
        String name = raw.optString("name", raw.optString("title", "")).trim();
        if (name.isEmpty()) name = (fallbackName != null && !fallbackName.isEmpty()) ? fallbackName : ("Señal " + (index + 1));
        String urlField = raw.optString("link", raw.optString("url", "")).trim();
        String playlist = raw.optString("playlist", "").trim();
        String channel = raw.optString("channel", "").trim();
        Object tokenApi = raw.opt("tokenApi");
        if (urlField.isEmpty() && playlist.isEmpty() && (tokenApi == null || tokenApi == JSONObject.NULL)) {
            return null;
        }
        ParsedUrl parsed = splitUrl(urlField);
        JSONObject headers = mergeHeaders(raw.opt("headers"), parsed.headers);
        JSONObject drm = parseDrm(raw);
        return new JSONObject()
                .put("index", index)
                .put("name", name)
                .put("url", parsed.url)
                .put("rawUrl", urlField)
                .put("headers", headers)
                .put("drm", drm != null ? drm : JSONObject.NULL)
                .put("tokenApi", tokenApi != null ? tokenApi : JSONObject.NULL)
                .put("playlist", playlist)
                .put("channel", channel)
                .put("audio", raw.optString("audio", "").trim())
                .put("scheme", raw.opt("scheme") != null ? raw.opt("scheme") : JSONObject.NULL)
                .put("api", raw.optString("api", raw.optString("drmlicense", "")).trim());
    }

    /* =========================== STREAM RESOLUTION (PLAYBACK) =========================== */

    JSONObject resolveStream(JSONObject stream) throws Exception {
        String rawUrl = stream.optString("rawUrl", stream.optString("url", stream.optString("link", ""))).trim();
        ParsedUrl parsed = splitUrl(rawUrl);
        String url = parsed.url;
        JSONObject headers = mergeHeaders(stream.opt("headers"), parsed.headers);
        JSONObject drm = stream.optJSONObject("drm");
        if (drm == null) drm = parseDrm(stream);

        // 1. Playlist + channel lookup
        String playlist = stream.optString("playlist", "").trim();
        String channelName = stream.optString("channel", "").trim();
        if (!playlist.isEmpty() && !channelName.isEmpty()) {
            String m3uText = httpRequest("GET", playlist, toHeaderMap(headers), null, 15000);
            JSONArray entries = parseM3u(m3uText, "Playlist");
            JSONObject matched = findM3uChannel(entries, channelName);
            if (matched == null) throw new Exception("No se encontró el canal en la lista deportiva.");
            JSONObject rawCh = matched.optJSONObject("raw") != null ? matched.optJSONObject("raw") : matched;
            ParsedUrl chUrl = splitUrl(rawCh.optString("url", matched.optString("url", "")));
            url = chUrl.url;
            headers = mergeHeaders(rawCh.opt("headers"), mergeHeaderMaps(toHeaderMap(headers), chUrl.headers));
            JSONObject chDrm = parseDrm(rawCh);
            if (chDrm != null) drm = chDrm;
        }

        // 2. tokenApi resolution (ls, json, sp, embed)
        JSONObject tokenSpec = parseTokenApiSpec(stream.opt("tokenApi"));
        if (tokenSpec != null) {
            String type = tokenSpec.optString("type", "").trim().toLowerCase(Locale.ROOT);
            if ("ls".equals(type)) {
                url = resolveLsToken(url, tokenSpec, headers);
            } else if ("json".equals(type) || "sp".equals(type)) {
                TokenResult tr = resolveJsonOrSpToken(tokenSpec, "sp".equals(type));
                if (tr.url != null && !tr.url.isEmpty()) url = tr.url;
                if (tr.headers != null) headers = mergeHeaders(headers, tr.headers);
                if (tr.drm != null) drm = tr.drm;
            } else if ("embed".equals(type)) {
                String target = tokenSpec.optString("api", tokenSpec.optString("url", url)).trim();
                String mediaHost = tokenSpec.optString("url", "").trim();
                if (mediaHost.startsWith("http://") || mediaHost.startsWith("https://")) {
                    mediaHost = "";
                }
                if (!target.isEmpty()) {
                    ParsedUrl targetParsed = splitUrl(target);
                    String pageUrl = targetParsed.url;
                    Map<String, String> embedHeaders = toHeaderMap(mergeHeaders(headers, targetParsed.headers));
                    String mediaUrl = null;
                    Map<String, String> capturedHeaders = null;
                    try {
                        String html = httpRequest("GET", pageUrl, embedHeaders, null, 12000);
                        mediaUrl = extractEmbeddedMedia(html, pageUrl, mediaHost);
                    } catch (Exception ignored) {}
                    if ((mediaUrl == null || mediaUrl.isEmpty()) && embedResolver != null) {
                        JSONObject resolvedEmbed = embedResolver.resolve(pageUrl, embedHeaders, mediaHost);
                        if (resolvedEmbed != null) {
                            mediaUrl = resolvedEmbed.optString("url", "").trim();
                            capturedHeaders = toHeaderMap(resolvedEmbed.optJSONObject("headers"));
                        }
                    }
                    if (mediaUrl == null || mediaUrl.isEmpty()) {
                        throw new Exception("No se pudo extraer el video de esta señal. Prueba otra opción disponible.");
                    }
                    ParsedUrl em = splitUrl(mediaUrl);
                    url = em.url;
                    headers = mergeHeaders(headers, capturedHeaders);
                    headers = mergeHeaders(headers, em.headers);
                    if (!hasHeaderIgnoreCase(headers, "Referer")) {
                        headers.put("Referer", pageUrl);
                    }
                    if (!hasHeaderIgnoreCase(headers, "Origin")) {
                        String org = originOf(pageUrl);
                        if (!org.isEmpty()) headers.put("Origin", org);
                    }
                }
            }
        }

        if (url == null || url.trim().isEmpty()) {
            throw new Exception("La señal seleccionada no entregó una dirección reproducible.");
        }

        // Handle static embed URLs even when tokenApi wasn't explicitly set
        if (looksLikeHtmlEmbed(url)) {
            try {
                String pageUrl = url;
                String html = httpRequest("GET", pageUrl, toHeaderMap(headers), null, 12000);
                String extracted = extractEmbeddedMedia(html, pageUrl, "");
                Map<String, String> capturedHeaders = null;
                if ((extracted == null || extracted.isEmpty()) && embedResolver != null) {
                    JSONObject resolvedEmbed = embedResolver.resolve(pageUrl, toHeaderMap(headers), "");
                    if (resolvedEmbed != null) {
                        extracted = resolvedEmbed.optString("url", "").trim();
                        capturedHeaders = toHeaderMap(resolvedEmbed.optJSONObject("headers"));
                    }
                }
                if (extracted != null && !extracted.isEmpty()) {
                    String prevOrigin = originOf(pageUrl);
                    ParsedUrl em = splitUrl(extracted);
                    url = em.url;
                    headers = mergeHeaders(headers, capturedHeaders);
                    headers = mergeHeaders(headers, em.headers);
                    if (!hasHeaderIgnoreCase(headers, "Referer")) {
                        headers.put("Referer", pageUrl);
                    }
                    if (!hasHeaderIgnoreCase(headers, "Origin") && !prevOrigin.isEmpty()) {
                        headers.put("Origin", prevOrigin);
                    }
                }
            } catch (Exception ignored) {}
        }

        if (!hasHeaderIgnoreCase(headers, "User-Agent")) {
            headers.put("User-Agent", PLAYER_UA);
        }

        String mime = inferMime(url, drm);
        return new JSONObject()
                .put("url", url)
                .put("mime", mime)
                .put("headers", headers)
                .put("drm", drm != null ? drm : JSONObject.NULL)
                .put("name", stream.optString("name", "Señal"));
    }

    private static JSONObject parseTokenApiSpec(Object raw) {
        if (raw == null || raw == JSONObject.NULL) return null;
        if (raw instanceof JSONObject) return (JSONObject) raw;
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            if (s.startsWith("{")) {
                try { return new JSONObject(s); } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private String resolveLsToken(String baseUrl, JSONObject spec, JSONObject headers) throws Exception {
        String ipApi = spec.optString("ip_api", DEFAULT_LS_IP_API).trim();
        if (ipApi.isEmpty()) ipApi = DEFAULT_LS_IP_API;
        String ipResp = httpRequest("GET", ipApi, null, null, 10000).trim();
        String ip = ipResp;
        if (ipResp.startsWith("{")) {
            JSONObject obj = new JSONObject(ipResp);
            ip = obj.optString("ip", obj.optString("query", ipResp)).trim();
        }
        String defaultString = spec.optString("default_string", DEFAULT_LS_STRING);
        String segment = spec.optString("segment", "").trim();
        if (segment.isEmpty()) {
            String cleanBase = baseUrl.contains("?") ? baseUrl.substring(0, baseUrl.indexOf('?')) : baseUrl;
            List<String> nonEmpty = new ArrayList<>();
            for (String p : cleanBase.split("/")) {
                if (!p.isEmpty()) nonEmpty.add(p);
            }
            if (nonEmpty.size() >= 2) {
                segment = nonEmpty.get(nonEmpty.size() - 2);
            } else if (!nonEmpty.isEmpty()) {
                segment = nonEmpty.get(nonEmpty.size() - 1);
            }
        }
        long nowSec = System.currentTimeMillis() / 1000L;
        long expSec = nowSec + 77L;
        String payload = segment + defaultString + nowSec + ip;
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(payload.getBytes(StandardCharsets.ISO_8859_1));
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b));
        String token = hex + "-" + expSec + "-" + nowSec;
        String sep = baseUrl.contains("?") ? "&" : "?";
        return baseUrl + sep + "token=" + token;
    }

    private static final class TokenResult {
        String url;
        Map<String, String> headers;
        JSONObject drm;
    }

    private TokenResult resolveJsonOrSpToken(JSONObject spec, boolean isSp) throws Exception {
        String apiUrl = spec.optString("api", spec.optString("url", "")).trim();
        if (apiUrl.isEmpty()) throw new Exception("API de token deportiva vacía.");
        ParsedUrl apiParsed = splitUrl(apiUrl);
        String method = spec.optString("request_type", spec.optString("method", "GET")).trim().toUpperCase(Locale.ROOT);
        Map<String, String> reqHeaders = new LinkedHashMap<>(apiParsed.headers);
        reqHeaders.putAll(toHeaderMap(spec.optJSONObject("headers")));
        String body = null;
        Object rawBody = spec.has("request_body") && !spec.isNull("request_body") ? spec.opt("request_body") : spec.opt("body");
        if ("POST".equals(method) || (rawBody != null && rawBody != JSONObject.NULL && !String.valueOf(rawBody).isEmpty())) {
            method = "POST";
            body = rawBody == null || rawBody == JSONObject.NULL ? "{}"
                    : (rawBody instanceof String ? (String) rawBody : rawBody.toString());
            if ("json".equalsIgnoreCase(spec.optString("request_body_type", ""))) {
                reqHeaders.put("Content-Type", "application/json");
            }
        }
        String resp = httpRequest(method, apiParsed.url, reqHeaders, body, 15000).trim();
        JSONObject obj;
        if (resp.startsWith("{")) {
            obj = new JSONObject(resp);
        } else if (isSp) {
            obj = decodeSpPayload(resp);
        } else {
            Object dec = decodePayload(resp);
            if (dec instanceof JSONObject) obj = (JSONObject) dec;
            else throw new Exception("Respuesta de token no compatible.");
        }
        String linkKey = spec.optString("link_key", "").trim();
        String linkVal = "";
        if (!linkKey.isEmpty()) {
            linkVal = readNestedString(obj, linkKey);
        }
        if (linkVal.isEmpty()) {
            for (String candidate : new String[]{"playback_url", "url", "link", "stream", "file", "hls", "mpd"}) {
                linkVal = readNestedString(obj, candidate);
                if (!linkVal.isEmpty()) break;
            }
        }
        ParsedUrl parsed = splitUrl(linkVal);
        TokenResult res = new TokenResult();
        res.url = parsed.url;
        res.headers = new LinkedHashMap<>(parsed.headers);
        JSONObject respHeaders = obj.optJSONObject("headers");
        if (respHeaders != null) {
            res.headers.putAll(toHeaderMap(respHeaders));
        }
        res.drm = parseDrm(obj);
        return res;
    }

    static JSONObject decodeSpPayload(String rawText) throws Exception {
        String reversed = reverse(rawText.trim());
        String decoded = new String(base64Decode(reversed), StandardCharsets.UTF_8);
        int sep = decoded.indexOf('|');
        if (sep <= 0) throw new Exception("Formato SP inválido.");
        int rot = Integer.parseInt(decoded.substring(0, sep).trim());
        String shifted = decoded.substring(sep + 1);
        StringBuilder sb = new StringBuilder(shifted.length());
        for (int i = 0; i < shifted.length(); i++) {
            char ch = shifted.charAt(i);
            if (ch >= 'a' && ch <= 'z') {
                sb.append((char) (((ch - 'a' - rot + 2600) % 26) + 'a'));
            } else if (ch >= 'A' && ch <= 'Z') {
                sb.append((char) (((ch - 'A' - rot + 2600) % 26) + 'A'));
            } else {
                sb.append(ch);
            }
        }
        return new JSONObject(sb.toString());
    }

    private static String readNestedString(JSONObject obj, String keyPath) {
        if (obj == null || keyPath == null || keyPath.isEmpty()) return "";
        if (obj.has(keyPath)) {
            String direct = obj.optString(keyPath, "").trim();
            if (!direct.isEmpty()) return direct;
        }
        Object cur = obj;
        for (String part : keyPath.split("\\.")) {
            if (cur instanceof JSONObject) {
                cur = ((JSONObject) cur).opt(part);
            } else {
                return "";
            }
        }
        return cur instanceof String ? ((String) cur).trim() : "";
    }

    /* =========================== URL, M3U, EMBED & DRM PARSING =========================== */

    static final class ParsedUrl {
        final String url;
        final Map<String, String> headers;
        ParsedUrl(String url, Map<String, String> headers) {
            this.url = url;
            this.headers = headers;
        }
    }

    static ParsedUrl splitUrl(String raw) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (raw == null) return new ParsedUrl("", headers);
        String trimmed = raw.trim();
        int pipe = trimmed.indexOf('|');
        if (pipe < 0) return new ParsedUrl(trimmed, headers);
        String base = trimmed.substring(0, pipe).trim();
        String query = trimmed.substring(pipe + 1).trim();
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = urlDecode(pair.substring(0, eq).trim());
            String v = urlDecode(pair.substring(eq + 1).trim());
            if (!k.isEmpty() && !v.isEmpty()) {
                headers.put(canonicalHeaderName(k), v);
            }
        }
        return new ParsedUrl(base, headers);
    }

    private static String urlDecode(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static String canonicalHeaderName(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        if ("user-agent".equals(low) || "useragent".equals(low)) return "User-Agent";
        if ("referer".equals(low) || "referrer".equals(low)) return "Referer";
        if ("origin".equals(low)) return "Origin";
        if ("cookie".equals(low)) return "Cookie";
        if ("authorization".equals(low)) return "Authorization";
        return name;
    }

    static JSONObject parseDrm(JSONObject raw) {
        if (raw == null) return null;
        String api = raw.optString("api", raw.optString("drmlicense", raw.optString("license_key", ""))).trim();
        if (api.isEmpty()) return null;
        String schemeRaw = raw.has("scheme") && !raw.isNull("scheme") ? String.valueOf(raw.opt("scheme")).trim().toLowerCase(Locale.ROOT) : "";
        String licType = raw.optString("license_type", "").trim().toLowerCase(Locale.ROOT);

        try {
            // Case 1: Inline JWK ClearKey JSON
            if (api.startsWith("{")) {
                JSONObject jwk = new JSONObject(api);
                JSONObject clearKeys = new JSONObject();
                JSONArray keysArr = jwk.optJSONArray("keys");
                if (keysArr != null) {
                    for (int i = 0; i < keysArr.length(); i++) {
                        JSONObject kObj = keysArr.optJSONObject(i);
                        if (kObj == null) continue;
                        String kidB64 = kObj.optString("kid", "").trim();
                        String kB64 = kObj.optString("k", "").trim();
                        if (!kidB64.isEmpty() && !kB64.isEmpty()) {
                            clearKeys.put(bytesToHex(base64Decode(kidB64)), bytesToHex(base64Decode(kB64)));
                        }
                    }
                }
                return new JSONObject()
                        .put("scheme", "clearkey")
                        .put("clearKeyJson", api)
                        .put("clearKeys", clearKeys);
            }

            // Case 2: Remote license URL (Widevine / PlayReady / ClearKey server)
            if (api.startsWith("http://") || api.startsWith("https://")) {
                ParsedUrl licParsed = splitUrl(api);
                String scheme = resolveDrmScheme(schemeRaw, licType, licParsed.url);
                return new JSONObject()
                        .put("scheme", scheme)
                        .put("licenseUrl", licParsed.url)
                        .put("headers", new JSONObject(licParsed.headers));
            }

            // Case 3: Inline hex pairs "kid:key" or "kid1:key1,kid2:key2"
            Map<String, String> pairs = parseClearKeyPairs(api);
            if (!pairs.isEmpty()) {
                return new JSONObject()
                        .put("scheme", "clearkey")
                        .put("clearKeys", new JSONObject(pairs))
                        .put("clearKeyJson", buildClearKeyJson(pairs));
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String resolveDrmScheme(String schemeRaw, String licType, String url) {
        if ("0".equals(schemeRaw) || schemeRaw.contains("clear") || licType.contains("clear")) return "clearkey";
        if ("2".equals(schemeRaw) || schemeRaw.contains("playready") || licType.contains("playready")) return "playready";
        if ("1".equals(schemeRaw) || schemeRaw.contains("widevine") || licType.contains("widevine")) return "widevine";
        if (url.toLowerCase(Locale.ROOT).contains("clearkey")) return "clearkey";
        return "widevine";
    }

    static Map<String, String> parseClearKeyPairs(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) return out;
        String[] chunks = raw.split("[,;\\n\\r]+");
        for (String chunk : chunks) {
            String trimmed = chunk.trim();
            int colon = trimmed.indexOf(':');
            if (colon <= 0 || colon >= trimmed.length() - 1) continue;
            String kid = trimmed.substring(0, colon).trim().replace("-", "").toLowerCase(Locale.ROOT);
            String key = trimmed.substring(colon + 1).trim().replace("-", "").toLowerCase(Locale.ROOT);
            if (kid.matches("[0-9a-f]{16,64}") && key.matches("[0-9a-f]{16,64}")) {
                out.put(kid, key);
            }
        }
        return out;
    }

    static String buildClearKeyJson(Map<String, String> clearKeys) throws JSONException {
        JSONArray keys = new JSONArray();
        for (Map.Entry<String, String> entry : clearKeys.entrySet()) {
            byte[] kidBytes = hexToBytes(entry.getKey());
            byte[] keyBytes = hexToBytes(entry.getValue());
            keys.put(new JSONObject()
                    .put("kty", "oct")
                    .put("kid", base64UrlNoPad(kidBytes))
                    .put("k", base64UrlNoPad(keyBytes)));
        }
        return new JSONObject()
                .put("keys", keys)
                .put("type", "temporary")
                .toString();
    }

    static byte[] hexToBytes(String hex) {
        String clean = hex.replaceAll("[^0-9a-fA-F]", "");
        int len = clean.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) ((Character.digit(clean.charAt(i * 2), 16) << 4)
                    + Character.digit(clean.charAt(i * 2 + 1), 16));
        }
        return data;
    }

    static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }

    static JSONArray parseM3u(String content, String defaultGroup) {
        JSONArray out = new JSONArray();
        if (content == null) return out;
        String[] lines = content.split("\\r?\\n");
        String curName = "";
        String curLogo = "";
        String curGroup = defaultGroup;
        Map<String, String> curHeaders = new LinkedHashMap<>();
        String curLicType = "";
        String curLicKey = "";
        int index = 0;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF:")) {
                curLogo = extractM3uAttr(line, "tvg-logo");
                String grp = extractM3uAttr(line, "group-title");
                curGroup = grp.isEmpty() ? defaultGroup : grp;
                int comma = line.lastIndexOf(',');
                curName = (comma >= 0 && comma + 1 < line.length()) ? line.substring(comma + 1).trim() : ("Canal " + (index + 1));
            } else if (line.startsWith("#EXTVLCOPT:")) {
                String opt = line.substring("#EXTVLCOPT:".length()).trim();
                int eq = opt.indexOf('=');
                if (eq > 0) {
                    String k = opt.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                    String v = opt.substring(eq + 1).trim();
                    if ("http-user-agent".equals(k)) curHeaders.put("User-Agent", v);
                    else if ("http-referrer".equals(k) || "http-referer".equals(k)) curHeaders.put("Referer", v);
                    else if ("http-origin".equals(k)) curHeaders.put("Origin", v);
                    else if ("http-cookie".equals(k)) curHeaders.put("Cookie", v);
                }
            } else if (line.startsWith("#EXTHTTP:")) {
                String rawHttp = line.substring("#EXTHTTP:".length()).trim();
                if (rawHttp.startsWith("{")) {
                    try {
                        curHeaders.putAll(toHeaderMap(new JSONObject(rawHttp)));
                    } catch (Exception ignored) {}
                } else if (!rawHttp.isEmpty()) {
                    curHeaders.put("Cookie", rawHttp);
                }
            } else if (line.startsWith("#KODIPROP:")) {
                String prop = line.substring("#KODIPROP:".length()).trim();
                int eq = prop.indexOf('=');
                if (eq > 0) {
                    String k = prop.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                    String v = prop.substring(eq + 1).trim();
                    if (k.contains("license_type")) curLicType = v;
                    else if (k.contains("license_key")) curLicKey = v;
                }
            } else if (!line.startsWith("#")) {
                try {
                    ParsedUrl parsed = splitUrl(line);
                    Map<String, String> hdr = new LinkedHashMap<>(curHeaders);
                    hdr.putAll(parsed.headers);
                    JSONObject rawObj = new JSONObject()
                            .put("name", curName.isEmpty() ? ("Canal " + (index + 1)) : curName)
                            .put("url", parsed.url)
                            .put("rawUrl", line)
                            .put("headers", new JSONObject(hdr));
                    if (!curLicKey.isEmpty()) {
                        rawObj.put("license_type", curLicType);
                        rawObj.put("license_key", curLicKey);
                    }
                    out.put(new JSONObject()
                            .put("id", "m3u-" + index + "-" + Integer.toHexString(parsed.url.hashCode()))
                            .put("name", rawObj.getString("name"))
                            .put("logo", curLogo)
                            .put("group", curGroup)
                            .put("url", parsed.url)
                            .put("raw", rawObj));
                    index++;
                } catch (Exception ignored) {}
                curName = "";
                curLogo = "";
                curGroup = defaultGroup;
                curHeaders = new LinkedHashMap<>();
                curLicType = "";
                curLicKey = "";
            }
        }
        return out;
    }

    private static String extractM3uAttr(String line, String attr) {
        Matcher m = Pattern.compile(Pattern.quote(attr) + "=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE).matcher(line);
        return m.find() ? m.group(1).trim() : "";
    }

    private static JSONObject findM3uChannel(JSONArray entries, String targetName) {
        String wanted = normalizeLookup(targetName);
        JSONObject partial = null;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject ch = entries.optJSONObject(i);
            if (ch == null) continue;
            String n = normalizeLookup(ch.optString("name", ""));
            if (n.equals(wanted)) return ch;
            if (partial == null && !wanted.isEmpty() && (n.contains(wanted) || wanted.contains(n))) {
                partial = ch;
            }
        }
        return partial;
    }

    private static String normalizeLookup(String s) {
        if (s == null) return "";
        String norm = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return norm.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    static String extractEmbeddedMedia(String html, String pageUrl) {
        return extractEmbeddedMedia(html, pageUrl, "");
    }

    static String extractEmbeddedMedia(String html, String pageUrl, String mediaHost) {
        if (html == null || html.isEmpty()) return null;
        String wantedHost = mediaHost == null ? "" : mediaHost.trim().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        String[] patterns = new String[]{
                "(?:source|file|src|url|hls|mpd|stream)\\s*[\"']?\\s*[:=]\\s*['\"](https?://[^'\"\\s]+\\.(?:m3u8|mpd|mp4|ts|webm|mkv)(?:\\?[^'\"\\s]*)?)['\"]",
                "['\"](https?://[^'\"\\s]+\\.(?:m3u8|mpd)(?:\\?[^'\"\\s]*)?)['\"]",
                "<(?:video|source)[^>]+src=['\"]([^'\"\\s]+)['\"]"
        };
        for (String regex : patterns) {
            Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(html);
            while (m.find()) {
                String found = m.group(1).replace("\\/", "/").replace("&amp;", "&").trim();
                if (found.isEmpty()) continue;
                String abs = resolveUrl(pageUrl, found);
                if (!abs.startsWith("http://") && !abs.startsWith("https://")) continue;
                if (!wantedHost.isEmpty()) {
                    try {
                        String h = URI.create(abs.replace(" ", "%20")).getHost();
                        if (h == null || !h.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "").equals(wantedHost)) continue;
                    } catch (Exception ignored) { continue; }
                }
                return abs;
            }
        }
        return null;
    }

    private static boolean looksLikeHtmlEmbed(String url) {
        String low = url.toLowerCase(Locale.ROOT);
        if (low.contains(".m3u8") || low.contains(".mpd") || low.contains(".mp4") || low.contains(".ts")) return false;
        return low.contains("/embed") || low.endsWith(".html") || low.endsWith(".php") || low.contains("player.php");
    }

    static String inferMime(String url, JSONObject drm) {
        String low = url == null ? "" : url.toLowerCase(Locale.ROOT);
        int q = low.indexOf('?');
        String path = q >= 0 ? low.substring(0, q) : low;
        if (path.endsWith(".mpd") || low.contains(".mpd?")) return "application/dash+xml";
        if (path.endsWith(".m3u8") || low.contains(".m3u8?") || low.contains("m3u8")) return "application/x-mpegURL";
        if (path.endsWith(".mp4")) return "video/mp4";
        if (path.endsWith(".ts")) return "video/mp2t";
        if (drm != null && drm.length() > 0) return "application/dash+xml";
        return "";
    }

    static String originOf(String url) {
        try {
            URI u = URI.create(url);
            if (u.getScheme() == null || u.getHost() == null) return "";
            return u.getScheme() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "");
        } catch (Exception e) {
            return "";
        }
    }

    private static JSONObject mergeHeaders(Object rawHeaders, Map<String, String> extra) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawHeaders instanceof JSONObject) {
            map.putAll(toHeaderMap((JSONObject) rawHeaders));
        } else if (rawHeaders instanceof String) {
            String s = ((String) rawHeaders).trim();
            if (s.startsWith("{")) {
                try { map.putAll(toHeaderMap(new JSONObject(s))); } catch (Exception ignored) {}
            }
        }
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !e.getValue().trim().isEmpty()) {
                    map.put(canonicalHeaderName(e.getKey()), e.getValue().trim());
                }
            }
        }
        return new JSONObject(map);
    }

    private static Map<String, String> mergeHeaderMaps(Map<String, String> a, Map<String, String> b) {
        Map<String, String> out = new LinkedHashMap<>();
        if (a != null) out.putAll(a);
        if (b != null) out.putAll(b);
        return out;
    }

    private static Map<String, String> toHeaderMap(JSONObject obj) {
        Map<String, String> map = new LinkedHashMap<>();
        if (obj == null) return map;
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String v = obj.optString(k, "").trim();
            if (!v.isEmpty()) map.put(canonicalHeaderName(k), v);
        }
        return map;
    }

    private static boolean hasHeaderIgnoreCase(JSONObject headers, String wanted) {
        if (headers == null) return false;
        Iterator<String> keys = headers.keys();
        while (keys.hasNext()) {
            if (keys.next().equalsIgnoreCase(wanted)) return true;
        }
        return false;
    }

    void close() {
        ioPool.shutdownNow();
    }
}
