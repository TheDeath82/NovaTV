package app.novatv.iptv;

import android.content.Context;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * EPG for the direct mode (no maintenance server): loads the provider's XMLTV
 * list (xmltv.php) straight from the provider, parses it as a stream directly
 * into compact local per-channel files and caches it for 12 hours. Channels
 * without XMLTV data fall back to player_api.php?action=get_simple_data_table.
 *
 * The request/response format is identical to epg.php of the maintenance
 * server: {"ok":true,"channels":{"<stream_id>":[{"s":..,"e":..,"t":..,"d":..,"c":..}]}}.
 */
final class DirectEpg {
    private static final long XMLTV_TTL_MS = Catalog.REFRESH_MS;
    private static final long FAIL_BACKOFF_MS = 15L * 60 * 1000;
    private static final long SIMPLE_TTL_MS = 10L * 60 * 1000;
    private static final int MAX_PER_CHANNEL = 2000;
    private static final long MIN_START_SKEW_S = 2L * 86400;
    /** Programmes starting later than this are not needed: the guide ends at day +6. */
    private static final long MAX_START_AHEAD_S = 8L * 86400;
    private static final int MAX_TITLE_CHARS = 200;
    private static final int MAX_DESC_CHARS = 600;
    private static final int MAX_CAT_CHARS = 80;
    private static final int META_FORMAT = 2;
    private static final Object XML_LOCK = new Object();

    /** Progress of the background XMLTV refresh (shown in the main progress bar). */
    static final int PROGRESS_IDLE = 0;
    static final int PROGRESS_PREPARE = 1;
    static final int PROGRESS_LOAD = 2;

    static final class Progress {
        final boolean active;
        final int phase;
        final long bytes;
        final long total;
        final long items;

        Progress(boolean active, int phase, long bytes, long total, long items) {
            this.active = active;
            this.phase = phase;
            this.bytes = bytes;
            this.total = total;
            this.items = items;
        }
    }

    private static volatile Progress progress = new Progress(false, PROGRESS_IDLE, 0, -1, 0);
    private static volatile boolean refreshing = false;
    private static volatile long completedGen = 0;
    private static volatile boolean lastOk = false;
    private static final Object BG_LOCK = new Object();
    private static boolean bgScheduled = false;
    private static boolean bgForce = false;
    /** Generation of the EPG data; increased when the account data is cleared. */
    private static final AtomicLong DATA_GEN = new AtomicLong(1);
    /** Generation the currently running worker belongs to. */
    private static volatile long activeGen = 0;

