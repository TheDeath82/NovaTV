package app.novatv.iptv;

import android.app.Application;
import android.content.Context;

/** Application class: prepares the shared texts and applies the chosen language/theme resources. */
public class NovaApp extends Application {
    @Override
    protected void attachBaseContext(Context base) {
        Loc.init(base);
        super.attachBaseContext(Loc.wrap(base, false));
    }
}
