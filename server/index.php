<?php
declare(strict_types=1);

require __DIR__ . '/config.php';
require __DIR__ . '/inc.php';

$db = db_read();
$s = $db['settings'];
$base = server_base_url();
$appUrl = $base . '/app.php';
$hasApk = is_file(__DIR__ . '/download/novatv.apk');
$adminUrl = $base . '/admin/';
$setupLink = 'novatv://setup?server=' . rawurlencode($base);
$https = is_https_request();
?>
<!DOCTYPE html>
<html lang="de">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title><?= h($s['app_name']) ?> – Download &amp; Einrichtung</title>
<style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; background: radial-gradient(900px 520px at 12% 0%, #0f2536 0%, #070b12 62%); color: #f1f5f9; min-height: 100vh; }
    .wrap { max-width: 760px; margin: 0 auto; padding: 46px 20px 60px; }
    h1 { margin: 0; font-size: 42px; letter-spacing: -1px; color: #22d3a6; }
    .sub { color: #94a3b8; margin: 6px 0 30px; font-size: 16px; }
    .card { background: #101a2be6; border: 1px solid #26364f; border-radius: 18px; padding: 24px; margin-bottom: 16px; }
    .card h2 { margin: 0 0 8px; font-size: 18px; }
    .card p { margin: 0 0 12px; color: #cbd5e1; line-height: 1.6; font-size: 15px; }
    .card p:last-child { margin-bottom: 0; }
    a.btn { display: inline-block; background: #22d3a6; color: #04251c; text-decoration: none; font-weight: 700; padding: 13px 22px; border-radius: 12px; font-size: 16px; }
    a.btn:hover { background: #7cf2d4; }
    a.btn.ghost { background: #0d1727; color: #f1f5f9; border: 1px solid #2a3a55; font-weight: 600; }
    code { background: #0a1322; border: 1px solid #1e2c45; border-radius: 6px; padding: 2px 7px; font-size: 14px; word-break: break-all; }
    ol { margin: 8px 0 0; padding-left: 20px; color: #cbd5e1; line-height: 1.8; font-size: 15px; }
    .muted { color: #94a3b8; font-size: 13px; line-height: 1.6; margin-top: 26px; }
    .row { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
    .warn { color: #fbbf24; font-size: 13px; line-height: 1.6; margin: 0 0 18px; }
</style>
</head>
<body>
<div class="wrap">
    <h1><?= h($s['app_name']) ?></h1>
    <p class="sub"><?= h($s['welcome_message']) ?></p>

    <?php if (!$https): ?>
        <p class="warn">Hinweis: Diese Seite läuft über HTTP (ohne Verschlüsselung). Für den Betrieb im Internet bitte HTTPS auf dem Server aktivieren.</p>
    <?php endif; ?>

    <div class="card">
        <h2>1. App installieren</h2>
        <p>Lade die APK herunter und installiere sie auf deinem Android-TV-Gerät, Fire-TV-Gerät oder Smartphone („Unbekannte Quellen“ erlauben).</p>
        <?php if ($hasApk): ?>
            <a class="btn" href="download/novatv.apk">NovaTV APK herunterladen</a>
        <?php else: ?>
            <p class="muted">Die APK liegt noch nicht im Ordner <code>download/</code>. Bitte <code>novatv.apk</code> dort ablegen.</p>
        <?php endif; ?>
    </div>

    <div class="card">
        <h2>2. Schnell-Einrichtung per Link</h2>
        <p>Sende diesen Link an das Gerät (z. B. per Messenger) oder öffne ihn dort. Die App startet dann mit vorausgefüllter Server-Adresse:</p>
        <p><code><?= h($setupLink) ?></code></p>
        <p class="muted" style="margin-top:0">Falls der Link auf dem Gerät nicht klickbar ist, Server-Adresse wie im nächsten Schritt von Hand eingeben.</p>
    </div>

    <div class="card">
        <h2>3. Server-Adresse in der App eingeben</h2>
        <p>Beim ersten Start fragt die App nach der Server-Adresse:</p>
        <p><code><?= h($base) ?></code></p>
        <p>Die App zeigt danach ihre <b>MAC-Adresse</b> und ein <b>Geräte-Passwort</b>. Beides wird aus dem Gerät erzeugt und ist einzigartig.</p>
    </div>

    <div class="card">
        <h2>4. Gerät freigeben</h2>
        <p>Öffne die Administration, melde dich an und gib das neue Gerät frei. Danach verbindet sich die App automatisch.</p>
        <div class="row">
            <a class="btn ghost" href="admin/">Zur Administration</a>
        </div>
    </div>

    <p class="muted">
        Server-Adresse für die App: <code><?= h($appUrl) ?></code><br>
        Administration: <code><?= h($adminUrl) ?></code><br>
        Einrichtungs-Link: <code><?= h($setupLink) ?></code>
    </p>
</div>
</body>
</html>
