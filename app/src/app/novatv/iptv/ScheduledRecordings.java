package app.novatv.iptv;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONObject;

import java.util.List;

/** Schedules and cancels planned recordings (start at programme begin, stop at programme end). */
public final class ScheduledRecordings {
    public static final String ACTION_RECORD = "app.novatv.iptv.action.SCHED_RECORD";

    private ScheduledRecordings() { }

    public static void add(Context ctx, String cid, String cname, String title, long s, long e) {
        Prefs prefs = new Prefs(ctx);
        try {
            JSONObject r = new JSONObject();
            r.put("cid", cid);
            r.put("cname", cname == null ? "" : cname);
            r.put("title", title == null ? "" : title);
            r.put("s", s);
            r.put("e", e);
            prefs.addScheduledRecording(r);
            schedule(ctx, r);
        } catch (Exception ignored) { }
    }

    public static void remove(Context ctx, String cid, long s) {
        Prefs prefs = new Prefs(ctx);
        prefs.removeScheduledRecording(cid, s);
        cancel(ctx, cid, s);
    }

    public static void schedule(Context ctx, JSONObject r) {
        long s = r.optLong("s", 0);
        long e = r.optLong("e", 0);
        long now = System.currentTimeMillis();
        if (e <= now) return;
        int preMs = new Prefs(ctx).getRecPre() * 1000;
        long trigger = Math.max(now + 2000, s - preMs);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        String cid = r.optString("cid", "");
        PendingIntent pi = pendingIntent(ctx, cid, s, r);
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                // Exact alarms need a user grant on Android 12+; otherwise use an inexact wake-up.
                if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            } else if (Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } catch (Throwable t) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
            } catch (Throwable ignored) { }
        }
    }

    /** Android 12+: true while the user has not yet allowed exact alarms for NovaTV. */
    public static boolean needsExactAlarmPermission(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            return am != null && !am.canScheduleExactAlarms();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Opens the system page where exact alarms ("Wecker und Erinnerungen") can be allowed. */
    public static void openExactAlarmSettings(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) { }
    }

    public static void cancel(Context ctx, String channelId, long s) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(pendingIntent(ctx, channelId, s, new JSONObject()));
    }

    /** Re-arms stored planned recordings after a reboot or an app update and drops finished ones. */
    public static void rescheduleAll(Context ctx) {
        Prefs prefs = new Prefs(ctx);
        long now = System.currentTimeMillis();
        List<JSONObject> list = prefs.getScheduledRecordings();
        for (JSONObject r : list) {
            if (r.optLong("e", 0) > now) schedule(ctx, r);
            else prefs.removeScheduledRecording(r.optString("cid", ""), r.optLong("s", 0));
        }
    }

    private static PendingIntent pendingIntent(Context ctx, String cid, long s, JSONObject r) {
        Intent i = new Intent(ctx, ScheduledRecordingReceiver.class);
        i.setAction(ACTION_RECORD);
        i.setData(Uri.parse("novatv://schedrec/" + Uri.encode(cid == null ? "" : cid) + "/" + s));
        i.putExtra("cid", cid == null ? "" : cid);
        i.putExtra("cname", r.optString("cname", ""));
        i.putExtra("title", r.optString("title", ""));
        i.putExtra("s", s);
        i.putExtra("e", r.optLong("e", 0));
        return PendingIntent.getBroadcast(ctx, (("rec_" + cid) + "_" + s).hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
