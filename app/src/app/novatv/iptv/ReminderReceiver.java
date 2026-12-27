package app.novatv.iptv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Shows the reminder notification and opens the channel when it is tapped. */
public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String cid = intent.getStringExtra("cid");
        if (cid == null || cid.isEmpty()) return;
        String cname = intent.getStringExtra("cname");
        String title = intent.getStringExtra("title");
        long s = intent.getLongExtra("s", 0);
        if (cname == null) cname = "";
        if (title == null || title.isEmpty()) title = cname;
        try {
            new Prefs(context).removeReminder(cid, s);
        } catch (Throwable ignored) { }

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, Loc.t("Erinnerungen", "Reminders"), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription(Loc.t("Erinnerungen an Sendungen im TV-Guide", "Reminders for TV guide programmes"));
            nm.createNotificationChannel(ch);
        }

        Intent open = new Intent(context, PlayerActivity.class);
        open.putExtra(PlayerActivity.EXTRA_KIND, "live");
        open.putExtra(PlayerActivity.EXTRA_ID, cid);
        open.putExtra(PlayerActivity.EXTRA_TITLE, cname);
        open.putExtra(PlayerActivity.EXTRA_EXT, "ts");
        open.putExtra(PlayerActivity.EXTRA_CAT, PlayerActivity.CAT_ALL);
        // A reminder opens outside MainActivity, so the parental lock must stay active while zapping.
        open.putExtra(PlayerActivity.EXTRA_LOCKED, true);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int req = 7000 + ((cid + s).hashCode() & 0xFFFF);
        PendingIntent pi = PendingIntent.getActivity(context, req, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String when = new SimpleDateFormat("HH:mm", Loc.german() ? Locale.GERMANY : Locale.US).format(new Date(s));
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(context, CHANNEL_ID);
        else b = new Notification.Builder(context);
        b.setSmallIcon(R.drawable.ic_tv)
                .setContentTitle(Loc.t("Gleich: ", "Starting soon: ") + title)
                .setContentText(cname + Loc.t(" · Beginn " + when + " Uhr", " · Starts at " + when))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setCategory(Notification.CATEGORY_REMINDER);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
        try {
            nm.notify((cid + "_" + s).hashCode(), b.build());
        } catch (Throwable ignored) { }
    }
}
