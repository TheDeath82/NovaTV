<?php
declare(strict_types=1);

/** Shared helpers for the NovaTV maintenance server. */

require_once __DIR__ . '/lang.php';

/** Maximum number of provider groups (settings defaults and per device). */
const MAX_PROVIDER_GROUPS = 10;

/** HTML-escapes a value for output. */
function h($v): string
{
    return htmlspecialchars((string)$v, ENT_QUOTES, 'UTF-8');
}

function device_password(string $mac): string
{
    // Must match DeviceIdentity.derivePassword() in the app.
    $raw = hash_hmac('sha256', 'novatv|' . $mac . '|v1', PEPPER, true);
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    $bits = '';
    for ($i = 0; $i < 5; $i++) {
        $bits .= str_pad(decbin(ord($raw[$i])), 8, '0', STR_PAD_LEFT);
    }
    $code = '';
    for ($i = 0; $i < 8; $i++) {
        $code .= $alphabet[bindec(substr($bits, $i * 5, 5))];
    }
    return substr($code, 0, 4) . '-' . substr($code, 4);
}

function db_defaults(): array
{
    return [
        'settings' => [
            'app_name' => 'NovaTV',
            'welcome_message' => 'Willkommen bei NovaTV!',
            // List of default provider groups: [['name'=>..,'servers'=>[3x host/user/pass],'active'=>0..2], ...]
            'default_providers' => [],
            'admin_user' => DEFAULT_ADMIN_USER,
            'admin_hash' => '',
            'notify_email' => '',
        ],
        'devices' => [],
        'log' => [],
    ];
}

/** Default fields for a device entry (older db.json files get these on the next read/write). */
function device_defaults(): array
{
    return [
        'mac' => '',
        'password' => '',
        'name' => '',
        'status' => 'pending',
        'token' => '',
        // Own provider groups of this device: [['name'=>..,'servers'=>[3x host/user/pass],'active'=>0..2], ...]
        'providers' => [],
        // Index of the active provider group in 'providers'.
        'xtream_group' => 0,
        'expires' => '',
        'created' => 0,
        'last_seen' => 0,
        'app_version' => '',
        'model' => '',
        'last_ip' => '',
        'pin' => '',
        'hidden_cats' => [],
    ];
}

/** Limit a text to a number of characters (UTF-8 safe when mbstring is available). */
function str_limit(string $s, int $max): string
{
    if (function_exists('mb_substr')) return mb_substr($s, 0, $max);
    if (function_exists('iconv_substr')) {
        $r = @iconv_substr($s, 0, $max, 'UTF-8');
        if ($r !== false) return $r;
    }
    return substr($s, 0, $max);
}

/** Empty three server slots of a provider group. */
function provider_empty_servers(): array
{
    return [
        0 => ['host' => '', 'user' => '', 'pass' => ''],
        1 => ['host' => '', 'user' => '', 'pass' => ''],
        2 => ['host' => '', 'user' => '', 'pass' => ''],
    ];
}

/** True when a server slot has host, user name and password. */
function provider_server_complete($s): bool
{
    return is_array($s)
        && trim((string)($s['host'] ?? '')) !== ''
        && trim((string)($s['user'] ?? '')) !== ''
        && trim((string)($s['pass'] ?? '')) !== '';
}

/**
 * Sanitises a list of provider groups: at most MAX_PROVIDER_GROUPS, each with a name
 * and three server slots. A group needs a complete Server 1; Server 3 only exists
 * with a complete Server 2 (no gaps); incomplete backup slots are cleared. The active
 * server is clamped to a usable slot.
 */
