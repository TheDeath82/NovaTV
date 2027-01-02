package app.novatv.iptv;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Calendar;
import java.util.Locale;

/**
 * Language and theme helper for NovaTV.
 * Texts live in the res/values-xx/strings.xml files, generated from tools/i18n/strings.tsv.
 * The app language is chosen in the account screen (system language or one of 11 languages).
 */
public final class Loc {
    private static final String[] LANGS = {"de", "en", "es", "tr", "fr", "it", "pt", "nl", "pl", "ru", "el"};
    private static Context app;
    private static Context textCtx;
    private static String textLang;

    private Loc() { }

    /** Called once from NovaApp.onCreate with the wrapped application context. */
    static void init(Context ctx) {
        app = ctx;
    }

    public static boolean supported(String code) {
        if (code == null || code.isEmpty()) return false;
        for (String l : LANGS) {
            if (l.equals(code)) return true;
        }
        return false;
    }

    public static String[] languages() {
        return new String[]{"", "de", "en", "es", "tr", "fr", "it", "pt", "nl", "pl", "ru", "el"};
    }

    private static String resolveLang(String pref) {
        if (supported(pref)) return pref;
        String sys = Locale.getDefault().getLanguage();
        return supported(sys) ? sys : "en";
    }

    /** Language code used for requests (Accept-Language) and date formatting. */
    public static String lang() {
        String pref = app == null ? "" : new Prefs(app).getAppLang();
        return resolveLang(pref);
    }

    public static Locale locale() {
        String l = lang();
        if ("pt".equals(l)) return new Locale("pt", "PT");
        return new Locale(l);
    }

    /** Text from the shared table in the selected app language. */
    public static String s(int resId, Object... args) {
        if (app == null) return "";
        try {
            Context c = textContext();
            if (args == null || args.length == 0) return c.getString(resId);
            return c.getString(resId, args);
        } catch (Throwable t) {
            return "";
        }
    }

    /** Localized context for texts, refreshed when the chosen language changes. */
    private static synchronized Context textContext() {
        String code = lang();
        if (textCtx == null || !code.equals(textLang)) {
            Configuration cfg = new Configuration(app.getResources().getConfiguration());
            cfg.setLocale("pt".equals(code) ? new Locale("pt", "PT") : new Locale(code));
            textCtx = app.createConfigurationContext(cfg);
            textLang = code;
        }
        return textCtx;
    }

    /** True when the dark (OLED black) surface must be used right now. */
    public static boolean isDark(Context base) {
        String theme = new Prefs(base).getUiTheme();
        if ("dark".equals(theme)) return true;
        if ("light".equals(theme)) return false;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour >= 19 || hour < 7;
    }

    /**
     * Wraps a context with the selected app language and the light or dark (OLED) resources.
     * forceDark keeps the player dark even when the app surface is light.
     */
    public static Context wrap(Context base, boolean forceDark) {
        if (base == null) return null;
        try {
            Configuration cfg = new Configuration(base.getResources().getConfiguration());
            String pref = new Prefs(base).getAppLang();
            String code = resolveLang(pref);
            cfg.setLocale("pt".equals(code) ? new Locale("pt", "PT") : new Locale(code));
            boolean dark = forceDark || isDark(base);
            int mode = dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
            cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | mode;
            return base.createConfigurationContext(cfg);
        } catch (Throwable t) {
            return base;
        }
    }
}
