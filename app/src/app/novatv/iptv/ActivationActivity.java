package app.novatv.iptv;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Start screen: direct IPTV login like TiviMate. Up to three servers of the same provider
 * (host, user name and password each) are entered once and stored only on this device.
 * The app always uses exactly one server; if it fails, the next saved server is used.
 * The own maintenance server (device approval) stays available as a second option.
 */
public class ActivationActivity extends Activity {
    /** True when the form must be shown even if a direct login is already saved (Konto > Zugang ändern). */
    public static final String EXTRA_EDIT = "edit";
    /** Message shown on the form after the saved access was rejected. */
    public static final String EXTRA_ERROR = "error";

    private Prefs prefs;
    private final EditText[] etHosts = new EditText[3];
    private final EditText[] etUsers = new EditText[3];
    private final EditText[] etPasses = new EditText[3];
    private View[] fields;
    private TextView tvStatusTitle;
    private TextView tvStatus;
    private ProgressBar progress;
    private Button btnLogin;
    private Button btnServer;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private boolean busy = false;
    private boolean destroyed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        Intent it = getIntent();

        // Setup links of the maintenance server (novatv://setup?server=...) open the server screen.
        if (isSetupLink(it)) {
            openServerScreen(it.getData());
            return;
        }

        boolean edit = it != null && it.getBooleanExtra(EXTRA_EDIT, false);
        String error = it == null ? null : it.getStringExtra(EXTRA_ERROR);
        if (!edit && error == null) {
            if (prefs.isDirect() && prefs.hasDirectCreds()) {
                openMain();
                return;
            }
            if (prefs.isServer()) {
                startActivity(new Intent(this, ServerActivationActivity.class));
                finish();
                return;
            }
        }

        setContentView(R.layout.activity_activation);
        int[] hostIds = {R.id.etHost, R.id.etHost2, R.id.etHost3};
        int[] userIds = {R.id.etUser, R.id.etUser2, R.id.etUser3};
        int[] passIds = {R.id.etPass, R.id.etPass2, R.id.etPass3};
        for (int i = 0; i < 3; i++) {
            etHosts[i] = findViewById(hostIds[i]);
            etUsers[i] = findViewById(userIds[i]);
            etPasses[i] = findViewById(passIds[i]);
        }
        tvStatusTitle = findViewById(R.id.tvStatusTitle);
        tvStatus = findViewById(R.id.tvStatus);
        progress = findViewById(R.id.progress);
        btnLogin = findViewById(R.id.btnLogin);
        btnServer = findViewById(R.id.btnServer);

        // Keep the card compact on large screens (TV / tablet).
        float density = getResources().getDisplayMetrics().density;
        int screenWdp = (int) (getResources().getDisplayMetrics().widthPixels / density);
        if (screenWdp > 640) {
            View card = findViewById(R.id.card);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.width = Math.round(560 * density);
            card.setLayoutParams(lp);
        }

        List<Prefs.DirectServer> saved = prefs.getDirectServers();
        for (int i = 0; i < saved.size() && i < 3; i++) {
            etHosts[i].setText(saved.get(i).host);
            etUsers[i].setText(saved.get(i).user);
            etPasses[i].setText(saved.get(i).pass);
        }
        if (error != null && !error.trim().isEmpty()) {
            showStatus("Nicht angemeldet", error, false, R.color.warn);
        } else if (edit && prefs.hasDirectCreds()) {
            showStatus("Zugang ändern", "Bis zu drei Server ändern und neu anmelden. Leere Ersatz-Server bleiben ungenutzt.", false, R.color.accent);
        }

