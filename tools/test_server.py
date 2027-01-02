#!/usr/bin/env python3
"""Mock Xtream Codes panel + end-to-end test of the NovaTV maintenance server.

Usage: python3 tools/test_server.py   (expects a PHP CLI binary in $NOVATV_PHP or /tmp/tools/php/php)
"""
import base64
import hashlib
import http.cookiejar
import json
import os
import re
import shutil
import subprocess
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PHP = os.environ.get("NOVATV_PHP", "/tmp/tools/php/php")
ROOT = "/tmp/testsrv/htdocs"
MOCK_PORT = 8099
PHP_PORT = 8088
BASE = f"http://127.0.0.1:{PHP_PORT}"
MOCK = f"http://127.0.0.1:{MOCK_PORT}"
DEAD = "http://127.0.0.1:9"

# Set in main(): start of the current hour (used for deterministic EPG times).
EPG_BASE = 0
# Accounts of the mock provider: one provider, three servers with different logins.
ACCOUNTS = {"testuser": "testpass", "testuser2": "testpass2", "testuser3": "testpass3"}
# Request counters of the mock provider.
HITS = {"xmltv": 0, "simple": 0, "streams": 0}
# Player-API calls per user name (to see which server account was used).
USER_HITS = {}
# Set to True to make the mock XMLTV download fail (tests stale cache + backoff).
XMLTV_BROKEN = False

LIVE = [
    {"num": 1, "name": "Tagesschau 24", "stream_id": 101, "stream_icon": f"{MOCK}/logo1.png", "epg_channel_id": "c1",
     "category_id": "1", "tv_archive": 1, "tv_archive_duration": 7},
    {"num": 2, "name": "Sport Eins", "stream_id": 102, "stream_icon": "", "epg_channel_id": "c2",
     "category_id": "2", "tv_archive": 0, "tv_archive_duration": 0},
]
VOD = [
    {"num": 1, "name": "Testfilm", "stream_id": 501, "stream_icon": "", "rating": "7.5", "container_extension": "mkv", "category_id": "10"},
]
SERIES = [
    {"num": 1, "name": "Testserie", "series_id": 701, "cover": "", "rating": "8.1", "releaseDate": "2021-05-01", "category_id": "20"},
]
EPISODES = {
    "episodes": {
        "1": [{"id": "9001", "episode_num": 1, "title": "Pilot", "container_extension": "mp4", "season": 1}],
        "2": [{"id": "9002", "episode_num": 1, "title": "Zweite Staffel", "container_extension": "mp4", "season": 2}],
    },
    "seasons": [{"season_number": 1}, {"season_number": 2}],
}


def xmltv_body():
    b = EPG_BASE

    def x(ts):
        return time.strftime("%Y%m%d%H%M%S", time.gmtime(ts)) + " +0000"

    parts = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<tv generator-info-name="mock">',
        '<channel id="c1"><display-name lang="de">Tagesschau 24</display-name></channel>',
        f'<programme start="{x(b - 3600)}" stop="{x(b)}" channel="c1">'
        '<title lang="de">Fr\u00fchere Sendung</title><desc lang="de">Schon vorbei.</desc><category lang="de">Doku</category></programme>',
        f'<programme start="{x(b)}" stop="{x(b + 3600)}" channel="c1">'
        '<title lang="de">Nachrichten &amp; Wetter</title><desc lang="de">Aktuelle Nachrichten.</desc><category lang="de">Nachrichten</category></programme>',
        f'<programme start="{x(b + 3600)}" stop="{x(b + 7200)}" channel="c1">'
        '<title lang="de">Sportschau</title><desc lang="de">Sport am Abend.</desc></programme>',
        '</tv>',
    ]
    return "\n".join(parts)


class MockHandler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def send_body(self, code, body, ctype="application/json"):
        if isinstance(body, str):
            body = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        if u.path == "/xmltv.php":
            xuser, xpass = q.get("username", [""])[0], q.get("password", [""])[0]
            if ACCOUNTS.get(xuser) != xpass:
                self.send_body(403, "forbidden", "text/plain")
                return
            HITS["xmltv"] += 1
            if XMLTV_BROKEN:
                self.send_body(500, "broken", "text/plain")
                return
            self.send_body(200, xmltv_body(), "application/xml; charset=utf-8")
            return
        if u.path.startswith("/timeshift/"):
            self.send_body(200, "ts-data", "video/mp2t")
            return
        if u.path == "/player_api.php":
            action = q.get("action", [""])[0]
            puser, ppass = q.get("username", [""])[0], q.get("password", [""])[0]
            USER_HITS[puser] = USER_HITS.get(puser, 0) + 1
            if action == "":
                data = {"user_info": {"username": puser, "password": ppass,
                                      "auth": 1 if ACCOUNTS.get(puser) == ppass else 0,
                                      "status": "Active", "exp_date": "1893456000", "max_connections": "2", "active_cons": "1"},
                        "server_info": {"url": "127.0.0.1", "port": str(MOCK_PORT)}}
            elif action == "get_live_categories":
                data = [{"category_id": "1", "category_name": "Nachrichten"}, {"category_id": "2", "category_name": "Sport"}]
            elif action == "get_live_streams":
                cid = q.get("category_id", [""])[0]
                if not cid:
                    HITS["streams"] += 1
                data = [s for s in LIVE if s["category_id"] == cid] if cid else LIVE
            elif action == "get_vod_categories":
                data = [{"category_id": "10", "category_name": "Action"}]
            elif action == "get_vod_streams":
                data = VOD
            elif action == "get_series_categories":
                data = [{"category_id": "20", "category_name": "Drama"}]
            elif action == "get_series":
                data = SERIES
            elif action == "get_series_info":
                data = EPISODES
            elif action == "get_short_epg":
                title = base64.b64encode("Nachtmagazin".encode()).decode()
                data = {"epg_listings": [{"title": title, "start": "2026-01-01 20:00:00", "end": "2026-01-01 21:00:00"}]}
            elif action == "get_simple_data_table":
                HITS["simple"] += 1
                sid = q.get("stream_id", [""])[0]
                listings = []
                if sid == "102":
                    t = base64.b64encode("Ersatz-Programm".encode()).decode()
                    d = base64.b64encode("Vom Ersatz-EPG.".encode()).decode()
                    listings = [{"title": t, "description": d,
                                 "start_timestamp": str(EPG_BASE - 1800), "stop_timestamp": str(EPG_BASE + 1800),
                                 "start": "2026-01-01 00:00:00", "end": "2026-01-01 00:30:00"}]
                data = {"epg_listings": listings}
            else:
                data = {"error": "unknown action"}
            self.send_body(200, json.dumps(data))
        else:
            self.send_body(404, "not found", "text/plain")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def make_client():
    cj = http.cookiejar.CookieJar()
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj), NoRedirect())


def call(opener, path, data=None, headers=None):
    url = BASE + path
    body = None
    hdrs = dict(headers or {})
    if data is not None:
        body = urllib.parse.urlencode(data, doseq=True).encode()
        hdrs["Content-Type"] = "application/x-www-form-urlencoded"
    req = urllib.request.Request(url, data=body, headers=hdrs)
    try:
        r = opener.open(req, timeout=30)
        return r.status, dict(r.headers), r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read().decode("utf-8", "replace")


def jcall(opener, path, data=None, headers=None):
    status, headers, text = call(opener, path, data, headers)
    try:
        return status, json.loads(text)
    except Exception:
        raise AssertionError(f"Non-JSON response for {path}: HTTP {status}: {text[:300]}")


def check(cond, msg):
    if not cond:
        raise AssertionError("FAIL: " + msg)
    print("  ok -", msg)


def wait_port(port):
    import socket
    for _ in range(80):
        try:
            s = socket.create_connection(("127.0.0.1", port), timeout=0.3)
            s.close()
            return
        except OSError:
            time.sleep(0.1)
    raise RuntimeError(f"port {port} did not open")


def header(headers, name):
    for k, v in headers.items():
        if k.lower() == name.lower():
            return v
    return ""


def php_eval(code, stdin="", env_extra=None):
    env = dict(os.environ)
    env["NV_ROOT"] = ROOT
    if env_extra:
        env.update(env_extra)
    p = subprocess.run([PHP, "-r", code], input=stdin.encode("utf-8"), capture_output=True, env=env)
    if p.returncode != 0:
        raise AssertionError("php failed: " + p.stderr.decode("utf-8", "replace")[:500])
    return p.stdout.decode("utf-8")


