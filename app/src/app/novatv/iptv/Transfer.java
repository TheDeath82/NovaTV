package app.novatv.iptv;

import android.graphics.Bitmap;
import android.net.Uri;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local device-to-device transfer via QR code. The device that shows the QR code opens a
 * temporary TCP server in the local network; the other device scans the QR code, connects to
 * the shown address with the one-time token and either pushes its data (QR mode "recv") or
 * fetches the data (QR mode "send"). No cloud, no router setup; both devices need the same
 * local network. The server stops after one successful transfer or when the screen is left.
 */
public final class Transfer {
    public static final String QR_SCHEME = "novatv";
    public static final String QR_HOST = "transfer";
    public static final String MODE_SEND = "send";
    public static final String MODE_RECV = "recv";
    public static final int MAX_PAYLOAD = 512 * 1024;
    public static final int SESSION_TIMEOUT_MS = 180000;
    private static final int MAX_BAD_ATTEMPTS = 8;
    private static final int MAX_HEADER = 8192;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Transfer() { }

    /** Parsed content of a transfer QR code. */
    public static class QrInfo {
        public boolean sendMode;
        public List<String> hosts = new ArrayList<>();
        public int port;
        public String token = "";
        public String device = "";
    }

    /** Eight random characters from the unambiguous device password alphabet. */
    public static String randomToken() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            sb.append(Config.PASSWORD_ALPHABET.charAt(RANDOM.nextInt(Config.PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String joinHosts(List<String> hosts) {
        StringBuilder sb = new StringBuilder();
        for (String h : hosts) {
            if (h == null || h.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(h);
        }
        return sb.toString();
    }

    /** Builds the QR text: scheme novatv://transfer with mode, hosts, port, one-time token and device name. */
    public static String buildQrContent(boolean sendMode, List<String> hosts, int port, String token, String device) {
        Uri.Builder b = new Uri.Builder().scheme(QR_SCHEME).authority(QR_HOST);
        b.appendQueryParameter("v", "1");
        b.appendQueryParameter("m", sendMode ? MODE_SEND : MODE_RECV);
        b.appendQueryParameter("h", joinHosts(hosts));
        b.appendQueryParameter("p", String.valueOf(port));
        b.appendQueryParameter("k", token);
        String d = device == null ? "" : device.replaceAll("[\\p{Cntrl}]+", " ").trim();
        if (d.length() > 40) d = d.substring(0, 40);
        if (!d.isEmpty()) b.appendQueryParameter("d", d);
        return b.build().toString();
    }

    /** Parses a scanned text as NovaTV transfer QR. Returns null for anything else. */
    public static QrInfo parseQr(String text) {
        if (text == null) return null;
        Uri u;
        try {
            u = Uri.parse(text.trim());
        } catch (Exception e) {
            return null;
        }
        if (!QR_SCHEME.equalsIgnoreCase(u.getScheme()) || !QR_HOST.equalsIgnoreCase(u.getHost())) return null;
        if (!"1".equals(u.getQueryParameter("v"))) return null;
        String mode = u.getQueryParameter("m");
        if (!MODE_SEND.equals(mode) && !MODE_RECV.equals(mode)) return null;
        String tok = u.getQueryParameter("k");
        if (tok == null || !tok.matches("[A-Z2-9]{8}")) return null;
        int port;
        try {
            port = Integer.parseInt(u.getQueryParameter("p"));
        } catch (Exception e) {
            return null;
        }
        if (port < 1024 || port > 65535) return null;
        String rawHosts = u.getQueryParameter("h");
        if (rawHosts == null) return null;
        QrInfo info = new QrInfo();
        info.sendMode = MODE_SEND.equals(mode);
        for (String part : rawHosts.split(",")) {
            String a = part.trim();
            if (a.matches("[A-Za-z0-9.\\-]{1,64}") && !info.hosts.contains(a) && info.hosts.size() < 6) {
                info.hosts.add(a);
            }
        }
        if (info.hosts.isEmpty()) return null;
        info.port = port;
        info.token = tok;
        String d = u.getQueryParameter("d");
        if (d != null) {
            d = d.replaceAll("[\\p{Cntrl}]+", " ").trim();
            info.device = d.length() > 40 ? d.substring(0, 40) : d;
        }
        return info;
    }

    /** IPv4 addresses of this device in the local network (Wi-Fi/Ethernet preferred, no loopback). */
    public static List<String> localAddresses() {
        List<String> lanSite = new ArrayList<>();
        List<String> otherSite = new ArrayList<>();
        List<String> others = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                } catch (Exception ignored) {
                    continue;
                }
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                boolean likelyLan = name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("swlan")
                        || name.startsWith("en") || name.startsWith("ap") || name.startsWith("wl");
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isMulticastAddress()) {
                        continue;
                    }
                    String ip = a.getHostAddress();
                    if (ip == null || !ip.matches("[0-9.]{7,15}")) continue;
                    List<String> target = a.isSiteLocalAddress() ? (likelyLan ? lanSite : otherSite) : others;
                    if (!lanSite.contains(ip) && !otherSite.contains(ip) && !others.contains(ip)) target.add(ip);
                }
            }
        } catch (Exception ignored) { }
        List<String> out = new ArrayList<>();
        for (String ip : lanSite) if (out.size() < 6) out.add(ip);
        for (String ip : otherSite) if (out.size() < 6) out.add(ip);
        for (String ip : others) if (out.size() < 6) out.add(ip);
        return out;
    }

    /** Renders the QR content as a black-and-white bitmap (2 module quiet zone included). */
    public static Bitmap qrBitmap(String content, int sizePx) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 2);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
        int w = matrix.getWidth();
        int h = matrix.getHeight();
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            int off = y * w;
            for (int x = 0; x < w; x++) {
                pixels[off + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, w, 0, 0, w, h);
        return bmp;
    }

    /** Decodes a QR code from camera luminance data (NV21/YUV: the Y plane is the first w*h bytes). */
    public static String decodeQr(byte[] yuv, int width, int height, boolean reverseHorizontal) {
        if (yuv == null || width <= 0 || height <= 0 || yuv.length < width * height) return null;
        try {
            PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(yuv, width, height, 0, 0, width, height, reverseHorizontal);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
            MultiFormatReader reader = new MultiFormatReader();
            Result r = reader.decode(bitmap, hints);
            return r == null ? null : r.getText();
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------ local transfer server

    /** Events of the temporary local server; called on the server thread. */
    public interface ServerListener {
        /** The other device fetched this device's data (send mode). */
        void onPulled();
        /** The other device sent its data (receive mode); json is the raw payload. */
        void onPushed(String json);
        /** The server stopped before a transfer (error, too many attempts, ...). */
        void onServerError(String code);
    }

    /** Temporary HTTP server that serves or accepts one transfer. */
    public static class TransferServer {
        private final ServerSocket socket;
        private final boolean sendMode;
        private final String token;
        private final String payload;
        private final ServerListener listener;
        private volatile boolean running = true;
        private Thread thread;

        TransferServer(ServerSocket socket, boolean sendMode, String token, String payload, ServerListener listener) {
            this.socket = socket;
            this.sendMode = sendMode;
            this.token = token;
            this.payload = payload;
            this.listener = listener;
        }

        public int getPort() {
            return socket.getLocalPort();
        }

        public boolean isRunning() {
            return running && !socket.isClosed();
        }

        void start() {
            thread = new Thread(() -> serveLoop(), "novatv-transfer-server");
            thread.setDaemon(true);
            thread.start();
        }

        /** Stops the server; safe to call from any thread and more than once. */
        public void stop() {
            running = false;
            try { socket.close(); } catch (Exception ignored) { }
        }

        private void serveLoop() {
            int bad = 0;
            boolean finished = false;
            while (running) {
                Socket client = null;
                try {
                    client = socket.accept();
                } catch (Exception e) {
                    if (running) {
                        stop();
                        listener.onServerError("server_error");
                    }
                    break;
                }
                try {
                    client.setSoTimeout(15000);
                    String failure = handleClient(client);
                    if (failure == null) {
                        finished = true;
                    } else {
                        // A broken or wrong client must not end the waiting QR session.
                        bad++;
                        if (bad >= MAX_BAD_ATTEMPTS) {
                            stop();
                            listener.onServerError("too_many_attempts");
                            break;
                        }
                    }
                } catch (Exception e) {
                    bad++;
                    if (bad >= MAX_BAD_ATTEMPTS) {
                        stop();
                        listener.onServerError("too_many_attempts");
                        break;
                    }
                } finally {
                    closeQuietly(client);
                }
                if (finished) break;
            }
            stop();
        }

        /**
         * Handles one request. Returns null after a successful transfer, "bad_request" for an
         * invalid request (server stays up), "error" for an internal failure (server stops).
         */
        private String handleClient(Socket client) throws IOException {
            InputStream in = client.getInputStream();
            OutputStream out = client.getOutputStream();
            byte[] headerBytes = readHeader(in);
            if (headerBytes == null) {
                respond(out, 400, "{\"ok\":false,\"error\":\"bad_request\"}");
                return "bad_request";
            }
            String head = new String(headerBytes, StandardCharsets.ISO_8859_1);
            String[] lines = head.split("\r\n");
            if (lines.length == 0) {
                respond(out, 400, "{\"ok\":false,\"error\":\"bad_request\"}");
                return "bad_request";
            }
            String[] first = lines[0].split(" ");
            if (first.length < 2) {
                respond(out, 400, "{\"ok\":false,\"error\":\"bad_request\"}");
                return "bad_request";
            }
            String method = first[0];
            String target = first[1];
            String path = target;
            String query = "";
            int qm = target.indexOf('?');
            if (qm >= 0) {
                path = target.substring(0, qm);
                query = target.substring(qm + 1);
            }
            String gotToken = queryParam(query, "k");
            if (gotToken == null || !MessageDigest.isEqual(gotToken.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
                respond(out, 403, "{\"ok\":false,\"error\":\"bad_token\"}");
                return "bad_request";
            }
            if (sendMode) {
                if (!"GET".equals(method) || !"/pull".equals(path)) {
                    respond(out, 404, "{\"ok\":false,\"error\":\"not_found\"}");
                    return "bad_request";
                }
                byte[] body = payload.getBytes(StandardCharsets.UTF_8);
                writeResponse(out, 200, body);
                stop();
                listener.onPulled();
                return null;
            }
            if (!"POST".equals(method) || !"/push".equals(path)) {
                respond(out, 404, "{\"ok\":false,\"error\":\"not_found\"}");
                return "bad_request";
            }
            int length = -1;
            for (int i = 1; i < lines.length; i++) {
                int c = lines[i].indexOf(':');
                if (c <= 0) continue;
                String name = lines[i].substring(0, c).trim();
                if ("Content-Length".equalsIgnoreCase(name)) {
                    try { length = Integer.parseInt(lines[i].substring(c + 1).trim()); } catch (Exception ignored) { }
                }
            }
            if (length <= 0 || length > MAX_PAYLOAD) {
                respond(out, length > MAX_PAYLOAD ? 413 : 400, "{\"ok\":false,\"error\":\"bad_size\"}");
                return "bad_request";
            }
            byte[] body = new byte[length];
            int got = 0;
            while (got < length) {
                int n = in.read(body, got, length - got);
                if (n < 0) {
                    respond(out, 400, "{\"ok\":false,\"error\":\"bad_request\"}");
                    return "bad_request";
                }
                got += n;
            }
            String json = new String(body, StandardCharsets.UTF_8);
            JSONObject parsed;
            try {
                parsed = new JSONObject(json);
            } catch (Exception e) {
                respond(out, 400, "{\"ok\":false,\"error\":\"bad_json\"}");
                return "bad_request";
            }
            if (Prefs.sanitizeTransfer(parsed) == null) {
                respond(out, 400, "{\"ok\":false,\"error\":\"bad_payload\"}");
                return "bad_request";
            }
            respond(out, 200, "{\"ok\":true}");
            stop();
            listener.onPushed(json);
            return null;
        }
    }

    /** Starts the temporary transfer server on a random port (all interfaces). */
    public static TransferServer startServer(boolean sendMode, String token, String payload, ServerListener listener) throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(0));
        TransferServer srv = new TransferServer(ss, sendMode, token, payload, listener);
        srv.start();
        return srv;
    }

    // ------------------------------------------------------------ client side

    /** Sends this device's payload to the device that shows a receive QR code. */
    public static void push(QrInfo qr, String payloadJson) throws IOException {
        if (qr == null) throw new IOException("bad_qr");
        byte[] body = payloadJson.getBytes(StandardCharsets.UTF_8);
        if (body.length > MAX_PAYLOAD) throw new IOException("too_large");
        IOException last = null;
        for (String host : qr.hosts) {
            Socket s = null;
            try {
                s = connect(host, qr.port, 4000);
                s.setSoTimeout(12000);
                OutputStream out = s.getOutputStream();
                String head = "POST /push?k=" + qr.token + " HTTP/1.0\r\nHost: " + host + "\r\n"
                        + "Content-Type: application/json; charset=utf-8\r\nContent-Length: " + body.length
                        + "\r\nConnection: close\r\n\r\n";
                out.write(head.getBytes(StandardCharsets.US_ASCII));
                out.write(body);
                out.flush();
                HttpResponse r = readResponse(s.getInputStream());
                if (r.status == 200) return;
                last = new IOException("http_" + r.status);
            } catch (IOException e) {
                last = e;
            } finally {
                closeQuietly(s);
            }
        }
        throw last != null ? last : new IOException("no_host");
    }

    /** Fetches the payload from a device that shows a send QR code. */
    public static String pull(QrInfo qr) throws IOException {
        if (qr == null) throw new IOException("bad_qr");
        IOException last = null;
        for (String host : qr.hosts) {
            Socket s = null;
            try {
                s = connect(host, qr.port, 4000);
                s.setSoTimeout(12000);
                OutputStream out = s.getOutputStream();
                String head = "GET /pull?k=" + qr.token + " HTTP/1.0\r\nHost: " + host + "\r\nConnection: close\r\n\r\n";
                out.write(head.getBytes(StandardCharsets.US_ASCII));
                out.flush();
                HttpResponse r = readResponse(s.getInputStream());
                if (r.status == 200) return r.body;
                last = new IOException("http_" + r.status);
            } catch (IOException e) {
                last = e;
            } finally {
                closeQuietly(s);
            }
        }
        throw last != null ? last : new IOException("no_host");
    }

    private static Socket connect(String host, int port, int timeoutMs) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            return s;
        } catch (IOException e) {
            closeQuietly(s);
            throw e;
        }
    }

    private static class HttpResponse {
        final int status;
        final String body;

        HttpResponse(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    private static byte[] readHeader(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int matched = 0;
        while (buf.size() < MAX_HEADER) {
            int b = in.read();
            if (b < 0) return null;
            buf.write(b);
            if (b == '\r') {
                if (matched == 0 || matched == 2) matched++;
                else matched = 1;
            } else if (b == '\n') {
                if (matched == 1) matched = 2;
                else if (matched == 3) {
                    byte[] all = buf.toByteArray();
                    return java.util.Arrays.copyOf(all, all.length - 4);
                } else matched = 0;
            } else {
                matched = 0;
            }
        }
        return null;
    }

    private static String queryParam(String query, String key) {
        if (query == null || query.isEmpty()) return null;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq >= 0 ? pair.substring(0, eq) : pair;
            String v = eq >= 0 ? pair.substring(eq + 1) : "";
            if (key.equals(k)) {
                try {
                    return java.net.URLDecoder.decode(v, "UTF-8");
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return null;
    }

    private static void respond(OutputStream out, int code, String json) throws IOException {
        writeResponse(out, code, json.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeResponse(OutputStream out, int code, byte[] body) throws IOException {
        String reason = code == 200 ? "OK" : (code == 403 ? "Forbidden" : (code == 404 ? "Not Found" : (code == 413 ? "Payload Too Large" : "Bad Request")));
        String head = "HTTP/1.0 " + code + " " + reason + "\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static HttpResponse readResponse(InputStream in) throws IOException {
        byte[] header = readHeader(in);
        if (header == null) throw new IOException("bad_response");
        String[] lines = new String(header, StandardCharsets.ISO_8859_1).split("\r\n");
        if (lines.length == 0) throw new IOException("bad_response");
        String[] first = lines[0].split(" ");
        if (first.length < 2) throw new IOException("bad_response");
        int status;
        try {
            status = Integer.parseInt(first[1]);
        } catch (Exception e) {
            throw new IOException("bad_response");
        }
        int length = -1;
        for (int i = 1; i < lines.length; i++) {
            int c = lines[i].indexOf(':');
            if (c <= 0) continue;
            if ("Content-Length".equalsIgnoreCase(lines[i].substring(0, c).trim())) {
                try { length = Integer.parseInt(lines[i].substring(c + 1).trim()); } catch (Exception ignored) { }
            }
        }
        if (length < 0 || length > MAX_PAYLOAD) throw new IOException("bad_response");
        byte[] body = new byte[length];
        int got = 0;
        while (got < length) {
            int n = in.read(body, got, length - got);
            if (n < 0) throw new IOException("bad_response");
            got += n;
        }
        return new HttpResponse(status, new String(body, StandardCharsets.UTF_8));
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try { s.close(); } catch (Exception ignored) { }
        }
    }
}