function provider_groups_normalize($raw): array
{
    if (!is_array($raw)) return [];
    $out = [];
    foreach ($raw as $g) {
        if (count($out) >= MAX_PROVIDER_GROUPS) break;
        if (!is_array($g)) continue;
        $name = str_limit(trim((string)($g['name'] ?? '')), 60);
        $serversIn = is_array($g['servers'] ?? null) ? array_values($g['servers']) : [];
        $servers = provider_empty_servers();
        for ($i = 0; $i < 3; $i++) {
            $s = is_array($serversIn[$i] ?? null) ? $serversIn[$i] : [];
            $servers[$i] = [
                'host' => str_limit(trim((string)($s['host'] ?? '')), 200),
                'user' => str_limit(trim((string)($s['user'] ?? '')), 120),
                'pass' => str_limit((string)($s['pass'] ?? ''), 120),
            ];
        }
        if (!provider_server_complete($servers[0])) continue; // Server 1 is required.
        if (!provider_server_complete($servers[1])) $servers[1] = ['host' => '', 'user' => '', 'pass' => ''];
        if (!provider_server_complete($servers[1]) || !provider_server_complete($servers[2])) {
            $servers[2] = ['host' => '', 'user' => '', 'pass' => ''];
        }
        $active = (int)($g['active'] ?? 0);
        if ($active === 2 && !provider_server_complete($servers[2])) $active = provider_server_complete($servers[1]) ? 1 : 0;
        if ($active === 1 && !provider_server_complete($servers[1])) $active = 0;
        if ($active !== 1 && $active !== 2) $active = 0;
        $out[] = ['name' => $name, 'servers' => $servers, 'active' => $active];
    }
    return $out;
}

/**
 * Builds one legacy provider group from old single-provider fields
 * (prefix "" for devices: xtream_host..xtream_pass3 + active_provider;
 * prefix "default_" for settings: default_xtream_host..default_xtream_pass3).
 */
function provider_group_legacy(array $src, string $prefix, int $active): array
{
    $servers = provider_empty_servers();
    foreach ([0 => '', 1 => '2', 2 => '3'] as $i => $suf) {
        $servers[$i] = [
            'host' => (string)($src[$prefix . 'xtream_host' . $suf] ?? ''),
            'user' => (string)($src[$prefix . 'xtream_user' . $suf] ?? ''),
            'pass' => (string)($src[$prefix . 'xtream_pass' . $suf] ?? ''),
        ];
    }
    return ['name' => '', 'servers' => $servers, 'active' => $active];
}

function valid_hidden_cat(string $c): bool
{
    return (bool)preg_match('/^(live|vod|series):[A-Za-z0-9_\-]{1,40}$/', $c);
}

function db_normalize(array $db): array
{
    $def = db_defaults();
    $out = $db + $def;
    $rawSettings = is_array($db['settings'] ?? null) ? $db['settings'] : [];
    $out['settings'] = $rawSettings + $def['settings'];
    if (array_key_exists('default_providers', $rawSettings)) {
        $out['settings']['default_providers'] = provider_groups_normalize($out['settings']['default_providers']);
    } else {
        // Old format: one provider with up to three servers in default_xtream_* fields.
        $out['settings']['default_providers'] = provider_groups_normalize([provider_group_legacy($out['settings'], 'default_', 0)]);
    }
    foreach (['default_xtream_host', 'default_xtream_user', 'default_xtream_pass', 'default_xtream_host2', 'default_xtream_user2', 'default_xtream_pass2', 'default_xtream_host3', 'default_xtream_user3', 'default_xtream_pass3'] as $k) {
        unset($out['settings'][$k]);
    }
    $out['devices'] = is_array($db['devices'] ?? null) ? $db['devices'] : [];
    $out['log'] = is_array($db['log'] ?? null) ? array_values($db['log']) : [];
    $devDef = device_defaults();
    foreach ($out['devices'] as $mac => $d) {
        if (!is_array($d)) {
            unset($out['devices'][$mac]);
            continue;
        }
        $rawDev = $d;
        $d = $d + $devDef;
        if (!is_array($d['hidden_cats'])) $d['hidden_cats'] = [];
        $cats = [];
        foreach ($d['hidden_cats'] as $c) {
            $c = (string)$c;
            if (valid_hidden_cat($c) && !in_array($c, $cats, true)) $cats[] = $c;
            if (count($cats) >= 200) break;
        }
        $d['hidden_cats'] = $cats;
        $d['pin'] = (string)$d['pin'];
        if (array_key_exists('providers', $rawDev)) {
            $groups = provider_groups_normalize($d['providers']);
        } else {
            // Old format: one provider with up to three servers in xtream_* fields.
            $legacy = provider_group_legacy($rawDev, '', (int)($rawDev['active_provider'] ?? 0));
            $groups = provider_groups_normalize([$legacy]);
        }
        $d['providers'] = $groups;
        $g = (int)($d['xtream_group'] ?? 0);
        $d['xtream_group'] = ($g >= 0 && $g < count($groups)) ? $g : 0;
        foreach (['xtream_host', 'xtream_user', 'xtream_pass', 'xtream_host2', 'xtream_user2', 'xtream_pass2', 'xtream_host3', 'xtream_user3', 'xtream_pass3', 'active_provider'] as $k) {
            unset($d[$k]);
        }
        $out['devices'][$mac] = $d;
    }
    return $out;
}

