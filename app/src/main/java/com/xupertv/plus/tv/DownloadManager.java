package com.xupertv.plus.tv;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.lang.ref.WeakReference;
import com.arthenica.ffmpegkit.*;

final class DownloadManager {
    static DownloadManager current;
    final Context context;
    final SharedPreferences disk;
    volatile WeakReference<MainActivity> activity;
    volatile boolean running, preparing, canceled;
    volatile FFmpegSession session;
    volatile JSONObject status = new JSONObject();
    volatile CompletableFuture<Uri> destination;
    volatile String filename;
    volatile Uri chosen;
    volatile File temporary;
    JSONObject quote;
    String token, identity, url;
    long quotedAt;
    volatile long lastUpdate;
    volatile double duration;
    volatile String reservationDay;
    volatile boolean reserved;
    volatile String jobId = "download-" + UUID.randomUUID();
    final AtomicBoolean completedOnce = new AtomicBoolean(false);

    static synchronized DownloadManager attach(MainActivity a) {
        if (current == null) current = new DownloadManager(a);
        current.activity = new WeakReference<>(a);
        return current;
    }

    DownloadManager(MainActivity a) {
        context = a.getApplicationContext();
        disk = context.getSharedPreferences("nook-download-device", Context.MODE_PRIVATE);
        activity = new WeakReference<>(a);
        try {
            status = new JSONObject(disk.getString("last", "{}"));
            if (status.optBoolean("running")) {
                status.put("running", false).put("completed", false).put("error", "La descarga se interrumpió. Vuelve a iniciarla.");
            }
        } catch (Exception ignored) {}
        File[] files = context.getCacheDir().listFiles();
        if (files != null) for (File f : files) if (f.getName().startsWith("download-") && f.getName().endsWith(".mp4")) f.delete();
    }

    synchronized JSONObject quota() throws Exception { return DownloadPolicy.quota(new JSONObject(disk.getString("quota", "{}")), DownloadPolicy.day()); }

    synchronized JSONObject reserve() throws Exception {
        JSONObject q = quota();
        if (q.getInt("remaining") == 0) throw new Exception("Llegaste al límite de 3 descargas de hoy en este dispositivo.");
        q.put("used", q.getInt("used") + 1).put("remaining", q.getInt("remaining") - 1);
        if (!disk.edit().putString("quota", q.toString()).commit()) throw new Exception("No se pudo guardar el límite diario.");
        return q;
    }

    JSONObject snapshot() throws Exception { return new JSONObject(status.toString()).put("running", running).put("quota", quota()); }

    JSONObject inspect(JSONObject item, String stream, String owner) throws Exception { return inspect(item, stream, owner, new JSONObject()); }

