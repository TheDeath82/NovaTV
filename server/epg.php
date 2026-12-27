<?php
declare(strict_types=1);

/**
 * EPG endpoint for the app.
 *
 *   GET/POST epg.php?token=..&action=window&from=<unix>&to=<unix>&channels=101,102,...
 *
 * Answer (200):
 *   {"ok":true,"channels":{"101":[{"s":1766174400,"e":1766178000,"t":"Titel","d":"Beschreibung","c":"Kategorie"}], "102":[]}}
 *
 * Data comes from the provider's XMLTV list ({host}/xmltv.php), cached under
 * data/epg/<provider>/. Channels without XMLTV data fall back to
 * get_simple_data_table. The active server of the device's active provider group
 * is used (other provider groups are never used automatically).
 */

require __DIR__ . '/config.php';
require __DIR__ . '/inc.php';
require __DIR__ . '/epg_lib.php';

$token = trim((string)($_REQUEST['token'] ?? ''));
if ($token === '') json_error('unauthorized', T('Keine Sitzung vorhanden.', 'No session.'), 401);

$db = db_read();
$dev = find_device_by_token($db, $token);
if (!$dev) json_error('unauthorized', T('Die Sitzung ist ungültig. Bitte das Gerät neu freigeben.', 'The session is invalid. Please approve the device again.'), 401);

$state = device_state($db, $dev);
if (!$state['ok']) json_error($state['code'], $state['message'], 403);

$action = strtolower(trim((string)($_REQUEST['action'] ?? '')));
if ($action !== 'window') {
    json_error('bad_action', T('Unbekannte Aktion. Erlaubt ist action=window.', 'Unknown action. Only action=window is allowed.'), 400);
}

$fromRaw = (string)($_REQUEST['from'] ?? '');
$toRaw = (string)($_REQUEST['to'] ?? '');
if (!preg_match('/^\d{1,12}$/', $fromRaw) || !preg_match('/^\d{1,12}$/', $toRaw)) {
    json_error('bad_window', T('from und to müssen Unix-Zeitstempel sein.', 'from and to must be Unix timestamps.'), 400);
}
$from = (int)$fromRaw;
$to = (int)$toRaw;
if ($to <= $from) {
    json_error('bad_window', T('Ungültiges Zeitfenster (to muss größer als from sein).', 'Invalid time window (to must be greater than from).'), 400);
}
if ($to - $from > 8 * 86400) {
    json_error('bad_window', T('Das Zeitfenster darf höchstens 8 Tage umfassen.', 'The time window can cover at most 8 days.'), 400);
}

$channelsRaw = trim((string)($_REQUEST['channels'] ?? ''));
$ids = [];
foreach (explode(',', $channelsRaw) as $c) {
    $c = trim($c);
    if ($c === '') continue;
    if (!preg_match('/^[A-Za-z0-9_.\-]{1,64}$/', $c)) {
        json_error('bad_channels', T('Ungültige Sender-ID.', 'Invalid channel ID.'), 400);
    }
    $ids[$c] = true;
}
if (!$ids) {
    json_error('bad_channels', T('Keine Sender angegeben.', 'No channels given.'), 400);
}
if (count($ids) > 200) {
    json_error('bad_channels', T('Zu viele Sender angefragt (max. 200).', 'Too many channels requested (max. 200).'), 400);
}
$ids = array_keys($ids);

$candidates = xtream_ordered_servers($dev);
if (!$candidates) {
    json_error('xtream_not_configured', T('Für dieses Gerät sind noch keine IPTV-Zugangsdaten hinterlegt. Bitte wende dich an deinen Administrator.', 'No IPTV credentials are stored for this device yet. Contact your administrator.'), 409);
}

// Active server first; if it delivers neither XMLTV nor the channel list, try the backups of the
// same provider and remember the server that answered (sticky, never across providers).
$prov = $candidates[0];
$xmlOk = false;
$map = [];
foreach ($candidates as $cand) {
    $cXml = epg_ensure_xmltv($cand);
    $cMap = epg_streams_map($cand);
    $prov = $cand;
    $xmlOk = $cXml;
    $map = $cMap;
    if ($cXml || $cMap) break;
}
if ($xmlOk || $map) xtream_mark_active($dev, $prov);
$dir = epg_dir($prov);

$out = [];
foreach ($ids as $id) {
    $items = [];
    $usedXml = false;
    if ($xmlOk) {
        $epgId = (string)($map[$id]['epg'] ?? '');
        if ($epgId !== '') {
            $chItems = epg_read_json($dir . '/ch_' . md5($epgId) . '.json');
            if (is_array($chItems)) {
                $items = $chItems;
                $usedXml = true;
            }
        }
    }
    if (!$usedXml) {
        $items = epg_simple_items($prov, (string)$id);
    }
    $list = [];
    foreach ($items as $it) {
        if (!is_array($it) || count($it) < 3) continue;
        $s = (int)$it[0];
        $e = (int)$it[1];
        if ($e <= $from || $s >= $to) continue;
        $t = trim((string)$it[2]);
        if ($t === '') $t = T('Ohne Titel', 'Untitled');
        $list[] = [
            's' => $s,
            'e' => $e,
            't' => $t,
            'd' => (string)($it[3] ?? ''),
            'c' => (string)($it[4] ?? ''),
        ];
    }
    usort($list, function (array $a, array $b): int {
        return $a['s'] <=> $b['s'];
    });
    $out[(string)$id] = $list;
}

json_out(['ok' => true, 'channels' => (object)$out]);