function db_read(): array
{
    if (!is_file(DB_FILE)) return db_defaults();
    $raw = @file_get_contents(DB_FILE);
    $data = json_decode((string)$raw, true);
    if (!is_array($data)) return db_defaults();
    return db_normalize($data);
}

/**
 * Atomically modifies the database: db_mutate(function (array &$db) { ... });
 */
function db_mutate(callable $fn): void
{
    if (!is_dir(DATA_DIR)) @mkdir(DATA_DIR, 0775, true);
    $lock = @fopen(DB_FILE . '.lock', 'c');
    if (!$lock) {
        throw new RuntimeException('data/db.json ist nicht beschreibbar. Bitte Schreibrechte für den Ordner data/ setzen.');
    }
    if (!flock($lock, LOCK_EX)) {
        fclose($lock);
        throw new RuntimeException('Datenbank ist gesperrt.');
    }
    try {
        $raw = is_file(DB_FILE) ? (string)@file_get_contents(DB_FILE) : '';
        $data = json_decode($raw, true);
        $db = db_normalize(is_array($data) ? $data : []);
        $fn($db);
        $json = json_encode($db, JSON_PRETTY_PRINT | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE);
        if ($json === false) throw new RuntimeException('Daten konnten nicht gespeichert werden.');
        $tmp = DB_FILE . '.tmp.' . getmypid() . '.' . bin2hex(random_bytes(4));
        if (@file_put_contents($tmp, $json, LOCK_EX) === false) {
            @unlink($tmp);
            throw new RuntimeException('Daten konnten nicht gespeichert werden. Bitte Schreibrechte für den Ordner data/ prüfen.');
        }
        if (!@rename($tmp, DB_FILE)) {
            @unlink($tmp);
            throw new RuntimeException('Daten konnten nicht gespeichert werden. Bitte Schreibrechte für den Ordner data/ prüfen.');
        }
    } finally {
        flock($lock, LOCK_UN);
        fclose($lock);
    }
}

function client_ip(): string
{
    return (string)($_SERVER['REMOTE_ADDR'] ?? '');
}

// ----------------------------------------------------------------- activity log

/** Adds an entry to db['log'] (newest first, max. 200). Call inside db_mutate(). */
function log_add(array &$db, string $type, string $text): void
{
    if (!isset($db['log']) || !is_array($db['log'])) $db['log'] = [];
    array_unshift($db['log'], ['t' => time(), 'type' => $type, 'text' => $text]);
    if (count($db['log']) > 200) $db['log'] = array_slice($db['log'], 0, 200);
}

/** Adds a log entry in its own db_mutate() call (best effort, never throws). */
function log_event(string $type, string $text): void
{
    try {
        db_mutate(function (array &$db) use ($type, $text): void {
            log_add($db, $type, $text);
        });
    } catch (Throwable $e) {
        // logging must never break a request
    }
}

// ----------------------------------------------------------------- rate limiting

function rate_file(): string
{
    return DATA_DIR . '/ratelimit.json';
}

function rate_limit_read(): array
{
    $f = rate_file();
    if (!is_file($f)) return [];
    $d = json_decode((string)@file_get_contents($f), true);
    return is_array($d) ? $d : [];
}

/** Number of recorded failures for this bucket + IP inside the sliding window. */
function rate_limit_count(string $bucket, string $ip, int $window): int
{
    $d = rate_limit_read();
    $key = hash('sha256', $ip);
    $list = $d[$bucket][$key] ?? [];
    if (!is_array($list)) return 0;
    $now = time();
    $n = 0;
    foreach ($list as $t) {
        if (is_int($t) && $t > $now - $window) $n++;
    }
    return $n;
}

/** True while the IP is still allowed to try. */
function rate_limit_check(string $bucket, string $ip, int $max, int $window): bool
{
    return rate_limit_count($bucket, $ip, $window) < $max;
}

