package app.novatv.iptv;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Data models and Xtream Codes JSON parsing helpers. */
public final class Models {
    private Models() { }

    public static class Category {
        public String id;
        public String name;
        public Category() { }
        public Category(String id, String name) { this.id = id; this.name = name; }
    }

    public static class LiveChannel {
        public String id;
        public String name;
        public String logo;
        /** Xtream category id (used to hide locked categories). */
        public String catId = "";
        public String epgId = "";
        /** Days of catch-up (tv_archive_duration), 0 when the provider offers none. */
        public int archiveDays = 0;
        /** Order number in the local catalog (for fast next/previous zapping). */
        public int ord = 0;
    }

    public static class Programme {
        public long s;
        public long e;
        public String title = "";
        public String desc = "";
        public String cat = "";
    }

    public static class Tile {
        public String id;
        public String name;
        public String sub;
        public String logo;
        public String ext;
        public String kind; // live | movie | series
        /** Xtream category id (used to hide locked categories). */
        public String cat = "";
        /** Start time (ms) of the guide programme when kind = "epg" (guide search results). */
        public long progStart;
        /** Order number in the local catalog (used for keyset paging). */
        public int ord = 0;
        public LiveChannel live;
    }

    public static class Episode {
        public String id;
        public String label;
        public String ext;
    }

