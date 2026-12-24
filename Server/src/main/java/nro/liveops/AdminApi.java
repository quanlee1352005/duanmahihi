package nro.liveops;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import nro.jdbc.DBService;
import nro.models.player.Player;
import nro.server.Client;
import org.json.JSONObject;

/**
 * Internal admin API for the LiveOps dashboard. Listens on 127.0.0.1 only.
 *
 * Every request carries X-Timestamp (epoch ms) and X-Signature = hex(HMAC-SHA256(secret, timestamp + "." + body)).
 * Requests older or newer than 60 s are refused. A repeated request_id returns the first result without running again.
 */
public final class AdminApi {

    private static final long MAX_SKEW_MS = 60_000;
    private static final int MAX_BODY = 16 * 1024;
    private static HttpServer server;

    /** request_id -> response body, oldest evicted first. */
    private static final Map<String, String> done = new LinkedHashMap<>(256, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 10_000;
        }
    };

    private AdminApi() {
    }

    static synchronized void start() {
        if (server != null || LiveOps.adminPort <= 0) {
            return;
        }
        if (LiveOps.adminSecret.length() < 32) {
            System.err.println("[liveops] liveops.admin_secret must be at least 32 characters; admin API stays off");
            return;
        }
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), LiveOps.adminPort), 0);
            server.setExecutor(Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "liveops-admin");
                t.setDaemon(true);
                return t;
            }));
            server.createContext("/admin/account/ban", AdminApi::handleBan);
            server.start();
            System.out.println("[liveops] admin API on 127.0.0.1:" + LiveOps.adminPort);
        } catch (IOException e) {
            System.err.println("[liveops] admin API failed to start: " + e);
            server = null;
        }
    }

    static synchronized void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
        }
    }

    // ---- POST /admin/account/ban {"request_id","account_id","ban","reason"} ----

    private static void handleBan(HttpExchange ex) throws IOException {
        try {
            String body = authenticate(ex);
            if (body == null) {
                return;
            }
            JSONObject req = new JSONObject(body);
            String requestId = req.optString("request_id", "");
            int accountId = req.optInt("account_id", 0);
            if (requestId.isEmpty() || requestId.length() > 64 || accountId <= 0 || !req.has("ban")) {
                send(ex, 400, new JSONObject().put("error", "request_id, account_id and ban are required").toString());
                return;
            }
            boolean ban = req.getBoolean("ban");

            synchronized (done) {
                String previous = done.get(requestId);
                if (previous != null) {
                    send(ex, 200, previous);
                    return;
                }
                int rows;
                try (Connection con = DBService.gI().getConnectionForGetPlayer();
                        PreparedStatement ps = con.prepareStatement("UPDATE account SET ban = ? WHERE id = ?")) {
                    ps.setInt(1, ban ? 1 : 0);
                    ps.setInt(2, accountId);
                    rows = ps.executeUpdate();
                }
                if (rows == 0) {
                    send(ex, 404, new JSONObject().put("error", "account not found").toString());
                    return;
                }
                // The Login server checks `ban` at the next login; an online player is kicked now.
                boolean kicked = false;
                if (ban) {
                    Player p = Client.gI().getPlayerByUser(accountId);
                    if (p != null && p.getSession() != null) {
                        Client.gI().kickSession(p.getSession());
                        kicked = true;
                    }
                }
                String res = new JSONObject().put("ok", true).put("account_id", accountId)
                        .put("ban", ban).put("kicked", kicked).toString();
                done.put(requestId, res);
                System.out.println("[liveops] account " + accountId + (ban ? " banned" : " unbanned")
                        + (kicked ? " (kicked)" : "") + ", request " + requestId + ", reason: " + req.optString("reason", ""));
                send(ex, 200, res);
            }
        } catch (Exception e) {
            System.err.println("[liveops] admin request failed: " + e);
            send(ex, 500, new JSONObject().put("error", "internal error").toString());
        }
    }

    /** Returns the body when method, size, timestamp and signature are valid; otherwise replies and returns null. */
    private static String authenticate(HttpExchange ex) throws Exception {
        if (!"POST".equals(ex.getRequestMethod())) {
            send(ex, 405, "{\"error\":\"POST only\"}");
            return null;
        }
        byte[] raw;
        try (InputStream in = ex.getRequestBody()) {
            raw = in.readNBytes(MAX_BODY + 1);
        }
        if (raw.length > MAX_BODY) {
            send(ex, 413, "{\"error\":\"body too large\"}");
            return null;
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        String ts = ex.getRequestHeaders().getFirst("X-Timestamp");
        String sig = ex.getRequestHeaders().getFirst("X-Signature");
        long t;
        try {
            t = Long.parseLong(ts == null ? "" : ts);
        } catch (NumberFormatException e) {
            send(ex, 401, "{\"error\":\"bad signature\"}");
            return null;
        }
        if (Math.abs(System.currentTimeMillis() - t) > MAX_SKEW_MS || sig == null
                || !MessageDigest.isEqual(hmac(ts + "." + body).getBytes(StandardCharsets.US_ASCII),
                        sig.toLowerCase().getBytes(StandardCharsets.US_ASCII))) {
            send(ex, 401, "{\"error\":\"bad signature\"}");
            return null;
        }
        return body;
    }

    static String hmac(String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(LiveOps.adminSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] h = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(h.length * 2);
        for (byte b : h) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static void send(HttpExchange ex, int status, String json) throws IOException {
        byte[] out = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, out.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(out);
        }
    }
}
