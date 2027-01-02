<?php
declare(strict_types=1);

/**
 * Public app endpoint:
 *   POST app.php  action=config
 *   POST app.php  action=activate&mac=..&password=..&app_version=..&model=..
 *   POST app.php  action=ping&token=..
 *
 * Activate and ping include the device's parental-lock settings:
 *   "pin": "<digits or empty>", "hidden_cats": ["live:3","vod:12","series:21"]
 */

require __DIR__ . '/config.php';
require __DIR__ . '/inc.php';

$action = (string)($_POST['action'] ?? $_GET['action'] ?? '');

if ($action === 'config') {
    $db = db_read();
    $s = $db['settings'];
    json_out([
        'ok' => true,
        'app_name' => (string)$s['app_name'],
        'welcome_message' => (string)$s['welcome_message'],
        'server_time' => time(),
    ]);
}

if ($action === 'activate') {
    $ip = client_ip();
    if (!rate_limit_check('activate', $ip, 10, 600)) {
        json_error('rate_limited', T('Zu viele Fehlversuche. Bitte später erneut versuchen.', 'Too many failed attempts. Please try again later.'), 429);
    }

    $mac = strtoupper(trim((string)($_POST['mac'] ?? '')));
    $password = strtoupper(trim((string)($_POST['password'] ?? '')));
    if (!preg_match('/^([0-9A-F]{2}:){5}[0-9A-F]{2}$/', $mac)) {
        json_error('bad_mac', T('Ungültige MAC-Adresse.', 'Invalid MAC address.'), 400);
    }
    if (!hash_equals(device_password($mac), $password)) {
        $cnt = rate_limit_fail('activate', $ip, 10, 600);
        if ($cnt === 10) {
            log_event('rate_limit', 'Geräte-Aktivierung für 10 Minuten gesperrt (zu viele Fehlversuche, ' . $ip . ')');
        }
        json_error('password_mismatch', T('Das Geräte-Passwort passt nicht zu diesem Server.', 'The device password does not match this server.'), 403);
    }
    rate_limit_reset('activate', $ip);

    $version = str_limit(trim((string)($_POST['app_version'] ?? '')), 20);
    $model = str_limit(trim((string)($_POST['model'] ?? '')), 80);
    $result = null;
    $isNew = false;
    $notifyEmail = '';

    try {
        db_mutate(function (array &$db) use ($mac, $password, $version, $model, &$result, &$isNew, &$notifyEmail): void {
            $now = time();
            if (!isset($db['devices'][$mac]) || !is_array($db['devices'][$mac])) {
                $db['devices'][$mac] = ['mac' => $mac, 'created' => $now] + device_defaults();
                $isNew = true;
                log_add($db, 'register', 'Neues Gerät registriert: ' . $mac . ($model !== '' ? ' (' . $model . ')' : '') . ' von ' . client_ip());
            }
            $d = &$db['devices'][$mac];
            $d['password'] = $password;
            $d['last_seen'] = $now;
            $d['last_ip'] = client_ip();
            if ($version !== '') $d['app_version'] = $version;
            if ($model !== '') $d['model'] = $model;
            if (($d['status'] ?? '') === 'active' && ($d['token'] ?? '') === '') $d['token'] = new_token();
            $result = device_answer($d, true);
            $notifyEmail = trim((string)($db['settings']['notify_email'] ?? ''));
        });
    } catch (Throwable $e) {
        json_error('server_error', Tf('Serverfehler: %s', 'Server error: %s', $e->getMessage()), 500);
    }

    if ($isNew && $notifyEmail !== '' && filter_var($notifyEmail, FILTER_VALIDATE_EMAIL)) {
        $sent = false;
        try {
            $hostOnly = (string)preg_replace('/:\d+$/', '', request_host());
            $hostOnly = (string)preg_replace('/[^A-Za-z0-9.-]/', '', $hostOnly);
            if ($hostOnly === '') $hostOnly = 'localhost';
            $subject = 'NovaTV: Neues Gerät wartet auf Freigabe';
            $text = "Ein neues Gerät möchte NovaTV nutzen.\n\n"
                . "MAC-Adresse: " . $mac . "\n"
                . "Gerät: " . ($model !== '' ? $model : 'unbekannt') . "\n"
                . "IP: " . client_ip() . "\n"
                . "Zeit: " . date('d.m.Y H:i') . "\n\n"
                . "Bitte im Admin-Panel freigeben.\n";
            $headers = "From: NovaTV <no-reply@" . $hostOnly . ">\r\n"
                . "Content-Type: text/plain; charset=UTF-8\r\n";
            $sent = @mail($notifyEmail, $subject, $text, $headers);
        } catch (Throwable $e) {
            $sent = false;
        }
        log_event($sent ? 'mail_sent' : 'mail_failed', 'Benachrichtigung an ' . $notifyEmail . ' ' . ($sent ? 'gesendet' : 'fehlgeschlagen') . ' (Gerät ' . $mac . ')');
    }

    json_out($result);
}

if ($action === 'ping') {
    $token = trim((string)($_POST['token'] ?? ''));
    if ($token === '') json_error('unauthorized', T('Keine Sitzung vorhanden.', 'No session.'), 401);
    $db = db_read();
    $dev = find_device_by_token($db, $token);
    if (!$dev) json_error('unauthorized', T('Die Sitzung ist ungültig. Bitte das Gerät neu freigeben.', 'The session is invalid. Please approve the device again.'), 401);

    $answer = device_answer($dev, false);
    if ($answer['status'] === 'active') {
        $mac = (string)$dev['mac'];
        try {
            db_mutate(function (array &$db) use ($mac, $token): void {
                if (isset($db['devices'][$mac]) && hash_equals((string)($db['devices'][$mac]['token'] ?? ''), $token)) {
                    $db['devices'][$mac]['last_seen'] = time();
                    $db['devices'][$mac]['last_ip'] = client_ip();
                }
            });
        } catch (Throwable $e) {
            // Non-fatal: the device is valid even if the timestamp could not be written.
        }
    }
    json_out($answer);
}

json_error('unknown_action', T('Unbekannte Aktion.', 'Unknown action.'), 400);
