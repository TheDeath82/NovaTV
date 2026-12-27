package app.novatv.iptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lists planned recordings, finished recordings and the running one; select plays (or opens the plan). */
public class RecordingsActivity extends Activity {
    /** Either a File (recording) or a JSONObject (planned recording). */
    private final List<Object> items = new ArrayList<>();
    private ListView list;
    private TextView tvEmpty;
    private RecAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recordings);
        findViewById(R.id.btnRecBack).setOnClickListener(v -> finish());
        list = findViewById(R.id.recList);
        tvEmpty = findViewById(R.id.tvRecEmpty);
        adapter = new RecAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= items.size()) return;
            Object item = items.get(position);
            if (item instanceof JSONObject) {
                confirmDeleteScheduled((JSONObject) item);
                return;
            }
            File f = (File) item;
            Intent i = new Intent(this, PlayerActivity.class);
            i.putExtra(PlayerActivity.EXTRA_KIND, "local");
            i.putExtra(PlayerActivity.EXTRA_PATH, f.getAbsolutePath());
            i.putExtra(PlayerActivity.EXTRA_TITLE, prettyName(f.getName()));
            startActivity(i);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= items.size()) return false;
            Object item = items.get(position);
            if (item instanceof JSONObject) {
                confirmDeleteScheduled((JSONObject) item);
                return true;
            }
            final File f = (File) item;
            if (RecordingService.isRecording() && f.equals(RecordingService.recordingFile())) {
                Toast.makeText(this, Loc.t("Diese Aufnahme läuft noch. Beende sie zuerst im Player.", "This recording is still running. Stop it in the player first."), Toast.LENGTH_LONG).show();
                return true;
            }
            new AlertDialog.Builder(this)
                    .setTitle(Loc.t("Aufnahme löschen?", "Delete recording?"))
                    .setMessage(prettyName(f.getName()) + "\n" + sizeText(f.length()))
                    .setPositiveButton(Loc.t("Löschen", "Delete"), (d, w) -> {
                        if (f.delete()) Toast.makeText(this, Loc.t("Gelöscht.", "Deleted."), Toast.LENGTH_SHORT).show();
                        reload();
                    })
                    .setNegativeButton(Loc.t("Abbrechen", "Cancel"), null)
                    .show();
            return true;
        });
    }

    private void confirmDeleteScheduled(final JSONObject r) {
        final String cid = r.optString("cid", "");
        final long s = r.optLong("s", 0);
        String title = r.optString("title", "");
        String cname = r.optString("cname", "");
        String msg = (title.isEmpty() ? cname : title) + "\n" + cname + "\n"
                + timeRange(r.optLong("s", 0), r.optLong("e", 0));
        new AlertDialog.Builder(this)
                .setTitle(Loc.t("Geplante Aufnahme löschen?", "Delete scheduled recording?"))
                .setMessage(msg)
                .setPositiveButton(Loc.t("Löschen", "Delete"), (d, w) -> {
                    ScheduledRecordings.remove(this, cid, s);
                    Toast.makeText(this, Loc.t("Geplante Aufnahme gelöscht.", "Scheduled recording deleted."), Toast.LENGTH_SHORT).show();
                    reload();
                })
                .setNegativeButton(Loc.t("Abbrechen", "Cancel"), null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        items.clear();
        for (JSONObject r : new Prefs(this).getScheduledRecordings()) {
            if (r.optLong("e", 0) > System.currentTimeMillis()) items.add(r);
        }
        File dir = RecordingService.recordingsDir(this);
        File current = RecordingService.recordingFile();
        if (dir != null && dir.isDirectory()) {
            File[] fs = dir.listFiles((d, n) -> n.endsWith(".ts") || n.endsWith(".mp4"));
            if (fs != null) {
                List<File> files = new ArrayList<>();
                for (File f : fs) {
                    if (f.length() > 0 || f.equals(current)) files.add(f);
                }
                // Finished recordings: newest first (planned recordings stay on top).
                Collections.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                items.addAll(files);
            }
        }
        adapter.notifyDataSetChanged();
        boolean empty = items.isEmpty();
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private static String prettyName(String name) {
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        return base.replace('_', ' ');
    }

    private static String sizeText(long bytes) {
        if (bytes >= 1024L * 1024L) return String.format(Locale.GERMANY, "%.1f MB", bytes / (1024.0 * 1024.0));
        return Math.max(0, bytes / 1024) + " KB";
    }

    private static String timeRange(long s, long e) {
        Locale loc = Loc.german() ? Locale.GERMANY : Locale.US;
        String day = new SimpleDateFormat(Loc.t("dd.MM., HH:mm", "MMM d, HH:mm"), loc).format(new Date(s));
        String end = new SimpleDateFormat("HH:mm", loc).format(new Date(e));
        return day + " – " + end + Loc.t(" Uhr", "");
    }

    private class RecAdapter extends BaseAdapter {
        @Override
        public int getCount() { return items.size(); }

        @Override
        public Object getItem(int position) { return items.get(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = LayoutInflater.from(RecordingsActivity.this).inflate(R.layout.item_recording, parent, false);
            TextView name = v.findViewById(R.id.tvRecName);
            TextView info = v.findViewById(R.id.tvRecInfo);
            Object item = items.get(position);
            if (item instanceof JSONObject) {
                JSONObject r = (JSONObject) item;
                String title = r.optString("title", "");
                String cname = r.optString("cname", "");
                name.setText(title.isEmpty() ? cname : title);
                info.setText(Loc.t("Geplant · ", "Scheduled · ") + cname + " · " + timeRange(r.optLong("s", 0), r.optLong("e", 0)));
                return v;
            }
            File f = (File) item;
            name.setText(prettyName(f.getName()));
            boolean running = RecordingService.isRecording() && f.equals(RecordingService.recordingFile());
            String date = new SimpleDateFormat(Loc.t("dd.MM.yyyy, HH:mm", "MMM d, yyyy, HH:mm"), Loc.german() ? Locale.GERMANY : Locale.US).format(new Date(f.lastModified()));
            info.setText((running ? Loc.t("● Läuft gerade · ", "● Running · ") : Loc.t("Aufnahme · ", "Recording · ")) + date + " · " + sizeText(f.length()));
            return v;
        }
    }
}
