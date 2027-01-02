<?php
declare(strict_types=1);

/**
 * EPG helpers for the NovaTV server.
 *
 * Source 1: XMLTV list of the IPTV provider ({host}/xmltv.php). It is streamed
 *           to a temporary file, parsed with XMLReader and cached as one JSON
 *           file per epg_channel_id.
 * Source 2: player_api.php?action=get_simple_data_table&stream_id=.. as fallback
 *           for channels without data in the XMLTV list.
 *
 * Cache folder: data/epg/<provider key>/ – one folder per provider account
 * (host + user), so devices with different providers do not mix their data.
 */

/** Short stable key for a provider account (host + user). */
function epg_provider_key(array $prov): string
{
    return substr(md5($prov['host'] . '|' . $prov['user']), 0, 12);
}

function epg_dir(array $prov): string
{
    return EPG_DIR . '/' . epg_provider_key($prov);
}

function epg_read_json(string $file): ?array
{
    if (!is_file($file)) return null;
    $raw = @file_get_contents($file);
    $d = json_decode((string)$raw, true);
    return is_array($d) ? $d : null;
}

function epg_write_json(string $file, array $data): void
{
    $dir = dirname($file);
    if (!is_dir($dir)) @mkdir($dir, 0775, true);
    $json = json_encode($data, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE);
    if ($json === false) return;
    $tmp = $file . '.tmp.' . getmypid() . '.' . bin2hex(random_bytes(4));
    if (@file_put_contents($tmp, $json, LOCK_EX) !== false) {
        if (!@rename($tmp, $file)) @unlink($tmp);
    } else {
        @unlink($tmp);
    }
}

/** XMLTV time ("20261219200000 +0100", also without seconds or offset) to Unix time. */
function epg_parse_time(string $v): ?int
{
    $v = trim($v);
    if (!preg_match('/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?(?:\s*([+-]\d{4}))?$/', $v, $m)) return null;
    $sec = ($m[6] ?? '') !== '' ? $m[6] : '00';
    $date = $m[1] . $m[2] . $m[3] . $m[4] . $m[5] . $sec;
    $offset = $m[7] ?? '';
    try {
        if ($offset !== '') {
            $dt = DateTime::createFromFormat('YmdHis O', $date . ' ' . $offset);
            if ($dt === false) return null;
            return $dt->getTimestamp();
        }
        $dt = new DateTime($date, new DateTimeZone(date_default_timezone_get()));
        return $dt->getTimestamp();
    } catch (Throwable $e) {
        return null;
    }
}

/**
 * Parses an XMLTV file into [epg_channel_id => [[s, e, title, desc, category], ...]].
 * Programmes that start more than 2 days in the past are dropped; max. 5000 per channel.
 */
function epg_parse_xmltv_file(string $file): array
{
    $channels = [];
    $minStart = time() - 2 * 86400;
    $maxPerChannel = 5000;
    $prevErrors = libxml_use_internal_errors(true);
    $reader = new XMLReader();
    $ok = @$reader->open($file, null, LIBXML_NONET | LIBXML_COMPACT | LIBXML_PARSEHUGE);
    if (!$ok) {
        libxml_clear_errors();
        libxml_use_internal_errors($prevErrors);
        return [];
    }
    try {
        while (@$reader->read()) {
            if ($reader->nodeType !== XMLReader::ELEMENT || $reader->localName !== 'programme') continue;
            if ($reader->isEmptyElement) continue;
            $pStartRaw = (string)$reader->getAttribute('start');
            $pStopRaw = (string)$reader->getAttribute('stop');
            $pChan = trim((string)$reader->getAttribute('channel'));
            $depth = $reader->depth;
            $title = '';
            $desc = '';
            $cat = '';
            while (@$reader->read()) {
                if ($reader->nodeType === XMLReader::END_ELEMENT && $reader->localName === 'programme' && $reader->depth === $depth) break;
                if ($reader->nodeType !== XMLReader::ELEMENT || $reader->depth !== $depth + 1) continue;
                $ln = $reader->localName;
                if ($ln !== 'title' && $ln !== 'desc' && $ln !== 'category') continue;
                if ($reader->isEmptyElement) continue;
                $val = trim((string)$reader->readString());
                if ($val === '') continue;
                if ($ln === 'title' && $title === '') $title = $val;
                elseif ($ln === 'desc' && $desc === '') $desc = $val;
                elseif ($ln === 'category' && $cat === '') $cat = $val;
            }
            if ($pChan === '' || $pStartRaw === '') continue;
            $s = epg_parse_time($pStartRaw);
            $e = $pStopRaw !== '' ? epg_parse_time($pStopRaw) : null;
            if ($s === null) continue;
            if ($e === null || $e <= $s) $e = $s + 60;
            if ($s < $minStart) continue;
            if ($title === '') $title = 'Ohne Titel';
            if (isset($channels[$pChan]) && count($channels[$pChan]) >= $maxPerChannel) continue;
            $channels[$pChan][] = [$s, $e, $title, $desc, $cat];
        }
    } catch (Throwable $e) {
        // return what was parsed so far
    } finally {
        @$reader->close();
        libxml_clear_errors();
        libxml_use_internal_errors($prevErrors);
    }
    foreach ($channels as $cid => $items) {
        usort($items, function (array $a, array $b): int {
            return $a[0] <=> $b[0];
        });
        $channels[$cid] = $items;
    }
    return $channels;
}

