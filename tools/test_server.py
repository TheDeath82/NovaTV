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


def call(opener, path, data=None):
    url = BASE + path
    body = None
    headers = {}
    if data is not None:
        body = urllib.parse.urlencode(data, doseq=True).encode()
        headers["Content-Type"] = "application/x-www-form-urlencoded"
    req = urllib.request.Request(url, data=body, headers=headers)
    try:
        r = opener.open(req, timeout=30)
        return r.status, dict(r.headers), r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read().decode("utf-8", "replace")


def jcall(opener, path, data=None):
    status, headers, text = call(opener, path, data)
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

    def save_settings(a, csrf, over=None):
        d = {"action": "save_settings", "csrf": csrf, "app_name": "NovaTV", "welcome_message": "Hallo Familie",
             "default_xtream_host": MOCK, "default_xtream_user": "testuser", "default_xtream_pass": "testpass",
             "default_xtream_host2": "", "default_xtream_user2": "", "default_xtream_pass2": "",
             "default_xtream_host3": "", "default_xtream_user3": "", "default_xtream_pass3": "",
             "admin_user": "admin", "notify_email": "", "new_password": "", "new_password2": ""}
        if over:
            d.update(over)
        return call(a, "/admin/index.php", d)

    def save_device(a, csrf, mac, over=None):
        d = {"action": "save_device", "csrf": csrf, "mac": mac, "name": "Wohnzimmer", "status": "active",
             "xtream_host": MOCK, "xtream_user": "testuser", "xtream_pass": "testpass", "expires": "",
             "pin": "", "xtream_host2": "", "xtream_user2": "", "xtream_pass2": "",
             "xtream_host3": "", "xtream_user3": "", "xtream_pass3": ""}
        if over:
            d.update(over)
        return call(a, "/admin/index.php", d)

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

        print("[2] activation with wrong / right password, rate-limit reset after success")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": "AAAA-AAAA", "app_version": "1.0.0", "model": "Testbox"})
        check(r.get("ok") is False and r.get("error") == "password_mismatch", "wrong password is rejected")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw, "app_version": "1.0.0", "model": "Testbox"})
        check(r.get("ok") is True and r.get("status") == "pending", "valid device registers as pending")
        check(r.get("pin") == "" and r.get("hidden_cats") == [], "pending activation includes empty pin + hidden_cats")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw})
        check(r.get("status") == "pending", "second activate stays pending")
        st, r = jcall(c, "/xtream.php", {"token": "nope", "action": "get_live_categories"})
        check(st == 401 and r.get("error") == "unauthorized", "xtream rejects unknown token")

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

        save_settings(a, csrf, {"new_password": "geheim12345", "new_password2": "geheim12345", "welcome_message": "Willkommen bei NovaTV!",
                                "default_xtream_host": "", "default_xtream_user": "", "default_xtream_pass": ""})
        st, h, page = call(a, "/admin/index.php")
        check("Geräte" in page and "Abmelden" in page and "Bitte zuerst das Admin-Passwort ändern" not in page,
              "panel is unlocked after the password change")
        check("password" in log_types() and "settings" in log_types(), "password change and settings are logged")
        check(os.path.exists(data_path("db.json")) and "pin" in get_db()["devices"][mac], "device fields normalized in db.json")

        b = make_client()
        st, h, text = call(b, "/admin/index.php", {"action": "login", "user": "admin", "pass": "admin"})
        st, h, page = call(b, "/admin/index.php")
        check(st == 200 and "Anmelden" in page and "Abmelden" not in page, "old default admin password no longer works")
        st, h, text = call(b, "/admin/index.php", {"action": "login", "user": "admin", "pass": "geheim12345"})
        check(st == 302, "login with new admin password redirects")
        st, h, page = call(b, "/admin/index.php")
        check(st == 200 and "Geräte" in page and "Abmelden" in page, "new admin password works")

        print("[4] approve without creds fails, then with creds works")
        st, h, text = call(a, "/admin/index.php", {"action": "approve_device", "mac": mac, "csrf": csrf})
        st, h, page = call(a, "/admin/index.php")
        check("zuerst Xtream-Zugangsdaten" in page, "approve without Xtream credentials is blocked")

        st, h, text = save_settings(a, csrf)
        check(st == 302, "settings save redirects")
        st, h, page = call(a, "/admin/index.php")
        check(MOCK in page and "Hallo Familie" in page, "settings stored")
        st, h, text = call(a, "/admin/index.php", {"action": "approve_device", "mac": mac, "csrf": csrf})
        st, h, page = call(a, "/admin/index.php")
        check("Gerät freigegeben" in page, "approve with default credentials works")
        check(any(mac in t for t in log_texts("approve")), "approve is logged")

        print("[5] activate -> active + token, ping, xtream proxy, stream redirect")
        st, r = jcall(c, "/app.php", {"action": "activate", "mac": mac, "password": pw, "app_version": "1.0.0", "model": "Testbox"})
        check(r.get("status") == "active" and len(r.get("token", "")) >= 32, "device becomes active and receives token")
        check("pin" in r and r.get("pin") == "" and r.get("hidden_cats") == [], "active activation includes pin + hidden_cats")
        token = r["token"]
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("ok") is True and r.get("status") == "active" and r.get("expires") == "", "ping returns active")
        check(r.get("pin") == "" and r.get("hidden_cats") == [], "ping includes pin + hidden_cats")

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
        check(st == 200 and "Gerät bearbeiten" in page and "Ersatz-Zugänge" in page and "Kindersicherung" in page,
              "edit form renders with parental lock + backup account sections")
        check('name="active_provider"' in page and 'name="xtream_host3"' in page and 'name="xtream_pass3"' in page,
              "edit form has active server select + Server 3 fields")
        check('name="pin"' in page and "Kategorien laden und auswählen" in page, "edit form has PIN field and category loader")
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

        # save_device without pin / cats_form keys keeps both
        plain = {"action": "save_device", "csrf": csrf, "mac": mac, "name": "Wohnzimmer", "status": "active",
                 "xtream_host": MOCK, "xtream_user": "testuser", "xtream_pass": "testpass", "expires": "2035-12-31"}
        call(a, "/admin/index.php", plain)
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("pin") == "1234" and r.get("hidden_cats") == ["live:1", "vod:10"], "pin + hidden_cats kept when fields are not posted")

        st, h, text = call(a, "/admin/index.php", {"action": "block_device", "csrf": csrf, "mac": mac})
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "blocked" and r.get("pin") == "1234" and r.get("hidden_cats") == ["live:1", "vod:10"], "ping reports blocked (with pin + hidden_cats)")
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

        print("[9] backup Xtream account (Ersatz-Zugang)")
        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31",
                                   "xtream_host": "http://127.0.0.1:9", "xtream_host2": MOCK,
                                   "xtream_user2": "testuser", "xtream_pass2": "testpass"})
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and json.loads(text)[0]["category_name"] == "Nachrichten", "xtream proxy falls back to the backup account")
        check(get_db()["devices"][mac].get("active_provider") == 1, "active_provider is set to 1 (backup)")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser/testpass/101.ts", "stream redirect uses the backup host")
        st, h, page = call(a, "/admin/index.php")
        check("Server 2 aktiv" in page and ">Ersatz<" in page.replace("\n", ""), "admin list shows Server 2 active + Ersatz badges")

        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31",
                                   "xtream_host": MOCK, "xtream_host2": MOCK,
                                   "xtream_user2": "testuser", "xtream_pass2": "testpass", "active_provider": "0"})
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and get_db()["devices"][mac].get("active_provider") == 0, "admin switches back to server 1 -> active_provider 0")
        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31",
                                   "xtream_host": MOCK, "xtream_host2": "", "xtream_user2": "", "xtream_pass2": ""})
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and get_db()["devices"][mac].get("xtream_host2") == "", "backup account can be cleared")
        st, r = jcall(c, "/app.php", {"action": "ping", "token": token})
        check(r.get("status") == "active", "device still active")

        print("[9b] three servers: automatic fallback, sticky active server, manual switch")
        DEAD = "http://127.0.0.1:9"
        three = {"pin": "1234", "status": "active", "expires": "2035-12-31",
                 "xtream_host": DEAD, "xtream_user": "testuser", "xtream_pass": "testpass",
                 "xtream_host2": MOCK, "xtream_user2": "testuser2", "xtream_pass2": "testpass2",
                 "xtream_host3": MOCK, "xtream_user3": "testuser3", "xtream_pass3": "testpass3"}
        save_device(a, csrf, mac, three)
        d = get_db()["devices"][mac]
        check(d["xtream_host3"] == MOCK and d["xtream_user3"] == "testuser3" and d["xtream_pass3"] == "testpass3",
              "server 3 is saved")
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and json.loads(text)[0]["category_name"] == "Nachrichten", "server 1 down -> fallback works via server 2")
        check(USER_HITS.get("testuser2", 0) >= 1 and USER_HITS.get("testuser3", 0) == 0, "server 2 was asked, server 3 was not")
        check(get_db()["devices"][mac].get("active_provider") == 1, "server 2 becomes the active server (sticky)")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser2/testpass2/101.ts", "stream redirect uses server 2")
        st, h, page = call(a, "/admin/index.php")
        check("Server 2 aktiv" in page and "3 Server" in page, "admin list shows 'Server 2 aktiv' + '3 Server'")

        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser2", 0) >= 1 and USER_HITS.get("testuser3", 0) == 0,
              "active server 2 is asked first, server 3 stays unused")

        save_device(a, csrf, mac, dict(three, active_provider="2"))
        check(get_db()["devices"][mac].get("active_provider") == 2, "admin select can set server 3 as active")
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser3", 0) >= 1 and USER_HITS.get("testuser2", 0) == 0
              and USER_HITS.get("testuser", 0) == 0, "active server 3 is asked directly")
        st, h, text = call(c, f"/stream.php?token={token}&kind=live&id=101&ext=ts")
        check(st == 302 and h.get("Location") == f"{MOCK}/live/testuser3/testpass3/101.ts", "stream redirect uses server 3")
        st, h, page = call(a, "/admin/index.php")
        check("Server 3 aktiv" in page, "admin list shows badge 'Server 3 aktiv'")
        st, h, page = call(a, "/admin/index.php?edit=" + urllib.parse.quote(mac))
        check(re.search(r'<option value="2"[^>]*selected', page) is not None, "edit form preselects server 3 as active")
        st, r = jcall(c, f"/epg.php?token={token}&action=window&from={EPG_BASE - 3600}&to={EPG_BASE + 3600}&channels=101")
        check(st == 200 and len(r.get("channels", {}).get("101", [])) >= 1
              and os.path.exists(os.path.join(epg_pdir(MOCK, "testuser3"), "meta.json")),
              "server-side EPG targets active server 3")

        save_device(a, csrf, mac, dict(three, active_provider="2", xtream_host=MOCK, xtream_host2=DEAD, xtream_host3=DEAD))
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser", 0) >= 1 and USER_HITS.get("testuser2", 0) == 0,
              "server 3 + server 2 down -> server 1 answers")
        check(get_db()["devices"][mac].get("active_provider") == 0, "fallback sets server 1 as active again")

        save_device(a, csrf, mac, dict(three, active_provider="2", xtream_host=DEAD, xtream_host2=DEAD, xtream_host3=DEAD))
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 502 and json.loads(text).get("error") == "xtream_unreachable", "all three servers down -> xtream_unreachable")
        check(get_db()["devices"][mac].get("active_provider") == 2, "active server stays unchanged when all servers fail")

        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31",
                                   "xtream_host": DEAD, "xtream_user": "testuser", "xtream_pass": "testpass",
                                   "xtream_host2": DEAD, "xtream_user2": "testuser2", "xtream_pass2": "testpass2",
                                   "xtream_host3": MOCK, "xtream_user3": "testuser3", "xtream_pass3": "testpass3"})
        USER_HITS.clear()
        st, h, text = call(c, f"/xtream.php?token={token}&action=get_live_categories")
        check(st == 200 and USER_HITS.get("testuser3", 0) >= 1 and get_db()["devices"][mac].get("active_provider") == 2,
              "server 1 + 2 down -> fallback to server 3, active_provider 2")

        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31",
                                   "xtream_host": MOCK, "xtream_user": "testuser", "xtream_pass": "testpass",
                                   "xtream_host2": "", "xtream_user2": "", "xtream_pass2": "",
                                   "xtream_host3": MOCK, "xtream_user3": "testuser3", "xtream_pass3": "testpass3",
                                   "active_provider": "2"})
        d = get_db()["devices"][mac]
        check(d["xtream_host3"] == "" and d["xtream_user3"] == "" and d["active_provider"] == 0,
              "server 3 without server 2 is cleared, active server falls back to 0")

        save_settings(a, csrf, {"default_xtream_host": MOCK, "default_xtream_user": "testuser", "default_xtream_pass": "testpass",
                                "default_xtream_host2": MOCK, "default_xtream_user2": "testuser2", "default_xtream_pass2": "testpass2",
                                "default_xtream_host3": MOCK, "default_xtream_user3": "testuser3", "default_xtream_pass3": "testpass3"})
        s = get_db()["settings"]
        check(s.get("default_xtream_user2") == "testuser2" and s.get("default_xtream_pass3") == "testpass3",
              "default servers 2 + 3 are stored")
        mac2 = "02:11:22:33:44:55"
        call(a, "/admin/index.php", {"action": "approve_device", "mac": mac2, "csrf": csrf})
        d2 = get_db()["devices"][mac2]
        check(d2["status"] == "active" and d2["xtream_host2"] == MOCK and d2["xtream_pass3"] == "testpass3" and d2["active_provider"] == 0,
              "approve copies default servers 2 + 3 to the device")
        call(a, "/admin/index.php", {"action": "delete_device", "csrf": csrf, "mac": mac2})
        check(mac2 not in get_db()["devices"], "test device removed again")
        save_settings(a, csrf, {"default_xtream_host2": "", "default_xtream_user2": "", "default_xtream_pass2": "",
                                "default_xtream_host3": MOCK, "default_xtream_user3": "testuser3", "default_xtream_pass3": "testpass3"})
        s = get_db()["settings"]
        check(s.get("default_xtream_host3") == "" and s.get("default_xtream_pass3") == "",
              "settings: server 3 without server 2 is cleared")
        save_settings(a, csrf)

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
        def epg_get(params):
            return jcall(c, "/epg.php?" + urllib.parse.urlencode(params))

        win_from, win_to = EPG_BASE - 7200, EPG_BASE + 7200
        st, r = jcall(c, "/epg.php?action=window&from=%d&to=%d&channels=101" % (win_from, win_to))
        check(st == 401 and r.get("error") == "unauthorized", "epg without token -> 401")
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
        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31", "xtream_host": "http://127.0.0.1:9"})
        HITS["xmltv"] = HITS["simple"] = HITS["streams"] = 0
        st, r = epg_get({"token": token, "action": "window", "from": win_from, "to": win_to, "channels": "101,102"})
        check(st == 200 and r.get("ok") is True and r.get("channels", {}).get("101") == [] and r.get("channels", {}).get("102") == [],
              "epg with unreachable provider returns 200 with empty lists")
        check(HITS["xmltv"] == 0 and not os.path.exists(os.path.join(epg_pdir("http://127.0.0.1:9"), "meta.json")), "no broken cache is written on failure")

        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31", "xtream_host": MOCK})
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
        save_device(a, csrf, mac, {"pin": "1234", "status": "active", "expires": "2035-12-31", "xtream_host": MOCK})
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
