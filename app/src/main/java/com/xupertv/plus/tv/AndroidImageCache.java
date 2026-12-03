package com.xupertv.plus.tv;

import android.webkit.WebResourceResponse;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded native image transport with atomic cache writes and amortized LRU eviction. */
final class AndroidImageCache {
    private final File directory;
    private final Semaphore requests = new Semaphore(4);
    private final AtomicInteger writesSinceTrim = new AtomicInteger(0);
    static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final long MAX_CACHE = 64L * 1024 * 1024, AGE = 7L * 86400000;

    AndroidImageCache(File cache) {
        directory = new File(cache, "tv-images");
        directory.mkdirs();
    }

    WebResourceResponse load(String source) {
        boolean acquired = false;
        File cached = null;
        try {
            URL url = ImagePolicy.validate(source);
            StringBuilder key = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(source.getBytes("UTF-8"))) {
                key.append(String.format(Locale.ROOT, "%02x", b & 255));
            }
            cached = new File(directory, key.toString());
            if (cached.isFile() && System.currentTimeMillis() - cached.lastModified() < AGE) {
                cached.setLastModified(System.currentTimeMillis());
                return response(cached);
            }
            acquired = requests.tryAcquire(8, java.util.concurrent.TimeUnit.SECONDS);
            if (!acquired) throw new IOException("Busy");
            for (int redirects = 0; redirects <= 3; redirects++) {
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(8000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 XuperTV/0.2");
                connection.setRequestProperty("Accept", "image/*");
                try {
                    int status = connection.getResponseCode();
                    if (status >= 300 && status < 400) {
                        url = ImagePolicy.validate(new URL(url, connection.getHeaderField("Location")).toString());
                        continue;
                    }
                    if (status != 200 || connection.getContentLength() > MAX_BYTES) throw new IOException("Image unavailable");
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    try (InputStream in = connection.getInputStream()) {
                        byte[] buffer = new byte[16384];
                        int length;
                        while ((length = in.read(buffer)) != -1) {
                            if (bytes.size() + length > MAX_BYTES) throw new IOException("Image too large");
                            bytes.write(buffer, 0, length);
                        }
                    }
                    byte[] data = bytes.toByteArray();
                    String mime = ImagePolicy.mime(data);
                    if (mime == null) throw new IOException("Invalid image");
                    File temp = new File(directory, key + "." + Thread.currentThread().getId() + ".tmp");
                    try (FileOutputStream out = new FileOutputStream(temp)) {
                        out.write(data);
                    }
                    if (!temp.renameTo(cached)) {
                        synchronized (this) {
                            cached.delete();
                            if (!temp.renameTo(cached)) temp.delete();
                        }
                    }
                    if (writesSinceTrim.incrementAndGet() >= 25) {
                        writesSinceTrim.set(0);
                        synchronized (this) { trim(); }
                    }
                    return new WebResourceResponse(mime, null, new ByteArrayInputStream(data));
                } finally {
                    connection.disconnect();
                }
            }
        } catch (Exception ignored) {
            try { if (cached != null && cached.isFile()) return response(cached); } catch (Exception unavailable) { }
        } finally {
            if (acquired) requests.release();
        }
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private WebResourceResponse response(File file) throws IOException {
        byte[] header = new byte[32];
        int count;
        try (FileInputStream in = new FileInputStream(file)) { count = in.read(header); }
        String mime = ImagePolicy.mime(count < 0 ? new byte[0] : Arrays.copyOf(header, count));
        if (mime == null || file.length() > MAX_BYTES) throw new IOException("Invalid cache");
        return new WebResourceResponse(mime, null, new FileInputStream(file));
    }

    private void trim() {
        File[] files = directory.listFiles();
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        long total = 0;
        for (File file : files) {
            if (file.getName().endsWith(".tmp") && System.currentTimeMillis() - file.lastModified() > 60000) {
                file.delete();
                continue;
            }
            total += file.length();
        }
        for (File file : files) {
            if (total <= MAX_CACHE) break;
            long size = file.length();
            if (file.delete()) total -= size;
        }
    }
}
