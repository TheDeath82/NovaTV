package app.novatv.iptv;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Maintenance-server screen: shows the device MAC address and the unique device
 * password, registers the device on the own server and waits until the
 * administrator approves it. Reached from the start screen or via novatv://setup links.
 */
public class ServerActivationActivity extends Activity {
    private static final int POLL_PENDING_MS = 4000;
    private static final int POLL_EXPIRED_MS = 10000;

    private Prefs prefs;
    private Api api;
    private EditText etServer;
    private TextView tvMac;
    private TextView tvPassword;
    private TextView tvStatusTitle;
    private TextView tvStatus;
    private ProgressBar progress;
    private Button btnConnect;
    private Button btnOffline;
    private Button btnCopy;
    private Button btnDirect;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    private String mac = "";
    private String password = "";
    private boolean busy = false;
    private boolean pending = false;
    private boolean destroyed = false;
    private boolean autoStarted = false;

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && pending) doActivate(true);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_server_activation);
        prefs = new Prefs(this);
        api = new Api(this);

        etServer = findViewById(R.id.etServer);
        tvMac = findViewById(R.id.tvMac);
        tvPassword = findViewById(R.id.tvPassword);
        tvStatusTitle = findViewById(R.id.tvStatusTitle);
        tvStatus = findViewById(R.id.tvStatus);
        progress = findViewById(R.id.progress);
        btnConnect = findViewById(R.id.btnConnect);
        btnOffline = findViewById(R.id.btnOffline);
        btnCopy = findViewById(R.id.btnCopy);
        btnDirect = findViewById(R.id.btnDirect);

        // Keep the card compact on large screens (TV / tablet).
        float density = getResources().getDisplayMetrics().density;
        int screenWdp = (int) (getResources().getDisplayMetrics().widthPixels / density);
        if (screenWdp > 640) {
            View card = findViewById(R.id.card);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.width = Math.round(560 * density);
            card.setLayoutParams(lp);
        }

        String savedMac = prefs.getMac();
        String savedPw = prefs.getPassword();
        if (DeviceIdentity.normalizeMac(savedMac) != null && !savedPw.isEmpty()) {
            setIdentity(savedMac, savedPw);
        } else {
            tvMac.setText("…");
            exec.execute(() -> {
                final String m = DeviceIdentity.getMac(getApplicationContext());
                final String p = DeviceIdentity.derivePassword(m);
                prefs.setIdentity(m, p);
                ui.post(() -> {
                    if (destroyed) return;
                    setIdentity(m, p);
                    maybeAutoStart();
                });
            });
        }

        String srv = prefs.getServer();
        if (srv.isEmpty()) srv = Config.DEFAULT_SERVER_URL;
        etServer.setText(srv);

        btnCopy.setOnClickListener(v -> copyIdentity());
        applySetupLink(getIntent());

        btnConnect.setOnClickListener(v -> {
            String base = Api.normalizeBase(etServer.getText().toString());
            if (base.isEmpty()) {
                showStatus(Loc.t("Server-Adresse fehlt", "Server address missing"), Loc.t("Bitte die Adresse deines Servers eingeben, z. B. https://dein-server.de/iptv", "Please enter your server address, e.g. https://your-server.com/iptv"), false, R.color.warn);
                return;
            }
            etServer.setText(base);
            prefs.setServer(base);
            pending = false;
            ui.removeCallbacks(pollTask);
            doActivate(false);
        });

        btnOffline.setOnClickListener(v -> {
            if (!prefs.getToken().isEmpty()) {
                startActivity(new Intent(this, MainActivity.class));
                finish();
            }
        });
        btnOffline.setVisibility(prefs.getToken().isEmpty() ? View.GONE : View.VISIBLE);

        btnDirect.setOnClickListener(v -> {
            Intent i = new Intent(this, ActivationActivity.class);
            i.putExtra(ActivationActivity.EXTRA_EDIT, true);
            startActivity(i);
            finish();
        });

        if (!mac.isEmpty()) maybeAutoStart();
    }

    private void setIdentity(String m, String p) {
        mac = m;
        password = p;
        tvMac.setText(m);
        tvPassword.setText(p);
    }

    private void maybeAutoStart() {
        if (autoStarted || mac.isEmpty()) return;
        String base = Api.normalizeBase(etServer.getText().toString());
        if (base.isEmpty()) return;
        autoStarted = true;
        prefs.setServer(base);
        doActivate(true);
    }

    private void doActivate(final boolean silent) {
        if (busy || mac.isEmpty() || destroyed) return;
        final String base = Api.normalizeBase(etServer.getText().toString());
        if (base.isEmpty()) {
            showStatus(Loc.t("Server-Adresse fehlt", "Server address missing"), Loc.t("Bitte die Adresse deines Servers eingeben.", "Please enter your server address."), false, R.color.warn);
            return;
        }
        ui.removeCallbacks(pollTask);
        busy = true;
        if (!silent) showStatus(Loc.t("Verbinde …", "Connecting …"), Loc.t("Kontakt zum Server: ", "Contacting server: ") + base, true, R.color.accent);
        exec.execute(() -> {
            try {
                final JSONObject r = api.activate(base, mac, password);
                ui.post(() -> {
                    if (destroyed) return;
                    busy = false;
                    progress.setVisibility(View.GONE);
                    handleActivate(base, r);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed) return;
                    busy = false;
                    progress.setVisibility(View.GONE);
                    handleError(e, silent);
                });
            }
        });
    }

    private void handleActivate(String base, JSONObject r) {
        // The server answered (pending, active or blocked): this device now uses the maintenance server.
        prefs.setMode(Prefs.MODE_SERVER);
        String status = r.optString("status", "");
        String msg = r.optString("message", "");
        if ("active".equals(status)) {
            pending = false;
            String token = r.optString("token", "");
            if (token.isEmpty()) {
                showStatus(Loc.t("Fehler", "Error"), Loc.t("Der Server hat kein Sitzungs-Token geliefert.", "The server did not return a session token."), false, R.color.danger);
                return;
            }
            prefs.saveSession(base, token, r.optString("name", ""), "active", r.optString("expires", ""));
            prefs.setDevicePolicy(r.optString("pin", ""), r.optJSONArray("hidden_cats"));
            Api.clearCache(getApplicationContext());
            btnOffline.setVisibility(View.GONE);
            showStatus(Loc.t("Freigegeben", "Unlocked"), msg.isEmpty() ? Loc.t("Das Gerät ist freigeschaltet. Viel Spaß mit ", "This device is unlocked. Enjoy ") + Config.APP_NAME + "!" : msg, false, R.color.ok);
            ui.postDelayed(() -> {
                if (!destroyed && !isFinishing()) {
                    openMain();
                }
            }, 600);
        } else if ("pending".equals(status)) {
            pending = true;
            prefs.clearToken();
            btnOffline.setVisibility(View.GONE);
            showStatus(Loc.t("Warte auf Freigabe", "Waiting for approval"),
                    msg.isEmpty() ? Loc.t("Das Gerät ist beim Server bekannt. Gib deinem Administrator MAC-Adresse und Passwort. Die App prüft automatisch, sobald du freigeschaltet bist.", "This device is known to the server. Give your administrator the MAC address and password. The app checks automatically as soon as you are approved.") : msg,
                    false, R.color.warn);
            ui.removeCallbacks(pollTask);
            ui.postDelayed(pollTask, POLL_PENDING_MS);
        } else if ("expired".equals(status)) {
            pending = true;
            prefs.clearToken();
            btnOffline.setVisibility(View.GONE);
            showStatus(Loc.t("Abgelaufen", "Expired"),
                    msg.isEmpty() ? Loc.t("Die Freigabe für dieses Gerät ist abgelaufen. Bitte den Administrator verlängern lassen.", "The approval for this device has expired. Ask the administrator to extend it.") : msg,
                    false, R.color.warn);
            ui.removeCallbacks(pollTask);
            ui.postDelayed(pollTask, POLL_EXPIRED_MS);
        } else if ("blocked".equals(status)) {
            pending = false;
            prefs.clearToken();
            btnOffline.setVisibility(View.GONE);
            showStatus(Loc.t("Gesperrt", "Blocked"), msg.isEmpty() ? Loc.t("Dieses Gerät wurde gesperrt. Wende dich an deinen Administrator.", "This device has been blocked. Contact your administrator.") : msg, false, R.color.danger);
        } else {
            pending = false;
            showStatus(Loc.t("Hinweis", "Notice"), msg.isEmpty() ? Loc.t("Unerwartete Antwort vom Server.", "Unexpected answer from the server.") : msg, false, R.color.warn);
        }
    }

    private void openMain() {
        Intent m = new Intent(this, MainActivity.class);
        m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(m);
        finish();
    }

    private void handleError(Exception e, boolean silent) {
        if (silent && pending) {
            // Temporary problem while waiting: keep polling.
            ui.postDelayed(pollTask, POLL_PENDING_MS + 4000);
            return;
        }
        pending = false;
        String msg;
        if (e instanceof Api.ApiException) {
            Api.ApiException ae = (Api.ApiException) e;
            if ("password_mismatch".equals(ae.code) || "bad_password".equals(ae.code)) {
                msg = Loc.t("Der Server hat das Passwort dieses Geräts abgelehnt. App und Server müssen denselben PEPPER-Wert verwenden.", "The server rejected this device's password. App and server must use the same PEPPER value.");
            } else {
                msg = ae.getMessage();
            }
        } else {
            msg = Loc.t("Server nicht erreichbar. Prüfe die Adresse und deine Internetverbindung.\n(", "Server not reachable. Check the address and your internet connection.\n(") + e.getMessage() + ")";
        }
        btnOffline.setVisibility(prefs.getToken().isEmpty() ? View.GONE : View.VISIBLE);
        showStatus(Loc.t("Keine Verbindung", "No connection"), msg, false, R.color.danger);
    }

    /** Handles novatv://setup?server=... links (shared by the administrator via messenger). */
    private void applySetupLink(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        Uri data = intent.getData();
        if (!"novatv".equalsIgnoreCase(data.getScheme()) || !"setup".equalsIgnoreCase(data.getHost())) return;
        String srv = data.getQueryParameter("server");
        if (srv == null || srv.trim().isEmpty()) return;
        String base = Api.normalizeBase(srv);
        if (base.isEmpty()) return;
        String prev = prefs.getServer();
        if (!base.equals(prev)) {
            prefs.clearToken();
            prefs.setServer(base);
            autoStarted = false;
            pending = false;
            ui.removeCallbacks(pollTask);
        }
        prefs.setMode(Prefs.MODE_SERVER);
        etServer.setText(base);
        if (!mac.isEmpty()) {
            showStatus(Loc.t("Server aus Link übernommen", "Server taken from link"), base, false, R.color.accent);
            maybeAutoStart();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applySetupLink(intent);
    }

    private void copyIdentity() {
        String base = Api.normalizeBase(etServer.getText().toString());
        String txt = Config.APP_NAME + " – " + Loc.t("Geräte-Code", "Device code") + "\n" + Loc.t("Server: ", "Server: ") + base + "\nMAC: " + mac + "\n" + Loc.t("Passwort: ", "Password: ") + password;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("NovaTV", txt));
                Toast.makeText(this, Loc.t("MAC, Passwort und Server kopiert.", "MAC, password and server copied."), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) { }
    }

    private void showStatus(String title, String msg, boolean spinning, int colorRes) {
        tvStatusTitle.setText(title);
        tvStatusTitle.setTextColor(getResources().getColor(colorRes));
        tvStatus.setText(msg);
        progress.setVisibility(spinning ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pending && !busy) {
            ui.removeCallbacks(pollTask);
            ui.postDelayed(pollTask, POLL_PENDING_MS);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(pollTask);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacks(pollTask);
        exec.shutdownNow();
        super.onDestroy();
    }
}
