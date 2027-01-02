<?php
declare(strict_types=1);

/**
 * NovaTV maintenance server – configuration
 * ------------------------------------------
 * Upload the whole "server" folder to your web space (PHP 7.4+).
 * Open https://your-domain.tld/iptv/admin/ and log in (default: admin / admin).
 * Change the admin password immediately in the settings – the panel stays
 * locked until the default password has been replaced.
 */

/** Secret for the device password. MUST be identical to PEPPER in the app (Config.java). */
const PEPPER = 'e3b0c9f2a7d14b6c9a51f0d2c7e84b3a';

/** Data folder (JSON storage). Must be writable by PHP and must not be publicly readable. */
define('DATA_DIR', __DIR__ . '/data');
define('DB_FILE', DATA_DIR . '/db.json');

/** EPG cache folder (inside the protected data folder). */
define('EPG_DIR', DATA_DIR . '/epg');

/** Default admin login. The password hash is stored in data/db.json after the first change. */
const DEFAULT_ADMIN_USER = 'admin';
const DEFAULT_ADMIN_PASS = 'admin';

/**
 * HTTPS enforcement. Set to true for internet use: every request over HTTP is
 * redirected (301) to https:// with the same host and path. If your host runs
 * behind a reverse proxy that terminates TLS, the X-Forwarded-Proto header is
 * honoured as well.
 */
const FORCE_HTTPS = false;

/**
 * Set to true only when a trusted reverse proxy runs in front of this server.
 * Then the X-Forwarded-Proto header is used to detect HTTPS. Otherwise clients
 * could fake that header.
 */
const TRUST_PROXY = false;

/**
 * Verify TLS certificates (https) for IPTV provider requests. Keep true.
 * Set to false only if the provider uses a broken or self-signed certificate.
 */
const HTTP_VERIFY_TLS = true;

/** EPG: full XMLTV list is downloaded again after this many seconds (default 4 hours). */
const EPG_TTL_SECONDS = 14400;
/** EPG: channel map (stream_id -> epg_channel_id) cache lifetime (15 minutes). */
const EPG_STREAMS_TTL_SECONDS = 900;
/** EPG: per-stream fallback listings (get_simple_data_table) cache lifetime (10 minutes). */
const EPG_SIMPLE_TTL_SECONDS = 600;
/** EPG: after a failed XMLTV download, wait this many seconds before trying again (15 minutes). */
const EPG_FAIL_BACKOFF_SECONDS = 900;

date_default_timezone_set('Europe/Berlin');
