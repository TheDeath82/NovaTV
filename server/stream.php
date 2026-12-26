<?php
declare(strict_types=1);

/**
 * Stream redirect. The player requests this URL; the server checks the device
 * token and redirects (302) to the real provider stream. Provider credentials
 * appear only in this redirect URL, never in the app's API calls. Host +
 * credentials follow the device's active_provider (0 = server 1, 1 = server 2,
 * 2 = server 3). Only this one server is used for the redirect.
 *
 *   GET stream.php?token=..&kind=live|movie|series&id=123&ext=ts|mp4|mkv|m3u8
 *   GET stream.php?token=..&kind=catchup&id=123&start=YYYY-MM-DD:HH-MM&dur=60
 */

require __DIR__ . '/config.php';
require __DIR__ . '/inc.php';

function stream_deny(int $httpCode, string $msg): void
{
    http_response_code($httpCode);
    header('Content-Type: text/plain; charset=utf-8');
    header('Cache-Control: no-store');
    exit($msg);
}

$db = db_read();
$token = trim((string)($_GET['token'] ?? ''));
if ($token === '') stream_deny(403, 'Zugriff verweigert.');

$dev = find_device_by_token($db, $token);
if (!$dev) stream_deny(403, 'Zugriff verweigert.');

$state = device_state($db, $dev);
if (!$state['ok']) stream_deny(403, $state['message']);

$kind = trim((string)($_GET['kind'] ?? ''));
$id = trim((string)($_GET['id'] ?? ''));
$ext = trim((string)($_GET['ext'] ?? ''));

if (!in_array($kind, ['live', 'movie', 'series', 'catchup'], true)) {
    http_response_code(400);
    exit('Ungültige Anfrage.');
}
$id = preg_replace('/[^A-Za-z0-9_\-]/', '', $id);
$ext = preg_replace('/[^A-Za-z0-9]/', '', $ext);
if ($id === '') {
    http_response_code(400);
    exit('Ungültige Anfrage.');
}

$start = '';
$dur = 0;
if ($kind === 'catchup') {
    $start = trim((string)($_GET['start'] ?? ''));
    $durRaw = trim((string)($_GET['dur'] ?? ''));
    $dt = null;
    if (preg_match('/^\d{4}-\d{2}-\d{2}:\d{2}-\d{2}$/', $start)) {
        $dt = DateTime::createFromFormat('!Y-m-d:H-i', $start);
        if ($dt === false || $dt->format('Y-m-d:H-i') !== $start) $dt = null;
    }
    if ($dt === null) {
        json_error('bad_request', 'Ungültiger Start-Zeitpunkt (erwartet YYYY-MM-DD:HH-MM).', 400);
    }
    if (!preg_match('/^\d{1,3}$/', $durRaw) || (int)$durRaw < 1 || (int)$durRaw > 600) {
        json_error('bad_request', 'Ungültige Dauer (1 bis 600 Minuten).', 400);
    }
    $dur = (int)$durRaw;
    $ext = 'ts';
} else {
    if ($ext === '') $ext = $kind === 'live' ? 'ts' : 'mp4';
}

$target = xtream_target($dev);
if ($target === null) {
    stream_deny(409, 'Für dieses Gerät sind keine IPTV-Zugangsdaten hinterlegt.');
}
$host = (string)$target['host'];
$user = (string)$target['user'];
$pass = (string)$target['pass'];

if ($kind === 'catchup') {
    $url = $host . '/timeshift/' . rawurlencode($user) . '/' . rawurlencode($pass) . '/' . $dur . '/' . rawurlencode($start) . '/' . $id . '.ts';
} else {
    $path = $kind === 'live' ? 'live' : ($kind === 'movie' ? 'movie' : 'series');
    $url = $host . '/' . $path . '/' . rawurlencode($user) . '/' . rawurlencode($pass) . '/' . $id . '.' . $ext;
}

header('Cache-Control: no-store');
header('Location: ' . $url, true, 302);
exit;
