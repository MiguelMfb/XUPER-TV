package com.xupertv.plus.tv;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.Assert.*;

public class XuperPortalTest {
    @Test public void matchesCurrentProtocolCipherVector() throws Exception {
        // Independent des-ede3 vector containing synthetic data only.
        String plain = "{\"name\":\"Acción · Niño\",\"pageNum\":2}";
        String encrypted = "625856506269335966366354516b725a352f6765684d4977684a7444466b39334e647042322f5a47537642684b506c4d7462303867773d3d";
        assertEquals(encrypted, XuperCrypto.encode(new JSONObject(plain)));
        assertEquals("Acción · Niño", XuperCrypto.decode(encrypted).getString("name"));
        assertEquals(2, XuperCrypto.decode(encrypted).getInt("pageNum"));
    }

    @Test public void currentWireProtocolActivatesAndReusesOwnSession() throws Exception {
        List<Gateway> requests = new ArrayList<>();
        XuperPortal portal = new XuperPortal(url -> {
            Gateway gateway = new Gateway(url, false);
            requests.add(gateway);
            return gateway;
        });
        assertTrue(portal.call("getNextColumns", new JSONObject()).getBoolean("ok"));
        assertTrue(portal.call("getNextColumns", new JSONObject()).getBoolean("ok"));
        assertEquals(4, requests.size());
        assertEquals("/api/portalCore/v3/snToken", requests.get(0).getURL().getPath());
        assertEquals("/api/portalCore/v8/active", requests.get(1).getURL().getPath());
        Set<String> traces = new HashSet<>();
        for (Gateway request : requests) {
            assertEquals("edastu.udigkkrc.com", request.getURL().getHost());
            assertEquals("https", request.getURL().getProtocol());
            assertTrue(request.disconnected);
            assertTrue(traces.add(request.getRequestProperty("X-Request-Trace")));
        }
    }

    @Test public void unsupportedProtocolStopsWithoutRenewalOrHostRotation() throws Exception {
        List<Gateway> requests = new ArrayList<>();
        XuperPortal portal = new XuperPortal(url -> {
            Gateway gateway = new Gateway(url, true);
            requests.add(gateway);
            return gateway;
        });
        try {
            portal.call("getNextColumns", new JSONObject());
            fail("Expected protocol rejection");
        } catch (XuperPortal.PortalException expected) {
            assertEquals("portal200001", expected.code);
            assertTrue(expected.getMessage().contains("portal200001"));
        }
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).disconnected);
    }

    private static final class Gateway extends HttpURLConnection {
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
        final boolean refused;
        boolean disconnected;

        Gateway(URL url, boolean refused) {
            super(url);
            this.refused = refused;
        }

        @Override public void connect() {}
        @Override public void disconnect() { disconnected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public OutputStream getOutputStream() { return body; }
        @Override public int getResponseCode() { return 200; }

        @Override public InputStream getInputStream() throws IOException {
            try {
                assertEquals("POST", getRequestMethod());
                assertEquals("com.android.msandroid", getRequestProperty("apk"));
                assertEquals("49920", getRequestProperty("apkVer"));
                assertEquals("2024-12-06 10:43:45_33_13_", getRequestProperty("spkgVer"));
                String trace = getRequestProperty("X-Request-Trace");
                assertNotNull(trace);
                assertEquals(trace, UUID.fromString(trace).toString());
                String meta = XuperCrypto.hex(MessageDigest.getInstance("MD5").digest(
                    (trace + "213f24ac-14b7-4c03-a209-383ead1b014f").getBytes(StandardCharsets.UTF_8)));
                assertEquals(meta, getRequestProperty("X-Client-Meta"));
                JSONObject payload = XuperCrypto.decode(body.toString("UTF-8"));
                assertEquals(getRequestProperty("apkVer"), payload.getString("apkVersion"));
                assertEquals(getRequestProperty("spkgVer"), payload.getString("sysVersion"));
                assertEquals(33, payload.getInt("sdkVer"));
                JSONObject response;
                if (refused) {
                    response = new JSONObject().put("returnCode", "portal200001");
                } else {
                    JSONObject data = new JSONObject();
                    if (url.getPath().endsWith("v3/snToken")) {
                        assertFalse(payload.has("userToken"));
                        data.put("snToken", "fixture-sn-token").put("sn", "fixture-device");
                    } else if (url.getPath().endsWith("v8/active")) {
                        assertEquals("fixture-device", payload.getString("sn"));
                        assertEquals("fixture-sn-token", payload.getString("snToken"));
                        data.put("userId", "fixture-user").put("userToken", "fixture-token");
                    } else {
                        assertEquals("fixture-user", payload.getString("userId"));
                        assertEquals("fixture-token", payload.getString("userToken"));
                        data.put("ok", true);
                    }
                    response = new JSONObject().put("returnCode", "0").put("data", XuperCrypto.encode(data));
                }
                return new ByteArrayInputStream(response.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception failure) {
                throw new IOException("Invalid portal fixture", failure);
            }
        }
    }
    @Test public void encryptsAndDecryptsPortalPayloadWithoutLosingUnicode() throws Exception {
        JSONObject source=new JSONObject().put("name","Acción · Niño").put("pageNum",2);
        assertEquals(source.toString(),XuperCrypto.decode(XuperCrypto.encode(source)).toString());
    }
    @Test public void malformedEncryptedPayloadIsRejected() throws Exception {
        try { XuperCrypto.decode("not-hex"); fail("Malformed ciphertext accepted"); }
        catch(java.io.IOException expected) {}
    }
    @Test public void localEntryDoesNotRequireCredentialsOrNetwork() throws Exception {
        XuperPortal portal=new XuperPortal((path,body)->{ throw new AssertionError("Local entry must not contact the portal"); });
        JSONObject entry=portal.localEntry();
        assertEquals("local",entry.getJSONObject("account").getString("username"));
        assertEquals("xuper",entry.getJSONObject("server").getString("id"));
        assertFalse(entry.getJSONObject("account").has("password"));
    }
    @Test public void activationReusesItsOwnAnonymousSession() throws Exception {
        int[] requests={0,0};
        XuperPortal portal=new XuperPortal((path,body)->{
            if(path.equals("v3/snToken")){requests[0]++;return new JSONObject().put("snToken","test-anonymous-token").put("sn","local-device");}
            if(path.equals("v8/active")){requests[1]++;return new JSONObject().put("userId","123").put("userToken","session-token");}
            assertEquals("session-token",body.getString("userToken"));
            return new JSONObject().put("ok",true);
        });
        assertTrue(portal.call("getNextColumns",new JSONObject()).getBoolean("ok"));
        assertTrue(portal.call("getNextColumns",new JSONObject()).getBoolean("ok"));
        assertArrayEquals(new int[]{1,1},requests);
    }
    @Test public void regionalDenialStopsWithoutBorrowingAnotherSession() throws Exception {
        int[] attempts={0};
        XuperPortal portal=new XuperPortal((path,body)->{
            attempts[0]++;
            throw new XuperPortal.PortalException("portal100024");
        });
        try { portal.call("getNextColumns",new JSONObject());fail("Expected denial"); }
        catch(XuperPortal.PortalException expected){assertEquals("portal100024",expected.code);}
        assertEquals(1,attempts[0]);
    }
}
