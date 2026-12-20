package app.novatv.iptv;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

import java.util.List;

/** Schedules and cancels programme reminders (5 minutes before start). */
public final class Reminders {
    public static final String ACTION_REMIND = "app.novatv.iptv.action.REMIND";
    private static final long LEAD_MS = 5 * 60 * 1000L;

    private Reminders() { }

    public static void add(Context ctx, String channelId, String channelName, String title, long s, long e) {
        Prefs prefs = new Prefs(ctx);
        try {
            JSONObject r = new JSONObject();
            r.put("cid", channelId);
            r.put("cname", channelName == null ? "" : channelName);
            r.put("title", title == null ? "" : title);
            r.put("s", s);
            r.put("e", e);
            prefs.addReminder(r);
            schedule(ctx, r);
        } catch (Exception ignored) { }
    }

    public static void remove(Context ctx, String channelId, long s) {
        Prefs prefs = new Prefs(ctx);
        prefs.removeReminder(channelId, s);
        cancel(ctx, channelId, s);
    }

    public static void schedule(Context ctx, JSONObject r) {
        long s = r.optLong("s", 0);
        long e = r.optLong("e", 0);
        long now = System.currentTimeMillis();
        if (e <= now) return;
        long trigger = Math.max(now + 2000, s - LEAD_MS);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pendingIntent(ctx, r.optString("cid", ""), s, r);
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } catch (Throwable t) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
            } catch (Throwable ignored) { }
        }
    }

    public static void cancel(Context ctx, String channelId, long s) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(pendingIntent(ctx, channelId, s, new JSONObject()));
    }

    /** Re-arms stored reminders after a reboot or an app update. */
    public static void rescheduleAll(Context ctx) {
        Prefs prefs = new Prefs(ctx);
        long now = System.currentTimeMillis();
        List<JSONObject> list = prefs.getReminders();
        for (JSONObject r : list) {
            if (r.optLong("e", 0) > now) {
                schedule(ctx, r);
            } else {
                prefs.removeReminder(r.optString("cid", ""), r.optLong("s", 0));
            }
        }
    }

    private static PendingIntent pendingIntent(Context ctx, String cid, long s, JSONObject r) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.setAction(ACTION_REMIND);
        i.setData(Uri.parse("novatv://reminder/" + Uri.encode(cid == null ? "" : cid) + "/" + s));
        i.putExtra("cid", cid == null ? "" : cid);
        i.putExtra("cname", r.optString("cname", ""));
        i.putExtra("title", r.optString("title", ""));
        i.putExtra("s", s);
        i.putExtra("e", r.optLong("e", 0));
        return PendingIntent.getBroadcast(ctx, ((cid == null ? "" : cid) + "_" + s).hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
