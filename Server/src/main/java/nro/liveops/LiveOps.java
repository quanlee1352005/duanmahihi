package nro.liveops;

/**
 * Hooks for the LiveOps dashboard: async telemetry and an internal admin API.
 * Everything is off unless configured in resources/config/server.properties (liveops.* keys).
 */
public final class LiveOps {

    /** Sent with every telemetry event; one id per game server. */
    public static String serverId = "1";
    /** Dashboard ingest endpoint, e.g. http://127.0.0.1:3000/api/v1/telemetry/ingest. Empty = telemetry off. */
    public static String ingestUrl = "";
    /** Shared key sent as X-Internal-Key; must match TELEMETRY_INGEST_KEY on the dashboard. */
    public static String ingestKey = "";
    /** Port of the admin API on 127.0.0.1. 0 = admin API off. */
    public static int adminPort = 0;
    /** HMAC-SHA256 key for admin API requests; must match GAME_ADMIN_SECRET on the dashboard. */
    public static String adminSecret = "";

    /** EXP rate from server.properties, captured when the admin API starts; scheduled events restore it. */
    public static int baseExpRate = 1;

    private LiveOps() {
    }

    public static void start() {
        Telemetry.gI().start();
        AdminApi.start();
    }

    /** Called from ServerManager.close(), after players are kicked, so their LOGOUT events are flushed. */
    public static void stop() {
        AdminApi.stop();
        Telemetry.gI().stop();
    }
}
