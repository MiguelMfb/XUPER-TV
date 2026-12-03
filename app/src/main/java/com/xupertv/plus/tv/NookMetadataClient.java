package com.xupertv.plus.tv;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Optional metadata client helper. No personal or external backend URL is bundled by default;
 * when ORIGIN is empty, metadata queries return empty results cleanly while keeping local title
 * normalization and detail parsing helpers available.
 */
final class NookMetadataClient {
    static final String ORIGIN = "";
    private static final long POSITIVE_TTL_MS = 24L * 60 * 60 * 1000;
    private static final long NEGATIVE_TTL_MS = 6L * 60 * 60 * 1000;
    private static final long MIN_SPACING_MS = 300L;
    private static final int MAX_SESSION_CALLS = 160;

    private static final Pattern COMBINING = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NOISE = Pattern.compile("\\b(4k|uhd|fhd|hd|sd|latino|castellano|dual|multi|espanol|subtitulado|sub|extended|uncut|cam|ts|hdr|dolby|atmos|remastered)\\b");
    private static final Pattern YEAR_TOKEN = Pattern.compile("\\b(19|20)\\d{2}\\b");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9 ]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern YT_ID = Pattern.compile("^[A-Za-z0-9_-]{6,20}$");

    private final File cacheDir;
    private final Map<String, CacheEntry> mem = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CompletableFuture<JSONObject>> inflight = new ConcurrentHashMap<>();
    private final Object rateLock = new Object();
    private long lastNetworkAt = 0L;
    private final AtomicInteger sessionCalls = new AtomicInteger(0);

    private static final class CacheEntry {
        final JSONObject data;
        final long expiresAt;
        CacheEntry(JSONObject data, long expiresAt) {
            this.data = data;
            this.expiresAt = expiresAt;
        }
    }

    NookMetadataClient(File rootDir) {
        this.cacheDir = new File(rootDir, "tmdb-meta-v1");
        this.cacheDir.mkdirs();
    }

    static String normalizeTitle(String raw) {
        if (raw == null) return "";
        String s = Normalizer.normalize(raw, Normalizer.Form.NFD);
        s = COMBINING.matcher(s).replaceAll("").toLowerCase(Locale.ROOT);
        s = YEAR_TOKEN.matcher(s).replaceAll(" ");
        s = NOISE.matcher(s).replaceAll(" ");
        s = NON_ALNUM.matcher(s).replaceAll(" ");
        return SPACES.matcher(s).replaceAll(" ").trim();
    }

    static int extractYear(String raw, int fallback) {
        if (fallback > 1900 && fallback < 2100) return fallback;
        if (raw == null) return 0;
        java.util.regex.Matcher m = YEAR_TOKEN.matcher(raw);
        int found = 0;
        while (m.find()) {
            try { found = Integer.parseInt(m.group()); } catch (Exception ignored) {}
        }
        return found;
    }

    JSONObject query(String path, JSONObject data) throws Exception {
        if (ORIGIN.isEmpty()) {
            if ("resolve".equals(path)) return new JSONObject().put("match", JSONObject.NULL);
            if ("home".equals(path)) return new JSONObject().put("lists", new JSONArray());
            return new JSONObject();
        }
        if ("resolve".equals(path)) {
            return resolve(data.optString("kind", "movie"), data.optString("title", ""), data.optInt("year", 0));
        }
        if ("home".equals(path)) {
            return homeSeed(data.optString("kind", "movie"));
        }
        return new JSONObject();
    }

    JSONObject homeSeed(String rawKind) throws Exception {
        final String kind = "series".equals(rawKind) ? "series" : "movie";
        final String key = "home:" + kind;
        return cachedOrFetch(key, POSITIVE_TTL_MS, () -> {
            JSONObject resp = getJson("/api/public/catalog?kind=" + kind + "&offset=0");
            JSONObject body = resp.optJSONObject("data");
            JSONArray rawItems = body != null ? body.optJSONArray("items") : null;
            JSONArray items = new JSONArray();
            if (rawItems != null) {
                int limit = Math.min(rawItems.length(), 60);
                for (int i = 0; i < limit; i++) {
                    JSONObject row = rawItems.optJSONObject(i);
                    if (row == null) continue;
                    String title = row.optString("name", "").trim();
                    if (title.isEmpty()) continue;
                    items.put(new JSONObject()
                        .put("title", title)
                        .put("year", row.optString("year", ""))
                        .put("rating", row.optDouble("rating", 0.0)));
                }
            }
            JSONArray lists = new JSONArray();
            if (items.length() > 0) {
                lists.put(new JSONObject().put("name", "Estrenos").put("items", items));
            }
            return new JSONObject().put("lists", lists);
        });
    }

    JSONObject resolve(String rawKind, String rawTitle, int rawYear) throws Exception {
        final String kind = "series".equals(rawKind) ? "series" : "movie";
        final String clean = normalizeTitle(rawTitle);
        if (clean.length() < 2) return new JSONObject().put("match", JSONObject.NULL);
        final int year = extractYear(rawTitle, rawYear);
        final String key = "resolve:" + kind + ":" + clean + ":" + (year > 0 ? year : 0);
        return cachedOrFetch(key, POSITIVE_TTL_MS, () -> {
            String encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20");
            JSONObject search = getJson("/api/public/catalog?kind=" + kind + "&query=" + encoded);
            JSONObject data = search.optJSONObject("data");
            JSONArray items = data != null ? data.optJSONArray("items") : null;
            JSONObject chosen = pickBest(items, clean, year);
            if (chosen == null) {
                // Retry once with first 3 words if title had a subtitle (e.g. "Avatar: Fuego y ceniza")
                String[] words = clean.split(" ");
                if (words.length > 3) {
                    String shorter = words[0] + " " + words[1] + " " + words[2];
                    JSONObject retry = getJson("/api/public/catalog?kind=" + kind + "&query=" + URLEncoder.encode(shorter, "UTF-8").replace("+", "%20"));
                    JSONObject retryData = retry.optJSONObject("data");
                    chosen = pickBest(retryData != null ? retryData.optJSONArray("items") : null, clean, year);
                }
            }
            if (chosen == null) return new JSONObject().put("match", JSONObject.NULL);
            String ref = chosen.optString("id", "");
            if (!ref.matches("[ms][0-9]+")) return new JSONObject().put("match", JSONObject.NULL);
            JSONObject detail = getJson("/api/public/detail?ref=" + ref);
            JSONObject d = detail.optJSONObject("data");
            if (d == null) return new JSONObject().put("match", JSONObject.NULL);
            JSONObject match = normalizeDetail(d, kind);
            return new JSONObject().put("match", match == null ? JSONObject.NULL : match);
        });
    }

    static JSONObject pickBest(JSONArray items, String cleanTitle, int year) {
        if (items == null || items.length() == 0) return null;
        String[] targetTokens = cleanTitle.split(" ");
        JSONObject best = null;
        double bestScore = -1.0;
        int count = Math.min(items.length(), 30);
        for (int i = 0; i < count; i++) {
            JSONObject row = items.optJSONObject(i);
            if (row == null) continue;
            String candidateName = normalizeTitle(row.optString("name", ""));
            if (candidateName.isEmpty()) continue;
            int candYear = extractYear(row.optString("name", ""), row.optString("year", "").matches("\\d{4}") ? Integer.parseInt(row.optString("year")) : 0);
            double score = 0.0;
            if (candidateName.equals(cleanTitle)) {
                score = 100.0;
            } else if (candidateName.startsWith(cleanTitle + " ") || cleanTitle.startsWith(candidateName + " ")) {
                score = 72.0;
            } else {
                Set<String> candSet = new HashSet<>(Arrays.asList(candidateName.split(" ")));
                int overlap = 0;
                for (String t : targetTokens) if (t.length() >= 2 && candSet.contains(t)) overlap++;
                double ratio = targetTokens.length == 0 ? 0.0 : (double) overlap / Math.max(targetTokens.length, candSet.size());
                if (ratio < 0.6) continue;
                score = ratio * 65.0;
            }
            if (year > 0 && candYear > 0) {
                int diff = Math.abs(year - candYear);
                if (diff == 0) score += 25.0;
                else if (diff == 1) score += 14.0;
                else if (diff > 3) score -= 25.0;
            }
            score += Math.min(5.0, row.optDouble("rating", 0.0) * 0.4);
            if (score > bestScore) {
                bestScore = score;
                best = row;
            }
        }
        return bestScore >= 48.0 ? best : null;
    }

    static JSONObject normalizeDetail(JSONObject d, String kind) throws Exception {
        JSONObject meta = d.optJSONObject("meta");
        JSONObject info = d.optJSONObject("info");
        if (meta == null && info == null) return null;
        JSONObject out = new JSONObject();
        out.put("kind", kind);
        if (meta != null) {
            if (meta.optInt("id", 0) > 0) out.put("id", meta.optInt("id"));
            putIfNotBlank(out, "title", meta.optString("title"));
            putIfNotBlank(out, "plot", meta.optString("plot"));
            putIfNotBlank(out, "tagline", meta.optString("tagline"));
            putIfNotBlank(out, "poster", meta.optString("poster"));
            putIfNotBlank(out, "backdrop", meta.optString("backdrop"));
            putIfNotBlank(out, "logo", meta.optString("logo", meta.optString("logoUrl")));
            putIfNotBlank(out, "year", meta.optString("year"));
            putIfNotBlank(out, "director", meta.optString("director"));
            if (meta.optInt("duration", 0) > 0) out.put("duration", meta.optInt("duration"));
            if (meta.optDouble("rating", 0.0) > 0.0) out.put("rating", meta.optDouble("rating"));
            JSONArray genres = meta.optJSONArray("genres");
            if (genres != null && genres.length() > 0) {
                out.put("genres", genres);
                StringBuilder joined = new StringBuilder();
                for (int i = 0; i < genres.length(); i++) {
                    String g = genres.optString(i).trim();
                    if (!g.isEmpty()) {
                        if (joined.length() > 0) joined.append(" · ");
                        joined.append(g);
                    }
                }
                if (joined.length() > 0) out.put("genre", joined.toString());
            }
            JSONArray cast = meta.optJSONArray("cast");
            if (cast != null && cast.length() > 0) out.put("cast", cast);
        }
        if (info != null) {
            if (out.optString("plot").isEmpty()) putIfNotBlank(out, "plot", info.optString("plot"));
            if (out.optString("genre").isEmpty()) putIfNotBlank(out, "genre", info.optString("genre"));
            if (out.optString("director").isEmpty()) putIfNotBlank(out, "director", info.optString("director"));
            putIfNotBlank(out, "releasedate", info.optString("releasedate"));
            if (!out.has("cast")) putIfNotBlank(out, "cast", info.optString("cast"));
        }
        // Build unified YouTube trailers list from meta.trailers + info.youtube_trailer (deduplicated).
        JSONArray trailers = new JSONArray();
        Set<String> seenKeys = new LinkedHashSet<>();
        if (meta != null && meta.optJSONArray("trailers") != null) {
            JSONArray rawTrailers = meta.optJSONArray("trailers");
            for (int i = 0; i < rawTrailers.length(); i++) {
                JSONObject t = rawTrailers.optJSONObject(i);
                if (t == null) continue;
                String ytKey = extractYoutubeKey(t.optString("key", t.optString("url", "")));
                if (!ytKey.isEmpty() && seenKeys.add(ytKey)) {
                    trailers.put(new JSONObject()
                        .put("name", t.optString("name", "Tráiler oficial"))
                        .put("key", ytKey)
                        .put("url", "https://www.youtube.com/watch?v=" + ytKey));
                }
            }
        }
        if (info != null) {
            String fallbackKey = extractYoutubeKey(info.optString("youtube_trailer", ""));
            if (!fallbackKey.isEmpty() && seenKeys.add(fallbackKey)) {
                trailers.put(new JSONObject()
                    .put("name", "Tráiler oficial")
                    .put("key", fallbackKey)
                    .put("url", "https://www.youtube.com/watch?v=" + fallbackKey));
            }
        }
        if (trailers.length() > 0) out.put("trailers", trailers);
        return out.length() > 1 ? out : null;
    }

    static String extractYoutubeKey(String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        if (YT_ID.matcher(v).matches()) return v;
        try {
            URI u = new URI(v);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (host.equals("youtu.be")) {
                String seg = u.getPath() == null ? "" : u.getPath().replaceFirst("^/", "");
                return YT_ID.matcher(seg).matches() ? seg : "";
            }
            if (host.endsWith("youtube.com")) {
                String q = u.getQuery();
                if (q != null) {
                    for (String part : q.split("&")) {
                        if (part.startsWith("v=")) {
                            String id = part.substring(2);
                            if (YT_ID.matcher(id).matches()) return id;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static void putIfNotBlank(JSONObject out, String key, String value) throws Exception {
        if (value != null && !value.trim().isEmpty()) out.put(key, value.trim());
    }

    private interface Loader { JSONObject load() throws Exception; }

    private JSONObject cachedOrFetch(String key, long ttlMs, Loader loader) throws Exception {
        long now = System.currentTimeMillis();
        CacheEntry hit = mem.get(key);
        if (hit != null && hit.expiresAt > now) {
            return new JSONObject(hit.data.toString());
        }
        File diskFile = diskFileFor(key);
        if (diskFile.isFile()) {
            try {
                JSONObject saved = new JSONObject(readFile(diskFile));
                long exp = saved.optLong("_exp", 0L);
                if (exp > now) {
                    JSONObject payload = saved.optJSONObject("payload");
                    if (payload != null) {
                        putMemory(key, payload, exp);
                        return new JSONObject(payload.toString());
                    }
                }
            } catch (Exception ignored) {
                diskFile.delete();
            }
        }

        CompletableFuture<JSONObject> created = new CompletableFuture<>();
        CompletableFuture<JSONObject> existing = inflight.putIfAbsent(key, created);
        if (existing != null) {
            return new JSONObject(existing.get(15, TimeUnit.SECONDS).toString());
        }
        try {
            JSONObject fresh = loader.load();
            boolean isNegative = fresh.has("match") && fresh.isNull("match");
            long exp = System.currentTimeMillis() + (isNegative ? NEGATIVE_TTL_MS : ttlMs);
            putMemory(key, fresh, exp);
            writeDisk(diskFile, fresh, exp);
            created.complete(fresh);
            return new JSONObject(fresh.toString());
        } catch (Exception e) {
            created.completeExceptionally(e);
            throw e;
        } finally {
            inflight.remove(key, created);
        }
    }

    private void putMemory(String key, JSONObject value, long exp) {
        if (mem.size() > 200) {
            Iterator<String> it = mem.keySet().iterator();
            for (int i = 0; i < 40 && it.hasNext(); i++) {
                it.next();
                it.remove();
            }
        }
        mem.put(key, new CacheEntry(value, exp));
    }

    private File diskFileFor(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(32);
            for (int i = 0; i < 16; i++) hex.append(String.format(Locale.ROOT, "%02x", hash[i]));
            return new File(cacheDir, hex + ".json");
        } catch (Exception e) {
            return new File(cacheDir, Integer.toHexString(key.hashCode()) + ".json");
        }
    }

    private static String readFile(File file) throws IOException {
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > 512 * 1024) throw new IOException("Cache demasiado grande");
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    private static void writeDisk(File file, JSONObject payload, long exp) {
        try {
            JSONObject wrapper = new JSONObject().put("_exp", exp).put("payload", payload);
            File tmp = new File(file.getPath() + ".tmp");
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(wrapper.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(file)) {
                file.delete();
                tmp.renameTo(file);
            }
        } catch (Exception ignored) {}
    }

    private JSONObject getJson(String path) throws Exception {
        if (sessionCalls.incrementAndGet() > MAX_SESSION_CALLS) {
            throw new IOException("Límite de consultas de metadatos de esta sesión alcanzado.");
        }
        synchronized (rateLock) {
            long wait = (lastNetworkAt + MIN_SPACING_MS) - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(wait);
            lastNetworkAt = System.currentTimeMillis();
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(ORIGIN + path).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "XUPER-TV-Plus/0.2");
        try {
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (out.size() + n > 1024 * 1024) throw new IOException("Respuesta demasiado grande");
                    out.write(buf, 0, n);
                }
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally {
            conn.disconnect();
        }
    }
}