function rate_limit_mutate(callable $fn): void
{
    if (!is_dir(DATA_DIR)) @mkdir(DATA_DIR, 0775, true);
    $file = rate_file();
    $lock = @fopen($file . '.lock', 'c');
    if (!$lock) return;
    if (!flock($lock, LOCK_EX)) {
        fclose($lock);
        return;
    }
    try {
        $raw = is_file($file) ? (string)@file_get_contents($file) : '';
        $data = json_decode($raw, true);
        if (!is_array($data)) $data = [];
        // Drop old timestamps and empty buckets so the file cannot grow forever.
        $cutoff = time() - 86400;
        foreach ($data as $bucket => $ips) {
            if (!is_array($ips)) {
                unset($data[$bucket]);
                continue;
            }
            foreach ($ips as $key => $list) {
                $keep = [];
                if (is_array($list)) {
                    foreach ($list as $t) {
                        if (is_int($t) && $t > $cutoff) $keep[] = $t;
                    }
                }
                if ($keep) $data[$bucket][$key] = $keep;
                else unset($data[$bucket][$key]);
            }
            if (empty($data[$bucket])) unset($data[$bucket]);
        }
        $fn($data);
        $json = json_encode($data, JSON_INVALID_UTF8_SUBSTITUTE);
        if ($json === false) return;
        $tmp = $file . '.tmp.' . getmypid() . '.' . bin2hex(random_bytes(4));
        if (@file_put_contents($tmp, $json, LOCK_EX) === false) {
            @unlink($tmp);
            return;
        }
        if (!@rename($tmp, $file)) @unlink($tmp);
    } finally {
        flock($lock, LOCK_UN);
        fclose($lock);
    }
}

/** Records one failure. Returns the number of failures inside the window (including this one). */
function rate_limit_fail(string $bucket, string $ip, int $max, int $window): int
{
    $now = time();
    $count = 0;
    rate_limit_mutate(function (array &$d) use ($bucket, $ip, $max, $window, $now, &$count): void {
        $key = hash('sha256', $ip);
        $list = is_array($d[$bucket][$key] ?? null) ? $d[$bucket][$key] : [];
        $keep = [];
        foreach ($list as $t) {
            if (is_int($t) && $t > $now - $window) $keep[] = $t;
        }
        $keep[] = $now;
        if (count($keep) > $max + 20) $keep = array_slice($keep, -($max + 20));
        $d[$bucket][$key] = $keep;
        $count = count($keep);
    });
    return $count;
}

function rate_limit_reset(string $bucket, string $ip): void
{
    rate_limit_mutate(function (array &$d) use ($bucket, $ip): void {
        unset($d[$bucket][hash('sha256', $ip)]);
    });
}

// ----------------------------------------------------------------- https

function is_https_request(): bool
{
    if (!empty($_SERVER['HTTPS']) && strtolower((string)$_SERVER['HTTPS']) !== 'off') return true;
    if (defined('TRUST_PROXY') && TRUST_PROXY && strtolower((string)($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '')) === 'https') return true;
    if ((string)($_SERVER['SERVER_PORT'] ?? '') === '443') return true;
    return false;
}

/** Validated Host header with a safe fallback (prevents redirects/links to foreign hosts). */
function request_host(): string
{
    $host = trim((string)($_SERVER['HTTP_HOST'] ?? ''));
    if ($host === '' || !preg_match('/^(?:[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?|\[[0-9A-Fa-f:.]+\])(?::\d{1,5})?$/D', $host)) {
        $host = (string)($_SERVER['SERVER_NAME'] ?? '');
        if ($host === '' || !preg_match('/^[A-Za-z0-9.-]+$/D', $host)) $host = 'localhost';
        $port = (string)($_SERVER['SERVER_PORT'] ?? '');
        if ($port !== '' && $port !== '80' && $port !== '443' && preg_match('/^\d{1,5}$/', $port)) $host .= ':' . $port;
    }
    return $host;
}

/** Redirects to https:// when FORCE_HTTPS is enabled and the request came in via HTTP. */
function enforce_https(): void
{
    if (!FORCE_HTTPS || PHP_SAPI === 'cli' || is_https_request()) return;
    $host = request_host();
    $uri = (string)($_SERVER['REQUEST_URI'] ?? '/');
    $host = (string)preg_replace('~:80$~', '', $host);
    header('Location: https://' . $host . $uri, true, 301);
    exit;
}

// ----------------------------------------------------------------- devices

