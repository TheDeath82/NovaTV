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
import android.widget.Button;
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
 * The QR code only contains a local network address and a one-time token; the data itself goes
 * directly over the local network. Devices without a camera (TV, TV box) show QR codes only.
 */
public class TransferActivity extends Activity {
    private static final int REQ_CAMERA = 431;
    private static final int PANE_START = 0;
    private static final int PANE_QR = 1;
    private static final int PANE_SCAN = 2;

    private Prefs prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    private LinearLayout paneStart;
    private LinearLayout paneQr;
    private LinearLayout paneScan;
    private TextView tvSummary;
    private TextView tvStartStatus;
    private TextView tvQrTitle;
    private TextView tvQrHint;
    private TextView tvQrStatus;
    private TextView tvScanStatus;
    private ImageView ivQr;
    private SurfaceView scanPreview;
    private Button btnShowRecv;
    private Button btnShowSend;
    private Button btnScan;
    private Button btnBack;

    private int pane = PANE_START;
    private boolean destroyed = false;
    private volatile boolean resumed = false;
    private boolean preparing = false;
    private boolean hasCamera = false;
    private String deviceLabel = "";

    // QR session (local server)
    private Transfer.TransferServer server;

    // camera scanner
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private volatile Camera camera;
    private volatile boolean scanActive = false;
    private volatile boolean cameraOpening = false;
    private volatile boolean decodeBusy = false;
    private volatile boolean qrHandled = false;
    private boolean surfaceReady = false;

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
        tvSummary = findViewById(R.id.tvTransferSummary);
        tvStartStatus = findViewById(R.id.tvStartStatus);
        tvQrTitle = findViewById(R.id.tvQrTitle);
        tvQrHint = findViewById(R.id.tvQrHint);
        tvQrStatus = findViewById(R.id.tvQrStatus);
        tvScanStatus = findViewById(R.id.tvScanStatus);
        ivQr = findViewById(R.id.ivQr);
        scanPreview = findViewById(R.id.scanPreview);
        btnShowRecv = findViewById(R.id.btnShowRecv);
        btnShowSend = findViewById(R.id.btnShowSend);
        btnScan = findViewById(R.id.btnScan);
        btnBack = findViewById(R.id.btnTransferBack);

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

