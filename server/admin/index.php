<?php
declare(strict_types=1);

/**
 * NovaTV – admin panel
 * Login, device approval (MAC + device password), multiple provider groups per device
 * (each with up to three servers of one provider; the active provider group is selected
 * here, the active server per group is stored sticky), default provider groups for new
 * devices, parental lock (PIN + hidden categories), expiry dates, block/delete, default
 * settings, activity log and backup download.
 *
 * Security: until the default admin password has been replaced the panel only
 * allows changing the password in the settings.
 */

require __DIR__ . '/../config.php';
require __DIR__ . '/../inc.php';

$cookiePath = rtrim(str_replace('\\', '/', dirname((string)($_SERVER['SCRIPT_NAME'] ?? '/'))), '/');
if ($cookiePath === '') $cookiePath = '/';
session_set_cookie_params(['httponly' => true, 'samesite' => 'Lax', 'path' => $cookiePath, 'secure' => is_https_request()]);
session_start();

// Admin language: German (default) or English, chosen with ?lang=de / ?lang=en.
if (isset($_GET['lang'])) {
    $adminLangReq = strtolower(trim((string)$_GET['lang']));
    if ($adminLangReq === 'de' || $adminLangReq === 'en') $_SESSION['admin_lang'] = $adminLangReq;
}

function flash(string $type, string $msg): void
{
    $_SESSION['flash'] = ['type' => $type, 'msg' => $msg];
}

function go(string $to): void
{
    header('Location: ' . $to);
    exit;
}

function csrf_field(): string
{
    if (empty($_SESSION['csrf'])) $_SESSION['csrf'] = bin2hex(random_bytes(16));
    return '<input type="hidden" name="csrf" value="' . h($_SESSION['csrf']) . '">';
}

function check_csrf(): void
{
    if (!hash_equals((string)($_SESSION['csrf'] ?? ''), (string)($_POST['csrf'] ?? ''))) {
        http_response_code(400);
        exit(A('Ungültiges CSRF-Token. Bitte Seite neu laden.', 'Invalid CSRF token. Please reload the page.'));
    }
}

function valid_ymd_date(string $s): bool
{
    if (!preg_match('/^(\d{4})-(\d{2})-(\d{2})$/D', $s, $m)) return false;
    return checkdate((int)$m[2], (int)$m[3], (int)$m[1]);
}

/**
 * Reads one provider group from the admin form fields p_name, p_host/user/pass
 * (+ "2" and "3") and p_active. Returns the normalised group or null (error in $err).
 */
function provider_group_from_post(?string &$err = null): ?array
{
    $err = '';
    $name = str_limit(trim((string)($_POST['p_name'] ?? '')), 60);
    $servers = provider_empty_servers();
    $partial = [];
    foreach ([0 => '', 1 => '2', 2 => '3'] as $i => $suf) {
        $h = trim((string)($_POST['p_host' . $suf] ?? ''));
        $u = trim((string)($_POST['p_user' . $suf] ?? ''));
        $p = (string)($_POST['p_pass' . $suf] ?? '');
        $any = $h !== '' || $u !== '' || $p !== '';
        if ($any && ($h === '' || $u === '' || $p === '')) $partial[] = $i + 1;
        $servers[$i] = ['host' => str_limit($h, 200), 'user' => str_limit($u, 120), 'pass' => str_limit($p, 120)];
    }
    if (!provider_server_complete($servers[0])) {
        $err = A('Bitte Server 1 vollständig ausfüllen (Adresse, Benutzername, Passwort).', 'Please fill in Server 1 completely (address, user name, password).');
        return null;
    }
    if ($partial) {
        $err = A('Bitte Server ' . $partial[0] . ' vollständig ausfüllen oder die Felder leer lassen.', 'Please fill in Server ' . $partial[0] . ' completely or leave the fields empty.');
        return null;
    }
    if (provider_server_complete($servers[2]) && !provider_server_complete($servers[1])) {
        $err = A('Server 3 braucht Server 2. Bitte zuerst Server 2 ausfüllen.', 'Server 3 needs Server 2. Please fill in Server 2 first.');
        return null;
    }
    $active = (int)($_POST['p_active'] ?? 0);
    if ($active === 2 && !provider_server_complete($servers[2])) $active = provider_server_complete($servers[1]) ? 1 : 0;
    if ($active === 1 && !provider_server_complete($servers[1])) $active = 0;
    if ($active !== 1 && $active !== 2) $active = 0;
    return ['name' => $name, 'servers' => $servers, 'active' => $active];
}

/**
 * Renders the edit form of one provider group plus its delete button.
 * $mode "device" (per device) or "default" (settings defaults); $idx is the group index
 * or '' for a new, not yet saved group.
 */
function provider_form_html(string $mode, $idx, ?array $g, string $mac = ''): string
{
    $isDev = $mode === 'device';
    $action = $isDev ? 'save_device_provider' : 'save_default_provider';
    $delAction = $isDev ? 'delete_device_provider' : 'delete_default_provider';
    $g = $g ?? ['name' => '', 'servers' => provider_empty_servers(), 'active' => 0];
    $serversIn = is_array($g['servers'] ?? null) ? array_values($g['servers']) : [];
    $servers = provider_empty_servers();
    for ($i = 0; $i < 3; $i++) {
        $s = is_array($serversIn[$i] ?? null) ? $serversIn[$i] : [];
        $servers[$i] = ['host' => (string)($s['host'] ?? ''), 'user' => (string)($s['user'] ?? ''), 'pass' => (string)($s['pass'] ?? '')];
    }
    $active = (int)($g['active'] ?? 0);
    $idp = ($isDev ? 'd' : 's') . ($idx === '' ? 'new' : (string)$idx);
    $name = (string)($g['name'] ?? '');
    $title = $idx === '' ? A('Neuer Anbieter', 'New provider') : (A('Anbieter ', 'Provider ') . ((int)$idx + 1) . ($name !== '' ? ' – ' . $name : ''));
    ob_start();
    ?>
    <div class="provider" style="border:1px solid #1e2c45;border-radius:12px;padding:16px;margin:14px 0;background:#0a1322">
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="<?= h($action) ?>">
            <?php if ($isDev): ?><input type="hidden" name="mac" value="<?= h($mac) ?>"><?php endif; ?>
            <input type="hidden" name="idx" value="<?= h((string)$idx) ?>">
            <div class="subhead" style="margin-top:0"><?= h($title) ?></div>
            <div class="grid">
                <div class="field">
                    <label for="<?= h($idp) ?>_name"><?= h(A('Name (optional)', 'Name (optional)')) ?></label>
                    <input type="text" id="<?= h($idp) ?>_name" name="p_name" value="<?= h($name) ?>" placeholder="<?= h(A('z. B. Haupt-Anbieter', 'e.g. main provider')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="<?= h($idp) ?>_active"><?= h(A('Aktiver Server dieses Anbieters', 'Active server of this provider')) ?></label>
                    <select id="<?= h($idp) ?>_active" name="p_active">
                        <option value="0" <?= $active === 0 ? 'selected' : '' ?>><?= h(A('Server 1 (Standard)', 'Server 1 (default)')) ?></option>
                        <option value="1" <?= $active === 1 ? 'selected' : '' ?>>Server 2</option>
                        <option value="2" <?= $active === 2 ? 'selected' : '' ?>>Server 3</option>
                    </select>
                </div>
            </div>
            <?php foreach ([0 => [A('Server 1 (Pflicht)', 'Server 1 (required)'), '1'], 1 => [A('Server 2 (Ersatz, optional)', 'Server 2 (backup, optional)'), '2'], 2 => [A('Server 3 (Ersatz, optional)', 'Server 3 (backup, optional)'), '3']] as $i => $meta):
                $suf = $i === 0 ? '' : (string)($i + 1);
                ?>
                <div class="subhead" style="margin-top:14px"><?= h($meta[0]) ?></div>
                <div class="grid">
                    <div class="field">
                        <label for="<?= h($idp) ?>_host<?= h($suf) ?>"><?= h(A('Server ', 'Server ') . ($i + 1) . A(' – Host', ' – Host')) ?></label>
                        <input type="text" id="<?= h($idp) ?>_host<?= h($suf) ?>" name="p_host<?= h($suf) ?>" value="<?= h($servers[$i]['host']) ?>" placeholder="http://iptv-anbieter.de:8080">
                    </div>
                    <div class="field">
                        <label for="<?= h($idp) ?>_user<?= h($suf) ?>"><?= h(A('Server ', 'Server ') . ($i + 1) . A(' – Benutzername', ' – user name')) ?></label>
                        <input type="text" id="<?= h($idp) ?>_user<?= h($suf) ?>" name="p_user<?= h($suf) ?>" value="<?= h($servers[$i]['user']) ?>" autocomplete="off">
                    </div>
                    <div class="field">
                        <label for="<?= h($idp) ?>_pass<?= h($suf) ?>"><?= h(A('Server ', 'Server ') . ($i + 1) . A(' – Passwort', ' – password')) ?></label>
                        <input type="text" id="<?= h($idp) ?>_pass<?= h($suf) ?>" name="p_pass<?= h($suf) ?>" value="<?= h($servers[$i]['pass']) ?>" autocomplete="off">
                    </div>
                </div>
            <?php endforeach; ?>
            <div class="row-actions">
                <button type="submit"><?= h(A('Anbieter speichern', 'Save provider')) ?></button>
            </div>
        </form>
        <?php if ($idx !== ''): ?>
        <form method="post" action="index.php" onsubmit="return confirm('<?= h(A('Anbieter wirklich löschen?', 'Really delete provider?')) ?>')" style="margin-top:8px">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="<?= h($delAction) ?>">
            <?php if ($isDev): ?><input type="hidden" name="mac" value="<?= h($mac) ?>"><?php endif; ?>
            <input type="hidden" name="idx" value="<?= h((string)$idx) ?>">
            <button class="btn-danger btn-sm" type="submit"><?= h(A('Anbieter löschen', 'Delete provider')) ?></button>
        </form>
        <?php endif; ?>
    </div>
    <?php
    return (string)ob_get_clean();
}