function find_device_by_token(array $db, string $token): ?array
{
    if ($token === '') return null;
    foreach (($db['devices'] ?? []) as $mac => $d) {
        if (!empty($d['token']) && hash_equals((string)$d['token'], $token)) {
            $d['mac'] = (string)$mac;
            return $d;
        }
    }
    return null;
}

/** Checks block status and expiry for an authenticated device. */
function device_state(array $db, array $dev): array
{
    if (($dev['status'] ?? '') === 'blocked') {
        return ['ok' => false, 'code' => 'blocked', 'message' => T('Dieses Gerät wurde gesperrt. Wende dich an deinen Administrator.', 'This device is blocked. Contact your administrator.')];
    }
    if (($dev['status'] ?? '') !== 'active') {
        return ['ok' => false, 'code' => 'inactive', 'message' => T('Dieses Gerät ist nicht freigegeben.', 'This device is not approved.')];
    }
    $exp = trim((string)($dev['expires'] ?? ''));
    if ($exp !== '' && $exp < date('Y-m-d')) {
        return ['ok' => false, 'code' => 'expired', 'message' => Tf('Die Freigabe für dieses Gerät ist am %s abgelaufen.', 'The approval for this device expired on %s.', $exp)];
    }
    return ['ok' => true, 'code' => 'ok', 'message' => ''];
}

/** Fields the app needs for parental lock + hidden categories. */
function device_client_fields(array $dev): array
{
    $cats = [];
    if (isset($dev['hidden_cats']) && is_array($dev['hidden_cats'])) {
        foreach ($dev['hidden_cats'] as $c) {
            $c = (string)$c;
            if (valid_hidden_cat($c) && !in_array($c, $cats, true)) $cats[] = $c;
            if (count($cats) >= 200) break;
        }
    }
    return ['pin' => (string)($dev['pin'] ?? ''), 'hidden_cats' => $cats];
}

/**
 * Status answer for activate/ping: includes the parental-lock settings and,
 * for active devices, optionally the session token.
 */
function device_answer(array $dev, bool $withToken): array
{
    $out = ['ok' => true] + device_client_fields($dev);
    $status = (string)($dev['status'] ?? 'pending');
    $exp = trim((string)($dev['expires'] ?? ''));
    if ($status === 'blocked') {
        return ['status' => 'blocked', 'message' => T('Dieses Gerät wurde gesperrt. Wende dich an deinen Administrator.', 'This device is blocked. Contact your administrator.')] + $out;
    }
    if ($status !== 'active') {
        return ['status' => 'pending', 'message' => T('Das Gerät ist registriert und wartet auf die Freigabe durch den Administrator.', 'The device is registered and waits for administrator approval.')] + $out;
    }
    if ($exp !== '' && $exp < date('Y-m-d')) {
        return ['status' => 'expired', 'message' => Tf('Die Freigabe für dieses Gerät ist am %s abgelaufen.', 'The approval for this device expired on %s.', $exp)] + $out;
    }
    $out += ['status' => 'active', 'name' => (string)($dev['name'] ?? ''), 'expires' => $exp, 'message' => T('Das Gerät ist freigegeben.', 'The device is approved.')];
    if ($withToken) $out['token'] = (string)($dev['token'] ?? '');
    return $out;
}

/** Updates the active server slot (0..2) of one provider group of a device. */
function device_set_active_provider(string $mac, int $groupIdx, int $serverIdx): void
{
    try {
        db_mutate(function (array &$db) use ($mac, $groupIdx, $serverIdx): void {
            if (!isset($db['devices'][$mac]) || !is_array($db['devices'][$mac]['providers'] ?? null)) return;
            $groups = &$db['devices'][$mac]['providers'];
            if (!isset($groups[$groupIdx]) || !is_array($groups[$groupIdx])) return;
            $slot = ($serverIdx === 1 || $serverIdx === 2) ? $serverIdx : 0;
            $servers = $groups[$groupIdx]['servers'] ?? [];
            if (!is_array($servers) || !provider_server_complete($servers[$slot] ?? null)) $slot = 0;
            $groups[$groupIdx]['active'] = $slot;
        });
    } catch (Throwable $e) {
        // non-fatal
    }
}

// ----------------------------------------------------------------- xtream

function xtream_base_url(string $host): string
{
    $host = trim($host);
    if ($host === '') return '';
    if (!preg_match('~^https?://~i', $host)) $host = 'http://' . $host;
    return rtrim($host, '/');
}

