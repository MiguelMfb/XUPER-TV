package com.xupertv.plus.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;

/** Video stays in the hardware accelerated activity window, including custom video surfaces. */
final class TrailerSurface extends FrameLayout {
    final WebView browser;
    final FrameLayout video;
    WebChromeClient.CustomViewCallback customCallback;
    TrailerSurface(Context context, String id) {
        super(context);
        setBackgroundColor(Color.BLACK);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setFocusable(false);
        setFocusableInTouchMode(false);
        browser = new WebView(context);
        video = new FrameLayout(context);
        video.setVisibility(GONE);
        addView(browser, new LayoutParams(-1, -1));
        addView(video, new LayoutParams(-1, -1));
        browser.setBackgroundColor(Color.BLACK);
        browser.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        browser.setFocusable(false);
        browser.setFocusableInTouchMode(false);
        WebSettings settings = browser.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame();
            }
        });
        browser.setWebChromeClient(new WebChromeClient() {
            @Override public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                hideVideo();
                customCallback = callback;
                video.addView(view, new LayoutParams(-1, -1));
                video.setVisibility(VISIBLE);
                browser.setVisibility(INVISIBLE);
            }
            @Override public void onHideCustomView() { hideVideo(); }
        });
        browser.loadDataWithBaseURL(TrailerEmbed.ORIGIN, TrailerEmbed.html(id), "text/html", "UTF-8", null);
    }
    void command(String script) { browser.evaluateJavascript(script, null); }
    void hideVideo() {
        video.removeAllViews();
        video.setVisibility(GONE);
        browser.setVisibility(VISIBLE);
        WebChromeClient.CustomViewCallback previous = customCallback;
        customCallback = null;
        if (previous != null) previous.onCustomViewHidden();
    }
    void pause() { command("if(p&&p.pauseVideo)p.pauseVideo()"); browser.onPause(); }
    void resume() { browser.onResume(); }
    void dispose() {
        hideVideo();
        browser.stopLoading();
        browser.loadUrl("about:blank");
        removeAllViews();
        browser.removeAllViews();
        browser.destroy();
    }
}
