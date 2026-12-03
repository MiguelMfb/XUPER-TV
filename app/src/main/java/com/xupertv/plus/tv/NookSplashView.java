package com.xupertv.plus.tv;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Bounded native launch animation for XUPER TV+: no bitmaps per frame or dangling callbacks. */
final class NookSplashView extends View {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF arc = new RectF();
    final long started = SystemClock.uptimeMillis();
    final Runnable autoDismiss = this::dismiss;
    Shader backdrop;
    int oldWidth;
    boolean finished;

    NookSplashView(Context context) {
        super(context);
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        postDelayed(autoDismiss, 4000);
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float density = getResources().getDisplayMetrics().density;
        if (backdrop == null || oldWidth != w) {
            oldWidth = w;
            backdrop = new RadialGradient(w * .5f, h * .44f, Math.max(w, h) * .72f, new int[]{Color.rgb(24, 34, 68), Color.rgb(8, 10, 18)}, null, Shader.TileMode.CLAMP);
        }
        paint.setShader(backdrop);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        float t = Math.min(1, (SystemClock.uptimeMillis() - started) / 900f);
        float ease = 1 - (1 - t) * (1 - t) * (1 - t);
        float cx = w * .5f, cy = h * .46f;
        float size = Math.min(w * .62f, 340 * density), radius = size * .54f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f * density);
        paint.setColor(Color.rgb(124, 107, 255));
        paint.setAlpha((int) (180 * ease));
        arc.set(cx - radius, cy - radius * .48f, cx + radius, cy + radius * .48f);
        canvas.drawArc(arc, 205, ease * 135, false, paint);
        paint.setStyle(Paint.Style.FILL);
        float scale = .90f + .10f * ease;
        paint.setAlpha((int) (255 * ease));
        canvas.save();
        canvas.scale(scale, scale, cx, cy);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextSize(Math.min(48 * density, size * .22f));
        paint.setColor(Color.rgb(242, 246, 255));
        canvas.drawText("XUPER TV", cx, cy + 8 * density, paint);
        canvas.restore();
        paint.setTypeface(Typeface.DEFAULT);
        paint.setColor(Color.rgb(185, 190, 210));
        paint.setAlpha((int) (200 * Math.max(0, (t - .35f) / .65f)));
        paint.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        canvas.drawText("TU TELEVISIÓN, PELÍCULAS Y SERIES", cx, cy + size * .26f, paint);
        if (t < 1 && !finished) postInvalidateOnAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(autoDismiss);
        finished = true;
        super.onDetachedFromWindow();
    }

    void dismiss() {
        if (finished) return;
        removeCallbacks(autoDismiss);
        long delay = Math.max(0, 900 - (SystemClock.uptimeMillis() - started));
        postDelayed(() -> {
            if (finished) return;
            finished = true;
            boolean reduce = android.provider.Settings.Global.getFloat(getContext().getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1) == 0;
            animate().alpha(0).scaleX(reduce ? 1 : 1.04f).scaleY(reduce ? 1 : 1.04f).setDuration(reduce ? 0 : 220).setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                if (getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) getParent()).removeView(this);
            }).start();
        }, delay);
    }
}