/** Provider groups stored on a device (already normalised by db_normalize). */
function xtream_groups(array $dev): array
{
    $groups = $dev['providers'] ?? [];
    return is_array($groups) ? array_values($groups) : [];
}

/** Index of the active provider group of a device (clamped to the saved groups). */
function xtream_group_index(array $dev): int
{
    $n = count(xtream_groups($dev));
    if ($n <= 0) return 0;
    $g = (int)($dev['xtream_group'] ?? 0);
    return ($g >= 0 && $g < $n) ? $g : 0;
}

/** Active provider group of a device or null. */
function xtream_active_group(array $dev): ?array
{
    $groups = xtream_groups($dev);
    if (!$groups) return null;
    return $groups[xtream_group_index($dev)];
}

/** Usable server slots of one provider group, in slot order (0..2), with normalised host. */
function xtream_group_servers(array $group): array
{
    $out = [];
    $servers = is_array($group['servers'] ?? null) ? array_values($group['servers']) : [];
    for ($i = 0; $i < 3; $i++) {
        $s = $servers[$i] ?? null;
        if (!provider_server_complete($s)) continue;
        $h = xtream_base_url((string)$s['host']);
        $u = trim((string)$s['user']);
        $p = (string)$s['pass'];
        if ($h !== '' && $u !== '' && trim($p) !== '') $out[] = ['idx' => $i, 'host' => $h, 'user' => $u, 'pass' => $p];
    }
    return $out;
}

/**
 * Usable servers of the device's ACTIVE provider group (slot 0..2). Other provider
 * groups are never returned here: they hold different playlists and are only used
 * when the administrator switches the active provider group.
 */
function xtream_providers(array $dev): array
{
    $group = xtream_active_group($dev);
    return $group ? xtream_group_servers($group) : [];
}

/** Wanted server slot (0..2) inside the active provider group. */
function xtream_active_index(array $dev): int
{
    $group = xtream_active_group($dev);
    if (!$group) return 0;
    $want = (int)($group['active'] ?? 0);
    return ($want === 1 || $want === 2) ? $want : 0;
}

/** Server to use for stream redirects and EPG (active server of the active provider group). */
function xtream_target(array $dev): ?array
{
    $group = xtream_active_group($dev);
    if (!$group) return null;
    $providers = xtream_group_servers($group);
    if (!$providers) return null;
    $want = (int)($group['active'] ?? 0);
    foreach ($providers as $p) {
        if ((int)$p['idx'] === $want) return $p;
    }
    return $providers[0];
}

/**
 * One player_api.php call against one provider.
 * Returns [ok, body, httpCode, errorKind] with errorKind in
 * '' | 'unreachable' | 'empty' | 'bad_json' | 'rejected' | 'error'.
 */
function xtream_provider_request(array $prov, array $params, int $timeout): array
{
    $q = ['username' => $prov['user'], 'password' => $prov['pass']] + $params;
    $url = $prov['host'] . '/player_api.php?' . http_build_query($q);
    [$ok, $body, $code, $err] = http_get($url, $timeout);
    if (!$ok) {
        return [false, '', $code, 'unreachable'];
    }
    $body = trim((string)$body);
    if (strncmp($body, "\xEF\xBB\xBF", 3) === 0) $body = substr($body, 3);
    if ($body === '') return [false, '', $code, 'empty'];
    $data = json_decode($body, true);
    if (json_last_error() !== JSON_ERROR_NONE) return [false, '', $code, 'bad_json'];
    if (is_array($data)) {
        if (isset($data['user_info']) && is_array($data['user_info'])) {
            if ((string)($data['user_info']['auth'] ?? '1') === '0') return [false, '', $code, 'rejected'];
        }
        if (isset($data['error']) && count($data) === 1) return [false, '', $code, 'error'];
    }
    return [true, $body, $code, ''];
}

/**
 * player_api.php with automatic fallback to the backup servers OF THE SAME provider
 * group. The active server is tried first, then the other saved servers of that
 * group. A working server becomes the active server of the group (sticky, no
 * automatic switch back). Servers of other provider groups are never tried: they
 * may deliver a different playlist.
 * Returns [ok, body, serverIdx(0..2), httpCode, errorKind].
 */
