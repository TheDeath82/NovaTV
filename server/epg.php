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
 * get_simple_data_table. The active provider of the device is used.
 */

require __DIR__ . '/config.php';
require __DIR__ . '/inc.php';
require __DIR__ . '/epg_lib.php';

$token = trim((string)($_REQUEST['token'] ?? ''));
if ($token === '') json_error('unauthorized', 'Keine Sitzung vorhanden.', 401);

$db = db_read();
$dev = find_device_by_token($db, $token);
if (!$dev) json_error('unauthorized', 'Die Sitzung ist ungültig. Bitte das Gerät neu freigeben.', 401);

$state = device_state($db, $dev);
if (!$state['ok']) json_error($state['code'], $state['message'], 403);

$action = strtolower(trim((string)($_REQUEST['action'] ?? '')));
if ($action !== 'window') {
    json_error('bad_action', 'Unbekannte Aktion. Erlaubt ist action=window.', 400);
}

$fromRaw = (string)($_REQUEST['from'] ?? '');
$toRaw = (string)($_REQUEST['to'] ?? '');
if (!preg_match('/^\d{1,12}$/', $fromRaw) || !preg_match('/^\d{1,12}$/', $toRaw)) {
    json_error('bad_window', 'from und to müssen Unix-Zeitstempel sein.', 400);
}
$from = (int)$fromRaw;
$to = (int)$toRaw;
if ($to <= $from) {
    json_error('bad_window', 'Ungültiges Zeitfenster (to muss größer als from sein).', 400);
}
if ($to - $from > 8 * 86400) {
    json_error('bad_window', 'Das Zeitfenster darf höchstens 8 Tage umfassen.', 400);
}

$channelsRaw = trim((string)($_REQUEST['channels'] ?? ''));
$ids = [];
foreach (explode(',', $channelsRaw) as $c) {
    $c = trim($c);
    if ($c === '') continue;
    if (!preg_match('/^[A-Za-z0-9_.\-]{1,64}$/', $c)) {
        json_error('bad_channels', 'Ungültige Sender-ID.', 400);
    }
    $ids[$c] = true;
}
if (!$ids) {
    json_error('bad_channels', 'Keine Sender angegeben.', 400);
}
if (count($ids) > 200) {
    json_error('bad_channels', 'Zu viele Sender angefragt (max. 200).', 400);
}
$ids = array_keys($ids);

$prov = xtream_target($dev);
if ($prov === null) {
    json_error('xtream_not_configured', 'Für dieses Gerät sind noch keine IPTV-Zugangsdaten hinterlegt. Bitte wende dich an deinen Administrator.', 409);
}

$xmlOk = epg_ensure_xmltv($prov);
$map = epg_streams_map($prov);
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
        if ($t === '') $t = 'Ohne Titel';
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
