package app.novatv.iptv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Starts a planned recording when its programme begins. */
public class ScheduledRecordingReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String cid = intent.getStringExtra("cid");
        if (cid == null || cid.isEmpty()) return;
        String cname = intent.getStringExtra("cname");
        String title = intent.getStringExtra("title");
        long s = intent.getLongExtra("s", 0);
        long e = intent.getLongExtra("e", 0);
        if (cname == null) cname = "";
        if (title == null) title = "";
        Prefs prefs = new Prefs(context);
        prefs.removeScheduledRecording(cid, s);
        long now = System.currentTimeMillis();
        if (e <= now) return;
        if (RecordingService.isRecording()) {
            RecordingService.notifyNotStarted(context);
            try {
                Toast.makeText(context, Loc.s(R.string.m_scheduled_recording_not_started_a_re), Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) { }
            return;
        }
        try {
            Api api = new Api(context);
            String url = api.streamUrl("live", cid, "ts");
            String fallback = api.streamUrl("live", cid, "m3u8");
            String label = cname + (title.isEmpty() ? "" : " – " + title);
            int postMs = new Prefs(context).getRecPost() * 1000;
            long endMs = e <= 0 ? 0 : e + postMs;
            RecordingService.start(context, url, fallback, label, endMs);
        } catch (Throwable t) {
            RecordingService.notifyStartFailed(context);
            try {
                Toast.makeText(context, Loc.s(R.string.m_scheduled_recording_could_not_be_sta), Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) { }
        }
    }
}