$action = (string)($_POST['action'] ?? '');
$method = (string)($_SERVER['REQUEST_METHOD'] ?? 'GET');

if ($action === 'login' && $method === 'POST') {
    $ip = client_ip();
    if (!rate_limit_check('login', $ip, 5, 900)) {
        http_response_code(429);
        flash('err', A('Zu viele Fehlversuche. Bitte in 15 Minuten erneut versuchen.', 'Too many failed attempts. Please try again in 15 minutes.'));
    } else {
        $user = trim((string)($_POST['user'] ?? ''));
        $pass = (string)($_POST['pass'] ?? '');
        if (admin_check($user, $pass)) {
            rate_limit_reset('login', $ip);
            session_regenerate_id(true);
            $_SESSION['admin'] = true;
            $_SESSION['csrf'] = bin2hex(random_bytes(16));
            flash('ok', A('Anmeldung erfolgreich.', 'Signed in successfully.'));
            go('index.php');
        }
        $cnt = rate_limit_fail('login', $ip, 5, 900);
        log_event('login_fail', 'Fehlgeschlagene Admin-Anmeldung von ' . $ip . ' (Benutzer: ' . str_limit($user, 40) . ')');
        if ($cnt >= 5) {
            log_event('rate_limit', 'Admin-Anmeldung für 15 Minuten gesperrt (zu viele Fehlversuche, ' . $ip . ')');
        }
        usleep(400000);
        flash('err', A('Benutzername oder Passwort ist falsch.', 'User name or password is wrong.'));
        go('index.php');
    }
}

if ($action === 'logout' && $method === 'POST') {
    check_csrf();
    $_SESSION = [];
    if (ini_get('session.use_cookies')) {
        $p = session_get_cookie_params();
        setcookie(session_name(), '', time() - 42000, $p['path'], $p['domain'], (bool)$p['secure'], (bool)$p['httponly']);
    }
    session_destroy();
    go('index.php');
}

$loggedIn = !empty($_SESSION['admin']);

