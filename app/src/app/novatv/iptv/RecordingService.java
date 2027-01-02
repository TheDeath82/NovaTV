package app.novatv.iptv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Records a live channel in the background. MPEG-TS streams are stored as they arrive.
 * HLS streams (.m3u8) are recorded by joining their segments into one .ts file.
 * The caller passes the stream URL (provider direct or via the own server).
 */
public class RecordingService extends Service {
    public static final String ACTION_START = "app.novatv.iptv.action.REC_START";
    public static final String ACTION_STOP = "app.novatv.iptv.action.REC_STOP";
    public static final String EXTRA_URL = "url";
    /** Second address tried when the first one fails (usually the .m3u8 address of the channel). */
    public static final String EXTRA_FALLBACK_URL = "fallbackUrl";
    public static final String EXTRA_TITLE = "title";
    /** Recording stops by itself at this time (ms). 0 = runs until stopped. */
    public static final String EXTRA_END_MS = "endMs";

    private static final String CHANNEL_ID = "recording";
    private static final int NOTIF_ID = 41;
    private static final long HLS_POLL_MS = 1500;
    private static final long MAX_FETCH_BYTES = 64L * 1024L * 1024L;

    private static volatile boolean active = false;
    private static volatile File activeFile = null;

    private volatile boolean stop = false;
    private volatile HttpURLConnection conn = null;
    private volatile File currentFile = null;
    private PowerManager.WakeLock wake = null;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static boolean isRecording() { return active; }
    public static File recordingFile() { return activeFile; }

    /** Folder for recordings (external app storage, internal storage as fallback). */
    public static File recordingsDir(Context ctx) {
        File dir = ctx.getExternalFilesDir("recordings");
        if (dir != null && (dir.exists() || dir.mkdirs())) return dir;
        File inner = new File(ctx.getFilesDir(), "recordings");
        if (!inner.exists()) inner.mkdirs();
        return inner;
    }

    /** Starts a recording from an activity, the guide or the alarm receiver. */
    public static void start(Context ctx, String url, String fallbackUrl, String title, long endMs) {
        Intent si = new Intent(ctx, RecordingService.class)
                .setAction(ACTION_START)
                .putExtra(EXTRA_URL, url == null ? "" : url)
                .putExtra(EXTRA_FALLBACK_URL, fallbackUrl == null ? "" : fallbackUrl)
                .putExtra(EXTRA_TITLE, title == null ? "" : title)
                .putExtra(EXTRA_END_MS, endMs);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(si);
        else ctx.startService(si);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopRecording();
            if (!active) {
                stopForegroundCompat();
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            String url = intent == null ? null : intent.getStringExtra(EXTRA_URL);
            String fallback = intent == null ? null : intent.getStringExtra(EXTRA_FALLBACK_URL);
            String title = intent == null ? null : intent.getStringExtra(EXTRA_TITLE);
            String display = title == null || title.trim().isEmpty() ? Loc.s(R.string.m_recording_2) : title.trim();
            // Always call startForeground for a start request, even when already recording or the URL is empty.
            // Otherwise Android 12+ stops the app after 5 seconds (ForegroundServiceDidNotStartInTimeException).
            startForegroundCompat(buildNotification(display));
            if (!active) {
                long endMs = intent == null ? 0 : intent.getLongExtra(EXTRA_END_MS, 0);
                if (url == null || url.isEmpty()) {
                    stopForegroundCompat();
                    stopSelf();
                    return START_NOT_STICKY;
                }
                startRecording(url, fallback == null ? "" : fallback, display, endMs);
            }
        }
        return START_NOT_STICKY;
    }