    /**
     * Lets a running XMLTV refresh discard its result and start again for the new account
     * (called when cached account data is cleared).
     */
    static void invalidate() {
        DATA_GEN.incrementAndGet();
        synchronized (BG_LOCK) {
            if (bgScheduled) bgForce = true;
        }
    }
    private static final ExecutorService BG_POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "novatv-epg");
        t.setDaemon(true);
        return t;
    });

    static Progress progress() { return progress; }

    /** True while the background XMLTV refresh is running. */
    static boolean isRefreshing() { return refreshing; }

    /** Increments after each finished background refresh; lets the UI react without busy waiting. */
    static long completedGen() { return completedGen; }

    /** Result of the last finished background refresh. */
    static boolean lastOk() { return lastOk; }

    /** True when a complete XMLTV cache exists (fresh or stale). */
    static boolean hasData(Context ctx) {
        return hasXmltv(epgDir(ctx));
    }
    private static final Pattern XMLTV_TIME = Pattern.compile(
            "^(\\d{4})(\\d{2})(\\d{2})(\\d{2})(\\d{2})(\\d{2})?(?:\\s*([+-])(\\d{2})(\\d{2}))?$");
    private DirectEpg() { }

    private static final class Item {
        long s;
        long e;
        String t;
        String d;
        String c;

        Item(long s, long e, String t, String d, String c) {
            this.s = s;
            this.e = e;
            this.t = t == null ? "" : t;
            this.d = d == null ? "" : d;
            this.c = c == null ? "" : c;
        }
    }

    /**
     * Like window(), but skipSimpleWhenXml avoids thousands of get_simple_data_table calls for
     * channels missing in a present XMLTV file (used by the guide search over all channels).
     */
    static JSONObject window(Context ctx, Api api, long from, long to, String channelsCsv, boolean skipSimpleWhenXml)
            throws IOException, JSONException {
        List<String> ids = new ArrayList<>();
        if (channelsCsv != null) {
            for (String part : channelsCsv.split(",")) {
                String c = part.trim();
                if (c.isEmpty() || ids.contains(c)) continue;
                if (!c.matches("[A-Za-z0-9_.\\-]{1,64}")) continue;
                ids.add(c);
                if (ids.size() >= 200) break;
            }
        }
        JSONObject channelsOut = new JSONObject();
        if (ids.isEmpty()) {
            return new JSONObject().put("ok", true).put("channels", channelsOut);
        }

        File dir = epgDir(ctx);
        if (!dir.exists()) dir.mkdirs();

        // Only resolve the visible/requested stream ids instead of loading all 800,000 mappings.
        Map<String, String> epgIds = Catalog.epgIdsForStreams(ctx, ids);

        // Never download or parse XMLTV in a request thread: serve the existing cache and refresh
        // in the background. While the very first XMLTV load runs, skip the per-channel fallback
        // calls so lists and the guide open at once instead of waiting minutes for EPG data.
        boolean fresh = isFresh(ctx);
        boolean xmlOk = fresh || hasXmltv(dir);
        boolean refreshBusy = false;
        if (!fresh) refreshBusy = refreshInBackground(ctx, false);
        boolean skipSimple = skipSimpleWhenXml || (refreshBusy && !xmlOk);
        Map<String, List<Item>> resolved = new HashMap<>();
        List<String> needSimple = new ArrayList<>();
        for (String id : ids) {
            List<Item> xmlItems = null;
            if (xmlOk) {
                String epgId = epgIds.get(id);
                if (epgId != null && !epgId.isEmpty()) {
                    xmlItems = readItems(new File(dir, "ch_" + md5(epgId) + ".tsv"));
                }
            }
            if (xmlItems != null) resolved.put(id, xmlItems);
            else if (!(skipSimple && xmlOk) && !(refreshBusy && !xmlOk)) needSimple.add(id);
        }

        if (!needSimple.isEmpty()) {
            Map<String, List<Item>> simple = fetchSimple(dir, api, needSimple);
            for (String id : needSimple) {
                List<Item> list = simple.get(id);
                if (list != null) resolved.put(id, list);
            }
        }

        for (String id : ids) {
            List<Item> items = resolved.get(id);
            JSONArray list = new JSONArray();
            if (items != null) {
                for (Item it : items) {
                    if (it.e <= from || it.s >= to) continue;
                    JSONObject o = new JSONObject();
                    o.put("s", it.s);
                    o.put("e", it.e);
                    o.put("t", it.t.isEmpty() ? Loc.s(R.string.m_no_title) : it.t);
                    o.put("d", it.d);
                    o.put("c", it.c);
                    list.put(o);
                }
            }
            channelsOut.put(id, list);
        }
        return new JSONObject().put("ok", true).put("channels", channelsOut);
    }

    // ------------------------------------------------------------ cache state / refresh

    private static File epgDir(Context ctx) {
        return new File(new File(ctx.getFilesDir(), "epg"), "xmltv");
    }

    static boolean isFresh(Context ctx) {
        JSONObject meta = readJson(new File(epgDir(ctx), "meta.json"));
        if (meta == null || meta.optInt("format", 0) != META_FORMAT) return false;
        long fetched = meta.optLong("fetched_at", 0);
        return fetched > 0 && "xmltv".equals(meta.optString("source", ""))
                && (System.currentTimeMillis() - fetched * 1000L) < XMLTV_TTL_MS;
    }

    /** Time until the TV guide is due for a refresh (or until the next retry after a failure). */
    static long millisUntilRefresh(Context ctx) {
        File dir = epgDir(ctx);
        long now = System.currentTimeMillis();
        if (isFresh(ctx)) {
            JSONObject meta = readJson(new File(dir, "meta.json"));
            long fetched = meta == null ? 0 : meta.optLong("fetched_at", 0);
            return Math.max(0L, fetched * 1000L + XMLTV_TTL_MS - now);
        }
        JSONObject fail = readJson(new File(dir, "fail.json"));
        if (fail != null) {
            long retry = fail.optLong("retry_at", 0) * 1000L;
            if (retry > now) return retry - now;
        }
        return 0L;
    }

    private static boolean hasXmltv(File dir) {
        JSONObject meta = readJson(new File(dir, "meta.json"));
        return meta != null && meta.optInt("format", 0) == META_FORMAT
                && meta.optLong("fetched_at", 0) > 0 && "xmltv".equals(meta.optString("source", ""));
    }

    private static boolean retryPending(Context ctx) {
        JSONObject fail = readJson(new File(epgDir(ctx), "fail.json"));
        return fail != null && fail.optLong("retry_at", 0) > System.currentTimeMillis() / 1000L;
    }

    /**
     * Starts the XMLTV refresh in the background (single worker, never blocks lists or search).
     * Returns true when a refresh is now running or was scheduled. Fresh data and the retry
     * backoff after a failure return false. force=true ignores both and queues another run.
     */
    static boolean refreshInBackground(Context ctx, boolean force) {
        if (ctx == null) return false;
        final Context app = ctx.getApplicationContext();
        if (!new Prefs(app).isDirect()) return false;
        synchronized (BG_LOCK) {
            if (bgScheduled) {
                if (force) bgForce = true;
                return true;
            }
            if (!force && (isFresh(app) || retryPending(app))) return false;
            bgScheduled = true;
            bgForce = force;
            refreshing = true;
            progress = new Progress(true, PROGRESS_PREPARE, 0, -1, 0);
            try {
                BG_POOL.execute(() -> bgWorker(app));
            } catch (Throwable t) {
                bgScheduled = false;
                bgForce = false;
                refreshing = false;
                return false;
            }
            return true;
        }
    }

    private static void bgWorker(Context app) {
        boolean result = true;
        for (;;) {
            boolean force;
            synchronized (BG_LOCK) {
                force = bgForce;
                bgForce = false;
            }
            final long gen = DATA_GEN.get();
            activeGen = gen;
            boolean ok = false;
            boolean didWork = false;
            File dir = epgDir(app);
            if (!dir.exists()) dir.mkdirs();
            synchronized (XML_LOCK) {
                boolean skip = false;
                if (!force) {
                    if (isFresh(app)) skip = true;
                    else if (retryPending(app)) skip = true;
                }
                if (!skip) {
                    progress = new Progress(true, PROGRESS_PREPARE, 0, -1, 0);
                    int refresh = refreshXmltv(app, dir);
                    if (DATA_GEN.get() != gen) {
                        // Account changed while loading: discard the result and run again for the new data.
                        ok = false;
                        didWork = false;
                    } else if (refresh == 0) {
                        // Not in direct mode or no provider access: stop quietly without a failure backoff.
                        ok = false;
                        didWork = false;
                    } else {
                        didWork = true;
                        ok = refresh > 0;
                        if (ok) {
                            try { new File(dir, "fail.json").delete(); } catch (Throwable ignored) { }
                        } else {
                            try {
                                writeJson(new File(dir, "fail.json"), new JSONObject().put("retry_at",
                                        System.currentTimeMillis() / 1000L + FAIL_BACKOFF_MS / 1000L));
                            } catch (Exception ignored) { }
                        }
                        // Request caches may contain the empty result returned while XMLTV was loading.
                        Api.clearEpgCache(app);
                    }
                }
            }
            if (didWork) result = ok;
            synchronized (BG_LOCK) {
                if (DATA_GEN.get() != gen) bgForce = true; // data was cleared: run again for the new account
                if (bgForce) continue; // a forced refresh arrived while this run was active
                bgScheduled = false;
                refreshing = false;
                lastOk = result;
                completedGen++;
                progress = new Progress(false, PROGRESS_IDLE, 0, -1, 0);
                return;
            }
        }
    }

    private static String md5(String s) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest((s == null ? "" : s).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return "x";
        }
    }

    private static JSONObject readJson(File f) {
        if (f == null || !f.exists()) return null;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new JSONObject(new String(bos.toByteArray(), "UTF-8"));
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }

    private static void writeJson(File f, JSONObject o) {
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            File tmp = new File(f.getAbsolutePath() + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(o.toString().getBytes("UTF-8"));
            fos.close();
            if (!tmp.renameTo(f)) {
                FileOutputStream direct = new FileOutputStream(f);
                direct.write(o.toString().getBytes("UTF-8"));
                direct.close();
                tmp.delete();
            }
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------ local per-channel files (TSV)

    /** Reads one locally stored channel file; null when the channel has no XMLTV data. */
    private static List<Item> readItems(File f) {
        if (f == null || !f.exists()) return null;
        List<Item> out = new ArrayList<>();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                int t1 = line.indexOf('\t');
                if (t1 <= 0) continue;
                int t2 = line.indexOf('\t', t1 + 1);
                if (t2 < 0) continue;
                long s = parseLong(line.substring(0, t1));
                long e = parseLong(line.substring(t1 + 1, t2));
                if (s <= 0) continue;
                if (e <= s) e = s + 60;
                int t3 = line.indexOf('\t', t2 + 1);
                String title;
                String desc;
                String cat;
                if (t3 < 0) {
                    title = line.substring(t2 + 1);
                    desc = "";
                    cat = "";
                } else {
                    title = line.substring(t2 + 1, t3);
                    int t4 = line.indexOf('\t', t3 + 1);
                    if (t4 < 0) {
                        desc = line.substring(t3 + 1);
                        cat = "";
                    } else {
                        desc = line.substring(t3 + 1, t4);
                        cat = line.substring(t4 + 1);
                    }
                }
                out.add(new Item(s, e, title, desc, cat));
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) { }
        }
        Collections.sort(out, (x, y) -> Long.compare(x.s, y.s));
        return out;
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return -1; }
    }

    private static String clean(String s) {
        if (s == null) return "";
        if (s.indexOf('\t') < 0 && s.indexOf('\r') < 0 && s.indexOf('\n') < 0) return s;
        return s.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }

    /** Keeps at most one output file open; XMLTV is normally grouped by channel. */
    private static final class ChannelWriter {
        private final File dir;
        private String curHash = "";
        private OutputStream out;

        ChannelWriter(File dir) { this.dir = dir; }

        void write(String hash, Item it) throws IOException {
            if (!hash.equals(curHash)) {
                close();
                curHash = hash;
                out = new BufferedOutputStream(new FileOutputStream(new File(dir, "ch_" + hash + ".tsv.new"), true), 16384);
            }
            String line = it.s + "\t" + it.e + "\t" + it.t + "\t" + it.d + "\t" + it.c + "\n";
            out.write(line.getBytes("UTF-8"));
        }

        void close() {
            if (out != null) {
                try { out.close(); } catch (Exception ignored) { }
                out = null;
            }
            curHash = "";
        }
    }

    private static final class CountingInputStream extends InputStream {
        private final InputStream in;
        private final long max;
        private long count;

        CountingInputStream(InputStream in, long max) {
            this.in = in;
            this.max = max;
        }

        long count() { return count; }

        @Override
        public int read() throws IOException {
            int b = in.read();
            if (b >= 0) {
                count++;
                if (count > max) throw new IOException(Loc.s(R.string.m_xmltv_is_too_large));
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = in.read(b, off, len);
            if (n > 0) {
                count += n;
                if (count > max) throw new IOException(Loc.s(R.string.m_xmltv_is_too_large));
            }
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    // ------------------------------------------------------------ XMLTV download / parse

    private static String parseContentLength(String v) {
        if (v == null) return null;
        return v.trim();
    }

    /** Returns 1 on success, -1 on failure and 0 when not in direct mode or no provider access exists. */
    private static int refreshXmltv(Context ctx, File dir) {
        if (!new Prefs(ctx).isDirect()) return 0;
        Api api = new Api(ctx);
        List<Api.RequestTarget> targets = api.requestTargets(Api.ACTION_XMLTV, null);
        if (targets.isEmpty()) return 0;
        for (Api.RequestTarget target : targets) {
            if (refreshXmltvFrom(ctx, target.url, dir)) {
                api.targetSucceeded(target);
                return 1;
            }
        }
        return -1;
    }

    private static boolean refreshXmltvFrom(Context ctx, String url, File dir) {
        HttpURLConnection c = null;
        InputStream in = null;
        Catalog.EpgMatcher matcher = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(120000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return false;
            long total = -1;
            String len = parseContentLength(c.getHeaderField("Content-Length"));
            if (len != null && !len.isEmpty()) {
                try {
                    long l = Long.parseLong(len.trim());
                    if (l > Catalog.MAX_DOWNLOAD_BYTES) return false;
                    if (l > 0) total = l;
                } catch (Exception ignored) { }
            }
            InputStream raw = c.getInputStream();
            String enc = c.getContentEncoding();
            // Count the bytes received from the network (before gzip), so the progress bar matches Content-Length.
            CountingInputStream counting = new CountingInputStream(raw, Catalog.MAX_DOWNLOAD_BYTES);
            in = enc != null && enc.toLowerCase(Locale.US).contains("gzip") ? new GZIPInputStream(counting) : counting;
            progress = new Progress(true, PROGRESS_LOAD, 0, total, 0);
            long nowSec = System.currentTimeMillis() / 1000L;
            matcher = new Catalog.EpgMatcher(ctx);
            boolean ok = parseXmltvToFiles(counting, dir, matcher, nowSec - MIN_START_SKEW_S, nowSec + MAX_START_AHEAD_S, total);
            try { counting.close(); } catch (Throwable ignored) { }
            in = null;
            if (!ok) return false;
            if (activeGen != DATA_GEN.get()) return false; // account data cleared while parsing

            JSONObject meta = new JSONObject();
            meta.put("fetched_at", nowSec);
            meta.put("source", "xmltv");
            meta.put("format", META_FORMAT);
            writeJson(new File(dir, "meta.json"), meta);

            // Fallback listings (get_simple_data_table) are refreshed on the next request as well.
            File[] olds = dir.listFiles();
            if (olds != null) {
                for (File f : olds) {
                    String n = f.getName();
                    if (n.startsWith("simple_") && n.endsWith(".json")) f.delete();
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (matcher != null) try { matcher.close(); } catch (Throwable ignored) { }
            if (in != null) try { in.close(); } catch (Throwable ignored) { }
            if (c != null) c.disconnect();
        }
    }

    /**
     * Streams the XMLTV document and writes only the wanted channels and the
     * relevant time window to temporary per-channel files. Memory use stays
     * small even for very large XMLTV lists. Files are swapped in only when
     * at least one programme was parsed.
     */
    private static boolean parseXmltvToFiles(CountingInputStream net, File dir, Catalog.EpgMatcher wanted,
                                             long minStart, long maxStart, long totalBytes) {
        if (wanted == null) return false;
        File[] before = dir.listFiles();
        if (before != null) {
            for (File f : before) {
                if (f.getName().endsWith(".new")) f.delete();
            }
        }
        Map<String, Integer> counts = new HashMap<>();
        Set<String> written = new HashSet<>();
        ChannelWriter writer = new ChannelWriter(dir);
        boolean complete = false;
        boolean sawTvEnd = false;
        int items = 0;
        int seenProgrammes = 0;
        long lastReportMs = 0;
        long lastReportBytes = 0;
        String lastChan = "";
        String lastHash = "";
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            p.setInput(net, null);
            int event = p.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "programme".equals(p.getName())) {
                    String startRaw = attr(p, "start");
                    String stopRaw = attr(p, "stop");
                    String chan = attr(p, "channel").trim();
                    boolean want = !chan.isEmpty() && wanted.contains(chan);
                    int depth = p.getDepth();
                    String title = "";
                    String desc = "";
                    String cat = "";
                    while (true) {
                        event = p.next();
                        if (event == XmlPullParser.END_DOCUMENT) break;
                        if (event == XmlPullParser.END_TAG && p.getDepth() == depth) break;
                        if (event == XmlPullParser.START_TAG && p.getDepth() == depth + 1) {
                            String name = p.getName();
                            if ("title".equals(name) || "desc".equals(name) || "category".equals(name)) {
                                String val = "";
                                try {
                                    val = p.nextText();
                                } catch (Exception ex) {
                                    val = "";
                                }
                                if (want && val != null) {
                                    val = val.trim();
                                    if (!val.isEmpty()) {
                                        if ("title".equals(name) && title.isEmpty()) title = limit(val, MAX_TITLE_CHARS);
                                        else if ("desc".equals(name) && desc.isEmpty()) desc = limit(val, MAX_DESC_CHARS);
                                        else if ("category".equals(name) && cat.isEmpty()) cat = limit(val, MAX_CAT_CHARS);
                                    }
                                }
                            }
                        }
                    }
                    if (want && !startRaw.isEmpty()) {
                        long s = parseXmltvTime(startRaw);
                        if (s > 0) {
                            long e = stopRaw.isEmpty() ? -1 : parseXmltvTime(stopRaw);
                            if (e <= s) e = s + 60;
                            if (s >= minStart && s <= maxStart) {
                                Integer old = counts.get(chan);
                                int n = old == null ? 0 : old;
                                if (n < MAX_PER_CHANNEL) {
                                    if (title.isEmpty()) title = Loc.s(R.string.m_no_title);
                                    Item it = new Item(s, e, clean(title), clean(desc), clean(cat));
                                    String hash = chan.equals(lastChan) ? lastHash : md5(chan);
                                    lastChan = chan;
                                    lastHash = hash;
                                    writer.write(hash, it);
                                    written.add(hash);
                                    counts.put(chan, n + 1);
                                    items++;
                                }
                            }
                        }
                    }
                    seenProgrammes++;
                    if ((seenProgrammes & 63) == 0 && activeGen != DATA_GEN.get()) {
                        throw new IOException("stale");
                    }
                    if ((seenProgrammes & 15) == 0) {
                        long now = System.currentTimeMillis();
                        long bytes = net.count();
                        if (now - lastReportMs >= 200 || bytes - lastReportBytes >= 131072) {
                            progress = new Progress(true, PROGRESS_LOAD, bytes, totalBytes > 0 ? totalBytes : -1, items);
                            lastReportMs = now;
                            lastReportBytes = bytes;
                        }
                    }
                } else if (event == XmlPullParser.END_TAG && "tv".equals(p.getName())) {
                    sawTvEnd = true;
                }
                event = p.next();
            }
            complete = sawTvEnd;
        } catch (Throwable ignored) {
            // Document broke off: keep what was parsed so far, but do not replace the old cache.
        } finally {
            writer.close();
        }
        if (!complete) {
            // Connection drop or malformed XML: drop the partial files and keep the previous guide.
            File[] partial = dir.listFiles();
            if (partial != null) {
                for (File f : partial) {
                    if (f.getName().endsWith(".new")) f.delete();
                }
            }
            return false;
        }
        if (written.isEmpty()) {
            File[] after = dir.listFiles();
            if (after != null) {
                for (File f : after) {
                    if (f.getName().endsWith(".new")) f.delete();
                }
            }
            return false;
        }
        // Account data was cleared while parsing: never replace the cache of the new account.
        if (activeGen != DATA_GEN.get()) {
            File[] partial = dir.listFiles();
            if (partial != null) {
                for (File f : partial) {
                    if (f.getName().endsWith(".new")) f.delete();
                }
            }
            return false;
        }
        // Swap the new channel files into place and drop old/removed channels.
        for (String hash : written) {
            File src = new File(dir, "ch_" + hash + ".tsv.new");
            File dst = new File(dir, "ch_" + hash + ".tsv");
            if (dst.exists()) dst.delete();
            if (!src.renameTo(dst)) {
                try {
                    FileInputStream fis = new FileInputStream(src);
                    FileOutputStream fos = new FileOutputStream(dst);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                    fis.close();
                    fos.close();
                    src.delete();
                } catch (Exception ignored) { }
            }
        }
        File[] after = dir.listFiles();
        if (after != null) {
            for (File f : after) {
                String n = f.getName();
                if (n.endsWith(".new")) {
                    f.delete();
                } else if (n.startsWith("ch_") && (n.endsWith(".tsv") || n.endsWith(".json"))) {
                    int dot = n.lastIndexOf('.');
                    String hash = dot > 3 ? n.substring(3, dot) : "";
                    if (!written.contains(hash)) f.delete();
                }
            }
        }
        return true;
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String attr(XmlPullParser p, String name) {
        String v = p.getAttributeValue(null, name);
        return v == null ? "" : v;
    }

    /** XMLTV time ("20261219200000 +0100", also without seconds or offset) to Unix seconds. */
    static long parseXmltvTime(String v) {
        if (v == null) return -1;
        Matcher m = XMLTV_TIME.matcher(v.trim());
        if (!m.matches()) return -1;
        try {
            int year = Integer.parseInt(m.group(1));
            int month = Integer.parseInt(m.group(2));
            int day = Integer.parseInt(m.group(3));
            int hour = Integer.parseInt(m.group(4));
            int min = Integer.parseInt(m.group(5));
            int sec = m.group(6) == null || m.group(6).isEmpty() ? 0 : Integer.parseInt(m.group(6));
            if (m.group(7) != null) {
                Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
                c.clear();
                c.set(year, month - 1, day, hour, min, sec);
                long ms = c.getTimeInMillis();
                int off = (Integer.parseInt(m.group(8)) * 60 + Integer.parseInt(m.group(9))) * 60000;
                if ("-".equals(m.group(7))) off = -off;
                return (ms - off) / 1000L;
            }
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(year, month - 1, day, hour, min, sec);
            return c.getTimeInMillis() / 1000L;
        } catch (Exception e) {
            return -1;
        }
    }

    // ------------------------------------------------------------ fallback: get_simple_data_table

    /** get_simple_data_table for several streams in parallel (4 threads). Session errors are rethrown. */
    private static Map<String, List<Item>> fetchSimple(final File dir, final Api api, List<String> ids) throws Api.ApiException {
        final List<Api.ApiException> errors = Collections.synchronizedList(new ArrayList<>());
        final Map<String, List<Item>> results = Collections.synchronizedMap(new HashMap<>());
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(4, ids.size()));
        for (final String id : ids) {
            pool.execute(() -> {
                try {
                    results.put(id, simpleItems(dir, api, id));
                } catch (Api.ApiException ae) {
                    if (Api.isSessionError(ae.code)) errors.add(ae);
                    else results.put(id, Collections.emptyList());
                }
            });
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(90, TimeUnit.SECONDS)) pool.shutdownNow();
        } catch (InterruptedException ie) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
        if (!errors.isEmpty()) throw errors.get(0);
        return results;
    }

    /** Programmes of one stream from get_simple_data_table, cached for 10 minutes. */
    private static List<Item> simpleItems(File dir, Api api, String streamId) throws Api.ApiException {
        final long gen = DATA_GEN.get();
        File f = new File(dir, "simple_" + md5(streamId) + ".json");
        JSONObject cache = readJson(f);
        if (cache != null && System.currentTimeMillis() - cache.optLong("fetched_at_ms", 0) < SIMPLE_TTL_MS) {
            if (DATA_GEN.get() != gen) return Collections.emptyList();
            return itemsFromCache(cache);
        }
        try {
            Map<String, String> params = new HashMap<>();
            params.put("stream_id", streamId);
            List<Item> items = parseSimple(api.directCall("get_simple_data_table", params, 20000));
            JSONObject o = new JSONObject();
            o.put("fetched_at_ms", System.currentTimeMillis());
            o.put("items", toJsonArray(items));
            // Never write EPG data of the previous account into the cleared folder of the new one.
            synchronized (BG_LOCK) {
                if (DATA_GEN.get() != gen) return Collections.emptyList();
                writeJson(f, o);
                if (DATA_GEN.get() != gen) {
                    try { f.delete(); } catch (Throwable ignored) { }
                    return Collections.emptyList();
                }
            }
            return items;
        } catch (Api.ApiException ae) {
            if (Api.isSessionError(ae.code)) throw ae;
            return DATA_GEN.get() == gen && cache != null ? itemsFromCache(cache) : Collections.emptyList();
        } catch (Exception e) {
            return DATA_GEN.get() == gen && cache != null ? itemsFromCache(cache) : Collections.emptyList();
        }
    }

    private static List<Item> itemsFromCache(JSONObject cache) {
        JSONArray arr = cache == null ? null : cache.optJSONArray("items");
        return arr == null ? new ArrayList<>() : itemsFrom(arr);
    }

    private static List<Item> itemsFrom(JSONArray arr) {
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONArray a = arr.optJSONArray(i);
            if (a == null || a.length() < 3) continue;
            long s = a.optLong(0, 0);
            long e = a.optLong(1, 0);
            if (s <= 0) continue;
            if (e <= s) e = s + 60;
            out.add(new Item(s, e, a.optString(2, ""), a.optString(3, ""), a.optString(4, "")));
        }
        Collections.sort(out, (x, y) -> Long.compare(x.s, y.s));
        return out;
    }

    private static JSONArray toJsonArray(List<Item> items) {
        JSONArray arr = new JSONArray();
        for (Item it : items) {
            JSONArray a = new JSONArray();
            a.put(it.s);
            a.put(it.e);
            a.put(it.t);
            a.put(it.d);
            a.put(it.c);
            arr.put(a);
        }
        return arr;
    }

    private static List<Item> parseSimple(JSONObject r) {
        List<Item> out = new ArrayList<>();
        JSONArray arr = r == null ? null : r.optJSONArray("epg_listings");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            long s = o.optLong("start_timestamp", 0);
            if (s <= 0) s = parseDateTime(Models.optString(o, "start"));
            long e = o.optLong("stop_timestamp", 0);
            if (e <= 0) e = parseDateTime(Models.optString(o, "end", "stop"));
            if (s <= 0) continue;
            if (e <= s) e = s + 60;
            String t = Models.decodeMaybeBase64(o.optString("title", "")).trim();
            String d = Models.decodeMaybeBase64(o.optString("description", "")).trim();
            if (t.isEmpty()) t = Loc.s(R.string.m_no_title);
            out.add(new Item(s, e, t, d, ""));
        }
        Collections.sort(out, (x, y) -> Long.compare(x.s, y.s));
        return out;
    }

    private static long parseDateTime(String raw) {
        if (raw == null) return -1;
        String v = raw.trim();
        if (v.isEmpty()) return -1;
        for (String fmt : new String[]{"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"}) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(fmt, Locale.US);
                Date d = f.parse(v);
                if (d != null) return d.getTime() / 1000L;
            } catch (Exception ignored) { }
        }
        return -1;
    }
}