if (!$loggedIn) {
    $db = db_read();
    $flash = $_SESSION['flash'] ?? null;
    unset($_SESSION['flash']);
    ?>
<!DOCTYPE html>
<html lang="<?= h(admin_lang()) ?>">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>NovaTV – Admin</title>
<style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; background: radial-gradient(1000px 600px at 15% 0%, #0f2536 0%, #070b12 60%); color: #f1f5f9; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px; }
    .card { width: 100%; max-width: 400px; background: #101a2be6; border: 1px solid #26364f; border-radius: 20px; padding: 30px; }
    h1 { margin: 0 0 4px; font-size: 28px; color: #22d3a6; letter-spacing: -.5px; }
    p.sub { margin: 0 0 22px; color: #94a3b8; font-size: 14px; }
    label { display: block; font-size: 11px; text-transform: uppercase; letter-spacing: .12em; color: #94a3b8; margin: 14px 0 6px; font-weight: 600; }
    input[type=text], input[type=password], input[type=date], input[type=url], input[type=email], select { width: 100%; padding: 12px 13px; background: #0a1322; border: 1px solid #2a3a55; border-radius: 11px; color: #f1f5f9; font-size: 15px; outline: none; }
    input:focus, select:focus { border-color: #22d3a6; box-shadow: 0 0 0 3px #22d3a633; }
    button, .btn { display: inline-block; border: 0; border-radius: 11px; padding: 12px 18px; font-size: 15px; font-weight: 600; cursor: pointer; background: #22d3a6; color: #04251c; text-decoration: none; font-family: inherit; }
    button:hover, .btn:hover { background: #7cf2d4; }
    .btn-ghost { background: #0d1727; color: #f1f5f9; border: 1px solid #2a3a55; }
    .btn-ghost:hover { background: #14263c; }
    .btn-danger { background: #3a1418; color: #fca5a5; border: 1px solid #7f1d1d; }
    .btn-danger:hover { background: #55191f; }
    .btn-sm { padding: 7px 11px; font-size: 13px; border-radius: 9px; }
    .flash { margin: 0 0 16px; padding: 12px 14px; border-radius: 11px; font-size: 14px; line-height: 1.4; }
    .flash.ok { background: #0c2f27; border: 1px solid #1c6b5b; color: #a7f3d0; }
    .flash.err { background: #3a1418; border: 1px solid #7f1d1d; color: #fecaca; }
    .hint { margin-top: 18px; font-size: 12px; color: #64748b; line-height: 1.5; }
    .warn { color: #fbbf24; }
</style>
</head>
<body>
<div class="card">
    <h1>NovaTV</h1>
    <p class="sub"><?= h(A('Administration · Geräte & Server', 'Administration · Devices & server')) ?></p>
    <p class="sub" style="margin-top:-14px"><?= h(A('Sprache', 'Language')) ?>: <a href="?lang=de" style="color:#22d3a6">Deutsch</a> · <a href="?lang=en" style="color:#22d3a6">English</a></p>
    <?php if ($flash): ?><div class="flash <?= h($flash['type']) ?>"><?= h($flash['msg']) ?></div><?php endif; ?>
    <form method="post" action="index.php" autocomplete="off">
        <input type="hidden" name="action" value="login">
        <label for="user"><?= h(A('Benutzername', 'User name')) ?></label>
        <input type="text" id="user" name="user" value="<?= h((string)$db['settings']['admin_user']) ?>" autocapitalize="none">
        <label for="pass"><?= h(A('Passwort', 'Password')) ?></label>
        <input type="password" id="pass" name="pass" autofocus>
        <div style="margin-top:22px"><button type="submit" style="width:100%"><?= h(A('Anmelden', 'Sign in')) ?></button></div>
    </form>
    <?php if (admin_is_default_password($db)): ?>
        <p class="hint warn"><?= A('Erste Anmeldung: Benutzer <b>admin</b>, Passwort <b>admin</b>. Das Panel verlangt danach sofort ein neues Passwort.', 'First sign-in: user <b>admin</b>, password <b>admin</b>. The panel then asks for a new password right away.') ?></p>
    <?php endif; ?>
    <p class="hint"><?= A('Zurück zur <a href="../index.php" style="color:#22d3a6">Download-Seite</a>.', 'Back to the <a href="../index.php" style="color:#22d3a6">download page</a>.') ?></p>
</div>
</body>
</html>
    <?php
    exit;
}

// ----------------------------------------------------------------- actions

if ($method === 'POST') {
    check_csrf();

    $dbNow = db_read();
    $mustChangeNow = admin_is_default_password($dbNow);
    if ($mustChangeNow && !in_array($action, ['save_settings', 'logout'], true)) {
        flash('err', A('Bitte zuerst das Admin-Passwort ändern.', 'Please change the admin password first.'));
        go('index.php#settings');
    }

    if ($action === 'save_device') {
        $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
        $name = trim((string)($_POST['name'] ?? ''));
        $status = (string)($_POST['status'] ?? 'pending');
        if (!in_array($status, ['pending', 'active', 'blocked'], true)) $status = 'pending';
        $expires = trim((string)($_POST['expires'] ?? ''));
        if ($expires !== '' && !valid_ymd_date($expires)) $expires = '';
        $rotate = !empty($_POST['rotate_token']);
        $pinGiven = array_key_exists('pin', $_POST);
        $pin = trim((string)($_POST['pin'] ?? ''));
        if ($pinGiven && $pin !== '' && !preg_match('/^\d{4,6}$/', $pin)) {
            flash('err', A('Die PIN muss aus 4 bis 6 Ziffern bestehen.', 'The PIN must consist of 4 to 6 digits.'));
            go('index.php?edit=' . rawurlencode($mac) . (!empty($_POST['cats_form']) ? '&cats=1' : '') . '#edit');
        }
        $hiddenCats = null;
        if (!empty($_POST['cats_form'])) {
            $hiddenCats = [];
            $hide = $_POST['hide'] ?? [];
            if (is_array($hide)) {
                foreach ($hide as $val) {
                    $val = trim((string)$val);
                    if (valid_hidden_cat($val) && !in_array($val, $hiddenCats, true)) $hiddenCats[] = $val;
                    if (count($hiddenCats) >= 200) break;
                }
            }
        }
        $groupPosted = array_key_exists('xtream_group', $_POST) ? (int)$_POST['xtream_group'] : null;
        $err = '';
        db_mutate(function (array &$db) use ($mac, $name, $status, $expires, $rotate, $pinGiven, $pin, $hiddenCats, $groupPosted, &$err): void {
            if (!isset($db['devices'][$mac])) {
                $err = A('Gerät nicht gefunden.', 'Device not found.');
                return;
            }
            $d = &$db['devices'][$mac];
            $d['name'] = str_limit($name, 80);
            $d['status'] = $status;
            $d['expires'] = $expires;
            if ($pinGiven) $d['pin'] = $pin;
            if ($hiddenCats !== null) $d['hidden_cats'] = $hiddenCats;
            $groups = is_array($d['providers'] ?? null) ? array_values($d['providers']) : [];
            if ($groups && $groupPosted !== null) {
                $want = ($groupPosted >= 0 && $groupPosted < count($groups)) ? $groupPosted : 0;
                $d['xtream_group'] = $want;
            } elseif (!$groups) {
                $d['xtream_group'] = 0;
            }
            if ($rotate) $d['token'] = $status === 'active' ? new_token() : '';
            elseif ($status === 'active' && ($d['token'] ?? '') === '') $d['token'] = new_token();
            log_add($db, 'save', 'Gerät gespeichert: ' . $mac . ($name !== '' ? ' (' . $name . ')' : ''));
        });
        flash($err !== '' ? 'err' : 'ok', $err !== '' ? $err : A('Gerät gespeichert.', 'Device saved.'));
        go('index.php?edit=' . rawurlencode($mac) . '#edit');
    }

    if ($action === 'save_device_provider' || $action === 'save_default_provider') {
        $isDevice = $action === 'save_device_provider';
        $mac = $isDevice ? strtoupper(trim((string)($_POST['mac'] ?? ''))) : '';
        $idxRaw = trim((string)($_POST['idx'] ?? ''));
        $idx = $idxRaw === '' ? -1 : (int)$idxRaw;
        $where = $isDevice ? 'index.php?edit=' . rawurlencode($mac) . '#providers' : 'index.php#defaultproviders';
        $perr = '';
        $group = provider_group_from_post($perr);
        if ($group === null) {
            flash('err', $perr);
            go($where);
        }
        $err = '';
        db_mutate(function (array &$db) use ($isDevice, $mac, $idx, $group, &$err): void {
            if ($isDevice) {
                if (!isset($db['devices'][$mac])) {
                    $err = A('Gerät nicht gefunden.', 'Device not found.');
                    return;
                }
                $target = &$db['devices'][$mac];
            } else {
                $target = &$db['settings'];
            }
            $key = $isDevice ? 'providers' : 'default_providers';
            $groups = is_array($target[$key] ?? null) ? array_values($target[$key]) : [];
            if ($idx < 0) {
                if (count($groups) >= MAX_PROVIDER_GROUPS) {
                    $err = A('Maximal ' . MAX_PROVIDER_GROUPS . ' Anbieter sind möglich.', 'A maximum of ' . MAX_PROVIDER_GROUPS . ' providers is possible.');
                    return;
                }
                $groups[] = $group;
                $newIdx = count($groups) - 1;
            } else {
                if (!isset($groups[$idx])) {
                    $err = A('Anbieter nicht gefunden.', 'Provider not found.');
                    return;
                }
                $groups[$idx] = $group;
                $newIdx = $idx;
            }
            $target[$key] = $groups;
            if ($isDevice) {
                $g = (int)($target['xtream_group'] ?? 0);
                if ($g < 0 || $g >= count($groups)) $target['xtream_group'] = 0;
                log_add($db, 'save', 'Anbieter ' . ($newIdx + 1) . ' für Gerät gespeichert: ' . $mac . ($group['name'] !== '' ? ' (' . $group['name'] . ')' : ''));
            } else {
                log_add($db, 'settings', 'Standard-Anbieter ' . ($newIdx + 1) . ' gespeichert' . ($group['name'] !== '' ? ': ' . $group['name'] : ''));
            }
        });
        flash($err !== '' ? 'err' : 'ok', $err !== '' ? $err : A('Anbieter gespeichert.', 'Provider saved.'));
        go($where);
    }

    if ($action === 'delete_device_provider' || $action === 'delete_default_provider') {
        $isDevice = $action === 'delete_device_provider';
        $mac = $isDevice ? strtoupper(trim((string)($_POST['mac'] ?? ''))) : '';
        $idx = (int)($_POST['idx'] ?? -1);
        $err = '';
        db_mutate(function (array &$db) use ($isDevice, $mac, $idx, &$err): void {
            if ($isDevice) {
                if (!isset($db['devices'][$mac])) {
                    $err = A('Gerät nicht gefunden.', 'Device not found.');
                    return;
                }
                $target = &$db['devices'][$mac];
            } else {
                $target = &$db['settings'];
            }
            $key = $isDevice ? 'providers' : 'default_providers';
            $groups = is_array($target[$key] ?? null) ? array_values($target[$key]) : [];
            if (!isset($groups[$idx])) {
                $err = A('Anbieter nicht gefunden.', 'Provider not found.');
                return;
            }
            $removed = $groups[$idx];
            array_splice($groups, $idx, 1);
            $target[$key] = $groups;
            if ($isDevice) {
                $g = (int)($target['xtream_group'] ?? 0);
                if ($idx < $g) $g--;
                if ($g < 0 || $g >= count($groups)) $g = 0;
                $target['xtream_group'] = $g;
                log_add($db, 'save', 'Anbieter ' . ($idx + 1) . ' von Gerät gelöscht: ' . $mac . (($removed['name'] ?? '') !== '' ? ' (' . $removed['name'] . ')' : ''));
            } else {
                log_add($db, 'settings', 'Standard-Anbieter ' . ($idx + 1) . ' gelöscht' . (($removed['name'] ?? '') !== '' ? ': ' . $removed['name'] : ''));
            }
        });
        flash($err !== '' ? 'err' : 'ok', $err !== '' ? $err : A('Anbieter gelöscht.', 'Provider deleted.'));
        go($isDevice ? 'index.php?edit=' . rawurlencode($mac) . '#providers' : 'index.php#defaultproviders');
    }

    if ($action === 'approve_device') {
        $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
        $err = '';
        db_mutate(function (array &$db) use ($mac, &$err): void {
            if (!isset($db['devices'][$mac])) {
                $err = A('Gerät nicht gefunden.', 'Device not found.');
                return;
            }
            $d = &$db['devices'][$mac];
            $groups = is_array($d['providers'] ?? null) ? array_values($d['providers']) : [];
            if (!$groups) {
                // A device without own providers gets the default provider groups (deep copy).
                $def = is_array($db['settings']['default_providers'] ?? null) ? array_values($db['settings']['default_providers']) : [];
                $groups = provider_groups_normalize($def);
                if ($groups) {
                    $d['providers'] = $groups;
                    $d['xtream_group'] = 0;
                }
            }
            if (!$groups) {
                $err = A('Bitte zuerst Xtream-Zugangsdaten beim Gerät oder in den Einstellungen hinterlegen.', 'Please store Xtream credentials on the device or in the settings first.');
                return;
            }
            $g = (int)($d['xtream_group'] ?? 0);
            if ($g < 0 || $g >= count($groups)) $g = 0;
            $d['xtream_group'] = $g;
            $d['status'] = 'active';
            if (($d['token'] ?? '') === '') $d['token'] = new_token();
            log_add($db, 'approve', 'Gerät freigegeben: ' . $mac . (($d['name'] ?? '') !== '' ? ' (' . $d['name'] . ')' : ''));
        });
        flash($err !== '' ? 'err' : 'ok', $err !== '' ? $err : A('Gerät freigegeben.', 'Device approved.'));
        go('index.php');
    }

    if ($action === 'block_device') {
        $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
        db_mutate(function (array &$db) use ($mac): void {
            if (isset($db['devices'][$mac])) {
                $db['devices'][$mac]['status'] = 'blocked';
                log_add($db, 'block', 'Gerät gesperrt: ' . $mac);
            }
        });
        flash('ok', A('Gerät gesperrt.', 'Device blocked.'));
        go('index.php');
    }

    if ($action === 'delete_device') {
        $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
        db_mutate(function (array &$db) use ($mac): void {
            if (isset($db['devices'][$mac])) {
                unset($db['devices'][$mac]);
                log_add($db, 'delete', 'Gerät gelöscht: ' . $mac);
            }
        });
        flash('ok', A('Gerät gelöscht.', 'Device deleted.'));
        go('index.php');
    }

    if ($action === 'backup') {
        log_event('backup', 'Backup heruntergeladen von ' . client_ip());
        $data = db_read();
        header('Content-Type: application/json; charset=utf-8');
        header('Content-Disposition: attachment; filename="novatv-backup-' . date('Ymd-Hi') . '.json"');
        header('Cache-Control: no-store');
        $json = json_encode($data, JSON_PRETTY_PRINT | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE);
        echo $json === false ? '{"ok":false,"error":"server_error"}' : $json;
        exit;
    }

    if ($action === 'save_settings') {
        $appName = trim((string)($_POST['app_name'] ?? 'NovaTV'));
        if ($appName === '') $appName = 'NovaTV';
        $welcome = trim((string)($_POST['welcome_message'] ?? ''));
        $adminUser = trim((string)($_POST['admin_user'] ?? 'admin'));
        if ($adminUser === '') $adminUser = 'admin';
        $notify = array_key_exists('notify_email', $_POST)
            ? trim((string)$_POST['notify_email'])
            : (string)($dbNow['settings']['notify_email'] ?? '');
        $newPass = (string)($_POST['new_password'] ?? '');
        $newPass2 = (string)($_POST['new_password2'] ?? '');
        $err = '';
        if ($newPass !== '') {
            if (strlen($newPass) < 8) $err = A('Das neue Passwort muss mindestens 8 Zeichen lang sein.', 'The new password must be at least 8 characters long.');
            elseif ($newPass !== $newPass2) $err = A('Die beiden Passwörter stimmen nicht überein.', 'The two passwords do not match.');
        } elseif ($mustChangeNow) {
            $err = A('Bitte zuerst das Admin-Passwort ändern (mindestens 8 Zeichen).', 'Please change the admin password first (at least 8 characters).');
        }
        if ($err === '' && $notify !== '' && !filter_var($notify, FILTER_VALIDATE_EMAIL)) {
            $err = A('Ungültige E-Mail-Adresse für Benachrichtigungen.', 'Invalid e-mail address for notifications.');
        }
        if ($err !== '') {
            flash('err', $err);
            go('index.php#settings');
        }
        db_mutate(function (array &$db) use ($appName, $welcome, $adminUser, $notify, $newPass): void {
            $s = &$db['settings'];
            $s['app_name'] = str_limit($appName, 40);
            $s['welcome_message'] = str_limit($welcome, 300);
            $s['admin_user'] = str_limit($adminUser, 60);
            $s['notify_email'] = str_limit($notify, 190);
            if ($newPass !== '') $s['admin_hash'] = password_hash($newPass, PASSWORD_DEFAULT);
            log_add($db, 'settings', 'Einstellungen gespeichert');
            if ($newPass !== '') log_add($db, 'password', 'Admin-Passwort geändert');
        });
        flash('ok', A('Einstellungen gespeichert.', 'Settings saved.') . ($newPass !== '' ? A(' Das neue Admin-Passwort ist aktiv.', ' The new admin password is active.') : ''));
        go('index.php#settings');
    }

    if ($action === 'test_xtream') {
        $host = xtream_base_url((string)($_POST['test_host'] ?? ''));
        $user = trim((string)($_POST['test_user'] ?? ''));
        $pass = (string)($_POST['test_pass'] ?? '');
        if ($host === '' || $user === '' || $pass === '') {
            flash('err', A('Bitte Host, Benutzername und Passwort für den Test angeben.', 'Please enter host, user name and password for the test.'));
            go('index.php#test');
        }
        $url = $host . '/player_api.php?' . http_build_query(['username' => $user, 'password' => $pass]);
        [$ok, $body, $code, $e] = http_get($url, 15);
        if (!$ok) {
            flash('err', A('Keine Verbindung zum IPTV-Server: ', 'No connection to the IPTV server: ') . ($e !== '' ? $e : 'HTTP ' . $code));
            go('index.php#test');
        }
        $data = json_decode(trim((string)$body), true);
        if (!is_array($data) || !isset($data['user_info']) || !is_array($data['user_info'])) {
            flash('err', A('Der IPTV-Server hat kein gültiges Xtream-JSON geliefert.', 'The IPTV server did not send valid Xtream JSON.'));
            go('index.php#test');
        }
        $ui = $data['user_info'];
        if ((string)($ui['auth'] ?? '0') !== '1') {
            flash('err', A('Der IPTV-Server hat die Zugangsdaten abgelehnt (auth=', 'The IPTV server rejected the credentials (auth=') . (string)($ui['auth'] ?? '0') . ', status=' . (string)($ui['status'] ?? '?') . ').');
            go('index.php#test');
        }
        $msg = A('Verbindung OK. Konto: ', 'Connection OK. Account: ') . (string)($ui['username'] ?? $user) . A(' · Status: ', ' · Status: ') . (string)($ui['status'] ?? '?');
        if (isset($ui['exp_date']) && is_numeric($ui['exp_date']) && (int)$ui['exp_date'] > 0) {
            $msg .= A(' · Läuft ab: ', ' · Expires: ') . date('d.m.Y', (int)$ui['exp_date']);
        }
        if (isset($ui['max_connections'])) $msg .= A(' · Max. Verbindungen: ', ' · Max. connections: ') . (string)$ui['max_connections'];
        $msg .= A(' · Aktive Verbindungen: ', ' · Active connections: ') . (string)($ui['active_cons'] ?? '0');
        flash('ok', $msg);
        go('index.php#test');
    }

    flash('err', A('Unbekannte Aktion.', 'Unknown action.'));
    go('index.php');
}

// ----------------------------------------------------------------- rendering

$db = db_read();
$settings = $db['settings'];
$devices = $db['devices'];
$mustChange = admin_is_default_password($db);

uasort($devices, function (array $a, array $b): int {
    $pa = (($a['status'] ?? '') === 'pending') ? 0 : 1;
    $pb = (($b['status'] ?? '') === 'pending') ? 0 : 1;
    if ($pa !== $pb) return $pa <=> $pb;
    return ((int)($b['last_seen'] ?? 0)) <=> ((int)($a['last_seen'] ?? 0));
});

$editMac = strtoupper(trim((string)($_GET['edit'] ?? '')));
$editDev = ($editMac !== '' && isset($db['devices'][$editMac])) ? $db['devices'][$editMac] : null;
if ($mustChange) $editDev = null;
$flash = $_SESSION['flash'] ?? null;
unset($_SESSION['flash']);

$installUrl = preg_replace('~/admin$~', '', server_base_url());
$appUrl = $installUrl . '/app.php';
$setupLink = 'novatv://setup?server=' . rawurlencode($installUrl);
$hasApk = is_file(__DIR__ . '/../download/novatv.apk');

// Categories of the provider for the "hide categories" checkboxes (only on demand: ?edit=MAC&cats=1)
$showCats = false;
$catGroups = ['live' => [], 'vod' => [], 'series' => []];
$catError = '';
if ($editDev !== null && !empty($_GET['cats'])) {
    $showCats = true;
    $tmpDev = $editDev;
    if (!xtream_groups($tmpDev)) {
        // No own providers yet: preview the categories of the default provider groups.
        $tmpDev['providers'] = provider_groups_normalize($settings['default_providers'] ?? []);
        $tmpDev['xtream_group'] = 0;
    }
    unset($tmpDev['mac']);
    $acts = ['live' => 'get_live_categories', 'vod' => 'get_vod_categories', 'series' => 'get_series_categories'];
    foreach ($acts as $k => $act) {
        [$xok, $xbody] = xtream_api($tmpDev, ['action' => $act], 15);
        if (!$xok) {
            $catError = A('Die Kategorien konnten nicht vom IPTV-Server geladen werden. Bitte Zugangsdaten prüfen.', 'The categories could not be loaded from the IPTV server. Please check the credentials.');
            continue;
        }
        $data = json_decode($xbody, true);
        if (!is_array($data)) {
            $catError = A('Der IPTV-Server hat keine gültige Kategorien-Liste geliefert.', 'The IPTV server did not send a valid category list.');
            continue;
        }
        foreach ($data as $c) {
            if (!is_array($c)) continue;
            $cid = trim((string)($c['category_id'] ?? ''));
            if ($cid === '' || !preg_match('/^[A-Za-z0-9_\-]{1,40}$/', $cid)) continue;
            $catGroups[$k][] = ['id' => $cid, 'name' => (string)($c['category_name'] ?? $cid)];
        }
    }
    if ($catError === '' && !$catGroups['live'] && !$catGroups['vod'] && !$catGroups['series']) {
        $catError = A('Der IPTV-Server hat keine Kategorien geliefert.', 'The IPTV server did not send any categories.');
    }
}

$countActive = 0;
$countPending = 0;
$countBlocked = 0;
foreach ($devices as $d) {
    $st = (string)($d['status'] ?? 'pending');
    if ($st === 'active') $countActive++;
    elseif ($st === 'pending') $countPending++;
    elseif ($st === 'blocked') $countBlocked++;
}
?>
<!DOCTYPE html>
<html lang="<?= h(admin_lang()) ?>">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>NovaTV – Admin</title>
<style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; background: #070b12; color: #f1f5f9; }
    a { color: #22d3a6; }
    .wrap { max-width: 1240px; margin: 0 auto; padding: 26px 20px 60px; }
    header { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; margin-bottom: 22px; }
    header h1 { margin: 0; font-size: 26px; color: #22d3a6; letter-spacing: -.5px; }
    header .tag { color: #64748b; font-size: 12px; letter-spacing: .14em; text-transform: uppercase; font-weight: 600; }
    header .spacer { flex: 1; }
    .statrow { display: flex; gap: 12px; flex-wrap: wrap; margin-bottom: 20px; }
    .stat { background: #101a2b; border: 1px solid #1e2c45; border-radius: 14px; padding: 14px 18px; min-width: 130px; }
    .stat b { display: block; font-size: 24px; }
    .stat span { color: #94a3b8; font-size: 12px; text-transform: uppercase; letter-spacing: .08em; }
    .card { background: #101a2b; border: 1px solid #1e2c45; border-radius: 16px; padding: 20px; margin-bottom: 18px; }
    .card h2 { margin: 0 0 4px; font-size: 18px; }
    .card p.desc { margin: 0 0 14px; color: #94a3b8; font-size: 13px; line-height: 1.5; }
    .flash { padding: 12px 15px; border-radius: 12px; margin-bottom: 18px; font-size: 14px; line-height: 1.45; }
    .flash.ok { background: #0c2f27; border: 1px solid #1c6b5b; color: #a7f3d0; }
    .flash.err { background: #3a1418; border: 1px solid #7f1d1d; color: #fecaca; }
    .flash.warn { background: #3b2c0c; border: 1px solid #7c5a12; color: #fde68a; }
    .warn { color: #fbbf24; }
    .tablewrap { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; font-size: 14px; }
    th { text-align: left; font-size: 11px; text-transform: uppercase; letter-spacing: .1em; color: #94a3b8; padding: 8px 10px; border-bottom: 1px solid #1e2c45; white-space: nowrap; }
    td { padding: 11px 10px; border-bottom: 1px solid #16233a; vertical-align: middle; }
    tr:last-child td { border-bottom: 0; }
    .mono { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; }
    .muted { color: #94a3b8; }
    .small { font-size: 12px; }
    .badge { display: inline-block; padding: 3px 9px; border-radius: 8px; font-size: 12px; font-weight: 600; white-space: nowrap; }
    .b-active { background: #0c2f27; color: #6ee7b7; border: 1px solid #1c6b5b; }
    .b-pending { background: #3b2c0c; color: #fcd34d; border: 1px solid #7c5a12; }
    .b-blocked { background: #3a1418; color: #fca5a5; border: 1px solid #7f1d1d; }
    .b-expired { background: #3b2c0c; color: #fcd34d; border: 1px solid #7c5a12; }
    .b-pin { background: #1d2b45; color: #93c5fd; border: 1px solid #2b4570; }
    .badges { margin-top: 4px; display: flex; gap: 4px; flex-wrap: wrap; }
    .actions { display: flex; gap: 6px; flex-wrap: wrap; align-items: center; }
    .actions form { display: inline; margin: 0; }
    button, .btn { display: inline-block; border: 0; border-radius: 10px; padding: 10px 16px; font-size: 14px; font-weight: 600; cursor: pointer; background: #22d3a6; color: #04251c; text-decoration: none; font-family: inherit; }
    button:hover, .btn:hover { background: #7cf2d4; }
    .btn-ghost { background: #0d1727; color: #f1f5f9; border: 1px solid #2a3a55; }
    .btn-ghost:hover { background: #14263c; }
    .btn-danger { background: #3a1418; color: #fca5a5; border: 1px solid #7f1d1d; }
    .btn-danger:hover { background: #55191f; }
    .btn-sm { padding: 6px 10px; font-size: 12px; border-radius: 8px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 14px; }
    label { display: block; font-size: 11px; text-transform: uppercase; letter-spacing: .1em; color: #94a3b8; margin: 0 0 6px; font-weight: 600; }
    input[type=text], input[type=password], input[type=date], input[type=url], input[type=email], select { width: 100%; padding: 11px 12px; background: #0a1322; border: 1px solid #2a3a55; border-radius: 10px; color: #f1f5f9; font-size: 14px; outline: none; }
    input:focus, select:focus { border-color: #22d3a6; box-shadow: 0 0 0 3px #22d3a633; }
    .field { margin-bottom: 4px; }
    .row-actions { margin-top: 18px; display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
    .check { display: flex; align-items: center; gap: 8px; font-size: 14px; color: #cbd5e1; margin-top: 8px; font-weight: 400; text-transform: none; letter-spacing: 0; }
    .check input { width: 18px; height: 18px; accent-color: #22d3a6; flex: none; }
    .catgrid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 2px 16px; }
    .catgrid .check { margin-top: 4px; font-size: 13px; }
    .subhead { margin: 18px 0 8px; font-size: 13px; color: #cbd5e1; text-transform: uppercase; letter-spacing: .08em; font-weight: 600; }
    code { background: #0a1322; border: 1px solid #1e2c45; border-radius: 6px; padding: 2px 6px; font-size: 13px; word-break: break-all; }
    hr.sep { border: 0; border-top: 1px solid #1e2c45; margin: 16px 0; }
    .foot { color: #64748b; font-size: 12px; margin-top: 26px; line-height: 1.6; }
</style>
</head>
<body>
<div class="wrap">
    <header>
        <h1>NovaTV</h1><span class="tag">Admin</span>
        <span class="spacer"></span>
        <span class="small muted"><?= h(A('Sprache', 'Language')) ?>: <a href="?lang=de">DE</a> | <a href="?lang=en">EN</a></span>
        <a class="btn btn-ghost btn-sm" href="../index.php" target="_blank" rel="noopener"><?= h(A('Download-Seite', 'Download page')) ?></a>
        <form method="post" action="index.php" style="margin:0"><?= csrf_field() ?><input type="hidden" name="action" value="logout"><button class="btn-ghost btn-sm" type="submit"><?= h(A('Abmelden', 'Sign out')) ?></button></form>
    </header>

    <?php if (!is_https_request()): ?>
        <div class="flash warn"><?= h(A('Kein HTTPS: Zugangsdaten werden unverschlüsselt übertragen. Bitte HTTPS auf dem Server aktivieren (FORCE_HTTPS in config.php).', 'No HTTPS: credentials are transferred unencrypted. Please enable HTTPS on the server (FORCE_HTTPS in config.php).')) ?></div>
    <?php endif; ?>
    <?php if ($flash): ?><div class="flash <?= h($flash['type']) ?>"><?= h($flash['msg']) ?></div><?php endif; ?>

    <?php if ($mustChange): ?>
        <div class="flash err"><?= h(A('Bitte zuerst das Admin-Passwort ändern. Danach ist das Panel voll nutzbar.', 'Please change the admin password first. Then the panel is fully usable.')) ?></div>
        <div class="card" id="settings">
            <h2><?= h(A('Neues Admin-Passwort festlegen', 'Set a new admin password')) ?></h2>
            <p class="desc"><?= A('Das Standard-Passwort (<b>admin</b>) muss vor der ersten Nutzung geändert werden (mindestens 8 Zeichen).', 'The default password (<b>admin</b>) must be changed before first use (at least 8 characters).') ?></p>
            <form method="post" action="index.php">
                <?= csrf_field() ?>
                <input type="hidden" name="action" value="save_settings">
                <?php foreach (['app_name', 'welcome_message', 'admin_user', 'notify_email'] as $k): ?>
                    <input type="hidden" name="<?= h($k) ?>" value="<?= h((string)($settings[$k] ?? '')) ?>">
                <?php endforeach; ?>
                <div class="grid">
                    <div class="field">
                        <label for="s_p1"><?= h(A('Neues Admin-Passwort', 'New admin password')) ?></label>
                        <input type="password" id="s_p1" name="new_password" autocomplete="new-password" autofocus>
                    </div>
                    <div class="field">
                        <label for="s_p2"><?= h(A('Passwort wiederholen', 'Repeat password')) ?></label>
                        <input type="password" id="s_p2" name="new_password2" autocomplete="new-password">
                    </div>
                </div>
                <div class="row-actions"><button type="submit"><?= h(A('Passwort speichern', 'Save password')) ?></button></div>
            </form>
        </div>
    <?php else: ?>

    <div class="statrow">
        <div class="stat"><b><?= count($devices) ?></b><span><?= h(A('Geräte', 'Devices')) ?></span></div>
        <div class="stat"><b style="color:#6ee7b7"><?= $countActive ?></b><span><?= h(A('Aktiv', 'Active')) ?></span></div>
        <div class="stat"><b style="color:#fcd34d"><?= $countPending ?></b><span><?= h(A('Wartet auf Freigabe', 'Waiting for approval')) ?></span></div>
        <div class="stat"><b style="color:#fca5a5"><?= $countBlocked ?></b><span><?= h(A('Gesperrt', 'Blocked')) ?></span></div>
    </div>

    <div class="card">
        <h2><?= h(A('Server-Adresse für die App', 'Server address for the app')) ?></h2>
        <p class="desc"><?= h(A('Diese Adresse im Aktivierungs-Bildschirm der App eingeben: ', 'Enter this address on the activation screen of the app: ')) ?><code><?= h($installUrl) ?></code></p>
        <p class="desc"><?= h(A('Schnell-Einrichtung per Link (z. B. per Messenger an das Gerät senden): ', 'Quick setup by link (e.g. send it to the device with a messenger): ')) ?><code><?= h($setupLink) ?></code></p>
        <p class="desc" style="margin-bottom:0"><?= h(A('Die App zeigt dann ihre MAC-Adresse und das Geräte-Passwort. Das Gerät erscheint hier als „Wartet auf Freigabe“. Nach der Freigabe verbindet sich die App automatisch.', 'The app then shows its MAC address and the device password. The device appears here as “Waiting for approval”. After approval the app connects automatically.')) ?>
        <?php if ($hasApk): ?> · <a href="../download/novatv.apk"><?= h(A('APK herunterladen', 'Download APK')) ?></a><?php endif; ?></p>
    </div>

    <div class="card">
        <h2><?= h(A('Geräte', 'Devices')) ?></h2>
        <p class="desc"><?= h(A('Neue Geräte erscheinen automatisch, sobald die App mit dem Server verbunden war. Zum Freigeben Xtream-Zugangsdaten hinterlegen und „Freigeben“ drücken.', 'New devices appear automatically as soon as the app has connected to the server. To approve a device, store Xtream credentials and press “Approve”.')) ?></p>
        <div class="tablewrap">
        <table>
            <thead><tr><th><?= h(A('Status', 'Status')) ?></th><th><?= h(A('MAC-Adresse / Name', 'MAC address / name')) ?></th><th><?= h(A('Passwort', 'Password')) ?></th><th><?= h(A('IPTV-Zugang', 'IPTV access')) ?></th><th><?= h(A('Läuft ab', 'Expires')) ?></th><th><?= h(A('Zuletzt gesehen', 'Last seen')) ?></th><th><?= h(A('Aktionen', 'Actions')) ?></th></tr></thead>
            <tbody>
            <?php if (!$devices): ?>
                <tr><td colspan="7" class="muted"><?= h(A('Noch keine Geräte registriert.', 'No devices registered yet.')) ?></td></tr>
            <?php endif; ?>
            <?php foreach ($devices as $mac => $d):
                $st = (string)($d['status'] ?? 'pending');
                $exp = trim((string)($d['expires'] ?? ''));
                $isExpired = ($st === 'active' && $exp !== '' && $exp < date('Y-m-d'));
                $badgeClass = $isExpired ? 'b-expired' : ('b-' . $st);
                $badgeText = $isExpired ? A('Abgelaufen', 'Expired') : ($st === 'active' ? A('Aktiv', 'Active') : ($st === 'pending' ? A('Wartet', 'Pending') : A('Gesperrt', 'Blocked')));
                $hasPin = trim((string)($d['pin'] ?? '')) !== '';
                $groups = xtream_groups($d);
                $groupCount = count($groups);
                $gidx = xtream_group_index($d);
                $group = $groups[$gidx] ?? null;
                $providers = xtream_providers($d);
                $serverCount = count($providers);
                $activeServer = xtream_active_index($d);
                $target = xtream_target($d);
                $groupName = ($group !== null && trim((string)($group['name'] ?? '')) !== '') ? (string)$group['name'] : (A('Anbieter ', 'Provider ') . ($gidx + 1));
                ?>
                <tr>
                    <td><span class="badge <?= h($badgeClass) ?>"><?= h($badgeText) ?></span></td>
                    <td>
                        <div class="mono"><?= h($mac) ?></div>
                        <div class="muted small"><?= h(($d['name'] ?? '') !== '' ? $d['name'] : '—') ?><?= !empty($d['model']) ? ' · ' . h($d['model']) : '' ?><?= !empty($d['app_version']) ? ' · v' . h($d['app_version']) : '' ?></div>
                        <?php if ($hasPin || $groupCount > 1 || $serverCount > 1 || $activeServer > 0): ?>
                            <div class="badges">
                                <?php if ($hasPin): ?><span class="badge b-pin">PIN</span><?php endif; ?>
                                <?php if ($groupCount > 1): ?><span class="badge b-pin"><?= h(A('Anbieter ' . ($gidx + 1) . ' aktiv', 'Provider ' . ($gidx + 1) . ' active')) ?></span><?php endif; ?>
                                <?php if ($serverCount > 1): ?><span class="badge b-active"><?= h(A('Ersatz', 'Backup')) ?><?= $serverCount > 2 ? ' 1+2' : '' ?></span><?php endif; ?>
                                <?php if ($activeServer === 1): ?><span class="badge b-expired"><?= h(A('Server 2 aktiv', 'Server 2 active')) ?></span><?php endif; ?>
                                <?php if ($activeServer === 2): ?><span class="badge b-expired"><?= h(A('Server 3 aktiv', 'Server 3 active')) ?></span><?php endif; ?>
                            </div>
                        <?php endif; ?>
                    </td>
                    <td class="mono"><?= h((string)($d['password'] ?? '')) ?></td>
                    <td class="small">
                        <?php if ($target !== null): ?>
                            <div class="mono"><?= h((string)$target['host']) ?></div>
                            <div class="muted"><?= h($groupName) ?> · <?= h(A('Benutzer: ', 'User: ')) ?><?= h((string)$target['user']) ?><?= $serverCount > 1 ? ' · ' . $serverCount . ' Server' : '' ?><?= $groupCount > 1 ? h(A(' · ' . $groupCount . ' Anbieter', ' · ' . $groupCount . ' providers')) : '' ?></div>
                        <?php else: ?><span class="muted">—</span><?php endif; ?>
                    </td>
                    <td class="small"><?= $exp !== '' ? h(date('d.m.Y', strtotime($exp))) : '<span class="muted">' . h(A('unbegrenzt', 'unlimited')) . '</span>' ?></td>
                    <td class="small muted">
                        <?= !empty($d['last_seen']) ? h(date('d.m.Y H:i', (int)$d['last_seen'])) : '—' ?><br>
                        <?= h((string)($d['last_ip'] ?? '')) ?>
                    </td>
                    <td>
                        <div class="actions">
                            <a class="btn btn-ghost btn-sm" href="index.php?edit=<?= h(rawurlencode((string)$mac)) ?>#edit"><?= h(A('Bearbeiten', 'Edit')) ?></a>
                            <?php if ($st !== 'active'): ?>
                                <form method="post" action="index.php">
                                    <?= csrf_field() ?><input type="hidden" name="action" value="approve_device"><input type="hidden" name="mac" value="<?= h((string)$mac) ?>">
                                    <button class="btn-sm" type="submit"><?= h(A('Freigeben', 'Approve')) ?></button>
                                </form>
                            <?php else: ?>
                                <form method="post" action="index.php" onsubmit="return confirm('<?= h(A('Gerät wirklich sperren?', 'Really block this device?')) ?>')">
                                    <?= csrf_field() ?><input type="hidden" name="action" value="block_device"><input type="hidden" name="mac" value="<?= h((string)$mac) ?>">
                                    <button class="btn-danger btn-sm" type="submit"><?= h(A('Sperren', 'Block')) ?></button>
                                </form>
                            <?php endif; ?>
                            <form method="post" action="index.php" onsubmit="return confirm('<?= h(A('Gerät endgültig löschen?', 'Really delete this device permanently?')) ?>')">
                                <?= csrf_field() ?><input type="hidden" name="action" value="delete_device"><input type="hidden" name="mac" value="<?= h((string)$mac) ?>">
                                <button class="btn-danger btn-sm" type="submit"><?= h(A('Löschen', 'Delete')) ?></button>
                            </form>
                        </div>
                    </td>
                </tr>
            <?php endforeach; ?>
            </tbody>
        </table>
        </div>
    </div>

    <?php if ($editDev !== null):
        $st = (string)($editDev['status'] ?? 'pending');
        $editGroups = xtream_groups($editDev);
        $editGroupIdx = xtream_group_index($editDev);
        $editNewProv = !empty($_GET['newprov']) && count($editGroups) < MAX_PROVIDER_GROUPS;
        $hiddenCats = is_array($editDev['hidden_cats'] ?? null) ? $editDev['hidden_cats'] : [];
        $hiddenCatsText = implode(', ', $hiddenCats);
        ?>
    <div class="card" id="edit">
        <h2><?= h(A('Gerät bearbeiten', 'Edit device')) ?></h2>
        <p class="desc"><?= h(A('MAC-Adresse: ', 'MAC address: ')) ?><span class="mono"><?= h($editMac) ?></span> · <?= h(A('Passwort: ', 'Password: ')) ?><span class="mono"><?= h((string)($editDev['password'] ?? '')) ?></span></p>
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="save_device">
            <input type="hidden" name="mac" value="<?= h($editMac) ?>">
            <div class="grid">
                <div class="field">
                    <label for="f_name"><?= h(A('Name / Person', 'Name / person')) ?></label>
                    <input type="text" id="f_name" name="name" value="<?= h((string)($editDev['name'] ?? '')) ?>" placeholder="<?= h(A('z. B. Wohnzimmer Papa', 'e.g. Living room Dad')) ?>">
                </div>
                <div class="field">
                    <label for="f_status"><?= h(A('Status', 'Status')) ?></label>
                    <select id="f_status" name="status">
                        <option value="active" <?= $st === 'active' ? 'selected' : '' ?>><?= h(A('Aktiv (freigegeben)', 'Active (approved)')) ?></option>
                        <option value="pending" <?= $st === 'pending' ? 'selected' : '' ?>><?= h(A('Wartet auf Freigabe', 'Waiting for approval')) ?></option>
                        <option value="blocked" <?= $st === 'blocked' ? 'selected' : '' ?>><?= h(A('Gesperrt', 'Blocked')) ?></option>
                    </select>
                </div>
                <div class="field">
                    <label for="f_group"><?= h(A('Aktiver Anbieter', 'Active provider')) ?></label>
                    <?php if ($editGroups): ?>
                        <select id="f_group" name="xtream_group">
                            <?php foreach ($editGroups as $gi => $gg): ?>
                                <option value="<?= $gi ?>" <?= $gi === $editGroupIdx ? 'selected' : '' ?>><?= h(A('Anbieter ', 'Provider ') . ($gi + 1) . (trim((string)($gg['name'] ?? '')) !== '' ? ' – ' . $gg['name'] : '')) ?></option>
                            <?php endforeach; ?>
                        </select>
                    <?php else: ?>
                        <input type="text" id="f_group" value="<?= h(A('Noch keine Anbieter', 'No providers yet')) ?>" disabled>
                    <?php endif; ?>
                </div>
                <div class="field">
                    <label for="f_exp"><?= h(A('Gültig bis (leer = unbegrenzt)', 'Valid until (empty = unlimited)')) ?></label>
                    <input type="date" id="f_exp" name="expires" value="<?= h(trim((string)($editDev['expires'] ?? ''))) ?>">
                </div>
            </div>

            <p class="desc"><?= h(A('Die Anbieter (IPTV-Zugänge) dieses Geräts werden weiter unten verwaltet. Ein Gerät kann mehrere Anbieter mit je bis zu drei Servern haben; aktiv ist immer nur ein Anbieter.', 'The providers (IPTV accesses) of this device are managed below. A device can have several providers with up to three servers each; only one provider is active at a time.')) ?></p>
            <hr class="sep">
            <div class="subhead"><?= h(A('Kindersicherung', 'Parental lock')) ?></div>
            <p class="desc"><?= h(A('PIN (4–6 Ziffern) schützt in der App die Bereiche Filme und Serien. Ausgeblendete Kategorien erscheinen auf diesem Gerät gar nicht. Leer lassen = aus.', 'A PIN (4–6 digits) protects the Movies and Series areas in the app. Hidden categories do not appear on this device at all. Leave empty = off.')) ?></p>
            <?php if ($showCats && $catError === ''): ?><input type="hidden" name="cats_form" value="1"><?php endif; ?>
            <div class="grid">
                <div class="field">
                    <label for="f_pin"><?= h(A('PIN (4–6 Ziffern, leer = aus)', 'PIN (4–6 digits, empty = off)')) ?></label>
                    <input type="text" id="f_pin" name="pin" value="<?= h((string)($editDev['pin'] ?? '')) ?>" inputmode="numeric" pattern="\d{4,6}" placeholder="<?= h(A('z. B. 1234', 'e.g. 1234')) ?>" autocomplete="off">
                </div>
            </div>
            <?php if (!$showCats): ?>
                <p class="desc" style="margin-top:12px"><?= h(A('Ausgeblendete Kategorien: ', 'Hidden categories: ')) ?><?= $hiddenCatsText !== '' ? '<span class="mono small">' . h($hiddenCatsText) . '</span>' : h(A('keine', 'none')) ?></p>
                <a class="btn btn-ghost btn-sm" href="index.php?edit=<?= h(rawurlencode($editMac)) ?>&amp;cats=1#edit"><?= h(A('Kategorien laden und auswählen', 'Load and select categories')) ?></a>
            <?php else: ?>
                <?php if ($catError !== ''): ?>
                    <div class="flash err" style="margin: 12px 0 0"><?= h($catError) ?></div>
                    <p class="small" style="margin-top:10px"><a href="index.php?edit=<?= h(rawurlencode($editMac)) ?>#edit"><?= h(A('Zurück ohne Kategorien-Liste', 'Back without category list')) ?></a></p>
                <?php else: ?>
                    <?php foreach (['live' => 'Live', 'vod' => A('Filme', 'Movies'), 'series' => A('Serien', 'Series')] as $k => $grpLabel): if (empty($catGroups[$k])) continue; ?>
                        <label style="margin-top:12px" class="subhead"><?= h($grpLabel) ?></label>
                        <div class="catgrid">
                            <?php foreach ($catGroups[$k] as $c): $val = $k . ':' . $c['id']; ?>
                                <label class="check"><input type="checkbox" name="hide[]" value="<?= h($val) ?>" <?= in_array($val, $hiddenCats, true) ? 'checked' : '' ?>> <span><?= h($c['name']) ?> <span class="muted small">(<?= h($c['id']) ?>)</span></span></label>
                            <?php endforeach; ?>
                        </div>
                    <?php endforeach; ?>
                    <p class="small" style="margin-top:12px"><a href="index.php?edit=<?= h(rawurlencode($editMac)) ?>#edit"><?= h(A('Kategorien-Liste ausblenden', 'Hide category list')) ?></a> <?= h(A('(nichts ausgewählt = keine Kategorie ausgeblendet)', '(nothing selected = no category hidden)')) ?></p>
                <?php endif; ?>
            <?php endif; ?>

            <hr class="sep">
            <label class="check"><input type="checkbox" name="rotate_token" value="1"> <?= h(A('Sitzung neu erzeugen (Tokenerneuerung, bestehende App-Sitzung wird abgemeldet)', 'Create a new session (new token, the existing app session is signed out)')) ?></label>
            <div class="row-actions">
                <button type="submit"><?= h(A('Speichern', 'Save')) ?></button>
                <a class="btn btn-ghost" href="index.php"><?= h(A('Abbrechen', 'Cancel')) ?></a>
            </div>
        </form>
    </div>

    <div class="card" id="providers">
        <h2><?= h(A('Anbieter (IPTV-Zugänge)', 'Providers (IPTV accesses)')) ?></h2>
        <p class="desc"><?= A('Bis zu ' . MAX_PROVIDER_GROUPS . ' Anbieter pro Gerät. Jeder Anbieter hat bis zu drei Server (gleiche Playlist), Server 1 ist Pflicht, Server 3 braucht Server 2. Die App nutzt immer nur einen Anbieter und innerhalb dieses Anbieters immer nur einen Server. Fällt der aktive Server aus, wechselt die App automatisch zum nächsten Server <b>desselben Anbieters</b> (aktiver Server bleibt gespeichert). Andere Anbieter werden nie automatisch verwendet – sie können eine andere Playlist haben. Den aktiven Anbieter des Geräts wählst du oben unter „Gerät bearbeiten“.', 'Up to ' . MAX_PROVIDER_GROUPS . ' providers per device. Each provider has up to three servers (same playlist); Server 1 is required, Server 3 needs Server 2. The app always uses only one provider and, inside that provider, only one server. If the active server fails, the app automatically switches to the next server <b>of the same provider</b> (the active server stays saved). Other providers are never used automatically – they may have a different playlist. You choose the active provider of the device above under “Edit device”.') ?></p>
        <?php if (!$editGroups): ?>
            <p class="desc"><?= A('<b>Noch keine eigenen Anbieter.</b> Beim Freigeben werden die Standard-Anbieter aus den Einstellungen kopiert, oder du legst hier eigene an.', '<b>No own providers yet.</b> On approval the default providers from the settings are copied, or you can add your own here.') ?></p>
        <?php endif; ?>
        <?php foreach ($editGroups as $gi => $gg): ?>
            <?php if ($gi === $editGroupIdx): ?><p class="desc" style="margin-bottom:0"><span class="badge b-active"><?= h(A('Aktiver Anbieter des Geräts', 'Active provider of the device')) ?></span></p><?php endif; ?>
            <?= provider_form_html('device', $gi, $gg, $editMac) ?>
        <?php endforeach; ?>
        <?php if ($editNewProv): ?>
            <?= provider_form_html('device', '', null, $editMac) ?>
        <?php else: ?>
            <div class="row-actions">
                <?php if (count($editGroups) < MAX_PROVIDER_GROUPS): ?>
                    <a class="btn btn-ghost btn-sm" href="index.php?edit=<?= h(rawurlencode($editMac)) ?>&amp;newprov=1#providers"><?= h(A('Anbieter hinzufügen', 'Add provider')) ?></a>
                <?php else: ?>
                    <span class="muted small"><?= h(A('Maximal ' . MAX_PROVIDER_GROUPS . ' Anbieter erreicht.', 'Maximum of ' . MAX_PROVIDER_GROUPS . ' providers reached.')) ?></span>
                <?php endif; ?>
            </div>
        <?php endif; ?>
    </div>
    <?php endif; ?>

    <div class="card" id="settings">
        <h2><?= h(A('Einstellungen', 'Settings')) ?></h2>
        <p class="desc"><?= h(A('Anzeigename, Willkommenstext, Benachrichtigungen und Admin-Passwort. Die Standard-Anbieter (IPTV-Zugänge) stehen im Abschnitt darunter.', 'Display name, welcome text, notifications and admin password. The default providers (IPTV accesses) are in the section below.')) ?></p>
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="save_settings">
            <div class="grid">
                <div class="field">
                    <label for="s_app"><?= h(A('Anzeigename (Download-Seite)', 'Display name (download page)')) ?></label>
                    <input type="text" id="s_app" name="app_name" value="<?= h((string)$settings['app_name']) ?>">
                </div>
                <div class="field">
                    <label for="s_welcome"><?= h(A('Willkommenstext', 'Welcome text')) ?></label>
                    <input type="text" id="s_welcome" name="welcome_message" value="<?= h((string)$settings['welcome_message']) ?>">
                </div>
                <div class="field">
                    <label for="s_mail"><?= h(A('E-Mail für Benachrichtigungen (leer = aus)', 'E-mail for notifications (empty = off)')) ?></label>
                    <input type="text" id="s_mail" name="notify_email" value="<?= h((string)($settings['notify_email'] ?? '')) ?>" placeholder="name@example.de" inputmode="email" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_au"><?= h(A('Admin-Benutzername', 'Admin user name')) ?></label>
                    <input type="text" id="s_au" name="admin_user" value="<?= h((string)$settings['admin_user']) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_p1"><?= h(A('Neues Admin-Passwort (leer = unverändert)', 'New admin password (empty = unchanged)')) ?></label>
                    <input type="password" id="s_p1" name="new_password" autocomplete="new-password">
                </div>
                <div class="field">
                    <label for="s_p2"><?= h(A('Neues Admin-Passwort wiederholen', 'Repeat new admin password')) ?></label>
                    <input type="password" id="s_p2" name="new_password2" autocomplete="new-password">
                </div>
            </div>
            <p class="desc" style="margin-top:12px"><?= h(A('Bei gesetzter E-Mail-Adresse wird bei jedem neuen Gerät eine Benachrichtigung „Neues Gerät wartet auf Freigabe“ verschickt (funktioniert nur, wenn der Webspace E-Mails versenden darf).', 'If an e-mail address is set, a notification “New device waiting for approval” is sent for every new device (only works if the web space is allowed to send e-mails).')) ?></p>
            <div class="row-actions"><button type="submit"><?= h(A('Einstellungen speichern', 'Save settings')) ?></button></div>
        </form>
    </div>

    <div class="card" id="defaultproviders">
        <?php
        $defGroups = is_array($settings['default_providers'] ?? null) ? array_values($settings['default_providers']) : [];
        $newDefProv = !empty($_GET['newprov']) && $editDev === null && count($defGroups) < MAX_PROVIDER_GROUPS;
        ?>
        <h2><?= h(A('Standard-Anbieter', 'Default providers')) ?></h2>
        <p class="desc"><?= A('Diese Anbieter werden beim Freigeben eines Geräts kopiert, das noch keine eigenen Anbieter hat. Danach kann jedes Gerät eigene Anbieter bekommen. Bis zu ' . MAX_PROVIDER_GROUPS . ' Anbieter mit je bis zu drei Servern (gleiche Playlist innerhalb eines Anbieters).', 'These providers are copied when a device that has no own providers is approved. After that each device can get its own providers. Up to ' . MAX_PROVIDER_GROUPS . ' providers with up to three servers each (same playlist within one provider).') ?></p>
        <?php if (!$defGroups): ?>
            <p class="desc"><?= A('<b>Noch keine Standard-Anbieter.</b> Ohne Anbieter können neue Geräte nicht freigegeben werden, bis du beim Gerät oder hier Zugangsdaten hinterlegst.', '<b>No default providers yet.</b> Without a provider, new devices cannot be approved until you store credentials on the device or here.') ?></p>
        <?php endif; ?>
        <?php foreach ($defGroups as $gi => $gg): ?>
            <?= provider_form_html('default', $gi, $gg) ?>
        <?php endforeach; ?>
        <?php if ($newDefProv): ?>
            <?= provider_form_html('default', '', null) ?>
        <?php else: ?>
            <div class="row-actions">
                <?php if (count($defGroups) < MAX_PROVIDER_GROUPS): ?>
                    <a class="btn btn-ghost btn-sm" href="index.php?newprov=1#defaultproviders"><?= h(A('Anbieter hinzufügen', 'Add provider')) ?></a>
                <?php else: ?>
                    <span class="muted small"><?= h(A('Maximal ' . MAX_PROVIDER_GROUPS . ' Anbieter erreicht.', 'Maximum of ' . MAX_PROVIDER_GROUPS . ' providers reached.')) ?></span>
                <?php endif; ?>
            </div>
        <?php endif; ?>
    </div>

    <?php
    $tCfg = $editDev;
    if ($tCfg !== null && !xtream_groups($tCfg)) {
        $tCfg['providers'] = provider_groups_normalize($settings['default_providers'] ?? []);
        $tCfg['xtream_group'] = 0;
    }
    $tTarget = $tCfg !== null ? xtream_target($tCfg) : null;
    if ($tTarget === null) {
        $defs = provider_groups_normalize($settings['default_providers'] ?? []);
        $defServers = $defs ? xtream_group_servers($defs[0]) : [];
        $tTarget = $defServers[0] ?? null;
    }
    ?>
    <div class="card" id="test">
        <h2><?= h(A('Xtream-Verbindung testen', 'Test Xtream connection')) ?></h2>
        <p class="desc"><?= A('Prüft Host, Benutzername und Passwort direkt gegen <code>player_api.php</code> des IPTV-Anbieters.', 'Checks host, user name and password directly against <code>player_api.php</code> of the IPTV provider.') ?></p>
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="test_xtream">
            <div class="grid">
                <div class="field"><label for="t_h"><?= h(A('Host', 'Host')) ?></label><input type="text" id="t_h" name="test_host" value="<?= h((string)($tTarget['host'] ?? '')) ?>" placeholder="http://iptv-anbieter.de:8080"></div>
                <div class="field"><label for="t_u"><?= h(A('Benutzer', 'User')) ?></label><input type="text" id="t_u" name="test_user" value="<?= h((string)($tTarget['user'] ?? '')) ?>" autocomplete="off"></div>
                <div class="field"><label for="t_p"><?= h(A('Passwort', 'Password')) ?></label><input type="text" id="t_p" name="test_pass" value="" autocomplete="off" placeholder="<?= h(A('Passwort eingeben', 'Enter password')) ?>"></div>
            </div>
            <div class="row-actions"><button class="btn-ghost" type="submit"><?= h(A('Verbindung testen', 'Test connection')) ?></button></div>
        </form>
    </div>

    <div class="card" id="log">
        <h2><?= h(A('Aktivitätsprotokoll & Backup', 'Activity log & backup')) ?></h2>
        <p class="desc"><?= h(A('Die letzten Ereignisse auf dem Server. Das Backup enthält alle Geräte, Einstellungen und Zugangsdaten – bitte sicher aufbewahren.', 'The latest events on the server. The backup contains all devices, settings and credentials – keep it safe.')) ?></p>
        <form method="post" action="index.php" style="margin: 0 0 14px">
            <?= csrf_field() ?><input type="hidden" name="action" value="backup">
            <button class="btn-ghost" type="submit"><?= h(A('Backup herunterladen', 'Download backup')) ?></button>
        </form>
        <div class="tablewrap">
        <table>
            <thead><tr><th><?= h(A('Zeit', 'Time')) ?></th><th><?= h(A('Typ', 'Type')) ?></th><th><?= h(A('Ereignis', 'Event')) ?></th></tr></thead>
            <tbody>
            <?php
            $logEntries = [];
            foreach ($db['log'] as $e) {
                if (is_array($e)) $logEntries[] = $e;
                if (count($logEntries) >= 40) break;
            }
            ?>
            <?php if (!$logEntries): ?><tr><td colspan="3" class="muted"><?= h(A('Noch keine Einträge.', 'No entries yet.')) ?></td></tr><?php endif; ?>
            <?php foreach ($logEntries as $e): ?>
                <tr>
                    <td class="small muted" style="white-space:nowrap"><?= h(date('d.m.Y H:i', (int)($e['t'] ?? 0))) ?></td>
                    <td class="small mono"><?= h((string)($e['type'] ?? '')) ?></td>
                    <td class="small"><?= h((string)($e['text'] ?? '')) ?></td>
                </tr>
            <?php endforeach; ?>
            </tbody>
        </table>
        </div>
    </div>
    <?php endif; ?>

    <div class="foot">
        NovaTV {<?= h((string)$settings['app_name']) ?>} · <?= h(A('Server-Adresse: ', 'Server address: ')) ?><span class="mono"><?= h($appUrl) ?></span><br>
        <?= h(A('Einrichtungs-Link: ', 'Setup link: ')) ?><span class="mono"><?= h($setupLink) ?></span><br>
        <?= h(A('Speicherort der Daten: ', 'Data location: ')) ?><span class="mono">data/db.json</span> <?= h(A('und', 'and')) ?> <span class="mono">data/epg/</span> <?= h(A('(durch .htaccess geschützt; auf Nginx bitte selbst sperren).', '(protected by .htaccess; on Nginx please block it yourself).')) ?>
    </div>
</div>
</body>
</html>
