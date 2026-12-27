package app.novatv.iptv;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Share providers, servers and local content between devices with a QR code:
 * - "Receive": this device shows a QR code and waits; the other device scans it and sends.
 * - "Send": this device shows a QR code; the other device scans it and fetches the data.
 * - "Scan QR code": scans a QR code of the other device (sends or fetches automatically).
 * - "Enter code": type the address and 8-character code shown under the QR code on the other
 *   screen; the other device then tells whether to send or fetch.
 * The QR code only contains a local network address and a one-time token; the data itself goes
 * directly over the local network. Devices without a camera (TV, TV box) show QR codes only.
 */
public class TransferActivity extends Activity {
    private static final int REQ_CAMERA = 431;
    private static final int PANE_START = 0;
    private static final int PANE_QR = 1;
    private static final int PANE_SCAN = 2;
    private static final int PANE_CODE = 3;

    private Prefs prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    private LinearLayout paneStart;
    private LinearLayout paneQr;
    private LinearLayout paneScan;
    private LinearLayout paneCode;
    private LinearLayout rowScanTools;
    private TextView tvSummary;
    private TextView tvStartStatus;
    private TextView tvQrTitle;
    private TextView tvQrHint;
    private TextView tvQrAddress;
    private TextView tvQrCode;
    private TextView tvQrStatus;
    private TextView tvScanStatus;
    private TextView tvCodeStatus;
    private ImageView ivQr;
    private SurfaceView scanPreview;
    private Button btnShowRecv;
    private Button btnShowSend;
    private Button btnScan;
    private Button btnEnterCode;
    private Button btnEnterCodeScan;
    private Button btnScanAgain;
    private Button btnTorch;
    private Button btnFront;
    private Button btnBack;
    private Button btnCodeConnect;
    private EditText etAddress;
    private EditText etCode;

    private int pane = PANE_START;
    private boolean destroyed = false;
    private volatile boolean resumed = false;
    private boolean preparing = false;
    private boolean netBusy = false;
    private boolean hasCamera = false;
    private String deviceLabel = "";

    // async work: every new action increments opSeq and drops old callbacks
    private int opSeq = 0;

    // manual code entry
    private boolean codeConnecting = false;

    // QR session (local server)
    private Transfer.TransferServer server;

    // camera scanner
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private Camera camera;                  // camera thread only
    private int handledEpoch = -1;          // camera thread only
    private final Object cameraLock = new Object();
    private volatile boolean scanActive = false;
    private volatile int scanEpoch = 0;
    private volatile int cameraGen = 0;
    private volatile boolean cameraReady = false;
    private volatile boolean torchAvailable = false;
    private volatile boolean torchOn = false;
    private boolean surfaceReady = false;
    private int frontCameraId = -1;
    private int backCameraId = -1;
    private boolean hasFrontCamera = false;
    private boolean hasBackCamera = false;
    private boolean useFrontCamera = false;

    private final Runnable qrTimeout = new Runnable() {
        @Override
        public void run() {
            if (destroyed || pane != PANE_QR) return;
            cancelQrSession(false);
            showStartPane();
            showStartStatus(Loc.t("Zeit abgelaufen. Bitte erneut versuchen.", "Timed out. Please try again."), R.color.warn);
        }
    };

    private final Transfer.ServerListener serverListener = new Transfer.ServerListener() {
        @Override
        public void onPulled() {
            ui.post(() -> {
                if (destroyed || pane != PANE_QR || server == null) return;
                cancelQrSession(true);
                showStartPane();
                showStartStatus(Loc.t("Daten wurden an das andere Gerät übertragen.", "Data was transferred to the other device."), R.color.ok);
            });
        }

        @Override
        public void onPushed(final String json) {
            ui.post(() -> {
                if (destroyed || pane != PANE_QR || server == null) return;
                cancelQrSession(true);
                showStartPane();
                handleReceivedJson(json);
            });
        }

        @Override
        public void onServerError(final String code) {
            ui.post(() -> {
                if (destroyed || pane != PANE_QR || server == null) return;
                cancelQrSession(true);
                showStartPane();
                String msg = "too_many_attempts".equals(code)
                        ? Loc.t("Zu viele ungültige Versuche. Bitte erneut versuchen.", "Too many invalid attempts. Please try again.")
                        : Loc.t("Die Übertragung wurde unterbrochen. Bitte erneut versuchen.", "The transfer was interrupted. Please try again.");
                showStartStatus(msg, R.color.danger);
            });
        }
    };

