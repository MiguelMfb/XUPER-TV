package com.xupertv.plus.tv;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import org.json.*;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.arthenica.ffmpegkit.*;

final class RecordManager {
    static RecordManager current;
    static synchronized RecordManager attach(MainActivity a) {
        if (current == null || (!current.running && (current.destination == null || current.destination.isDone()))) {
            current = new RecordManager(a);
        } else {
            current.activityRef = new WeakReference<>(a);
        }
        return current;
    }

    final Context appContext;
    final Handler ui = new Handler(Looper.getMainLooper());
    volatile WeakReference<MainActivity> activityRef;
    volatile boolean running = false, stopping = false, starting = false;
    volatile FFmpegSession session;
    volatile CompletableFuture<Uri> destination;
    volatile File temporary;
    volatile Uri chosen;
    volatile String filename;
    volatile JSONObject recording;
    volatile Runnable deadline;
    final AtomicBoolean completedOnce = new AtomicBoolean(false);

    RecordManager(MainActivity activity) {
        this.appContext = activity.getApplicationContext();
        this.activityRef = new WeakReference<>(activity);
    }

    MainActivity host() { return activityRef == null ? null : activityRef.get(); }

    Uri choose(MainActivity a, String name) throws Exception {
        destination = new CompletableFuture<>();
        filename = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (filename.length() > 90) filename = filename.substring(0, 90);
        filename += "-" + System.currentTimeMillis() + ".mp4";
        if (a.television) return Uri.fromFile(new File(a.recordingLibrary.folder(), filename));
        a.ui.post(() -> {
            Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/mp4").putExtra(Intent.EXTRA_TITLE, filename);
            try {
                if (a.pip != null) { a.pip.choosing = true; a.pip.update(); }
                a.startActivityForResult(picker, 701);
            } catch (ActivityNotFoundException e) {
                if (a.pip != null) { a.pip.choosing = false; a.pip.update(); }
                folderFallback(a);
            }
        });
        try {
            return destination.get(10, TimeUnit.MINUTES);
        } catch (TimeoutException e) {
            destination.complete(null);
            return null;
        }
    }

    void folderFallback(MainActivity a) {
        List<File> folders = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (File file : a.getExternalFilesDirs(Environment.DIRECTORY_MOVIES)) {
            if (file != null) {
                folders.add(file);
                labels.add(folders.size() == 1 ? "Películas · almacenamiento del dispositivo" : "Películas · almacenamiento externo / USB");
            }
        }
        if (folders.isEmpty()) {
            folders.add(a.recordingLibrary.folder());
            labels.add("Grabaciones · almacenamiento de XUPER TV");
        }
        new AlertDialog.Builder(a)
            .setTitle("Dónde guardar el vídeo MP4")
            .setItems(labels.toArray(new String[0]), (d, n) -> {
                File folder = folders.get(n);
                folder.mkdirs();
                destination.complete(Uri.fromFile(new File(folder, filename)));
            })
            .setNegativeButton("Cancelar", (d, w) -> destination.complete(null))
            .setOnCancelListener(d -> destination.complete(null))
            .show();
    }

