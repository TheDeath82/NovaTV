<?php
declare(strict_types=1);

/**
 * Xtream Codes proxy. The device authenticates with its token; the server adds
 * the Xtream credentials, so they never leave the server. A device can hold
 * several provider groups, each with up to three servers of the same provider.
 * The active provider group (xtream_group) is used; inside it the active server
 * (0..2) is tried first, then its other servers. Other provider groups are never
 * tried automatically (they may deliver a different playlist).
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
if ($token === '') json_error('unauthorized', T('Keine Sitzung vorhanden.', 'No session.'), 401);

$dev = find_device_by_token($db, $token);
if (!$dev) json_error('unauthorized', T('Die Sitzung ist ungültig. Bitte das Gerät neu freigeben.', 'The session is invalid. Please approve the device again.'), 401);

$state = device_state($db, $dev);
if (!$state['ok']) json_error($state['code'], $state['message'], 403);

$action = strtolower(trim((string)($_GET['action'] ?? '')));
$action = preg_replace('/[^a-z_]/', '', $action);
if ($action === '') json_error('missing_action', T('Keine Aktion angegeben.', 'No action given.'), 400);

if (!xtream_providers($dev)) {
    json_error('xtream_not_configured', T('Für dieses Gerät sind noch keine IPTV-Zugangsdaten hinterlegt. Bitte wende dich an deinen Administrator.', 'No IPTV credentials are stored for this device yet. Contact your administrator.'), 409);
}

$params = ['action' => $action];
foreach (['category_id', 'stream_id', 'vod_id', 'series_id', 'limit', 'episode_id'] as $k) {
    if (isset($_GET[$k]) && $_GET[$k] !== '') $params[$k] = (string)$_GET[$k];
}

[$ok, $body, $providerIdx, $code, $err] = xtream_api($dev, $params, 30);
if (!$ok) {
    $msg = T('Der IPTV-Server ist nicht erreichbar (HTTP ' . $code . ').', 'The IPTV server is not reachable (HTTP ' . $code . ').');
    if ($err === 'empty') $msg = T('Der IPTV-Server hat eine leere Antwort geliefert.', 'The IPTV server sent an empty response.');
    elseif ($err === 'bad_json') $msg = T('Der IPTV-Server hat keine gültige JSON-Antwort geliefert.', 'The IPTV server did not send valid JSON.');
    elseif ($err === 'rejected' || $err === 'error') $msg = T('Der IPTV-Server hat die Zugangsdaten abgelehnt oder einen Fehler gemeldet.', 'The IPTV server rejected the credentials or reported an error.');
    json_error('xtream_unreachable', $msg, 502);
}

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
echo $body;