def main():
    global EPG_BASE, XMLTV_BROKEN
    EPG_BASE = (int(time.time()) // 3600) * 3600

    if os.path.isdir(ROOT):
        shutil.rmtree(ROOT)
    os.makedirs(os.path.dirname(ROOT), exist_ok=True)
    shutil.copytree(os.path.join(REPO, "server"), ROOT)
    for stale in ("data/db.json", "data/ratelimit.json"):
        p = os.path.join(ROOT, stale)
        if os.path.exists(p):
            os.remove(p)
    shutil.rmtree(os.path.join(ROOT, "data", "epg"), ignore_errors=True)

    def data_path(*parts):
        return os.path.join(ROOT, "data", *parts)

    def epg_pdir(host, user="testuser"):
        """EPG cache folder of one provider account (must match epg_provider_key in epg_lib.php)."""
        return data_path("epg", hashlib.md5(f"{host.rstrip('/')}|{user}".encode()).hexdigest()[:12])

    def get_db():
        with open(data_path("db.json"), encoding="utf-8") as f:
            return json.load(f)

    def get_log():
        return get_db().get("log", [])

    def log_types():
        return [e.get("type") for e in get_log() if isinstance(e, dict)]

    def log_texts(etype):
        return [e.get("text", "") for e in get_log() if isinstance(e, dict) and e.get("type") == etype]

    def device_password(mac_addr):
        code = 'require getenv("NV_ROOT")."/config.php"; require getenv("NV_ROOT")."/inc.php"; echo device_password(getenv("NV_MAC"));'
        return php_eval(code, env_extra={"NV_MAC": mac_addr}).strip()

    def save_settings(a, csrf, over=None):
        d = {"action": "save_settings", "csrf": csrf, "app_name": "NovaTV", "welcome_message": "Hallo Familie",
             "admin_user": "admin", "notify_email": "", "new_password": "", "new_password2": ""}
        if over:
            d.update(over)
        return call(a, "/admin/index.php", d)

    def save_device(a, csrf, mac, over=None):
        d = {"action": "save_device", "csrf": csrf, "mac": mac, "name": "Wohnzimmer", "status": "active", "expires": ""}
        if over:
            d.update(over)
        return call(a, "/admin/index.php", d)

    def provider_fields(name, servers, active=0):
        d = {"p_name": name, "p_active": str(active)}
        suf = ["", "2", "3"]
        for i in range(3):
            s = servers[i] if i < len(servers) and servers[i] else ("", "", "")
            d["p_host" + suf[i]] = s[0]
            d["p_user" + suf[i]] = s[1]
            d["p_pass" + suf[i]] = s[2]
        return d

    def save_default_provider(a, csrf, idx, name, servers, active=0):
        d = {"action": "save_default_provider", "csrf": csrf, "idx": "" if idx is None else str(idx)}
        d.update(provider_fields(name, servers, active))
        return call(a, "/admin/index.php", d)

    def delete_default_provider(a, csrf, idx):
        return call(a, "/admin/index.php", {"action": "delete_default_provider", "csrf": csrf, "idx": str(idx)})

    def save_device_provider(a, csrf, mac, idx, name, servers, active=0):
        d = {"action": "save_device_provider", "csrf": csrf, "mac": mac, "idx": "" if idx is None else str(idx)}
        d.update(provider_fields(name, servers, active))
        return call(a, "/admin/index.php", d)

    def delete_device_provider(a, csrf, mac, idx):
        return call(a, "/admin/index.php", {"action": "delete_device_provider", "csrf": csrf, "mac": mac, "idx": str(idx)})

    mock = ThreadingHTTPServer(("127.0.0.1", MOCK_PORT), MockHandler)
    threading.Thread(target=mock.serve_forever, daemon=True).start()

    php = subprocess.Popen([PHP, "-d", "error_reporting=E_ALL", "-d", "display_errors=1", "-d", "log_errors=1",
                            "-S", f"127.0.0.1:{PHP_PORT}", "-t", ROOT], cwd="/tmp/testsrv",
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        wait_port(MOCK_PORT)
        wait_port(PHP_PORT)
        c = make_client()
        mac = "AA:BB:CC:DD:EE:FF"
        pw = "62S7-G8TZ"

        print("[1] config + landing page")
        st, h, text = call(c, "/index.php")
        setup_link = "novatv://setup?server=" + urllib.parse.quote(BASE, safe="")
        check(st == 200 and "NovaTV" in text and "novatv.apk" in text, "landing page renders with APK link")
        check(setup_link in text and "novatv://setup?server=" in text, "landing page shows setup link")
        check("HTTPS" in text, "landing page mentions HTTPS")
        st, r = jcall(c, "/app.php", {"action": "config"})
        check(r.get("ok") is True and r.get("app_name") == "NovaTV", "config action works")

        print("[2] activation with wrong / right password, rate-limit reset after success, Accept-Language")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": "AAAA-AAAA", "app_version": "1.0.0", "model": "Testbox"})
        check(r.get("ok") is False and r.get("error") == "password_mismatch", "wrong password is rejected")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": "AAAA-AAAA"}, headers={"Accept-Language": "en-US,en;q=0.9"})
        check(r.get("error") == "password_mismatch" and r.get("message") == "The device password does not match this server.",
              "Accept-Language en returns an English error message")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": "AAAA-AAAA"}, headers={"Accept-Language": "de-DE"})
        check(r.get("message") == "Das Geräte-Passwort passt nicht zu diesem Server.", "Accept-Language de keeps German messages")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw, "app_version": "1.0.0", "model": "Testbox"})
        check(r.get("ok") is True and r.get("status") == "pending", "valid device registers as pending")
        check(r.get("pin") == "" and r.get("hidden_cats") == [], "pending activation includes empty pin + hidden_cats")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw}, headers={"Accept-Language": "en"})
        check(r.get("message") == "The device is registered and waits for administrator approval.", "pending message in English")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "pending", "second activate stays pending")
        st, r = jcall(c, "/xtream.php?token=nope&action=get_live_categories")
        check(st == 401 and r.get("error") == "unauthorized", "xtream rejects unknown token")
        st, r = jcall(c, "/xtream.php?token=nope&action=get_live_categories", headers={"Accept-Language": "en"})
        check(st == 401 and r.get("message") == "The session is invalid. Please approve the device again.", "xtream error in English")
        st, h, text = call(c, "/stream.php?token=badtoken&kind=live&id=101&ext=ts", headers={"Accept-Language": "en"})
        check(st == 403 and text == "Access denied.", "stream text in English")

        # All app languages, regional variants, quality values and fallbacks (bad MAC does not use the rate limit).
        lang_mac = [
            ("es-MX,es;q=0.9", "Dirección MAC no válida."),
            ("fr-CA,fr;q=0.9", "Adresse MAC non valide."),
            ("it-IT", "Indirizzo MAC non valido."),
            ("pt-BR", "Endereço MAC inválido."),
            ("nl-NL", "Ongeldig MAC-adres."),
            ("pl-PL", "Nieprawidłowy adres MAC."),
            ("ru-RU", "Неверный MAC-адрес."),
            ("el-GR", "Μη έγκυρη διεύθυνση MAC."),
            ("tr-TR", "Geçersiz MAC adresi."),
            ("tr;q=0.2, fr;q=0.9", "Adresse MAC non valide."),
            ("el;q=0, pl;q=0.5", "Nieprawidłowy adres MAC."),
            ("ja-JP,ko;q=0.8", "Invalid MAC address."),
            ("de-AT", "Ungültige MAC-Adresse."),
        ]
        for tag, want in lang_mac:
            st, r = jcall(c, "/app.php", {"action": "activate", "mac": "not-a-mac", "password": "AAAA-AAAA"}, headers={"Accept-Language": tag})
            check(r.get("error") == "bad_mac" and r.get("message") == want, f"Accept-Language {tag} gives the matching message")
        st, r = jcall(c, "/xtream.php?token=nope&action=get_live_categories", headers={"Accept-Language": "ru"})
        check(st == 401 and r.get("message") == "Сессия недействительна. Подтвердите устройство снова.", "xtream error in Russian")
        st, h, text = call(c, "/stream.php?token=badtoken&kind=live&id=101&ext=ts", headers={"Accept-Language": "tr"})
        check(st == 403 and text == "Erişim reddedildi.", "stream text in Turkish")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": "not-a-mac", "password": "AAAA-AAAA"})
        check(r.get("message") == "Ungültige MAC-Adresse.", "no Accept-Language header keeps German")

        for i in range(8):
            st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": "BBBB-BBBB"})
            if r.get("error") != "password_mismatch":
                raise AssertionError(f"FAIL: wrong password #{i + 1} not rejected before success: {r}")
        check(True, "8 wrong passwords are rejected with password_mismatch")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "pending", "success after 8 failures is allowed and resets the counter")
        for _ in range(8):
            st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": "CCCC-CCCC"})
            if r.get("error") != "password_mismatch":
                raise AssertionError(f"FAIL: counter was not reset after success (got {r})")
        check(True, "8 more failures stay below the limit -> counter was reset by the success")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "pending", "valid activation works again (counter reset)")

        print("[3] admin login + forced password change")
        a = make_client()
        st, h, text = call(a, "/admin/index.php")
        check(st == 200 and "Anmelden" in text, "login form renders")
        st, h, text = call(make_client(), "/admin/index.php?lang=en")
        check(st == 200 and 'lang="en"' in text and "Sign in" in text and "Anmelden" not in text,
              "login form renders in English after switching the admin language")
        st, h, text = call(a, "/admin/index.php", {"action": "login", "user": "admin", "pass": "wrong"})
        check(st == 302, "wrong login redirects")
        st, h, text = call(a, "/admin/index.php", {"action": "login", "user": "admin", "pass": "admin"})
        check(st == 302, "default login redirects")
        st, h, page = call(a, "/admin/index.php")
        check(st == 200 and "Bitte zuerst das Admin-Passwort ändern" in page and "Neues Admin-Passwort festlegen" in page,
              "panel is locked until the default password is changed")
        check("Freigeben" not in page and "Gerät bearbeiten" not in page, "device actions are hidden while locked")
        m = re.search(r'name="csrf" value="([0-9a-f]+)"', page)
        check(m is not None, "csrf token present")
        csrf = m.group(1)

        st, h, text = call(a, "/admin/index.php", {"action": "approve_device", "mac": mac, "csrf": csrf})
        check(st == 302, "approve redirects while locked")
        st, h, page = call(a, "/admin/index.php")
        check("Bitte zuerst das Admin-Passwort ändern." in page, "approve is rejected while password is default")
        check(get_db()["devices"][mac]["status"] == "pending", "device is still pending after rejected approve")

        save_settings(a, csrf, {"new_password": "", "new_password2": ""})
        st, h, page = call(a, "/admin/index.php")
        check("Bitte zuerst das Admin-Passwort ändern (mindestens 8 Zeichen)" in page and get_db()["settings"]["admin_hash"] == "",
              "saving settings without a new password is rejected")
        save_settings(a, csrf, {"new_password": "kurz", "new_password2": "kurz"})
        st, h, page = call(a, "/admin/index.php")
        check("mindestens 8 Zeichen" in page and get_db()["settings"]["admin_hash"] == "", "short password is rejected")

        save_settings(a, csrf, {"new_password": "geheim12345", "new_password2": "geheim12345", "welcome_message": "Willkommen bei NovaTV!"})
        st, h, page = call(a, "/admin/index.php")
        check("Geräte" in page and "Abmelden" in page and "Bitte zuerst das Admin-Passwort ändern" not in page,
              "panel is unlocked after the password change")
        check("Standard-Anbieter" in page and "Noch keine Standard-Anbieter" in page, "admin page shows empty default providers section")
        st, h, page_en = call(a, "/admin/index.php?lang=en")
        check(st == 200 and 'lang="en"' in page_en and "Devices" in page_en and "Sign out" in page_en and "Abmelden" not in page_en,
              "admin panel switches to English")
        check("Settings" in page_en and "Test Xtream connection" in page_en and "Download backup" in page_en
              and "Default providers" in page_en and "Waiting for approval" in page_en, "admin panel English sections render")
        st, h, page_de = call(a, "/admin/index.php?lang=de")
        check(st == 200 and 'lang="de"' in page_de and "Geräte" in page_de and "Abmelden" in page_de and "Devices" not in page_de,
              "admin panel switches back to German")
        check("password" in log_types() and "settings" in log_types(), "password change and settings are logged")
        check(os.path.exists(data_path("db.json")) and "pin" in get_db()["devices"][mac], "device fields normalized in db.json")
        check(get_db()["settings"]["default_providers"] == [], "settings have a normalized empty default_providers list")
        check(get_db()["devices"][mac]["providers"] == [] and get_db()["devices"][mac]["xtream_group"] == 0,
              "new device has empty providers list + xtream_group 0")

        b = make_client()
        st, h, text = call(b, "/admin/index.php", {"action": "login", "user": "admin", "pass": "admin"})
        st, h, page = call(b, "/admin/index.php")
        check(st == 200 and "Anmelden" in page and "Abmelden" not in page, "old default admin password no longer works")
        st, h, text = call(b, "/admin/index.php", {"action": "login", "user": "admin", "pass": "geheim12345"})
        check(st == 302, "login with new admin password redirects")
        st, h, page = call(b, "/admin/index.php")
        check(st == 200 and "Geräte" in page and "Abmelden" in page, "new admin password works")

        print("[4] default providers: add form, validation, approve without creds fails, then works")
        st, h, text = call(a, "/admin/index.php", {"action": "approve_device", "mac": mac, "csrf": csrf})
        st, h, page = call(a, "/admin/index.php")
        check("zuerst Xtream-Zugangsdaten" in page, "approve without any provider is blocked")

        st, h, page = call(a, "/admin/index.php?newprov=1")
        check(st == 200 and "Neuer Anbieter" in page and 'name="p_host"' in page and 'name="p_active"' in page
              and 'name="p_host3"' in page and 'name="p_pass3"' in page, "settings: add-provider form renders")

        st, h, text = save_default_provider(a, csrf, None, "Haupt-Anbieter", [(MOCK, "testuser", "testpass")])
        check(st == 302, "default provider save redirects")
        st, h, page = call(a, "/admin/index.php")
        s = get_db()["settings"]
        dp = s.get("default_providers", [])
        check(len(dp) == 1 and dp[0]["name"] == "Haupt-Anbieter" and dp[0]["servers"][0] == {"host": MOCK, "user": "testuser", "pass": "testpass"}
              and dp[0]["active"] == 0, "default provider stored in default_providers")
        check("Anbieter gespeichert" in page and "Haupt-Anbieter" in page
              and any("Standard-Anbieter 1 gespeichert" in t for t in log_texts("settings")),
              "default provider save is confirmed + logged")

        # invalid default provider posts leave the stored group unchanged
        st, h, text = save_default_provider(a, csrf, None, "Kaputt", [("", "", "")])
        st, h, page = call(a, "/admin/index.php")
        check("Bitte Server 1 vollständig ausfüllen" in page and len(get_db()["settings"]["default_providers"]) == 1,
              "default provider without Server 1 is rejected")
        st, h, text = save_default_provider(a, csrf, 0, "Haupt-Anbieter",
                                            [(MOCK, "testuser", "testpass"), (MOCK, "", ""), (MOCK, "testuser3", "testpass3")])
        st, h, page = call(a, "/admin/index.php")
        check("Bitte Server 2 vollständig ausfüllen" in page and len(get_db()["settings"]["default_providers"][0]["servers"]) == 3
              and get_db()["settings"]["default_providers"][0]["servers"][2]["host"] == "",
              "partial Server 2 is rejected and does not change the group")

        st, h, text = save_settings(a, csrf)
        check(st == 302, "settings save redirects")
        st, h, page = call(a, "/admin/index.php")
        check(MOCK in page and "Hallo Familie" in page, "settings stored")
        check(get_db()["settings"]["default_providers"][0]["name"] == "Haupt-Anbieter", "saving app settings keeps default providers")

        st, h, text = call(a, "/admin/index.php", {"action": "approve_device", "mac": mac, "csrf": csrf})
        st, h, page = call(a, "/admin/index.php")
        check("Gerät freigegeben" in page, "approve with default providers works")
        check(any(mac in t for t in log_texts("approve")), "approve is logged")
        d = get_db()["devices"][mac]
        check(len(d["providers"]) == 1 and d["providers"][0]["name"] == "Haupt-Anbieter"
              and d["providers"][0]["servers"][0]["host"] == MOCK and d["xtream_group"] == 0,
              "approve copies the default providers to the device")

        print("[5] activate -> active + token, ping, xtream proxy, stream redirect")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw, "app_version": "1.0.0", "model": "Testbox"})
        check(r.get("status") == "active" and len(r.get("token", "")) >= 32, "device becomes active and receives token")
        check("pin" in r and r.get("pin") == "" and r.get("hidden_cats") == [], "active activation includes pin + hidden_cats")
        token = r["token"]
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("ok") is True and r.get("status") == "active" and r.get("expires") == "", "ping returns active")
        check(r.get("pin") == "" and r.get("hidden_cats") == [], "ping includes pin + hidden_cats")
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token}, headers={"Accept-Language": "en"})
        check(r.get("status") == "active" and r.get("message") == "The device is approved.", "ping message in English")

        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        cats = json.loads(text)
        check(st == 200 and isinstance(cats, list) and cats[0]["category_name"] == "Nachrichten", "xtream categories proxied")
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_streams&category_id=1")
        streams = json.loads(text)
        check(st == 200 and isinstance(streams, list) and len(streams) == 1 and streams[0]["stream_id"] == 101, "xtream live streams proxied with category_id")
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_series_info&series_id=701")
        eps = json.loads(text)
        check(st == 200 and "episodes" in eps, "xtream series info proxied")
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_short_epg&stream_id=101&limit=2")
        check(st == 200 and "epg_listings" in json.loads(text), "xtream short epg proxied")

        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302, "stream redirects")
        loc = h.get("Location", "")
        check(loc == f"{MOCK}/live/testuser/testpass/101.ts", f"live stream location correct: {loc}")
        st, h, text = call(c, f"/stream.php?token={token}&kind=movie&id=501&ext=mkv")
        check(st == 302 and h.get("Location") == f"{MOCK}/movie/testuser/testpass/501.mkv", "movie redirect correct")
        st, h, text = call(c, f"/stream.php?token={token}&kind=series&id=9001&ext=mp4")
        check(st == 302 and h.get("Location") == f"{MOCK}/series/testuser/testpass/9001.mp4", "series redirect correct")
        st, h, text = call(c, f"/stream.php?token=badtoken&kind=live&id=101&ext=ts")
        check(st == 403, "stream with bad token is forbidden")
        st, h, text = call(c, f"/stream.php?token={token}&kind=document&id=101&ext=ts")
        check(st == 400, "stream with bad kind is rejected")

        print("[6] admin: edit device, pin, hidden categories, expiry, block")
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check(st == 200 and "Gerät bearbeiten" in page and "Anbieter (IPTV-Zugänge)" in page and "Kindersicherung" in page,
              "edit form renders with provider + parental lock sections")
        check('name="xtream_group"' in page and 'name="p_host3"' in page and 'name="p_pass3"' in page and 'name="p_active"' in page,
              "edit form has provider group select, active server select and Server 3 fields")
        check("Aktiver Anbieter des Geräts" in page and "Anbieter hinzufügen" in page, "edit form shows active provider marker + add link")
        check('name="pin"' in page and "Kategorien laden und auswählen" in page, "edit form has PIN field and category loader")
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac) + "&newprov=1")
        check(st == 200 and "Neuer Anbieter" in page and 'id="dnew_name"' in page and 'id="d0_name"' in page
              and f'name="mac" value="{mac}"' in page, "device: add-provider form renders next to existing provider with the device MAC")
        st, h, text = call(a, "/admin/index.php", {"action": "test_xtream", "csrf": csrf, "test_host": MOCK, "test_user": "testuser", "test_pass": "testpass"})
        st, h, page = call(a, "/admin/index.php")
        check("Verbindung OK" in page, "xtream connection test reports OK")
        st, h, text = call(a, "/admin/index.php", {"action": "test_xtream", "csrf": csrf, "test_host": MOCK, "test_user": "testuser", "test_pass": "wrong"})
        st, h, page = call(a, "/admin/index.php")
        check("abgelehnt" in page, "xtream connection test reports bad credentials")

        save_device(a, csrf, mac, {"expires": "2020-01-01", "pin": "1234"})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "expired" and r.get("pin") == "1234", "ping reports expired and includes pin")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "expired" and r.get("pin") == "1234", "activate reports expired and includes pin")
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 403 and json.loads(text).get("error") == "expired", "xtream proxy blocks expired device")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 403, "stream blocks expired device")

        save_device(a, csrf, mac, {"pin": "12ab"})
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check("Die PIN muss aus 4 bis 6 Ziffern bestehen" in page and get_db()["devices"][mac]["pin"] == "1234", "invalid PIN is rejected")

        save_device(a, csrf, mac, {"expires": "2035-12-31", "pin": "1234"})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "active" and r.get("name") == "Wohnzimmer" and r.get("expires") == "2035-12-31" and r.get("pin") == "1234",
              "ping active after edit, pin delivered")

        hide_page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac) + "&cats=1")
        st, h, page = hide_page
        check(st == 200 and "hide[]" in page and 'value="live:1"' in page and 'value="live:2"' in page
              and 'value="vod:10"' in page and 'value="series:20"' in page, "category checkboxes are loaded from the provider")
        check("Nachrichten" in page and "Action" in page and "Drama" in page, "category names are shown")
        check('name="cats_form"' in page, "cats_form marker present when categories are shown")

        save_device(a, csrf, mac, {"pin": "1234", "cats_form": "1", "hide[]": ["live:1", "vod:10"], "status": "active", "expires": "2035-12-31"})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("pin") == "1234" and r.get("hidden_cats") == ["live:1", "vod:10"], "hidden categories saved from checkboxes (ping)")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("pin") == "1234" and r.get("hidden_cats") == ["live:1", "vod:10"], "hidden categories + pin in activate")

        # save_device without pin / cats_form / xtream_group keys keeps them all
        plain = {"action": "save_device", "csrf": csrf, "mac": mac, "name": "Wohnzimmer", "status": "active", "expires": "2035-12-31"}
        call(a, "/admin/index.php", plain)
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("pin") == "1234" and r.get("hidden_cats") == ["live:1", "vod:10"], "pin + hidden_cats kept when fields are not posted")
        d = get_db()["devices"][mac]
        check(d["providers"][0]["servers"][0]["host"] == MOCK and d["xtream_group"] == 0, "save_device keeps providers + active provider")

        st, h, text = call(a, "/admin/index.php", {"action": "block_device", "csrf": csrf, "mac": mac})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "blocked" and r.get("pin") == "1234" and r.get("hidden_cats") == ["live:1", "vod:10"], "ping reports blocked (with pin + hidden_cats)")
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token}, headers={"Accept-Language": "en"})
        check(r.get("status") == "blocked" and r.get("message") == "This device is blocked. Contact your administrator.",
              "blocked message in English")
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 403 and json.loads(text).get("error") == "blocked", "xtream proxy blocks blocked device")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 403, "stream blocks blocked device")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "blocked", "activate reports blocked")
        check(any(mac in t for t in log_texts("block")), "block is logged")

        st, h, text = call(a, "/admin/index.php", {"action": "block_device", "mac": mac, "csrf": "bad"})
        check(st == 400, "admin rejects bad CSRF token")

        # unblock again
        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31", "name": "Wohnzimmer"})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "active", "device active again")

        print("[7] backup download")
        st, h, body = call(a, "/admin/index.php", {"action": "backup", "csrf": csrf})
        cd = header(h, "Content-Disposition")
        check(st == 200 and "application/json" in header(h, "Content-Type"), "backup is sent as JSON download")
        check("attachment" in cd and "novatv-backup-" in cd and cd.endswith('.json"'), f"backup has attachment filename: {cd}")
        try:
            bk = json.loads(body)
        except Exception:
            raise AssertionError("FAIL: backup body is not valid JSON: " + body[:200])
        check("devices" in bk and mac in bk["devices"] and bk["settings"].get("app_name") == "NovaTV", "backup contains devices + settings")
        check(len(bk["settings"].get("default_providers", [])) == 1 and len(bk["devices"][mac].get("providers", [])) == 1,
              "backup contains provider groups of settings + device")
        check("backup" in log_types(), "backup is logged")
        st, h, text = call(a, "/admin/index.php", {"action": "backup", "csrf": "bad"})
        check(st == 400, "backup requires valid CSRF token")

        print("[8] e-mail notification for new devices")
        save_settings(a, csrf, {"notify_email": "admin@example.de"})
        check(get_db()["settings"]["notify_email"] == "admin@example.de", "notify_email stored")
        mac2, pw2 = "02:11:22:33:44:55", "3F3T-GLFP"
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac2, "password": pw2, "app_version": "2.0.0", "model": "FireTV"})
        check(r.get("status") == "pending", "second device registers")
        check(any(mac2 in t for t in log_texts("register")), "registration is logged")

        def mail_count():
            return len([t for t in (log_texts("mail_failed") + log_texts("mail_sent")) if mac2 in t])

        check(mail_count() >= 1, "mail result (sent or failed) is logged")
        first_mails = mail_count()
        save_settings(a, csrf, {"notify_email": "kein-email"})
        st, h, page = call(a, "/admin/index.php")
        check("Ungültige E-Mail-Adresse" in page and get_db()["settings"]["notify_email"] == "admin@example.de", "invalid notify_email is rejected")
        save_settings(a, csrf, {"notify_email": ""})
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac2, "password": pw2})
        check(r.get("status") == "pending" and mail_count() == first_mails, "no mail is sent for an existing device or when notify_email is empty")

        print("[9] one provider, three servers: fallback, sticky active server, admin select")
        three = [(DEAD, "testuser", "testpass"), (MOCK, "testuser2", "testpass2"), (MOCK, "testuser3", "testpass3")]
        st, h, text = save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", three, 0)
        check(st == 302, "device provider save redirects")
        d = get_db()["devices"][mac]
        g0 = d["providers"][0]
        check(g0["servers"][2] == {"host": MOCK, "user": "testuser3", "pass": "testpass3"} and g0["active"] == 0,
              "server 3 is saved with the provider group")
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and json.loads(text)[0]["category_name"] == "Nachrichten", "server 1 down -> fallback works via server 2")
        check(USER_HITS.get("testuser2", 0) >= 1 and USER_HITS.get("testuser3", 0) == 0, "server 2 was asked, server 3 was not")
        check(get_db()["devices"][mac]["providers"][0]["active"] == 1, "server 2 becomes the active server (sticky)")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser2/testpass2/101.ts", "stream redirect uses server 2")
        st, h, page = call(a, "/admin/index.php")
        check("Server 2 aktiv" in page and ">Ersatz 1+2<" in page.replace("\n", "") and "3 Server" in page,
              "admin list shows 'Server 2 aktiv' + 'Ersatz 1+2' + '3 Server'")

        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser2", 0) >= 1 and USER_HITS.get("testuser3", 0) == 0 and USER_HITS.get("testuser", 0) == 0,
              "active server 2 is asked first, server 1 + 3 stay unused")

        st, h, text = save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", three, 2)
        check(get_db()["devices"][mac]["providers"][0]["active"] == 2, "admin select can set server 3 as active")
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser3", 0) >= 1 and USER_HITS.get("testuser2", 0) == 0
              and USER_HITS.get("testuser", 0) == 0, "active server 3 is asked directly")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser3/testpass3/101.ts", "stream redirect uses server 3")
        st, h, page = call(a, "/admin/index.php")
        check("Server 3 aktiv" in page, "admin list shows badge 'Server 3 aktiv'")
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check(re.search(r'<option value="2" selected', page) is not None, "edit form preselects server 3 as active")
        st, r = jcall(c, f"/epg.php?token={token}&action=window&from={EPG_BASE - 3600}&to={EPG_BASE + 3600}&channels=101")
        check(st == 200 and len(r.get("channels", {}).get("101", [])) >= 1
              and os.path.exists(os.path.join(epg_pdir(MOCK, "testuser3"), "meta.json")),
              "server-side EPG targets active server 3")

        s123 = [(MOCK, "testuser", "testpass"), (DEAD, "testuser2", "testpass2"), (DEAD, "testuser3", "testpass3")]
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", s123, 2)
        # Active server 3 is down: EPG and stream redirect also fall back within the same provider.
        st, r = jcall(c, f"/epg.php?token={token}&action=window&from={EPG_BASE - 3600}&to={EPG_BASE + 3600}&channels=101")
        check(st == 200 and len(r.get("channels", {}).get("101", [])) >= 1
              and get_db()["devices"][mac]["providers"][0]["active"] == 0,
              "EPG falls back from dead server 3 to server 1 of the same provider")
        shutil.rmtree(epg_pdir(MOCK, "testuser"), ignore_errors=True)  # later EPG cache test starts fresh
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", s123, 2)
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser/testpass/101.ts"
              and get_db()["devices"][mac]["providers"][0]["active"] == 0,
              "stream redirect falls back from unreachable server 3 to server 1")
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", s123, 2)
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser", 0) >= 1 and USER_HITS.get("testuser2", 0) == 0,
              "server 3 + server 2 down -> server 1 answers")
        check(get_db()["devices"][mac]["providers"][0]["active"] == 0, "fallback sets server 1 as active again")

        sdead = [(DEAD, "testuser", "testpass"), (DEAD, "testuser2", "testpass2"), (DEAD, "testuser3", "testpass3")]
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", sdead, 2)
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 502 and json.loads(text).get("error") == "xtream_unreachable", "all three servers down -> xtream_unreachable")
        check(get_db()["devices"][mac]["providers"][0]["active"] == 2, "active server stays unchanged when all servers fail")
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories", headers={"Accept-Language": "en"})
        check(st == 502 and "not reachable" in json.loads(text).get("message", ""), "xtream_unreachable message in English")

        s33 = [(DEAD, "testuser", "testpass"), (DEAD, "testuser2", "testpass2"), (MOCK, "testuser3", "testpass3")]
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", s33, 0)
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser3", 0) >= 1 and get_db()["devices"][mac]["providers"][0]["active"] == 2,
              "server 1 + 2 down -> fallback to server 3, active server 2")

        # invalid provider posts
        before = get_db()["devices"][mac]["providers"]
        st, h, text = save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter",
                                           [(MOCK, "testuser", "testpass"), ("", "", ""), (MOCK, "testuser3", "testpass3")], 2)
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check("Server 3 braucht Server 2" in page and get_db()["devices"][mac]["providers"] == before,
              "server 3 without server 2 is rejected")
        st, h, text = save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", [(MOCK, "testuser", "testpass"), (MOCK, "", ""), ("", "", "")], 0)
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check("Bitte Server 2 vollständig ausfüllen" in page and get_db()["devices"][mac]["providers"] == before,
              "partial server 2 is rejected")
        st, h, text = save_device_provider(a, csrf, mac, 99, "Falsch", [(MOCK, "testuser", "testpass")], 0)
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check("Anbieter nicht gefunden" in page and len(get_db()["devices"][mac]["providers"]) == 1, "unknown provider index is rejected")

        # only server 1, active 2 -> active server is clamped to 0, backups cleared
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", [(MOCK, "testuser", "testpass")], 2)
        g0 = get_db()["devices"][mac]["providers"][0]
        check(g0["servers"][1]["host"] == "" and g0["servers"][2]["host"] == "" and g0["active"] == 0,
              "saving only server 1 clears backups and clamps the active server to 0")

        # passwords are stored exactly as entered (leading/trailing spaces are kept)
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", [(MOCK, "testuser", " pass with space ")], 0)
        check(get_db()["devices"][mac]["providers"][0]["servers"][0]["pass"] == " pass with space ",
              "provider password keeps leading and trailing spaces")

        print("[9b] multiple providers (each with servers): isolation, switching, sticky servers, delete, limits")
        # Group A: MOCK testuser (server 1), DEAD (server 2)
        group_a = [(MOCK, "testuser", "testpass"), (DEAD, "testuser2", "testpass2")]
        save_device_provider(a, csrf, mac, 0, "Anbieter A", group_a, 0)
        st, h, text = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check(('href="index.php?edit=' + urllib.parse.quote(mac, safe="") + '&amp;newprov=1#providers"') in text,
              "edit page offers 'Anbieter hinzufügen' with the edited device MAC")
        st, h, text = save_device_provider(a, csrf, mac, None, "Anbieter B",
                                           [(MOCK, "testuser2", "testpass2"), (MOCK, "testuser3", "testpass3")], 0)
        check(st == 302, "second provider save redirects")
        d = get_db()["devices"][mac]
        check(len(d["providers"]) == 2 and d["providers"][1]["name"] == "Anbieter B"
              and d["providers"][1]["servers"][1]["user"] == "testuser3" and d["xtream_group"] == 0,
              "second provider group added, first provider stays active")
        st, h, page = call(a, "/admin/index.php")
        check("2 Anbieter" in page and "Anbieter A" in page, "admin list shows the active provider name + provider count")
        check("Anbieter 1 aktiv" in page, "admin list shows badge 'Anbieter 1 aktiv' for a device with several providers")

        # active provider A -> its server 1 (testuser) is used
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser", 0) >= 1 and USER_HITS.get("testuser2", 0) == 0
              and USER_HITS.get("testuser3", 0) == 0, "active provider A uses its own server")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser/testpass/101.ts", "stream follows provider A")

        # switch active provider to B
        save_device(a, csrf, mac, {"xtream_group": "1", "pin": "1234", "status": "active", "expires": "2035-12-31"})
        check(get_db()["devices"][mac]["xtream_group"] == 1, "admin can select provider B as active")
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser2", 0) >= 1 and USER_HITS.get("testuser", 0) == 0
              and USER_HITS.get("testuser3", 0) == 0, "active provider B uses its server 1 (testuser2)")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser2/testpass2/101.ts", "stream follows provider B")
        st, h, page = call(a, "/admin/index.php")
        check("Anbieter 2 aktiv" in page, "admin list shows badge 'Anbieter 2 aktiv'")
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check(re.search(r'<option value="1" selected>[^<]*Anbieter B', page) is not None, "edit form preselects provider B as active")
        st, r = jcall(c, f"/epg.php?token={token}&action=window&from={EPG_BASE - 3600}&to={EPG_BASE + 3600}&channels=101")
        check(st == 200 and len(r.get("channels", {}).get("101", [])) >= 1
              and os.path.exists(os.path.join(epg_pdir(MOCK, "testuser2"), "meta.json")),
              "EPG uses the active provider B (cache folder testuser2)")

        # sticky active server per provider: B falls to server 2 (testuser3), A stays on server 1
        sdead = [(DEAD, "testuser", "testpass"), (DEAD, "testuser2", "testpass2"), (DEAD, "testuser3", "testpass3")]
        save_device_provider(a, csrf, mac, 1, "Anbieter B", [(DEAD, "testuser2", "testpass2"), (MOCK, "testuser3", "testpass3")], 0)
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser3", 0) >= 1 and USER_HITS.get("testuser2", 0) == 0,
              "provider B falls back to its server 2 (same provider)")
        d = get_db()["devices"][mac]
        check(d["providers"][1]["active"] == 1 and d["providers"][0]["active"] == 0,
              "active server is stored per provider (B=2, A=1)")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser3/testpass3/101.ts", "stream uses provider B server 2")

        # switch back to A -> its sticky server 1 is used again
        save_device(a, csrf, mac, {"xtream_group": "0", "pin": "1234", "status": "active", "expires": "2035-12-31"})
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser", 0) >= 1 and USER_HITS.get("testuser3", 0) == 0,
              "switching back to provider A uses its stored server")
        check(get_db()["devices"][mac]["providers"][1]["active"] == 1, "provider B keeps its active server while inactive")

        # isolation: all servers of active provider A down -> 502, provider B is NEVER tried automatically
        group_a_dead = [(DEAD, "testuser", "testpass"), (DEAD, "testuser2", "testpass2")]
        save_device_provider(a, csrf, mac, 0, "Anbieter A", group_a_dead, 0)
        save_device(a, csrf, mac, {"xtream_group": "0"})
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 502 and json.loads(text).get("error") == "xtream_unreachable",
              "all servers of active provider A down -> 502")
        check(USER_HITS.get("testuser2", 0) == 0 and USER_HITS.get("testuser3", 0) == 0,
              "provider B (working servers) is never tried automatically")
        d = get_db()["devices"][mac]
        check(d["xtream_group"] == 0 and d["providers"][0]["active"] == 0 and d["providers"][1]["active"] == 1,
              "active provider + active servers stay unchanged when the active provider fails")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{DEAD}/live/testuser/testpass/101.ts", "stream redirect still follows active provider A")
        st, r = jcall(c, f"/epg.php?token={token}&action=window&from={EPG_BASE - 3600}&to={EPG_BASE + 3600}&channels=101")
        check(st == 200 and r.get("ok") is True, "EPG of active provider A stays isolated and answers empty")

        # switch to B: working again without touching provider A
        save_device(a, csrf, mac, {"xtream_group": "1"})
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser3", 0) >= 1 and get_db()["devices"][mac]["providers"][0]["active"] == 0,
              "switch to provider B works while provider A is down")

        # third provider C via add form (idx empty) with only one server
        save_device_provider(a, csrf, mac, None, "Anbieter C", [(MOCK, "testuser", "testpass")], 0)
        d = get_db()["devices"][mac]
        check(len(d["providers"]) == 3 and d["providers"][2]["name"] == "Anbieter C", "third provider group added")

        # active server clamp when editing: server 2 active but server 2 removed -> 0
        save_device_provider(a, csrf, mac, 1, "Anbieter B", [(MOCK, "testuser2", "testpass2")], 1)
        d = get_db()["devices"][mac]
        check(d["providers"][1]["active"] == 0 and d["providers"][1]["servers"][1]["host"] == "",
              "removing server 2 clamps the active server of provider B to 0")

        # delete provider before the active one: active group index is adjusted, same provider stays active (B)
        save_device(a, csrf, mac, {"xtream_group": "1"})
        delete_device_provider(a, csrf, mac, 0)
        d = get_db()["devices"][mac]
        check(len(d["providers"]) == 2 and d["providers"][0]["name"] == "Anbieter B" and d["providers"][1]["name"] == "Anbieter C"
              and d["xtream_group"] == 0, "deleting the provider before the active one keeps the same provider active")
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser2", 0) >= 1 and USER_HITS.get("testuser", 0) == 0,
              "after deleting provider A the active provider B is still used")
        delete_device_provider(a, csrf, mac, 0)
        d = get_db()["devices"][mac]
        check(len(d["providers"]) == 1 and d["providers"][0]["name"] == "Anbieter C" and d["xtream_group"] == 0,
              "deleting the active provider clamps xtream_group to 0 and keeps the remaining provider")
        st, h, text = delete_device_provider(a, csrf, mac, 5)
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check("Anbieter nicht gefunden" in page, "deleting an unknown provider shows an error")
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", [(MOCK, "testuser", "testpass")], 0)

        # max 10 providers on a second device
        for i in range(10):
            save_device_provider(a, csrf, mac2, None, "Anbieter %d" % (i + 1), [(MOCK, "testuser", "testpass")], 0)
        d2 = get_db()["devices"][mac2]
        check(len(d2["providers"]) == 10, "10 provider groups can be saved for one device")
        st, h, text = save_device_provider(a, csrf, mac2, None, "Anbieter 11", [(MOCK, "testuser", "testpass")], 0)
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac2))
        check("Maximal 10 Anbieter" in page and len(get_db()["devices"][mac2]["providers"]) == 10,
              "11th provider group is rejected")

        # defaults with two providers are copied on approve of a new device
        save_default_provider(a, csrf, 0, "Haupt-Anbieter",
                              [(DEAD, "testuser", "testpass"), (MOCK, "testuser2", "testpass2")], 1)
        save_default_provider(a, csrf, None, "Zweiter Standard", [(MOCK, "testuser3", "testpass3")], 0)
        s = get_db()["settings"]
        check(len(s["default_providers"]) == 2 and s["default_providers"][0]["active"] == 1
              and s["default_providers"][1]["name"] == "Zweiter Standard", "two default providers stored (active server kept)")
        mac3 = "02:AA:BB:CC:DD:EE"
        pw3 = device_password(mac3)
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac3, "password": pw3, "app_version": "2.8.0", "model": "Neues Gerät"})
        check(r.get("status") == "pending", "third device registers with derived password")
        call(a, "/admin/index.php", {"action": "approve_device", "mac": mac3, "csrf": csrf})
        d3 = get_db()["devices"][mac3]
        check(d3["status"] == "active" and len(d3["providers"]) == 2
              and d3["providers"][0]["servers"][1]["user"] == "testuser2" and d3["providers"][0]["active"] == 1
              and d3["providers"][1]["name"] == "Zweiter Standard" and d3["xtream_group"] == 0,
              "approve copies all default providers including active server indices")
        call(a, "/admin/index.php", {"action": "delete_device", "csrf": csrf, "mac": mac3})
        check(mac3 not in get_db()["devices"], "third device removed again")
        delete_default_provider(a, csrf, 1)
        s = get_db()["settings"]
        check(len(s["default_providers"]) == 1 and s["default_providers"][0]["name"] == "Haupt-Anbieter",
              "default provider can be deleted")
        save_default_provider(a, csrf, 0, "Haupt-Anbieter", [(MOCK, "testuser", "testpass")], 0)
        call(a, "/admin/index.php", {"action": "delete_device", "csrf": csrf, "mac": mac2})
        check(mac2 not in get_db()["devices"], "second test device removed again")

        print("[9c] migration from old db format + normalization edge cases")
        old_db = {
            "settings": {
                "app_name": "NovaTV", "welcome_message": "Alt", "admin_user": "admin", "admin_hash": "x", "notify_email": "",
                "default_xtream_host": "http://a.example", "default_xtream_user": "u1", "default_xtream_pass": "p1",
                "default_xtream_host2": "http://b.example", "default_xtream_user2": "u2", "default_xtream_pass2": "p2",
                "default_xtream_host3": "http://c.example", "default_xtream_user3": "u3", "default_xtream_pass3": "p3",
            },
            "devices": {
                "AA:BB:CC:DD:EE:FF": {
                    "mac": "AA:BB:CC:DD:EE:FF", "status": "active", "pin": "", "hidden_cats": [],
                    "xtream_host": "http://x.example", "xtream_user": "du", "xtream_pass": "dp",
                    "xtream_host2": "http://y.example", "xtream_user2": "du2", "xtream_pass2": "dp2",
                    "xtream_host3": "http://z.example", "xtream_user3": "du3", "xtream_pass3": "dp3",
                    "active_provider": 2,
                },
                "02:00:00:00:00:01": {
                    "mac": "02:00:00:00:00:01", "status": "pending",
                    "xtream_host": "", "xtream_user": "", "xtream_pass": "", "active_provider": 0,
                },
            },
            "log": [],
        }
        code = ('require getenv("NV_ROOT")."/config.php"; require getenv("NV_ROOT")."/inc.php";'
                '$in = json_decode(stream_get_contents(STDIN), true);'
                '$n = db_normalize($in); $n2 = db_normalize($n);'
                'echo json_encode(["n" => $n, "same" => $n2 === $n]);')
        res = json.loads(php_eval(code, stdin=json.dumps(old_db)))
        n = res["n"]
        dp = n["settings"]["default_providers"]
        check(len(dp) == 1 and dp[0]["servers"][0] == {"host": "http://a.example", "user": "u1", "pass": "p1"}
              and dp[0]["servers"][2]["user"] == "u3" and dp[0]["active"] == 0,
              "old default_xtream_* fields migrate to one default provider group")
        check("default_xtream_host" not in n["settings"] and "default_xtream_pass3" not in n["settings"],
              "legacy settings keys are removed after migration")
        dv = n["devices"]["AA:BB:CC:DD:EE:FF"]
        check(len(dv["providers"]) == 1 and dv["providers"][0]["servers"][1]["user"] == "du2"
              and dv["providers"][0]["servers"][2]["user"] == "du3" and dv["providers"][0]["active"] == 2
              and dv["xtream_group"] == 0, "old device xtream_* fields + active_provider migrate to provider group 0")
        check(all(k not in dv for k in ("xtream_host", "xtream_pass3", "active_provider")), "legacy device keys are removed")
        check(n["devices"]["02:00:00:00:00:01"]["providers"] == [] and n["devices"]["02:00:00:00:00:01"]["xtream_group"] == 0,
              "device without old credentials gets an empty provider list")
        check(res["same"] is True, "db_normalize is idempotent")

        many = {"settings": {"default_providers": [
            {"name": "G%d" % i, "servers": [{"host": "http://h%d" % i, "user": "u", "pass": "p"}, {"host": "", "user": "", "pass": ""}, {"host": "", "user": "", "pass": ""}], "active": 0}
            for i in range(12)
        ]}, "devices": {"AA:BB:CC:DD:EE:FF": {"providers": [
            {"name": "ohne", "servers": [{"host": "", "user": "", "pass": ""}, {"host": "h", "user": "u", "pass": "p"}, {"host": "h", "user": "u", "pass": "p"}], "active": 2},
            {"name": "luecke", "servers": [{"host": "h", "user": "u", "pass": "p"}, {"host": "", "user": "", "pass": ""}, {"host": "h", "user": "u", "pass": "p"}], "active": 2},
            {"name": "voll", "servers": [{"host": "h", "user": "u", "pass": "p"}, {"host": "h2", "user": "u2", "pass": "p2"}, {"host": "h3", "user": "u3", "pass": "p3"}], "active": 7},
        ], "xtream_group": 9}}, "log": []}
        code2 = ('require getenv("NV_ROOT")."/config.php"; require getenv("NV_ROOT")."/inc.php";'
                 '$in = json_decode(stream_get_contents(STDIN), true); echo json_encode(db_normalize($in));')
        m = json.loads(php_eval(code2, stdin=json.dumps(many)))
        check(len(m["settings"]["default_providers"]) == 10, "more than 10 provider groups are cut to 10")
        dev = m["devices"]["AA:BB:CC:DD:EE:FF"]
        check(len(dev["providers"]) == 2 and dev["providers"][0]["name"] == "luecke" and dev["providers"][1]["name"] == "voll",
              "groups without Server 1 are dropped")
        gl, gv = dev["providers"][0], dev["providers"][1]
        check(gl["servers"][2]["host"] == "" and gl["active"] == 0, "server 3 without server 2 is cleared, active clamped")
        check(gv["active"] == 0 and dev["xtream_group"] == 0, "invalid active indices (7, group 9) are clamped to 0")

        print("[10] catch-up (timeshift) redirects")
        st, h, text = call(c, f"/stream.php?token={token}&kind=catchup&id=101&start=" + urllib.parse.quote("2026-12-19:20-00") + "&dur=60")
        exp_loc = f"{MOCK}/timeshift/testuser/testpass/60/2026-12-19%3A20-00/101.ts"
        check(st == 302 and h.get("Location") == exp_loc, f"catchup redirect correct: {h.get('Location')}")
        st, h, text = call(c, f"/stream.php?token={token}&kind=catchup&id=101&start=" + urllib.parse.quote("2026-12-19:20-00") + "&dur=0")
        check(st == 400 and json.loads(text).get("ok") is False, "catchup with dur=0 is rejected (JSON 400)")
        st, h, text = call(c, f"/stream.php?token={token}&kind=catchup&id=101&start=" + urllib.parse.quote("2026-12-19:20-00") + "&dur=601")
        check(st == 400 and json.loads(text).get("error") == "bad_request", "catchup with dur=601 is rejected")
        st, h, text = call(c, f"/stream.php?token={token}&kind=catchup&id=101&start=2026-12-19&dur=60")
        check(st == 400 and json.loads(text).get("ok") is False, "catchup with bad start format is rejected")
        st, h, text = call(c, f"/stream.php?token={token}&kind=catchup&id=101&start=2026-13-40:25-61&dur=60")
        check(st == 400, "catchup with impossible date is rejected")
        st, h, text = call(c, f"/stream.php?token=badtoken&kind=catchup&id=101&start=2026-12-19:20-00&dur=60")
        check(st == 403, "catchup with bad token is forbidden")

        print("[11] EPG endpoint")
        def epg_get(params, headers=None):
            return jcall(c, "/epg.php?" + urllib.parse.urlencode(params), headers=headers)

        win_from, win_to = EPG_BASE - 7200, EPG_BASE + 7200
        st, r = jcall(c, "/epg.php?action=window&from=%d&to=%d&channels=101" % (win_from, win_to))
        check(st == 401 and r.get("error") == "unauthorized", "epg without token -> 401")
        st, r = jcall(c, "/epg.php?action=window&from=%d&to=%d&channels=101" % (win_from, win_to), headers={"Accept-Language": "en"})
        check(st == 401 and r.get("message") == "No session.", "epg error in English")
        st, r = jcall(c, "/epg.php?token=nope&action=window&from=%d&to=%d&channels=101" % (win_from, win_to))
        check(st == 401 and r.get("error") == "unauthorized", "epg with unknown token -> 401")
        st, r = epg_get({"token": token, "action": "other", "from": win_from, "to": win_to, "channels": "101"})
        check(st == 400 and r.get("ok") is False, "epg with unknown action -> 400")
        st, r = epg_get({"token": token, "action": "window", "from": win_to, "to": win_from, "channels": "101"})
        check(st == 400 and r.get("error") == "bad_window", "epg with to <= from -> 400")
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_from + 9 * 86400, "channels": "101"})
        check(st == 400 and r.get("error") == "bad_window", "epg window > 8 days -> 400")
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101,bad;id"})
        check(st == 400 and r.get("error") == "bad_channels", "epg invalid channel id -> 400")
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": ""})
        check(st == 400 and r.get("error") == "bad_channels", "epg without channels -> 400")
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to,
                         "channels": ",".join(str(2000 + i) for i in range(201))})
        check(st == 400 and r.get("error") == "bad_channels", "epg more than 200 channels -> 400")

        # everything unreachable -> still 200 with empty lists
        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", [(DEAD, "testuser", "testpass")], 0)
        HITS["xmltv"] = HITS["simple"] = HITS["streams"] = 0
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101,102"})
        check(st == 200 and r.get("ok") is True and r.get("channels", {}).get("101") == [] and r.get("channels", {}).get("102") == [],
              "epg with unreachable provider returns 200 with empty lists")
        check(HITS["xmltv"] == 0 and not os.path.exists(os.path.join(epg_pdir(DEAD), "meta.json")), "no broken cache is written on failure")

        save_device_provider(a, csrf, mac, 0, "Haupt-Anbieter", [(MOCK, "testuser", "testpass")], 0)
        HITS["xmltv"] = HITS["simple"] = HITS["streams"] = 0
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101,102,999"})
        ch = r.get("channels", {})
        check(st == 200 and r.get("ok") is True and set(ch.keys()) == {"101", "102", "999"}, "epg returns an entry for every requested channel")
        e101 = ch.get("101", [])
        check(len(e101) == 3, f"101 has 3 programmes (got {len(e101)})")
        check(e101[0] == {"s": EPG_BASE - 3600, "e": EPG_BASE, "t": "Fr\u00fchere Sendung", "d": "Schon vorbei.", "c": "Doku"},
              f"first programme parsed with UTC offset: {e101[0]}")
        check(e101[1] == {"s": EPG_BASE, "e": EPG_BASE + 3600, "t": "Nachrichten & Wetter", "d": "Aktuelle Nachrichten.", "c": "Nachrichten"},
              "second programme (XML entity decoded, category kept)")
        check(e101[2] == {"s": EPG_BASE + 3600, "e": EPG_BASE + 7200, "t": "Sportschau", "d": "Sport am Abend.", "c": ""},
              "third programme without category")
        e102 = ch.get("102", [])
        check(len(e102) == 1 and e102[0] == {"s": EPG_BASE - 1800, "e": EPG_BASE + 1800, "t": "Ersatz-Programm", "d": "Vom Ersatz-EPG.", "c": ""},
              f"102 falls back to get_simple_data_table (base64 decoded): {e102}")
        check(ch.get("999") == [], "unknown channel -> empty list")
        check(HITS["xmltv"] == 1 and HITS["streams"] == 1 and HITS["simple"] == 2,
              f"one XMLTV download, one channel map, fallback requests for 102 + unknown 999 (hits: {HITS})")
        pdir = epg_pdir(MOCK)
        check(os.path.exists(os.path.join(pdir, "meta.json")) and json.load(open(os.path.join(pdir, "meta.json"))).get("source") == "xmltv",
              "EPG meta cache written in the provider folder")
        check(len([f for f in os.listdir(pdir) if f.startswith("ch_")]) == 1, "one cache file per XMLTV channel")

        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101,102"})
        check(len(r["channels"]["101"]) == 3 and HITS["xmltv"] == 1 and HITS["streams"] == 1 and HITS["simple"] == 2,
              "second request is served from cache")

        st, r = epg_get({"token": token, "action": "window", "from": EPG_BASE + 3600, "to": EPG_BASE + 3601, "channels": "101,102"})
        check([p["t"] for p in r["channels"]["101"]] == ["Sportschau"] and r["channels"]["102"] == [],
              "time window filters programmes (overlap rule e > from, s < to)")

        st, r = jcall(c, "/epg.php", {"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101"})
        check(st == 200 and len(r["channels"]["101"]) == 3, "epg accepts POST requests as well")

        meta_file = os.path.join(pdir, "meta.json")
        meta = json.load(open(meta_file))
        meta["fetched_at"] = int(time.time()) - 20000
        json.dump(meta, open(meta_file, "w"))
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101"})
        check(st == 200 and len(r["channels"]["101"]) == 3 and HITS["xmltv"] == 2, "expired XMLTV cache is refreshed")

        # refresh fails, old cache is kept and the failed attempt is not repeated immediately
        XMLTV_BROKEN = True
        meta = json.load(open(meta_file))
        meta["fetched_at"] = int(time.time()) - 20000
        json.dump(meta, open(meta_file, "w"))
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101"})
        check(st == 200 and len(r["channels"]["101"]) == 3 and HITS["xmltv"] == 3, "failed refresh keeps serving the stale cache")
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101"})
        check(st == 200 and len(r["channels"]["101"]) == 3 and HITS["xmltv"] == 3, "failed refresh is not retried during backoff")
        XMLTV_BROKEN = False

        call(a, "/admin/index.php", {"action": "block_device", "csrf": csrf, "mac": mac})
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101"})
        check(st == 403 and r.get("error") == "blocked", "epg blocks blocked devices")
        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31"})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "active", "device restored to active")

        print("[12] admin page extras + log")
        st, h, page = call(a, "/admin/index.php")
        check("Backup herunterladen" in page and "Aktivitätsprotokoll" in page and "novatv://setup?server=" in page,
              "admin page shows backup button, log section and setup link")
        check("Kein HTTPS" in page, "admin page warns about missing HTTPS")
        types = set(log_types())
        for need in ("register", "approve", "save", "block", "settings", "password", "backup", "login_fail"):
            check(need in types, f"log contains '{need}' events")
        check(len(get_log()) <= 200, "log is capped")
        entries = get_log()
        check(entries[0].get("t", 0) >= entries[-1].get("t", 0), "log is newest first")
        page_all = call(a, "/admin/index.php")[2]
        check(mac in page_all and "PIN" in page_all, "device list shows PIN badge")

        print("[13] rate limits (login + activation)")
        rl = data_path("ratelimit.json")
        if os.path.exists(rl):
            os.remove(rl)
        n = make_client()
        for i in range(5):
            st, h, text = call(n, "/admin/index.php", {"action": "login", "user": "admin", "pass": "falsch%d" % i})
            if st != 302:
                raise AssertionError(f"FAIL: login failure {i + 1} should redirect, got HTTP {st}")
        check(True, "5 failed logins redirect normally")
        st, h, text = call(n, "/admin/index.php", {"action": "login", "user": "admin", "pass": "falsch5"})
        check(st == 429 and "Zu viele Fehlversuche. Bitte in 15 Minuten erneut versuchen." in text, "6th failed login -> HTTP 429 with lock message")
        st, h, text = call(n, "/admin/index.php", {"action": "login", "user": "admin", "pass": "geheim12345"})
        check(st == 429, "login is locked even with the correct password during the lock period")
        check(any("Admin-Anmeldung" in t for t in log_texts("rate_limit")), "login lock is logged")
        check(len(log_texts("login_fail")) >= 6, "failed logins are logged")

        if os.path.exists(rl):
            os.remove(rl)
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "active", "valid activation before the limit test resets the counter")
        for i in range(10):
            st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac2, "password": "ZZZZ-ZZZZ"})
            if st != 403 or r.get("error") != "password_mismatch":
                raise AssertionError(f"FAIL: wrong activation {i + 1} should be password_mismatch, got HTTP {st} {r}")
        check(True, "10 wrong activations are rejected with password_mismatch")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(st == 429 and r.get("error") == "rate_limited" and "Zu viele Fehlversuche" in r.get("message", ""),
              "11th attempt -> HTTP 429 rate_limited")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(st == 429 and r.get("error") == "rate_limited", "correct password is rejected during the activation lock")
        check(any("Aktivierung" in t for t in log_texts("rate_limit")), "activation lock is logged")

        st, h, text = call(c, "/xtream.php?token=")
        check(st == 401, "missing token rejected")

        print("ALL TESTS PASSED")
    finally:
        php.terminate()
        try:
            php.wait(timeout=5)
        except Exception:
            php.kill()
        mock.shutdown()
        mock.server_close()


if __name__ == "__main__":
    main()