        fields = new View[]{
                etHosts[0], etUsers[0], etPasses[0],
                etHosts[1], etUsers[1], etPasses[1],
                etHosts[2], etUsers[2], etPasses[2],
                btnLogin, btnServer
        };
        // TV remote: EditText swallows Up/Down for cursor movement, so wire the focus path explicitly.
        for (int i = 0; i < fields.length; i++) {
            final int pos = i;
            fields[i].setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && pos < fields.length - 1) {
                    fields[pos + 1].requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP && pos > 0) {
                    fields[pos - 1].requestFocus();
                    return true;
                }
                return false;
            });
        }
        for (int i = 0; i < 9; i++) {
            final int pos = i;
            ((EditText) fields[i]).setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (pos == 8) doLogin();
                    else fields[pos + 1].requestFocus();
                    return true;
                }
                if (actionId == EditorInfo.IME_ACTION_NEXT) {
                    fields[pos + 1].requestFocus();
                    return true;
                }
                return false;
            });
        }

        btnLogin.setOnClickListener(v -> doLogin());
        btnServer.setOnClickListener(v -> startActivity(new Intent(this, ServerActivationActivity.class)));
    }

    private static boolean isSetupLink(Intent it) {
        if (it == null || it.getData() == null) return false;
        Uri data = it.getData();
        return "novatv".equalsIgnoreCase(data.getScheme()) && "setup".equalsIgnoreCase(data.getHost());
    }

    private void openServerScreen(Uri data) {
        Intent s = new Intent(this, ServerActivationActivity.class).setData(data);
        startActivity(s);
        finish();
    }

    private void doLogin() {
        if (busy || destroyed) return;
        final List<Prefs.DirectServer> entered = new ArrayList<>();
        final int[] slotOf = new int[3];
        final String[] hosts = new String[3];
        final String[] users = new String[3];
        final String[] passes = new String[3];
        boolean[] any = new boolean[3];
        for (int i = 0; i < 3; i++) {
            // Provider hosts may be typed without "http://"; all three blocks are normalised.
            hosts[i] = Api.normalizeHost(etHosts[i].getText().toString());
            users[i] = etUsers[i].getText().toString().trim();
            passes[i] = etPasses[i].getText().toString();
            any[i] = !hosts[i].isEmpty() || !users[i].isEmpty() || !passes[i].isEmpty();
        }
        // Server 1 is required; Server 2 and 3 are only backups. No gaps between the backups.
        if (!any[0]) {
            if (any[1] || any[2]) {
                showStatus("Server 1 fehlt", "Bitte zuerst Server 1 ausfüllen. Server 2 und 3 sind nur Ersatz.", false, R.color.warn);
            } else {
                showStatus("Adresse fehlt", "Bitte die Adresse des IPTV-Anbieters eingeben, z. B. http://anbieter.de:8080", false, R.color.warn);
            }
            fields[0].requestFocus();
            return;
        }
        if (any[2] && !any[1]) {
            showStatus("Server 2 fehlt", "Bitte Server 2 ausfüllen oder Server 3 leer lassen.", false, R.color.warn);
            fields[3].requestFocus();
            return;
        }
        for (int i = 0; i < 3; i++) {
            if (!any[i]) continue;
            String name = "Server " + (i + 1);
            if (hosts[i].isEmpty()) {
                if (i == 0) {
                    showStatus("Adresse fehlt", "Bitte die Adresse des IPTV-Anbieters eingeben, z. B. http://anbieter.de:8080", false, R.color.warn);
                } else {
                    showStatus("Server " + (i + 1) + " unvollständig", "Bitte die Adresse für " + name + " eingeben oder die Felder leer lassen.", false, R.color.warn);
                }
                fields[i * 3].requestFocus();
                return;
            }
            if (users[i].isEmpty()) {
                showStatus("Benutzername fehlt", "Bitte den Benutzernamen für " + name + " eingeben.", false, R.color.warn);
                fields[i * 3 + 1].requestFocus();
                return;
            }
            if (passes[i].isEmpty()) {
                showStatus("Passwort fehlt", "Bitte das Passwort für " + name + " eingeben.", false, R.color.warn);
                fields[i * 3 + 2].requestFocus();
                return;
            }
            etHosts[i].setText(hosts[i]);
            slotOf[entered.size()] = i;
            entered.add(new Prefs.DirectServer(hosts[i], users[i], passes[i]));
        }

        final List<Prefs.DirectServer> oldServers = prefs.getDirectServers();
        final int oldActiveIdx = prefs.getDirectActiveIndex();
        final Prefs.DirectServer oldAccount = oldServers.isEmpty() ? null : oldServers.get(oldActiveIdx);
        final int count = entered.size();
        // On "Zugang ändern" probe the previously active server first so the active server stays
        // the same when it still works (no automatic switch back to Server 1).
        final int[] probe = new int[count];
        int preferred = -1;
        if (oldAccount != null) {
            for (int i = 0; i < count; i++) {
                if (entered.get(i).sameAccount(oldAccount)) { preferred = i; break; }
            }
        }
        int probePos = 0;
        if (preferred >= 0) probe[probePos++] = preferred;
        for (int i = 0; i < count; i++) {
            if (i != preferred) probe[probePos++] = i;
        }
        busy = true;
        showStatus("Verbinde …", count == 1
                ? "Anmeldung beim IPTV-Anbieter: " + entered.get(0).host
                : "Anmeldung beim IPTV-Anbieter (bis zu " + count + " Server) …", true, R.color.accent);
        exec.execute(() -> {
            int ok = -1;
            String[] fails = new String[count];
            for (int k = 0; k < count && ok < 0; k++) {
                final int idx = probe[k];
                final int step = k;
                if (k > 0) {
                    ui.post(() -> {
                        if (!destroyed) showStatus("Verbinde …", "Server " + (slotOf[idx] + 1) + ": " + entered.get(idx).host + " (" + (step + 1) + " von " + count + ")", true, R.color.accent);
                    });
                }
                try {
                    Prefs.DirectServer s = entered.get(idx);
                    Api.testDirectLogin(s.host, s.user, s.pass);
                    ok = idx;
                } catch (final Exception e) {
                    fails[idx] = loginError(e);
                }
            }
            final int okIdx = ok;
            ui.post(() -> {
                if (destroyed) return;
                busy = false;
                progress.setVisibility(View.GONE);
                if (okIdx < 0) {
                    StringBuilder sb = new StringBuilder();
                    if (count == 1) {
                        sb.append(fails[0]);
                    } else {
                        sb.append("Kein Server hat funktioniert.");
                        for (int i = 0; i < count; i++) {
                            sb.append("\nServer ").append(slotOf[i] + 1).append(": ").append(fails[i]);
                        }
                    }
                    showStatus("Anmeldung fehlgeschlagen", sb.toString(), false, R.color.danger);
                    return;
                }
                Prefs.DirectServer active = entered.get(okIdx);
                boolean accountChanged = oldAccount == null || !active.sameAccount(oldAccount);
                prefs.saveDirectServers(entered, okIdx, !accountChanged);
                if (accountChanged) Api.clearCache(getApplicationContext());
                StringBuilder msg = new StringBuilder();
                if (count > 1) {
                    msg.append("Server ").append(slotOf[okIdx] + 1).append(" von ").append(count).append(" ist aktiv.");
                    boolean earlierFailed = false;
                    for (int i = 0; i < okIdx; i++) {
                        if (fails[i] != null) earlierFailed = true;
                    }
                    if (earlierFailed) msg.append(" Server 1 ist nicht verfügbar.");
                } else {
                    msg.append("Zugang gespeichert.");
                }
                msg.append(" Viel Spaß mit ").append(Config.APP_NAME).append("!");
                showStatus("Angemeldet", msg.toString(), false, R.color.ok);
                final long delay = count > 1 ? 900 : 450;
                ui.postDelayed(() -> {
                    if (!destroyed && !isFinishing()) openMain();
                }, delay);
            });
        });
    }

    private static String loginError(Exception e) {
        if (e instanceof Api.ApiException) return e.getMessage();
        return "Server nicht erreichbar oder keine gültige Xtream-Codes-Adresse. Prüfe die Adresse und deine Internetverbindung.";
    }

    private void openMain() {
        // Fresh task: after "Zugang ändern" no cached lists of the previous access may survive.
        Intent m = new Intent(this, MainActivity.class);
        m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(m);
        finish();
    }

    private void showStatus(String title, String msg, boolean spinning, int colorRes) {
        tvStatusTitle.setText(title);
        tvStatusTitle.setTextColor(getResources().getColor(colorRes));
        tvStatus.setText(msg);
        progress.setVisibility(spinning ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isSetupLink(intent)) openServerScreen(intent.getData());
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        exec.shutdownNow();
        super.onDestroy();
    }
}
