package app.novatv.iptv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Async image loader with memory and disk cache for logos and posters. */
public final class ImageLoader {
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(10 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** URLs that failed recently (ms timestamp); avoids endless retries of dead logo hosts while scrolling. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> FAILED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long FAIL_TTL_MS = 5 * 60 * 1000L;
    private static File dir;

    private ImageLoader() { }

    public static void init(Context ctx) {
        dir = new File(ctx.getCacheDir(), "images");
        if (!dir.exists()) dir.mkdirs();
    }

    /** Drops memory cache, failure list and cached image files (e.g. after an account switch). */
    public static void clear(Context ctx) {
        MEM.evictAll();
        FAILED.clear();
        File d = new File(ctx.getApplicationContext().getCacheDir(), "images");
        dir = d;
        File[] files = d.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
    }

    public static void load(String url, ImageView iv) {
        final String u = url == null ? "" : url.trim();
        iv.setTag(u);
        if (u.isEmpty()) {
            iv.setImageResource(R.drawable.ic_tv);
            iv.setAlpha(0.28f);
            return;
        }
        Bitmap cached = MEM.get(u);
        if (cached != null) {
            iv.setImageBitmap(cached);
            iv.setAlpha(1f);
            return;
        }
        iv.setImageResource(R.drawable.ic_tv);
        iv.setAlpha(0.28f);
        Long failedAt = FAILED.get(u);
        if (failedAt != null) {
            if (System.currentTimeMillis() - failedAt < FAIL_TTL_MS) return;
            FAILED.remove(u);
        }
        final Context app = iv.getContext().getApplicationContext();
        POOL.execute(() -> {
            final Bitmap bm = fetch(u, app);
            if (bm != null) {
                FAILED.remove(u);
                MEM.put(u, bm);
                MAIN.post(() -> {
                    if (u.equals(iv.getTag())) {
                        iv.setImageBitmap(bm);
                        iv.setAlpha(1f);
                    }
                });
            } else {
                if (FAILED.size() > 2000) FAILED.clear();
                FAILED.put(u, System.currentTimeMillis());
            }
        });
    }

    private static Bitmap fetch(String u, Context app) {
        try {
            if (dir == null) init(app);
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, sha1(u));
            Bitmap bm = null;
            if (f.exists()) bm = decodeFile(f);
            if (bm == null) {
                byte[] data = download(u);
                if (data == null) return null;
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                int sample = 1;
                int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
                while (maxDim / sample > 560) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                bm = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                if (bm == null) return null;
                if (bm.getWidth() > 420) {
                    int h = Math.max(1, bm.getHeight() * 420 / bm.getWidth());
                    Bitmap scaled = Bitmap.createScaledBitmap(bm, 420, h, true);
                    if (scaled != bm) {
                        bm.recycle();
                        bm = scaled;
                    }
                }
                try {
                    File parent = f.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    FileOutputStream fos = new FileOutputStream(f);
                    bm.compress(Bitmap.CompressFormat.JPEG, 85, fos);
                    fos.close();
                } catch (Exception ignored) { }
            }
            return bm;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap decodeFile(File f) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] download(String u) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "NovaTV/" + Config.VERSION_NAME);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 6 * 1024 * 1024) break;
                bos.write(buf, 0, n);
            }
            in.close();
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return "x" + s.hashCode();
        }
    }
}
