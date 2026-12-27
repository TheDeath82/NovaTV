package app.novatv.iptv;

import java.util.Locale;

/**
 * Small translation helper. The app follows the Android system language:
 * German ("de", including de-AT/de-CH) shows German, every other language shows English.
 * Layout texts use res/values (English base) and res/values-de (German).
 */
public final class Loc {
    private Loc() { }

    /** True when the device system language is German. */
    public static boolean german() {
        String lang = Locale.getDefault().getLanguage();
        return "de".equalsIgnoreCase(lang);
    }

    /** Returns the German text on German systems and the English text otherwise. */
    public static String t(String de, String en) {
        return german() ? de : en;
    }
}
