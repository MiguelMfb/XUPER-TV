package com.xupertv.plus.tv;
import org.json.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.*;
import java.io.*;
import java.net.URLEncoder;
import java.nio.*;
import java.nio.charset.StandardCharsets;

final class XuperStreams {
    final XuperPortal portal;
    final XuperCatalog catalog;
    final XuperMediaProxy proxy = new XuperMediaProxy();
    final Map<String, String> prepared = new ConcurrentHashMap<>();
    final Map<String, Long> expires = new ConcurrentHashMap<>();
    final Map<String, AtomicInteger> rotation = new ConcurrentHashMap<>();
    private JSONArray slbCache;
    private long slbExpires;

    XuperStreams(XuperPortal portal, XuperCatalog catalog) {
        this.portal = portal;
        this.catalog = catalog;
    }

    synchronized void clearCache() {
        prepared.clear();
        expires.clear();
        rotation.clear();
        slbCache = null;
        slbExpires = 0;
    }

    synchronized void invalidate(String key) {
        prepared.remove(key);
        expires.remove(key);
        rotation.computeIfAbsent(key, k -> new AtomicInteger(0)).incrementAndGet();
        slbCache = null;
        slbExpires = 0;
    }

    static String encodePathSegments(String media) {
        if (media == null || media.isEmpty()) return "";
        String[] parts = media.split("/", -1);
        StringBuilder sb = new StringBuilder(media.length() + 16);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            try {
                sb.append(URLEncoder.encode(parts[i], "UTF-8").replace("+", "%20").replace("%2E", "."));
            } catch (UnsupportedEncodingException e) {
                sb.append(parts[i]);
            }
        }
        return sb.toString();
    }

    private JSONArray slbCdns() throws Exception {
        long now = System.currentTimeMillis();
        if (slbCache != null && slbExpires > now) return slbCache;
        JSONObject slb = portal.call("v14/getSlbInfo", new JSONObject()
            .put("hasPay", "0").put("userIdentity", "1").put("type", "merge")
            .put("appVer", XuperPortal.VERSION).put("lang", "es").put("encMediaSupported", 1)
            .put("liveCodeList", new JSONArray().put("masnew_live"))
            .put("appParams", "").put("reserve1", "02:00:00:00:00:00").put("pipFlag", "0"));
        JSONArray cdns = XuperCatalog.array(slb, "cdn_list");
        if (cdns.length() > 0) {
            slbCache = cdns;
            slbExpires = now + 90000;
        }
        return cdns;
    }

    static String sign(String token, long moment) {
        byte[] salt = {115, 97, 108, 116, 51, 51, 51, 51, 61, 52, (byte) 152, 13, 10, 21, 50, (byte) 201, (byte) 195, (byte) 130, 23, 8, (byte) 192};
        byte[] message = ("token=" + token + "&sign2_method=sign_o3&instance=0&start_moment=" + moment).getBytes(StandardCharsets.UTF_8);
        int size = message.length + salt.length;
        byte[] bytes = new byte[((size + 9 + 63) / 64) * 64];
        System.arraycopy(message, 0, bytes, 0, message.length);
        System.arraycopy(salt, 0, bytes, message.length, salt.length);
        bytes[size] = (byte) 128;
        ByteBuffer input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        input.putLong(bytes.length - 8, (long) size * 8);
        int[] k = new int[64];
        for (int i = 0; i < 64; i++) k[i] = (int) (long) (Math.abs(Math.sin(i + 1)) * 4294967296.0);
        k[42] = 0xd46f3085; k[45] = 0xe6bd99e5; k[54] = 0xffecc47d; k[62] = 0x2da7d2bb;
        int[] shifts = {7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21};
        int[] round = {10, 11, 12, 13, 14, 15, 6, 7, 8, 9, 0, 1, 2, 3, 4, 5};
        int[] state = {0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476};
        for (int offset = 0; offset < bytes.length; offset += 64) {
            int[] words = new int[16];
            for (int j = 0; j < 16; j++) words[j] = input.getInt(offset + j * 4);
            int a = state[0], b = state[1], c = state[2], d = state[3];
            for (int i = 0; i < 64; i++) {
                int f, g;
                if (i < 16) { f = (b & c) | (~b & d); g = round[i]; }
                else if (i < 32) { f = (d & b) | (~d & c); g = (5 * i + 1) % 16; }
                else if (i < 48) { f = b ^ c ^ d; g = (3 * i + 5) % 16; }
                else { f = c ^ (b | ~d); g = 7 * i % 16; }
                int sum = f + a + k[i] + words[g];
                a = d; d = c; c = b;
                b += Integer.rotateLeft(sum, shifts[i / 16 * 4 + i % 4]);
            }
            state[0] += a; state[1] += b; state[2] += c; state[3] += d;
        }
        ByteBuffer output = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        for (int value : state) output.putInt(value);
        return XuperCrypto.hex(output.array());
    }

    synchronized String stream(String kind, String id) throws Exception {
        String key = kind + ":" + id;
        String cached = prepared.get(key);
        if (cached != null && expires.getOrDefault(key, 0L) > System.currentTimeMillis()) return cached;

        portal.beginForeground();
        try {
            int attemptOffset = rotation.computeIfAbsent(key, k -> new AtomicInteger(0)).get();
            String raw = catalog.raw(id);
            JSONObject play;
            String license = "", media = "";
            if (kind.equals("live")) {
                play = portal.call("v4/startPlayLive", new JSONObject().put("channelCode", raw).put("columnId", 0).put("type", "1"));
                JSONArray addresses = XuperCatalog.array(play, "liveAddressList");
                List<JSONObject> validAddresses = new ArrayList<>();
                for (int i = 0; i < addresses.length(); i++) {
                    JSONObject row = addresses.getJSONObject(i);
                    if (!row.optString("license").isEmpty()) validAddresses.add(row);
                }
                if (!validAddresses.isEmpty()) {
                    JSONObject chosen = validAddresses.get(attemptOffset % validAddresses.size());
                    license = chosen.getString("license");
                    media = chosen.optString("playCode", raw);
                    if (media.isEmpty()) media = raw;
                }
            } else {
                String parent = kind.equals("series") ? catalog.episodeParents.getOrDefault(id, "") : "";
                play = portal.call("v10/startPlayVOD", new JSONObject().put("contentId", raw).put("seriesContentId", parent).put("startTime", 0).put("type", "1").put("columnId", 0).put("authType", ""));
                JSONObject episode = XuperCatalog.object(play.optJSONArray("episodeList"), 0);
                if (episode == null) throw new IOException("El portal no devolvió pistas autorizadas.");
                List<JSONObject> tracks = new ArrayList<>();
                JSONArray groups = XuperCatalog.array(episode, "totalMovieList");
                for (int i = 0; i < groups.length(); i++) {
                    JSONArray list = XuperCatalog.array(groups.getJSONObject(i), "movieList");
                    for (int j = 0; j < list.length(); j++) tracks.add(list.getJSONObject(j));
                }
                tracks.sort(Comparator.comparingInt(t -> {
                    String codec = t.optString("encodeFormat").toLowerCase(Locale.ROOT);
                    return codec.contains("264") || codec.contains("avc") ? 0 : 1;
                }));
                for (JSONObject track : tracks) {
                    JSONArray licenses = XuperCatalog.array(track, "licenseList");
                    for (int j = 0; j < licenses.length(); j++) {
                        String value = licenses.getJSONObject(j).optString("license");
                        if (!value.isEmpty()) {
                            license = value;
                            media = track.optString("contentId") + "_media." + (track.optString("videoFormat").equalsIgnoreCase("ts") ? "ts" : "mp4");
                            break;
                        }
                    }
                    if (!license.isEmpty()) break;
                }
            }
            if (license.isEmpty() || media.isEmpty()) throw new IOException("El servicio no entregó una pista autorizada.");

            JSONArray cdns = slbCdns();
            List<String[]> candidates = new ArrayList<>();
            for (int i = 0; i < cdns.length(); i++) {
                JSONObject cdn = cdns.getJSONObject(i);
                if (!cdn.optString("tag").equals(kind.equals("live") ? "live" : "vod")) continue;
                JSONArray urls = XuperCatalog.array(cdn, "url_list");
                for (int j = 0; j < urls.length(); j++) {
                    JSONObject entry = urls.getJSONObject(j);
                    String auth = entry.optString("url");
                    if (!entry.optString("sign_type").equals("cfl") && !auth.contains("sign_type=cfl")) continue;
                    if (!kind.equals("live") && !entry.optString("tag").equals("free")) continue;
                    if (kind.equals("live")) {
                        Matcher token = Pattern.compile("token=([0-9a-fA-F]{32})").matcher(auth);
                        if (!token.find()) continue;
                        long moment = System.currentTimeMillis();
                        auth += "&sign2_method=sign_o3&instance=0&start_moment=" + moment + "&sign2=" + sign(token.group(1), moment);
                    }
                    String base = cdn.optString("main_addr");
                    if (base.isEmpty()) continue;
                    if (!base.contains("://")) base = "https://" + base;
                    while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
                    if (kind.equals("live")) {
                        java.net.URL address = new java.net.URL(base);
                        base = "http://" + address.getAuthority();
                    }
                    String encodedMedia = encodePathSegments(media);
                    String upstream = base + "/" + (kind.equals("live") ? "live/" + encodedMedia + ".m3u8" : "vod/" + encodedMedia);
                    candidates.add(new String[]{upstream, auth});
                }
            }
            if (candidates.isEmpty()) throw new IOException("El servicio no devolvió un origen compatible.");

            String[] picked = candidates.get(attemptOffset % candidates.size());
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Auth", picked[1]);
            headers.put("Content-License", license);
            headers.put("User-Agent", "Ranger/4.9.4-17294ac0");
            headers.put("App", XuperPortal.APP);
            headers.put("App-Version", XuperPortal.VERSION);
            if (kind.equals("live")) headers.put("X-Buffer", "0");
            String local = proxy.register(picked[0], headers);
            prepared.put(key, local);
            expires.put(key, System.currentTimeMillis() + (kind.equals("live") ? 60000L : 120000L));
            return local;
        } finally {
            portal.endForeground();
        }
    }
}
