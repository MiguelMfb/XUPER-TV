package com.xupertv.plus.tv;

import android.content.Context;
import android.os.Build;

/** Stores exception types and source locations, never exception messages or account data. */
final class BootDiagnostics {
    static void record(Context context, Throwable error) {
        try {
            StringBuilder report = new StringBuilder("Nook+ ").append(BuildConfig.VERSION_NAME)
                .append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ")
                .append(Build.VERSION.SDK_INT).append(")\n");
            for (int cause = 0; error != null && cause < 4; cause++, error = error.getCause()) {
                report.append(error.getClass().getSimpleName()).append('\n');
                StackTraceElement[] frames = error.getStackTrace();
                for (int n = 0; n < Math.min(frames.length, 6); n++) report.append(frames[n]).append('\n');
            }
            context.getSharedPreferences("nook.boot", Context.MODE_PRIVATE).edit()
                .putString("report", report.toString()).commit();
        } catch (Exception ignored) {}
    }

    static String read(Context context) {
        return context.getSharedPreferences("nook.boot", Context.MODE_PRIVATE)
            .getString("report", "No hay un error de inicio registrado.");
    }
}
