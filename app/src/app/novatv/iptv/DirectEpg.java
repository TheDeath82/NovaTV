package app.novatv.iptv;

import android.content.Context;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * EPG for the direct mode (no maintenance server): loads the provider's XMLTV
 * list (xmltv.php) straight from the provider, parses it on the device and
 * caches it per EPG channel id. Channels without XMLTV data fall back to
 * player_api.php?action=get_simple_data_table, cached per stream.
 *
 * The request/response format is identical to epg.php of the maintenance
 * server: {"ok":true,"channels":{"<stream_id>":[{"s":..,"e":..,"t":..,"d":..,"c":..}]}}.
 */
final class DirectEpg {
    private static final long XMLTV_TTL_MS = 4L * 3600 * 1000;
    private static final long FAIL_BACKOFF_MS = 15L * 60 * 1000;
    private static final long SIMPLE_TTL_MS = 10L * 60 * 1000;
    private static final int MAX_PER_CHANNEL = 2000;
    private static final long MIN_START_SKEW_S = 2L * 86400;
    /** Programmes starting later than this are not needed: the guide ends at day +6. */
    private static final long MAX_START_AHEAD_S = 8L * 86400;
    private static final int MAX_TITLE_CHARS = 200;
    private static final int MAX_DESC_CHARS = 600;
    private static final int MAX_CAT_CHARS = 80;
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

    static JSONObject window(Context ctx, Api api, long from, long to, String channelsCsv)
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

