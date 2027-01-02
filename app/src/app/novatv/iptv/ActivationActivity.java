package app.novatv.iptv;

import android.app.Activity;
import android.app.AlertDialog;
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
 * Start screen: direct IPTV login like TiviMate. Several providers can be saved on this device,
 * each with up to three servers of the same provider. The app always uses exactly one provider and
 * one server of it; if the active server fails, the next saved server of the same provider is used
 * automatically. The own maintenance server (device approval) stays available as a second option.
 */
public class ActivationActivity extends BaseActivity {
    /** True when the form must be shown even if a direct login is already saved (Konto > Zugang ändern). */
    public static final String EXTRA_EDIT = "edit";
    /** Message shown on the form after the saved access was rejected. */
    public static final String EXTRA_ERROR = "error";
    /** Opens the provider list right away (Konto > Anbieter verwalten). */
    public static final String EXTRA_PICK = "pick";

    private Prefs prefs;
    private EditText etName;
    private final EditText[] etHosts = new EditText[3];
    private final EditText[] etUsers = new EditText[3];
    private final EditText[] etPasses = new EditText[3];
    private final List<EditText> editFields = new ArrayList<>();
    private final List<View> focusables = new ArrayList<>();
    private TextView tvProviderLabel;
    private Button btnPickProvider;
    private Button btnDeleteProvider;
    private Button btnLogin;
    private Button btnServer;
    private Button btnTransfer;
    private TextView tvStatusTitle;
    private TextView tvStatus;
    private ProgressBar progress;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private boolean busy = false;
    private boolean destroyed = false;
    private int loginSeq = 0;
    private boolean editMode = false;
    /** -1 = the form edits a new provider; otherwise index in prefs.getProviders(). */
    private int editingIdx = -1;
    /** True after a provider was deleted, so Back must reload the main screen. */
    private boolean dataChanged = false;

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
        editMode = edit;
        int[] hostIds = {R.id.etHost, R.id.etHost2, R.id.etHost3};
        int[] userIds = {R.id.etUser, R.id.etUser2, R.id.etUser3};
        int[] passIds = {R.id.etPass, R.id.etPass2, R.id.etPass3};
        for (int i = 0; i < 3; i++) {
            etHosts[i] = findViewById(hostIds[i]);
            etUsers[i] = findViewById(userIds[i]);
            etPasses[i] = findViewById(passIds[i]);
        }
        etName = findViewById(R.id.etProviderName);
        tvProviderLabel = findViewById(R.id.tvProviderLabel);
        btnPickProvider = findViewById(R.id.btnPickProvider);
        btnDeleteProvider = findViewById(R.id.btnDeleteProvider);
        btnLogin = findViewById(R.id.btnLogin);
        btnServer = findViewById(R.id.btnServer);
        btnTransfer = findViewById(R.id.btnTransfer);
        tvStatusTitle = findViewById(R.id.tvStatusTitle);
        tvStatus = findViewById(R.id.tvStatus);
        progress = findViewById(R.id.progress);

        // Keep the card compact on large screens (TV / tablet).
        float density = getResources().getDisplayMetrics().density;
        int screenWdp = (int) (getResources().getDisplayMetrics().widthPixels / density);
        if (screenWdp > 640) {
            View card = findViewById(R.id.card);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.width = Math.round(560 * density);
            card.setLayoutParams(lp);
        }

        List<Prefs.Provider> providers = prefs.getProviders();
        boolean showExisting = !providers.isEmpty() && (edit || error != null || prefs.isDirect());
        if (showExisting) {
            int active = Math.max(0, Math.min(prefs.getActiveProviderIndex(), providers.size() - 1));
            loadProvider(active);
        } else {
            loadProvider(-1);
        }

        if (error != null && !error.trim().isEmpty()) {
            showStatus(Loc.s(R.string.m_not_signed_in), error, false, R.color.warn);
        } else if (edit && prefs.hasDirectCreds()) {
            showStatus(Loc.s(R.string.m_change_access),
                    Loc.s(R.string.m_change_up_to_three_servers_and_sign),
                    false, R.color.accent);
        }

        if (it != null && it.getBooleanExtra(EXTRA_PICK, false) && !prefs.getProviders().isEmpty()) {
            btnPickProvider.post(() -> {
                if (!destroyed && !busy) showProviderPicker();
            });
        }