function xtream_api(array $dev, array $params, int $timeout = 30): array
{
    $groups = xtream_groups($dev);
    if (!$groups) return [false, '', 0, 0, 'not_configured'];
    $gidx = xtream_group_index($dev);
    $group = $groups[$gidx];
    $providers = xtream_group_servers($group);
    if (!$providers) return [false, '', 0, 0, 'not_configured'];
    $want = xtream_active_index($dev);
    $ordered = [];
    foreach ($providers as $p) {
        if ((int)$p['idx'] === $want) $ordered[] = $p;
    }
    foreach ($providers as $p) {
        if ((int)$p['idx'] !== $want) $ordered[] = $p;
    }
    $last = [false, '', 0, 0, 'unreachable'];
    foreach ($ordered as $p) {
        [$ok, $body, $code, $err] = xtream_provider_request($p, $params, $timeout);
        if ($ok) {
            $mac = (string)($dev['mac'] ?? '');
            if ($mac !== '' && $want !== (int)$p['idx']) {
                device_set_active_provider($mac, $gidx, (int)$p['idx']);
            }
            return [true, $body, (int)$p['idx'], $code, ''];
        }
        $last = [false, '', (int)$p['idx'], $code, $err];
    }
    return $last;
}

/** Servers of the device's active provider group: active server first, then the backups. */
function xtream_ordered_servers(array $dev): array
{
    $group = xtream_active_group($dev);
    if (!$group) return [];
    $providers = xtream_group_servers($group);
    if (!$providers) return [];
    $want = (int)($group['active'] ?? 0);
    $out = [];
    foreach ($providers as $p) {
        if ((int)$p['idx'] === $want) $out[] = $p;
    }
    foreach ($providers as $p) {
        if ((int)$p['idx'] !== $want) $out[] = $p;
    }
    return $out;
}

/** Makes the server that just answered the active server (same provider group only, sticky). */
function xtream_mark_active(array $dev, array $prov): void
{
    $mac = (string)($dev['mac'] ?? '');
    if ($mac === '' || !isset($prov['idx'])) return;
    if (xtream_active_index($dev) === (int)$prov['idx']) return;
    device_set_active_provider($mac, xtream_group_index($dev), (int)$prov['idx']);
}

/** Short TCP check whether a provider server accepts connections (before stream redirects). */
function xtream_server_reachable(array $prov, float $timeout = 1.2): bool
{
    $parts = @parse_url(trim((string)($prov['host'] ?? '')));
    if (!is_array($parts) || empty($parts['host'])) return false;
    $scheme = strtolower((string)($parts['scheme'] ?? 'http'));
    $port = (int)($parts['port'] ?? ($scheme === 'https' ? 443 : 80));
    $name = trim((string)$parts['host'], '[]');
    if ($name === '' || $port < 1 || $port > 65535) return false;
    $errno = 0;
    $errstr = '';
    $fp = @fsockopen($name, $port, $errno, $errstr, $timeout);
    if (!is_resource($fp)) return false;
    fclose($fp);
    return true;
}

// ----------------------------------------------------------------- http + json

/** cURL TLS options. Certificates are verified unless HTTP_VERIFY_TLS is disabled in config.php. */
function http_curl_tls(): array
{
    return HTTP_VERIFY_TLS
        ? [CURLOPT_SSL_VERIFYPEER => true, CURLOPT_SSL_VERIFYHOST => 2]
        : [CURLOPT_SSL_VERIFYPEER => false, CURLOPT_SSL_VERIFYHOST => 0];
}

function http_stream_tls(): array
{
    return ['verify_peer' => HTTP_VERIFY_TLS, 'verify_peer_name' => HTTP_VERIFY_TLS];
}

