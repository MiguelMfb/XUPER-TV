package com.xupertv.plus.tv;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

final class XuperPortal {
    static final String APP = "com.android.msandroid", VERSION = "49920";
    static final String SYSTEM_VERSION = "2024-12-06 10:43:45_33_13_";
    static final String[] HOSTS = {"edastu.udigkkrc.com", "brkhzs.udigkkrc.com", "osuhk.m3x8o50te.com", "oogoy.f30c96w8.com"};
    interface Transport { JSONObject post(String path, JSONObject body) throws Exception; }
    interface ConnectionFactory { HttpURLConnection open(URL url) throws IOException; }

    static final class PortalException extends IOException {
        final String code;
        PortalException(String code) {
            super(code.equals("portal200001")
                ? "El portal ya no admite esta versión del protocolo (portal200001)."
                : code.equals("portal100024")
                ? "El portal no autoriza el servicio en esta región (portal100024)."
                : "El portal rechazó la solicitud (" + code + ").");
            this.code = code;
        }
    }

    final Transport transport;
    private final ConnectionFactory connections;
    final AtomicInteger foregroundCount = new AtomicInteger(0);
    private final Object sessionLock = new Object();
    private final Object throttleLock = new Object();
    private volatile String userId = "", token = "", sn = "";
    private long lastPost;

    XuperPortal() { this(url -> (HttpURLConnection) url.openConnection()); }
    XuperPortal(ConnectionFactory connections) { this.connections = connections; transport = this::http; }
    XuperPortal(Transport transport) {
        this.connections = url -> (HttpURLConnection) url.openConnection();
        this.transport = transport;
    }

    void beginForeground() { foregroundCount.incrementAndGet(); }
    void endForeground() { foregroundCount.updateAndGet(v -> Math.max(0, v - 1)); }
    boolean hasForegroundWork() { return foregroundCount.get() > 0; }

    JSONObject localEntry() throws Exception {
        return new JSONObject()
            .put("account", new JSONObject().put("username", "local").put("status", "Active").put("maxConnections", 3).put("expiresAt", JSONObject.NULL))
            .put("server", new JSONObject().put("id", "xuper").put("name", "XUPER TV").put("url", "https://" + HOSTS[0]));
    }