    public static String optString(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            if (o.has(k) && !o.isNull(k)) {
                String v = o.optString(k, "").trim();
                if (!v.isEmpty() && !"null".equalsIgnoreCase(v)) return v;
            }
        }
        return "";
    }

    public static List<Category> parseCategories(JSONArray a) {
        List<Category> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String id = optString(o, "category_id", "id");
            String name = optString(o, "category_name", "name");
            if (id.isEmpty()) continue;
            out.add(new Category(id, name.isEmpty() ? "Kategorie " + id : name));
        }
        return out;
    }

    private static boolean inCategory(JSONObject o, String filter) {
        if (filter == null || filter.isEmpty() || filter.startsWith("__")) return true;
        String cid = optString(o, "category_id");
        return cid.isEmpty() || cid.equals(filter);
    }

    public static List<Tile> parseLive(JSONArray a, String filter) {
        List<Tile> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (!inCategory(o, filter)) continue;
            String id = optString(o, "stream_id", "id");
            if (id.isEmpty()) continue;
            Tile t = new Tile();
            t.id = id;
            t.name = optString(o, "name");
            if (t.name.isEmpty()) t.name = "Sender " + id;
            t.logo = optString(o, "stream_icon", "icon");
            t.kind = "live";
            t.ext = "ts";
            t.sub = "";
            t.cat = optString(o, "category_id");
            LiveChannel lc = new LiveChannel();
            lc.id = id;
            lc.name = t.name;
            lc.logo = t.logo;
            lc.catId = t.cat;
            lc.epgId = optString(o, "epg_channel_id");
            String arch = optString(o, "tv_archive");
            if ("1".equals(arch) || "true".equalsIgnoreCase(arch)) {
                try {
                    lc.archiveDays = Integer.parseInt(optString(o, "tv_archive_duration"));
                } catch (Exception ignored) { }
            }
            t.live = lc;
            out.add(t);
        }
        return out;
    }

    public static List<Tile> parseVod(JSONArray a, String filter) {
        List<Tile> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (!inCategory(o, filter)) continue;
            String id = optString(o, "stream_id", "id");
            if (id.isEmpty()) continue;
            Tile t = new Tile();
            t.id = id;
            t.name = optString(o, "name");
            if (t.name.isEmpty()) t.name = "Film " + id;
            t.logo = optString(o, "stream_icon", "icon");
            t.kind = "movie";
            t.cat = optString(o, "category_id");
            t.ext = optString(o, "container_extension");
            if (t.ext.isEmpty()) t.ext = "mp4";
            String rating = optString(o, "rating");
            if ("0".equals(rating) || "0.0".equals(rating)) rating = "";
            t.sub = rating.isEmpty() ? "" : "★ " + rating;
            out.add(t);
        }
        return out;
    }

    public static List<Tile> parseSeries(JSONArray a, String filter) {
        List<Tile> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (!inCategory(o, filter)) continue;
            String id = optString(o, "series_id", "id");
            if (id.isEmpty()) continue;
            Tile t = new Tile();
            t.id = id;
            t.name = optString(o, "name");
            if (t.name.isEmpty()) t.name = "Serie " + id;
            t.logo = optString(o, "cover", "stream_icon");
            t.kind = "series";
            t.cat = optString(o, "category_id");
            t.ext = "";
            String rating = optString(o, "rating");
            if ("0".equals(rating) || "0.0".equals(rating)) rating = "";
            String rel = optString(o, "releaseDate", "year");
            String year = rel.length() >= 4 ? rel.substring(0, 4) : rel;
            StringBuilder sub = new StringBuilder();
            if (!rating.isEmpty()) sub.append("★ ").append(rating);
            if (!year.isEmpty() && year.matches("\\d{4}")) {
                if (sub.length() > 0) sub.append(" · ");
                sub.append(year);
            }
            t.sub = sub.toString();
            out.add(t);
        }
        return out;
    }

    public static List<Episode> parseEpisodes(JSONObject root) {
        List<Episode> out = new ArrayList<>();
        JSONObject eps = root == null ? null : root.optJSONObject("episodes");
        if (eps == null) return out;
        JSONArray names = eps.names();
        if (names == null) return out;
        List<String> seasonKeys = new ArrayList<>();
        for (int i = 0; i < names.length(); i++) seasonKeys.add(names.optString(i, ""));
        Collections.sort(seasonKeys, (a, b) -> {
            try { return Integer.compare(Integer.parseInt(a.trim()), Integer.parseInt(b.trim())); }
            catch (Exception e) { return a.compareTo(b); }
        });
        for (String key : seasonKeys) {
            JSONArray arr = eps.optJSONArray(key);
            if (arr == null) continue;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject e = arr.optJSONObject(i);
                if (e == null) continue;
                String id = optString(e, "id", "stream_id");
                if (id.isEmpty()) continue;
                String epNum = optString(e, "episode_num", "episode");
                String season = optString(e, "season");
                if (season.isEmpty()) season = key;
                String title = optString(e, "title", "name");
                String ext = optString(e, "container_extension");
                if (ext.isEmpty()) ext = "mp4";
                String numStr = epNum;
                try {
                    double d = Double.parseDouble(epNum);
                    if (d == Math.floor(d)) numStr = String.valueOf((int) d);
                } catch (Exception ignored) { }
                if (numStr.isEmpty()) numStr = String.valueOf(i + 1);
                StringBuilder label = new StringBuilder();
                label.append("Staffel ").append(season).append(" · Folge ").append(numStr);
                if (!title.isEmpty()) label.append(" · ").append(title);
                Episode ep = new Episode();
                ep.id = id;
                ep.ext = ext;
                ep.label = label.toString();
                out.add(ep);
            }
        }
        return out;
    }

    /** Parses the "channels" object of epg.php: {"101":[{"s":..,"e":..,"t":..,"d":..,"c":..}]}. */
    public static List<Programme> parseProgrammes(JSONObject channelsObj, String channelId) {
        List<Programme> out = new ArrayList<>();
        if (channelsObj == null || channelId == null) return out;
        JSONArray arr = channelsObj.optJSONArray(channelId);
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            // The server sends unix seconds; the app works with milliseconds.
            long s = o.optLong("s", 0);
            long e = o.optLong("e", 0);
            if (s > 0 && s < 100000000000L) s *= 1000L;
            if (e > 0 && e < 100000000000L) e *= 1000L;
            if (e <= s) continue;
            Programme p = new Programme();
            p.s = s;
            p.e = e;
            p.title = optString(o, "t", "title");
            if (p.title.isEmpty()) p.title = "Ohne Titel";
            p.desc = optString(o, "d", "desc");
            p.cat = optString(o, "c", "category");
            out.add(p);
        }
        Collections.sort(out, (a, b) -> Long.compare(a.s, b.s));
        return out;
    }

    /** EPG titles are often base64 encoded. Decode them only when the result is valid UTF-8 text. */
    public static String decodeMaybeBase64(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() >= 8 && t.matches("^[A-Za-z0-9+/=\\s]+$")) {
            try {
                byte[] b = Base64.decode(t, Base64.DEFAULT);
                String d = decodeUtf8Strict(b);
                if (d != null) {
                    d = d.trim();
                    if (!d.isEmpty() && d.length() < 300 && isPrintable(d)) return d;
                }
            } catch (Throwable ignored) { }
        }
        return t;
    }

    /** Returns the decoded text, or null when the bytes are not valid UTF-8. */
    private static String decodeUtf8Strict(byte[] b) {
        try {
            CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return dec.decode(ByteBuffer.wrap(b)).toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isPrintable(String d) {
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (c < 32 && c != '\n' && c != '\r' && c != '\t') return false;
        }
        return true;
    }
}
