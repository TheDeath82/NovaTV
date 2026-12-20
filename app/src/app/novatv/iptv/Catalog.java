package app.novatv.iptv;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local TiViMate-style catalog: live channels, movies and series are stored
 * separately in an SQLite database on the device. Lists are downloaded as
 * streams (up to 2 GB each) and written to the database without loading the
 * whole list into memory. Every read (categories, category lists, search,
 * guide channels) comes from the local database.
 */
final class Catalog {
    static final int TYPE_LIVE = 0;
    static final int TYPE_VOD = 1;
    static final int TYPE_SERIES = 2;
    static final long REFRESH_MS = 12L * 60L * 60L * 1000L;
    /** Maximum size of one list download (2 GB; at least 1 GB as requested). */
    static final long MAX_DOWNLOAD_BYTES = 2L * 1024L * 1024L * 1024L;

    private static final String[] CAT_ACTIONS = {"get_live_categories", "get_vod_categories", "get_series_categories"};
    private static final String[] LIST_ACTIONS = {"get_live_streams", "get_vod_streams", "get_series"};
    private static final String[] TYPE_NAMES = {"Live", "Filme", "Serien"};
    private static final String[] PREFIXES = {"live", "vod", "series"};

    private static final Object REFRESH_LOCK = new Object();
    private static final Object DB_LOCK = new Object();

    private Catalog() { }

    static final class RefreshResult {
        boolean listsChanged;
        boolean epgChanged;
        String error = "";
        Api.ApiException sessionError;
        int[] counts = new int[3];
    }

    private static File dbFile(Context ctx) {
        return new File(ctx.getApplicationContext().getFilesDir(), "catalog.db");
    }

    private static SQLiteDatabase open(Context ctx) {
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(dbFile(ctx), null);
        db.execSQL("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS categories (type INTEGER NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, ord INTEGER NOT NULL, PRIMARY KEY(type, id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS items (type INTEGER NOT NULL, id TEXT NOT NULL, cat TEXT NOT NULL DEFAULT '', name TEXT NOT NULL, name_lc TEXT NOT NULL DEFAULT '', logo TEXT NOT NULL DEFAULT '', ext TEXT NOT NULL DEFAULT '', sub TEXT NOT NULL DEFAULT '', epg_id TEXT NOT NULL DEFAULT '', arch INTEGER NOT NULL DEFAULT 0, ord INTEGER NOT NULL, PRIMARY KEY(type, id))");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_cat ON items(type, cat, ord)");
        return db;
    }