    private final SurfaceHolder.Callback surfaceCallback = new SurfaceHolder.Callback() {
        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            surfaceReady = true;
            if (!destroyed && pane == PANE_SCAN && scanActive && resumed && hasCameraPermission()) openCamera();
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            surfaceReady = false;
            stopCamera();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        deviceLabel = deviceName();
        setContentView(R.layout.activity_transfer);

        paneStart = findViewById(R.id.paneStart);
        paneQr = findViewById(R.id.paneQr);
        paneScan = findViewById(R.id.paneScan);
        paneCode = findViewById(R.id.paneCode);
        rowScanTools = findViewById(R.id.rowScanTools);
        tvSummary = findViewById(R.id.tvTransferSummary);
        tvStartStatus = findViewById(R.id.tvStartStatus);
        tvQrTitle = findViewById(R.id.tvQrTitle);
        tvQrHint = findViewById(R.id.tvQrHint);
        tvQrAddress = findViewById(R.id.tvQrAddress);
        tvQrCode = findViewById(R.id.tvQrCode);
        tvQrStatus = findViewById(R.id.tvQrStatus);
        tvScanStatus = findViewById(R.id.tvScanStatus);
        tvCodeStatus = findViewById(R.id.tvCodeStatus);
        ivQr = findViewById(R.id.ivQr);
        scanPreview = findViewById(R.id.scanPreview);
        btnShowRecv = findViewById(R.id.btnShowRecv);
        btnShowSend = findViewById(R.id.btnShowSend);
        btnScan = findViewById(R.id.btnScan);
        btnEnterCode = findViewById(R.id.btnEnterCode);
        btnEnterCodeScan = findViewById(R.id.btnEnterCodeScan);
        btnScanAgain = findViewById(R.id.btnScanAgain);
        btnTorch = findViewById(R.id.btnTorch);
        btnFront = findViewById(R.id.btnFront);
        btnBack = findViewById(R.id.btnTransferBack);
        btnCodeConnect = findViewById(R.id.btnCodeConnect);
        etAddress = findViewById(R.id.etCodeAddress);
        etCode = findViewById(R.id.etCode);

        float density = getResources().getDisplayMetrics().density;
        int screenWdp = (int) (getResources().getDisplayMetrics().widthPixels / density);
        if (screenWdp > 640) {
            View card = findViewById(R.id.card);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.width = Math.round(600 * density);
            card.setLayoutParams(lp);
        }

        hasCamera = detectCamera();
        btnScan.setVisibility(hasCamera ? View.VISIBLE : View.GONE);
        updateScanControls();

        btnShowRecv.setOnClickListener(v -> startQr(false));
        btnShowSend.setOnClickListener(v -> startQr(true));
        btnScan.setOnClickListener(v -> onScanClicked());
        btnEnterCode.setOnClickListener(v -> openCodePane());
        btnEnterCodeScan.setOnClickListener(v -> openCodePane());
        btnScanAgain.setOnClickListener(v -> onScanAgain());
        btnTorch.setOnClickListener(v -> toggleTorch());
        btnFront.setOnClickListener(v -> onFrontClicked());
        btnCodeConnect.setOnClickListener(v -> onCodeConnect());
        etCode.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                onCodeConnect();
                return true;
            }
            return false;
        });
        btnBack.setOnClickListener(v -> handleBack());

        scanPreview.getHolder().addCallback(surfaceCallback);
        showStartPane();
    }

    private static String deviceName() {
        String man = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        String d;
        if (model.isEmpty()) d = man;
        else if (man.isEmpty() || model.toLowerCase(Locale.US).startsWith(man.toLowerCase(Locale.US))) d = model;
        else d = man + " " + model;
        d = d.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return d.length() > 40 ? d.substring(0, 40) : d;
    }

    private boolean detectCamera() {
        try {
            // The real camera count decides: TV devices may list the camera feature without a camera.
            int count = Camera.getNumberOfCameras();
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < count; i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT && frontCameraId < 0) {
                    frontCameraId = i;
                } else if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK && backCameraId < 0) {
                    backCameraId = i;
                }
            }
            if (count > 0 && frontCameraId < 0 && backCameraId < 0) backCameraId = 0;
            hasFrontCamera = frontCameraId >= 0;
            hasBackCamera = backCameraId >= 0;
            useFrontCamera = !hasBackCamera && hasFrontCamera;
            return count > 0;
        } catch (Throwable t) {
            if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                backCameraId = 0;
                hasBackCamera = true;
                return true;
            }
            return false;
        }
    }

    private static String countLabel(int n, String de1, String deN, String en1, String enN) {
        return n + " " + Loc.t(n == 1 ? de1 : deN, n == 1 ? en1 : enN);
    }

    /** Short human-readable summary of a transfer. */
    private static String summaryText(Prefs.TransferSummary s) {
        StringBuilder sb = new StringBuilder();
        sb.append(countLabel(s.providers, "Anbieter", "Anbieter", "provider", "providers"));
        sb.append(", ").append(countLabel(s.servers, "Server", "Server", "server", "servers"));
        if (s.favourites > 0) sb.append(" · ").append(countLabel(s.favourites, "Favorit", "Favoriten", "favourite", "favourites"));
        if (s.watchlist > 0) sb.append(" · ").append(countLabel(s.watchlist, "Merklisten-Eintrag", "Merklisten-Einträge", "watchlist entry", "watchlist entries"));
        if (s.progress > 0) sb.append(" · ").append(countLabel(s.progress, "Weiterschauen-Eintrag", "Weiterschauen-Einträge", "resume entry", "resume entries"));
        if (s.reminders > 0) sb.append(" · ").append(countLabel(s.reminders, "Erinnerung", "Erinnerungen", "reminder", "reminders"));
        if (s.recordings > 0) sb.append(" · ").append(countLabel(s.recordings, "geplante Aufnahme", "geplante Aufnahmen", "scheduled recording", "scheduled recordings"));
        if (s.pins > 0) sb.append(" · ").append(countLabel(s.pins, "PIN", "PINs", "PIN", "PINs"));
        return sb.toString();
    }

    private void refreshSummary() {
        boolean hasProviders = !prefs.getProviders().isEmpty();
        if (hasProviders) {
            JSONObject clean = Prefs.sanitizeTransfer(prefs.buildTransfer(deviceLabel));
            Prefs.TransferSummary sum = Prefs.summarizeTransfer(clean);
            tvSummary.setText(Loc.t("Dieses Gerät: ", "This device: ") + summaryText(sum));
            tvSummary.setTextColor(getResources().getColor(R.color.text_soft));
        } else {
            tvSummary.setText(Loc.t("Noch keine Anbieter gespeichert. Empfangen ist möglich; zum Senden zuerst anmelden.",
                    "No providers saved yet. Receiving is possible; sign in first to send."));
            tvSummary.setTextColor(getResources().getColor(R.color.warn));
        }
        btnShowSend.setVisibility(hasProviders ? View.VISIBLE : View.GONE);
    }

    private void showStartStatus(String msg, int colorRes) {
        if (msg == null || msg.trim().isEmpty()) {
            tvStartStatus.setVisibility(View.GONE);
            tvStartStatus.setText("");
            return;
        }
        tvStartStatus.setText(msg);
        if (colorRes != 0) tvStartStatus.setTextColor(getResources().getColor(colorRes));
        tvStartStatus.setVisibility(View.VISIBLE);
    }

    private void showPane(int which) {
        pane = which;
        paneStart.setVisibility(which == PANE_START ? View.VISIBLE : View.GONE);
        paneQr.setVisibility(which == PANE_QR ? View.VISIBLE : View.GONE);
        paneScan.setVisibility(which == PANE_SCAN ? View.VISIBLE : View.GONE);
        paneCode.setVisibility(which == PANE_CODE ? View.VISIBLE : View.GONE);
        btnBack.setText(which == PANE_START ? Loc.t("Zurück", "Back") : Loc.t("Abbrechen", "Cancel"));
        if (which == PANE_START) {
            btnShowRecv.post(() -> {
                if (!destroyed && pane == PANE_START && btnShowRecv.getVisibility() == View.VISIBLE) btnShowRecv.requestFocus();
            });
        } else if (which == PANE_CODE) {
            etAddress.post(() -> {
                if (!destroyed && pane == PANE_CODE) etAddress.requestFocus();
            });
        } else {
            btnBack.post(() -> {
                if (!destroyed && pane == which) btnBack.requestFocus();
            });
        }
    }

    /** Stops running sessions and invalidates pending callbacks before a pane change. */
    private void stopActiveWork() {
        cancelQrSession(true);
        closeScan();
        opSeq++;
        netBusy = false;
        preparing = false;
        codeConnecting = false;
        btnCodeConnect.setEnabled(true);
    }

    /** Shows the start pane and stops every running session. */
    private void showStartPane() {
        stopActiveWork();
        refreshSummary();
        showPane(PANE_START);
    }

    private void cancelQrSession(boolean removeTimeout) {
        if (removeTimeout) ui.removeCallbacks(qrTimeout);
        if (server != null) {
            server.stop();
            server = null;
        }
    }

    private void handleBack() {
        if (pane != PANE_START) {
            showStartPane();
            showStartStatus(null, 0);
            return;
        }
        finish();
    }

    // ------------------------------------------------------------ manual code entry

    private void openCodePane() {
        if (destroyed) return;
        stopActiveWork();
        etAddress.setText("");
        etCode.setText("");
        showStartStatus(null, 0);
        showCodeStatus(null, 0);
        showPane(PANE_CODE);
    }

    private void showCodeStatus(String msg, int colorRes) {
        if (msg == null || msg.trim().isEmpty()) {
            tvCodeStatus.setVisibility(View.GONE);
            tvCodeStatus.setText("");
            return;
        }
        tvCodeStatus.setText(msg);
        if (colorRes != 0) tvCodeStatus.setTextColor(getResources().getColor(colorRes));
        tvCodeStatus.setVisibility(View.VISIBLE);
    }

    private void onCodeConnect() {
        if (destroyed || pane != PANE_CODE || codeConnecting) return;
        String address = etAddress.getText().toString();
        String code = etCode.getText().toString();
        final Transfer.QrInfo qr = Transfer.parseManual(address, code);
        if (qr == null) {
            String msg = Transfer.parseAddress(address) == null
                    ? Loc.t("Bitte die Adresse mit Port eintragen, z. B. 192.168.1.20:41234.",
                            "Please enter the address with port, e.g. 192.168.1.20:41234.")
                    : Loc.t("Bitte den 8-Zeichen-Code prüfen, z. B. K7Q2 M9XD.",
                            "Please check the 8-character code, e.g. K7Q2 M9XD.");
            showCodeStatus(msg, R.color.danger);
            return;
        }
        etCode.setText(Transfer.formatCode(qr.token));
        codeConnecting = true;
        btnCodeConnect.setEnabled(false);
        showCodeStatus(Loc.t("Verbinde …", "Connecting …"), R.color.accent);
        final int op = ++opSeq;
        exec.execute(() -> {
            Transfer.QrInfo info = null;
            String err = null;
            try {
                info = Transfer.fetchInfo(qr);
            } catch (Exception e) {
                err = codeErrorText(e);
            }
            final Transfer.QrInfo fInfo = info;
            final String fErr = err;
            ui.post(() -> {
                if (destroyed || isFinishing() || pane != PANE_CODE || op != opSeq) return;
                codeConnecting = false;
                btnCodeConnect.setEnabled(true);
                if (fInfo == null) {
                    showCodeStatus(fErr != null ? fErr : codeErrorText(null), R.color.danger);
                    return;
                }
                showStartPane();
                handleInfo(fInfo);
            });
        });
    }

    private static String codeErrorText(Exception e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        if ("http_403".equals(m)) {
            return Loc.t("Der Code ist falsch oder abgelaufen. Bitte auf dem anderen Gerät einen neuen Code zeigen.",
                    "The code is wrong or expired. Show a new code on the other device.");
        }
        if ("http_404".equals(m) || "http_400".equals(m) || "http_413".equals(m)) {
            return Loc.t("Das andere Gerät hat die Anfrage abgelehnt. Bitte Adresse und Code prüfen.",
                    "The other device rejected the request. Please check the address and code.");
        }
        if ("bad_info".equals(m)) {
            return Loc.t("Das andere Gerät hat eine ungültige Antwort gegeben. Bitte Adresse und Code prüfen.",
                    "The other device gave an invalid answer. Please check the address and code.");
        }
        return Loc.t("Keine Verbindung. Bitte Adresse prüfen und ob beide Geräte im selben WLAN sind.",
                "No connection. Please check the address and that both devices are on the same Wi-Fi.");
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    // ------------------------------------------------------------ QR display + local server

    private int qrSizePx() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels;
        int h = dm.heightPixels;
        // Height 30% leaves room for the code and address under the QR code on TV screens.
        int qr = (int) Math.min(w * 0.62f, h * 0.30f);
        int min = Math.round(160 * dm.density);
        int max = Math.round(640 * dm.density);
        if (qr < min) qr = Math.min(min, Math.min(w, h) - 48);
        if (qr > max) qr = max;
        return Math.max(200, qr);
    }

    private void startQr(final boolean sendMode) {
        if (destroyed || preparing) return;
        showStartStatus(null, 0);
        if (sendMode && prefs.getProviders().isEmpty()) {
            showStartStatus(Loc.t("Auf diesem Gerät sind keine Anbieter gespeichert. Es gibt nichts zu senden.",
                    "No providers are saved on this device. Nothing to send."), R.color.warn);
            return;
        }
        final List<String> hosts = Transfer.localAddresses();
        if (hosts.isEmpty()) {
            showStartStatus(Loc.t("Kein WLAN oder Netzwerk gefunden. Bitte beide Geräte mit demselben WLAN verbinden.",
                    "No Wi-Fi or network found. Please connect both devices to the same Wi-Fi."), R.color.danger);
            return;
        }
        preparing = true;
        netBusy = false;
        final int op = ++opSeq;
        final String token = Transfer.randomToken();
        final String payloadJson = sendMode ? prefs.buildTransfer(deviceLabel).toString() : null;
        final int qrPx = qrSizePx();
        exec.execute(() -> {
            Transfer.TransferServer srv = null;
            Bitmap bmp = null;
            try {
                srv = Transfer.startServer(sendMode, token, payloadJson, deviceLabel, serverListener);
                String content = Transfer.buildQrContent(sendMode, hosts, srv.getPort(), token, deviceLabel);
                bmp = Transfer.qrBitmap(content, qrPx);
            } catch (final Exception e) {
                if (srv != null) srv.stop();
            }
            final Transfer.TransferServer fs = srv;
            final Bitmap fb = bmp;
            ui.post(() -> {
                if (op == opSeq) preparing = false;
                if (op != opSeq) {
                    if (fs != null) fs.stop();
                    return;
                }
                if (destroyed) {
                    if (fs != null) fs.stop();
                    return;
                }
                if (fs == null || fb == null) {
                    showStartPane();
                    showStartStatus(Loc.t("QR-Code konnte nicht erstellt werden. Bitte erneut versuchen.",
                            "The QR code could not be created. Please try again."), R.color.danger);
                    return;
                }
                if (!resumed || pane != PANE_START) {
                    // The screen was left while the QR code was being prepared: do not keep a server open.
                    fs.stop();
                    showStartPane();
                    showStartStatus(Loc.t("Übertragung abgebrochen. Bitte erneut versuchen.",
                            "Transfer cancelled. Please try again."), R.color.warn);
                    return;
                }
                server = fs;
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ivQr.getLayoutParams();
                lp.width = qrPx;
                lp.height = qrPx;
                ivQr.setLayoutParams(lp);
                ivQr.setImageBitmap(fb);
                tvQrTitle.setText(sendMode ? Loc.t("Daten senden", "Send data") : Loc.t("Daten empfangen", "Receive data"));
                tvQrHint.setText(sendMode ? R.string.transfer_qr_hint_send : R.string.transfer_qr_hint_recv);
                tvQrAddress.setText(Loc.t("Adresse: ", "Address: ") + hosts.get(0) + ":" + fs.getPort());
                tvQrCode.setText(Loc.t("Code: ", "Code: ") + Transfer.formatCode(token));
                tvQrStatus.setTextColor(getResources().getColor(R.color.accent_light));
                tvQrStatus.setText(Loc.t("Warte auf das andere Gerät …", "Waiting for the other device …"));
                showPane(PANE_QR);
                ui.removeCallbacks(qrTimeout);
                ui.postDelayed(qrTimeout, Transfer.SESSION_TIMEOUT_MS);
            });
        });
    }

    private void handleReceivedJson(String json) {
        if (destroyed || isFinishing()) return;
        JSONObject clean = null;
        try {
            clean = Prefs.sanitizeTransfer(new JSONObject(json));
        } catch (Exception ignored) { }
        if (clean == null) {
            showStartStatus(Loc.t("Ungültige Daten empfangen. Nichts geändert.", "Invalid data received. Nothing changed."), R.color.danger);
            return;
        }
        showReceiveDialog(clean);
    }

    private void showReceiveDialog(final JSONObject clean) {
        Prefs.TransferSummary sum = Prefs.summarizeTransfer(clean);
        String from = sum.device.isEmpty()
                ? Loc.t("vom anderen Gerät", "from the other device")
                : Loc.t("von ", "from ") + "\"" + sum.device + "\"";
        String msg = Loc.t("Empfangene Daten ", "Received data ") + from + ":\n" + summaryText(sum)
                + "\n\n" + Loc.t("Ersetzen: Alle Anbieter und lokalen Daten auf diesem Gerät werden ersetzt.\nZusammenführen: Vorhandene Anbieter und ihre Profile bleiben; fehlende Server und neue Anbieter kommen dazu.",
                "Replace: All providers and local data on this device are replaced.\nMerge: Existing providers and their profiles stay; missing servers and new providers are added.");
        new AlertDialog.Builder(this)
                .setTitle(Loc.t("Daten übernehmen?", "Import data?"))
                .setMessage(msg)
                .setPositiveButton(Loc.t("Ersetzen", "Replace"), (d, w) -> applyTransfer(clean, false))
                .setNeutralButton(Loc.t("Zusammenführen", "Merge"), (d, w) -> applyTransfer(clean, true))
                .setNegativeButton(Loc.t("Abbrechen", "Cancel"), (d, w) -> {
                    if (!destroyed && pane == PANE_START) showStartStatus(Loc.t("Nichts übernommen.", "Nothing imported."), R.color.warn);
                })
                .show();
    }

    private void applyTransfer(JSONObject clean, boolean merge) {
        if (destroyed) return;
        final Prefs.ImportResult r = prefs.importTransfer(clean, merge);
        if (!r.ok) {
            showStartPane();
            showStartStatus(Loc.t("Die Daten konnten nicht übernommen werden.", "The data could not be imported."), R.color.danger);
            return;
        }
        if (merge && !r.replaced && r.added + r.updated == 0) {
            showStartPane();
            showStartStatus(Loc.t("Nichts übernommen: Die Anbieterliste ist bereits voll (höchstens 10 Anbieter).",
                    "Nothing imported: the provider list is already full (at most 10 providers)."), R.color.warn);
            return;
        }
        Api.clearCache(getApplicationContext());
        String msg;
        if (merge && !r.replaced) {
            msg = Loc.t("Übernommen: ", "Imported: ")
                    + countLabel(r.added, "neuer Anbieter", "neue Anbieter", "new provider", "new providers")
                    + ", " + countLabel(r.updated, "aktualisiert", "aktualisiert", "updated", "updated");
            if (r.skipped > 0) msg += ", " + countLabel(r.skipped, "übersprungen (Liste voll)", "übersprungen (Liste voll)", "skipped (list full)", "skipped (list full)");
        } else {
            msg = Loc.t("Übernommen: ", "Imported: ") + countLabel(r.total, "Anbieter", "Anbieter", "provider", "providers");
        }
        Toast.makeText(this, msg + ".", Toast.LENGTH_LONG).show();
        openMainFresh();
    }

    private void openMainFresh() {
        Intent m = new Intent(this, MainActivity.class);
        m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(m);
        finish();
    }

    // ------------------------------------------------------------ camera scanner

    private boolean hasCameraPermission() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void onScanClicked() {
        if (destroyed) return;
        showStartStatus(null, 0);
        if (!hasCameraPermission()) {
            if (Build.VERSION.SDK_INT >= 23) {
                requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            }
            return;
        }
        startScan();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_CAMERA) return;
        boolean granted = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            startScan();
        } else {
            showStartPane();
            showStartStatus(Loc.t("Ohne Kamera-Erlaubnis kann kein QR-Code gescannt werden. QR-Codes anzeigen und Code eintippen gehen weiterhin.",
                    "Without camera permission no QR code can be scanned. Showing QR codes and entering the code still work."), R.color.warn);
        }
    }

    private void startScan() {
        if (destroyed) return;
        stopActiveWork();
        scanActive = true;
        scanEpoch++;
        ivQr.setImageDrawable(null);
        showScanSearching();
        surfaceReady = scanPreview.getHolder().getSurface() != null && scanPreview.getHolder().getSurface().isValid();
        showPane(PANE_SCAN);
        updateScanControls();
        if (surfaceReady && resumed) openCamera();
    }

    private void showScanSearching() {
        tvScanStatus.setTextColor(getResources().getColor(R.color.accent_light));
        tvScanStatus.setText(Loc.t("Suche QR-Code …", "Looking for QR code …"));
    }

    private void closeScan() {
        scanActive = false;
        scanEpoch++;
        stopCamera();
    }

    private void updateScanControls() {
        boolean torchShown = cameraReady && torchAvailable;
        btnTorch.setVisibility(torchShown ? View.VISIBLE : View.GONE);
        btnTorch.setText(torchOn ? R.string.transfer_torch_off : R.string.transfer_torch_on);
        boolean switchShown = cameraReady && hasFrontCamera && hasBackCamera;
        btnFront.setVisibility(switchShown ? View.VISIBLE : View.GONE);
        btnFront.setText(useFrontCamera ? R.string.transfer_back_camera : R.string.transfer_front_camera);
        rowScanTools.setVisibility(torchShown || switchShown ? View.VISIBLE : View.GONE);
    }

    private void onScanAgain() {
        if (destroyed || pane != PANE_SCAN || !scanActive) return;
        scanEpoch++;
        showScanSearching();
        surfaceReady = scanPreview.getHolder().getSurface() != null && scanPreview.getHolder().getSurface().isValid();
        updateScanControls();
        if (!cameraReady && resumed && surfaceReady && hasCameraPermission()) openCamera();
    }

    private void toggleTorch() {
        if (destroyed || !cameraReady || !torchAvailable) return;
        final Handler h = cameraHandler;
        if (h == null) return;
        h.post(() -> {
            if (camera == null || !torchAvailable || !scanActive) return;
            boolean want = !torchOn;
            boolean ok = false;
            try {
                Camera.Parameters p = camera.getParameters();
                List<String> modes = p.getSupportedFlashModes();
                if (modes != null && modes.contains(Camera.Parameters.FLASH_MODE_TORCH)) {
                    p.setFlashMode(want ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
                    camera.setParameters(p);
                    ok = true;
                }
            } catch (Throwable ignored) { }
            if (ok) {
                torchOn = want;
            } else {
                torchOn = false;
                torchAvailable = false;
            }
            ui.post(() -> {
                if (!destroyed) updateScanControls();
            });
        });
    }

    private void onFrontClicked() {
        if (destroyed || pane != PANE_SCAN || !scanActive || !cameraReady || !hasFrontCamera || !hasBackCamera) return;
        useFrontCamera = !useFrontCamera;
        scanEpoch++;
        showScanSearching();
        stopCamera();
        if (resumed && surfaceReady && hasCameraPermission()) openCamera();
    }

    private void openCamera() {
        if (destroyed || !scanActive || !resumed || pane != PANE_SCAN || !surfaceReady || !hasCameraPermission()) return;
        if (cameraReady) return;
        if (cameraThread == null) {
            cameraThread = new HandlerThread("novatv-qr-camera");
            cameraThread.start();
            cameraHandler = new Handler(cameraThread.getLooper());
        }
        final int gen = cameraGen;
        final boolean front = useFrontCamera;
        final SurfaceHolder holder = scanPreview.getHolder();
        cameraHandler.post(() -> openCameraOnThread(gen, front, holder));
    }

    private void openCameraOnThread(int gen, boolean front, SurfaceHolder holder) {
        if (gen != cameraGen || !scanActive || camera != null) return;
        Camera cam = null;
        boolean supportsTorch = false;
        try {
            int count = Camera.getNumberOfCameras();
            if (count <= 0) throw new IllegalStateException("no_camera");
            Camera.CameraInfo info = new Camera.CameraInfo();
            int chosen = front && frontCameraId >= 0 ? frontCameraId : backCameraId;
            if (chosen < 0) chosen = frontCameraId >= 0 ? frontCameraId : 0;
            if (chosen < 0 || chosen >= count) throw new IllegalStateException("no_camera");
            Camera.getCameraInfo(chosen, info);
            cam = Camera.open(chosen);
            Camera.Parameters p = cam.getParameters();
            if (p == null) throw new IllegalStateException("no_parameters");
            Camera.Size size = choosePreviewSize(p.getSupportedPreviewSizes());
            int pw;
            int ph;
            if (size != null) {
                p.setPreviewSize(size.width, size.height);
                pw = size.width;
                ph = size.height;
            } else if (p.getPreviewSize() != null) {
                pw = p.getPreviewSize().width;
                ph = p.getPreviewSize().height;
            } else {
                throw new IllegalStateException("no_preview_size");
            }
            List<String> modes = p.getSupportedFocusModes();
            if (modes != null) {
                if (modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                } else if (modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
                } else if (modes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                }
            }
            List<String> flashModes = p.getSupportedFlashModes();
            supportsTorch = flashModes != null && flashModes.contains(Camera.Parameters.FLASH_MODE_TORCH);
            if (supportsTorch) {
                try { p.setFlashMode(Camera.Parameters.FLASH_MODE_OFF); } catch (Throwable ignored) { }
            }
            cam.setParameters(p);
            cam.setDisplayOrientation(displayOrientation(info));
            cam.setPreviewDisplay(holder);
            final int fw = pw;
            final int fh = ph;
            final Camera opened = cam;
            cam.setPreviewCallback((data, c) -> onPreviewFrame(gen, opened, fw, fh, data));
            boolean stale = true;
            synchronized (cameraLock) {
                if (gen == cameraGen && scanActive && camera == null) {
                    camera = cam;
                    handledEpoch = -1;
                    cameraReady = true;
                    torchAvailable = supportsTorch;
                    torchOn = false;
                    stale = false;
                }
            }
            if (stale) {
                releaseCameraQuietly(cam);
                return;
            }
            cam.startPreview();
        } catch (Throwable t) {
            synchronized (cameraLock) {
                if (camera == cam) camera = null;
                if (gen == cameraGen) {
                    cameraReady = false;
                    torchAvailable = false;
                    torchOn = false;
                }
            }
            if (cam != null) releaseCameraQuietly(cam);
            if (gen == cameraGen && scanActive) {
                ui.post(() -> {
                    if (destroyed || gen != cameraGen || !scanActive || pane != PANE_SCAN) return;
                    tvScanStatus.setTextColor(getResources().getColor(R.color.danger));
                    tvScanStatus.setText(Loc.t("Die Kamera konnte nicht geöffnet werden. Bitte „Erneut scannen“ drücken.",
                            "The camera could not be opened. Please tap “Scan again”."));
                    updateScanControls();
                });
            }
            return;
        }
        ui.post(() -> {
            if (!destroyed && gen == cameraGen) updateScanControls();
        });
    }

    private void onPreviewFrame(int gen, Camera cam, int width, int height, byte[] data) {
        if (data == null || gen != cameraGen || camera != cam || !scanActive) return;
        int epoch = scanEpoch;
        if (epoch == handledEpoch) return;
        String text = Transfer.decodeQr(data, width, height);
        if (text == null) return;
        if (gen != cameraGen || camera != cam || !scanActive || epoch != scanEpoch) return;
        handledEpoch = epoch;
        ui.post(() -> onQrScanned(text, epoch));
    }

    private static Camera.Size choosePreviewSize(List<Camera.Size> sizes) {
        if (sizes == null || sizes.isEmpty()) return null;
        Camera.Size best = null;
        long bestScore = Long.MAX_VALUE;
        for (Camera.Size s : sizes) {
            if (s == null || s.width <= 0 || s.height <= 0) continue;
            if (s.width > 1920 || s.height > 1920) continue;
            long area = (long) s.width * s.height;
            // 4:3 (1280x960) fits the preview area and keeps QR codes square for the decoder.
            long score = Math.abs(area - 1280L * 960L);
            if (s.width > 1280) score += 1000000L;
            if (area < 640L * 480L) score += 2000000L;
            if (Math.abs(s.width * 3 - s.height * 4) > 4) score += 300000L;
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best != null ? best : sizes.get(0);
    }

    private int displayOrientation(Camera.CameraInfo info) {
        int rotation = 0;
        try {
            rotation = getWindowManager().getDefaultDisplay().getRotation();
        } catch (Throwable ignored) { }
        int degrees;
        if (rotation == Surface.ROTATION_90) degrees = 90;
        else if (rotation == Surface.ROTATION_180) degrees = 180;
        else if (rotation == Surface.ROTATION_270) degrees = 270;
        else degrees = 0;
        int result;
        if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
            result = (info.orientation + degrees) % 360;
            result = (360 - result) % 360;
        } else {
            result = (info.orientation - degrees + 360) % 360;
        }
        return result;
    }

    private void stopCamera() {
        synchronized (cameraLock) {
            cameraGen++;
            cameraReady = false;
            torchAvailable = false;
            torchOn = false;
        }
        Handler h = cameraHandler;
        if (h != null) h.post(this::releaseCurrentCamera);
        updateScanControls();
    }

    private void releaseCurrentCamera() {
        if (camera != null) {
            releaseCameraQuietly(camera);
            camera = null;
        }
        handledEpoch = -1;
    }

    private static void releaseCameraQuietly(Camera cam) {
        if (cam == null) return;
        try { cam.setPreviewCallback(null); } catch (Throwable ignored) { }
        try { cam.stopPreview(); } catch (Throwable ignored) { }
        try { cam.release(); } catch (Throwable ignored) { }
    }

    private void onQrScanned(String text, int epoch) {
        if (destroyed || isFinishing() || pane != PANE_SCAN || !scanActive || epoch != scanEpoch) return;
        final Transfer.QrInfo info = Transfer.parseQr(text);
        if (info == null) {
            // Keep the scanner open so the user can retry or switch to the typed code at once.
            tvScanStatus.setTextColor(getResources().getColor(R.color.danger));
            tvScanStatus.setText(Loc.t("Das ist kein NovaTV-Übertragungscode. Bitte „Erneut scannen“ drücken.",
                    "This is not a NovaTV transfer code. Please tap “Scan again”."));
            return;
        }
        showStartPane();
        handleInfo(info);
    }

    private void handleInfo(final Transfer.QrInfo info) {
        if (destroyed || isFinishing()) return;
        if (info.sendMode) {
            // The other device offers its data: fetch it, then ask how to apply it.
            final int op = ++opSeq;
            netBusy = true;
            showStartStatus(Loc.t("Verbinde …", "Connecting …"), R.color.accent);
            exec.execute(() -> {
                String json = null;
                String err = null;
                try {
                    json = Transfer.pull(info);
                } catch (Exception e) {
                    err = sendErrorText(e);
                }
                final String fj = json;
                final String fe = err;
                ui.post(() -> {
                    if (destroyed || isFinishing() || op != opSeq || pane != PANE_START) return;
                    netBusy = false;
                    showStartPane();
                    if (fe != null) {
                        showStartStatus(Loc.t("Keine Verbindung zum anderen Gerät. ", "No connection to the other device. ") + fe, R.color.danger);
                        return;
                    }
                    JSONObject clean = null;
                    try {
                        clean = Prefs.sanitizeTransfer(new JSONObject(fj));
                    } catch (Exception ignored) { }
                    if (clean == null) {
                        showStartStatus(Loc.t("Ungültige Daten empfangen. Nichts geändert.", "Invalid data received. Nothing changed."), R.color.danger);
                        return;
                    }
                    showStartStatus(null, 0);
                    showReceiveDialog(clean);
                });
            });
        } else {
            // The other device waits for data: confirm, then push this device's data.
            if (prefs.getProviders().isEmpty()) {
                showStartStatus(Loc.t("Auf diesem Gerät sind keine Anbieter gespeichert. Es gibt nichts zu senden.",
                        "No providers are saved on this device. Nothing to send."), R.color.warn);
                return;
            }
            final JSONObject payload = prefs.buildTransfer(deviceLabel);
            Prefs.TransferSummary sum = Prefs.summarizeTransfer(Prefs.sanitizeTransfer(payload));
            String target = info.device.isEmpty() ? Loc.t("das andere Gerät", "the other device") : "\"" + info.device + "\"";
            String msg = Loc.t("Diese Daten werden an ", "This data will be sent to ") + target + Loc.t(" gesendet:", ":")
                    + "\n" + summaryText(sum)
                    + "\n\n" + Loc.t("Der andere Bildschirm muss die Übernahme noch bestätigen.", "The other screen must still confirm the import.");
            new AlertDialog.Builder(this)
                    .setTitle(Loc.t("Daten senden?", "Send data?"))
                    .setMessage(msg)
                    .setPositiveButton(Loc.t("Senden", "Send"), (d, w) -> {
                        final int op = ++opSeq;
                        netBusy = true;
                        showStartStatus(Loc.t("Sende Daten …", "Sending data …"), R.color.accent);
                        final String payloadJson = payload.toString();
                        exec.execute(() -> {
                            String err = null;
                            try {
                                Transfer.push(info, payloadJson);
                            } catch (Exception e) {
                                err = sendErrorText(e);
                            }
                            final String fe = err;
                            ui.post(() -> {
                                if (destroyed || isFinishing() || op != opSeq || pane != PANE_START) return;
                                netBusy = false;
                                showStartPane();
                                if (fe != null) {
                                    showStartStatus(Loc.t("Senden fehlgeschlagen. ", "Sending failed. ") + fe, R.color.danger);
                                } else {
                                    showStartStatus(Loc.t("Daten wurden gesendet. Bestätige die Übernahme auf dem anderen Gerät.",
                                            "Data was sent. Confirm the import on the other device."), R.color.ok);
                                }
                            });
                        });
                    })
                    .setNegativeButton(Loc.t("Abbrechen", "Cancel"), (d, w) -> showStartStatus(null, 0))
                    .show();
        }
    }

    private static String sendErrorText(Exception e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        if ("http_403".equals(m)) {
            return Loc.t("Der Code ist nicht mehr gültig. Bitte auf dem anderen Gerät einen neuen Code zeigen.",
                    "The code is no longer valid. Show a new code on the other device.");
        }
        if ("http_404".equals(m) || "http_400".equals(m) || "http_413".equals(m)) {
            return Loc.t("Das andere Gerät hat die Daten abgelehnt.", "The other device rejected the data.");
        }
        return Loc.t("Bitte prüfen, ob beide Geräte im selben WLAN sind und der Code noch angezeigt wird.",
                "Please check that both devices are on the same Wi-Fi and the code is still shown.");
    }

    // ------------------------------------------------------------ lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (pane == PANE_SCAN && scanActive && surfaceReady && hasCameraPermission()) openCamera();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (pane == PANE_QR) {
            cancelQrSession(true);
            showStartPane();
            showStartStatus(Loc.t("Übertragung abgebrochen. Bitte erneut versuchen.", "Transfer cancelled. Please try again."), R.color.warn);
        } else if (pane == PANE_SCAN) {
            scanEpoch++;
            stopCamera();
            showScanSearching();
        } else if (pane == PANE_CODE) {
            if (codeConnecting) {
                opSeq++;
                codeConnecting = false;
                btnCodeConnect.setEnabled(true);
                showCodeStatus(Loc.t("Verbindung abgebrochen. Bitte erneut versuchen.",
                        "Connection cancelled. Please try again."), R.color.warn);
            }
        } else if (netBusy || preparing) {
            opSeq++;
            netBusy = false;
            preparing = false;
            showStartStatus(Loc.t("Übertragung abgebrochen. Bitte erneut versuchen.", "Transfer cancelled. Please try again."), R.color.warn);
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        opSeq++;
        netBusy = false;
        cancelQrSession(true);
        closeScan();
        if (cameraThread != null) {
            cameraThread.quitSafely();
            cameraThread = null;
            cameraHandler = null;
        }
        exec.shutdownNow();
        super.onDestroy();
    }
}
