<?php
declare(strict_types=1);

/**
 * NovaTV – admin panel
 * Login, device approval (MAC + device password), Xtream credentials per device,
 * backup accounts (up to three servers of one provider), parental lock (PIN + hidden categories), expiry dates,
 * block/delete, default settings, activity log and backup download.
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
        exit('Ungültiges CSRF-Token. Bitte Seite neu laden.');
    }
}

$action = (string)($_POST['action'] ?? '');
$method = (string)($_SERVER['REQUEST_METHOD'] ?? 'GET');

if ($action === 'login' && $method === 'POST') {
    $ip = client_ip();
    if (!rate_limit_check('login', $ip, 5, 900)) {
        http_response_code(429);
        flash('err', 'Zu viele Fehlversuche. Bitte in 15 Minuten erneut versuchen.');
    } else {
        $user = trim((string)($_POST['user'] ?? ''));
        $pass = (string)($_POST['pass'] ?? '');
        if (admin_check($user, $pass)) {
            rate_limit_reset('login', $ip);
            session_regenerate_id(true);
            $_SESSION['admin'] = true;
            $_SESSION['csrf'] = bin2hex(random_bytes(16));
            flash('ok', 'Anmeldung erfolgreich.');
            go('index.php');
        }
        $cnt = rate_limit_fail('login', $ip, 5, 900);
        log_event('login_fail', 'Fehlgeschlagene Admin-Anmeldung von ' . $ip . ' (Benutzer: ' . substr($user, 0, 40) . ')');
        if ($cnt >= 5) {
            log_event('rate_limit', 'Admin-Anmeldung für 15 Minuten gesperrt (zu viele Fehlversuche, ' . $ip . ')');
        }
        usleep(400000);
        flash('err', 'Benutzername oder Passwort ist falsch.');
        go('index.php');
    }
}

if ($action === 'logout') {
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
<html lang="de">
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
    <p class="sub">Administration · Geräte &amp; Server</p>
    <?php if ($flash): ?><div class="flash <?= h($flash['type']) ?>"><?= h($flash['msg']) ?></div><?php endif; ?>
    <form method="post" action="index.php" autocomplete="off">
        <input type="hidden" name="action" value="login">
        <label for="user">Benutzername</label>
        <input type="text" id="user" name="user" value="<?= h((string)$db['settings']['admin_user']) ?>" autocapitalize="none">
        <label for="pass">Passwort</label>
        <input type="password" id="pass" name="pass" autofocus>
        <div style="margin-top:22px"><button type="submit" style="width:100%">Anmelden</button></div>
    </form>
    <?php if (admin_is_default_password($db)): ?>
        <p class="hint warn">Erste Anmeldung: Benutzer <b>admin</b>, Passwort <b>admin</b>. Das Panel verlangt danach sofort ein neues Passwort.</p>
    <?php endif; ?>
    <p class="hint">Zurück zur <a href="../index.php" style="color:#22d3a6">Download-Seite</a>.</p>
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
        flash('err', 'Bitte zuerst das Admin-Passwort ändern.');
        go('index.php#settings');
    }

    if ($action === 'save_device') {
        $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
        $name = trim((string)($_POST['name'] ?? ''));
        $status = (string)($_POST['status'] ?? 'pending');
        if (!in_array($status, ['pending', 'active', 'blocked'], true)) $status = 'pending';
        $host = trim((string)($_POST['xtream_host'] ?? ''));
        $user = trim((string)($_POST['xtream_user'] ?? ''));
        $pass = trim((string)($_POST['xtream_pass'] ?? ''));
        $expires = trim((string)($_POST['expires'] ?? ''));
        if ($expires !== '' && !preg_match('/^\d{4}-\d{2}-\d{2}$/', $expires)) $expires = '';
        $rotate = !empty($_POST['rotate_token']);
        $pinGiven = array_key_exists('pin', $_POST);
        $pin = trim((string)($_POST['pin'] ?? ''));
        if ($pinGiven && $pin !== '' && !preg_match('/^\d{4,6}$/', $pin)) {
            flash('err', 'Die PIN muss aus 4 bis 6 Ziffern bestehen.');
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
        $backupGiven = [];
        foreach (['xtream_host2', 'xtream_user2', 'xtream_pass2', 'xtream_host3', 'xtream_user3', 'xtream_pass3'] as $k) {
            if (array_key_exists($k, $_POST)) $backupGiven[$k] = trim((string)$_POST[$k]);
        }
        $activePosted = array_key_exists('active_provider', $_POST) ? (int)$_POST['active_provider'] : null;
        $err = '';
        db_mutate(function (array &$db) use ($mac, $name, $status, $host, $user, $pass, $expires, $rotate, $pinGiven, $pin, $hiddenCats, $backupGiven, $activePosted, &$err): void {
            if (!isset($db['devices'][$mac])) {
                $err = 'Gerät nicht gefunden.';
                return;
            }
            $d = &$db['devices'][$mac];
            $d['name'] = substr($name, 0, 80);
            $d['status'] = $status;
            $d['xtream_host'] = substr($host, 0, 200);
            $d['xtream_user'] = substr($user, 0, 120);
            $d['xtream_pass'] = substr($pass, 0, 120);
            $d['expires'] = $expires;
            if ($pinGiven) $d['pin'] = $pin;
            if ($hiddenCats !== null) $d['hidden_cats'] = $hiddenCats;
            if (isset($backupGiven['xtream_host2'])) $d['xtream_host2'] = substr($backupGiven['xtream_host2'], 0, 200);
            if (isset($backupGiven['xtream_user2'])) $d['xtream_user2'] = substr($backupGiven['xtream_user2'], 0, 120);
            if (isset($backupGiven['xtream_pass2'])) $d['xtream_pass2'] = substr($backupGiven['xtream_pass2'], 0, 120);
            if (isset($backupGiven['xtream_host3'])) $d['xtream_host3'] = substr($backupGiven['xtream_host3'], 0, 200);
            if (isset($backupGiven['xtream_user3'])) $d['xtream_user3'] = substr($backupGiven['xtream_user3'], 0, 120);
            if (isset($backupGiven['xtream_pass3'])) $d['xtream_pass3'] = substr($backupGiven['xtream_pass3'], 0, 120);
            // Server 2 is the first backup; Server 3 only exists together with Server 2.
            if (trim((string)$d['xtream_host2']) === '') {
                $d['xtream_host2'] = '';
                $d['xtream_user2'] = '';
                $d['xtream_pass2'] = '';
            }
            if (trim((string)$d['xtream_host3']) === '') {
                $d['xtream_host3'] = '';
                $d['xtream_user3'] = '';
                $d['xtream_pass3'] = '';
            }
            if (trim((string)$d['xtream_host2']) === '' || trim((string)$d['xtream_user2']) === '' || trim((string)$d['xtream_pass2']) === '') {
                $d['xtream_host3'] = '';
                $d['xtream_user3'] = '';
                $d['xtream_pass3'] = '';
            }
            $usable = [];
            foreach ([0 => ['xtream_host', 'xtream_user', 'xtream_pass'], 1 => ['xtream_host2', 'xtream_user2', 'xtream_pass2'], 2 => ['xtream_host3', 'xtream_user3', 'xtream_pass3']] as $slot => $keys) {
                $usable[$slot] = trim((string)$d[$keys[0]]) !== '' && trim((string)$d[$keys[1]]) !== '' && trim((string)$d[$keys[2]]) !== '';
            }
            $want = $activePosted !== null ? $activePosted : (int)($d['active_provider'] ?? 0);
            if ($want !== 1 && $want !== 2) $want = 0;
            if ($want === 1 && !$usable[1]) $want = 0;
            if ($want === 2 && (!$usable[2] || !$usable[1])) $want = $usable[1] ? 1 : 0;
            if (!$usable[0] && $usable[1]) $want = 1;
            $d['active_provider'] = $want;
            if ($rotate) $d['token'] = $status === 'active' ? new_token() : '';
            elseif ($status === 'active' && ($d['token'] ?? '') === '') $d['token'] = new_token();
            log_add($db, 'save', 'Gerät gespeichert: ' . $mac . ($name !== '' ? ' (' . $name . ')' : ''));
        });
        flash($err !== '' ? 'err' : 'ok', $err !== '' ? $err : 'Gerät gespeichert.');
        go('index.php?edit=' . rawurlencode($mac) . '#edit');
    }

    if ($action === 'approve_device') {
        $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
        $err = '';
        db_mutate(function (array &$db) use ($mac, &$err): void {
            if (!isset($db['devices'][$mac])) {
                $err = 'Gerät nicht gefunden.';
                return;
            }
            $d = &$db['devices'][$mac];
            $s = $db['settings'];
            if (trim((string)($d['xtream_host'] ?? '')) === '') $d['xtream_host'] = (string)($s['default_xtream_host'] ?? '');
            if (trim((string)($d['xtream_user'] ?? '')) === '') $d['xtream_user'] = (string)($s['default_xtream_user'] ?? '');
            if (trim((string)($d['xtream_pass'] ?? '')) === '') $d['xtream_pass'] = (string)($s['default_xtream_pass'] ?? '');
            if (trim((string)($d['xtream_host2'] ?? '')) === '' && trim((string)($d['xtream_user2'] ?? '')) === '' && trim((string)($d['xtream_pass2'] ?? '')) === '') {
                $d['xtream_host2'] = (string)($s['default_xtream_host2'] ?? '');
                $d['xtream_user2'] = (string)($s['default_xtream_user2'] ?? '');
                $d['xtream_pass2'] = (string)($s['default_xtream_pass2'] ?? '');
            }
            if (trim((string)($d['xtream_host3'] ?? '')) === '' && trim((string)($d['xtream_user3'] ?? '')) === '' && trim((string)($d['xtream_pass3'] ?? '')) === '') {
                $d['xtream_host3'] = (string)($s['default_xtream_host3'] ?? '');
                $d['xtream_user3'] = (string)($s['default_xtream_user3'] ?? '');
                $d['xtream_pass3'] = (string)($s['default_xtream_pass3'] ?? '');
            }
            if (trim((string)($d['xtream_host'] ?? '')) === '' || trim((string)($d['xtream_user'] ?? '')) === '' || trim((string)($d['xtream_pass'] ?? '')) === '') {
                $err = 'Bitte zuerst Xtream-Zugangsdaten beim Gerät oder in den Einstellungen hinterlegen.';
                return;
            }
            // Server 3 needs a complete Server 2; an incomplete active backup falls back to Server 1.
            if (trim((string)($d['xtream_host2'] ?? '')) === '' || trim((string)($d['xtream_user2'] ?? '')) === '' || trim((string)($d['xtream_pass2'] ?? '')) === '') {
                $d['xtream_host3'] = '';
                $d['xtream_user3'] = '';
                $d['xtream_pass3'] = '';
            }
            $has2 = trim((string)($d['xtream_host2'] ?? '')) !== '' && trim((string)($d['xtream_user2'] ?? '')) !== '' && trim((string)($d['xtream_pass2'] ?? '')) !== '';
            $has3 = trim((string)($d['xtream_host3'] ?? '')) !== '' && trim((string)($d['xtream_user3'] ?? '')) !== '' && trim((string)($d['xtream_pass3'] ?? '')) !== '';
            $ap = xtream_active_index($d);
            if ($ap === 1 && !$has2) $ap = 0;
            if ($ap === 2 && !$has3) $ap = $has2 ? 1 : 0;
            $d['active_provider'] = $ap;
            $d['status'] = 'active';
            if (($d['token'] ?? '') === '') $d['token'] = new_token();
            log_add($db, 'approve', 'Gerät freigegeben: ' . $mac . (($d['name'] ?? '') !== '' ? ' (' . $d['name'] . ')' : ''));
        });
        flash($err !== '' ? 'err' : 'ok', $err !== '' ? $err : 'Gerät freigegeben.');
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
        flash('ok', 'Gerät gesperrt.');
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
        flash('ok', 'Gerät gelöscht.');
        go('index.php');
    }

    if ($action === 'backup') {
        log_event('backup', 'Backup heruntergeladen von ' . client_ip());
        $data = db_read();
        header('Content-Type: application/json; charset=utf-8');
        header('Content-Disposition: attachment; filename="novatv-backup-' . date('Ymd-Hi') . '.json"');
        header('Cache-Control: no-store');
        echo json_encode($data, JSON_PRETTY_PRINT | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE);
        exit;
    }

    if ($action === 'save_settings') {
        $appName = trim((string)($_POST['app_name'] ?? 'NovaTV'));
        if ($appName === '') $appName = 'NovaTV';
        $welcome = trim((string)($_POST['welcome_message'] ?? ''));
        $dh = trim((string)($_POST['default_xtream_host'] ?? ''));
        $du = trim((string)($_POST['default_xtream_user'] ?? ''));
        $dp = trim((string)($_POST['default_xtream_pass'] ?? ''));
        $dh2 = trim((string)($_POST['default_xtream_host2'] ?? ''));
        $du2 = trim((string)($_POST['default_xtream_user2'] ?? ''));
        $dp2 = trim((string)($_POST['default_xtream_pass2'] ?? ''));
        $dh3 = trim((string)($_POST['default_xtream_host3'] ?? ''));
        $du3 = trim((string)($_POST['default_xtream_user3'] ?? ''));
        $dp3 = trim((string)($_POST['default_xtream_pass3'] ?? ''));
        $adminUser = trim((string)($_POST['admin_user'] ?? 'admin'));
        if ($adminUser === '') $adminUser = 'admin';
        $notify = array_key_exists('notify_email', $_POST)
            ? trim((string)$_POST['notify_email'])
            : (string)($dbNow['settings']['notify_email'] ?? '');
        $newPass = (string)($_POST['new_password'] ?? '');
        $newPass2 = (string)($_POST['new_password2'] ?? '');
        $err = '';
        if ($newPass !== '') {
            if (strlen($newPass) < 8) $err = 'Das neue Passwort muss mindestens 8 Zeichen lang sein.';
            elseif ($newPass !== $newPass2) $err = 'Die beiden Passwörter stimmen nicht überein.';
        } elseif ($mustChangeNow) {
            $err = 'Bitte zuerst das Admin-Passwort ändern (mindestens 8 Zeichen).';
        }
        if ($err === '' && $notify !== '' && !filter_var($notify, FILTER_VALIDATE_EMAIL)) {
            $err = 'Ungültige E-Mail-Adresse für Benachrichtigungen.';
        }
        if ($err !== '') {
            flash('err', $err);
            go('index.php#settings');
        }
        db_mutate(function (array &$db) use ($appName, $welcome, $dh, $du, $dp, $dh2, $du2, $dp2, $dh3, $du3, $dp3, $adminUser, $notify, $newPass): void {
            $s = &$db['settings'];
            $s['app_name'] = substr($appName, 0, 40);
            $s['welcome_message'] = substr($welcome, 0, 300);
            $s['default_xtream_host'] = substr($dh, 0, 200);
            $s['default_xtream_user'] = substr($du, 0, 120);
            $s['default_xtream_pass'] = substr($dp, 0, 120);
            $s['default_xtream_host2'] = substr($dh2, 0, 200);
            $s['default_xtream_user2'] = substr($du2, 0, 120);
            $s['default_xtream_pass2'] = substr($dp2, 0, 120);
            $s['default_xtream_host3'] = substr($dh3, 0, 200);
            $s['default_xtream_user3'] = substr($du3, 0, 120);
            $s['default_xtream_pass3'] = substr($dp3, 0, 120);
            // Server 2 is the first backup; Server 3 only exists together with a complete Server 2.
            if ($s['default_xtream_host2'] === '' || $s['default_xtream_user2'] === '' || $s['default_xtream_pass2'] === '') {
                $s['default_xtream_host2'] = '';
                $s['default_xtream_user2'] = '';
                $s['default_xtream_pass2'] = '';
                $s['default_xtream_host3'] = '';
                $s['default_xtream_user3'] = '';
                $s['default_xtream_pass3'] = '';
            }
            if ($s['default_xtream_host3'] === '' || $s['default_xtream_user3'] === '' || $s['default_xtream_pass3'] === '') {
                $s['default_xtream_host3'] = '';
                $s['default_xtream_user3'] = '';
                $s['default_xtream_pass3'] = '';
            }
            $s['admin_user'] = substr($adminUser, 0, 60);
            $s['notify_email'] = substr($notify, 0, 190);
            if ($newPass !== '') $s['admin_hash'] = password_hash($newPass, PASSWORD_DEFAULT);
            log_add($db, 'settings', 'Einstellungen gespeichert');
            if ($newPass !== '') log_add($db, 'password', 'Admin-Passwort geändert');
        });
        flash('ok', 'Einstellungen gespeichert.' . ($newPass !== '' ? ' Das neue Admin-Passwort ist aktiv.' : ''));
        go('index.php#settings');
    }

    if ($action === 'test_xtream') {
        $host = xtream_base_url((string)($_POST['test_host'] ?? ''));
        $user = trim((string)($_POST['test_user'] ?? ''));
        $pass = trim((string)($_POST['test_pass'] ?? ''));
        if ($host === '' || $user === '' || $pass === '') {
            flash('err', 'Bitte Host, Benutzername und Passwort für den Test angeben.');
            go('index.php#test');
        }
        $url = $host . '/player_api.php?' . http_build_query(['username' => $user, 'password' => $pass]);
        [$ok, $body, $code, $e] = http_get($url, 15);
        if (!$ok) {
            flash('err', 'Keine Verbindung zum IPTV-Server: ' . ($e !== '' ? $e : 'HTTP ' . $code));
            go('index.php#test');
        }
        $data = json_decode(trim((string)$body), true);
        if (!is_array($data) || !isset($data['user_info']) || !is_array($data['user_info'])) {
            flash('err', 'Der IPTV-Server hat kein gültiges Xtream-JSON geliefert.');
            go('index.php#test');
        }
        $ui = $data['user_info'];
        if ((string)($ui['auth'] ?? '0') !== '1') {
            flash('err', 'Der IPTV-Server hat die Zugangsdaten abgelehnt (auth=' . (string)($ui['auth'] ?? '0') . ', status=' . (string)($ui['status'] ?? '?') . ').');
            go('index.php#test');
        }
        $msg = 'Verbindung OK. Konto: ' . (string)($ui['username'] ?? $user) . ' · Status: ' . (string)($ui['status'] ?? '?');
        if (!empty($ui['exp_date'])) $msg .= ' · Läuft ab: ' . date('d.m.Y', (int)$ui['exp_date']);
        if (isset($ui['max_connections'])) $msg .= ' · Max. Verbindungen: ' . (string)$ui['max_connections'];
        $msg .= ' · Aktive Verbindungen: ' . (string)($ui['active_cons'] ?? '0');
        flash('ok', $msg);
        go('index.php#test');
    }

    flash('err', 'Unbekannte Aktion.');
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
    if (trim((string)($tmpDev['xtream_host'] ?? '')) === '') {
        $tmpDev['xtream_host'] = (string)$settings['default_xtream_host'];
        $tmpDev['xtream_user'] = (string)$settings['default_xtream_user'];
        $tmpDev['xtream_pass'] = (string)$settings['default_xtream_pass'];
    }
    unset($tmpDev['mac']);
    $acts = ['live' => 'get_live_categories', 'vod' => 'get_vod_categories', 'series' => 'get_series_categories'];
    foreach ($acts as $k => $act) {
        [$xok, $xbody] = xtream_api($tmpDev, ['action' => $act], 15);
        if (!$xok) {
            $catError = 'Die Kategorien konnten nicht vom IPTV-Server geladen werden. Bitte Zugangsdaten prüfen.';
            continue;
        }
        $data = json_decode($xbody, true);
        if (!is_array($data)) {
            $catError = 'Der IPTV-Server hat keine gültige Kategorien-Liste geliefert.';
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
        $catError = 'Der IPTV-Server hat keine Kategorien geliefert.';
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
<html lang="de">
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
        <a class="btn btn-ghost btn-sm" href="../index.php" target="_blank" rel="noopener">Download-Seite</a>
        <form method="post" action="index.php" style="margin:0"><input type="hidden" name="action" value="logout"><button class="btn-ghost btn-sm" type="submit">Abmelden</button></form>
    </header>

    <?php if (!is_https_request()): ?>
        <div class="flash warn">Kein HTTPS: Zugangsdaten werden unverschlüsselt übertragen. Bitte HTTPS auf dem Server aktivieren (FORCE_HTTPS in config.php).</div>
    <?php endif; ?>
    <?php if ($flash): ?><div class="flash <?= h($flash['type']) ?>"><?= h($flash['msg']) ?></div><?php endif; ?>

    <?php if ($mustChange): ?>
        <div class="flash err">Bitte zuerst das Admin-Passwort ändern. Danach ist das Panel voll nutzbar.</div>
        <div class="card" id="settings">
            <h2>Neues Admin-Passwort festlegen</h2>
            <p class="desc">Das Standard-Passwort (<b>admin</b>) muss vor der ersten Nutzung geändert werden (mindestens 8 Zeichen).</p>
            <form method="post" action="index.php">
                <?= csrf_field() ?>
                <input type="hidden" name="action" value="save_settings">
                <?php foreach (['app_name', 'welcome_message', 'default_xtream_host', 'default_xtream_user', 'default_xtream_pass', 'default_xtream_host2', 'default_xtream_user2', 'default_xtream_pass2', 'default_xtream_host3', 'default_xtream_user3', 'default_xtream_pass3', 'admin_user', 'notify_email'] as $k): ?>
                    <input type="hidden" name="<?= h($k) ?>" value="<?= h((string)($settings[$k] ?? '')) ?>">
                <?php endforeach; ?>
                <div class="grid">
                    <div class="field">
                        <label for="s_p1">Neues Admin-Passwort</label>
                        <input type="password" id="s_p1" name="new_password" autocomplete="new-password" autofocus>
                    </div>
                    <div class="field">
                        <label for="s_p2">Passwort wiederholen</label>
                        <input type="password" id="s_p2" name="new_password2" autocomplete="new-password">
                    </div>
                </div>
                <div class="row-actions"><button type="submit">Passwort speichern</button></div>
            </form>
        </div>
    <?php else: ?>

    <div class="statrow">
        <div class="stat"><b><?= count($devices) ?></b><span>Geräte</span></div>
        <div class="stat"><b style="color:#6ee7b7"><?= $countActive ?></b><span>Aktiv</span></div>
        <div class="stat"><b style="color:#fcd34d"><?= $countPending ?></b><span>Wartet auf Freigabe</span></div>
        <div class="stat"><b style="color:#fca5a5"><?= $countBlocked ?></b><span>Gesperrt</span></div>
    </div>

    <div class="card">
        <h2>Server-Adresse für die App</h2>
        <p class="desc">Diese Adresse im Aktivierungs-Bildschirm der App eingeben: <code><?= h($installUrl) ?></code></p>
        <p class="desc">Schnell-Einrichtung per Link (z. B. per Messenger an das Gerät senden): <code><?= h($setupLink) ?></code></p>
        <p class="desc" style="margin-bottom:0">Die App zeigt dann ihre MAC-Adresse und das Geräte-Passwort. Das Gerät erscheint hier als „Wartet auf Freigabe“. Nach der Freigabe verbindet sich die App automatisch.
        <?php if ($hasApk): ?> · <a href="../download/novatv.apk">APK herunterladen</a><?php endif; ?></p>
    </div>

    <div class="card">
        <h2>Geräte</h2>
        <p class="desc">Neue Geräte erscheinen automatisch, sobald die App mit dem Server verbunden war. Zum Freigeben Xtream-Zugangsdaten hinterlegen und „Freigeben“ drücken.</p>
        <div class="tablewrap">
        <table>
            <thead><tr><th>Status</th><th>MAC-Adresse / Name</th><th>Passwort</th><th>IPTV-Zugang</th><th>Läuft ab</th><th>Zuletzt gesehen</th><th>Aktionen</th></tr></thead>
            <tbody>
            <?php if (!$devices): ?>
                <tr><td colspan="7" class="muted">Noch keine Geräte registriert.</td></tr>
            <?php endif; ?>
            <?php foreach ($devices as $mac => $d):
                $st = (string)($d['status'] ?? 'pending');
                $exp = trim((string)($d['expires'] ?? ''));
                $isExpired = ($st === 'active' && $exp !== '' && $exp < date('Y-m-d'));
                $badgeClass = $isExpired ? 'b-expired' : ('b-' . $st);
                $badgeText = $isExpired ? 'Abgelaufen' : ($st === 'active' ? 'Aktiv' : ($st === 'pending' ? 'Wartet' : 'Gesperrt'));
                $hasPin = trim((string)($d['pin'] ?? '')) !== '';
                $hasBackup = trim((string)($d['xtream_host2'] ?? '')) !== '';
                $hasBackup3 = trim((string)($d['xtream_host3'] ?? '')) !== '';
                $providers = xtream_providers($d);
                $providerCount = count($providers);
                $activeProv = 0;
                foreach ($providers as $p) {
                    if ((int)$p['idx'] === xtream_active_index($d)) $activeProv = (int)$p['idx'];
                }
                ?>
                <tr>
                    <td><span class="badge <?= h($badgeClass) ?>"><?= h($badgeText) ?></span></td>
                    <td>
                        <div class="mono"><?= h($mac) ?></div>
                        <div class="muted small"><?= h(($d['name'] ?? '') !== '' ? $d['name'] : '—') ?><?= !empty($d['model']) ? ' · ' . h($d['model']) : '' ?><?= !empty($d['app_version']) ? ' · v' . h($d['app_version']) : '' ?></div>
                        <?php if ($hasPin || $hasBackup || $hasBackup3 || $activeProv > 0): ?>
                            <div class="badges">
                                <?php if ($hasPin): ?><span class="badge b-pin">PIN</span><?php endif; ?>
                                <?php if ($hasBackup): ?><span class="badge b-active">Ersatz<?= $hasBackup3 ? ' 1+2' : '' ?></span><?php endif; ?>
                                <?php if ($activeProv === 1): ?><span class="badge b-expired">Server 2 aktiv</span><?php endif; ?>
                                <?php if ($activeProv === 2): ?><span class="badge b-expired">Server 3 aktiv</span><?php endif; ?>
                            </div>
                        <?php endif; ?>
                    </td>
                    <td class="mono"><?= h((string)($d['password'] ?? '')) ?></td>
                    <td class="small">
                        <?php if (trim((string)($d['xtream_host'] ?? '')) !== ''): ?>
                            <div class="mono"><?= h((string)$d['xtream_host']) ?></div>
                            <div class="muted">Benutzer: <?= h((string)($d['xtream_user'] ?? '—')) ?><?= $providerCount > 1 ? ' · ' . $providerCount . ' Server' : '' ?></div>
                        <?php else: ?><span class="muted">—</span><?php endif; ?>
                    </td>
                    <td class="small"><?= $exp !== '' ? h(date('d.m.Y', strtotime($exp))) : '<span class="muted">unbegrenzt</span>' ?></td>
                    <td class="small muted">
                        <?= !empty($d['last_seen']) ? h(date('d.m.Y H:i', (int)$d['last_seen'])) : '—' ?><br>
                        <?= h((string)($d['last_ip'] ?? '')) ?>
                    </td>
                    <td>
                        <div class="actions">
                            <a class="btn btn-ghost btn-sm" href="index.php?edit=<?= h(rawurlencode((string)$mac)) ?>#edit">Bearbeiten</a>
                            <?php if ($st !== 'active'): ?>
                                <form method="post" action="index.php">
                                    <?= csrf_field() ?><input type="hidden" name="action" value="approve_device"><input type="hidden" name="mac" value="<?= h((string)$mac) ?>">
                                    <button class="btn-sm" type="submit">Freigeben</button>
                                </form>
                            <?php else: ?>
                                <form method="post" action="index.php" onsubmit="return confirm('Gerät wirklich sperren?')">
                                    <?= csrf_field() ?><input type="hidden" name="action" value="block_device"><input type="hidden" name="mac" value="<?= h((string)$mac) ?>">
                                    <button class="btn-danger btn-sm" type="submit">Sperren</button>
                                </form>
                            <?php endif; ?>
                            <form method="post" action="index.php" onsubmit="return confirm('Gerät endgültig löschen?')">
                                <?= csrf_field() ?><input type="hidden" name="action" value="delete_device"><input type="hidden" name="mac" value="<?= h((string)$mac) ?>">
                                <button class="btn-danger btn-sm" type="submit">Löschen</button>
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
        $editProviders = xtream_providers($editDev);
        $editActiveProv = 0;
        foreach ($editProviders as $p) {
            if ((int)$p['idx'] === xtream_active_index($editDev)) $editActiveProv = (int)$p['idx'];
        }
        $hiddenCats = is_array($editDev['hidden_cats'] ?? null) ? $editDev['hidden_cats'] : [];
        $hiddenCatsText = implode(', ', $hiddenCats);
        ?>
    <div class="card" id="edit">
        <h2>Gerät bearbeiten</h2>
        <p class="desc">MAC-Adresse: <span class="mono"><?= h($editMac) ?></span> · Passwort: <span class="mono"><?= h((string)($editDev['password'] ?? '')) ?></span></p>
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="save_device">
            <input type="hidden" name="mac" value="<?= h($editMac) ?>">
            <div class="grid">
                <div class="field">
                    <label for="f_name">Name / Person</label>
                    <input type="text" id="f_name" name="name" value="<?= h((string)($editDev['name'] ?? '')) ?>" placeholder="z. B. Wohnzimmer Papa">
                </div>
                <div class="field">
                    <label for="f_status">Status</label>
                    <select id="f_status" name="status">
                        <option value="active" <?= $st === 'active' ? 'selected' : '' ?>>Aktiv (freigegeben)</option>
                        <option value="pending" <?= $st === 'pending' ? 'selected' : '' ?>>Wartet auf Freigabe</option>
                        <option value="blocked" <?= $st === 'blocked' ? 'selected' : '' ?>>Gesperrt</option>
                    </select>
                </div>
                <div class="field">
                    <label for="f_host">Xtream Host (mit http:// oder https://)</label>
                    <input type="text" id="f_host" name="xtream_host" value="<?= h((string)($editDev['xtream_host'] ?? '')) ?>" placeholder="http://iptv-anbieter.de:8080">
                </div>
                <div class="field">
                    <label for="f_user">Xtream Benutzername</label>
                    <input type="text" id="f_user" name="xtream_user" value="<?= h((string)($editDev['xtream_user'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="f_pass">Xtream Passwort</label>
                    <input type="text" id="f_pass" name="xtream_pass" value="<?= h((string)($editDev['xtream_pass'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="f_exp">Gültig bis (leer = unbegrenzt)</label>
                    <input type="date" id="f_exp" name="expires" value="<?= h(trim((string)($editDev['expires'] ?? ''))) ?>">
                </div>
            </div>

            <div class="subhead">Ersatz-Zugänge (optional, gleicher Anbieter)</div>
            <p class="desc">Die App nutzt immer nur einen Server. Fällt er aus, wechselt sie automatisch zum nächsten Ersatz-Server. Der aktive Server bleibt gespeichert; ein Wechsel zurück ist hier oder in der App unter „Server wechseln“ möglich. Server 3 braucht Server 2; leere Felder = nicht genutzt.</p>
            <div class="grid">
                <div class="field">
                    <label for="f_active">Aktiver Server</label>
                    <select id="f_active" name="active_provider">
                        <option value="0" <?= $editActiveProv === 0 ? 'selected' : '' ?>>Server 1 (Standard)</option>
                        <option value="1" <?= $editActiveProv === 1 ? 'selected' : '' ?>>Server 2</option>
                        <option value="2" <?= $editActiveProv === 2 ? 'selected' : '' ?>>Server 3</option>
                    </select>
                </div>
            </div>
            <div class="subhead" style="margin-top:14px">Server 2</div>
            <div class="grid">
                <div class="field">
                    <label for="f_host2">Server 2 – Host</label>
                    <input type="text" id="f_host2" name="xtream_host2" value="<?= h((string)($editDev['xtream_host2'] ?? '')) ?>" placeholder="http://server2-anbieter.de:8080">
                </div>
                <div class="field">
                    <label for="f_user2">Server 2 – Benutzername</label>
                    <input type="text" id="f_user2" name="xtream_user2" value="<?= h((string)($editDev['xtream_user2'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="f_pass2">Server 2 – Passwort</label>
                    <input type="text" id="f_pass2" name="xtream_pass2" value="<?= h((string)($editDev['xtream_pass2'] ?? '')) ?>" autocomplete="off">
                </div>
            </div>
            <div class="subhead" style="margin-top:14px">Server 3</div>
            <div class="grid">
                <div class="field">
                    <label for="f_host3">Server 3 – Host</label>
                    <input type="text" id="f_host3" name="xtream_host3" value="<?= h((string)($editDev['xtream_host3'] ?? '')) ?>" placeholder="http://server3-anbieter.de:8080">
                </div>
                <div class="field">
                    <label for="f_user3">Server 3 – Benutzername</label>
                    <input type="text" id="f_user3" name="xtream_user3" value="<?= h((string)($editDev['xtream_user3'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="f_pass3">Server 3 – Passwort</label>
                    <input type="text" id="f_pass3" name="xtream_pass3" value="<?= h((string)($editDev['xtream_pass3'] ?? '')) ?>" autocomplete="off">
                </div>
            </div>

            <hr class="sep">
            <div class="subhead">Kindersicherung</div>
            <p class="desc">PIN (4–6 Ziffern) schützt in der App die Bereiche Filme und Serien. Ausgeblendete Kategorien erscheinen auf diesem Gerät gar nicht. Leer lassen = aus.</p>
            <?php if ($showCats && $catError === ''): ?><input type="hidden" name="cats_form" value="1"><?php endif; ?>
            <div class="grid">
                <div class="field">
                    <label for="f_pin">PIN (4–6 Ziffern, leer = aus)</label>
                    <input type="text" id="f_pin" name="pin" value="<?= h((string)($editDev['pin'] ?? '')) ?>" inputmode="numeric" pattern="\d{4,6}" placeholder="z. B. 1234" autocomplete="off">
                </div>
            </div>
            <?php if (!$showCats): ?>
                <p class="desc" style="margin-top:12px">Ausgeblendete Kategorien: <?= $hiddenCatsText !== '' ? '<span class="mono small">' . h($hiddenCatsText) . '</span>' : 'keine' ?></p>
                <a class="btn btn-ghost btn-sm" href="index.php?edit=<?= h(rawurlencode($editMac)) ?>&amp;cats=1#edit">Kategorien laden und auswählen</a>
            <?php else: ?>
                <?php if ($catError !== ''): ?>
                    <div class="flash err" style="margin: 12px 0 0"><?= h($catError) ?></div>
                    <p class="small" style="margin-top:10px"><a href="index.php?edit=<?= h(rawurlencode($editMac)) ?>#edit">Zurück ohne Kategorien-Liste</a></p>
                <?php else: ?>
                    <?php foreach (['live' => 'Live', 'vod' => 'Filme', 'series' => 'Serien'] as $k => $grpLabel): if (empty($catGroups[$k])) continue; ?>
                        <label style="margin-top:12px" class="subhead"><?= h($grpLabel) ?></label>
                        <div class="catgrid">
                            <?php foreach ($catGroups[$k] as $c): $val = $k . ':' . $c['id']; ?>
                                <label class="check"><input type="checkbox" name="hide[]" value="<?= h($val) ?>" <?= in_array($val, $hiddenCats, true) ? 'checked' : '' ?>> <span><?= h($c['name']) ?> <span class="muted small">(<?= h($c['id']) ?>)</span></span></label>
                            <?php endforeach; ?>
                        </div>
                    <?php endforeach; ?>
                    <p class="small" style="margin-top:12px"><a href="index.php?edit=<?= h(rawurlencode($editMac)) ?>#edit">Kategorien-Liste ausblenden</a> (nichts ausgewählt = keine Kategorie ausgeblendet)</p>
                <?php endif; ?>
            <?php endif; ?>

            <hr class="sep">
            <label class="check"><input type="checkbox" name="rotate_token" value="1"> Sitzung neu erzeugen (Tokenerneuerung, bestehende App-Sitzung wird abgemeldet)</label>
            <div class="row-actions">
                <button type="submit">Speichern</button>
                <a class="btn btn-ghost" href="index.php">Abbrechen</a>
            </div>
        </form>
    </div>
    <?php endif; ?>

    <div class="card" id="settings">
        <h2>Einstellungen</h2>
        <p class="desc">Standard-Xtream-Zugang: wird beim Freigeben neuer Geräte übernommen, die noch keine eigenen Zugangsdaten haben. Jedes Gerät kann danach eigene Zugangsdaten bekommen. Optional lassen sich bis zu drei Server desselben Anbieters hinterlegen.</p>
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="save_settings">
            <div class="grid">
                <div class="field">
                    <label for="s_app">Anzeigename (Download-Seite)</label>
                    <input type="text" id="s_app" name="app_name" value="<?= h((string)$settings['app_name']) ?>">
                </div>
                <div class="field">
                    <label for="s_welcome">Willkommenstext</label>
                    <input type="text" id="s_welcome" name="welcome_message" value="<?= h((string)$settings['welcome_message']) ?>">
                </div>
                <div class="field">
                    <label for="s_dh">Standard Xtream Host</label>
                    <input type="text" id="s_dh" name="default_xtream_host" value="<?= h((string)$settings['default_xtream_host']) ?>" placeholder="http://iptv-anbieter.de:8080">
                </div>
                <div class="field">
                    <label for="s_du">Standard Xtream Benutzer</label>
                    <input type="text" id="s_du" name="default_xtream_user" value="<?= h((string)$settings['default_xtream_user']) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_dp">Standard Xtream Passwort</label>
                    <input type="text" id="s_dp" name="default_xtream_pass" value="<?= h((string)$settings['default_xtream_pass']) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_dh2">Standard Server 2 – Host (optional)</label>
                    <input type="text" id="s_dh2" name="default_xtream_host2" value="<?= h((string)($settings['default_xtream_host2'] ?? '')) ?>" placeholder="http://server2-anbieter.de:8080">
                </div>
                <div class="field">
                    <label for="s_du2">Standard Server 2 – Benutzer</label>
                    <input type="text" id="s_du2" name="default_xtream_user2" value="<?= h((string)($settings['default_xtream_user2'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_dp2">Standard Server 2 – Passwort</label>
                    <input type="text" id="s_dp2" name="default_xtream_pass2" value="<?= h((string)($settings['default_xtream_pass2'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_dh3">Standard Server 3 – Host (optional)</label>
                    <input type="text" id="s_dh3" name="default_xtream_host3" value="<?= h((string)($settings['default_xtream_host3'] ?? '')) ?>" placeholder="http://server3-anbieter.de:8080">
                </div>
                <div class="field">
                    <label for="s_du3">Standard Server 3 – Benutzer</label>
                    <input type="text" id="s_du3" name="default_xtream_user3" value="<?= h((string)($settings['default_xtream_user3'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_dp3">Standard Server 3 – Passwort</label>
                    <input type="text" id="s_dp3" name="default_xtream_pass3" value="<?= h((string)($settings['default_xtream_pass3'] ?? '')) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_mail">E-Mail für Benachrichtigungen (leer = aus)</label>
                    <input type="text" id="s_mail" name="notify_email" value="<?= h((string)($settings['notify_email'] ?? '')) ?>" placeholder="name@example.de" inputmode="email" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_au">Admin-Benutzername</label>
                    <input type="text" id="s_au" name="admin_user" value="<?= h((string)$settings['admin_user']) ?>" autocomplete="off">
                </div>
                <div class="field">
                    <label for="s_p1">Neues Admin-Passwort (leer = unverändert)</label>
                    <input type="password" id="s_p1" name="new_password" autocomplete="new-password">
                </div>
                <div class="field">
                    <label for="s_p2">Neues Admin-Passwort wiederholen</label>
                    <input type="password" id="s_p2" name="new_password2" autocomplete="new-password">
                </div>
            </div>
            <p class="desc" style="margin-top:12px">Bei gesetzter E-Mail-Adresse wird bei jedem neuen Gerät eine Benachrichtigung „Neues Gerät wartet auf Freigabe“ verschickt (funktioniert nur, wenn der Webspace E-Mails versenden darf).</p>
            <div class="row-actions"><button type="submit">Einstellungen speichern</button></div>
        </form>
    </div>

    <div class="card" id="test">
        <h2>Xtream-Verbindung testen</h2>
        <p class="desc">Prüft Host, Benutzername und Passwort direkt gegen <code>player_api.php</code> des IPTV-Anbieters.</p>
        <form method="post" action="index.php">
            <?= csrf_field() ?>
            <input type="hidden" name="action" value="test_xtream">
            <div class="grid">
                <div class="field"><label for="t_h">Host</label><input type="text" id="t_h" name="test_host" value="<?= h((string)($editDev['xtream_host'] ?? $settings['default_xtream_host'])) ?>" placeholder="http://iptv-anbieter.de:8080"></div>
                <div class="field"><label for="t_u">Benutzer</label><input type="text" id="t_u" name="test_user" value="<?= h((string)($editDev['xtream_user'] ?? $settings['default_xtream_user'])) ?>" autocomplete="off"></div>
                <div class="field"><label for="t_p">Passwort</label><input type="text" id="t_p" name="test_pass" value="" autocomplete="off" placeholder="Passwort eingeben"></div>
            </div>
            <div class="row-actions"><button class="btn-ghost" type="submit">Verbindung testen</button></div>
        </form>
    </div>

    <div class="card" id="log">
        <h2>Aktivitätsprotokoll &amp; Backup</h2>
        <p class="desc">Die letzten Ereignisse auf dem Server. Das Backup enthält alle Geräte, Einstellungen und Zugangsdaten – bitte sicher aufbewahren.</p>
        <form method="post" action="index.php" style="margin: 0 0 14px">
            <?= csrf_field() ?><input type="hidden" name="action" value="backup">
            <button class="btn-ghost" type="submit">Backup herunterladen</button>
        </form>
        <div class="tablewrap">
        <table>
            <thead><tr><th>Zeit</th><th>Typ</th><th>Ereignis</th></tr></thead>
            <tbody>
            <?php
            $logEntries = [];
            foreach ($db['log'] as $e) {
                if (is_array($e)) $logEntries[] = $e;
                if (count($logEntries) >= 40) break;
            }
            ?>
            <?php if (!$logEntries): ?><tr><td colspan="3" class="muted">Noch keine Einträge.</td></tr><?php endif; ?>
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
        NovaTV {<?= h((string)$settings['app_name']) ?>} · Server-Adresse: <span class="mono"><?= h($appUrl) ?></span><br>
        Einrichtungs-Link: <span class="mono"><?= h($setupLink) ?></span><br>
        Speicherort der Daten: <span class="mono">data/db.json</span> und <span class="mono">data/epg/</span> (durch .htaccess geschützt; auf Nginx bitte selbst sperren).
    </div>
</div>
</body>
</html>