    private static String meta(SQLiteDatabase db, String key) {
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT v FROM meta WHERE k=?", new String[]{key});
            return c.moveToFirst() ? c.getString(0) : null;
        } finally {
            if (c != null) c.close();
        }
    }

    private static long metaLong(SQLiteDatabase db, String key) {
        String v = meta(db, key);
        if (v == null) return 0;
        try { return Long.parseLong(v.trim()); } catch (Exception e) { return 0; }
    }

    private static void putMeta(SQLiteDatabase db, String key, String value) {
        db.execSQL("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", new Object[]{key, value == null ? "" : value});
    }

    private static String typeKey(int type) { return "type_at_" + type; }

    // ------------------------------------------------------------ refresh

    /** Refreshes one type (Live, Filme or Serien) from the provider; keeps the old data on failure. */
    static int refreshType(Context ctx, Api api, int type) throws IOException, JSONException {
        synchronized (REFRESH_LOCK) {
            return refreshTypeInternal(ctx, api, type);
        }
    }

    /** Downloads one type only when it has never been stored on this device. */
    static void ensureType(Context ctx, Api api, int type) throws IOException, JSONException {
        synchronized (REFRESH_LOCK) {
            if (hasTypeInternal(ctx, type)) return;
            refreshTypeInternal(ctx, api, type);
        }
    }

    /**
     * Refreshes Live, Filme and Serien separately and then the TV guide.
     * With force=false only stale or missing parts are refreshed.
     */
    static RefreshResult refreshAll(Context ctx, Api api, boolean force) {
        RefreshResult res = new RefreshResult();
        synchronized (REFRESH_LOCK) {
            boolean allOk = true;
            for (int t = 0; t < 3; t++) {
                boolean fresh = isTypeFreshInternal(ctx, t);
                if (!force && fresh) {
                    res.counts[t] = countItemsInternal(ctx, t);
                    continue;
                }
                try {
                    res.counts[t] = refreshTypeInternal(ctx, api, t);
                    res.listsChanged = true;
                } catch (Api.ApiException ae) {
                    if (Api.isSessionError(ae.code)) {
                        res.sessionError = ae;
                        return res;
                    }
                    allOk = false;
                    res.error = addError(res.error, TYPE_NAMES[t] + ": " + ae.getMessage());
                } catch (Exception e) {
                    allOk = false;
                    res.error = addError(res.error, TYPE_NAMES[t] + ": " + safeMessage(e));
                }
            }
            boolean complete = true;
            for (int t = 0; t < 3; t++) {
                if (!isTypeFreshInternal(ctx, t)) complete = false;
            }
            if (complete && allOk) {
                synchronized (DB_LOCK) {
                    SQLiteDatabase db = null;
                    try {
                        db = open(ctx);
                        putMeta(db, "lists_at", String.valueOf(System.currentTimeMillis()));
                    } catch (Exception ignored) {
                    } finally {
                        if (db != null) db.close();
                    }
                }
            }
            // TV guide: direct mode refreshes its local XMLTV cache, server mode clears local EPG windows.
            try {
                if (new Prefs(ctx).isDirect()) {
                    Boolean ok = DirectEpg.refreshIfNeeded(ctx, force);
                    if (ok == null) {
                        // still fresh; nothing to do
                    } else if (ok) {
                        res.epgChanged = true;
                    } else {
                        res.error = addError(res.error, "TV-Guide: Aktualisierung fehlgeschlagen.");
                    }
                } else if (force || res.listsChanged) {
                    Api.clearEpgCache(ctx);
                    res.epgChanged = true;
                }
            } catch (Throwable t) {
                res.error = addError(res.error, "TV-Guide: " + safeMessage(t));
            }
        }
        return res;
    }

    private static String addError(String old, String msg) {
        if (msg == null || msg.isEmpty()) return old;
        return old == null || old.isEmpty() ? msg : old + " · " + msg;
    }

    private static String safeMessage(Throwable t) {
        String m = t == null ? "" : t.getMessage();
        return m == null || m.isEmpty() ? "Unbekannter Fehler" : m;
    }

    private static int refreshTypeInternal(Context ctx, Api api, int type) throws IOException, JSONException {
        Prefs prefs = new Prefs(ctx);
        JSONObject cr = api.xtream(prefs.getServer(), prefs.getToken(), CAT_ACTIONS[type], null);
        List<Models.Category> catList = Models.parseCategories(Api.asArray(cr));

        File tmp = new File(ctx.getCacheDir(), "novatv-catalog-" + type + ".tmp");
        int count;
        try {
            downloadList(api, type, tmp);
            count = storeFile(ctx, type, tmp, catList);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
        return count;
    }

    /** Streams one full list to a temp file with a hard size limit of 2 GB. */
    private static void downloadList(Api api, int type, File out) throws IOException {
        HttpURLConnection c = null;
        InputStream in = null;
        OutputStream fos = null;
        try {
            String url = api.xtreamUrl(LIST_ACTIONS[type], null);
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(180000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                String body = readSmall(c.getErrorStream(), 65536);
                throw httpError(code, body);
            }
            long declared = parseLongHeader(c.getHeaderField("Content-Length"));
            if (declared > MAX_DOWNLOAD_BYTES) {
                throw new IOException("Die Liste ist größer als 2 GB und wurde nicht geladen.");
            }
            in = c.getInputStream();
            fos = new FileOutputStream(out);
            byte[] buf = new byte[32768];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_DOWNLOAD_BYTES) {
                    throw new IOException("Die Liste ist größer als 2 GB und wurde nicht geladen.");
                }
                fos.write(buf, 0, n);
            }
        } finally {
            if (fos != null) try { fos.close(); } catch (Exception ignored) { }
            if (in != null) try { in.close(); } catch (Exception ignored) { }
            if (c != null) c.disconnect();
        }
    }

    private static long parseLongHeader(String v) {
        if (v == null) return -1;
        try { return Long.parseLong(v.trim()); } catch (Exception e) { return -1; }
    }

    private static String readSmall(InputStream in, int max) {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            byte[] buf = new byte[4096];
            int n;
            while (sb.length() < max && (n = in.read(buf)) > 0) {
                sb.append(new String(buf, 0, n, "UTF-8"));
            }
        } catch (Exception ignored) {
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
        return sb.toString();
    }

    private static Api.ApiException httpError(int httpCode, String body) {
        String err = "";
        String msg = "";
        try {
            int i = body == null ? -1 : body.indexOf('{');
            if (i >= 0) {
                JSONObject o = new JSONObject(body.substring(i));
                err = o.optString("error", "");
                msg = o.optString("message", "");
            }
        } catch (Exception ignored) { }
        if (!err.isEmpty()) return new Api.ApiException(err, msg.isEmpty() ? "Der Server hat die Anfrage abgelehnt." : msg);
        if (httpCode == 401) return new Api.ApiException("unauthorized", "Die Sitzung ist ungültig. Bitte neu anmelden.");
        return new Api.ApiException("http_" + httpCode, "Server-Fehler HTTP " + httpCode);
    }

    private static int storeFile(Context ctx, int type, File file, List<Models.Category> initialCats)
            throws IOException, JSONException {
        SQLiteDatabase db = null;
        SQLiteStatement insCat = null;
        SQLiteStatement insItem = null;
        synchronized (DB_LOCK) {
            db = open(ctx);
            try {
                db.beginTransaction();
                try {
                    db.delete("categories", "type=?", new String[]{String.valueOf(type)});
                    db.delete("items", "type=?", new String[]{String.valueOf(type)});
                    LinkedHashMap<String, String> allCats = new LinkedHashMap<>();
                    if (initialCats != null) {
                        for (Models.Category c : initialCats) {
                            if (c != null && c.id != null && !c.id.isEmpty() && !allCats.containsKey(c.id)) {
                                allCats.put(c.id, c.name == null || c.name.isEmpty() ? "Kategorie " + c.id : c.name);
                            }
                        }
                    }
                    insItem = db.compileStatement("INSERT OR REPLACE INTO items(type,id,cat,name,name_lc,logo,ext,sub,epg_id,arch,ord) VALUES(?,?,?,?,?,?,?,?,?,?,?)");
                    int count = parseListFile(type, file, insItem, allCats);
                    insCat = db.compileStatement("INSERT OR REPLACE INTO categories(type,id,name,ord) VALUES(?,?,?,?)");
                    int ord = 0;
                    for (Map.Entry<String, String> e : allCats.entrySet()) {
                        insCat.clearBindings();
                        insCat.bindLong(1, type);
                        insCat.bindString(2, e.getKey());
                        insCat.bindString(3, e.getValue());
                        insCat.bindLong(4, ord++);
                        insCat.executeInsert();
                    }
                    putMeta(db, typeKey(type), String.valueOf(System.currentTimeMillis()));
                    db.setTransactionSuccessful();
                    return count;
                } finally {
                    db.endTransaction();
                }
            } finally {
                if (insItem != null) try { insItem.close(); } catch (Exception ignored) { }
                if (insCat != null) try { insCat.close(); } catch (Exception ignored) { }
                db.close();
            }
        }
    }

    /** Parses a provider list with JsonReader and inserts the items into SQLite. */
    private static int parseListFile(int type, File file, SQLiteStatement insItem, Map<String, String> allCats)
            throws IOException {
        JsonReader r = null;
        try {
            r = new JsonReader(new InputStreamReader(skipToJsonStart(file), "UTF-8"));
            r.setLenient(true);
            JsonToken first = r.peek();
            if (first == JsonToken.BEGIN_ARRAY) {
                r.beginArray();
                int n = readItemArray(r, type, insItem, allCats);
                r.endArray();
                return n;
            }
            if (first == JsonToken.BEGIN_OBJECT) {
                boolean sawArray = false;
                int count = 0;
                boolean authFailed = false;
                String status = "";
                String errCode = "";
                String errMsg = "";
                boolean okFlag = true;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    JsonToken vt = r.peek();
                    if (vt == JsonToken.BEGIN_ARRAY) {
                        r.beginArray();
                        count += readItemArray(r, type, insItem, allCats);
                        r.endArray();
                        sawArray = true;
                    } else if ("user_info".equals(k) && vt == JsonToken.BEGIN_OBJECT) {
                        r.beginObject();
                        while (r.hasNext()) {
                            String ik = r.nextName();
                            if ("auth".equals(ik)) {
                                String a = nextScalar(r);
                                if ("0".equals(a) || "false".equalsIgnoreCase(a)) authFailed = true;
                            } else if ("status".equals(ik)) {
                                status = nextScalar(r);
                            } else {
                                r.skipValue();
                            }
                        }
                        r.endObject();
                    } else if ("ok".equals(k)) {
                        String v = nextScalar(r);
                        okFlag = !("false".equalsIgnoreCase(v) || "0".equals(v));
                    } else if ("error".equals(k)) {
                        errCode = nextScalar(r);
                    } else if ("message".equals(k)) {
                        errMsg = nextScalar(r);
                    } else {
                        if (vt == JsonToken.END_OBJECT) break;
                        r.skipValue();
                    }
                }
                if (r.peek() == JsonToken.END_OBJECT) r.endObject();
                if (!sawArray) {
                    if (authFailed) throw new Api.ApiException("unauthorized", "Der IPTV-Anbieter hat Benutzername oder Passwort abgelehnt.");
                    String st = status == null ? "" : status.trim().toLowerCase(Locale.US);
                    if ("banned".equals(st) || "disabled".equals(st) || "blocked".equals(st)) {
                        throw new Api.ApiException("blocked", "Dieser IPTV-Zugang ist gesperrt.");
                    }
                    if ("expired".equals(st)) throw new Api.ApiException("expired", "Dieser IPTV-Zugang ist abgelaufen.");
                    if (!errCode.isEmpty()) throw new Api.ApiException(errCode, errMsg.isEmpty() ? "Der Server hat die Anfrage abgelehnt." : errMsg);
                    if (!okFlag) throw new Api.ApiException("error", errMsg.isEmpty() ? "Der Server hat die Anfrage abgelehnt." : errMsg);
                    throw new Api.ApiException("bad_response", "Der Server hat keine gültige Liste geliefert.");
                }
                return count;
            }
            throw new Api.ApiException("bad_response", "Der Server hat keine gültige Liste geliefert.");
        } catch (Api.ApiException ae) {
            throw ae;
        } catch (IllegalStateException ise) {
            throw new IOException("Ungültige Listen-Antwort: " + safeMessage(ise));
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { }
        }
    }

    /** Some providers write a BOM or warning text before the JSON array/object. */
    private static InputStream skipToJsonStart(File file) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        PushbackInputStream pin = new PushbackInputStream(new BufferedInputStream(fis, 32768), 1);
        for (int i = 0; i < 65536; i++) {
            int b = pin.read();
            if (b < 0) break;
            if (b == '[' || b == '{') {
                pin.unread(b);
                return pin;
            }
        }
        pin.close();
        throw new IOException("Die Liste enthält kein gültiges JSON.");
    }

    private static String nextScalar(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.NULL) { r.nextNull(); return ""; }
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString();
        if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
        r.skipValue();
        return "";
    }

    private static int readItemArray(JsonReader r, int type, SQLiteStatement st, Map<String, String> allCats) throws IOException {
        int count = 0;
        int ord = 0;
        while (r.hasNext()) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) {
                r.skipValue();
                continue;
            }
            if (readItem(r, type, st, allCats, ord)) {
                count++;
                ord++;
            }
        }
        return count;
    }

    private static boolean readItem(JsonReader r, int type, SQLiteStatement st, Map<String, String> allCats, int ord) throws IOException {
        String streamId = "";
        String altId = "";
        String seriesId = "";
        String name = "";
        String streamIcon = "";
        String icon = "";
        String cover = "";
        String cat = "";
        String ext = "";
        String epg = "";
        String archive = "";
        String archiveDays = "";
        String rating = "";
        String year = "";
        r.beginObject();
        while (r.hasNext()) {
            String k = r.nextName();
            JsonToken vt = r.peek();
            if (vt == JsonToken.BEGIN_OBJECT || vt == JsonToken.BEGIN_ARRAY) {
                r.skipValue();
                continue;
            }
            String v = nextScalar(r).trim();
            if (v.isEmpty()) continue;
            switch (k) {
                case "stream_id": streamId = v; break;
                case "id": altId = v; break;
                case "series_id": seriesId = v; break;
                case "name": name = v; break;
                case "stream_icon": streamIcon = v; break;
                case "icon": icon = v; break;
                case "cover": cover = v; break;
                case "category_id": cat = v; break;
                case "container_extension": ext = v; break;
                case "epg_channel_id": epg = v; break;
                case "tv_archive": archive = v; break;
                case "tv_archive_duration": archiveDays = v; break;
                case "rating": rating = v; break;
                case "releaseDate": year = v; break;
                case "year": if (year.isEmpty()) year = v; break;
                default: break;
            }
        }
        r.endObject();
        String id = type == TYPE_SERIES ? firstNonEmpty(seriesId, altId, streamId) : firstNonEmpty(streamId, altId);
        if (id.isEmpty()) return false;
        if (name.isEmpty()) name = (type == TYPE_LIVE ? "Sender " : (type == TYPE_VOD ? "Film " : "Serie ")) + id;
        String logo = type == TYPE_SERIES ? firstNonEmpty(cover, streamIcon, icon) : firstNonEmpty(streamIcon, icon);
        if (!cat.isEmpty() && !allCats.containsKey(cat)) allCats.put(cat, "Kategorie " + cat);
        String sub = "";
        int arch = 0;
        String useExt = "";
        if (type == TYPE_LIVE) {
            useExt = "ts";
            if (("1".equals(archive) || "true".equalsIgnoreCase(archive)) && !archiveDays.isEmpty()) {
                try { arch = Integer.parseInt(archiveDays); } catch (Exception ignored) { }
            }
        } else if (type == TYPE_VOD) {
            useExt = ext.isEmpty() ? "mp4" : ext;
            if (!rating.isEmpty() && !"0".equals(rating) && !"0.0".equals(rating) && !"null".equalsIgnoreCase(rating)) {
                sub = "★ " + rating;
            }
        } else {
            useExt = "";
            StringBuilder sb = new StringBuilder();
            if (!rating.isEmpty() && !"0".equals(rating) && !"0.0".equals(rating) && !"null".equalsIgnoreCase(rating)) {
                sb.append("★ ").append(rating);
            }
            String y = year.length() >= 4 ? year.substring(0, 4) : year;
            if (y.matches("\\d{4}")) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(y);
            }
            sub = sb.toString();
        }
        st.clearBindings();
        st.bindLong(1, type);
        st.bindString(2, id);
        st.bindString(3, cat);
        st.bindString(4, name);
        st.bindString(5, name.toLowerCase(Locale.GERMANY));
        st.bindString(6, logo);
        st.bindString(7, useExt);
        st.bindString(8, sub);
        st.bindString(9, epg);
        st.bindLong(10, arch);
        st.bindLong(11, ord);
        st.executeInsert();
        return true;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.isEmpty()) return v;
        }
        return "";
    }

    // ------------------------------------------------------------ local reads

    static boolean hasType(Context ctx, int type) {
        synchronized (DB_LOCK) {
            return hasTypeInternal(ctx, type);
        }
    }

    private static boolean hasTypeInternal(Context ctx, int type) {
        SQLiteDatabase db = null;
        try {
            db = open(ctx);
            return meta(db, typeKey(type)) != null;
        } catch (Exception e) {
            return false;
        } finally {
            if (db != null) db.close();
        }
    }

    private static boolean isTypeFreshInternal(Context ctx, int type) {
        SQLiteDatabase db = null;
        try {
            db = open(ctx);
            long at = metaLong(db, typeKey(type));
            return at > 0 && System.currentTimeMillis() - at < REFRESH_MS;
        } catch (Exception e) {
            return false;
        } finally {
            if (db != null) db.close();
        }
    }

    private static int countItemsInternal(Context ctx, int type) {
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = open(ctx);
            c = db.rawQuery("SELECT COUNT(*) FROM items WHERE type=?", new String[]{String.valueOf(type)});
            return c.moveToFirst() ? c.getInt(0) : 0;
        } catch (Exception e) {
            return 0;
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
    }

    static boolean hasAnyData(Context ctx) {
        synchronized (DB_LOCK) {
            for (int t = 0; t < 3; t++) {
                if (hasTypeInternal(ctx, t)) return true;
            }
            return false;
        }
    }

    static boolean needsRefresh(Context ctx) {
        synchronized (DB_LOCK) {
            for (int t = 0; t < 3; t++) {
                if (!isTypeFreshInternal(ctx, t)) return true;
            }
        }
        // Direct mode stores the TV guide locally too: it reloads after 12 hours even when the lists are fresh.
        return new Prefs(ctx).isDirect() && DirectEpg.millisUntilRefresh(ctx) <= 0;
    }

    static long lastUpdated(Context ctx) {
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            try {
                db = open(ctx);
                long at = metaLong(db, "lists_at");
                if (at > 0) return at;
                long newest = 0;
                for (int t = 0; t < 3; t++) newest = Math.max(newest, metaLong(db, typeKey(t)));
                return newest;
            } catch (Exception e) {
                return 0;
            } finally {
                if (db != null) db.close();
            }
        }
    }

    static long millisUntilRefresh(Context ctx) {
        long listMs;
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            try {
                db = open(ctx);
                long oldest = -1;
                for (int t = 0; t < 3; t++) {
                    long at = metaLong(db, typeKey(t));
                    if (at <= 0) return 0;
                    if (oldest < 0 || at < oldest) oldest = at;
                }
                if (oldest <= 0) return 0;
                listMs = Math.max(0, oldest + REFRESH_MS - System.currentTimeMillis());
            } catch (Exception e) {
                return 0;
            } finally {
                if (db != null) db.close();
            }
        }
        if (new Prefs(ctx).isDirect()) {
            listMs = Math.min(listMs, DirectEpg.millisUntilRefresh(ctx));
        }
        return listMs;
    }

    static List<Models.Category> loadCategories(Context ctx, int type) {
        ArrayList<Models.Category> out = new ArrayList<>();
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            Cursor c = null;
            try {
                db = open(ctx);
                c = db.rawQuery("SELECT id, name FROM categories WHERE type=? ORDER BY ord", new String[]{String.valueOf(type)});
                while (c.moveToNext()) out.add(new Models.Category(c.getString(0), c.getString(1)));
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
                if (db != null) db.close();
            }
        }
        return out;
    }

    private static final String ITEM_COLUMNS = "id, cat, name, logo, ext, sub, epg_id, arch";

    private static ArrayList<Models.Tile> queryTiles(SQLiteDatabase db, int type, String where, String[] args) {
        ArrayList<Models.Tile> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT " + ITEM_COLUMNS + " FROM items WHERE " + where + " ORDER BY ord", args);
            while (c.moveToNext()) out.add(tileFromCursor(type, c));
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    private static Models.Tile tileFromCursor(int type, Cursor c) {
        Models.Tile t = new Models.Tile();
        t.id = c.getString(0);
        t.cat = c.getString(1);
        t.name = c.getString(2);
        t.logo = c.getString(3);
        t.ext = c.getString(4);
        t.sub = c.getString(5);
        if (type == TYPE_LIVE) {
            t.kind = "live";
            t.ext = "ts";
            Models.LiveChannel lc = new Models.LiveChannel();
            lc.id = t.id;
            lc.name = t.name;
            lc.logo = t.logo;
            lc.catId = t.cat;
            lc.epgId = c.getString(6);
            lc.archiveDays = c.getInt(7);
            t.live = lc;
        } else if (type == TYPE_VOD) {
            t.kind = "movie";
            if (t.ext == null || t.ext.isEmpty()) t.ext = "mp4";
        } else {
            t.kind = "series";
            t.ext = "";
        }
        return t;
    }

    /** Items of one category from the local database (live, movies or series). */
    static List<Models.Tile> loadItems(Context ctx, int type, String catId) {
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            try {
                db = open(ctx);
                return queryTiles(db, type, "type=? AND (cat=? OR cat='')",
                        new String[]{String.valueOf(type), catId == null ? "" : catId});
            } catch (Exception e) {
                return new ArrayList<>();
            } finally {
                if (db != null) db.close();
            }
        }
    }

    /** All live channels (category empty/null) or one live category, ordered as stored. */
    static List<Models.Tile> loadLiveTiles(Context ctx, String catId) {
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            try {
                db = open(ctx);
                if (catId == null || catId.isEmpty()) {
                    return queryTiles(db, TYPE_LIVE, "type=?", new String[]{String.valueOf(TYPE_LIVE)});
                }
                return queryTiles(db, TYPE_LIVE, "type=? AND (cat=? OR cat='')",
                        new String[]{String.valueOf(TYPE_LIVE), catId});
            } catch (Exception e) {
                return new ArrayList<>();
            } finally {
                if (db != null) db.close();
            }
        }
    }

    /** Live channel id -> EPG channel id. */
    static Map<String, String> epgMap(Context ctx) {
        HashMap<String, String> out = new HashMap<>();
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            Cursor c = null;
            try {
                db = open(ctx);
                c = db.rawQuery("SELECT id, epg_id FROM items WHERE type=? AND epg_id<>''",
                        new String[]{String.valueOf(TYPE_LIVE)});
                while (c.moveToNext()) {
                    String id = c.getString(0);
                    String epg = c.getString(1);
                    if (id != null && !id.isEmpty() && epg != null && !epg.isEmpty()) out.put(id, epg);
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
                if (db != null) db.close();
            }
        }
        return out;
    }

    /** Live channel id -> archive days (for favourites saved by older versions). */
    static Map<String, Integer> liveArchiveDays(Context ctx) {
        HashMap<String, Integer> out = new HashMap<>();
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            Cursor c = null;
            try {
                db = open(ctx);
                c = db.rawQuery("SELECT id, arch FROM items WHERE type=?", new String[]{String.valueOf(TYPE_LIVE)});
                while (c.moveToNext()) out.put(c.getString(0), c.getInt(1));
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
                if (db != null) db.close();
            }
        }
        return out;
    }

    /**
     * Local search in one type. Matches all given tokens in the name and hides
     * the given locked categories. Returns at most limit tiles.
     */
    static List<Models.Tile> search(Context ctx, int type, String[] tokens, int limit, List<String> hiddenCats, boolean hideCats) {
        ArrayList<Models.Tile> out = new ArrayList<>();
        synchronized (DB_LOCK) {
            SQLiteDatabase db = null;
            Cursor c = null;
            try {
                db = open(ctx);
                StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE type=?");
                ArrayList<String> args = new ArrayList<>();
                args.add(String.valueOf(type));
                if (tokens != null) {
                    for (String tok : tokens) {
                        String t = tok == null ? "" : tok.trim().toLowerCase(Locale.GERMANY);
                        if (t.isEmpty()) continue;
                        sql.append(" AND name_lc LIKE ? ESCAPE '\\'");
                        args.add("%" + escapeLike(t) + "%");
                    }
                }
                if (hideCats && hiddenCats != null) {
                    String prefix = PREFIXES[type] + ":";
                    ArrayList<String> ids = new ArrayList<>();
                    for (String h : hiddenCats) {
                        if (h != null && h.startsWith(prefix)) {
                            String id = h.substring(prefix.length());
                            if (!id.isEmpty() && ids.size() < 500) ids.add(id);
                        }
                    }
                    if (!ids.isEmpty()) {
                        sql.append(" AND (cat='' OR cat NOT IN (");
                        for (int i = 0; i < ids.size(); i++) {
                            if (i > 0) sql.append(',');
                            sql.append('?');
                        }
                        sql.append("))");
                        args.addAll(ids);
                    }
                }
                sql.append(" ORDER BY ord LIMIT ").append(Math.max(1, limit));
                c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
                while (c.moveToNext()) out.add(tileFromCursor(type, c));
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
                if (db != null) db.close();
            }
        }
        return out;
    }

    private static String escapeLike(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' || ch == '%' || ch == '_') sb.append('\\');
            sb.append(ch);
        }
        return sb.toString();
    }
}