    private void activate() throws Exception {
        if (!token.isEmpty()) return;
        synchronized (sessionLock) {
            if (!token.isEmpty()) return;
            JSONObject fingerprint = new JSONObject()
                .put("board", "goldfish_arm64").put("brand", "google").put("cpuAbi", "arm64-v8a")
                .put("device", "emu64a").put("diskInfo", "8GB").put("display", "sdk_gphone64_arm64")
                .put("fingerprint", "google/sdk_gphone64_arm64/emu64a:14/UE1A.230829.036/11228894:user/release-keys")
                .put("hardware", "ranchu").put("host", "abfarm").put("manufacturer", "Google")
                .put("ramSize", "4GB").put("romSize", "8GB").put("tags", "release-keys").put("verId", "");
            for (String key : new String[]{"androidId", "cpuId", "serialNumber", "etheMac", "gatewayMac", "wifiMac"}) {
                fingerprint.put(key, UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            }
            JSONObject mint = transport.post("v3/snToken", fingerprint);
            String snToken = mint.optString("snToken");
            if (snToken.isEmpty()) throw new IOException("El portal no entregó una sesión anónima.");
            String nextSn = mint.optString("sn");
            if (nextSn.isEmpty()) {
                nextSn = XuperCrypto.hex(java.security.MessageDigest.getInstance("MD5").digest((snToken + "ntFT65w6itH!lHCPw7D=@qnsFC5adD28").getBytes(StandardCharsets.UTF_8)));
            }
            sn = nextSn;
            JSONObject active = transport.post("v8/active", new JSONObject()
                .put("snToken", snToken).put("authVersion", "").put("authCode", "").put("preCode", "")
                .put("macAddr", "02:00:00:00:00:00").put("reserve1", "").put("openNum", 4)
                .put("channel", "default").put("matadata", "").put("signdata", ""));
            String nextToken = active.optString("userToken");
            String nextUser = active.optString("userId");
            if (nextToken.isEmpty()) throw new IOException("El portal no autorizó la sesión anónima.");
            userId = nextUser;
            token = nextToken;
        }
    }

    JSONObject call(String path, JSONObject body) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            activate();
            String currentToken = token;
            String currentUser = userId;
            JSONObject payload = new JSONObject(body.toString())
                .put("portalCode", "masnew")
                .put("userId", currentUser)
                .put("userToken", currentToken);
            try {
                return transport.post(path, payload);
            } catch (PortalException denied) {
                if (attempt != 0 || !Arrays.asList("aaa100027", "aaa100028").contains(denied.code)) throw denied;
                synchronized (sessionLock) {
                    if (currentToken.equals(token)) {
                        token = "";
                        userId = "";
                    }
                }
            }
        }
        throw new IOException("No se pudo renovar la sesión.");
    }

    private JSONObject http(String path, JSONObject input) throws Exception {
        long minGap = hasForegroundWork() ? 120L : 400L;
        long waitMs;
        synchronized (throttleLock) {
            long now = System.currentTimeMillis();
            waitMs = minGap - (now - lastPost);
            if (waitMs > 0) {
                lastPost = now + waitMs;
            } else {
                lastPost = now;
            }
        }
        if (waitMs > 0) Thread.sleep(waitMs);
        JSONObject payload = new JSONObject(input.toString())
            .put("apkVersion", VERSION).put("sysVersion", SYSTEM_VERSION)
            .put("appId", APP).put("sn", sn).put("loginType", "2").put("appLanguage", "en")
            .put("hardwareInfo", "ranchu").put("model", "sdk_gphone64_arm64")
            .put("product", "sdk_gphone64_arm64").put("cpu", "arm64-v8a").put("B29", "")
            .put("reserve1", "").put("deviceToken", "").put("drmId", "").put("sdkVer", 33);
        byte[] encoded = XuperCrypto.encode(payload).getBytes(StandardCharsets.UTF_8);
        IOException last = new IOException("No se pudo conectar con el portal.");
        for (String host : HOSTS) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            HttpURLConnection conn = connections.open(new URL("https://" + host + "/api/portalCore/" + path));
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(encoded.length);
            String trace = UUID.randomUUID().toString();
            conn.setRequestProperty("X-Request-Trace", trace);
            conn.setRequestProperty("X-Client-Meta", XuperCrypto.hex(java.security.MessageDigest.getInstance("MD5").digest((trace + "213f24ac-14b7-4c03-a209-383ead1b014f").getBytes(StandardCharsets.UTF_8))));
            conn.setRequestProperty("apk", APP);
            conn.setRequestProperty("apkVer", VERSION);
            conn.setRequestProperty("spkgVer", SYSTEM_VERSION);
            conn.setRequestProperty("User-Agent", "okhttp/3.12.12");
            conn.setRequestProperty("Content-Type", "application/json;charset=utf-8");
            try {
                try (OutputStream out = conn.getOutputStream()) { out.write(encoded); }
                if (conn.getResponseCode() != 200) throw new IOException("El portal no respondió correctamente.");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buffer = new byte[8192];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        if (bytes.size() + n > 16 * 1024 * 1024) throw new IOException("Página demasiado grande.");
                        bytes.write(buffer, 0, n);
                    }
                }
                JSONObject answer = new JSONObject(bytes.toString("UTF-8"));
                String code = answer.optString("returnCode");
                if (!code.isEmpty() && !code.equals("0")) throw new PortalException(code);
                Object data = answer.opt("data");
                return data instanceof String ? XuperCrypto.decode((String) data)
                    : data instanceof JSONObject ? (JSONObject) data : answer;
            } catch (PortalException denied) {
                throw denied;
            } catch (IOException failure) {
                last = failure;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("No se pudo conectar con los servidores de XUPER TV.", last);
    }
}
