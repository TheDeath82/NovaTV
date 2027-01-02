package app.novatv.iptv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/** Small persistent store (SharedPreferences). */
public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        Context ac = ctx.getApplicationContext();
        sp = (ac != null ? ac : ctx).getSharedPreferences("novatv", Context.MODE_PRIVATE);
    }

    public static final String MODE_SERVER = "server";
    public static final String MODE_DIRECT = "direct";

    /** "direct" = own IPTV login on the device, "server" = maintenance server, "" = not chosen yet. */
    public String getMode() {
        String m = sp.getString("mode", "");
        if (m.isEmpty() && (!getServer().isEmpty() || !getToken().isEmpty())) return MODE_SERVER;
        return m;
    }

    public void setMode(String v) { sp.edit().putString("mode", v == null ? "" : v).apply(); }

    public boolean isDirect() { return MODE_DIRECT.equals(getMode()); }

    public boolean isServer() { return MODE_SERVER.equals(getMode()); }

    /** Maximum number of servers per provider and of providers saved on this device. */
    public static final int MAX_DIRECT_SERVERS = 3;
    public static final int MAX_PROVIDERS = 10;

    /** One direct provider login (Xtream host, user name, password). */
    public static class DirectServer {
        public String host = "";
        public String user = "";
        public String pass = "";

        public DirectServer() { }

        public DirectServer(String host, String user, String pass) {
            this.host = host == null ? "" : host;
            this.user = user == null ? "" : user;
            this.pass = pass == null ? "" : pass;
        }

        public boolean isComplete() {
            return !host.isEmpty() && !user.isEmpty() && !pass.isEmpty();
        }

        /**
         * Same provider account: same user name on the same server host. The password may have
         * changed and the host may be written with a different case or a trailing slash; both keep
         * the local profile (favourites, progress, PIN, hidden categories).
         */
        public boolean sameAccount(DirectServer o) {
            if (o == null) return false;
            return user.equals(o.user) && normHost(host).equals(normHost(o.host));
        }

        private static String normHost(String h) {
            String s = h == null ? "" : h.trim();
            while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
            return s.toLowerCase(Locale.US);
        }
    }

    /** One provider account: optional name, up to three servers and the active server index. */
    public static class Provider {
        public String name = "";
        public List<DirectServer> servers = new ArrayList<>();
        public int active = 0;
    }

    /** User data that belongs to one provider (favourites, progress, PIN, ...). */
    private static final String[] PROFILE_KEYS = {
            "fav", "watch", "progress", "reminders", "sched_rec", "last_ch",
            "sel_cat_0", "sel_cat_1", "sel_cat_2", "guide_ch", "country_filter",
            "local_pin", "local_hidden", "expiry_warn_day"
    };

    private static int clampIndex(int idx, int count) {
        if (count <= 0) return 0;
        return idx < 0 || idx >= count ? 0 : idx;
    }

    private static String cleanProviderName(String name) {
        if (name == null) return "";
        String s = name.trim().replaceAll("[\\p{Cntrl}]+", " ");
        return s.length() > 60 ? s.substring(0, 60).trim() : s;
    }

    private static List<DirectServer> serversFrom(JSONArray a) {
        List<DirectServer> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length() && out.size() < MAX_DIRECT_SERVERS; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            DirectServer s = new DirectServer(o.optString("host", ""), o.optString("user", ""), o.optString("pass", ""));
            if (s.isComplete()) out.add(s);
        }
        return out;
    }

    private static JSONArray serversToJson(List<DirectServer> servers) {
        JSONArray a = new JSONArray();
        if (servers != null) {
            for (DirectServer s : servers) {
                if (s == null || !s.isComplete() || a.length() >= MAX_DIRECT_SERVERS) continue;
                try {
                    JSONObject o = new JSONObject();
                    o.put("host", s.host);
                    o.put("user", s.user);
                    o.put("pass", s.pass);
                    a.put(o);
                } catch (Exception ignored) { }
            }
        }
        return a;
    }

    private static JSONArray normalizeServers(JSONArray in) {
        return serversToJson(serversFrom(in));
    }

    private static JSONObject cleanProfileData(JSONObject data) {
        JSONObject out = new JSONObject();
        if (data == null) return out;
        for (String k : PROFILE_KEYS) {
            if (!data.has(k)) continue;
            Object v = data.opt(k);
            if (v instanceof String) {
                try { out.put(k, v); } catch (Exception ignored) { }
            }
        }
        return out;
    }

    /** Validates the stored provider list (drops incomplete entries, limits count, clamps indices). */
    private static JSONArray normalizeProviders(JSONArray in) {
        JSONArray out = new JSONArray();
        if (in == null) return out;
        for (int i = 0; i < in.length() && out.length() < MAX_PROVIDERS; i++) {
            JSONObject o = in.optJSONObject(i);
            if (o == null) continue;
            JSONArray servers = normalizeServers(o.optJSONArray("servers"));
            if (servers.length() == 0) continue;
            try {
                JSONObject p = new JSONObject();
                p.put("name", cleanProviderName(o.optString("name", "")));
                p.put("servers", servers);
                p.put("active", clampIndex(o.optInt("active", 0), servers.length()));
                JSONObject data = cleanProfileData(o.optJSONObject("data"));
                if (data.length() > 0) p.put("data", data);
                out.put(p);
            } catch (Exception ignored) { }
        }
        return out;
    }

    /**
     * Provider list as stored. Older versions saved one provider with xt_servers/xt_active
     * (or a single xt_host/xt_user/xt_pass); that data becomes provider 1.
     */
    private JSONArray providersRaw() {
        if (sp.contains("xt_providers")) {
            try {
                return normalizeProviders(new JSONArray(sp.getString("xt_providers", "[]")));
            } catch (Exception e) {
                return new JSONArray();
            }
        }
        JSONArray servers = new JSONArray();
        String raw = sp.getString("xt_servers", "");
        if (!raw.isEmpty()) {
            try {
                servers = normalizeServers(new JSONArray(raw));
            } catch (Exception ignored) { }
        } else {
            DirectServer legacy = new DirectServer(sp.getString("xt_host", ""), sp.getString("xt_user", ""), sp.getString("xt_pass", ""));
            if (legacy.isComplete()) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("host", legacy.host);
                    o.put("user", legacy.user);
                    o.put("pass", legacy.pass);
                    servers.put(o);
                } catch (Exception ignored) { }
            }
        }
        JSONArray out = new JSONArray();
        if (servers.length() > 0) {
            try {
                JSONObject p = new JSONObject();
                p.put("name", "");
                p.put("servers", servers);
                p.put("active", clampIndex(sp.getInt("xt_active", 0), servers.length()));
                out.put(p);
            } catch (Exception ignored) { }
        }
        return out;
    }

    private void writeProviders(JSONArray providers, int activeProvider) {
        JSONArray norm = normalizeProviders(providers);
        int ap = clampIndex(activeProvider, norm.length());
        JSONArray activeServers = new JSONArray();
        int activeServer = 0;
        JSONObject p = norm.optJSONObject(ap);
        if (p != null) {
            JSONArray s = p.optJSONArray("servers");
            if (s != null) activeServers = s;
            activeServer = clampIndex(p.optInt("active", 0), activeServers.length());
        }
        JSONObject as = activeServers.optJSONObject(activeServer);
        sp.edit()
                .putString("xt_providers", norm.toString())
                .putInt("xt_active_provider", ap)
                .putString("xt_servers", activeServers.toString())
                .putInt("xt_active", activeServer)
                .putString("xt_host", as == null ? "" : as.optString("host", ""))
                .putString("xt_user", as == null ? "" : as.optString("user", ""))
                .putString("xt_pass", as == null ? "" : as.optString("pass", ""))
                .apply();
    }

    /** Copies the live per-provider user data into the stored provider entry. */
    private void stashProfile(JSONArray raw, int idx) {
        JSONObject p = raw.optJSONObject(idx);
        if (p == null) return;
        try {
            JSONObject data = new JSONObject();
            for (String k : PROFILE_KEYS) {
                String v = sp.getString(k, null);
                if (v != null) data.put(k, v);
            }
            if (data.length() > 0) p.put("data", data);
            else p.remove("data");
            raw.put(idx, p);
        } catch (Exception ignored) { }
    }

    private void clearProfileKeys() {
        SharedPreferences.Editor e = sp.edit();
        for (String k : PROFILE_KEYS) e.remove(k);
        e.apply();
    }

    /** Restores the stored per-provider user data (or clears it for a provider without data). */
    private void restoreProfile(JSONArray raw, int idx) {
        SharedPreferences.Editor e = sp.edit();
        for (String k : PROFILE_KEYS) e.remove(k);
        JSONObject p = raw.optJSONObject(idx);
        JSONObject data = p == null ? null : p.optJSONObject("data");
        if (data != null) {
            for (String k : PROFILE_KEYS) {
                if (!data.has(k)) continue;
                Object v = data.opt(k);
                if (v instanceof String) e.putString(k, (String) v);
            }
        }
        e.apply();
    }

    private void clearAccountInfo() {
        sp.edit().putString("status", "").putString("devname", "").putString("expires", "").apply();
    }

    /** All saved providers (server 1..3 each). */
    public List<Provider> getProviders() {
        List<Provider> out = new ArrayList<>();
        JSONArray raw = providersRaw();
        for (int i = 0; i < raw.length(); i++) {
            JSONObject o = raw.optJSONObject(i);
            if (o == null) continue;
            Provider p = new Provider();
            p.name = o.optString("name", "");
            p.servers = serversFrom(o.optJSONArray("servers"));
            p.active = clampIndex(o.optInt("active", 0), p.servers.size());
            if (!p.servers.isEmpty()) out.add(p);
        }
        return out;
    }

    /** Index of the active provider (0 when none is saved). */
    public int getActiveProviderIndex() {
        return clampIndex(sp.getInt("xt_active_provider", 0), providersRaw().length());
    }

    /** Saved display name of a provider (empty = caller shows the default name). */
    public String getProviderName(int idx) {
        JSONArray raw = providersRaw();
        if (idx < 0 || idx >= raw.length()) return "";
        JSONObject p = raw.optJSONObject(idx);
        return p == null ? "" : p.optString("name", "");
    }

    /** Localized display name: the saved name or "Anbieter N" / "Provider N". */
    public String getProviderDisplayName(int idx) {
        String n = getProviderName(idx);
        if (!n.isEmpty()) return n;
        return Loc.s(R.string.m_provider_2) + (idx + 1);
    }

    /** All saved servers of the active provider. */
    public List<DirectServer> getDirectServers() {
        JSONArray raw = providersRaw();
        if (raw.length() == 0) return new ArrayList<>();
        JSONObject p = raw.optJSONObject(clampIndex(sp.getInt("xt_active_provider", 0), raw.length()));
        return p == null ? new ArrayList<DirectServer>() : serversFrom(p.optJSONArray("servers"));
    }

    /** Index of the active server of the active provider. */
    public int getDirectActiveIndex() {
        JSONArray raw = providersRaw();
        if (raw.length() == 0) return 0;
        JSONObject p = raw.optJSONObject(clampIndex(sp.getInt("xt_active_provider", 0), raw.length()));
        if (p == null) return 0;
        return clampIndex(p.optInt("active", 0), serversFrom(p.optJSONArray("servers")).size());
    }

    /** Switches the active server of the active provider. Returns true when the index changed. */
    public boolean setDirectActiveIndex(int idx) {
        JSONArray raw = providersRaw();
        if (raw.length() == 0) return false;
        int ap = clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
        JSONObject p = raw.optJSONObject(ap);
        if (p == null) return false;
        int n = serversFrom(p.optJSONArray("servers")).size();
        if (n == 0) return false;
        int clamped = clampIndex(idx, n);
        int old = clampIndex(p.optInt("active", 0), n);
        if (clamped == old) return false;
        try {
            p.put("active", clamped);
            raw.put(ap, p);
        } catch (Exception e) {
            return false;
        }
        writeProviders(raw, ap);
        return true;
    }

    /** Saves up to three servers of the active provider and drops server-mode session data. */
    public void saveDirectServers(List<DirectServer> servers, int active) {
        saveDirectServers(servers, active, false);
    }

    /**
     * Saves up to three servers of the active provider (creates the first provider when none
     * exists). With keepLocal the device settings of the same account stay; a new account starts clean.
     */
    public void saveDirectServers(List<DirectServer> servers, int active, boolean keepLocal) {
        JSONArray raw = providersRaw();
        int ap = raw.length() == 0 ? -1 : clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
        saveProviderAt(ap, ap < 0 ? "" : getProviderName(ap), servers, active, true, !keepLocal);
    }

    /**
     * Adds (idx < 0) or updates one provider. makeActive makes it the active provider (stashes the
     * previous provider's user data and restores the target's). clearProfile drops the provider's
     * saved user data (new account); otherwise the data stays. Returns true when it was saved.
     */
    public boolean saveProviderAt(int idx, String name, List<DirectServer> servers, int activeServer,
                                  boolean makeActive, boolean clearProfile) {
        JSONArray raw = providersRaw();
        int oldActive = raw.length() == 0 ? -1 : clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
        JSONArray cleanServers = serversToJson(servers);
        if (cleanServers.length() == 0) return false;
        boolean isNew = idx < 0 || idx >= raw.length();
        if (isNew && raw.length() >= MAX_PROVIDERS) return false;
        try {
            JSONObject p = isNew ? new JSONObject() : raw.optJSONObject(idx);
            if (p == null) return false;
            p.put("name", cleanProviderName(name));
            p.put("servers", cleanServers);
            p.put("active", clampIndex(activeServer, cleanServers.length()));
            if (clearProfile) p.remove("data");
            if (isNew) {
                raw.put(p);
                idx = raw.length() - 1;
            } else {
                raw.put(idx, p);
            }
        } catch (Exception e) {
            return false;
        }
        if (idx == oldActive && clearProfile) {
            clearProfileKeys();
            clearAccountInfo();
        }
        int targetActive = oldActive;
        if (makeActive) {
            if (oldActive >= 0 && oldActive != idx) stashProfile(raw, oldActive);
            targetActive = idx;
            if (idx != oldActive) {
                if (clearProfile || isNew) {
                    clearProfileKeys();
                } else {
                    restoreProfile(raw, idx);
                }
                clearAccountInfo();
            }
        }
        writeProviders(raw, targetActive);
        sp.edit().putString("mode", MODE_DIRECT).putString("token", "").apply();
        return true;
    }

    /**
     * Switches the active provider and its active server. The old provider's user data is stashed
     * and the target provider's data is restored, so favourites, progress, PIN etc. never mix.
     * Returns true when the active provider changed.
     */
    public boolean switchActiveProvider(int idx, int activeServer) {
        JSONArray raw = providersRaw();
        if (raw.length() == 0) return false;
        int old = clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
        if (idx < 0 || idx >= raw.length()) return false;
        JSONObject target = raw.optJSONObject(idx);
        if (target == null) return false;
        int n = serversFrom(target.optJSONArray("servers")).size();
        if (n == 0) return false;
        if (activeServer >= 0) {
            try {
                target.put("active", clampIndex(activeServer, n));
                raw.put(idx, target);
            } catch (Exception ignored) { }
        }
        if (idx == old) {
            writeProviders(raw, old);
            return false;
        }
        stashProfile(raw, old);
        restoreProfile(raw, idx);
        clearAccountInfo();
        writeProviders(raw, idx);
        return true;
    }

    /**
     * Deletes one provider. If it was active, the neighbouring provider becomes active and its
     * saved user data is restored; if none is left, the direct login is cleared.
     */
    public boolean deleteProviderAt(int idx) {
        JSONArray raw = providersRaw();
        if (idx < 0 || idx >= raw.length()) return false;
        int old = clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
        JSONArray out = new JSONArray();
        for (int i = 0; i < raw.length(); i++) {
            if (i != idx) out.put(raw.opt(i));
        }
        if (idx == old) {
            clearProfileKeys();
            clearAccountInfo();
            int newActive = idx >= out.length() ? out.length() - 1 : Math.max(0, idx);
            if (out.length() > 0) restoreProfile(out, newActive);
            writeProviders(out, newActive);
        } else {
            writeProviders(out, old > idx ? old - 1 : old);
        }
        return true;
    }

    /** Drops all direct providers and their local user data (login failed on every server). */
    public void clearDirect() {
        clearProfileKeys();
        clearAccountInfo();
        sp.edit().putString("xt_providers", "[]")
                .putInt("xt_active_provider", 0)
                .putString("xt_servers", "[]")
                .remove("xt_active")
                .putString("xt_host", "")
                .putString("xt_user", "")
                .putString("xt_pass", "")
                .apply();
    }

    public String getDirectHost() {
        List<DirectServer> l = getDirectServers();
        return l.isEmpty() ? "" : l.get(clampIndex(getDirectActiveIndex(), l.size())).host;
    }

    public String getDirectUser() {
        List<DirectServer> l = getDirectServers();
        return l.isEmpty() ? "" : l.get(clampIndex(getDirectActiveIndex(), l.size())).user;
    }

    public boolean hasDirectCreds() {
        return !getDirectServers().isEmpty();
    }

    public boolean hasSession() { return !getToken().isEmpty() && !getServer().isEmpty(); }

    /** True when the app can open the main screen in the current mode. */
    public boolean isLoggedIn() { return isDirect() ? hasDirectCreds() : hasSession(); }

    public String getServer() { return sp.getString("server", ""); }
    public void setServer(String v) { sp.edit().putString("server", v).apply(); }

    public String getToken() { return sp.getString("token", ""); }
    public void clearToken() { sp.edit().remove("token").apply(); }

    public String getMac() { return sp.getString("mac", ""); }
    public String getPassword() { return sp.getString("password", ""); }
    public void setIdentity(String mac, String pw) {
        sp.edit().putString("mac", mac).putString("password", pw).apply();
    }

    public String getStatus() { return sp.getString("status", ""); }
    public void setStatus(String v) { sp.edit().putString("status", v).apply(); }

    public String getDevName() { return sp.getString("devname", ""); }
    public void setDevName(String v) { sp.edit().putString("devname", v).apply(); }

    public String getExpires() { return sp.getString("expires", ""); }
    public void setExpires(String v) { sp.edit().putString("expires", v).apply(); }

    /** Saves a maintenance-server session and drops a previously saved direct provider login. */
    public void saveSession(String server, String token, String name, String status, String expires) {
        sp.edit().putString("mode", MODE_SERVER)
                .putString("server", server)
                .putString("token", token == null ? "" : token)
                .putString("devname", name == null ? "" : name)
                .putString("status", status == null ? "" : status)
                .putString("expires", expires == null ? "" : expires)
                .putString("xt_host", "")
                .putString("xt_user", "")
                .putString("xt_pass", "")
                .remove("last_ch")
                .apply();
    }

    // ------------------------------------------------------------ parental lock

    /** Parental-lock settings controlled by the administrator on the server. */
    public void setDevicePolicy(String pin, JSONArray hiddenCats) {
        JSONArray arr = hiddenCats == null ? new JSONArray() : hiddenCats;
        sp.edit().putString("pin", pin == null ? "" : pin.trim())
                .putString("hidden", arr.toString()).apply();
    }

    /** PIN of the active mode: local PIN in direct mode, server policy PIN in server mode. */
    public String getPin() {
        return isDirect() ? sp.getString("local_pin", "") : sp.getString("pin", "");
    }

    public void setLocalPin(String pin) {
        sp.edit().putString("local_pin", pin == null ? "" : pin.trim()).apply();
    }

    public List<String> getHiddenCats() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(isDirect() ? "local_hidden" : "hidden", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "");
                if (!s.matches("^(live|vod|series):[A-Za-z0-9_-]{1,40}$")) continue;
                out.add(s);
                if (out.size() >= 200) break;
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Hidden categories for the direct mode, e.g. "live:3", "vod:2", "series:1". */
    public void setLocalHiddenCats(List<String> cats) {
        JSONArray a = new JSONArray();
        if (cats != null) {
            for (String s : cats) {
                if (s != null && !s.isEmpty()) a.put(s);
            }
        }
        sp.edit().putString("local_hidden", a.toString()).apply();
    }

    // ------------------------------------------------------------ favourites

    public List<Models.LiveChannel> getFavorites() {
        List<Models.LiveChannel> out = new ArrayList<>();
        JSONArray a = prefArray("fav");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Models.LiveChannel c = new Models.LiveChannel();
            c.id = o.optString("id", "");
            c.name = o.optString("name", "");
            c.logo = o.optString("logo", "");
            c.catId = o.optString("cat", "");
            // -1: saved by an older version without archive days; filled in by the player on demand.
            c.archiveDays = o.has("arch") ? o.optInt("arch", 0) : -1;
            if (!c.id.isEmpty()) out.add(c);
        }
        return out;
    }

    /** Adds or removes a favourite. Returns true when it was added. */
    public boolean toggleFavorite(Models.LiveChannel ch) {
        List<Models.LiveChannel> list = getFavorites();
        boolean added = true;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(ch.id)) {
                list.remove(i);
                added = false;
                break;
            }
        }
        if (added) list.add(0, ch);
        JSONArray a = new JSONArray();
        try {
            for (Models.LiveChannel c : list) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name == null ? "" : c.name);
                o.put("logo", c.logo == null ? "" : c.logo);
                o.put("cat", c.catId == null ? "" : c.catId);
                o.put("arch", c.archiveDays);
                a.put(o);
            }
        } catch (Exception ignored) { }
        sp.edit().putString("fav", a.toString()).apply();
        return added;
    }

    // ------------------------------------------------------------ watchlist

    private JSONArray watchArray() {
        return prefArray("watch");
    }

    public List<JSONObject> getWatchlist(String kind) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = watchArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && kind.equals(o.optString("kind", ""))) out.add(o);
        }
        return out;
    }

    /** Adds or removes a movie / series from the watchlist. Returns true when it was added. */
    public boolean toggleWatch(String kind, String id, String name, String logo, String ext, String cat) {
        JSONArray a = watchArray();
        boolean added = true;
        JSONArray out = new JSONArray();
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (kind.equals(o.optString("kind", "")) && id.equals(o.optString("id", ""))) {
                    added = false;
                    continue;
                }
                out.put(o);
            }
            if (added) {
                JSONObject o = new JSONObject();
                o.put("kind", kind);
                o.put("id", id);
                o.put("name", name == null ? "" : name);
                o.put("logo", logo == null ? "" : logo);
                o.put("ext", ext == null ? "" : ext);
                o.put("cat", cat == null ? "" : cat);
                out.put(o);
            }
        } catch (Exception ignored) { }
        sp.edit().putString("watch", out.toString()).apply();
        return added;
    }

    // ------------------------------------------------------------ resume / progress

    private JSONObject progressMap() {
        return prefObject("progress");
    }

    private static String progressKey(String kind, String id) { return kind + ":" + id; }

    public JSONObject getProgress(String kind, String id) {
        return progressMap().optJSONObject(progressKey(kind, id));
    }

    /**
     * Saves the playback position of a movie or episode. For episodes, sid/sname
     * name the series; cat is the Xtream category id.
     */
    public void saveProgress(String kind, String id, String ext, String name, String logo, long pos, long dur, String sid, String sname, String cat) {
        if (pos < 0 || dur <= 0) return;
        try {
            JSONObject map = progressMap();
            String key = progressKey(kind, id);
            JSONObject old = map.optJSONObject(key);
            JSONObject o = new JSONObject();
            o.put("kind", kind);
            o.put("id", id);
            o.put("ext", ext == null ? "" : ext);
            o.put("name", name != null && !name.isEmpty() ? name : (old != null ? old.optString("name", "") : ""));
            o.put("logo", logo != null && !logo.isEmpty() ? logo : (old != null ? old.optString("logo", "") : ""));
            o.put("cat", cat == null ? "" : cat);
            o.put("pos", pos);
            o.put("dur", dur);
            if (sid != null && !sid.isEmpty()) o.put("sid", sid);
            if (sname != null && !sname.isEmpty()) o.put("sname", sname);
            o.put("updated", System.currentTimeMillis());
            map.put(key, o);
            sp.edit().putString("progress", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    public void removeProgress(String kind, String id) {
        try {
            JSONObject map = progressMap();
            String key = progressKey(kind, id);
            if (!map.has(key)) return;
            map.remove(key);
            sp.edit().putString("progress", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Entries of one kind ("movie" / "series"), most recently watched first. */
    public List<JSONObject> getProgressList(String kind) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject map = progressMap();
        Iterator<String> it = map.keys();
        while (it.hasNext()) {
            JSONObject o = map.optJSONObject(it.next());
            if (o != null && kind.equals(o.optString("kind", ""))) out.add(o);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.optLong("updated", 0), a.optLong("updated", 0)));
        return out;
    }

    /** Latest progress of a series (episodes are stored per episode id with "sid" = series id). */
    public JSONObject getSeriesProgress(String seriesId) {
        for (JSONObject o : getProgressList("series")) {
            if (seriesId.equals(o.optString("sid", "")) || seriesId.equals(o.optString("id", ""))) return o;
        }
        return null;
    }

    // ------------------------------------------------------------ reminders

    public List<JSONObject> getReminders() {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = prefArray("reminders");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    private void writeReminders(List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        sp.edit().putString("reminders", a.toString()).apply();
    }

    public boolean hasReminder(String cid, long s) {
        for (JSONObject o : getReminders()) {
            if (cid.equals(o.optString("cid", "")) && o.optLong("s", 0) == s) return true;
        }
        return false;
    }

    public void addReminder(JSONObject r) {
        List<JSONObject> list = getReminders();
        String cid = r.optString("cid", "");
        long s = r.optLong("s", 0);
        for (int i = list.size() - 1; i >= 0; i--) {
            JSONObject o = list.get(i);
            if (cid.equals(o.optString("cid", "")) && o.optLong("s", 0) == s) list.remove(i);
        }
        list.add(r);
        writeReminders(list);
    }

    public void removeReminder(String cid, long s) {
        List<JSONObject> list = getReminders();
        boolean changed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            JSONObject o = list.get(i);
            if (cid.equals(o.optString("cid", "")) && o.optLong("s", 0) == s) {
                list.remove(i);
                changed = true;
            }
        }
        if (changed) writeReminders(list);
    }

    // ------------------------------------------------------------ scheduled recordings

    public List<JSONObject> getScheduledRecordings() {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = prefArray("sched_rec");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        Collections.sort(out, (x, y) -> Long.compare(x.optLong("s", 0), y.optLong("s", 0)));
        return out;
    }

    public boolean hasScheduledRecording(String cid, long s) {
        for (JSONObject o : getScheduledRecordings()) {
            if (cid != null && cid.equals(o.optString("cid", "")) && o.optLong("s", 0) == s) return true;
        }
        return false;
    }

    private void writeScheduledRecordings(List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        sp.edit().putString("sched_rec", a.toString()).apply();
    }

    public void addScheduledRecording(JSONObject r) {
        List<JSONObject> list = getScheduledRecordings();
        String cid = r.optString("cid", "");
        long s = r.optLong("s", 0);
        for (int i = list.size() - 1; i >= 0; i--) {
            JSONObject o = list.get(i);
            if (cid.equals(o.optString("cid", "")) && o.optLong("s", 0) == s) list.remove(i);
        }
        list.add(r);
        writeScheduledRecordings(list);
    }

    public void removeScheduledRecording(String cid, long s) {
        List<JSONObject> list = getScheduledRecordings();
        boolean changed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            JSONObject o = list.get(i);
            if (cid != null && cid.equals(o.optString("cid", "")) && o.optLong("s", 0) == s) {
                list.remove(i);
                changed = true;
            }
        }
        if (changed) writeScheduledRecordings(list);
    }

    // ------------------------------------------------------------ device transfer (QR code)

    public static final String TRANSFER_KIND = "novatv-transfer";
    public static final int TRANSFER_VERSION = 1;

    /** Counts shown before a transfer is applied. */
    public static class TransferSummary {
        public int providers;
        public int servers;
        public int favourites;
        public int watchlist;
        public int progress;
        public int reminders;
        public int recordings;
        public int pins;
        public String device = "";
        public String appVersion = "";
    }

    /** Result of applying a transfer. */
    public static class ImportResult {
        public boolean ok;
        public boolean replaced;
        public int added;
        public int updated;
        public int skipped;
        public int total;
        public int activeIndex;
    }

    private static String cleanTransferText(String s, int max) {
        if (s == null) return "";
        String t = s.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /**
     * Complete direct-mode data for a device transfer: all providers with their servers and
     * profiles, the active provider and app settings. Never contains the maintenance-server
     * session or the device identity. The live profile of the active provider is included.
     */
    public JSONObject buildTransfer(String deviceName) {
        JSONObject out = new JSONObject();
        try {
            JSONArray raw = providersRaw();
            int ap = raw.length() == 0 ? 0 : clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
            if (raw.length() > 0) {
                stashProfile(raw, ap);
                raw = normalizeProviders(raw);
            }
            out.put("kind", TRANSFER_KIND);
            out.put("version", TRANSFER_VERSION);
            out.put("app", Config.APP_NAME);
            out.put("appVersion", Config.VERSION_NAME);
            out.put("exported", System.currentTimeMillis());
            out.put("device", cleanTransferText(deviceName, 40));
            out.put("providers", raw);
            out.put("active_provider", ap);
            JSONObject settings = new JSONObject();
            settings.put("zap_fav", isZapFavorites());
            settings.put("resume_last", isResumeLastChannel());
            JSONArray cf = new JSONArray();
            for (String c : getCountryFilter()) cf.put(c);
            settings.put("country_filter", cf);
            out.put("settings", settings);
        } catch (Exception ignored) { }
        return out;
    }

    /**
     * Checks an incoming transfer and returns a cleaned copy (valid provider shape, up to
     * 10 providers with up to 3 servers each, allowed profile keys, known settings) or null.
     */
    public static JSONObject sanitizeTransfer(JSONObject in) {
        if (in == null) return null;
        if (!TRANSFER_KIND.equals(in.optString("kind", ""))) return null;
        if (in.optInt("version", 0) != TRANSFER_VERSION) return null;
        JSONArray providers = normalizeProviders(in.optJSONArray("providers"));
        if (providers.length() == 0) return null;
        try {
            JSONObject out = new JSONObject();
            out.put("kind", TRANSFER_KIND);
            out.put("version", TRANSFER_VERSION);
            out.put("appVersion", cleanTransferText(in.optString("appVersion", ""), 20));
            out.put("device", cleanTransferText(in.optString("device", ""), 40));
            out.put("providers", providers);
            out.put("active_provider", clampIndex(in.optInt("active_provider", 0), providers.length()));
            JSONObject s = in.optJSONObject("settings");
            JSONObject clean = new JSONObject();
            clean.put("zap_fav", s != null && s.optBoolean("zap_fav", false));
            clean.put("resume_last", s != null && s.optBoolean("resume_last", false));
            JSONArray cf = new JSONArray();
            JSONArray inCf = s == null ? null : s.optJSONArray("country_filter");
            if (inCf != null) {
                for (int i = 0; i < inCf.length() && cf.length() < 200; i++) {
                    String c = inCf.optString(i, "").trim().toUpperCase(Locale.US);
                    if (c.matches("[A-Z0-9]{1,8}") && !cf.toString().contains("\"" + c + "\"")) cf.put(c);
                }
            }
            clean.put("country_filter", cf);
            out.put("settings", clean);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static int jsonArrayLen(String raw) {
        try { return new JSONArray(raw).length(); } catch (Exception e) { return 0; }
    }

    private static int jsonObjectLen(String raw) {
        try { return new JSONObject(raw).length(); } catch (Exception e) { return 0; }
    }

    /** Counts of a cleaned transfer for the confirmation dialog. */
    public static TransferSummary summarizeTransfer(JSONObject sanitized) {
        TransferSummary sum = new TransferSummary();
        if (sanitized == null) return sum;
        sum.device = sanitized.optString("device", "");
        sum.appVersion = sanitized.optString("appVersion", "");
        JSONArray ps = sanitized.optJSONArray("providers");
        if (ps == null) return sum;
        sum.providers = ps.length();
        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            JSONArray sv = p.optJSONArray("servers");
            if (sv != null) sum.servers += sv.length();
            JSONObject d = p.optJSONObject("data");
            if (d == null) continue;
            sum.favourites += jsonArrayLen(d.optString("fav", ""));
            sum.watchlist += jsonArrayLen(d.optString("watch", ""));
            sum.progress += jsonObjectLen(d.optString("progress", ""));
            sum.reminders += jsonArrayLen(d.optString("reminders", ""));
            sum.recordings += jsonArrayLen(d.optString("sched_rec", ""));
            if (!d.optString("local_pin", "").isEmpty()) sum.pins++;
        }
        return sum;
    }

    /** Index of an existing provider with the same account (same host and user name on any server). */
    private static int findMatchingProvider(JSONArray raw, JSONObject provider) {
        List<DirectServer> inc = serversFrom(provider.optJSONArray("servers"));
        for (int i = 0; i < raw.length(); i++) {
            JSONObject p = raw.optJSONObject(i);
            if (p == null) continue;
            for (DirectServer a : serversFrom(p.optJSONArray("servers"))) {
                for (DirectServer b : inc) {
                    if (a.sameAccount(b)) return i;
                }
            }
        }
        return -1;
    }

    private void applyTransferSettings(JSONObject s) {
        if (s == null) return;
        sp.edit().putBoolean("zap_fav", s.optBoolean("zap_fav", false))
                .putBoolean("resume_last", s.optBoolean("resume_last", false)).apply();
        ArrayList<String> countries = new ArrayList<>();
        JSONArray cf = s.optJSONArray("country_filter");
        if (cf != null) {
            for (int i = 0; i < cf.length() && countries.size() < 200; i++) {
                String c = cf.optString(i, "").trim().toUpperCase(Locale.US);
                if (!c.isEmpty() && !countries.contains(c)) countries.add(c);
            }
        }
        setCountryFilter(countries);
    }

    /**
     * Applies a transfer. merge = false replaces all providers, profiles and app settings.
     * merge = true keeps existing providers and their profile; matching accounts get missing
     * servers/name/profile added, unknown accounts are appended while fewer than 10 exist.
     * The caller must clear the catalog and EPG cache after a successful import.
     */
    public ImportResult importTransfer(JSONObject payload, boolean merge) {
        ImportResult res = new ImportResult();
        JSONObject clean = sanitizeTransfer(payload);
        if (clean == null) return res;
        JSONArray incoming = clean.optJSONArray("providers");
        int incomingActive = clampIndex(clean.optInt("active_provider", 0), incoming.length());
        JSONObject settings = clean.optJSONObject("settings");
        if (!merge) {
            clearProfileKeys();
            clearAccountInfo();
            int active = clampIndex(incomingActive, incoming.length());
            restoreProfile(incoming, active);
            writeProviders(incoming, active);
            applyTransferSettings(settings);
            sp.edit().putString("mode", MODE_DIRECT).remove("token").apply();
            res.ok = true;
            res.replaced = true;
            res.added = incoming.length();
            res.total = incoming.length();
            res.activeIndex = active;
            return res;
        }
        JSONArray raw = providersRaw();
        int oldActive = raw.length() == 0 ? -1 : clampIndex(sp.getInt("xt_active_provider", 0), raw.length());
        boolean hadProviders = raw.length() > 0;
        if (hadProviders) stashProfile(raw, oldActive);
        for (int i = 0; i < incoming.length(); i++) {
            JSONObject ip = incoming.optJSONObject(i);
            if (ip == null) continue;
            int match = findMatchingProvider(raw, ip);
            if (match >= 0) {
                JSONObject local = raw.optJSONObject(match);
                if (local == null) continue;
                try {
                    List<DirectServer> merged = serversFrom(local.optJSONArray("servers"));
                    for (DirectServer ns : serversFrom(ip.optJSONArray("servers"))) {
                        boolean known = false;
                        for (DirectServer ls : merged) {
                            if (ls.sameAccount(ns)) { known = true; break; }
                        }
                        if (!known && merged.size() < MAX_DIRECT_SERVERS) merged.add(ns);
                    }
                    local.put("servers", serversToJson(merged));
                    local.put("active", clampIndex(local.optInt("active", 0), merged.size()));
                    if (local.optString("name", "").trim().isEmpty()) {
                        local.put("name", cleanProviderName(ip.optString("name", "")));
                    }
                    if (local.optJSONObject("data") == null) {
                        JSONObject d = cleanProfileData(ip.optJSONObject("data"));
                        if (d.length() > 0) local.put("data", d);
                    }
                    raw.put(match, local);
                    res.updated++;
                } catch (Exception ignored) {
                    res.skipped++;
                }
            } else {
                if (raw.length() >= MAX_PROVIDERS) {
                    res.skipped++;
                    continue;
                }
                raw.put(ip);
                res.added++;
            }
        }
        int active;
        if (!hadProviders) {
            active = 0;
            JSONObject incActive = incoming.optJSONObject(incomingActive);
            if (incActive != null) {
                int m = findMatchingProvider(raw, incActive);
                if (m >= 0) active = m;
            }
            clearProfileKeys();
            clearAccountInfo();
            restoreProfile(raw, active);
            applyTransferSettings(settings);
            res.replaced = true;
        } else {
            active = oldActive;
            restoreProfile(raw, active);
        }
        writeProviders(raw, active);
        sp.edit().putString("mode", MODE_DIRECT).remove("token").apply();
        res.ok = true;
        res.total = raw.length();
        res.activeIndex = active;
        return res;
    }

    // ------------------------------------------------------------ backup (export / import)

    private JSONArray prefArray(String key) {
        try {
            return new JSONArray(sp.getString(key, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private JSONObject prefObject(String key) {
        try {
            return new JSONObject(sp.getString(key, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** User data for a backup file: favourites, watchlist, progress, reminders, local hidden categories. Never the PIN. */
    public JSONObject exportBackup() {
        JSONObject o = new JSONObject();
        try {
            o.put("app", Config.APP_NAME);
            o.put("version", Config.VERSION_NAME);
            o.put("exported", System.currentTimeMillis());
            o.put("favorites", prefArray("fav"));
            o.put("watchlist", prefArray("watch"));
            o.put("progress", prefObject("progress"));
            o.put("reminders", prefArray("reminders"));
            o.put("local_hidden", prefArray("local_hidden"));
        } catch (Exception ignored) { }
        return o;
    }

    /**
     * Restores a backup made by exportBackup(). Only keys present in the file are replaced.
     * Returns the counts of favourites, watchlist entries, progress entries and reminders.
     */
    public int[] importBackup(JSONObject o, boolean importHidden) {
        int[] counts = new int[4];
        if (o == null) return counts;
        SharedPreferences.Editor ed = sp.edit();
        JSONArray fav = o.optJSONArray("favorites");
        if (fav != null) {
            ed.putString("fav", fav.toString());
            counts[0] = fav.length();
        }
        JSONArray watch = o.optJSONArray("watchlist");
        if (watch != null) {
            ed.putString("watch", watch.toString());
            counts[1] = watch.length();
        }
        JSONObject prog = o.optJSONObject("progress");
        if (prog != null) {
            ed.putString("progress", prog.toString());
            counts[2] = prog.length();
        }
        JSONArray rem = o.optJSONArray("reminders");
        if (rem != null) {
            ed.putString("reminders", rem.toString());
            counts[3] = rem.length();
        }
        JSONArray hid = o.optJSONArray("local_hidden");
        if (hid != null && importHidden) ed.putString("local_hidden", hid.toString());
        ed.apply();
        return counts;
    }

    // ------------------------------------------------------------ misc

    public int getSkippedUpdate() { return sp.getInt("skip_update", 0); }
    public void setSkippedUpdate(int code) { sp.edit().putInt("skip_update", code).apply(); }

    public String getGuideChannel() { return sp.getString("guide_ch", ""); }
    public void setGuideChannel(String id) { sp.edit().putString("guide_ch", id == null ? "" : id).apply(); }

    /** Last selected category of a tab (0 = Live, 1 = Filme, 2 = Serien), remembered across restarts. */
    public String getSelectedCategory(int tab) {
        return sp.getString("sel_cat_" + tab, "");
    }

    public void setSelectedCategory(int tab, String catId) {
        sp.edit().putString("sel_cat_" + tab, catId == null ? "" : catId).apply();
    }

    /** When true, zapping in the player uses the favourites list whenever the current channel is a favourite. */
    public boolean isZapFavorites() { return sp.getBoolean("zap_fav", false); }
    public void setZapFavorites(boolean v) { sp.edit().putBoolean("zap_fav", v).apply(); }

    /** Country/language codes to show in Live, Filme and Serien (empty = all). */
    public List<String> getCountryFilter() {
        ArrayList<String> out = new ArrayList<>();
        String raw = sp.getString("country_filter", "[]");
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                String c = a.optString(i, "").trim().toUpperCase(java.util.Locale.US);
                if (!c.isEmpty() && !out.contains(c)) out.add(c);
            }
        } catch (Exception ignored) { }
        return out;
    }

    public void setCountryFilter(List<String> countries) {
        JSONArray a = new JSONArray();
        if (countries != null) {
            for (String c : countries) {
                if (c != null && !c.trim().isEmpty() && a.length() < 200) a.put(c.trim().toUpperCase(java.util.Locale.US));
            }
        }
        sp.edit().putString("country_filter", a.toString()).apply();
    }

    /** Update address for the direct mode (version.json or base folder). */
    public String getUpdateUrl() { return sp.getString("update_url", ""); }

    /** True once the user saved or cleared the update address; missing = use Config.UPDATE_URL. */
    public boolean hasUpdateUrlSetting() { return sp.contains("update_url"); }

    /** Empty string saved explicitly switches the automatic update check off. */
    public void setUpdateUrl(String v) { sp.edit().putString("update_url", v == null ? "" : v).apply(); }

    /** Restores the built-in default update address (Config.UPDATE_URL). */
    public void clearUpdateUrl() { sp.edit().remove("update_url").apply(); }

    /** When true, the app opens the last watched live channel when it starts. */
    public boolean isResumeLastChannel() { return sp.getBoolean("resume_last", false); }
    public void setResumeLastChannel(boolean v) { sp.edit().putBoolean("resume_last", v).apply(); }

    /** Last watched live channel (id, name, logo, cat) or null. */
    public JSONObject getLastChannel() {
        String raw = sp.getString("last_ch", "");
        if (raw.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(raw);
            return o.optString("id", "").isEmpty() ? null : o;
        } catch (Exception e) {
            return null;
        }
    }

    public void setLastChannel(String id, String name, String logo, String cat) {
        if (id == null || id.isEmpty()) return;
        String n = name == null ? "" : name;
        String l = logo == null ? "" : logo;
        String c = cat == null ? "" : cat;
        JSONObject old = getLastChannel();
        if (old != null && id.equals(old.optString("id", "")) && n.equals(old.optString("name", ""))
                && l.equals(old.optString("logo", "")) && c.equals(old.optString("cat", ""))) return;
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", n);
            o.put("logo", l);
            o.put("cat", c);
            sp.edit().putString("last_ch", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Day (yyyyMMdd) on which the expiry warning was last shown. */
    public String getExpiryWarnDay() { return sp.getString("expiry_warn_day", ""); }
    public void setExpiryWarnDay(String day) { sp.edit().putString("expiry_warn_day", day == null ? "" : day).apply(); }

    // ---------------------------------------------------------------- language, theme, recordings

    public String getAppLang() { return sp.getString("app_lang", ""); }

    public void setAppLang(String code) { sp.edit().putString("app_lang", code == null ? "" : code).apply(); }

    public String getUiTheme() { return sp.getString("ui_theme", "auto"); }

    public void setUiTheme(String value) {
        String v = value == null ? "auto" : value;
        if (!"light".equals(v) && !"dark".equals(v)) v = "auto";
        sp.edit().putString("ui_theme", v).apply();
    }

    private static int clampRecBuffer(int s) {
        return (s == 30 || s == 60 || s == 120 || s == 300) ? s : 0;
    }

    public int getRecPre() { return clampRecBuffer(sp.getInt("rec_pre", 0)); }

    public void setRecPre(int seconds) { sp.edit().putInt("rec_pre", clampRecBuffer(seconds)).apply(); }

    public int getRecPost() { return clampRecBuffer(sp.getInt("rec_post", 0)); }

    public void setRecPost(int seconds) { sp.edit().putInt("rec_post", clampRecBuffer(seconds)).apply(); }

    public String getPlayerAspect() {
        String v = sp.getString("player_aspect", "original");
        return ("16:9".equals(v) || "4:3".equals(v) || "fill".equals(v)) ? v : "original";
    }

    public void setPlayerAspect(String value) {
        String v = value == null ? "original" : value;
        if (!"16:9".equals(v) && !"4:3".equals(v) && !"fill".equals(v)) v = "original";
        sp.edit().putString("player_aspect", v).apply();
    }
}
