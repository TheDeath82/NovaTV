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

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Start screen: direct IPTV login like TiviMate. The provider address (Xtream
 * Codes host), user name and password are entered once and stored only on this
 * device. The own maintenance server (device approval) stays available as a
 * second option.
 */
public class ActivationActivity extends Activity {
    /** True when the form must be shown even if a direct login is already saved (Konto > Zugang ändern). */
    public static final String EXTRA_EDIT = "edit";
    /** Message shown on the form after the saved access was rejected. */
    public static final String EXTRA_ERROR = "error";

    private Prefs prefs;
    private EditText etHost;
    private EditText etUser;
    private EditText etPass;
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
        etHost = findViewById(R.id.etHost);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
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

        etHost.setText(prefs.getDirectHost());
        etUser.setText(prefs.getDirectUser());
        etPass.setText(prefs.getDirectPass());
        if (error != null && !error.trim().isEmpty()) {
            showStatus("Nicht angemeldet", error, false, R.color.warn);
        } else if (edit && prefs.hasDirectCreds()) {
            showStatus("Zugang ändern", "Adresse, Benutzername oder Passwort ändern und neu anmelden.", false, R.color.accent);
        }

        // TV remote: EditText swallows Up/Down for cursor movement, so wire the focus path explicitly.
        View.OnKeyListener nav = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (v == etHost) { etUser.requestFocus(); return true; }
                if (v == etUser) { etPass.requestFocus(); return true; }
                if (v == etPass) { btnLogin.requestFocus(); return true; }
                if (v == btnLogin) { btnServer.requestFocus(); return true; }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (v == etUser) { etHost.requestFocus(); return true; }
                if (v == etPass) { etUser.requestFocus(); return true; }
                if (v == btnLogin) { etPass.requestFocus(); return true; }
                if (v == btnServer) { btnLogin.requestFocus(); return true; }
            }
            return false;
        };
        etHost.setOnKeyListener(nav);
        etUser.setOnKeyListener(nav);
        etPass.setOnKeyListener(nav);
        btnLogin.setOnKeyListener(nav);
        btnServer.setOnKeyListener(nav);

        btnLogin.setOnClickListener(v -> doLogin());
        etPass.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                doLogin();
                return true;
            }
            return false;
        });
        btnServer.setOnClickListener(v -> {
            startActivity(new Intent(this, ServerActivationActivity.class));
        });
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
        final String host = Api.normalizeHost(etHost.getText().toString());
        final String user = etUser.getText().toString().trim();
        final String pass = etPass.getText().toString();
        if (host.isEmpty()) {
            showStatus("Adresse fehlt", "Bitte die Adresse des IPTV-Anbieters eingeben, z. B. http://anbieter.de:8080", false, R.color.warn);
            etHost.requestFocus();
            return;
        }
        if (user.isEmpty()) {
            showStatus("Benutzername fehlt", "Bitte den Benutzernamen deines IPTV-Zugangs eingeben.", false, R.color.warn);
            etUser.requestFocus();
            return;
        }
        if (pass.isEmpty()) {
            showStatus("Passwort fehlt", "Bitte das Passwort deines IPTV-Zugangs eingeben.", false, R.color.warn);
            etPass.requestFocus();
            return;
        }
        etHost.setText(host);
        busy = true;
        showStatus("Verbinde …", "Anmeldung beim IPTV-Anbieter: " + host, true, R.color.accent);
        exec.execute(() -> {
            try {
                Api.testDirectLogin(host, user, pass);
                ui.post(() -> {
                    if (destroyed) return;
                    progress.setVisibility(View.GONE);
                    prefs.saveDirect(host, user, pass);
                    Api.clearCache(getApplicationContext());
                    showStatus("Angemeldet", "Zugang gespeichert. Viel Spaß mit " + Config.APP_NAME + "!", false, R.color.ok);
                    ui.postDelayed(() -> {
                        if (!destroyed && !isFinishing()) openMain();
                    }, 450);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed) return;
                    busy = false;
                    progress.setVisibility(View.GONE);
                    showStatus("Anmeldung fehlgeschlagen", loginError(e), false, R.color.danger);
                });
            }
        });
    }

    private static String loginError(Exception e) {
        if (e instanceof Api.ApiException) return e.getMessage();
        return "Server nicht erreichbar oder keine gültige Xtream-Codes-Adresse.\nPrüfe die Adresse und deine Internetverbindung.";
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