        btnShowRecv.setOnClickListener(v -> startQr(false));
        btnShowSend.setOnClickListener(v -> startQr(true));
        btnScan.setOnClickListener(v -> onScanClicked());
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
            return Camera.getNumberOfCameras() > 0;
        } catch (Throwable t) {
            return getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY);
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
        btnBack.setText(which == PANE_START ? Loc.t("Zurück", "Back") : Loc.t("Abbrechen", "Cancel"));
        if (which == PANE_START) {
            btnShowRecv.post(() -> {
                if (!destroyed && pane == PANE_START && btnShowRecv.getVisibility() == View.VISIBLE) btnShowRecv.requestFocus();
            });
        } else {
            btnBack.post(() -> {
                if (!destroyed && pane == which) btnBack.requestFocus();
            });
        }
    }

    /** Shows the start pane and stops every running session. */
    private void showStartPane() {
        cancelQrSession(true);
        closeScan();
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
        if (pane == PANE_QR || pane == PANE_SCAN) {
            cancelQrSession(true);
            closeScan();
            showStartPane();
            showStartStatus(null, 0);
            return;
        }
        finish();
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
        int qr = (int) Math.min(w * 0.62f, h * 0.42f);
        int min = Math.round(180 * dm.density);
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
        final String token = Transfer.randomToken();
        final String payloadJson = sendMode ? prefs.buildTransfer(deviceLabel).toString() : null;
        final int qrPx = qrSizePx();
        exec.execute(() -> {
            Transfer.TransferServer srv = null;
            Bitmap bmp = null;
            try {
                srv = Transfer.startServer(sendMode, token, payloadJson, serverListener);
                String content = Transfer.buildQrContent(sendMode, hosts, srv.getPort(), token, deviceLabel);
                bmp = Transfer.qrBitmap(content, qrPx);
            } catch (final Exception e) {
                if (srv != null) srv.stop();
            }
            final Transfer.TransferServer fs = srv;
            final Bitmap fb = bmp;
            ui.post(() -> {
                preparing = false;
                if (destroyed || fs == null || fb == null) {
                    if (fs != null) fs.stop();
                    if (!destroyed) {
                        showStartPane();
                        showStartStatus(Loc.t("QR-Code konnte nicht erstellt werden. Bitte erneut versuchen.",
                                "The QR code could not be created. Please try again."), R.color.danger);
                    }
                    return;
                }
                if (pane != PANE_START) {
                    fs.stop();
                    return;
                }
                if (!resumed) {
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
                tvQrStatus.setTextColor(getResources().getColor(R.color.accent_light));
                tvQrStatus.setText(Loc.t("Warte auf Scan …", "Waiting for scan …"));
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
            showStartPane();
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
            showStartStatus(Loc.t("Ohne Kamera-Erlaubnis kann kein QR-Code gescannt werden. QR-Codes anzeigen geht weiterhin.",
                    "Without camera permission no QR code can be scanned. Showing QR codes still works."), R.color.warn);
        }
    }

    private void startScan() {
        if (destroyed) return;
        cancelQrSession(true);
        scanActive = true;
        qrHandled = false;
        decodeBusy = false;
        surfaceReady = scanPreview.getHolder().getSurface() != null && scanPreview.getHolder().getSurface().isValid();
        ivQr.setImageDrawable(null);
        tvScanStatus.setTextColor(getResources().getColor(R.color.accent_light));
        tvScanStatus.setText(Loc.t("Suche QR-Code …", "Looking for QR code …"));
        showPane(PANE_SCAN);
        if (surfaceReady && resumed) openCamera();
    }

    private void closeScan() {
        scanActive = false;
        qrHandled = true;
        stopCamera();
    }

    private void openCamera() {
        if (destroyed || camera != null || cameraOpening || !scanActive || !hasCameraPermission()) return;
        if (cameraThread == null || cameraHandler == null) {
            cameraThread = new HandlerThread("novatv-qr-camera");
            cameraThread.start();
            cameraHandler = new Handler(cameraThread.getLooper());
        }
        cameraOpening = true;
        final SurfaceHolder holder = scanPreview.getHolder();
        cameraHandler.post(() -> {
            if (!scanActive || !resumed) {
                cameraOpening = false;
                return;
            }
            Camera cam = null;
            int pw = 0;
            int ph = 0;
            try {
                int count = Camera.getNumberOfCameras();
                if (count <= 0) throw new IllegalStateException("no_camera");
                Camera.CameraInfo info = new Camera.CameraInfo();
                int chosen = 0;
                for (int i = 0; i < count; i++) {
                    Camera.getCameraInfo(i, info);
                    if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                        chosen = i;
                        break;
                    }
                }
                Camera.getCameraInfo(chosen, info);
                cam = Camera.open(chosen);
                Camera.Parameters p = cam.getParameters();
                if (p == null) throw new IllegalStateException("no_parameters");
                Camera.Size size = choosePreviewSize(p.getSupportedPreviewSizes());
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
                cam.setParameters(p);
                cam.setDisplayOrientation(displayOrientation(info));
                cam.setPreviewDisplay(holder);
                final int fw = pw;
                final int fh = ph;
                cam.setPreviewCallback((data, c) -> {
                    if (!scanActive || qrHandled || decodeBusy || data == null) return;
                    decodeBusy = true;
                    String text = null;
                    try {
                        text = Transfer.decodeQr(data, fw, fh, false);
                    } finally {
                        decodeBusy = false;
                    }
                    if (text != null) {
                        qrHandled = true;
                        final String hit = text;
                        ui.post(() -> onQrScanned(hit));
                    }
                });
                if (!scanActive || !resumed) {
                    releaseCameraQuietly(cam);
                    cam = null;
                } else {
                    cam.startPreview();
                }
            } catch (Throwable t) {
                if (cam != null) releaseCameraQuietly(cam);
                cam = null;
            }
            final Camera opened = cam;
            cameraOpening = false;
            if (opened != null) {
                camera = opened;
            } else {
                ui.post(() -> {
                    if (destroyed || !scanActive || !resumed) return;
                    closeScan();
                    showStartPane();
                    showStartStatus(Loc.t("Die Kamera konnte nicht geöffnet werden.", "The camera could not be opened."), R.color.danger);
                });
            }
        });
    }

    private static Camera.Size choosePreviewSize(List<Camera.Size> sizes) {
        if (sizes == null || sizes.isEmpty()) return null;
        Camera.Size best = null;
        long bestScore = Long.MAX_VALUE;
        for (Camera.Size s : sizes) {
            if (s == null || s.width <= 0 || s.height <= 0) continue;
            if (s.width > 1920 || s.height > 1920) continue;
            long area = (long) s.width * s.height;
            long score = Math.abs(area - 921600L);
            if (s.width > 1280) score += 1000000L;
            if (area < 640L * 480L) score += 2000000L;
            // Square previews (emulator image camera) decode square QR codes best.
            if (s.width == s.height) score -= 150000L;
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
        final Handler h = cameraHandler;
        final Camera cam = camera;
        camera = null;
        if (h != null) {
            h.post(() -> {
                if (cam != null) releaseCameraQuietly(cam);
            });
        } else if (cam != null) {
            releaseCameraQuietly(cam);
        }
    }

    private static void releaseCameraQuietly(Camera cam) {
        if (cam == null) return;
        try { cam.setPreviewCallback(null); } catch (Throwable ignored) { }
        try { cam.stopPreview(); } catch (Throwable ignored) { }
        try { cam.release(); } catch (Throwable ignored) { }
    }

    private void onQrScanned(String text) {
        if (destroyed || isFinishing() || pane != PANE_SCAN || !scanActive) return;
        final Transfer.QrInfo info = Transfer.parseQr(text);
        closeScan();
        showStartPane();
        if (info == null) {
            showStartStatus(Loc.t("Das ist kein NovaTV-Übertragungscode.", "This is not a NovaTV transfer code."), R.color.danger);
            return;
        }
        if (info.sendMode) {
            // The other device offers its data: fetch it, then ask how to apply it.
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
                    if (destroyed || isFinishing()) return;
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
                                if (destroyed || isFinishing()) return;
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
            return Loc.t("Der QR-Code ist nicht mehr gültig. Bitte auf dem anderen Gerät einen neuen QR-Code zeigen.",
                    "The QR code is no longer valid. Show a new QR code on the other device.");
        }
        if ("http_404".equals(m) || "http_400".equals(m) || "http_413".equals(m)) {
            return Loc.t("Das andere Gerät hat die Daten abgelehnt.", "The other device rejected the data.");
        }
        return Loc.t("Bitte prüfen, ob beide Geräte im selben WLAN sind und der QR-Code noch angezeigt wird.",
                "Please check that both devices are on the same Wi-Fi and the QR code is still shown.");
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
            stopCamera();
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        cancelQrSession(true);
        scanActive = false;
        qrHandled = true;
        Camera cam = camera;
        camera = null;
        if (cam != null) releaseCameraQuietly(cam);
        if (cameraThread != null) {
            cameraThread.quitSafely();
            cameraThread = null;
            cameraHandler = null;
        }
        exec.shutdownNow();
        super.onDestroy();
    }
}
