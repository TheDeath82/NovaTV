package app.novatv.iptv;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * In-app update: reads download/version.json from the own server, downloads the APK
 * and hands it to the Android package installer (no external storage needed).
 */
public final class UpdateManager {
    private static final String ACTION_RESULT = "app.novatv.iptv.action.INSTALL_RESULT";
    private static final int REQ_INSTALL = 9001;

    private static ProgressDialog progressDialog;

    private UpdateManager() { }

    /** Closes the update progress dialog (e.g. when the activity ends). */
    public static void dismissProgress() {
        ProgressDialog p = progressDialog;
        progressDialog = null;
        if (p != null) {
            try { if (p.isShowing()) p.dismiss(); } catch (Throwable ignored) { }
        }
    }

    /** Reads a version.json from a full URL (own server or direct mode with its own update address). */
    public static JSONObject fetchLatestUrl(String jsonUrl) throws Exception {
        String txt = Api.fetchText(jsonUrl, 8000, 15000);
        return new JSONObject(txt);
    }

    public static boolean canInstall(Context ctx) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                return ctx.getPackageManager().canRequestPackageInstalls();
            } catch (Throwable t) {
                return true;
            }
        }
        return true;
    }

    public static void openInstallSettings(Activity a) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Throwable ignored) { }
        }
    }

    public static void downloadAndInstall(final Activity act, final String apkUrl, final String sha256) {
        final Context app = act.getApplicationContext();
        if (!canInstall(act)) {
            openInstallSettings(act);
            Toast.makeText(app, Loc.s(R.string.m_please_allow_novatv_to_install_apps), Toast.LENGTH_LONG).show();
            return;
        }
        dismissProgress();
        final ProgressDialog pd = new ProgressDialog(act);
        progressDialog = pd;
        pd.setTitle(Loc.s(R.string.m_downloading_update));
        pd.setMessage(Loc.s(R.string.m_please_wait));
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setIndeterminate(true);
        pd.setCancelable(false);
        try { pd.show(); } catch (Throwable ignored) { }

        new Thread(() -> {
            PackageInstaller.Session session = null;
            BroadcastReceiver recv = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(apkUrl).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", Config.APP_NAME + "/" + Config.VERSION_NAME);
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                // URLConnection.getContentLengthLong() needs Android 7.0, so read the header directly.
                long total = -1;
                String len = c.getHeaderField("Content-Length");
                if (len != null) {
                    try { total = Long.parseLong(len.trim()); } catch (NumberFormatException ignored) { }
                }
                MessageDigest md = MessageDigest.getInstance("SHA-256");

                PackageInstaller pi = app.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (total > 0) sp.setSize(total);
                int sid = pi.createSession(sp);
                session = pi.openSession(sid);

                InputStream in = c.getInputStream();
                OutputStream out = session.openWrite("novatv.apk", 0, total > 0 ? total : -1);
                byte[] buf = new byte[16384];
                long done = 0;
                int lastPct = -1;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        final int pct = (int) (done * 100 / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            act.runOnUiThread(() -> {
                                try {
                                    pd.setIndeterminate(false);
                                    pd.setProgress(pct);
                                } catch (Throwable ignored) { }
                            });
                        }
                    }
                }
                out.flush();
                session.fsync(out);
                out.close();
                in.close();
                c.disconnect();

                String got = hex(md.digest());
                if (sha256 != null && !sha256.isEmpty() && !sha256.equalsIgnoreCase(got)) {
                    throw new IOException(Loc.s(R.string.m_file_checksum_does_not_match));
                }

                recv = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        try { context.getApplicationContext().unregisterReceiver(this); } catch (Throwable ignored) { }
                        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                        final boolean pending = status == PackageInstaller.STATUS_PENDING_USER_ACTION;
                        if (pending) {
                            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                            if (confirm != null) {
                                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                try { context.startActivity(confirm); } catch (Throwable t) {
                                    Toast.makeText(app, Loc.s(R.string.m_could_not_open_the_installer), Toast.LENGTH_LONG).show();
                                }
                            }
                        }
                        act.runOnUiThread(() -> {
                            dismissProgress();
                            if (status == PackageInstaller.STATUS_SUCCESS) {
                                Toast.makeText(app, Loc.s(R.string.m_installing_update), Toast.LENGTH_LONG).show();
                            } else if (!pending) {
                                Toast.makeText(app, Loc.s(R.string.m_update_failed) + (msg != null && !msg.isEmpty() ? ": " + msg : ""), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                };
                IntentFilter f = new IntentFilter(ACTION_RESULT);
                // Registered on the application context: the install result also arrives after a rotation.
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(recv, f, Context.RECEIVER_NOT_EXPORTED);
                else app.registerReceiver(recv, f);

                Intent res = new Intent(ACTION_RESULT).setPackage(app.getPackageName());
                int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) piFlags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent pend = PendingIntent.getBroadcast(app, REQ_INSTALL, res, piFlags);
                session.commit(pend.getIntentSender());
                session.close();
                session = null;
            } catch (final Exception e) {
                if (recv != null) {
                    try { app.unregisterReceiver(recv); } catch (Throwable ignored) { }
                }
                if (session != null) {
                    try { session.abandon(); } catch (Throwable ignored) { }
                }
                act.runOnUiThread(() -> {
                    dismissProgress();
                    String detail = e.getMessage();
                    Toast.makeText(app, Loc.s(R.string.m_update_failed_2) + (detail == null ? "" : detail), Toast.LENGTH_LONG).show();
                });
            }
        }, "novatv-update").start();
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }
}