function epg_meta(string $dir): array
{
    $m = epg_read_json($dir . '/meta.json');
    return is_array($m) ? $m : [];
}

function epg_has_xmltv(string $dir): bool
{
    $m = epg_meta($dir);
    return (int)($m['fetched_at'] ?? 0) > 0 && (string)($m['source'] ?? '') === 'xmltv';
}

function epg_xmltv_ready(string $dir): bool
{
    $m = epg_meta($dir);
    $fetched = (int)($m['fetched_at'] ?? 0);
    return $fetched > 0 && (string)($m['source'] ?? '') === 'xmltv' && (time() - $fetched) < EPG_TTL_SECONDS;
}

/** Downloads and parses the XMLTV list of one provider into its cache folder. */
function epg_refresh_xmltv(array $prov): bool
{
    $dir = epg_dir($prov);
    if (!is_dir($dir)) @mkdir($dir, 0775, true);
    $url = $prov['host'] . '/xmltv.php?' . http_build_query(['username' => $prov['user'], 'password' => $prov['pass']]);
    $tmp = $dir . '/xmltv.tmp.' . getmypid() . '.' . bin2hex(random_bytes(4));
    [$ok] = http_download($url, $tmp, 120);
    $done = false;
    if ($ok && is_file($tmp) && filesize($tmp) > 0) {
        $head = (string)@file_get_contents($tmp, false, null, 0, 4096);
        if (stripos($head, '<tv') !== false) {
            $channels = epg_parse_xmltv_file($tmp);
            if ($channels) {
                $want = [];
                foreach ($channels as $cid => $items) {
                    $file = $dir . '/ch_' . md5((string)$cid) . '.json';
                    epg_write_json($file, $items);
                    $want[basename($file)] = true;
                }
                foreach ((array)glob($dir . '/ch_*.json') as $old) {
                    if (!isset($want[basename((string)$old)])) @unlink((string)$old);
                }
                epg_write_json($dir . '/meta.json', ['fetched_at' => time(), 'source' => 'xmltv']);
                $done = true;
            }
        }
    }
    @unlink($tmp);
    return $done;
}

/**
 * True when XMLTV data (fresh or stale cache) can be used. After a failed
 * download the next attempt waits EPG_FAIL_BACKOFF_SECONDS.
 */
function epg_ensure_xmltv(array $prov): bool
{
    $dir = epg_dir($prov);
    if (epg_xmltv_ready($dir)) return true;
    $fail = epg_read_json($dir . '/fail.json');
    if ((int)($fail['retry_at'] ?? 0) > time()) return epg_has_xmltv($dir);
    if (epg_refresh_xmltv($prov)) {
        @unlink($dir . '/fail.json');
        return true;
    }
    epg_write_json($dir . '/fail.json', ['retry_at' => time() + EPG_FAIL_BACKOFF_SECONDS]);
    return epg_has_xmltv($dir);
}

