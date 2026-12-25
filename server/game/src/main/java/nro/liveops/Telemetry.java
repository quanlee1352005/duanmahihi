package nro.liveops;

import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import nro.models.item.Item;
import nro.models.player.Player;
import nro.server.Client;
import nro.server.io.Session;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Batches events (100 per request or every 2 s) and posts them to the dashboard on a daemon thread.
 * Game threads only enqueue; a full queue drops the oldest event instead of blocking the game.
 */
public final class Telemetry {

    private static final Telemetry I = new Telemetry();
    private static final int QUEUE_MAX = 50_000;
    private static final int BATCH_MAX = 100;
    private static final long BATCH_WINDOW_MS = 2_000;
    private static final int HEARTBEAT_S = 10;

    private final BlockingQueue<String> queue = new ArrayBlockingQueue<>(QUEUE_MAX);
    private final AtomicLong dropped = new AtomicLong();
    /** Last seen [gold, gem, ruby] per online player id, for CURRENCY_CHANGE diffs. */
    private final Map<Long, long[]> balances = new ConcurrentHashMap<>();
    /** What touched each online player's money since the last diff ("shop", "trade"...): the diff reports it. */
    private final Map<Long, Set<String>> moneySources = new ConcurrentHashMap<>();
    // HTTP/1.1: the default HTTP/2 h2c upgrade makes Node close the connection.
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(3)).build();
    private volatile boolean running;
    private Thread sender;
    private ScheduledExecutorService ticker;

    public static Telemetry gI() {
        return I;
    }

    private Telemetry() {
    }

    public boolean enabled() {
        return running;
    }

    synchronized void start() {
        if (running || LiveOps.ingestUrl.isEmpty()) {
            return;
        }
        if (LiveOps.ingestKey.length() < 32) {
            System.err.println("[liveops] liveops.ingest_key must be at least 32 characters; telemetry stays off");
            return;
        }
        running = true;
        sender = new Thread(this::sendLoop, "liveops-telemetry");
        sender.setDaemon(true);
        sender.start();
        ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "liveops-heartbeat");
            t.setDaemon(true);
            return t;
        });
        ticker.scheduleAtFixedRate(this::tick, 0, HEARTBEAT_S, TimeUnit.SECONDS);
        ErrorReporter.install();
        System.out.println("[liveops] telemetry on, server_id=" + LiveOps.serverId + " -> " + LiveOps.ingestUrl);
    }

    /** Stops the timers and flushes what is queued (at most a few seconds). */
    synchronized void stop() {
        if (!running) {
            return;
        }
        ErrorReporter.uninstall();
        running = false;
        ticker.shutdownNow();
        sender.interrupt();
        try {
            sender.join(1_000); // let it put its in-flight batch back first
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        List<String> rest = new ArrayList<>();
        queue.drainTo(rest);
        for (int i = 0; i < rest.size(); i += BATCH_MAX) {
            post(rest.subList(i, Math.min(rest.size(), i + BATCH_MAX)));
        }
    }

    // ---- hooks called from game code; all are no-ops when telemetry is off ----

    public void onLogin(Player p, Session s) {
        if (!running || p == null || s == null) {
            return;
        }
        balances.put(p.id, balance(p));
        JSONObject payload = new JSONObject()
                .put("action", "LOGIN").put("player_id", p.id).put("name", p.name);
        emit("LOGIN_OUT", s.userId, s.ipAddress, payload);
    }

    public void onLogout(Player p) {
        if (!running || p == null) {
            return;
        }
        diffBalance(p);
        balances.remove(p.id);
        moneySources.remove(p.id);
        Session s = p.getSession();
        JSONObject payload = new JSONObject()
                .put("action", "LOGOUT").put("player_id", p.id).put("name", p.name);
        emit("LOGIN_OUT", s == null ? null : s.userId, s == null ? null : s.ipAddress, payload);
    }

    /** One ITEM_DROP_TRADE event per side of a completed trade. */
    public void onTrade(Player p1, Player p2, long gold1, long gold2, List<Item> items1, List<Item> items2) {
        if (!running || p1 == null || p2 == null) {
            return;
        }
        tradeSide(p1, p2, gold1, gold2, items1, items2);
        tradeSide(p2, p1, gold2, gold1, items2, items1);
        balances.put(p1.id, balance(p1));
        balances.put(p2.id, balance(p2));
    }

    private void tradeSide(Player me, Player other, long goldOut, long goldIn, List<Item> out, List<Item> in) {
        JSONObject payload = new JSONObject()
                .put("action", "TRADE")
                .put("player_id", me.id).put("name", me.name)
                .put("partner_player_id", other.id).put("partner_name", other.name)
                .put("gold_out", goldOut).put("gold_in", goldIn)
                .put("items_out", items(out)).put("items_in", items(in));
        Session s = me.getSession();
        emit("ITEM_DROP_TRADE", s == null ? null : s.userId, s == null ? null : s.ipAddress, payload);
    }

    /** SERVER_ERROR, built and throttled by ErrorReporter. */
    void onError(JSONObject payload) {
        if (running) {
            emit("SERVER_ERROR", null, null, payload);
        }
    }

    /** GACHA_ROLL per spin batch: what was paid (tickets first, then currency) and what came out. */
    public void onGacha(Player p, String pool, int rolls, int ticketsUsed, String currency, int paid, List<Item> rewards) {
        if (!running || p == null) {
            return;
        }
        JSONObject payload = new JSONObject()
                .put("player_id", p.id).put("name", p.name).put("pool", pool).put("rolls", rolls)
                .put("tickets_used", ticketsUsed).put("currency", currency).put("paid", paid)
                .put("items", items(rewards));
        Session s = p.getSession();
        emit("GACHA_ROLL", s == null ? null : s.userId, null, payload);
    }

    /** ITEM_DROP_TRADE with action PICKUP (map drop into the bag) or DISCARD (item destroyed by the player). */
    public void onItem(Player p, String action, Item item, int mapId) {
        if (!running || p == null || item == null || item.template == null) {
            return;
        }
        JSONObject payload = new JSONObject()
                .put("action", action).put("player_id", p.id).put("name", p.name).put("map_id", mapId)
                .put("items", items(List.of(item)));
        Session s = p.getSession();
        emit("ITEM_DROP_TRADE", s == null ? null : s.userId, null, payload);
    }

    private static JSONArray items(List<Item> list) {
        JSONArray a = new JSONArray();
        if (list != null) {
            for (Item it : list) {
                if (it != null && it.template != null) {
                    a.put(new JSONObject().put("template_id", it.template.id).put("quantity", it.quantity));
                }
            }
        }
        return a;
    }

    // ---- internals ----

    private static long[] balance(Player p) {
        // shortcut: fields are read without the game's locks; a value can be one tick stale, the next diff corrects it.
        return new long[]{p.inventory.gold, p.inventory.gem, p.inventory.ruby};
    }

    private static final String[] CURRENCIES = {"gold", "gem", "ruby"};

    /**
     * Marks the source of the player's next gold/gem/ruby change. Called on the line before each change,
     * so CURRENCY_CHANGE can say what moved the money; a change with no mark is reported as "unknown".
     */
    public static void money(Player p, String source) {
        if (I.running && p != null) {
            I.moneySources.computeIfAbsent(p.id, k -> ConcurrentHashMap.newKeySet()).add(source);
        }
    }

    /** CURRENCY_CHANGE per currency that moved since the last snapshot. Money is changed in ~70 places, so we diff instead of hooking each. */
    private void diffBalance(Player p) {
        if (p.inventory == null) {
            return;
        }
        long[] now = balance(p);
        long[] before = balances.put(p.id, now);
        Set<String> marked = moneySources.remove(p.id);
        if (before == null) {
            return;
        }
        JSONArray sources = marked == null || marked.isEmpty() ? new JSONArray().put("unknown") : new JSONArray(new TreeSet<>(marked));
        Session s = p.getSession();
        for (int i = 0; i < now.length; i++) {
            if (now[i] != before[i]) {
                JSONObject payload = new JSONObject()
                        .put("player_id", p.id).put("name", p.name).put("currency", CURRENCIES[i])
                        .put("before", before[i]).put("change", now[i] - before[i]).put("after", now[i])
                        .put("source", "periodic_diff").put("sources", sources);
                emit("CURRENCY_CHANGE", s == null ? null : s.userId, null, payload);
            }
        }
    }

    private void tick() {
        try {
            ErrorReporter.flush();
            List<Player> players = Client.gI().getPlayers();
            for (Player p : players) {
                diffBalance(p);
            }
            Runtime rt = Runtime.getRuntime();
            JSONObject payload = new JSONObject()
                    .put("ccu", players.size())
                    .put("sessions", Client.gI().getSessions().size())
                    .put("heap_used_mb", (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024))
                    .put("heap_max_mb", rt.maxMemory() / (1024 * 1024))
                    .put("threads", Thread.activeCount())
                    .put("uptime_s", ManagementFactory.getRuntimeMXBean().getUptime() / 1000)
                    .put("dropped", dropped.get());
            double cpu = cpuPercent();
            if (cpu >= 0) {
                payload.put("cpu_pct", Math.round(cpu * 10) / 10.0);
            }
            emit("HEARTBEAT", null, null, payload);
        } catch (Exception e) {
            // Client's maps are not fully synchronized; skip this tick rather than kill the timer.
            System.err.println("[liveops] heartbeat skipped: " + e);
        }
    }

    private static double cpuPercent() {
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            double load = os.getProcessCpuLoad();
            return load < 0 ? -1 : load * 100;
        }
        return -1;
    }

    private void emit(String type, Integer userId, String ip, JSONObject payload) {
        JSONObject e = new JSONObject()
                .put("event_type", type)
                .put("server_id", LiveOps.serverId)
                .put("user_id", userId == null ? JSONObject.NULL : userId)
                .put("client_ip", ip == null ? JSONObject.NULL : ip)
                .put("payload", payload)
                .put("timestamp", System.currentTimeMillis());
        String json = e.toString();
        while (!queue.offer(json)) {
            if (queue.poll() != null) {
                dropped.incrementAndGet();
            }
        }
    }

    private void sendLoop() {
        List<String> batch = new ArrayList<>(BATCH_MAX);
        while (running) {
            try {
                long deadline = System.currentTimeMillis() + BATCH_WINDOW_MS;
                while (batch.size() < BATCH_MAX) {
                    long wait = deadline - System.currentTimeMillis();
                    if (wait <= 0) {
                        break;
                    }
                    String e = queue.poll(wait, TimeUnit.MILLISECONDS);
                    if (e == null) {
                        break;
                    }
                    batch.add(e);
                }
                if (batch.isEmpty()) {
                    continue;
                }
                // Retry a failed batch 3 times (dashboard restarting), then drop it so the queue keeps moving.
                for (int attempt = 1; attempt <= 3 && !post(batch); attempt++) {
                    Thread.sleep(2_000L * attempt);
                }
                batch.clear();
            } catch (InterruptedException ie) {
                queue.addAll(batch); // stop() flushes these
                return;
            }
        }
    }

    private boolean post(List<String> batch) {
        String body = "{\"events\":[" + String.join(",", batch) + "]}";
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(LiveOps.ingestUrl))
                    .timeout(Duration.ofSeconds(5))
                    .header("content-type", "application/json")
                    .header("x-internal-key", LiveOps.ingestKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 200) {
                return true;
            }
            System.err.println("[liveops] ingest HTTP " + res.statusCode() + ": " + res.body());
            // 4xx means the batch itself is bad: do not retry it.
            return res.statusCode() >= 400 && res.statusCode() < 500;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            System.err.println("[liveops] ingest failed: " + e);
            return false;
        }
    }
}
