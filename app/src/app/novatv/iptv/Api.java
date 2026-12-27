package app.novatv.iptv;

import android.content.Context;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Talks to the IPTV provider. Two modes:
 * - direct: the app logs in to the provider's Xtream Codes API itself (player_api.php,
 *   xmltv.php, streams). Host, user name and password are stored only on the device.
 * - server: own maintenance server (app.php, xtream.php, epg.php, stream.php, download/).
 *   The server holds the provider credentials and the app only keeps a session token.
 */
public class Api {
    /** Key under which raw JSON arrays are wrapped into a JSONObject. */
    public static final String ARRAY_KEY = "$array";

    public static class ApiException extends IOException {
        public final String code;
        public ApiException(String code, String message) {
            super(message == null || message.isEmpty() ? code : message);
            this.code = code;
        }
    }

    /** Special action name for the XMLTV download of a direct provider (not sent as action parameter). */
    static final String ACTION_XMLTV = "@xmltv";

    /** One request target: direct provider server index (or -1 in server mode), URL and login identity. */
    static final class RequestTarget {
        final int providerIndex;
        final String url;
        final String host;
        final String user;

        RequestTarget(int providerIndex, String url, String host, String user) {
            this.providerIndex = providerIndex;
            this.url = url;
            this.host = host;
            this.user = user;
        }
    }

    /** Called when the active direct server changes automatically (fallback). */
    public interface DirectServerListener {
        void onDirectServerChanged(int activeIndex);
    }

    private static final Object DIRECT_LOCK = new Object();
    private static volatile DirectServerListener directServerListener;

    /** Registers the listener for automatic direct-server changes (MainActivity); null clears it. */
    public static void setDirectServerListener(DirectServerListener listener) {
        directServerListener = listener;
    }

    /** Clears the listener only when it is still the given one (safe across activity recreation). */
    public static void clearDirectServerListener(DirectServerListener listener) {
        if (directServerListener == listener) directServerListener = null;
    }

    private final Context ctx;
    private final Prefs prefs;

    public Api(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = new Prefs(ctx);
    }

    public static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    /** Normalises user input like "https://host/iptv/app.php/" to "https://host/iptv". */
    public static String normalizeBase(String input) {
        return normalizeUrl(input, "https://", "/app.php", "/xtream.php", "/stream.php", "/epg.php", "/index.php", "/admin");
    }

    /** Normalises a provider host typed by the user, e.g. "anbieter.de:8080" to "http://anbieter.de:8080". */
    public static String normalizeHost(String input) {
        return normalizeUrl(input, "http://", "/player_api.php", "/xmltv.php");
    }

    private static String normalizeUrl(String input, String defaultScheme, String... suffixes) {
        if (input == null) return "";
        String s = input.trim();
        if (s.isEmpty()) return "";
        if (!s.matches("(?i)^https?://.*")) s = defaultScheme + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        String low = s.toLowerCase(Locale.US);
        for (String suffix : suffixes) {
            if (low.endsWith(suffix)) {
                s = s.substring(0, s.length() - suffix.length());
                while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
                break;
            }
        }
        return s;
    }

    /** Removes all cached lists, EPG data and images of the previous account. */
    public static void clearCache(Context ctx) {
        try {
            // Running list/EPG refreshes of the old account must discard their results.
            Catalog.invalidate();
            DirectEpg.invalidate();
            File base = ctx.getApplicationContext().getFilesDir();
            deleteTree(new File(base, "cache"));
            deleteTree(new File(base, "epg"));
            new File(base, "catalog.db").delete();
            new File(base, "catalog.db-journal").delete();
            new File(base, "catalog.db-wal").delete();
            new File(base, "catalog.db-shm").delete();
        } catch (Throwable ignored) { }
    }

