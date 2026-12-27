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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local TiViMate-style catalog: live channels, movies and series are stored
 * separately in an SQLite database on the device. Lists are downloaded as
 * streams (up to 2 GB each) and written to the database without loading the
 * whole list into memory. Every read (categories, category pages, search,
 * guide channels) comes from the local database.
 */
final class Catalog {
    static final int TYPE_LIVE = 0;
    static final int TYPE_VOD = 1;
    static final int TYPE_SERIES = 2;
    /** Pseudo category for entries without a provider category. */
    static final String CAT_NOCAT = "__nocat__";
    /** Rows loaded per page; keeps memory small even for hundreds of thousands of channels. */
    static final int PAGE_SIZE = 80;
    static final long REFRESH_MS = 12L * 60L * 60L * 1000L;
    /** Maximum size of one list download (2 GB; at least 1 GB as requested). */
    static final long MAX_DOWNLOAD_BYTES = 2L * 1024L * 1024L * 1024L;

    static final int PHASE_IDLE = 0;
    static final int PHASE_PREPARE = 1;
    static final int PHASE_DOWNLOAD = 2;
    static final int PHASE_PARSE = 3;

    private static final String[] CAT_ACTIONS = {"get_live_categories", "get_vod_categories", "get_series_categories"};
    private static final String[] LIST_ACTIONS = {"get_live_streams", "get_vod_streams", "get_series"};
    private static final String[] PREFIXES = {"live", "vod", "series"};

    private static final Object REFRESH_LOCK = new Object();
    private static final Object SCHEMA_LOCK = new Object();
    /** Generation of the local cache; increased when the account data is cleared. */
    private static final AtomicLong DATA_GEN = new AtomicLong(1);
    /** Generation the currently importing list belongs to (checked inside the import loop). */
    private static volatile long storeGen = 0;

    /** Lets running refreshes discard their result (called when cached account data is cleared). */
    static void invalidate() { DATA_GEN.incrementAndGet(); }

    /** Ends a running refresh silently when the cached account data was cleared meanwhile. */
    private static final class StaleDataException extends RuntimeException {
        StaleDataException() { super("stale"); }
    }
    /** Country/language code at the start of a name: "DE|Sport", "POR|..." (2-3 letters before '|'). */
    private static final Pattern COUNTRY_PREFIX = Pattern.compile("^\\s*([A-Za-z]{2,3})\\s*\\|");

    /** Country/language code of a name (e.g. "DE" for "DE|Sport"), or "" when the name has no prefix. */
    static String countryOf(String name) {
        if (name == null) return "";
        Matcher m = COUNTRY_PREFIX.matcher(name);
        return m.find() ? m.group(1).toUpperCase(Locale.US) : "";
    }

    /** Snapshot of the running list refresh for the progress bar (download bytes and parse bytes). */
    static final class Progress {
        final boolean active;
        final int type;
        final int phase;
        final long bytes;
        final long total;
        final long items;

        Progress(boolean active, int type, int phase, long bytes, long total, long items) {
            this.active = active;
            this.type = type;
            this.phase = phase;
            this.bytes = bytes;
            this.total = total;
            this.items = items;
        }
    }

    private static volatile Progress progress = new Progress(false, 0, PHASE_IDLE, 0, -1, 0);
    private static volatile boolean refreshing = false;

    static Progress progress() { return progress; }

    /** True while a list refresh or single-list download is running. */
    static boolean isRefreshing() { return refreshing; }

    private static void setProgress(boolean active, int type, int phase, long bytes, long total, long items) {
        progress = new Progress(active, type, phase, bytes, total, items);
    }

    private Catalog() { }

    static final class RefreshResult {
        boolean listsChanged;
        String error = "";
        Api.ApiException sessionError;
        int[] counts = new int[3];
    }

    /** Called from the refresh worker after one list (Live, Filme, Serien) was stored. */
    interface RefreshListener {
        void onTypeFinished(int type);
    }

    private static File dbFile(Context ctx) {
        return new File(ctx.getApplicationContext().getFilesDir(), "catalog.db");
    }

