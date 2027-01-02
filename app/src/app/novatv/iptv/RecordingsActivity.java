package app.novatv.iptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Lists planned recordings, finished recordings and the running one; select plays (or opens the plan). */
public class RecordingsActivity extends BaseActivity {
    private static final int REQ_EXPORT = 501;

    /** Either a File (recording) or a JSONObject (planned recording). */
    private final List<Object> items = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ListView list;
    private TextView tvEmpty;
    private TextView tvStorage;
    private File pendingExport;
    private RecAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recordings);
        if (savedInstanceState != null) {
            String pending = savedInstanceState.getString("pendingExport");
            if (pending != null && !pending.isEmpty()) pendingExport = new File(pending);
        }
        findViewById(R.id.btnRecBack).setOnClickListener(v -> finish());
        list = findViewById(R.id.recList);
        tvEmpty = findViewById(R.id.tvRecEmpty);
        tvStorage = findViewById(R.id.tvRecStorage);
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
                Toast.makeText(this, Loc.s(R.string.m_this_recording_is_still_running_stop), Toast.LENGTH_LONG).show();
                return true;
            }
            showRecordingMenu(f);
            return true;
        });
    }

    private void showRecordingMenu(final File f) {
        new AlertDialog.Builder(this)
                .setTitle(prettyName(f.getName()))
                .setItems(new String[]{Loc.s(R.string.rec_action_export), Loc.s(R.string.m_delete)}, (d, which) -> {
                    if (which == 0) startExport(f);
                    else confirmDeleteFile(f);
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void startExport(File f) {
        pendingExport = f;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("video/*");
        i.putExtra(Intent.EXTRA_TITLE, f.getName());
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (ActivityNotFoundException e) {
            pendingExport = null;
            Toast.makeText(this, Loc.s(R.string.rec_export_no_picker), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            pendingExport = null;
            Toast.makeText(this, Loc.s(R.string.rec_export_failed), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT) return;
        final File src = pendingExport;
        pendingExport = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || src == null) return;
        final Uri dst = data.getData();
        io.execute(() -> {
            boolean ok = false;
            InputStream in = null;
            OutputStream out = null;
            try {
                in = new FileInputStream(src);
                out = getContentResolver().openOutputStream(dst);
                if (out == null) throw new java.io.IOException("no stream");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
                ok = true;
            } catch (Throwable ignored) { }
            finally {
                try { if (in != null) in.close(); } catch (Throwable ignored) { }
                try { if (out != null) out.close(); } catch (Throwable ignored) { }
            }
            final boolean done = ok;
            ui.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(RecordingsActivity.this, Loc.s(done ? R.string.rec_export_done : R.string.rec_export_failed), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void confirmDeleteFile(final File f) {
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_delete_recording_2))
                .setMessage(prettyName(f.getName()) + "\n" + sizeText(f.length()))
                .setPositiveButton(Loc.s(R.string.m_delete), (d, w) -> {
                    if (f.delete()) Toast.makeText(this, Loc.s(R.string.m_deleted), Toast.LENGTH_SHORT).show();
                    reload();
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
    }

    private void confirmDeleteScheduled(final JSONObject r) {
        final String cid = r.optString("cid", "");
        final long s = r.optLong("s", 0);
        String title = r.optString("title", "");
        String cname = r.optString("cname", "");
        String head = title.isEmpty() ? cname : title + (cname.isEmpty() ? "" : "\n" + cname);
        String msg = head + "\n" + timeRange(r.optLong("s", 0), r.optLong("e", 0));
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_delete_scheduled_recording))
                .setMessage(msg)
                .setPositiveButton(Loc.s(R.string.m_delete), (d, w) -> {
                    ScheduledRecordings.remove(this, cid, s);
                    Toast.makeText(this, Loc.s(R.string.m_scheduled_recording_deleted), Toast.LENGTH_SHORT).show();
                    reload();
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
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
        if (tvStorage != null) {
            String info;
            if (dir == null) {
                info = Loc.s(R.string.rec_storage_unavailable);
            } else {
                String free;
                try {
                    android.os.StatFs sf = new android.os.StatFs(dir.getAbsolutePath());
                    free = android.text.format.Formatter.formatShortFileSize(this, sf.getAvailableBytes());
                } catch (Throwable t) {
                    free = "—";
                }
                info = Loc.s(R.string.rec_storage_free, dir.getAbsolutePath(), free);
            }
            tvStorage.setText(info);
        }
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
        if (bytes >= 1024L * 1024L) return String.format(Loc.locale(), "%.1f MB", bytes / (1024.0 * 1024.0));
        return Math.max(0, bytes / 1024) + " KB";
    }

    private static String timeRange(long s, long e) {
        Locale loc = Loc.locale();
        String day = new SimpleDateFormat(Loc.s(R.string.m_mmm_d_hh_mm), loc).format(new Date(s));
        String end = new SimpleDateFormat("HH:mm", loc).format(new Date(e));
        return day + " – " + end + Loc.s(R.string.m_text_3);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingExport != null) outState.putString("pendingExport", pendingExport.getAbsolutePath());
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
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
                info.setText(Loc.s(R.string.m_scheduled) + cname + " · " + timeRange(r.optLong("s", 0), r.optLong("e", 0)));
                return v;
            }
            File f = (File) item;
            name.setText(prettyName(f.getName()));
            boolean running = RecordingService.isRecording() && f.equals(RecordingService.recordingFile());
            String date = new SimpleDateFormat(Loc.s(R.string.m_mmm_d_yyyy_hh_mm), Loc.locale()).format(new Date(f.lastModified()));
            info.setText((running ? Loc.s(R.string.m_running) : Loc.s(R.string.m_recording_4)) + date + " · " + sizeText(f.length()));
            return v;
        }
    }
}
