package com.xupertv.plus.tv;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Native Android port of GEE SPORTS's embedded.cjs:
 * Loads JS-protected embed pages inside an isolated offscreen Android WebView,
 * intercepts the actual HLS (.m3u8) / DASH (.mpd) / video network request together with
 * its exact Referer/Origin/User-Agent/Cookie headers, destroys the WebView immediately,
 * and hands the stream back to XUPER TV's native Media3 ExoPlayer.
 */
final class SportsEmbedResolver implements GeeSportsClient.EmbedResolver {
    private static final long TIMEOUT_MS = 18_000L;
    private static final Pattern MEDIA_URL_PATTERN =
            Pattern.compile("\\.(?:m3u8|mpd|mp4|webm|mkv)(?:[?#/]|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern IGNORE_ASSET_PATTERN =
            Pattern.compile("\\.(?:js|css|png|jpe?g|gif|svg|webp|ico|woff2?|ttf|eot|map)(?:[?#]|$)", Pattern.CASE_INSENSITIVE);

    private final MainActivity host;
    private final Handler ui = new Handler(Looper.getMainLooper());

    SportsEmbedResolver(MainActivity host) {
        this.host = host;
    }

    static boolean isMediaUrl(String value, String mediaHost) {
        if (value == null || value.isEmpty()) return false;
        String low = value.toLowerCase(Locale.ROOT);
        if (!low.startsWith("http://") && !low.startsWith("https://")) return false;
        if (IGNORE_ASSET_PATTERN.matcher(value).find()) return false;
        // Skip tiny ad/tracking pixels or analytics endpoints
        if (low.contains("google-analytics") || low.contains("doubleclick") || low.contains("googlesyndication")
                || low.contains("cloudflareinsights") || low.contains("histats") || low.contains("popads")) {
            return false;
        }
        try {
            URI u = URI.create(value.replace(" ", "%20"));
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
            String wantedHost = mediaHost == null ? "" : mediaHost.trim().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
            if (!wantedHost.isEmpty() && !host.equals(wantedHost) && !host.endsWith("." + wantedHost)) {
                return false;
            }
        } catch (Exception ignored) {
            return false;
        }
        if (MEDIA_URL_PATTERN.matcher(value).find()) return true;
        // Also catch dynamic manifest endpoints that include explicit m3u8 / mpd tokens in query or path
        return low.contains("playlist.m3u8") || low.contains("master.m3u8") || low.contains("index.m3u8")
                || low.contains("manifest.mpd") || low.contains("load-playlist") || low.contains(".m3u8?")
                || low.contains(".mpd?");
    }

    @Override
    public JSONObject resolve(String pageUrl, Map<String, String> suppliedHeaders, String mediaHost) throws Exception {
        if (host == null || host.destroyed) {
            throw new Exception("El reproductor no está activo.");
        }
        final CompletableFuture<JSONObject> future = new CompletableFuture<>();
        final AtomicBoolean done = new AtomicBoolean(false);
        final WebView[] holder = new WebView[1];

        final Runnable cleanup = () -> {
            WebView wv = holder[0];
            holder[0] = null;
            if (wv != null) {
                try {
                    wv.stopLoading();
                    wv.loadUrl("about:blank");
                    wv.setWebViewClient(new WebViewClient());
                    wv.setWebChromeClient(null);
                    if (wv.getParent() instanceof FrameLayout) {
                        ((FrameLayout) wv.getParent()).removeView(wv);
                    }
                    wv.destroy();
                } catch (Throwable ignored) {}
            }
        };

        final Runnable timeoutTask = () -> {
            if (done.compareAndSet(false, true)) {
                cleanup.run();
                future.completeExceptionally(
                        new Exception("La señal tardó demasiado en responder. Prueba otra señal disponible."));
            }
        };

        ui.post(() -> {
            if (host.destroyed || host.root == null) {
                if (done.compareAndSet(false, true)) {
                    future.completeExceptionally(new Exception("La actividad se cerró."));
                }
                return;
            }
            try {
                WebView wv = createHiddenWebView(suppliedHeaders);
                holder[0] = wv;

                final String fallbackReferer = pageUrl;
                final String fallbackOrigin = GeeSportsClient.originOf(pageUrl);

                wv.setWebViewClient(new WebViewClient() {
                    @Override
                    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                        if (done.get() || request == null || request.getUrl() == null) return null;
                        String reqUrl = request.getUrl().toString();
                        if (isMediaUrl(reqUrl, mediaHost)) {
                            Map<String, String> capturedHeaders = new LinkedHashMap<>();
                            if (suppliedHeaders != null) capturedHeaders.putAll(suppliedHeaders);
                            Map<String, String> reqHdrs = request.getRequestHeaders();
                            if (reqHdrs != null) {
                                for (Map.Entry<String, String> e : reqHdrs.entrySet()) {
                                    String k = e.getKey();
                                    String v = e.getValue();
                                    if (k == null || v == null || v.isEmpty()) continue;
                                    String low = k.toLowerCase(Locale.ROOT);
                                    if (low.equals("referer") || low.equals("origin") || low.equals("user-agent")
                                            || low.equals("cookie") || low.equals("authorization")) {
                                        capturedHeaders.put(k, v);
                                    }
                                }
                            }
                            try {
                                String cookie = CookieManager.getInstance().getCookie(reqUrl);
                                if (cookie != null && !cookie.trim().isEmpty()) {
                                    capturedHeaders.put("Cookie", cookie.trim());
                                }
                            } catch (Throwable ignored) {}
                            ensureRefererAndOrigin(capturedHeaders, fallbackReferer, fallbackOrigin);
                            if (done.compareAndSet(false, true)) {
                                ui.removeCallbacks(timeoutTask);
                                try {
                                    JSONObject res = new JSONObject()
                                            .put("url", reqUrl)
                                            .put("headers", new JSONObject(capturedHeaders));
                                    future.complete(res);
                                } catch (Exception ex) {
                                    future.completeExceptionally(ex);
                                }
                                ui.post(cleanup);
                            }
                            // Cancel the media fetch inside the hidden WebView so ExoPlayer takes over cleanly
                            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                        }
                        return super.shouldInterceptRequest(view, request);
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                        if (request == null || request.getUrl() == null) return true;
                        String scheme = request.getUrl().getScheme();
                        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                            return true; // block intent://, market://, etc.
                        }
                        // Allow main frame & iframe http(s) navigation, block popups
                        return false;
                    }

                    @Override
                    public void onPageFinished(WebView view, String url) {
                        if (done.get()) return;
                        // Kickstart muted video playback / Clappr / JWPlayer / click-to-play overlays
                        String kickJs =
                                "(function(){"
                                + "try{"
                                + "document.querySelectorAll('video').forEach(function(v){v.muted=true;try{v.play();}catch(e){}});"
                                + "var btns=document.querySelectorAll('button,[class*=\"play\"],[id*=\"play\"],.jw-display-icon-container,.play-wrapper');"
                                + "for(var i=0;i<Math.min(btns.length,4);i++){try{btns[i].click();}catch(e){}}"
                                + "}catch(e){}"
                                + "})();";
                        try { view.evaluateJavascript(kickJs, null); } catch (Throwable ignored) {}
                    }

                    @Override
                    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                        if (request != null && request.isForMainFrame() && !done.get()) {
                            // Wait briefly in case a sub-frame or redirect still succeeds; timeout will catch permanent errors
                        }
                    }
                });

                wv.setWebChromeClient(new WebChromeClient());

                // Attach offscreen (invisible, non-focusable so TV D-Pad is NEVER stolen!)
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(640, 360);
                wv.setVisibility(View.INVISIBLE);
                wv.setAlpha(0f);
                wv.setFocusable(false);
                wv.setFocusableInTouchMode(false);
                host.root.addView(wv, 0, lp);

                Map<String, String> loadHeaders = new LinkedHashMap<>();
                if (suppliedHeaders != null) {
                    for (Map.Entry<String, String> e : suppliedHeaders.entrySet()) {
                        if (e.getKey() == null || e.getValue() == null) continue;
                        if (!e.getKey().equalsIgnoreCase("user-agent") && !e.getKey().equalsIgnoreCase("host")) {
                            loadHeaders.put(e.getKey(), e.getValue());
                        }
                    }
                }
                ui.postDelayed(timeoutTask, TIMEOUT_MS);
                if (loadHeaders.isEmpty()) {
                    wv.loadUrl(pageUrl);
                } else {
                    wv.loadUrl(pageUrl, loadHeaders);
                }
            } catch (Throwable err) {
                if (done.compareAndSet(false, true)) {
                    ui.removeCallbacks(timeoutTask);
                    cleanup.run();
                    future.completeExceptionally(new Exception("No se pudo iniciar el resolvedor integrado.", err));
                }
            }
        });

        try {
            return future.get(TIMEOUT_MS + 2000L, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            if (done.compareAndSet(false, true)) {
                ui.removeCallbacks(timeoutTask);
                ui.post(cleanup);
            }
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new Exception(cause.getMessage() != null ? cause.getMessage() : "No se pudo resolver la señal integrada.", cause);
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView createHiddenWebView(Map<String, String> suppliedHeaders) {
        WebView wv = new WebView(host);
        WebSettings settings = wv.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setLoadsImagesAutomatically(false); // Faster load & lower memory on TV!
        settings.setBlockNetworkImage(true);
        String ua = GeeSportsClient.PLAYER_UA;
        if (suppliedHeaders != null) {
            for (Map.Entry<String, String> e : suppliedHeaders.entrySet()) {
                if ("user-agent".equalsIgnoreCase(e.getKey()) && e.getValue() != null && !e.getValue().trim().isEmpty()) {
                    ua = e.getValue().trim();
                }
            }
        }
        settings.setUserAgentString(ua);
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(wv, true);
        } catch (Throwable ignored) {}
        return wv;
    }

    private static void ensureRefererAndOrigin(Map<String, String> headers, String pageUrl, String origin) {
        boolean hasRef = false, hasOrg = false;
        for (String k : headers.keySet()) {
            if ("referer".equalsIgnoreCase(k)) hasRef = true;
            if ("origin".equalsIgnoreCase(k)) hasOrg = true;
        }
        if (!hasRef && pageUrl != null && !pageUrl.isEmpty()) {
            headers.put("Referer", pageUrl);
        }
        if (!hasOrg && origin != null && !origin.isEmpty()) {
            headers.put("Origin", origin);
        }
    }
}
