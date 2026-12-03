package com.xupertv.plus.tv;

import org.json.*;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.Assert.*;

public class GeeSportsClientTest {

    private static byte[] aesEncrypt(byte[] plain, byte[] key, String iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv.getBytes(StandardCharsets.ISO_8859_1)));
        return c.doFinal(plain);
    }

    @Test
    public void decodePayloadSupportsPlainJsonAndAllThreeAesModes() throws Exception {
        String sample = "[{\"event\":{\"teamAName\":\"Real Madrid\",\"teamBName\":\"Barcelona\"}}]";

        // Plain JSON
        Object plain = GeeSportsClient.decodePayload(sample);
        assertTrue(plain instanceof JSONArray);
        assertEquals(1, ((JSONArray) plain).length());

        // Attempt 1: AES(NATIVE_KEY, "bkmlmKnk9i5Khs9n") -> b64 -> reverse -> swapPairs -> b64
        byte[] enc1 = aesEncrypt(sample.getBytes(StandardCharsets.UTF_8), GeeSportsClient.NATIVE_KEY, "bkmlmKnk9i5Khs9n");
        String b64_1 = Base64.getEncoder().encodeToString(enc1);
        String wrapped1 = Base64.getEncoder().encodeToString(
                GeeSportsClient.swapPairs(GeeSportsClient.reverse(b64_1)).getBytes(StandardCharsets.UTF_8)
        );
        Object out1 = GeeSportsClient.decodePayload(wrapped1);
        assertTrue(out1 instanceof JSONArray);
        assertEquals("Real Madrid", ((JSONArray) out1).getJSONObject(0).getJSONObject("event").getString("teamAName"));

        // Attempt 2: b64 -> reverse -> swapPairs -> AES(NATIVE_KEY, "9Kkmbnli5hKsNm9k") -> b64
        String inner2 = GeeSportsClient.swapPairs(GeeSportsClient.reverse(
                Base64.getEncoder().encodeToString(sample.getBytes(StandardCharsets.UTF_8))
        ));
        byte[] enc2 = aesEncrypt(inner2.getBytes(StandardCharsets.UTF_8), GeeSportsClient.NATIVE_KEY, "9Kkmbnli5hKsNm9k");
        Object out2 = GeeSportsClient.decodePayload(Base64.getEncoder().encodeToString(enc2));
        assertTrue(out2 instanceof JSONArray);
        assertEquals("Barcelona", ((JSONArray) out2).getJSONObject(0).getJSONObject("event").getString("teamBName"));

        // Attempt 3: AES("l9K5bT5xC1wP7pK1", "k5K4nN7oU8hL6l19") -> b64
        byte[] enc3 = aesEncrypt(
                sample.getBytes(StandardCharsets.UTF_8),
                "l9K5bT5xC1wP7pK1".getBytes(StandardCharsets.ISO_8859_1),
                "k5K4nN7oU8hL6l19"
        );
        Object out3 = GeeSportsClient.decodePayload(Base64.getEncoder().encodeToString(enc3));
        assertTrue(out3 instanceof JSONArray);
        assertEquals(1, ((JSONArray) out3).length());
    }

    @Test
    public void normalizeEventsComputesStatusesSortsLiveFirstAndMapsSpanishCategories() throws Exception {
        long now = GeeSportsClient.parseEventDate("15/06/2026", "20:30");
        JSONArray raw = new JSONArray()
                .put(new JSONObject().put("event", new JSONObject()
                        .put("visible", true).put("teamAName", "A").put("teamBName", "B")
                        .put("category", "Basketball").put("date", "15/06/2026").put("time", "22:00")
                        .put("links", "streams/b.txt")))
                .put(new JSONObject().put("event", new JSONObject()
                        .put("visible", true).put("teamAName", "Colombia").put("teamBName", "Argentina")
                        .put("category", "Football").put("date", "15/06/2026").put("time", "20:00")
                        .put("end_date", "15/06/2026").put("end_time", "22:00")
                        .put("links", "streams/live.txt")))
                .put(new JSONObject().put("event", new JSONObject()
                        .put("visible", false).put("teamAName", "Hidden").put("teamBName", "Match")
                        .put("category", "Football").put("date", "15/06/2026").put("time", "20:00")));

        JSONObject logos = new JSONObject().put("Football", "https://cdn.example/f.png");
        JSONArray events = GeeSportsClient.normalizeEvents(raw, logos, "https://hello-how.pages.dev/", now);
        assertEquals(2, events.length());
        assertEquals("live", events.getJSONObject(0).getString("status"));
        assertEquals("Colombia vs Argentina", events.getJSONObject(0).getString("title"));
        assertEquals("Fútbol", events.getJSONObject(0).getString("categoryLabel"));
        assertEquals("https://hello-how.pages.dev/streams/live.txt", events.getJSONObject(0).getString("links"));
        assertEquals("upcoming", events.getJSONObject(1).getString("status"));
        assertEquals("Baloncesto", events.getJSONObject(1).getString("categoryLabel"));

        // Verify empty end_time returns 0 (does NOT stretch to +24h live!) and transitions ended after 2h
        assertEquals(0L, GeeSportsClient.parseEventDate("15/06/2026", ""));
        long startOnly = GeeSportsClient.parseEventDate("15/06/2026", "18:00");
        assertEquals("upcoming", GeeSportsClient.computeEventStatus(startOnly, 0L, startOnly - 60_000L));
        assertEquals("live", GeeSportsClient.computeEventStatus(startOnly, 0L, startOnly + 30 * 60_000L));
        assertEquals("ended", GeeSportsClient.computeEventStatus(startOnly, 0L, startOnly + 3 * 3600_000L));

        // Verify LIVE events sort most-recently-started FIRST (exact original GeeSports APK ed/f.java order!)
        JSONArray twoLive = new JSONArray()
                .put(new JSONObject().put("event", new JSONObject()
                        .put("visible", true).put("teamAName", "Older").put("teamBName", "Match")
                        .put("category", "Football").put("date", "15/06/2026").put("time", "18:20:00")
                        .put("end_date", "15/06/2026").put("end_time", "22:55:00")))
                .put(new JSONObject().put("event", new JSONObject()
                        .put("visible", true).put("teamAName", "Newer").put("teamBName", "Match")
                        .put("category", "Football").put("date", "15/06/2026").put("time", "20:15:00")
                        .put("end_date", "15/06/2026").put("end_time", "22:55:00")));
        JSONArray sortedLive = GeeSportsClient.normalizeEvents(twoLive, logos, "https://hello-how.pages.dev/", now);
        assertEquals("Newer vs Match", sortedLive.getJSONObject(0).getString("title"));
        assertEquals("Older vs Match", sortedLive.getJSONObject(1).getString("title"));
    }

    @Test
    public void splitUrlAndDrmParsersHandlePipeHeadersClearKeyAndWidevine() throws Exception {
        GeeSportsClient.ParsedUrl parsed = GeeSportsClient.splitUrl(
                "https://cdn.example.com/live/index.mpd|Referer=https%3A%2F%2Fplayer.example%2F&User-Agent=CustomUA&Origin=https%3A%2F%2Fplayer.example"
        );
        assertEquals("https://cdn.example.com/live/index.mpd", parsed.url);
        assertEquals("https://player.example/", parsed.headers.get("Referer"));
        assertEquals("CustomUA", parsed.headers.get("User-Agent"));
        assertEquals("https://player.example", parsed.headers.get("Origin"));

        // ClearKey hex kid:key
        JSONObject ckRaw = new JSONObject()
                .put("api", "00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100")
                .put("scheme", 0);
        JSONObject ckDrm = GeeSportsClient.parseDrm(ckRaw);
        assertNotNull(ckDrm);
        assertEquals("clearkey", ckDrm.getString("scheme"));
        assertEquals("ffeeddccbbaa99887766554433221100", ckDrm.getJSONObject("clearKeys").getString("00112233445566778899aabbccddeeff"));
        JSONObject ckJson = new JSONObject(ckDrm.getString("clearKeyJson"));
        assertEquals(1, ckJson.getJSONArray("keys").length());
        assertEquals("temporary", ckJson.getString("type"));

        // Widevine remote license URL
        JSONObject wvRaw = new JSONObject()
                .put("api", "https://lic.example.com/wv|Authorization=Bearer%20tok")
                .put("scheme", 1);
        JSONObject wvDrm = GeeSportsClient.parseDrm(wvRaw);
        assertNotNull(wvDrm);
        assertEquals("widevine", wvDrm.getString("scheme"));
        assertEquals("https://lic.example.com/wv", wvDrm.getString("licenseUrl"));
        assertEquals("Bearer tok", wvDrm.getJSONObject("headers").getString("Authorization"));

        // ResolvedSource.sports validation
        ResolvedSource src = ResolvedSource.sports(new JSONObject()
                .put("url", parsed.url)
                .put("mime", "application/dash+xml")
                .put("headers", new JSONObject(parsed.headers))
                .put("drm", ckDrm));
        assertTrue(src.hasDrm());
        assertEquals("clearkey", src.drmScheme);
        assertEquals(1, src.drmClearKeys.size());
    }

    @Test
    public void spDecoderM3uParserAndEmbedExtractorWork() throws Exception {
        // SP decoder: rot=3 (letter-only Caesar rotation matching backend.cjs!)
        String targetJson = "{\"playback_url\":\"https://cdn.example/live.m3u8\"}";
        StringBuilder shifted = new StringBuilder();
        for (int i = 0; i < targetJson.length(); i++) {
            char ch = targetJson.charAt(i);
            if (ch >= 'a' && ch <= 'z') shifted.append((char) (((ch - 'a' + 3) % 26) + 'a'));
            else if (ch >= 'A' && ch <= 'Z') shifted.append((char) (((ch - 'A' + 3) % 26) + 'A'));
            else shifted.append(ch);
        }
        String encoded = GeeSportsClient.reverse(Base64.getEncoder().encodeToString(("3|" + shifted).getBytes(StandardCharsets.UTF_8)));
        JSONObject sp = GeeSportsClient.decodeSpPayload(encoded);
        assertEquals("https://cdn.example/live.m3u8", sp.getString("playback_url"));

        // M3U parser with EXTVLCOPT + EXTHTTP + KODIPROP
        String m3u = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-logo=\"https://img.example/espn.png\" group-title=\"Deportes\",ESPN HD\n"
                + "#EXTVLCOPT:http-referrer=https://ref.example/\n"
                + "#EXTHTTP:{\"Cookie\":\"sid=abc123\"}\n"
                + "#KODIPROP:inputstream.adaptive.license_type=clearkey\n"
                + "#KODIPROP:inputstream.adaptive.license_key=00112233445566778899aabbccddeeff:11223344556677889900aabbccddeeff\n"
                + "https://stream.example/espn.mpd\n";
        JSONArray channels = GeeSportsClient.parseM3u(m3u, "Fallback");
        assertEquals(1, channels.length());
        assertEquals("ESPN HD", channels.getJSONObject(0).getString("name"));
        assertEquals("https://ref.example/", channels.getJSONObject(0).getJSONObject("raw").getJSONObject("headers").getString("Referer"));
        assertEquals("sid=abc123", channels.getJSONObject(0).getJSONObject("raw").getJSONObject("headers").getString("Cookie"));

        // JSON playlist parser
        JSONArray jpl = GeeSportsClient.parseJsonPlaylist(
                new JSONArray().put(new JSONObject().put("name", "Win Sports+").put("link", "https://cdn.example/win.m3u8").put("referer", "https://win.example/")),
                "Colombia"
        );
        assertEquals(1, jpl.length());
        assertEquals("Win Sports+", jpl.getJSONObject(0).getString("name"));

        // Embed HTML extraction & WebView URL matcher
        String html = "<script>new Clappr.Player({source: 'https://live.example/hls/match.m3u8?token=abc'});</script>";
        assertEquals("https://live.example/hls/match.m3u8?token=abc", GeeSportsClient.extractEmbeddedMedia(html, "https://embed.example/p"));
        assertTrue(SportsEmbedResolver.isMediaUrl("https://cdn.example/live/playlist.m3u8?token=1", ""));
        assertTrue(SportsEmbedResolver.isMediaUrl("https://cdn.example/dash/cenc.mpd", "cdn.example"));
        assertFalse(SportsEmbedResolver.isMediaUrl("https://cdn.example/app.js", ""));
    }
}
