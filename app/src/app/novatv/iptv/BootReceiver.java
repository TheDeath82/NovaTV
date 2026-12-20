package app.novatv.iptv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-arms saved programme reminders and planned recordings after a reboot or an app update. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            try {
                Reminders.rescheduleAll(context);
            } catch (Throwable ignored) { }
            try {
                ScheduledRecordings.rescheduleAll(context);
            } catch (Throwable ignored) { }
        }
    }
}