    private static SQLiteDatabase open(Context ctx) {
        // Open in WAL mode directly so concurrent readers (UI) and the list import do not block each other.
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbFile(ctx).getPath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.CREATE_IF_NECESSARY
                        | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING);
        try { db.execSQL("PRAGMA busy_timeout=10000"); } catch (Throwable ignored) { }
        // Schema version 2 adds the country code parsed from the name prefix (e.g. "DE|..."). Runs only once.
        if (db.getVersion() < 2) upgradeSchema(db);
        return db;
    }

    /**
     * Read-only connection for queries. Android runs a WAL checkpoint/truncate on every
     * read-write open when the -wal file is large; with an 800,000-channel import that
     * checkpoint blocks until the writer commits. A read-only connection skips it, so
     * lists and search stay usable on the old snapshot while the new list is written.
     */
    private static SQLiteDatabase openRead(Context ctx) {
        File f = dbFile(ctx);
        if (f.exists() && f.length() > 0) {
            SQLiteDatabase db = null;
            try {
                db = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try { db.execSQL("PRAGMA busy_timeout=10000"); } catch (Throwable ignored) { }
                if (db.getVersion() >= 2) return db;
            } catch (Exception ignored) {
            }
            if (db != null) try { db.close(); } catch (Exception ignored) { }
        }
        // No database yet, old schema or recovery: use the normal read-write open.
        return open(ctx);
    }

    private static void upgradeSchema(SQLiteDatabase db) {
        synchronized (SCHEMA_LOCK) {
            int v = db.getVersion();
            if (v >= 2) return;
            Cursor c = null;
            try {
                c = db.rawQuery("PRAGMA journal_mode=WAL", null);
                if (c != null) c.moveToFirst();
            } catch (Throwable ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Throwable ignored) { }
            }
            if (v < 1) {
                db.execSQL("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
                db.execSQL("CREATE TABLE IF NOT EXISTS categories (type INTEGER NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, ord INTEGER NOT NULL, PRIMARY KEY(type, id))");
                db.execSQL("CREATE TABLE IF NOT EXISTS items (type INTEGER NOT NULL, id TEXT NOT NULL, cat TEXT NOT NULL DEFAULT '', name TEXT NOT NULL, name_lc TEXT NOT NULL DEFAULT '', logo TEXT NOT NULL DEFAULT '', ext TEXT NOT NULL DEFAULT '', sub TEXT NOT NULL DEFAULT '', epg_id TEXT NOT NULL DEFAULT '', arch INTEGER NOT NULL DEFAULT 0, ord INTEGER NOT NULL, country TEXT NOT NULL DEFAULT '', PRIMARY KEY(type, id))");
                db.execSQL("CREATE TABLE IF NOT EXISTS epg_ids (epg TEXT PRIMARY KEY)");
            } else if (!hasColumn(db, "items", "country")) {
                db.execSQL("ALTER TABLE items ADD COLUMN country TEXT NOT NULL DEFAULT ''");
            }
            // Fill the country code for rows stored by version 1 (2-3 letters followed by '|').
            db.beginTransactionNonExclusive();
            try {
                db.execSQL("UPDATE items SET country=upper(substr(name,1,2)) WHERE country='' AND substr(name,3,1)='|' AND substr(name,1,2) GLOB '[A-Za-z][A-Za-z]'");
                db.execSQL("UPDATE items SET country=upper(substr(name,1,3)) WHERE country='' AND substr(name,4,1)='|' AND substr(name,1,3) GLOB '[A-Za-z][A-Za-z][A-Za-z]'");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_cat ON items(type, cat, ord)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_ord ON items(type, ord)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_country ON items(country)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_country_cat ON items(type, country, cat)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_country_ord ON items(type, country, ord)");
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            db.setVersion(2);
        }
    }

    private static boolean hasColumn(SQLiteDatabase db, String table, String column) {
        Cursor c = null;
        try {
            c = db.rawQuery("PRAGMA table_info(" + table + ")", null);
            int idx = c.getColumnIndex("name");
            while (c.moveToNext()) {
                if (idx >= 0 && column.equals(c.getString(idx))) return true;
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
        }
        return false;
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

    /** Downloads one type only when it has never been stored on this device. */
    static void ensureType(Context ctx, Api api, int type) throws IOException, JSONException {
        // Fast path without the refresh lock: searches and the guide must never wait for a
        // running list/EPG refresh when the local data is already there.
        if (hasTypeInternal(ctx, type)) return;
        synchronized (REFRESH_LOCK) {
            if (hasTypeInternal(ctx, type)) return;
            final long gen = DATA_GEN.get();
            refreshing = true;
            setProgress(true, type, PHASE_PREPARE, 0, -1, 0);
            try {
                refreshTypeInternal(ctx, api, type, gen);
            } catch (StaleDataException ignored) {
                // Account data was cleared while downloading: drop the result.
            } finally {
                refreshing = false;
                setProgress(false, 0, PHASE_IDLE, 0, -1, 0);
            }
        }
    }

    /**
     * Refreshes Live, Filme and Serien separately. With force=false only stale or missing parts
     * are refreshed. The TV guide is NOT part of this job: in direct mode its XMLTV download
     * runs separately in the background (DirectEpg) so lists, search and the guide stay usable.
     * The listener is called from the worker thread after each stored list.
     */
    static RefreshResult refreshAll(Context ctx, Api api, boolean force, RefreshListener listener) {
        RefreshResult res = new RefreshResult();
        synchronized (REFRESH_LOCK) {
            final long gen = DATA_GEN.get();
            refreshing = true;
            setProgress(true, 0, PHASE_PREPARE, 0, -1, 0);
            try {
                boolean allOk = true;
                for (int t = 0; t < 3; t++) {
                    if (DATA_GEN.get() != gen) return res;
                    boolean fresh = isTypeFreshInternal(ctx, t);
                    if (!force && fresh) {
                        res.counts[t] = countItemsInternal(ctx, t);
                        continue;
                    }
                    setProgress(true, t, PHASE_PREPARE, 0, -1, 0);
                    try {
                        res.counts[t] = refreshTypeInternal(ctx, api, t, gen);
                        if (DATA_GEN.get() != gen) return res;
                        res.listsChanged = true;
                        if (listener != null) {
                            try { listener.onTypeFinished(t); } catch (Throwable ignored) { }
                        }
                    } catch (StaleDataException ignored) {
                        // Account data was cleared while downloading: drop the result silently.
                        return res;
                    } catch (Api.ApiException ae) {
                        if (Api.isSessionError(ae.code)) {
                            res.sessionError = ae;
                            return res;
                        }
                        allOk = false;
                        res.error = addError(res.error, typeName(t) + ": " + ae.getMessage());
                    } catch (Exception e) {
                        allOk = false;
                        res.error = addError(res.error, typeName(t) + ": " + safeMessage(e));
                    }
                }
                if (DATA_GEN.get() != gen) return res;
                boolean complete = true;
                for (int t = 0; t < 3; t++) {
                    if (!isTypeFreshInternal(ctx, t)) complete = false;
                }
                if (complete && allOk) {
                    SQLiteDatabase db = null;
                    try {
                        db = open(ctx);
                        putMeta(db, "lists_at", String.valueOf(System.currentTimeMillis()));
                    } catch (Exception ignored) {
                    } finally {
                        if (db != null) db.close();
                    }
                }
                // Server mode: the maintenance server builds EPG windows on demand; drop old ones.
                if (DATA_GEN.get() == gen && !new Prefs(ctx).isDirect() && (force || res.listsChanged)) {
                    Api.clearEpgCache(ctx);
                }
                return res;
            } finally {
                refreshing = false;
                setProgress(false, 0, PHASE_IDLE, 0, -1, 0);
            }
        }
    }

    static RefreshResult refreshAll(Context ctx, Api api, boolean force) {
        return refreshAll(ctx, api, force, null);
    }

    private static String typeName(int type) {
        if (type == TYPE_LIVE) return Loc.t("Live", "Live");
        if (type == TYPE_VOD) return Loc.t("Filme", "Movies");
        return Loc.t("Serien", "Series");
    }

    private static String addError(String old, String msg) {
        if (msg == null || msg.isEmpty()) return old;
        return old == null || old.isEmpty() ? msg : old + " · " + msg;
    }

    private static String safeMessage(Throwable t) {
        String m = t == null ? "" : t.getMessage();
        return m == null || m.isEmpty() ? Loc.t("Unbekannter Fehler", "Unknown error") : m;
    }

    private static int refreshTypeInternal(Context ctx, Api api, int type, long gen) throws IOException, JSONException {
        Prefs prefs = new Prefs(ctx);
        setProgress(true, type, PHASE_PREPARE, 0, -1, 0);
        if (DATA_GEN.get() != gen) throw new StaleDataException();
        JSONObject cr = api.xtream(prefs.getServer(), prefs.getToken(), CAT_ACTIONS[type], null);
        if (DATA_GEN.get() != gen) throw new StaleDataException();
        List<Models.Category> catList = Models.parseCategories(Api.asArray(cr));

        File tmp = new File(ctx.getCacheDir(), "novatv-catalog-" + type + ".tmp");
        int count;
        try {
            downloadList(api, type, tmp, gen);
            if (DATA_GEN.get() != gen) throw new StaleDataException();
            long size = tmp.length();
            setProgress(true, type, PHASE_PARSE, 0, size > 0 ? size : -1, 0);
            count = storeFile(ctx, type, tmp, catList, gen);
            if (DATA_GEN.get() != gen) throw new StaleDataException();
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
        return count;
    }

    /**
     * Streams one full list to a temp file with a hard size limit of 2 GB and reports bytes.
     * In direct mode the other saved servers are tried when the active server fails.
     */
    private static void downloadList(Api api, int type, File out, long gen) throws IOException {
        List<Api.RequestTarget> targets = api.requestTargets(LIST_ACTIONS[type], null);
        if (targets.isEmpty()) throw new IOException(Loc.t("Kein IPTV-Zugang gespeichert.", "No IPTV access saved."));
        IOException otherErr = null;
        IOException sessionErr = null;
        for (Api.RequestTarget target : targets) {
            try {
                if (DATA_GEN.get() != gen) throw new StaleDataException();
                downloadListFrom(target.url, type, out, gen);
                if (DATA_GEN.get() != gen) throw new StaleDataException();
                if (!looksLikeJson(out)) throw new IOException(Loc.t("Die Liste enthält kein gültiges JSON.", "The list does not contain valid JSON."));
                api.targetSucceeded(target);
                return;
            } catch (Api.ApiException ae) {
                if (Api.isSessionError(ae.code)) {
                    if (sessionErr == null) sessionErr = ae;
                } else if (otherErr == null) {
                    otherErr = ae;
                }
            } catch (IOException io) {
                if (otherErr == null) otherErr = io;
            }
            //noinspection ResultOfMethodCallIgnored
            out.delete();
        }
        // Only a session error when every server rejected the login; a dead server never logs out.
        if (otherErr != null) throw otherErr;
        if (sessionErr != null) throw sessionErr;
        throw new IOException(Loc.t("Die Liste konnte nicht geladen werden.", "The list could not be loaded."));
    }

    /** Quick check that the downloaded list starts with JSON (catches HTML error pages of a broken server). */
    private static boolean looksLikeJson(File f) {
        InputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] buf = new byte[65536];
            int n = in.read(buf);
            int i = 0;
            if (n >= 3 && (buf[0] & 0xFF) == 0xEF && (buf[1] & 0xFF) == 0xBB && (buf[2] & 0xFF) == 0xBF) i = 3;
            for (; i < n; i++) {
                byte b = buf[i];
                if (b == ' ' || b == '\t' || b == '\r' || b == '\n') continue;
                return b == '[' || b == '{';
            }
            return false;
        } catch (Exception e) {
            return false;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }

    private static void downloadListFrom(String url, int type, File out, long gen) throws IOException {
        HttpURLConnection c = null;
        InputStream in = null;
        OutputStream fos = null;
        try {
            if (DATA_GEN.get() != gen) throw new StaleDataException();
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
                throw new IOException(Loc.t("Die Liste ist größer als 2 GB und wurde nicht geladen.", "The list is larger than 2 GB and was not loaded."));
            }
            long totalHeader = declared > 0 ? declared : -1;
            setProgress(true, type, PHASE_DOWNLOAD, 0, totalHeader, 0);
            in = c.getInputStream();
            fos = new FileOutputStream(out);
            byte[] buf = new byte[65536];
            long total = 0;
            long lastBytes = 0;
            long lastTime = System.currentTimeMillis();
            int n;
            while ((n = in.read(buf)) > 0) {
                if (DATA_GEN.get() != gen) throw new StaleDataException();
                total += n;
                if (total > MAX_DOWNLOAD_BYTES) {
                    throw new IOException(Loc.t("Die Liste ist größer als 2 GB und wurde nicht geladen.", "The list is larger than 2 GB and was not loaded."));
                }
                fos.write(buf, 0, n);
                long now = System.currentTimeMillis();
                if (total - lastBytes >= 262144 || now - lastTime >= 200) {
                    setProgress(true, type, PHASE_DOWNLOAD, total, totalHeader, 0);
                    lastBytes = total;
                    lastTime = now;
                }
            }
            setProgress(true, type, PHASE_DOWNLOAD, total, Math.max(totalHeader, total), 0);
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
        if (!err.isEmpty()) return new Api.ApiException(err, msg.isEmpty() ? Loc.t("Der Server hat die Anfrage abgelehnt.", "The server rejected the request.") : msg);
        if (httpCode == 401) return new Api.ApiException("unauthorized", Loc.t("Die Sitzung ist ungültig. Bitte neu anmelden.", "The session is invalid. Please sign in again."));
        return new Api.ApiException("http_" + httpCode, Loc.t("Server-Fehler HTTP ", "Server error HTTP ") + httpCode);
    }

    private static int storeFile(Context ctx, int type, File file, List<Models.Category> initialCats, long gen)
            throws IOException, JSONException {
        SQLiteDatabase db = null;
        SQLiteStatement insCat = null;
        SQLiteStatement insItem = null;
        storeGen = gen;
        db = open(ctx);
        try {
            // An account change may have cleared the database while this list was downloading.
            if (DATA_GEN.get() != gen) throw new StaleDataException();
            // Bulk import: one transaction, journal still protects a process crash, faster commit.
            // Non-exclusive (IMMEDIATE) keeps WAL readers running: old list and search stay usable
            // while a large list (e.g. 800,000 channels) is imported for 30 seconds or more.
            try { db.execSQL("PRAGMA synchronous=OFF"); } catch (Throwable ignored) { }
            try { db.execSQL("PRAGMA temp_store=MEMORY"); } catch (Throwable ignored) { }
            try { db.execSQL("PRAGMA cache_size=-16384"); } catch (Throwable ignored) { }
            db.beginTransactionNonExclusive();
            try {
                db.execSQL("DROP INDEX IF EXISTS idx_items_type_cat");
                db.execSQL("DROP INDEX IF EXISTS idx_items_type_ord");
                db.execSQL("DROP INDEX IF EXISTS idx_items_country");
                db.execSQL("DROP INDEX IF EXISTS idx_items_type_country_cat");
                db.execSQL("DROP INDEX IF EXISTS idx_items_type_country_ord");
                db.delete("categories", "type=?", new String[]{String.valueOf(type)});
                db.delete("items", "type=?", new String[]{String.valueOf(type)});
                if (type == TYPE_LIVE) db.delete("epg_ids", null, null);
                LinkedHashMap<String, String> allCats = new LinkedHashMap<>();
                if (initialCats != null) {
                    for (Models.Category c : initialCats) {
                        if (c != null && c.id != null && !c.id.isEmpty() && !allCats.containsKey(c.id)) {
                            allCats.put(c.id, c.name == null || c.name.isEmpty() ? Loc.t("Kategorie ", "Category ") + c.id : c.name);
                        }
                    }
                }
                insItem = db.compileStatement("INSERT OR REPLACE INTO items(type,id,cat,name,name_lc,logo,ext,sub,epg_id,arch,ord,country) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)");
                int count;
                FileInputStream fis = new FileInputStream(file);
                CountingInputStream cis = new CountingInputStream(fis);
                try {
                    ParseState ps = new ParseState(type, file.length(), cis);
                    count = parseListFile(type, cis, ps, insItem, allCats);
                    ps.report(true);
                } finally {
                    try { cis.close(); } catch (Exception ignored) { }
                }
                if (type == TYPE_LIVE) {
                    db.execSQL("INSERT OR IGNORE INTO epg_ids(epg) SELECT DISTINCT epg_id FROM items WHERE type=0 AND epg_id<>''");
                }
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
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_cat ON items(type, cat, ord)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_ord ON items(type, ord)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_country ON items(country)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_country_cat ON items(type, country, cat)");
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_type_country_ord ON items(type, country, ord)");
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

    /** Reads bytes of the local list file so the parse progress can show the data amount. */
    private static final class CountingInputStream extends InputStream {
        private final InputStream in;
        private long count;

        CountingInputStream(InputStream in) { this.in = in; }

        long count() { return count; }

        @Override
        public int read() throws IOException {
            int b = in.read();
            if (b >= 0) count++;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = in.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }

        @Override
        public void close() throws IOException { in.close(); }
    }

    private static final class ParseState {
        final int type;
        final long totalBytes;
        final CountingInputStream in;
        long count;
        long lastReport;

        ParseState(int type, long totalBytes, CountingInputStream in) {
            this.type = type;
            this.totalBytes = totalBytes;
            this.in = in;
            this.lastReport = System.currentTimeMillis();
        }

        void itemDone() {
            count++;
            if ((count & 1023L) == 0L) {
                if (storeGen != DATA_GEN.get()) throw new StaleDataException();
                report(false);
            } else if ((count & 511L) == 0L) {
                report(false);
            }
        }

        void report(boolean force) {
            long now = System.currentTimeMillis();
            if (!force && now - lastReport < 200) return;
            lastReport = now;
            long read = in.count();
            long total = totalBytes > 0 ? Math.max(totalBytes, read) : -1;
            if (totalBytes > 0 && read > totalBytes) read = totalBytes;
            setProgress(true, type, PHASE_PARSE, read, total, count);
        }
    }

    /** Parses a provider list with JsonReader and inserts the items into SQLite. */
    private static int parseListFile(int type, CountingInputStream cis, ParseState ps,
                                     SQLiteStatement insItem, Map<String, String> allCats)
            throws IOException {
        JsonReader r = null;
        try {
            r = new JsonReader(new InputStreamReader(skipToJsonStart(cis), "UTF-8"));
            r.setLenient(true);
            JsonToken first = r.peek();
            if (first == JsonToken.BEGIN_ARRAY) {
                r.beginArray();
                int n = readItemArray(r, type, insItem, allCats, ps);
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
                        count += readItemArray(r, type, insItem, allCats, ps);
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
                        r.skipValue();
                    }
                }
                if (r.peek() == JsonToken.END_OBJECT) r.endObject();
                if (!sawArray) {
                    if (authFailed) throw new Api.ApiException("unauthorized", Loc.t("Der IPTV-Anbieter hat Benutzername oder Passwort abgelehnt.", "The IPTV provider rejected the user name or password."));
                    String st = status == null ? "" : status.trim().toLowerCase(Locale.US);
                    if ("banned".equals(st) || "disabled".equals(st) || "blocked".equals(st)) {
                        throw new Api.ApiException("blocked", Loc.t("Dieser IPTV-Zugang ist gesperrt.", "This IPTV access is blocked."));
                    }
                    if ("expired".equals(st)) throw new Api.ApiException("expired", Loc.t("Dieser IPTV-Zugang ist abgelaufen.", "This IPTV access has expired."));
                    if (!errCode.isEmpty()) throw new Api.ApiException(errCode, errMsg.isEmpty() ? Loc.t("Der Server hat die Anfrage abgelehnt.", "The server rejected the request.") : errMsg);
                    if (!okFlag) throw new Api.ApiException("error", errMsg.isEmpty() ? Loc.t("Der Server hat die Anfrage abgelehnt.", "The server rejected the request.") : errMsg);
                    throw new Api.ApiException("bad_response", Loc.t("Der Server hat keine gültige Liste geliefert.", "The server did not deliver a valid list."));
                }
                return count;
            }
            throw new Api.ApiException("bad_response", Loc.t("Der Server hat keine gültige Liste geliefert.", "The server did not deliver a valid list."));
        } catch (Api.ApiException ae) {
            throw ae;
        } catch (IllegalStateException ise) {
            throw new IOException(Loc.t("Ungültige Listen-Antwort: ", "Invalid list response: ") + safeMessage(ise));
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { }
        }
    }

    /** Some providers write a BOM or warning text before the JSON array/object. */
    private static InputStream skipToJsonStart(InputStream raw) throws IOException {
        PushbackInputStream pin = new PushbackInputStream(new BufferedInputStream(raw, 65536), 1);
        for (int i = 0; i < 65536; i++) {
            int b = pin.read();
            if (b < 0) break;
            if (b == '[' || b == '{') {
                pin.unread(b);
                return pin;
            }
        }
        pin.close();
        throw new IOException(Loc.t("Die Liste enthält kein gültiges JSON.", "The list does not contain valid JSON."));
    }

    private static String nextScalar(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.NULL) { r.nextNull(); return ""; }
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString();
        if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
        r.skipValue();
        return "";
    }

    private static int readItemArray(JsonReader r, int type, SQLiteStatement st,
                                     Map<String, String> allCats, ParseState ps) throws IOException {
        int count = 0;
        int ord = 0;
        while (r.hasNext()) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) {
                r.skipValue();
                continue;
            }
            if (readItem(r, type, st, allCats, ord)) {
                ps.itemDone();
                count++;
                ord++;
            }
        }
        return count;
    }

    private static boolean readItem(JsonReader r, int type, SQLiteStatement st,
                                    Map<String, String> allCats, int ord) throws IOException {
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
        if (name.isEmpty()) name = (type == TYPE_LIVE ? Loc.t("Sender ", "Channel ") : (type == TYPE_VOD ? Loc.t("Film ", "Movie ") : Loc.t("Serie ", "Series "))) + id;
        String logo = type == TYPE_SERIES ? firstNonEmpty(cover, streamIcon, icon) : firstNonEmpty(streamIcon, icon);
        if (!cat.isEmpty() && !allCats.containsKey(cat)) allCats.put(cat, Loc.t("Kategorie ", "Category ") + cat);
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
        st.bindString(12, countryOf(name));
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
        return hasTypeInternal(ctx, type);
    }

    private static boolean hasTypeInternal(Context ctx, int type) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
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
            db = openRead(ctx);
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
            db = openRead(ctx);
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
        for (int t = 0; t < 3; t++) {
            if (hasTypeInternal(ctx, t)) return true;
        }
        return false;
    }

    static boolean needsRefresh(Context ctx) {
        for (int t = 0; t < 3; t++) {
            if (!isTypeFreshInternal(ctx, t)) return true;
        }
        return false;
    }

    static long lastUpdated(Context ctx) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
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

    static long millisUntilRefresh(Context ctx) {
        long listMs;
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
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
        return listMs;
    }

    static List<Models.Category> loadCategories(Context ctx, int type) {
        return loadCategories(ctx, type, null);
    }

    /** Categories of one type; with a country filter only categories that contain matching entries remain. */
    static List<Models.Category> loadCategories(Context ctx, int type, List<String> countries) {
        ArrayList<Models.Category> out = new ArrayList<>();
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            if (countries == null || countries.isEmpty()) {
                c = db.rawQuery("SELECT id, name FROM categories WHERE type=? ORDER BY ord", new String[]{String.valueOf(type)});
            } else {
                StringBuilder sql = new StringBuilder("SELECT id, name FROM categories WHERE type=? AND id IN (SELECT cat FROM items WHERE type=? AND cat<>'' AND country IN (");
                ArrayList<String> args = new ArrayList<>();
                args.add(String.valueOf(type));
                args.add(String.valueOf(type));
                for (int i = 0; i < countries.size(); i++) {
                    if (i > 0) sql.append(',');
                    sql.append('?');
                }
                sql.append(")) ORDER BY ord");
                args.addAll(countries);
                c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            }
            while (c.moveToNext()) out.add(new Models.Category(c.getString(0), c.getString(1)));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
        return out;
    }

    /** All country/language codes in the local lists with their number of entries, sorted by code. */
    static LinkedHashMap<String, Integer> listCountries(Context ctx) {
        LinkedHashMap<String, Integer> out = new LinkedHashMap<>();
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            c = db.rawQuery("SELECT country, COUNT(*) FROM items WHERE country<>'' GROUP BY country ORDER BY country", null);
            while (c.moveToNext()) out.put(c.getString(0), c.getInt(1));
        } catch (Exception ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
            if (db != null) db.close();
        }
        return out;
    }

    private static final String ITEM_COLUMNS = "id, cat, name, logo, ext, sub, epg_id, arch, ord";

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
        t.ord = c.getInt(8);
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
            lc.ord = t.ord;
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

    private static ArrayList<String> hiddenIds(List<String> hiddenCats, int type) {
        ArrayList<String> ids = new ArrayList<>();
        if (hiddenCats == null || hiddenCats.isEmpty()) return ids;
        String prefix = PREFIXES[type] + ":";
        for (String h : hiddenCats) {
            if (h != null && h.startsWith(prefix)) {
                String id = h.substring(prefix.length());
                if (!id.isEmpty() && ids.size() < 500) ids.add(id);
            }
        }
        return ids;
    }

    /** SQL filter for one type, optional category, hidden categories and country filter. */
    private static void appendFilter(StringBuilder sql, ArrayList<String> args, int type,
                                     String catId, List<String> hiddenCats, List<String> countries) {
        sql.append("type=?");
        args.add(String.valueOf(type));
        if (CAT_NOCAT.equals(catId)) {
            sql.append(" AND cat=''");
        } else if (catId != null) {
            sql.append(" AND cat=?");
            args.add(catId);
        }
        ArrayList<String> hids = hiddenIds(hiddenCats, type);
        if (!hids.isEmpty()) {
            sql.append(" AND (cat='' OR cat NOT IN (");
            for (int i = 0; i < hids.size(); i++) {
                if (i > 0) sql.append(',');
                sql.append('?');
            }
            sql.append("))");
            args.addAll(hids);
        }
        appendCountryFilter(sql, args, countries);
    }

    private static void appendCountryFilter(StringBuilder sql, ArrayList<String> args, List<String> countries) {
        if (countries == null || countries.isEmpty()) return;
        sql.append(" AND country IN (");
        for (int i = 0; i < countries.size(); i++) {
            if (i > 0) sql.append(',');
            sql.append('?');
        }
        sql.append(')');
        args.addAll(countries);
    }

    static int countItems(Context ctx, int type, String catId, List<String> hiddenCats) {
        return countItems(ctx, type, catId, hiddenCats, null);
    }

    static int countItems(Context ctx, int type, String catId, List<String> hiddenCats, List<String> countries) {
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, type, catId, hiddenCats, countries);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            return c.moveToFirst() ? c.getInt(0) : 0;
        } catch (Exception e) {
            return 0;
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
    }

    static int countItems(Context ctx, int type, String catId) {
        return countItems(ctx, type, catId, null, null);
    }

    static int countUncategorized(Context ctx, int type) {
        return countItems(ctx, type, CAT_NOCAT, null, null);
    }

    static int countUncategorized(Context ctx, int type, List<String> countries) {
        return countItems(ctx, type, CAT_NOCAT, null, countries);
    }

    /** Items of one category from the local database (live, movies or series). */
    static List<Models.Tile> loadItems(Context ctx, int type, String catId) {
        return loadItems(ctx, type, catId, null);
    }

    static List<Models.Tile> loadItems(Context ctx, int type, String catId, List<String> countries) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, type, catId, null, countries);
            return queryTiles(db, type, sql.toString().substring(sql.indexOf("WHERE ") + 6), args.toArray(new String[0]));
        } catch (Exception e) {
            return new ArrayList<>();
        } finally {
            if (db != null) db.close();
        }
    }

    /** One page by index (OFFSET), used for the first page, jumps and saving the guide channel. */
    static List<Models.Tile> loadItemsAt(Context ctx, int type, String catId, List<String> hiddenCats,
                                         int offset, int limit) {
        return loadItemsAt(ctx, type, catId, hiddenCats, offset, limit, null);
    }

    static List<Models.Tile> loadItemsAt(Context ctx, int type, String catId, List<String> hiddenCats,
                                         int offset, int limit, List<String> countries) {
        ArrayList<Models.Tile> out = new ArrayList<>();
        if (limit <= 0) return out;
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, type, catId, hiddenCats, countries);
            sql.append(" ORDER BY ord LIMIT ").append(limit).append(" OFFSET ").append(Math.max(0, offset));
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) out.add(tileFromCursor(type, c));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
        return out;
    }

    /** Next page after the given order number (keyset): fast also for position 700,000. */
    static List<Models.Tile> loadItemsAfter(Context ctx, int type, String catId, List<String> hiddenCats,
                                            int afterOrd, int limit) {
        return loadItemsAfter(ctx, type, catId, hiddenCats, afterOrd, limit, null);
    }

    static List<Models.Tile> loadItemsAfter(Context ctx, int type, String catId, List<String> hiddenCats,
                                            int afterOrd, int limit, List<String> countries) {
        ArrayList<Models.Tile> out = new ArrayList<>();
        if (limit <= 0) return out;
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, type, catId, hiddenCats, countries);
            sql.append(" AND ord>").append(afterOrd).append(" ORDER BY ord LIMIT ").append(limit);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) out.add(tileFromCursor(type, c));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
        return out;
    }

    /** Live channels with an EPG mapping, page after the given order number (for the guide search). */
    static List<Models.Tile> loadEpgChannelsAfter(Context ctx, List<String> hiddenCats, List<String> countries,
                                                  int afterOrd, int limit) {
        ArrayList<Models.Tile> out = new ArrayList<>();
        if (limit <= 0) return out;
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, TYPE_LIVE, null, hiddenCats, countries);
            sql.append(" AND epg_id<>'' AND ord>").append(afterOrd).append(" ORDER BY ord LIMIT ").append(limit);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) out.add(tileFromCursor(TYPE_LIVE, c));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
        return out;
    }

    /** Index of a live channel within the (hidden-filtered) guide list, or -1. */
    static int liveIndexForId(Context ctx, String id, List<String> hiddenCats) {
        return liveIndexForId(ctx, id, hiddenCats, null);
    }

    static int liveIndexForId(Context ctx, String id, List<String> hiddenCats, List<String> countries) {
        if (id == null || id.isEmpty()) return -1;
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            int ord;
            c = db.rawQuery("SELECT ord, cat, country FROM items WHERE type=0 AND id=?", new String[]{id});
            if (!c.moveToFirst()) return -1;
            ord = c.getInt(0);
            String cat = c.getString(1);
            String country = c.getString(2);
            c.close();
            c = null;
            ArrayList<String> hids = hiddenIds(hiddenCats, TYPE_LIVE);
            if (!cat.isEmpty() && hids.contains(cat)) return -1;
            if (countries != null && !countries.isEmpty() && !countries.contains(country)) return -1;
            StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM items WHERE type=0 AND ord<?");
            ArrayList<String> args = new ArrayList<>();
            args.add(String.valueOf(ord));
            if (!hids.isEmpty()) {
                sql.append(" AND (cat='' OR cat NOT IN (");
                for (int i = 0; i < hids.size(); i++) {
                    if (i > 0) sql.append(',');
                    sql.append('?');
                }
                sql.append("))");
                args.addAll(hids);
            }
            appendCountryFilter(sql, args, countries);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            return c.moveToFirst() ? c.getInt(0) : -1;
        } catch (Exception e) {
            return -1;
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
            if (db != null) db.close();
        }
    }

    // ------------------------------------------------------------ live player catalog access

    private static boolean categoryMatches(String cat, String catId) {
        if (cat == null) cat = "";
        if (CAT_NOCAT.equals(catId)) return cat.isEmpty();
        return catId == null || catId.equals(cat);
    }

    /** Channel and its position in the category, for the player's zapping. {index, ord} or null. */
    static int[] locateLive(Context ctx, String catId, List<String> hiddenCats, String id) {
        return locateLive(ctx, catId, hiddenCats, id, null);
    }

    static int[] locateLive(Context ctx, String catId, List<String> hiddenCats, String id, List<String> countries) {
        if (id == null || id.isEmpty()) return null;
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
            Models.Tile t = null;
            c = db.rawQuery("SELECT " + ITEM_COLUMNS + " FROM items WHERE type=0 AND id=?", new String[]{id});
            if (c.moveToFirst()) t = tileFromCursor(TYPE_LIVE, c);
            c.close();
            c = null;
            if (t == null || !categoryMatches(t.cat, catId)) return null;
            if (!t.cat.isEmpty() && hiddenIds(hiddenCats, TYPE_LIVE).contains(t.cat)) return null;
            if (countries != null && !countries.isEmpty() && !countries.contains(countryOf(t.name))) return null;
            StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, TYPE_LIVE, catId, hiddenCats, countries);
            sql.append(" AND ord<").append(t.ord);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            int idx = c.moveToFirst() ? c.getInt(0) : 0;
            return new int[]{idx, t.ord};
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
            if (db != null) db.close();
        }
    }

    private static Models.LiveChannel queryOneLive(SQLiteDatabase db, String sql, String[] args) {
        Cursor c = null;
        try {
            c = db.rawQuery(sql, args);
            if (c.moveToFirst()) {
                Models.Tile t = tileFromCursor(TYPE_LIVE, c);
                return t.live;
            }
            return null;
        } finally {
            if (c != null) c.close();
        }
    }

    static Models.LiveChannel liveById(Context ctx, String id) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            return queryOneLive(db, "SELECT " + ITEM_COLUMNS + " FROM items WHERE type=0 AND id=?", new String[]{id});
        } catch (Exception e) {
            return null;
        } finally {
            if (db != null) db.close();
        }
    }

    /** Channel at a zero-based position; OFFSET jumps are only used for number input or wrapping. */
    static Models.LiveChannel liveAt(Context ctx, String catId, List<String> hiddenCats, int position) {
        return liveAt(ctx, catId, hiddenCats, position, null);
    }

    static Models.LiveChannel liveAt(Context ctx, String catId, List<String> hiddenCats, int position, List<String> countries) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, TYPE_LIVE, catId, hiddenCats, countries);
            sql.append(" ORDER BY ord LIMIT 1 OFFSET ").append(Math.max(0, position));
            return queryOneLive(db, sql.toString(), args.toArray(new String[0]));
        } catch (Exception e) {
            return null;
        } finally {
            if (db != null) db.close();
        }
    }

    /** Next (+1) or previous (-1) channel by order number; null when at the end (caller wraps). */
    static Models.LiveChannel liveNeighbor(Context ctx, String catId, List<String> hiddenCats, int ord, int delta) {
        return liveNeighbor(ctx, catId, hiddenCats, ord, delta, null);
    }

    static Models.LiveChannel liveNeighbor(Context ctx, String catId, List<String> hiddenCats, int ord, int delta, List<String> countries) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, TYPE_LIVE, catId, hiddenCats, countries);
            if (delta >= 0) {
                sql.append(" AND ord>").append(ord).append(" ORDER BY ord ASC LIMIT 1");
            } else {
                sql.append(" AND ord<").append(ord).append(" ORDER BY ord DESC LIMIT 1");
            }
            return queryOneLive(db, sql.toString(), args.toArray(new String[0]));
        } catch (Exception e) {
            return null;
        } finally {
            if (db != null) db.close();
        }
    }

    /** First or last channel of the (filtered) list, for wrap-around zapping. */
    static Models.LiveChannel liveEdge(Context ctx, String catId, List<String> hiddenCats, boolean last) {
        return liveEdge(ctx, catId, hiddenCats, last, null);
    }

    static Models.LiveChannel liveEdge(Context ctx, String catId, List<String> hiddenCats, boolean last, List<String> countries) {
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            StringBuilder sql = new StringBuilder("SELECT " + ITEM_COLUMNS + " FROM items WHERE ");
            ArrayList<String> args = new ArrayList<>();
            appendFilter(sql, args, TYPE_LIVE, catId, hiddenCats, countries);
            sql.append(" ORDER BY ord ").append(last ? "DESC" : "ASC").append(" LIMIT 1");
            return queryOneLive(db, sql.toString(), args.toArray(new String[0]));
        } catch (Exception e) {
            return null;
        } finally {
            if (db != null) db.close();
        }
    }

    /** Live channel id -> EPG channel id for the given stream ids only (small and fast). */
    static Map<String, String> epgIdsForStreams(Context ctx, List<String> ids) {
        HashMap<String, String> out = new HashMap<>();
        if (ids == null || ids.isEmpty()) return out;
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            for (int start = 0; start < ids.size(); start += 400) {
                int end = Math.min(ids.size(), start + 400);
                StringBuilder sql = new StringBuilder("SELECT id, epg_id FROM items WHERE type=0 AND epg_id<>'' AND id IN (");
                String[] args = new String[end - start];
                for (int i = start; i < end; i++) {
                    if (i > start) sql.append(',');
                    sql.append('?');
                    args[i - start] = ids.get(i);
                }
                sql.append(')');
                Cursor c = null;
                try {
                    c = db.rawQuery(sql.toString(), args);
                    while (c.moveToNext()) out.put(c.getString(0), c.getString(1));
                } finally {
                    if (c != null) c.close();
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (db != null) db.close();
        }
        return out;
    }

    /** Live channel id -> archive days for the given ids (favourites saved by older versions). */
    static Map<String, Integer> liveArchiveDaysFor(Context ctx, List<String> ids) {
        HashMap<String, Integer> out = new HashMap<>();
        if (ids == null || ids.isEmpty()) return out;
        SQLiteDatabase db = null;
        try {
            db = openRead(ctx);
            for (int start = 0; start < ids.size(); start += 400) {
                int end = Math.min(ids.size(), start + 400);
                StringBuilder sql = new StringBuilder("SELECT id, arch FROM items WHERE type=0 AND id IN (");
                String[] args = new String[end - start];
                for (int i = start; i < end; i++) {
                    if (i > start) sql.append(',');
                    sql.append('?');
                    args[i - start] = ids.get(i);
                }
                sql.append(')');
                Cursor c = null;
                try {
                    c = db.rawQuery(sql.toString(), args);
                    while (c.moveToNext()) out.put(c.getString(0), c.getInt(1));
                } finally {
                    if (c != null) c.close();
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (db != null) db.close();
        }
        return out;
    }

    /** Fast lookup for the XMLTV parser: which EPG channel ids are used by live channels. */
    static final class EpgMatcher implements java.io.Closeable {
        private final SQLiteDatabase db;
        private final SQLiteStatement stmt;
        private final LinkedHashMap<String, Boolean> cache = new LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > 8192;
            }
        };

        EpgMatcher(Context ctx) {
            SQLiteDatabase d = null;
            SQLiteStatement s = null;
            try {
                d = openRead(ctx);
                s = d.compileStatement("SELECT COUNT(*) FROM epg_ids WHERE epg=?");
            } catch (Exception e) {
                if (s != null) try { s.close(); } catch (Exception ignored) { }
                if (d != null) try { d.close(); } catch (Exception ignored) { }
                d = null;
                s = null;
            }
            this.db = d;
            this.stmt = s;
        }

        boolean contains(String epg) {
            if (stmt == null || epg == null || epg.isEmpty()) return false;
            Boolean b = cache.get(epg);
            if (b == null) {
                try {
                    stmt.clearBindings();
                    stmt.bindString(1, epg);
                    b = stmt.simpleQueryForLong() > 0;
                } catch (Exception e) {
                    b = Boolean.FALSE;
                }
                cache.put(epg, b);
            }
            return b;
        }

        @Override
        public void close() {
            if (stmt != null) try { stmt.close(); } catch (Exception ignored) { }
            if (db != null) try { db.close(); } catch (Exception ignored) { }
        }
    }

    /**
     * Local search in one type. Matches all given tokens in the name and hides
     * the given locked categories. Returns at most limit tiles.
     */
    static List<Models.Tile> search(Context ctx, int type, String[] tokens, int limit, List<String> hiddenCats, boolean hideCats) {
        return search(ctx, type, tokens, limit, hiddenCats, hideCats, null);
    }

    static List<Models.Tile> search(Context ctx, int type, String[] tokens, int limit, List<String> hiddenCats, boolean hideCats, List<String> countries) {
        ArrayList<Models.Tile> out = new ArrayList<>();
        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = openRead(ctx);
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
            appendCountryFilter(sql, args, countries);
            sql.append(" ORDER BY ord LIMIT ").append(Math.max(1, limit));
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) out.add(tileFromCursor(type, c));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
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
