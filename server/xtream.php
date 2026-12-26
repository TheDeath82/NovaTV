<?php
declare(strict_types=1);

/**
 * Xtream Codes proxy. The device authenticates with its token; the server adds
 * the Xtream credentials, so they never leave the server. Up to three servers of
 * the same provider can be saved per device. The active server (active_provider
 * 0..2) is tried first; if it fails, the other servers are tried automatically.
 *
 *   GET xtream.php?token=..&action=get_live_categories
 *   GET xtream.php?token=..&action=get_live_streams&category_id=1
 *   GET xtream.php?token=..&action=get_short_epg&stream_id=123&limit=2
 *   ...
 */

require __DIR__ . '/config.php';
require __DIR__ . '/inc.php';

$db = db_read();
$token = trim((string)($_GET['token'] ?? ''));
if ($token === '') json_error('unauthorized', 'Keine Sitzung vorhanden.', 401);

$dev = find_device_by_token($db, $token);
if (!$dev) json_error('unauthorized', 'Die Sitzung ist ungültig. Bitte das Gerät neu freigeben.', 401);

$state = device_state($db, $dev);
if (!$state['ok']) json_error($state['code'], $state['message'], 403);

$action = strtolower(trim((string)($_GET['action'] ?? '')));
$action = preg_replace('/[^a-z_]/', '', $action);
if ($action === '') json_error('missing_action', 'Keine Aktion angegeben.', 400);

if (!xtream_providers($dev)) {
    json_error('xtream_not_configured', 'Für dieses Gerät sind noch keine IPTV-Zugangsdaten hinterlegt. Bitte wende dich an deinen Administrator.', 409);
}

$params = ['action' => $action];
foreach (['category_id', 'stream_id', 'vod_id', 'series_id', 'limit', 'episode_id'] as $k) {
    if (isset($_GET[$k]) && $_GET[$k] !== '') $params[$k] = (string)$_GET[$k];
}

[$ok, $body, $providerIdx, $code, $err] = xtream_api($dev, $params, 30);
if (!$ok) {
    $msg = 'Der IPTV-Server ist nicht erreichbar (HTTP ' . $code . ').';
    if ($err === 'empty') $msg = 'Der IPTV-Server hat eine leere Antwort geliefert.';
    elseif ($err === 'bad_json') $msg = 'Der IPTV-Server hat keine gültige JSON-Antwort geliefert.';
    elseif ($err === 'rejected' || $err === 'error') $msg = 'Der IPTV-Server hat die Zugangsdaten abgelehnt oder einen Fehler gemeldet.';
    json_error('xtream_unreachable', $msg, 502);
}

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
echo $body;