/**
 * Channel map of one provider: [stream_id => [epg, name, tv_archive, tv_archive_duration]].
 * Cached in streams.json for EPG_STREAMS_TTL_SECONDS.
 */
function epg_streams_map(array $prov, bool $force = false): array
{
    $file = epg_dir($prov) . '/streams.json';
    $cache = epg_read_json($file);
    $fetched = (int)($cache['fetched_at'] ?? 0);
    if (!$force && $cache !== null && isset($cache['map']) && is_array($cache['map']) && (time() - $fetched) < EPG_STREAMS_TTL_SECONDS) {
        return $cache['map'];
    }
    $map = null;
    [$ok, $body] = xtream_provider_request($prov, ['action' => 'get_live_streams'], 20);
    if ($ok) {
        $data = json_decode($body, true);
        if (is_array($data)) {
            $map = [];
            foreach ($data as $s) {
                if (!is_array($s)) continue;
                $id = (string)($s['stream_id'] ?? '');
                if ($id === '') continue;
                $map[$id] = [
                    'epg' => trim((string)($s['epg_channel_id'] ?? '')),
                    'name' => (string)($s['name'] ?? ''),
                    'tv_archive' => (int)($s['tv_archive'] ?? 0),
                    'tv_archive_duration' => (int)($s['tv_archive_duration'] ?? 0),
                ];
            }
            epg_write_json($file, ['fetched_at' => time(), 'map' => $map]);
        }
    }
    if ($map !== null) return $map;
    if ($cache !== null && isset($cache['map']) && is_array($cache['map'])) return $cache['map'];
    return [];
}

function epg_decode_b64(string $v): string
{
    $v = trim($v);
    if ($v === '') return '';
    $d = base64_decode($v, true);
    if ($d !== false && $d !== '' && (function_exists('mb_check_encoding') ? mb_check_encoding($d, 'UTF-8') : (bool)preg_match('//u', $d))) {
        return trim($d);
    }
    return $v;
}

/**
 * Fallback EPG for one stream: get_simple_data_table. Cached in simple_<md5>.json.
 */
function epg_simple_items(array $prov, string $streamId, bool $force = false): array
{
    $file = epg_dir($prov) . '/simple_' . md5($streamId) . '.json';
    $cache = epg_read_json($file);
    if (!$force && $cache !== null && isset($cache['items']) && is_array($cache['items']) && (time() - (int)($cache['fetched_at'] ?? 0)) < EPG_SIMPLE_TTL_SECONDS) {
        return $cache['items'];
    }
    $items = null;
    [$ok, $body] = xtream_provider_request($prov, ['action' => 'get_simple_data_table', 'stream_id' => $streamId], 20);
    if ($ok) {
        $data = json_decode($body, true);
        if (is_array($data) && isset($data['epg_listings']) && is_array($data['epg_listings'])) {
            $items = [];
            foreach ($data['epg_listings'] as $l) {
                if (!is_array($l)) continue;
                $s = (int)($l['start_timestamp'] ?? 0);
                if ($s <= 0 && !empty($l['start'])) {
                    $t = strtotime((string)$l['start']);
                    $s = $t === false ? 0 : $t;
                }
                $e = (int)($l['stop_timestamp'] ?? 0);
                if ($e <= 0 && !empty($l['end'])) {
                    $t = strtotime((string)$l['end']);
                    $e = $t === false ? 0 : $t;
                }
                if ($s <= 0) continue;
                if ($e <= $s) $e = $s + 60;
                $title = epg_decode_b64((string)($l['title'] ?? ''));
                $desc = epg_decode_b64((string)($l['description'] ?? ''));
                if ($title === '') $title = 'Ohne Titel';
                $items[] = [$s, $e, $title, $desc, ''];
            }
            usort($items, function (array $a, array $b): int {
                return $a[0] <=> $b[0];
            });
            epg_write_json($file, ['fetched_at' => time(), 'items' => $items]);
        }
    }
    if ($items !== null) return $items;
    if ($cache !== null && isset($cache['items']) && is_array($cache['items'])) return $cache['items'];
    return [];
}