    void result(int result, Intent data) {
        MainActivity a = host();
        if (a != null && a.pip != null) { a.pip.choosing = false; a.pip.update(); }
        if (result == Activity.RESULT_OK && data != null && data.getData() != null) {
            try {
                appContext.getContentResolver().takePersistableUriPermission(data.getData(), data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
            } catch (SecurityException ignored) {}
        }
        if (destination != null && !destination.isDone()) destination.complete(result == Activity.RESULT_OK && data != null ? data.getData() : null);
    }

    JSONObject start(JSONObject item, int minutes, double position) throws Exception {
        MainActivity a = host();
        if (a == null || a.destroyed) throw new Exception("No se pudo iniciar la grabación.");
        synchronized (this) {
            if (running || starting) throw new Exception("Ya hay una grabación en curso.");
            if (minutes < 1 || minutes > 240) throw new Exception("Elige entre 1 y 240 minutos.");
            starting = true;
        }
        try {
            MediaEngine.ensure(a);
            chosen = choose(a, item.optString("name", "xupertv"));
            if (chosen == null) return new JSONObject().put("running", false).put("canceled", true);
            if (appContext.getCacheDir().getUsableSpace() < minutes * 60 * 170000L + 32 * 1048576L) {
                throw new Exception("No hay espacio suficiente para grabar.");
            }
            recording = new JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("profileId", a.store.profile().getString("id"))
                .put("name", item.optString("name"))
                .put("state", "recording")
                .put("createdAt", System.currentTimeMillis());
            a.recordingLibrary.put(recording);
            temporary = new File(appContext.getCacheDir(), "record-" + System.currentTimeMillis() + ".mp4");
            String kind = item.getString("kind");
            String url = a.provider.stream(kind, item.getString("id"), kind.equals("live") ? "ts" : item.optString("extension", "mp4"));
            ArrayList<String> args = new ArrayList<>(Arrays.asList("-hide_banner", "-loglevel", "error", "-y", "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5", "-rw_timeout", "25000000", "-user_agent", "VLC/3.0.23", "-threads", "2"));
            if (!kind.equals("live") && position > 0) args.addAll(Arrays.asList("-ss", String.valueOf(position)));
            args.addAll(Arrays.asList("-i", url, "-t", String.valueOf(minutes * 60), "-map", "0:v:0", "-map", "0:a:0?", "-sn", "-c:v", "copy", "-c:a", "copy", "-movflags", "+frag_keyframe+empty_moov+default_base_moof", "-f", "mp4", temporary.getAbsolutePath()));
            try {
                FFmpegKitConfig.setLogLevel(Level.AV_LOG_QUIET);
            } catch (Throwable e) {
                temporary.delete();
                a.recordingLibrary.put(recording.put("state", "error"));
                throw MediaEngine.failure(a, e);
            }
            completedOnce.set(false);
            running = true;
            stopping = false;
            deadline = () -> { if (running) stop(); };
            a.emit("recording-status", new JSONObject().put("running", true).put("minutes", minutes));
            try {
                a.main(() -> {
                    Intent foreground = new Intent(appContext, ImmediateRecordingService.class);
                    if (Build.VERSION.SDK_INT >= 26) appContext.startForegroundService(foreground);
                    else appContext.startService(foreground);
                    return true;
                });
                MediaJobCoordinator.shared.enqueue(recording.optString("id"), () -> {
                    try {
                        ui.postDelayed(deadline, minutes * 60000L);
                        session = FFmpegKit.executeWithArgumentsAsync(args.toArray(new String[0]), this::complete);
                        if (stopping && session != null) FFmpegKit.cancel(session.getSessionId());
                    } catch (Throwable error) {
                        complete(null);
                    }
                });
            } catch (Throwable e) {
                if (deadline != null) ui.removeCallbacks(deadline);
                running = false;
                appContext.stopService(new Intent(appContext, ImmediateRecordingService.class));
                temporary.delete();
                a.recordingLibrary.put(recording.put("state", "error"));
                throw MediaEngine.failure(a, e);
            }
            return new JSONObject().put("running", true);
        } finally {
            starting = false;
        }
    }

    void complete(FFmpegSession completed) {
        if (!completedOnce.compareAndSet(false, true)) return;
        if (deadline != null) ui.removeCallbacks(deadline);
        ReturnCode code = completed == null ? null : completed.getReturnCode();
        boolean ok = completed != null && ((code != null && ReturnCode.isSuccess(code)) || stopping) && temporary != null && temporary.exists() && temporary.length() > 1000;
        try {
            if (ok) ok = MediaFilePolicy.valid(temporary);
            if (ok && chosen != null) {
                OutputStream output = "file".equals(chosen.getScheme()) ? new FileOutputStream(chosen.getPath()) : appContext.getContentResolver().openOutputStream(chosen, "w");
                if (output == null) throw new IOException();
                try (InputStream input = new FileInputStream(temporary); OutputStream out = output) {
                    byte[] bytes = new byte[65536];
                    int n;
                    while ((n = input.read(bytes)) != -1) out.write(bytes, 0, n);
                }
            }
        } catch (Throwable e) {
            ok = false;
        }
        MainActivity a = host();
        try {
            if (recording != null) {
                recording.put("state", ok ? "available" : "error").put("uri", ok && chosen != null ? chosen.toString() : "").put("createdAt", System.currentTimeMillis()).put("expiresAt", ok ? System.currentTimeMillis() + RecordingLibrary.LIFE : 0);
                if (a != null) a.recordingLibrary.put(recording);
                else new RecordingLibrary(appContext).put(recording);
            }
        } catch (Exception ignored) {}
        if (!ok && chosen != null) {
            try {
                if ("file".equals(chosen.getScheme())) new File(chosen.getPath()).delete();
                else android.provider.DocumentsContract.deleteDocument(appContext.getContentResolver(), chosen);
            } catch (Exception ignored) {}
        }
        if (temporary != null) temporary.delete();
        running = false;
        session = null;
        if (recording != null) MediaJobCoordinator.shared.finish(recording.optString("id"));
        appContext.stopService(new Intent(appContext, ImmediateRecordingService.class));
        try {
            if (a != null && !a.destroyed) {
                a.emit("recording-status", new JSONObject().put("running", false).put("completed", ok).put("error", ok ? JSONObject.NULL : "No se pudo guardar la grabación. Comprueba espacio, destino y señal."));
            }
        } catch (Exception ignored) {}
        synchronized (RecordManager.class) {
            if (current == this) current = null;
        }
    }

    void stop() {
        stopping = true;
        if (recording != null && MediaJobCoordinator.shared.cancelQueued(recording.optString("id"))) {
            complete(null);
            return;
        }
        if (destination != null && !destination.isDone()) destination.complete(null);
        FFmpegSession s = session;
        if (s != null) FFmpegKit.cancel(s.getSessionId());
    }
}
