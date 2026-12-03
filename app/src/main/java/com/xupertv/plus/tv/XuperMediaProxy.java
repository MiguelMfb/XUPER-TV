package com.xupertv.plus.tv;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

final class XuperMediaProxy implements AutoCloseable {
    interface Mapper { String map(String url) throws Exception; }

    static String rewrite(String text, String base, Mapper mapper) throws Exception {
        StringBuilder out = new StringBuilder();
        Pattern uri = Pattern.compile("URI=\"([^\"]+)\"");
        for (String line : text.split("\\r?\\n", -1)) {
            if (!line.isEmpty() && !line.startsWith("#")) {
                line = mapper.map(new URL(new URL(base), line).toExternalForm());
            } else if (line.contains("URI=\"")) {
                Matcher m = uri.matcher(line);
                StringBuffer changed = new StringBuffer();
                while (m.find()) {
                    m.appendReplacement(changed, Matcher.quoteReplacement("URI=\"" + mapper.map(new URL(new URL(base), m.group(1)).toExternalForm()) + "\""));
                }
                m.appendTail(changed);
                line = changed.toString();
            }
            out.append(line).append('\n');
        }
        if (text.endsWith("\n") && out.length() > 0) out.setLength(out.length() - 1);
        return out.toString();
    }

    static final class Source {
        final String url;
        final Map<String, String> headers;
        Source(String url, Map<String, String> headers) {
            this.url = url;
            this.headers = Collections.unmodifiableMap(new HashMap<>(headers));
        }
    }

    private final String secret = UUID.randomUUID().toString();
    private final Map<String, Source> sources = Collections.synchronizedMap(
        new LinkedHashMap<String, Source>(64, .75f, true) {
            protected boolean removeEldestEntry(Map.Entry<String, Source> entry) { return size() > 4096; }
        }
    );
    private final ThreadPoolExecutor requests = new ThreadPoolExecutor(
        4, 24, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(64),
        r -> { Thread t = new Thread(r, "xuper-media"); t.setDaemon(true); return t; }
    );
    private ServerSocket server;
    private volatile boolean closed;

    XuperMediaProxy() {
        requests.allowCoreThreadTimeOut(true);
    }

    synchronized String register(String url, Map<String, String> headers) throws Exception {
        URL parsed = new URL(url);
        if (!Arrays.asList("http", "https").contains(parsed.getProtocol()) || parsed.getUserInfo() != null) {
            throw new IOException("Origen de vídeo inválido.");
        }
        if (server == null) {
            server = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
            Thread accept = new Thread(() -> {
                while (!closed) {
                    try {
                        Socket s = server.accept();
                        try {
                            requests.execute(() -> serve(s));
                        } catch (RejectedExecutionException busy) {
                            s.close();
                        }
                    } catch (IOException stop) {
                        break;
                    }
                }
            }, "xuper-media-accept");
            accept.setDaemon(true);
            accept.start();
        }
        String key = UUID.randomUUID().toString();
        sources.put(key, new Source(url, headers));
        String path = parsed.getPath().toLowerCase(Locale.ROOT);
        String suffix = path.endsWith(".m3u8") ? "index.m3u8" : path.endsWith(".ts") ? "segment.ts" : "media";
        return "http://127.0.0.1:" + server.getLocalPort() + "/" + secret + "/" + key + "/" + suffix;
    }

    private HttpURLConnection openFollowingRedirects(String initialUrl, String method, Map<String, String> authHeaders, String rangeHeader) throws IOException {
        URL current = new URL(initialUrl);
        for (int hops = 0; hops <= 5; hops++) {
            HttpURLConnection conn = (HttpURLConnection) current.openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(25000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept-Encoding", "identity");
            for (Map.Entry<String, String> h : authHeaders.entrySet()) {
                conn.setRequestProperty(h.getKey(), h.getValue());
            }
            if (rangeHeader != null) conn.setRequestProperty("Range", rangeHeader);
            conn.setRequestMethod(method);
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) throw new IOException("Redirección sin destino");
                URL next = new URL(current, location);
                if (!Arrays.asList("http", "https").contains(next.getProtocol()) || next.getUserInfo() != null) {
                    throw new IOException("Destino de redirección inválido");
                }
                current = next;
                continue;
            }
            return conn;
        }
        throw new IOException("Demasiadas redirecciones");
    }

    private void serve(Socket socket) {
        HttpURLConnection remote = null;
        try (Socket client = socket) {
            client.setSoTimeout(15000);
            BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), "UTF-8"));
            String first = in.readLine();
            if (first == null) return;
            String[] request = first.split(" ");
            if (request.length < 2) return;
            Map<String, String> headers = new HashMap<>();
            for (int i = 0; i < 40; i++) {
                String line = in.readLine();
                if (line == null || line.isEmpty()) break;
                int colon = line.indexOf(':');
                if (colon > 0) headers.put(line.substring(0, colon).toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
            }
            String prefix = "/" + secret + "/";
            String rest = request[1].startsWith(prefix) ? request[1].substring(prefix.length()) : "";
            String key = rest.split("/", 2)[0];
            Source source = sources.get(key);
            OutputStream out = client.getOutputStream();
            if (source == null || !Arrays.asList("GET", "HEAD").contains(request[0])) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                return;
            }
            remote = openFollowingRedirects(source.url, request[0], source.headers, headers.get("range"));
            int status = remote.getResponseCode();
            String type = remote.getContentType();
            boolean hls = (type != null && (type.toLowerCase(Locale.ROOT).contains("mpegurl") || type.toLowerCase(Locale.ROOT).contains("m3u8")))
                || remote.getURL().getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8");
            if (status >= 400) {
                out.write(("HTTP/1.1 " + status + " Upstream Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                return;
            }
            byte[] manifest = null;
            if (hls && !request[0].equals("HEAD")) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream data = remote.getInputStream()) {
                    byte[] buffer = new byte[8192];
                    int n;
                    while ((n = data.read(buffer)) != -1) {
                        if (bytes.size() + n > 2 * 1024 * 1024) throw new IOException("Manifiesto demasiado grande");
                        bytes.write(buffer, 0, n);
                    }
                }
                manifest = rewrite(bytes.toString("UTF-8"), remote.getURL().toExternalForm(), url -> register(url, source.headers)).getBytes("UTF-8");
                type = "application/vnd.apple.mpegurl";
            }
            long length = manifest != null ? manifest.length : remote.getContentLengthLong();
            StringBuilder response = new StringBuilder("HTTP/1.1 " + status + " OK\r\nConnection: close\r\nCache-Control: no-store\r\n");
            if (type != null) response.append("Content-Type: ").append(type).append("\r\n");
            if (length >= 0) response.append("Content-Length: ").append(length).append("\r\n");
            String range = remote.getHeaderField("Content-Range");
            if (range != null) response.append("Content-Range: ").append(range).append("\r\n");
            response.append("Accept-Ranges: bytes\r\n\r\n");
            out.write(response.toString().getBytes("UTF-8"));
            if (!request[0].equals("HEAD")) {
                if (manifest != null) {
                    out.write(manifest);
                } else {
                    try (InputStream data = remote.getInputStream()) {
                        byte[] buffer = new byte[32768];
                        int n;
                        while (!closed && (n = data.read(buffer)) != -1) out.write(buffer, 0, n);
                    }
                }
            }
            out.flush();
        } catch (Exception ignored) {
        } finally {
            if (remote != null) remote.disconnect();
        }
    }

    public synchronized void close() {
        closed = true;
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        requests.shutdownNow();
        sources.clear();
    }
}
