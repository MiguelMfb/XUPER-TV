package com.xupertv.plus.tv;

import android.content.Context;
import android.os.Build;
import com.arthenica.ffmpegkit.*;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Validate native loading; original-quality copies do not require a video encoder. */
final class MediaEngine {
    private static boolean ready;
    static synchronized void ensure(Context context) throws Exception {
        if (ready) return;
        try {
            FFmpegKitConfig.setLogLevel(Level.AV_LOG_ERROR);
            FFmpegKitConfig.setAsyncConcurrencyLimit(2);
            FFmpegKitConfig.setSessionHistorySize(4);
            FFmpegSession test = FFmpegKit.executeWithArguments(new String[]{"-version"});
            if (!ReturnCode.isSuccess(test.getReturnCode()))
                throw new IllegalStateException("Native media engine self-test failed");
            ready = true;
        } catch (Throwable cause) {
            throw failure(context, cause);
        }
    }
    static Exception failure(Context context, Throwable cause) {
        try {
            JSONObject report = new JSONObject().put("version", BuildConfig.VERSION_NAME)
                .put("sdk", Build.VERSION.SDK_INT).put("abis", new JSONArray(Build.SUPPORTED_ABIS));
            JSONArray chain = new JSONArray();
            for (Throwable current=cause; current!=null && chain.length()<6; current=current.getCause()) {
                String message=String.valueOf(current.getMessage()).replaceAll("https?://\\S+", "[dirección]");
                chain.put(new JSONObject().put("type",current.getClass().getSimpleName())
                    .put("message",message.substring(0,Math.min(message.length(),1500))));
            }
            report.put("causes",chain);
            try (FileOutputStream stream=new FileOutputStream(new File(context.getFilesDir(),"media-engine-diagnostic.json"))) {
                stream.write(report.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
        return new Exception("No se pudo preparar el vídeo (M01). Reinicia XUPER TV.", cause);
    }
}