        Map<String, String> epgIds;
        try {
            epgIds = loadStreamMap(ctx, api);
        } catch (IOException io) {
            if (io instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) io).code)) throw io;
            epgIds = new HashMap<>();
        } catch (JSONException je) {
            epgIds = new HashMap<>();
        }

        boolean xmlOk = ensureXmltv(ctx, dir);
        Map<String, List<Item>> resolved = new HashMap<>();
        List<String> needSimple = new ArrayList<>();
        for (String id : ids) {
            List<Item> xmlItems = null;
            if (xmlOk) {
                String epgId = epgIds.get(id);
                if (epgId != null && !epgId.isEmpty()) {
                    xmlItems = readItems(new File(dir, "ch_" + md5(epgId) + ".json"));
                }
            }
            if (xmlItems != null) resolved.put(id, xmlItems);
            else needSimple.add(id);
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
                    o.put("t", it.t.isEmpty() ? "Ohne Titel" : it.t);
                    o.put("d", it.d);
                    o.put("c", it.c);
                    list.put(o);
                }
            }
            channelsOut.put(id, list);
        }
        return new JSONObject().put("ok", true).put("channels", channelsOut);
    }

    // ------------------------------------------------------------ cache files

    private static File epgDir(Context ctx) {
        return new File(new File(ctx.getFilesDir(), "epg"), "xmltv");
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
        try {
            FileInputStream in = new FileInputStream(f);
            String s = new String(readAll(in), "UTF-8");
            return new JSONObject(s);
        } catch (Exception e) {
            return null;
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

    private static byte[] readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return bos.toByteArray();
    }

    private static List<Item> readItems(File f) {
        JSONObject o = readJson(f);
        JSONArray arr = o == null ? null : o.optJSONArray("items");
        return arr == null ? null : itemsFrom(arr);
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

    // ------------------------------------------------------------ stream -> EPG channel map

    /** Maps stream ids to epg_channel_id using the cached live list (or one live request). */
    private static Map<String, String> loadStreamMap(Context ctx, Api api) throws IOException, JSONException {
        Map<String, String> map = new HashMap<>();
        JSONObject cached = readJson(new File(new File(ctx.getFilesDir(), "cache"), "xt_live__all.json"));
        JSONArray arr = cached == null ? null : Api.asArray(cached);
        if (arr == null) {
            JSONObject r = api.xtream("", "", "get_live_streams", null);
            arr = Api.asArray(r);
        }
        if (arr == null) return map;
        for (Models.Tile t : Models.parseLive(arr, "")) {
            if (t.live != null && t.live.epgId != null && !t.live.epgId.isEmpty()) map.put(t.id, t.live.epgId);
        }
        return map;
    }

    // ------------------------------------------------------------ XMLTV

    /** One XMLTV download at a time: guide and overview start in parallel on the first visit. */
    private static synchronized boolean ensureXmltv(Context ctx, File dir) {
        JSONObject meta = readJson(new File(dir, "meta.json"));
        long now = System.currentTimeMillis() / 1000L;
        long fetched = meta == null ? 0 : meta.optLong("fetched_at", 0);
        boolean hasXml = meta != null && fetched > 0 && "xmltv".equals(meta.optString("source", ""));
        if (hasXml && (System.currentTimeMillis() - fetched * 1000L) < XMLTV_TTL_MS) return true;
        JSONObject fail = readJson(new File(dir, "fail.json"));
        if (fail != null && fail.optLong("retry_at", 0) > now) return hasXml;
        if (refreshXmltv(ctx, dir)) {
            new File(dir, "fail.json").delete();
            return true;
        }
        try {
            writeJson(new File(dir, "fail.json"), new JSONObject().put("retry_at", now + FAIL_BACKOFF_MS / 1000));
        } catch (Exception ignored) { }
        return hasXml;
    }

    private static boolean refreshXmltv(Context ctx, File dir) {
        Prefs prefs = new Prefs(ctx);
        HttpURLConnection c = null;
        try {
            String url = prefs.getDirectHost() + "/xmltv.php?username=" + Api.enc(prefs.getDirectUser())
                    + "&password=" + Api.enc(prefs.getDirectPass());
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(120000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return false;
            InputStream in = c.getInputStream();
            String enc = c.getContentEncoding();
            if (enc != null && enc.toLowerCase(Locale.US).contains("gzip")) in = new GZIPInputStream(in);
            long nowSec = System.currentTimeMillis() / 1000L;
            Map<String, List<Item>> channels = parseXmltv(in, nowSec - MIN_START_SKEW_S, nowSec + MAX_START_AHEAD_S);
            try { in.close(); } catch (Throwable ignored) { }
            if (channels.isEmpty()) return false;

            Map<String, Boolean> keep = new HashMap<>();
            for (Map.Entry<String, List<Item>> e : channels.entrySet()) {
                String name = "ch_" + md5(e.getKey()) + ".json";
                keep.put(name, true);
                JSONObject o = new JSONObject();
                o.put("items", toJsonArray(e.getValue()));
                writeJson(new File(dir, name), o);
            }
            File[] old = dir.listFiles();
            if (old != null) {
                for (File f : old) {
                    String n = f.getName();
                    if (n.startsWith("ch_") && n.endsWith(".json") && !keep.containsKey(n)) f.delete();
                }
            }
            JSONObject meta = new JSONObject();
            meta.put("fetched_at", System.currentTimeMillis() / 1000L);
            meta.put("source", "xmltv");
            writeJson(new File(dir, "meta.json"), meta);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Streams the XMLTV document and returns the programmes per channel id (sorted). */
    static Map<String, List<Item>> parseXmltv(InputStream in, long minStart) {
        return parseXmltv(in, minStart, Long.MAX_VALUE);
    }

    static Map<String, List<Item>> parseXmltv(InputStream in, long minStart, long maxStart) {
        Map<String, List<Item>> channels = new LinkedHashMap<>();
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            p.setInput(in, null);
            int event = p.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "programme".equals(p.getName())) {
                    String startRaw = attr(p, "start");
                    String stopRaw = attr(p, "stop");
                    String chan = attr(p, "channel").trim();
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
                                if (val == null) val = "";
                                val = val.trim();
                                if (!val.isEmpty()) {
                                    if ("title".equals(name) && title.isEmpty()) title = limit(val, MAX_TITLE_CHARS);
                                    else if ("desc".equals(name) && desc.isEmpty()) desc = limit(val, MAX_DESC_CHARS);
                                    else if ("category".equals(name) && cat.isEmpty()) cat = limit(val, MAX_CAT_CHARS);
                                }
                            }
                        }
                    }
                    if (!chan.isEmpty() && !startRaw.isEmpty()) {
                        long s = parseXmltvTime(startRaw);
                        if (s > 0) {
                            long e = stopRaw.isEmpty() ? -1 : parseXmltvTime(stopRaw);
                            if (e <= s) e = s + 60;
                            if (s >= minStart && s <= maxStart) {
                                if (title.isEmpty()) title = "Ohne Titel";
                                List<Item> list = channels.get(chan);
                                if (list == null) {
                                    list = new ArrayList<>();
                                    channels.put(chan, list);
                                }
                                if (list.size() < MAX_PER_CHANNEL) list.add(new Item(s, e, title, desc, cat));
                            }
                        }
                    }
                    // event is now the END_TAG of the programme (or END_DOCUMENT handled by the loop condition)
                }
                event = p.next();
            }
        } catch (Throwable ignored) {
            // return what was parsed so far
        }
        for (List<Item> list : channels.values()) {
            Collections.sort(list, (x, y) -> Long.compare(x.s, y.s));
        }
        return channels;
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
            pool.awaitTermination(90, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
        if (!errors.isEmpty()) throw errors.get(0);
        return results;
    }

    /** Programmes of one stream from get_simple_data_table, cached for 10 minutes. */
    private static List<Item> simpleItems(File dir, Api api, String streamId) throws Api.ApiException {
        File f = new File(dir, "simple_" + md5(streamId) + ".json");
        JSONObject cache = readJson(f);
        if (cache != null && System.currentTimeMillis() - cache.optLong("fetched_at_ms", 0) < SIMPLE_TTL_MS) {
            return itemsFromCache(cache);
        }
        try {
            Map<String, String> params = new HashMap<>();
            params.put("stream_id", streamId);
            List<Item> items = parseSimple(api.directCall("get_simple_data_table", params, 20000));
            JSONObject o = new JSONObject();
            o.put("fetched_at_ms", System.currentTimeMillis());
            o.put("items", toJsonArray(items));
            writeJson(f, o);
            return items;
        } catch (Api.ApiException ae) {
            if (Api.isSessionError(ae.code)) throw ae;
            return cache != null ? itemsFromCache(cache) : Collections.emptyList();
        } catch (Exception e) {
            return cache != null ? itemsFromCache(cache) : Collections.emptyList();
        }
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
            if (t.isEmpty()) t = "Ohne Titel";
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