    JSONObject inspect(JSONObject item, String stream, String owner, JSONObject fallback) throws Exception {
        if (running || preparing) throw new Exception("Ya hay una descarga en curso.");
        if (quota().getInt("remaining") == 0) throw new Exception("Llegaste al límite de 3 descargas de hoy en este dispositivo.");
        CompletableFuture<MediaInformation> result = new CompletableFuture<>();
        MediaInformationSession probe;
        MediaEngine.ensure(context);
        try {
            probe = FFprobeKit.getMediaInformationFromCommandAsync("-rw_timeout 15000000 -user_agent VLC/3.0.23 -v quiet -print_format json -show_format -show_streams -i " + quoteArg(stream), completed -> result.complete(completed.getMediaInformation()), log -> {}, 2000);
        } catch (Throwable e) {
            throw MediaEngine.failure(context, e);
        }
        MediaInformation info;
        try {
            info = result.get(20, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            FFmpegKit.cancel(probe.getSessionId());
            info = null;
        } catch (ExecutionException e) {
            info = null;
        }
        JSONObject source = new JSONObject(fallback.toString());
        if (info != null) {
            double seconds = number(info.getDuration());
            if (seconds > 0) source.put("duration", seconds);
            source.put("bytes", number(info.getSize())).put("bitrate", number(info.getBitrate()));
        }
        boolean video = info == null;
        for (StreamInformation s : info == null || info.getStreams() == null ? Collections.<StreamInformation>emptyList() : info.getStreams()) {
            if ("video".equals(s.getType())) {
                source.put("width", s.getWidth()).put("height", s.getHeight()).put("codec", s.getCodec());
                video = true;
                break;
            }
        }
        if (!video) throw new Exception("El contenido no tiene vídeo.");
        synchronized (this) {
            quote = new JSONObject().put("item", item).put("source", source);
            url = stream;
            identity = owner;
            token = UUID.randomUUID().toString();
            quotedAt = System.currentTimeMillis();
            return new JSONObject().put("token", token).put("source", source).put("quota", quota());
        }
    }

    static double number(String text) {
        try {
            double n = Double.parseDouble(text);
            return Double.isFinite(n) && n > 0 ? n : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    static String quoteArg(String value) { return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }

    synchronized JSONObject quote(String id, String owner) throws Exception {
        if (quote == null || !Objects.equals(token, id) || !Objects.equals(identity, owner) || System.currentTimeMillis() - quotedAt > 600000) {
            throw new Exception("La información caducó. Vuelve a abrir Descargar.");
        }
        return quote;
    }

    Uri choose(MainActivity a, String name) throws Exception {
        if (a.television) {
            File base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            File folder = new File(base == null ? context.getFilesDir() : base, "XuperTV/Downloads");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No se pudo preparar la carpeta de descargas.");
            String safe = name.replaceAll("[^\\p{L}\\p{N} ._-]", "_");
            if (safe.length() > 90) safe = safe.substring(0, 90);
            return Uri.fromFile(new File(folder, safe + "-" + System.currentTimeMillis() + ".mp4"));
        }
        destination = new CompletableFuture<>();
        filename = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (filename.length() > 90) filename = filename.substring(0, 90);
        filename += ".mp4";
        a.ui.post(() -> {
            Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/mp4").putExtra(Intent.EXTRA_TITLE, filename);
            try {
                if (a.pip != null) { a.pip.choosing = true; a.pip.update(); }
                a.startActivityForResult(picker, 702);
            } catch (ActivityNotFoundException e) {
                if (a.pip != null) { a.pip.choosing = false; a.pip.update(); }
                ArrayList<File> folders = new ArrayList<>();
                ArrayList<String> labels = new ArrayList<>();
                for (File f : a.getExternalFilesDirs(Environment.DIRECTORY_MOVIES)) {
                    if (f != null) {
                        folders.add(f);
                        labels.add(folders.size() == 1 ? "Películas · dispositivo" : "Películas · externo / USB");
                    }
                }
                if (folders.isEmpty()) { destination.complete(null); return; }
                new AlertDialog.Builder(a)
                    .setTitle("Dónde guardar el MP4")
                    .setItems(labels.toArray(new String[0]), (d, n) -> {
                        File f = folders.get(n);
                        f.mkdirs();
                        destination.complete(Uri.fromFile(new File(f, UUID.randomUUID() + "-" + filename)));
                    })
                    .setNegativeButton("Cancelar", (d, w) -> destination.complete(null))
                    .setOnCancelListener(d -> destination.complete(null))
                    .show();
            }
        });
        try {
            return destination.get(10, TimeUnit.MINUTES);
        } catch (TimeoutException e) {
            destination.complete(null);
            return null;
        }
    }

    void result(int result, Intent data) {
        MainActivity attached = activity.get();
        if (attached != null && attached.pip != null) { attached.pip.choosing = false; attached.pip.update(); }
        if (destination != null && !destination.isDone()) {
            Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
            if (uri != null) {
                try {
                    context.getContentResolver().takePersistableUriPermission(uri, data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
                } catch (Exception ignored) {}
            }
            destination.complete(uri);
        }
    }

    JSONObject start(MainActivity a, JSONObject options, Callable<Void> validate) throws Exception {
        final JSONObject q;
        final String stream;
        synchronized (this) {
            if (running || preparing) throw new Exception("Ya hay una descarga en curso.");
            q = quote(options.getString("token"), a.downloadIdentity());
            stream = url;
            preparing = true;
        }
        boolean service = false;
        try {
            MediaEngine.ensure(context);
            JSONObject plan = DownloadPolicy.plan(q.getJSONObject("source"), options.getString("quality"), options.optDouble("targetMB", 0));
            if (quota().getInt("remaining") == 0) throw new Exception("Llegaste al límite de 3 descargas de hoy en este dispositivo.");
            chosen = choose(a, q.getJSONObject("item").optString("name", "xupertv"));
            if (chosen == null) return new JSONObject().put("canceled", true).put("running", false);
            quote(options.getString("token"), a.downloadIdentity());
            validate.call();
            long estimate = plan.optLong("estimatedBytes");
            if (estimate > 0 && context.getCacheDir().getUsableSpace() < estimate * 1.15) {
                throw new Exception("No hay suficiente espacio temporal en el dispositivo.");
            }
            if (estimate > 0 && "file".equals(chosen.getScheme())) {
                File parent = new File(chosen.getPath()).getParentFile();
                if (parent != null && parent.getUsableSpace() < estimate * 1.1) {
                    throw new Exception("No hay suficiente espacio en la carpeta de destino.");
                }
            }
            try (OutputStream out = "file".equals(chosen.getScheme()) ? new FileOutputStream(chosen.getPath()) : context.getContentResolver().openOutputStream(chosen, "w")) {
                if (out == null) throw new IOException();
            } catch (Exception e) {
                throw new Exception("No se puede escribir en ese destino.");
            }
            temporary = new File(context.getCacheDir(), "download-" + UUID.randomUUID() + ".mp4");
            JSONObject reservation = reserve();
            reservationDay = reservation.optString("day");
            reserved = true;
            canceled = false;
            completedOnce.set(false);
            jobId = "download-" + UUID.randomUUID();
            duration = plan.optDouble("duration");
            running = true;
            status = new JSONObject().put("running", true).put("name", q.getJSONObject("item").optString("name")).put("progress", 0).put("bytes", 0).put("destinationLabel", chosen.toString());
            Intent intent = new Intent(context, DownloadService.class);
            a.main(() -> {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
                else context.startService(intent);
                return true;
            });
            service = true;
            token = null;
            FFmpegKitConfig.setLogLevel(Level.AV_LOG_QUIET);
            status.put("state", "queued");
            final String activeJobId = jobId;
            MediaJobCoordinator.shared.enqueue(activeJobId, () -> {
                try {
                    status.put("state", "downloading");
                    emit();
                    session = FFmpegKit.executeWithArgumentsAsync(DownloadPolicy.args(stream, temporary.getAbsolutePath(), plan), this::complete, log -> {}, s -> {
                        if (System.currentTimeMillis() - lastUpdate < 1000) return;
                        lastUpdate = System.currentTimeMillis();
                        try {
                            status = new JSONObject(status.toString()).put("progress", duration > 0 ? Math.min(99, (int) (s.getTime() / 1000 / duration * 100)) : 0).put("bytes", s.getSize());
                            emit();
                        } catch (Exception ignored) {}
                    });
                    if (canceled && session != null) FFmpegKit.cancel(session.getSessionId());
                } catch (Throwable error) {
                    complete(null);
                }
            });
            emit();
            return snapshot();
        } catch (Throwable e) {
            refund();
            running = false;
            if (temporary != null) temporary.delete();
            if (service) context.stopService(new Intent(context, DownloadService.class));
            if (e instanceof Exception) throw (Exception) e;
            throw MediaEngine.failure(context, e);
        } finally {
            preparing = false;
        }
    }

    void complete(FFmpegSession result) {
        if (!completedOnce.compareAndSet(false, true)) return;
        ReturnCode code = result == null ? null : result.getReturnCode();
        boolean ok = code != null && ReturnCode.isSuccess(code) && !canceled && temporary != null && temporary.length() > 1000;
        long bytes = temporary == null ? 0 : temporary.length();
        try {
            if (ok) {
                MediaInformation info = FFprobeKit.getMediaInformation(temporary.getAbsolutePath()).getMediaInformation();
                ok = info != null && info.getStreams() != null && info.getStreams().stream().anyMatch(t -> "video".equals(t.getType())) && (duration <= 0 || number(info.getDuration()) >= duration - Math.max(3, duration * .02));
            }
            if (ok && chosen != null) {
                status = new JSONObject(status.toString()).put("progress", 99).put("name", status.optString("name") + " · guardando");
                emit();
                try (InputStream input = new FileInputStream(temporary); OutputStream out = "file".equals(chosen.getScheme()) ? new FileOutputStream(chosen.getPath()) : context.getContentResolver().openOutputStream(chosen, "w")) {
                    if (out == null) throw new IOException();
                    byte[] buffer = new byte[65536];
                    int n;
                    while ((n = input.read(buffer)) != -1) {
                        if (canceled) throw new IOException();
                        out.write(buffer, 0, n);
                    }
                }
            }
        } catch (Throwable e) {
            ok = false;
        }
        if (temporary != null) temporary.delete();
        if (!ok && chosen != null) {
            try {
                if ("file".equals(chosen.getScheme())) new File(chosen.getPath()).delete();
                else android.provider.DocumentsContract.deleteDocument(context.getContentResolver(), chosen);
            } catch (Exception ignored) {}
        }
        if (!ok) refund();
        else reserved = false;
        running = false;
        session = null;
        MediaJobCoordinator.shared.finish(jobId);
        try {
            status = new JSONObject(status.toString())
                .put("running", false)
                .put("completed", ok)
                .put("state", ok ? "completed" : canceled ? "canceled" : "error")
                .put("exitCode", code == null ? -1 : code.getValue())
                .put("canceled", canceled)
                .put("bytes", ok ? bytes : 0)
                .put("progress", ok ? 100 : 0)
                .put("error", ok || canceled ? JSONObject.NULL : "No se pudo completar el MP4. Comprueba señal, destino y espacio.");
            disk.edit().putString("last", status.toString()).apply();
            emit();
        } catch (Exception ignored) {}
        context.stopService(new Intent(context, DownloadService.class));
    }

    synchronized void refund() {
        if (!reserved) return;
        reserved = false;
        try {
            JSONObject q = quota();
            if (q.optString("day").equals(reservationDay)) {
                q.put("used", Math.max(0, q.optInt("used") - 1));
                disk.edit().putString("quota", q.toString()).apply();
            }
        } catch (Exception ignored) {}
    }

    void emit() {
        try {
            JSONObject s = snapshot();
            MainActivity a = activity.get();
            if (a != null && !a.destroyed) a.emit("download-status", s);
            DownloadService service = DownloadService.current;
            if (service != null && running) service.update(status.optInt("progress"));
            disk.edit().putString("last", status.toString()).apply();
        } catch (Exception ignored) {}
    }

    JSONObject cancel() throws Exception {
        canceled = true;
        if (destination != null && !destination.isDone()) destination.complete(null);
        if (MediaJobCoordinator.shared.cancelQueued(jobId)) {
            complete(null);
            return snapshot();
        }
        FFmpegSession s = session;
        if (s != null) FFmpegKit.cancel(s.getSessionId());
        return snapshot();
    }

    void detach(MainActivity a) {
        if (activity.get() == a) activity.clear();
        if (destination != null && !destination.isDone()) destination.complete(null);
    }
}
