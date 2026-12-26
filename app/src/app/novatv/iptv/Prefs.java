package app.novatv.iptv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Small persistent store (SharedPreferences). */
public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("novatv", Context.MODE_PRIVATE);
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

    /** Maximum number of direct provider logins (same provider, one active at a time). */
    public static final int MAX_DIRECT_SERVERS = 3;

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

        public boolean sameAccount(DirectServer o) {
            return o != null && host.equals(o.host) && user.equals(o.user) && pass.equals(o.pass);
        }
    }

    private static int clampDirectIndex(int idx, int count) {
        if (count <= 0) return 0;
        return idx < 0 || idx >= count ? 0 : idx;
    }

    /** All saved direct logins. Older app versions stored only one login (xt_host/xt_user/xt_pass). */
    public List<DirectServer> getDirectServers() {
        List<DirectServer> out = new ArrayList<>();
        String raw = sp.getString("xt_servers", "");
        if (!raw.isEmpty()) {
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length() && out.size() < MAX_DIRECT_SERVERS; i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o == null) continue;
                    DirectServer s = new DirectServer(o.optString("host", ""), o.optString("user", ""), o.optString("pass", ""));
                    if (s.isComplete()) out.add(s);
                }
            } catch (Exception ignored) { }
            return out;
        }
        DirectServer legacy = new DirectServer(sp.getString("xt_host", ""), sp.getString("xt_user", ""), sp.getString("xt_pass", ""));
        if (legacy.isComplete()) out.add(legacy);
        return out;
    }

    /** Index of the active direct server (0 = preferred, clamped to the saved servers). */
    public int getDirectActiveIndex() {
        return clampDirectIndex(sp.getInt("xt_active", 0), getDirectServers().size());
    }

    /** Switches the active direct server. Returns true when the index actually changed. */
    public boolean setDirectActiveIndex(int idx) {
        List<DirectServer> servers = getDirectServers();
        if (servers.isEmpty()) return false;
        int clamped = clampDirectIndex(idx, servers.size());
        boolean changed = clamped != getDirectActiveIndex();
        DirectServer s = servers.get(clamped);
        sp.edit().putInt("xt_active", clamped)
                .putString("xt_host", s.host)
                .putString("xt_user", s.user)
                .putString("xt_pass", s.pass)
                .apply();
        return changed;
    }

    private static String directServersJson(List<DirectServer> servers) {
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
        return a.toString();
    }

    /** Saves up to three direct logins on this device and drops server-mode session data. */
    public void saveDirectServers(List<DirectServer> servers, int active) {
        saveDirectServers(servers, active, false);
    }

    /**
     * Saves up to three direct logins. With keepLocal the device settings of the same account
     * (PIN, hidden categories, last channel, expiry info) stay; a new account starts clean.
     */
    public void saveDirectServers(List<DirectServer> servers, int active, boolean keepLocal) {
        List<DirectServer> clean = new ArrayList<>();
        if (servers != null) {
            for (DirectServer s : servers) {
                if (s != null && s.isComplete() && clean.size() < MAX_DIRECT_SERVERS) clean.add(s);
            }
        }
        int idx = clampDirectIndex(active, clean.size());
        android.content.SharedPreferences.Editor e = sp.edit()
                .putString("mode", MODE_DIRECT)
                .putString("xt_servers", directServersJson(clean))
                .putInt("xt_active", idx)
                .putString("xt_host", clean.isEmpty() ? "" : clean.get(idx).host)
                .putString("xt_user", clean.isEmpty() ? "" : clean.get(idx).user)
                .putString("xt_pass", clean.isEmpty() ? "" : clean.get(idx).pass)
                .putString("token", "");
        if (!keepLocal) {
            e.putString("status", "")
                    .putString("pin", "")
                    .putString("hidden", "[]")
                    .putString("devname", "")
                    .putString("expires", "")
                    .remove("last_ch");
        }
        e.apply();
    }

    public void clearDirect() {
        sp.edit().putString("xt_servers", "[]")
                .remove("xt_active")
                .putString("xt_host", "")
                .putString("xt_user", "")
                .putString("xt_pass", "")
                .putString("status", "")
                .putString("devname", "")
                .putString("expires", "")
                .remove("last_ch")
                .apply();
    }

    public String getDirectHost() {
        List<DirectServer> l = getDirectServers();
        return l.isEmpty() ? "" : l.get(clampDirectIndex(sp.getInt("xt_active", 0), l.size())).host;
    }

    public String getDirectUser() {
        List<DirectServer> l = getDirectServers();
        return l.isEmpty() ? "" : l.get(clampDirectIndex(sp.getInt("xt_active", 0), l.size())).user;
    }

    public String getDirectPass() {
        List<DirectServer> l = getDirectServers();
        return l.isEmpty() ? "" : l.get(clampDirectIndex(sp.getInt("xt_active", 0), l.size())).pass;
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
                if (!s.isEmpty()) out.add(s);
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
    public int[] importBackup(JSONObject o) {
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
        if (hid != null) ed.putString("local_hidden", hid.toString());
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
}