        focusables.clear();
        View[] all = new View[]{
                btnPickProvider, etName,
                etHosts[0], etUsers[0], etPasses[0],
                etHosts[1], etUsers[1], etPasses[1],
                etHosts[2], etUsers[2], etPasses[2],
                btnLogin, btnDeleteProvider, btnTransfer, btnServer
        };
        // TV remote: EditText swallows Up/Down for cursor movement, so wire the vertical focus path explicitly.
        for (View v : all) {
            v.setOnKeyListener((view, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return moveFocus(view, 1);
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return moveFocus(view, -1);
                return false;
            });
        }
        editFields.add(etName);
        editFields.add(etHosts[0]);
        editFields.add(etUsers[0]);
        editFields.add(etPasses[0]);
        editFields.add(etHosts[1]);
        editFields.add(etUsers[1]);
        editFields.add(etPasses[1]);
        editFields.add(etHosts[2]);
        editFields.add(etUsers[2]);
        editFields.add(etPasses[2]);
        for (int i = 0; i < editFields.size(); i++) {
            final int pos = i;
            editFields.get(i).setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (pos == editFields.size() - 1) doLogin();
                    else if (pos + 1 < editFields.size()) editFields.get(pos + 1).requestFocus();
                    return true;
                }
                if (actionId == EditorInfo.IME_ACTION_NEXT) {
                    if (pos + 1 < editFields.size()) editFields.get(pos + 1).requestFocus();
                    return true;
                }
                return false;
            });
        }

        btnPickProvider.setOnClickListener(v -> showProviderPicker());
        btnLogin.setOnClickListener(v -> doLogin());
        btnDeleteProvider.setOnClickListener(v -> confirmDeleteProvider());
        btnServer.setOnClickListener(v -> {
            if (busy) return;
            startActivity(new Intent(this, ServerActivationActivity.class));
        });
        btnTransfer.setOnClickListener(v -> {
            if (busy) return;
            startActivity(new Intent(this, TransferActivity.class));
        });
        updateProviderUi();
    }

    private static boolean isSetupLink(Intent it) {
        if (it == null || it.getData() == null) return false;
        Uri data = it.getData();
        return "novatv".equalsIgnoreCase(data.getScheme()) && "setup".equalsIgnoreCase(data.getHost());
    }

    private void openServerScreen(Uri data) {
        // Drop any running direct login so its late result cannot open the main screen.
        loginSeq++;
        busy = false;
        Intent s = new Intent(this, ServerActivationActivity.class).setData(data);
        startActivity(s);
        finish();
    }

    /** Rebuilds the vertical focus order from the currently visible views. */
    private void rebuildFocusables() {
        focusables.clear();
        if (btnPickProvider != null && btnPickProvider.getVisibility() == View.VISIBLE) focusables.add(btnPickProvider);
        focusables.add(etName);
        for (int i = 0; i < 3; i++) {
            focusables.add(etHosts[i]);
            focusables.add(etUsers[i]);
            focusables.add(etPasses[i]);
        }
        focusables.add(btnLogin);
        if (btnDeleteProvider.getVisibility() == View.VISIBLE) focusables.add(btnDeleteProvider);
        focusables.add(btnTransfer);
        focusables.add(btnServer);
    }

    private boolean moveFocus(View from, int dir) {
        int pos = focusables.indexOf(from);
        if (pos < 0) return false;
        for (int i = pos + dir; i >= 0 && i < focusables.size(); i += dir) {
            View next = focusables.get(i);
            if (next.getVisibility() == View.VISIBLE) {
                next.requestFocus();
                return true;
            }
        }
        return false;
    }

    /** Fills the form with the provider at idx (or empty fields for a new provider). */
    private void loadProvider(int idx) {
        List<Prefs.Provider> providers = prefs.getProviders();
        editingIdx = (idx >= 0 && idx < providers.size()) ? idx : -1;
        Prefs.Provider p = editingIdx >= 0 ? providers.get(editingIdx) : null;
        etName.setText(p == null ? "" : p.name);
        for (int i = 0; i < 3; i++) {
            Prefs.DirectServer s = p != null && i < p.servers.size() ? p.servers.get(i) : null;
            etHosts[i].setText(s == null ? "" : s.host);
            etUsers[i].setText(s == null ? "" : s.user);
            etPasses[i].setText(s == null ? "" : s.pass);
        }
        updateProviderUi();
    }

    private void updateProviderUi() {
        List<Prefs.Provider> providers = prefs.getProviders();
        boolean hasProviders = !providers.isEmpty();
        boolean pickerVisible = hasProviders && (editMode || prefs.isDirect());
        tvProviderLabel.setVisibility(pickerVisible ? View.VISIBLE : View.GONE);
        btnPickProvider.setVisibility(pickerVisible ? View.VISIBLE : View.GONE);
        if (pickerVisible) {
            String current = editingIdx >= 0 && editingIdx < providers.size()
                    ? prefs.getProviderDisplayName(editingIdx)
                    : Loc.s(R.string.m_new_provider);
            btnPickProvider.setText(Loc.s(R.string.m_provider) + current);
        }
        boolean canDelete = pickerVisible && editingIdx >= 0 && editingIdx < providers.size();
        btnDeleteProvider.setVisibility(canDelete ? View.VISIBLE : View.GONE);
        rebuildFocusables();
    }

    /** Let the user choose an existing provider, or add a new one. */
    private void showProviderPicker() {
        if (busy) return;
        final List<Prefs.Provider> providers = prefs.getProviders();
        if (providers.isEmpty()) return;
        boolean canAdd = providers.size() < Prefs.MAX_PROVIDERS;
        CharSequence[] items = new CharSequence[providers.size() + (canAdd ? 1 : 0)];
        int activeProv = prefs.getActiveProviderIndex();
        for (int i = 0; i < providers.size(); i++) {
            Prefs.Provider p = providers.get(i);
            String label = prefs.getProviderDisplayName(i) + (i == activeProv ? Loc.s(R.string.m_active) : "");
            String srv = Loc.s(R.string.m_server) + (p.active + 1) + Loc.s(R.string.m_of) + p.servers.size() + Loc.s(R.string.m_active_2);
            items[i] = label + "\n" + p.servers.get(0).host + " · " + p.servers.get(0).user + " · " + srv;
        }
        if (canAdd) items[providers.size()] = Loc.s(R.string.m_new_provider_2);
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_choose_provider))
                .setItems(items, (d, which) -> {
                    if (which == providers.size()) {
                        loadProvider(-1);
                        showStatus(Loc.s(R.string.m_new_provider),
                                Loc.s(R.string.m_enter_a_name_optional_and_servers_1),
                                false, R.color.accent);
                    } else {
                        loadProvider(which);
                        showStatus(Loc.s(R.string.m_edit_provider),
                                Loc.s(R.string.m_edit_the_access_and_sign_in_again_em),
                                false, R.color.accent);
                    }
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
    }

    private void doLogin() {
        if (busy || destroyed) return;
        final String name = etName.getText().toString().trim();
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
                showStatus(Loc.s(R.string.m_server_1_missing),
                        Loc.s(R.string.m_please_fill_in_server_1_first_server),
                        false, R.color.warn);
            } else {
                showStatus(Loc.s(R.string.m_address_missing),
                        Loc.s(R.string.m_please_enter_the_iptv_provider_addre),
                        false, R.color.warn);
            }
            etHosts[0].requestFocus();
            return;
        }
        if (any[2] && !any[1]) {
            showStatus(Loc.s(R.string.m_server_2_missing),
                    Loc.s(R.string.m_please_fill_in_server_2_or_leave_ser),
                    false, R.color.warn);
            etHosts[1].requestFocus();
            return;
        }
        for (int i = 0; i < 3; i++) {
            if (!any[i]) continue;
            String srvName = Loc.s(R.string.m_server) + (i + 1);
            if (hosts[i].isEmpty()) {
                if (i == 0) {
                    showStatus(Loc.s(R.string.m_address_missing),
                            Loc.s(R.string.m_please_enter_the_iptv_provider_addre),
                            false, R.color.warn);
                } else {
                    showStatus(Loc.s(R.string.server_incomplete, i + 1),
                            Loc.s(R.string.m_please_enter_the_address_for) + srvName
                                    + Loc.s(R.string.m_or_leave_the_fields_empty),
                            false, R.color.warn);
                }
                etHosts[i].requestFocus();
                return;
            }
            if (users[i].isEmpty()) {
                showStatus(Loc.s(R.string.m_user_name_missing),
                        Loc.s(R.string.m_please_enter_the_user_name_for) + srvName
                                + Loc.s(R.string.m_text),
                        false, R.color.warn);
                etUsers[i].requestFocus();
                return;
            }
            if (passes[i].isEmpty()) {
                showStatus(Loc.s(R.string.m_password_missing),
                        Loc.s(R.string.m_please_enter_the_password_for) + srvName
                                + Loc.s(R.string.m_text),
                        false, R.color.warn);
                etPasses[i].requestFocus();
                return;
            }
            etHosts[i].setText(hosts[i]);
            slotOf[entered.size()] = i;
            entered.add(new Prefs.DirectServer(hosts[i], users[i], passes[i]));
        }

        final List<Prefs.Provider> oldProviders = prefs.getProviders();
        // Capture the provider slot now; the list must not change while the login test runs.
        final int startIdx = editingIdx;
        final boolean isNew = startIdx < 0 || startIdx >= oldProviders.size();
        final int oldActiveProvider = prefs.getActiveProviderIndex();
        final List<Prefs.DirectServer> oldServers = isNew ? new ArrayList<Prefs.DirectServer>()
                : oldProviders.get(startIdx).servers;
        Prefs.DirectServer oldAccount = null;
        if (!oldServers.isEmpty()) {
            int oldActive = oldProviders.get(startIdx).active;
            oldAccount = oldServers.get(Math.max(0, Math.min(oldActive, oldServers.size() - 1)));
        }
        if (isNew && oldProviders.size() >= Prefs.MAX_PROVIDERS) {
            showStatus(Loc.s(R.string.m_too_many_providers),
                    Loc.s(R.string.m_at_most) + Prefs.MAX_PROVIDERS
                            + Loc.s(R.string.m_providers_can_be_saved_please_delete),
                    false, R.color.warn);
            return;
        }
        // Same account when at least one saved login of this provider is still part of the form
        // (same host and user name; all servers of a provider deliver the same playlist, so a
        // server change or a new password keeps local data).
        boolean sameProviderAccount = false;
        for (Prefs.DirectServer ns : entered) {
            for (Prefs.DirectServer os : oldServers) {
                if (ns.sameAccount(os)) {
                    sameProviderAccount = true;
                    break;
                }
            }
            if (sameProviderAccount) break;
        }
        final boolean accountChanged = isNew || !sameProviderAccount;
        final int count = entered.size();
        // On "Zugang ändern" probe the previously active server first so the active server stays
        // the same when it still works (no automatic switch back to Server 1).
        final int[] probe = new int[count];
        int preferred = -1;
        if (oldAccount != null) {
            for (int i = 0; i < count; i++) {
                if (entered.get(i).sameAccount(oldAccount)) {
                    preferred = i;
                    break;
                }
            }
        }
        int probePos = 0;
        if (preferred >= 0) probe[probePos++] = preferred;
        for (int i = 0; i < count; i++) {
            if (i != preferred) probe[probePos++] = i;
        }
        final int seq = ++loginSeq;
        busy = true;
        showStatus(Loc.s(R.string.m_connecting), count == 1
                        ? Loc.s(R.string.m_signing_in_to_the_iptv_provider) + entered.get(0).host
                        : Loc.s(R.string.m_signing_in_to_the_iptv_provider_up_t)
                        + count + Loc.s(R.string.m_servers),
                true, R.color.accent);
        exec.execute(() -> {
            int ok = -1;
            String[] fails = new String[count];
            for (int k = 0; k < count && ok < 0; k++) {
                final int idx = probe[k];
                final int step = k;
                if (k > 0) {
                    ui.post(() -> {
                        if (!destroyed && seq == loginSeq) {
                            showStatus(Loc.s(R.string.m_connecting),
                                    Loc.s(R.string.m_server) + (slotOf[idx] + 1) + " · " + entered.get(idx).host
                                            + " (" + (step + 1) + Loc.s(R.string.m_of) + count + ")",
                                    true, R.color.accent);
                        }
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
                if (destroyed || seq != loginSeq) return;
                busy = false;
                progress.setVisibility(View.GONE);
                if (okIdx < 0) {
                    StringBuilder sb = new StringBuilder();
                    if (count == 1) {
                        sb.append(fails[0]);
                    } else {
                        sb.append(Loc.s(R.string.m_no_server_worked));
                        for (int i = 0; i < count; i++) {
                            sb.append("\n").append(Loc.s(R.string.m_server)).append(slotOf[i] + 1).append(" · ").append(fails[i]);
                        }
                    }
                    showStatus(Loc.s(R.string.m_sign_in_failed), sb.toString(), false, R.color.danger);
                    return;
                }
                // Defensive check: the provider list must still match the form that was tested.
                if (!isNew && (startIdx != editingIdx || startIdx >= prefs.getProviders().size())) {
                    showStatus(Loc.s(R.string.m_sign_in_failed),
                            Loc.s(R.string.m_the_provider_list_has_changed_please),
                            false, R.color.danger);
                    return;
                }
                boolean wasActive = !isNew && prefs.isDirect() && startIdx == oldActiveProvider;
                boolean switchingProvider = isNew || !wasActive;
                boolean saved = prefs.saveProviderAt(isNew ? -1 : startIdx, name, entered, okIdx, true, accountChanged);
                if (!saved) {
                    showStatus(Loc.s(R.string.m_sign_in_failed),
                            Loc.s(R.string.m_the_provider_could_not_be_saved),
                            false, R.color.danger);
                    return;
                }
                if (accountChanged || switchingProvider) Api.clearCache(getApplicationContext());
                int savedIdx = prefs.getActiveProviderIndex();
                String providerName = prefs.getProviderDisplayName(savedIdx);
                StringBuilder msg = new StringBuilder();
                if (count > 1) {
                    msg.append(Loc.s(R.string.m_server)).append(slotOf[okIdx] + 1).append(Loc.s(R.string.m_of)).append(count)
                            .append(Loc.s(R.string.m_is_active));
                    boolean server1Failed = false;
                    for (int i = 0; i < count; i++) {
                        if (slotOf[i] == 0 && fails[i] != null) server1Failed = true;
                    }
                    if (server1Failed) msg.append(Loc.s(R.string.m_server_1_is_not_available));
                } else {
                    msg.append(Loc.s(R.string.m_access_saved));
                }
                msg.append(Loc.s(R.string.m_enjoy)).append(Config.APP_NAME).append("!");
                showStatus(Loc.s(R.string.m_signed_in), providerName + " · " + msg, false, R.color.ok);
                final long delay = count > 1 ? 900 : 450;
                ui.postDelayed(() -> {
                    if (!destroyed && !isFinishing()) openMain();
                }, delay);
            });
        });
    }

    private void confirmDeleteProvider() {
        if (busy) return;
        final List<Prefs.Provider> providers = prefs.getProviders();
        if (editingIdx < 0 || editingIdx >= providers.size()) return;
        final int idx = editingIdx;
        String label = prefs.getProviderDisplayName(idx);
        boolean activeProv = idx == prefs.getActiveProviderIndex();
        String msg = "\"" + label + "\" " + Loc.s(R.string.m_will_be_removed_with_its_servers);
        if (providers.size() <= 1) {
            msg += Loc.s(R.string.m_all_saved_access_data_will_be_remove);
        } else if (activeProv) {
            msg += Loc.s(R.string.m_the_next_provider_becomes_active);
        }
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_delete_provider))
                .setMessage(msg)
                .setPositiveButton(Loc.s(R.string.m_delete), (d, w) -> deleteProviderNow(idx))
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
    }

    private void deleteProviderNow(int idx) {
        List<Prefs.Provider> before = prefs.getProviders();
        if (idx < 0 || idx >= before.size()) return;
        boolean wasActive = idx == prefs.getActiveProviderIndex();
        String label = prefs.getProviderDisplayName(idx);
        if (!prefs.deleteProviderAt(idx)) return;
        dataChanged = true;
        if (wasActive) Api.clearCache(getApplicationContext());
        List<Prefs.Provider> after = prefs.getProviders();
        if (after.isEmpty()) {
            editingIdx = -1;
            etName.setText("");
            for (int i = 0; i < 3; i++) {
                etHosts[i].setText("");
                etUsers[i].setText("");
                etPasses[i].setText("");
            }
            updateProviderUi();
            showStatus(Loc.s(R.string.m_provider_deleted),
                    label + Loc.s(R.string.m_was_deleted_please_sign_in_a_new_pro),
                    false, R.color.warn);
        } else {
            int next = Math.max(0, Math.min(prefs.getActiveProviderIndex(), after.size() - 1));
            loadProvider(next);
            showStatus(Loc.s(R.string.m_provider_deleted),
                    label + Loc.s(R.string.m_was_deleted), false, R.color.ok);
        }
    }

    private static String loginError(Exception e) {
        if (e instanceof Api.ApiException) return e.getMessage();
        return Loc.s(R.string.m_server_not_reachable_or_not_a_valid);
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
    public void onBackPressed() {
        if (dataChanged) {
            // A provider was deleted: the main screen must reload with the remaining list.
            openMain();
            return;
        }
        super.onBackPressed();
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