/** HTTP GET via cURL or stream fallback. Returns [ok, body, httpCode, error]. */
function http_get(string $url, int $timeout = 25): array
{
    if (function_exists('curl_init')) {
        $ch = curl_init($url);
        curl_setopt_array($ch, [
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_FOLLOWLOCATION => true,
            CURLOPT_MAXREDIRS => 3,
            CURLOPT_CONNECTTIMEOUT => 8,
            CURLOPT_TIMEOUT => $timeout,
            CURLOPT_USERAGENT => 'NovaTV-Server/1.0',
        ] + http_curl_tls());
        $body = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $err = curl_error($ch);
        if ($body === false || $body === null) return [false, '', $code, $err !== '' ? $err : 'Verbindung fehlgeschlagen'];
        return [$code >= 200 && $code < 400, (string)$body, $code, ''];
    }
    $ctx = stream_context_create([
        'http' => ['timeout' => $timeout, 'ignore_errors' => true, 'follow_location' => 1, 'max_redirects' => 3, 'user_agent' => 'NovaTV-Server/1.0'],
        'ssl' => http_stream_tls(),
    ]);
    $body = @file_get_contents($url, false, $ctx);
    $code = 0;
    if (function_exists('http_get_last_response_headers')) {
        $headers = http_get_last_response_headers();
        if (!is_array($headers)) $headers = [];
    } else {
        $headers = $http_response_header ?? [];
    }
    if (isset($headers[0]) && preg_match('~\s(\d{3})\s~', (string)$headers[0], $m)) $code = (int)$m[1];
    if ($body === false) return [false, '', $code, 'Verbindung fehlgeschlagen'];
    return [$code >= 200 && $code < 400, (string)$body, $code, ''];
}

/** Streams a URL into a local file (for large files like XMLTV). Returns [ok, httpCode]. */
function http_download(string $url, string $file, int $timeout = 120): array
{
    if (function_exists('curl_init')) {
        $fh = @fopen($file, 'wb');
        if (!$fh) return [false, 0];
        $ch = curl_init($url);
        curl_setopt_array($ch, [
            CURLOPT_FILE => $fh,
            CURLOPT_FOLLOWLOCATION => true,
            CURLOPT_MAXREDIRS => 3,
            CURLOPT_CONNECTTIMEOUT => 8,
            CURLOPT_TIMEOUT => $timeout,
            CURLOPT_USERAGENT => 'NovaTV-Server/1.0',
        ] + http_curl_tls());
        $ok = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        fclose($fh);
        return [$ok !== false && $code >= 200 && $code < 400, $code];
    }
    $ctx = stream_context_create([
        'http' => ['timeout' => $timeout, 'follow_location' => 1, 'max_redirects' => 3, 'user_agent' => 'NovaTV-Server/1.0'],
        'ssl' => http_stream_tls(),
    ]);
    $in = @fopen($url, 'rb', false, $ctx);
    if (!$in) return [false, 0];
    $code = 0;
    $headers = $http_response_header ?? [];
    if (isset($headers[0]) && preg_match('~\s(\d{3})\s~', (string)$headers[0], $m)) $code = (int)$m[1];
    $out = @fopen($file, 'wb');
    if (!$out) {
        fclose($in);
        return [false, $code];
    }
    $n = stream_copy_to_stream($in, $out);
    fclose($in);
    fclose($out);
    return [$n !== false && $code >= 200 && $code < 400, $code];
}

function json_out($data, int $httpCode = 200): void
{
    http_response_code($httpCode);
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    $json = json_encode($data, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE);
    echo $json === false ? '{"ok":false,"error":"server_error"}' : $json;
    exit;
}

function json_error(string $code, string $message, int $httpCode = 200): void
{
    json_out(['ok' => false, 'error' => $code, 'message' => $message], $httpCode);
}

function new_token(): string
{
    return bin2hex(random_bytes(24));
}

/** Base URL of this installation (for the landing page), e.g. https://host/iptv */
function server_base_url(): string
{
    $https = is_https_request();
    $scheme = $https ? 'https' : 'http';
    $host = request_host();
    $dir = rtrim(str_replace('\\', '/', dirname((string)($_SERVER['SCRIPT_NAME'] ?? '/'))), '/');
    return $scheme . '://' . $host . $dir;
}

/** Admin authentication. Uses data/db.json hash, default "admin" until changed. */
function admin_check(string $user, string $pass): bool
{
    $db = db_read();
    $s = $db['settings'];
    if (!hash_equals((string)$s['admin_user'], $user)) {
        // Still run a hash comparison to reduce timing differences.
        password_verify($pass, '$2y$10$usesomesillystringfore7hnbRJHxXVLeakoG8K30oukPsA.ztMG');
        return false;
    }
    if (($s['admin_hash'] ?? '') === '') {
        return hash_equals(DEFAULT_ADMIN_PASS, $pass);
    }
    return password_verify($pass, (string)$s['admin_hash']);
}

function admin_is_default_password(array $db): bool
{
    return ($db['settings']['admin_hash'] ?? '') === '';
}

enforce_https();
