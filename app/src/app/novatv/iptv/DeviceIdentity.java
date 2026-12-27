package app.novatv.iptv;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;

import java.io.FileInputStream;
import java.net.NetworkInterface;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Device identity: a MAC-like hardware address and a password derived from it.
 * The same algorithm is implemented in server/config.php (device_password()).
 */
public final class DeviceIdentity {
    private DeviceIdentity() { }

    /** Returns a valid, normalised MAC address or null. */
    public static String normalizeMac(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase(Locale.US).replace('-', ':');
        if (!s.matches("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")) return null;
        if (s.equals("00:00:00:00:00:00") || s.equals("02:00:00:00:00:00")) return null;
        return s;
    }

    /**
     * Derives the unique device password: HMAC-SHA256(PEPPER, "novatv|MAC|v1"),
     * first 40 bits mapped to 8 characters of PASSWORD_ALPHABET, formatted XXXX-XXXX.
     */
    public static String derivePassword(String macAddress) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(Config.PEPPER.getBytes("UTF-8"), "HmacSHA256"));
            byte[] d = hmac.doFinal(("novatv|" + macAddress + "|v1").getBytes("UTF-8"));
            int acc = 0;
            int bits = 0;
            StringBuilder code = new StringBuilder();
            for (int i = 0; i < d.length && code.length() < 8; i++) {
                acc = (acc << 8) | (d[i] & 0xFF);
                bits += 8;
                while (bits >= 5 && code.length() < 8) {
                    bits -= 5;
                    code.append(Config.PASSWORD_ALPHABET.charAt((acc >> bits) & 31));
                }
            }
            String c = code.toString();
            return c.substring(0, 4) + "-" + c.substring(4);
        } catch (Exception e) {
            throw new IllegalStateException(Loc.t("Passwort konnte nicht erzeugt werden", "Password could not be created"), e);
        }
    }

    /** Reads the device MAC address. Falls back to a stable pseudo MAC derived from ANDROID_ID. */
    public static String getMac(Context ctx) {
        String m = fromInterfaces();
        if (m != null) return m;

        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null) {
                    m = normalizeMac(wi.getMacAddress());
                    if (m != null) return m;
                }
            }
        } catch (Throwable ignored) { }

        String[] names = {"wlan0", "eth0", "wlan1", "eth1"};
        for (String n : names) {
            try {
                FileInputStream in = new FileInputStream("/sys/class/net/" + n + "/address");
                byte[] buf = new byte[64];
                int len = in.read(buf);
                in.close();
                if (len > 0) {
                    m = normalizeMac(new String(buf, 0, len, "UTF-8"));
                    if (m != null) return m;
                }
            } catch (Throwable ignored) { }
        }

        String aid = "unknown";
        try {
            String v = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (v != null && !v.isEmpty()) aid = v;
        } catch (Throwable ignored) { }
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("novatv-device|" + aid).getBytes("UTF-8"));
            return String.format(Locale.US, "02:%02X:%02X:%02X:%02X:%02X",
                    h[0] & 0xFF, h[1] & 0xFF, h[2] & 0xFF, h[3] & 0xFF, h[4] & 0xFF);
        } catch (Exception e) {
            return "02:00:00:00:00:01";
        }
    }

    private static String fromInterfaces() {
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            if (en == null) return null;
            for (NetworkInterface ni : Collections.list(en)) {
                try {
                    if (ni.isLoopback() || ni.isVirtual() || !ni.isUp()) continue;
                    String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                    if (!(name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en")
                            || name.startsWith("ap") || name.startsWith("sw"))) continue;
                    byte[] hw = ni.getHardwareAddress();
                    if (hw == null || hw.length != 6) continue;
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < 6; i++) {
                        if (i > 0) sb.append(':');
                        sb.append(String.format(Locale.US, "%02X", hw[i] & 0xFF));
                    }
                    String m = normalizeMac(sb.toString());
                    if (m != null) return m;
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
