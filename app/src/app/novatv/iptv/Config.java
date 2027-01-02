package app.novatv.iptv;

/** Central build configuration. */
public final class Config {
    public static final String APP_NAME = "NovaTV";
    public static final String VERSION_NAME = "2.11.0";

    /**
     * Secret for the device-bound password. Must be identical to PEPPER in server/config.php.
     * Change it to your own random value and rebuild the APK if you want a private variant.
     */
    public static final String PEPPER = "e3b0c9f2a7d14b6c9a51f0d2c7e84b3a";

    /** Optional default server base URL, e.g. "https://example.com/iptv". Users can also type it in the app. */
    public static final String DEFAULT_SERVER_URL = "";

    /**
     * Default update address for the direct mode (no maintenance server): the latest GitHub release
     * of NovaTV. It points to version.json and the APK next to it. The app checks it at start;
     * users can change the address or switch the check off in Konto (clearing the field).
     */
    public static final String UPDATE_URL = "https://github.com/TheDeath82/NovaTV/releases/latest/download/version.json";

    /** Alphabet without ambiguous characters (0/O, 1/I). 32 characters = 5 bit per character. */
    public static final String PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private Config() { }
}