    /** Removes only the locally cached EPG windows; lists stay untouched. */
    public static void clearEpgCache(Context ctx) {
        try {
            File dir = new File(ctx.getApplicationContext().getFilesDir(), "cache");
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile() && f.getName().startsWith("epg_")) f.delete();
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteTree(c);
        }
        f.delete();
    }

    public static JSONArray asArray(JSONObject wrapper) {
        if (wrapper == null) return null;
        JSONArray a = wrapper.optJSONArray(ARRAY_KEY);
        if (a == null) a = wrapper.optJSONArray("data");
        return a;
    }

    public static JSONObject request(String urlStr, String postBody) throws IOException, JSONException {
        return request(urlStr, postBody, 30000);
    }

    public static JSONObject request(String urlStr, String postBody, int readTimeoutMs) throws IOException, JSONException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(readTimeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Accept-Language", Loc.german() ? "de" : "en");
            c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
            if (postBody != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                byte[] data = postBody.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(data.length);
                OutputStream os = c.getOutputStream();
                os.write(data);
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = is == null ? "" : readAll(is);
            int objIdx = body.indexOf('{');
            int arrIdx = body.indexOf('[');
            int start;
            if (arrIdx >= 0 && (objIdx < 0 || arrIdx < objIdx)) start = arrIdx;
            else start = objIdx;
            if (start > 0) body = body.substring(start);
            body = body.trim();
            if (body.isEmpty()) throw new IOException(Loc.t("Leere Antwort vom Server (HTTP ", "Empty answer from the server (HTTP ") + code + ")");
            if (body.startsWith("[")) return new JSONObject().put(ARRAY_KEY, new JSONArray(body));
            try {
                return new JSONObject(body);
            } catch (JSONException je) {
                throw new IOException(Loc.t("Ungültige Antwort vom Server (HTTP ", "Invalid answer from the server (HTTP ") + code + ")");
            }
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Plain GET of a small text file (e.g. download/version.json). */
    public static String fetchText(String urlStr, int connectMs, int readMs) throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("Accept-Language", Loc.german() ? "de" : "en");
            c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            InputStream in = c.getInputStream();
            String s = readAll(in);
            return s == null ? "" : s.trim();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        long total = 0;
        while ((n = is.read(buf)) > 0) {
            total += n;
            if (total > Catalog.MAX_DOWNLOAD_BYTES) throw new IOException(Loc.t("Antwort ist zu groß", "Answer is too large"));
            bos.write(buf, 0, n);
        }
        is.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    // ------------------------------------------------------------ direct mode (own provider login)

    /** Returns an ApiException when the provider account is not usable, otherwise null. */
    private static ApiException directUserError(JSONObject ui) {
        if (ui == null) return null;
        if (ui.has("auth")) {
            String a = String.valueOf(ui.opt("auth"));
            if ("0".equals(a) || "false".equalsIgnoreCase(a)) {
                return new ApiException("unauthorized", Loc.t("Der IPTV-Anbieter hat Benutzername oder Passwort abgelehnt.", "The IPTV provider rejected the user name or password."));
            }
        }
        String st = ui.optString("status", "").trim().toLowerCase(Locale.US);
        if ("banned".equals(st) || "disabled".equals(st) || "blocked".equals(st)) {
            return new ApiException("blocked", Loc.t("Dieser IPTV-Zugang ist gesperrt.", "This IPTV access is blocked."));
        }
        if ("expired".equals(st)) {
            return new ApiException("expired", Loc.t("Dieser IPTV-Zugang ist abgelaufen.", "This IPTV access has expired."));
        }
        return null;
    }

    /** Tests host, user name and password against the provider (first start / Konto). */
    public static JSONObject testDirectLogin(String host, String user, String pass) throws IOException, JSONException {
        String url = host + "/player_api.php?username=" + enc(user) + "&password=" + enc(pass);
        JSONObject o = request(url, null, 20000);
        JSONObject ui = o.optJSONObject("user_info");
        if (ui == null) {
            throw new ApiException("bad_response", Loc.t("Der Server hat keine Xtream-Codes-Anmeldung geliefert. Bitte die Anbieter-Adresse prüfen (z. B. http://anbieter.de:8080).", "The server did not return an Xtream Codes login. Please check the provider address (e.g. http://provider.com:8080)."));
        }
        ApiException err = directUserError(ui);
        if (err != null) throw err;
        return o;
    }

    private static String directApiUrl(Prefs.DirectServer s, String action, Map<String, String> params) {
        StringBuilder sb = new StringBuilder(s.host).append("/player_api.php?username=").append(enc(s.user))
                .append("&password=").append(enc(s.pass));
        if (action != null && !action.isEmpty()) sb.append("&action=").append(enc(action));
        if (params != null) {
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (e.getValue() == null) continue;
                sb.append('&').append(enc(e.getKey())).append('=').append(enc(e.getValue()));
            }
        }
        return sb.toString();
    }

    /**
     * Targets for one request in the order to try: the active direct server first, then the
     * other saved servers (fallback). Server mode has a single target. The XMLTV action returns
     * the xmltv.php URLs of the direct servers.
     */
    List<RequestTarget> requestTargets(String action, Map<String, String> params) {
        List<RequestTarget> out = new ArrayList<>();
        if (prefs.isDirect()) {
            List<Prefs.DirectServer> servers = prefs.getDirectServers();
            if (servers.isEmpty()) return out;
            int active = prefs.getDirectActiveIndex();
            int n = servers.size();
            for (int k = 0; k < n; k++) {
                int idx = (active + k) % n;
                Prefs.DirectServer s = servers.get(idx);
                String url = ACTION_XMLTV.equals(action)
                        ? s.host + "/xmltv.php?username=" + enc(s.user) + "&password=" + enc(s.pass)
                        : directApiUrl(s, action, params);
                out.add(new RequestTarget(idx, url, s.host, s.user));
            }
            return out;
        }
        if (ACTION_XMLTV.equals(action)) return out;
        StringBuilder sb = new StringBuilder(prefs.getServer()).append("/xtream.php?token=").append(enc(prefs.getToken()))
                .append("&action=").append(enc(action));
        if (params != null) {
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (e.getValue() == null) continue;
                sb.append('&').append(enc(e.getKey())).append('=').append(enc(e.getValue()));
            }
        }
        out.add(new RequestTarget(-1, sb.toString(), null, null));
        return out;
    }

    /**
     * Remembers which direct server answered and tells the UI when the active server changed.
     * The login identity is checked against the current list, so a request that started before
     * "Zugang ändern" cannot activate a different server by its old index.
     */
    void targetSucceeded(RequestTarget target) {
        if (target == null || target.providerIndex < 0 || target.host == null || !prefs.isDirect()) return;
        final int idx = target.providerIndex;
        boolean changed;
        synchronized (DIRECT_LOCK) {
            List<Prefs.DirectServer> servers = prefs.getDirectServers();
            if (idx >= servers.size()) return;
            Prefs.DirectServer cur = servers.get(idx);
            if (!cur.host.equals(target.host) || (target.user != null && !cur.user.equals(target.user))) return;
            changed = prefs.setDirectActiveIndex(idx);
        }
        if (changed) {
            DirectServerListener l = directServerListener;
            if (l != null) {
                try { l.onDirectServerChanged(idx); } catch (Throwable ignored) { }
            }
        }
    }

    /** Manual server choice from the account page (locked against automatic fallback updates). */
    boolean selectDirectServer(int idx) {
        synchronized (DIRECT_LOCK) {
            return prefs.setDirectActiveIndex(idx);
        }
    }

    /** Selected active direct server index (reads the shared preferences). */
    int activeDirectIndex() {
        return prefs.getDirectActiveIndex();
    }

    /**
     * One player_api.php call with the stored direct credentials. Empty action = account info.
     * If the active server fails (unreachable, rejected credentials, error), the other saved
     * servers are tried automatically; the first working one becomes the active server. If every
     * server rejects the credentials, the session error is returned; if any server was merely
     * unreachable, a normal error is returned so the saved logins are kept.
     */
    JSONObject directCall(String action, Map<String, String> params, int readTimeoutMs) throws IOException, JSONException {
        List<RequestTarget> targets = requestTargets(action, params);
        if (targets.isEmpty()) throw new ApiException("unauthorized", Loc.t("Kein IPTV-Zugang gespeichert.", "No IPTV access saved."));
        ApiException sessionErr = null;
        Throwable otherErr = null;
        for (RequestTarget t : targets) {
            try {
                JSONObject o = request(t.url, null, readTimeoutMs);
                ApiException err = directUserError(o.optJSONObject("user_info"));
                if (err != null) throw err;
                if (o.has("error") && o.length() == 1) {
                    throw new ApiException("provider_error", Loc.t("Der IPTV-Anbieter hat die Anfrage abgelehnt: ", "The IPTV provider rejected the request: ") + o.opt("error"));
                }
                targetSucceeded(t);
                return o;
            } catch (ApiException ae) {
                if (isSessionError(ae.code)) {
                    if (sessionErr == null) sessionErr = ae;
                } else if (otherErr == null) {
                    otherErr = ae;
                }
            } catch (IOException | JSONException e) {
                if (otherErr == null) otherErr = e;
            }
        }
        if (otherErr == null && sessionErr != null) throw sessionErr;
        if (otherErr instanceof ApiException) throw (ApiException) otherErr;
        String msg = Loc.t("Kein Server des IPTV-Anbieters ist erreichbar.", "No server of the IPTV provider is reachable.");
        if (otherErr != null && otherErr.getMessage() != null && !otherErr.getMessage().isEmpty()) {
            msg += " (" + otherErr.getMessage() + ")";
        }
        throw new ApiException("server_unreachable", msg);
    }

    /** Account info in the same format as app.php ping (used by the Konto page). */
    private JSONObject directAccount() throws IOException, JSONException {
        JSONObject o = directCall("", null, 15000);
        JSONObject ui = o.optJSONObject("user_info");
        if (ui == null) throw new ApiException("bad_response", Loc.t("Der IPTV-Anbieter hat keine Kontodaten geliefert.", "The IPTV provider did not return any account data."));
        // Expired, banned and disabled accounts were already rejected by directCall().
        String st = ui.optString("status", "active").trim().toLowerCase(Locale.US);
        boolean active = st.isEmpty() || "active".equals(st) || "trial".equals(st);
        JSONObject r = new JSONObject();
        r.put("ok", true);
        r.put("status", active ? "active" : "blocked");
        r.put("name", ui.optString("username", prefs.getDirectUser()));
        r.put("expires", formatExpires(Models.optString(ui, "exp_date")));
        if (!active) r.put("message", Loc.t("Dieser IPTV-Zugang ist gesperrt. Bitte wende dich an deinen Anbieter.", "This IPTV access is blocked. Please contact your provider."));
        return r;
    }

    private static String formatExpires(String raw) {
        if (raw == null || raw.isEmpty() || "null".equalsIgnoreCase(raw)) return "";
        try {
            long sec = Long.parseLong(raw.trim());
            if (sec <= 0) return "";
            return new SimpleDateFormat(Loc.t("dd.MM.yyyy", "yyyy-MM-dd"), Locale.US).format(new Date(sec * 1000L));
        } catch (Exception e) {
            return raw;
        }
    }

    public JSONObject activate(String base, String mac, String password) throws IOException, JSONException {
        String body = "action=activate&mac=" + enc(mac) + "&password=" + enc(password)
                + "&app_version=" + enc(Config.VERSION_NAME)
                + "&model=" + enc(Build.MODEL)
                + "&device_name=" + enc(Build.MODEL);
        JSONObject o = request(base + "/app.php", body);
        if (!o.optBoolean("ok", false)) {
            throw new ApiException(o.optString("error", "error"), o.optString("message", Loc.t("Der Server hat die Anfrage abgelehnt.", "The server rejected the request.")));
        }
        return o;
    }

    public JSONObject ping(String base, String token) throws IOException, JSONException {
        if (prefs.isDirect()) return directAccount();
        return request(base + "/app.php", "action=ping&token=" + enc(token));
    }

    public JSONObject xtream(String base, String token, String action, Map<String, String> params) throws IOException, JSONException {
        if (prefs.isDirect()) return directCall(action, params, 30000);
        StringBuilder sb = new StringBuilder(base).append("/xtream.php?token=").append(enc(token)).append("&action=").append(enc(action));
        if (params != null) {
            for (Map.Entry<String, String> e : params.entrySet()) {
                sb.append('&').append(enc(e.getKey())).append('=').append(enc(e.getValue()));
            }
        }
        JSONObject o = request(sb.toString(), null);
        if (o.has("ok") && !o.optBoolean("ok", true) && o.has("error")) {
            throw new ApiException(o.optString("error"), o.optString("message", ""));
        }
        return o;
    }

    /** EPG window request: programmes for the given stream ids between from and to (unix seconds). */
    public JSONObject epgWindow(String base, String token, long from, long to, String channelsCsv) throws IOException, JSONException {
        return epgWindow(base, token, from, to, channelsCsv, false);
    }

    /** EPG window; skipSimpleWhenXml (direct mode) avoids per-channel fallback calls when XMLTV exists. */
    public JSONObject epgWindow(String base, String token, long from, long to, String channelsCsv, boolean skipSimpleWhenXml)
            throws IOException, JSONException {
        if (prefs.isDirect()) return DirectEpg.window(ctx, this, from, to, channelsCsv, skipSimpleWhenXml);
        String url = base + "/epg.php?token=" + enc(token) + "&action=window&from=" + from + "&to=" + to
                + "&channels=" + enc(channelsCsv);
        JSONObject o = request(url, null, 75000);
        if (!o.optBoolean("ok", false)) {
            throw new ApiException(o.optString("error", "error"), o.optString("message", ""));
        }
        return o;
    }

    private static final long EPG_CACHE_TTL_MS = Catalog.REFRESH_MS;

    /**
     * EPG request with a local cache (per channel/day). Fresh local data is
     * used directly without a network request; after 12 hours (or after a
     * manual refresh cleared the files) it is fetched again. On network errors
     * the last local data is used.
     */
    public JSONObject epgCached(String base, String token, long from, long to, String channelsCsv, String cacheKey)
            throws IOException, JSONException {
        return epgCached(base, token, from, to, channelsCsv, cacheKey, false);
    }

    public JSONObject epgCached(String base, String token, long from, long to, String channelsCsv, String cacheKey,
                                boolean skipSimpleWhenXml) throws IOException, JSONException {
        final File f = cacheFile("epg_" + cacheKey);
        JSONObject cached = readCache(f);
        if (cached != null && System.currentTimeMillis() - f.lastModified() < EPG_CACHE_TTL_MS) return cached;
        try {
            JSONObject o = epgWindow(base, token, from, to, channelsCsv, skipSimpleWhenXml);
            writeCache(f, o);
            return o;
        } catch (ApiException ae) {
            if (isSessionError(ae.code)) throw ae;
            if (cached != null) return cached;
            throw ae;
        } catch (IOException io) {
            if (cached != null) return cached;
            throw io;
        } catch (JSONException je) {
            if (cached != null) return cached;
            throw je;
        }
    }

    private void writeCache(File f, JSONObject o) {
        try {
            File dir = f.getParentFile();
            if (dir != null) dir.mkdirs();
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

    public static boolean isSessionError(String code) {
        return "unauthorized".equals(code) || "inactive".equals(code) || "blocked".equals(code)
                || "expired".equals(code) || "maintenance".equals(code);
    }

    private static String pathEnc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    /** Active direct login (snapshot) or null. */
    private Prefs.DirectServer activeDirectServer() {
        List<Prefs.DirectServer> servers = prefs.getDirectServers();
        if (servers.isEmpty()) return null;
        return servers.get(prefs.getDirectActiveIndex());
    }

    /** Stream URL for live, movie or series (provider direct or via the own server). */
    public String streamUrl(String kind, String id, String ext) {
        String e = (ext == null || ext.isEmpty()) ? "ts" : ext;
        if (prefs.isDirect()) {
            Prefs.DirectServer s = activeDirectServer();
            if (s == null) return "";
            String path = "live".equals(kind) ? "live" : ("movie".equals(kind) ? "movie" : "series");
            return s.host + "/" + path + "/" + pathEnc(s.user) + "/" + pathEnc(s.pass) + "/" + pathEnc(id) + "." + pathEnc(e);
        }
        return prefs.getServer() + "/stream.php?token=" + enc(prefs.getToken()) + "&kind=" + enc(kind)
                + "&id=" + enc(id) + "&ext=" + enc(e);
    }

    /** Catch-up URL (provider timeshift archive directly or via the own server). */
    public String catchUpUrl(String id, String start, int durMinutes) {
        if (prefs.isDirect()) {
            Prefs.DirectServer s = activeDirectServer();
            if (s == null) return "";
            return s.host + "/timeshift/" + pathEnc(s.user) + "/" + pathEnc(s.pass) + "/" + durMinutes
                    + "/" + pathEnc(start) + "/" + pathEnc(id) + ".ts";
        }
        return prefs.getServer() + "/stream.php?token=" + enc(prefs.getToken()) + "&kind=catchup&id=" + enc(id)
                + "&ext=ts&start=" + enc(start) + "&dur=" + durMinutes;
    }

    private File cacheFile(String name) {
        String safe = name == null ? "x" : name.replaceAll("[^A-Za-z0-9_.-]", "_");
        return new File(new File(ctx.getFilesDir(), "cache"), safe + ".json");
    }

    private static JSONObject readCache(File f) {
        if (f == null || !f.exists()) return null;
        try {
            FileInputStream in = new FileInputStream(f);
            String s = readAll(in);
            return new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }
}