    private void startRecording(String url, String fallback, String title, long endMs) {
        File dir = recordingsDir(this);
        if (!dir.exists()) dir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String safe = title.replaceAll("[^A-Za-z0-9ÄÖÜäöüß._-]+", "_");
        if (safe.length() > 40) safe = safe.substring(0, 40);
        if (safe.isEmpty()) safe = Loc.s(R.string.m_recording_2);
        File file = new File(dir, safe + "_" + stamp + ".ts");
        int suffix = 2;
        while (file.exists()) {
            file = new File(dir, safe + "_" + stamp + "_" + suffix + ".ts");
            suffix++;
        }

        active = true;
        activeFile = file;
        currentFile = file;
        stop = false;

        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                long hold = 6 * 60 * 60 * 1000L;
                if (endMs > System.currentTimeMillis()) {
                    hold = Math.min(12 * 60 * 60 * 1000L, endMs - System.currentTimeMillis() + 120000L);
                }
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NovaTV:recording");
                wake.setReferenceCounted(false);
                wake.acquire(hold);
            }
        } catch (Throwable ignored) { }

        final File recFile = file;
        new Thread(() -> recordLoop(url, fallback, recFile, endMs), "novatv-recording").start();
    }

    private void startForegroundCompat(Notification notif) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Throwable t) {
            try { startForeground(NOTIF_ID, notif); } catch (Throwable ignored) { }
        }
    }

    private void recordLoop(String url, String fallback, File file, long endAt) {
        try {
            boolean ok = recordOne(url, file, endAt);
            if (!ok && !stop && hasTime(endAt) && fallback != null && !fallback.isEmpty() && !fallback.equals(url)) {
                // Some providers only deliver HLS (.m3u8): try the fallback address.
                recordOne(fallback, file, endAt);
            }
        } catch (Throwable ignored) { }
        mainHandler.post(() -> finish(file));
    }

    private static boolean hasTime(long endAt) {
        return endAt <= 0 || System.currentTimeMillis() < endAt;
    }

    private boolean recordOne(String url, File file, long endAt) {
        if (url == null || url.isEmpty()) return false;
        String low = url.toLowerCase(Locale.US);
        // Direct HLS URLs end in .m3u8; via the own server the URL carries ext=m3u8.
        if (low.contains(".m3u8") || low.contains("ext=m3u8")) return recordHls(url, file, endAt);
        return recordStream(url, file, endAt);
    }

    /** Raw copy of a continuous MPEG-TS stream. */
    private boolean recordStream(String url, File file, long endAt) {
        HttpURLConnection c = null;
        long written = 0;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
            conn = c;
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return false;
            InputStream in = c.getInputStream();
            FileOutputStream fos = new FileOutputStream(file, false);
            BufferedOutputStream out = new BufferedOutputStream(fos, 64 * 1024);
            byte[] buf = new byte[16 * 1024];
            int n;
            while (!stop && hasTime(endAt) && (n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                written += n;
            }
            out.flush();
            out.close();
            in.close();
        } catch (Throwable ignored) {
            // Network ended, user stopped, stream ended or the address is wrong.
        } finally {
            conn = null;
            if (c != null) {
                try { c.disconnect(); } catch (Throwable ignored) { }
            }
        }
        if (written == 0) {
            try { if (file.exists()) file.delete(); } catch (Throwable ignored) { }
        }
        return written > 0;
    }

    /** Records an HLS live or VOD playlist by downloading its segments into one .ts file. */
    private boolean recordHls(String url, File file, long endAt) {
        String playlistUrl = url;
        Set<String> seen = new HashSet<>();
        long written = 0;
        FileOutputStream fos = null;
        String[] finalUrl = new String[1];
        try {
            int failedLoads = 0;
            while (!stop && hasTime(endAt)) {
                finalUrl[0] = null;
                String text = fetchText(playlistUrl, finalUrl);
                if (text == null || text.isEmpty()) {
                    failedLoads++;
                    if (failedLoads >= 4) break;
                    sleepQuiet(HLS_POLL_MS);
                    continue;
                }
                failedLoads = 0;
                // Relative entries refer to the final playlist URL (after redirects, e.g. via own server).
                String base = finalUrl[0] == null ? playlistUrl : finalUrl[0];
                if (text.contains("#EXT-X-STREAM-INF")) {
                    // Master playlist: use the first variant stream.
                    String variant = null;
                    boolean nextIsVariant = false;
                    for (String raw : text.split("\\r?\\n")) {
                        String line = raw.trim();
                        if (line.isEmpty()) continue;
                        if (line.startsWith("#EXT-X-STREAM-INF")) { nextIsVariant = true; continue; }
                        if (nextIsVariant && !line.startsWith("#")) {
                            variant = resolve(base, line);
                            break;
                        }
                    }
                    if (variant == null) break;
                    playlistUrl = variant;
                    continue;
                }
                boolean endList = text.contains("#EXT-X-ENDLIST");
                ArrayList<String> segments = new ArrayList<>();
                for (String raw : text.split("\\r?\\n")) {
                    String line = raw.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    segments.add(resolve(base, line));
                }
                boolean segmentFailed = false;
                for (String seg : segments) {
                    if (stop || !hasTime(endAt)) break;
                    if (!seen.add(seg)) continue;
                    byte[] data = fetchBytes(seg);
                    if (stop) break;
                    if (data == null || data.length == 0) {
                        // Do not append later segments after a gap: that would corrupt the recording.
                        segmentFailed = true;
                        break;
                    }
                    if (fos == null) fos = new FileOutputStream(file, false);
                    fos.write(data);
                    written += data.length;
                }
                if (fos != null) {
                    try { fos.flush(); } catch (Throwable ignored) { }
                }
                if (segmentFailed || stop || !hasTime(endAt)) break;
                if (endList) break;
                sleepQuiet(HLS_POLL_MS);
            }
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) {
                try { fos.flush(); } catch (Throwable ignored) { }
                try { fos.close(); } catch (Throwable ignored) { }
            }
        }
        if (written == 0) {
            try { if (file.exists()) file.delete(); } catch (Throwable ignored) { }
        }
        return written > 0;
    }

    private static String resolve(String base, String ref) {
        try {
            return new URL(new URL(base), ref).toString();
        } catch (Exception e) {
            return ref;
        }
    }

    private String fetchText(String url, String[] finalUrl) {
        HttpURLConnection c = null;
        try {
            c = open(url);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return null;
            finalUrl[0] = c.getURL().toString();
            InputStream in = c.getInputStream();
            byte[] data = readAll(in);
            return new String(data, "UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                try { c.disconnect(); } catch (Throwable ignored) { }
            }
        }
    }

    private byte[] fetchBytes(String url) {
        HttpURLConnection c = null;
        try {
            c = open(url);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return null;
            return readAll(c.getInputStream());
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                try { c.disconnect(); } catch (Throwable ignored) { }
            }
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
        return c;
    }

    private byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[32 * 1024];
        long total = 0;
        int n;
        try {
            while (!stop && (n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_FETCH_BYTES) throw new java.io.IOException("too_large");
                bos.write(buf, 0, n);
            }
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
        return bos.toByteArray();
    }

    private static void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }

    /** Final cleanup of one recording; runs on the main thread so a new start cannot interleave. */
    private void finish(File file) {
        if (file != null && file.length() == 0) {
            try { file.delete(); } catch (Throwable ignored) { }
        }
        if (!active || activeFile != file) return;
        active = false;
        activeFile = null;
        currentFile = null;
        stop = true;
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Throwable ignored) { }
        wake = null;
        try { stopForegroundCompat(); } catch (Throwable ignored) { }
        stopSelf();
    }

    private void stopRecording() {
        stop = true;
        HttpURLConnection c = conn;
        if (c != null) {
            try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    /** Service.stopForeground(int) exists only since Android 7.0 (API 24). */
    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
    }

    /** Notification when a planned recording cannot start because another recording is running. */
    public static void notifyNotStarted(Context ctx) {
        notifySimple(ctx, 43, Loc.s(R.string.rec_running_title), Loc.s(R.string.m_a_recording_is_already_running));
    }

    /** Notification when a planned recording failed to start (e.g. missing stream address). */
    public static void notifyStartFailed(Context ctx) {
        notifySimple(ctx, 44, Loc.s(R.string.m_recordings), Loc.s(R.string.m_scheduled_recording_could_not_be_sta));
    }

    private static void notifySimple(Context ctx, int id, String title, String text) {
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, Loc.s(R.string.rec_title), NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(ctx, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(ctx, CHANNEL_ID);
            else b = new Notification.Builder(ctx);
            b.setSmallIcon(R.drawable.ic_rec_on)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(pi);
            nm.notify(id, b.build());
        } catch (Throwable ignored) { }
    }

    private Notification buildNotification(String title) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, Loc.s(R.string.m_recordings), NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(Loc.s(R.string.m_active_recordings));
            nm.createNotificationChannel(ch);
        }
        Intent stopIntent = new Intent(this, RecordingService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 42, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, CHANNEL_ID);
        else b = new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_rec_on)
                .setContentTitle(Loc.s(R.string.m_recording_running))
                .setContentText(title)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        try {
            b.addAction(new Notification.Action.Builder(R.drawable.ic_rec_on, Loc.s(R.string.m_stop), stopPi).build());
        } catch (Throwable ignored) { }
        return b.build();
    }

    @Override
    public void onDestroy() {
        stop = true;
        HttpURLConnection c = conn;
        if (c != null) {
            try { c.disconnect(); } catch (Throwable ignored) { }
        }
        File mine = currentFile;
        if (mine != null && activeFile == mine) {
            active = false;
            activeFile = null;
        }
        currentFile = null;
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Throwable ignored) { }
        wake = null;
        super.onDestroy();
    }
}
