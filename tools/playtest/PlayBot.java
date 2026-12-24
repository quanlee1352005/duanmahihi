import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/**
 * Headless play-test bot for the local game server.
 * Logs in, creates a new character if needed, then follows the main quest
 * the server sends (cmd 40/41/43) and writes a transcript.
 *
 * Run: java PlayBot.java <user> <pass> <charName> <minutes> <maps.tsv> <logFile>
 */
public class PlayBot {
    static final Set<Integer> BIG = Set.of(-32, -66, -74, 11, -67, -87, 66);

    record Msg(int cmd, byte[] data) {
        DataInputStream in() { return new DataInputStream(new ByteArrayInputStream(data)); }
    }
    record Wp(String name, int minX, int minY, int maxX, int maxY, int goMap) {}
    static class Mob { int id, temp, hp, x, y; boolean dead; }
    static class Npc { int temp, x, y; }
    static class Item { int id, temp, x, y; }
    static class Sub { String name; int npc, map; int max; }

    final Socket sock;
    final DataInputStream in;
    final DataOutputStream out;
    final BlockingQueue<Msg> q = new LinkedBlockingQueue<>();
    final PrintWriter log;
    final Map<Integer, List<Wp>> graph = new HashMap<>();
    final Map<Integer, String> mobNames = new HashMap<>();
    final Map<Integer, Set<Integer>> mobMaps = new HashMap<>(); // mob temp -> maps

    // game state, only touched on the main thread
    int mapId = -1, x, y;
    String mapName = "";
    List<Wp> wps = new ArrayList<>();
    Map<Integer, Mob> mobs = new LinkedHashMap<>();
    List<Npc> npcs = new ArrayList<>();
    Map<Integer, Item> items = new LinkedHashMap<>();
    int taskId = -1, taskIndex, taskCount;
    String taskName = "";
    List<Sub> subs = new ArrayList<>();
    String lastMenu = "", lastNotice = "";
    List<String> lastMenuOpts = new ArrayList<>();
    int menuSeq; // bumped on every menu (cmd 32) so callers can tell a new one arrived
    boolean wantCreateChar, inGame, dead;
    int hits, kills, drops, picks, deaths;
    long ruby = -1;
    final Map<Integer, Integer> recv = new TreeMap<>();
    final List<String> findings = new ArrayList<>();
    final Map<String, Integer> doneSteps = new LinkedHashMap<>();

    PlayBot(String logFile) throws IOException {
        sock = new Socket("127.0.0.1", 14445);
        sock.setTcpNoDelay(true);
        in = new DataInputStream(new BufferedInputStream(sock.getInputStream()));
        out = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream()));
        log = new PrintWriter(new OutputStreamWriter(new FileOutputStream(logFile), StandardCharsets.UTF_8), true);
        Thread t = new Thread(this::readLoop, "reader");
        t.setDaemon(true);
        t.start();
    }

    void log(String s) {
        String line = LocalTime.now().withNano(0) + " " + s;
        log.println(line);
        System.out.println(line);
    }

    void finding(String s) {
        if (!findings.contains(s)) {
            findings.add(s);
            log("FINDING: " + s);
        }
    }

    // ---------- network ----------
    void readLoop() {
        try {
            while (true) {
                int cmd = in.readByte();
                int size;
                if (BIG.contains(cmd)) {
                    int b1 = (in.readByte() + 128) & 255, b2 = (in.readByte() + 128) & 255, b3 = (in.readByte() + 128) & 255;
                    size = b1 | b2 << 8 | b3 << 16;
                } else {
                    size = in.readUnsignedShort();
                }
                byte[] d = new byte[size];
                in.readFully(d);
                q.add(new Msg(cmd, d));
            }
        } catch (IOException e) {
            q.add(new Msg(Integer.MIN_VALUE, new byte[0]));
        }
    }

    interface W { void w(DataOutputStream d) throws IOException; }

    void send(int cmd, W body) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (body != null) body.w(new DataOutputStream(bo));
        byte[] d = bo.toByteArray();
        out.writeByte(cmd);
        out.writeShort(d.length);
        out.write(d);
        out.flush();
    }

    /** Drain messages for ms milliseconds, updating state. */
    void pump(long ms) throws IOException {
        long end = System.currentTimeMillis() + ms;
        while (true) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            Msg m;
            try { m = q.poll(left, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (m == null) return;
            if (m.cmd == Integer.MIN_VALUE) throw new EOFException("server closed connection");
            try { handle(m); } catch (Exception e) { log("parse error cmd " + m.cmd + ": " + e); }
        }
    }

    void handle(Msg m) throws IOException {
        DataInputStream d = m.in();
        recv.merge(m.cmd, 1, Integer::sum);
        switch (m.cmd) {
            case 6 -> { d.readLong(); d.readInt(); ruby = d.readInt(); }
            case -17 -> { dead = true; deaths++; log("ME_DIE at map " + mapId + " " + x + "," + y); }
            case -16 -> { dead = false; log("ME_LIVE"); }
            case 2 -> wantCreateChar = true;
            case -24 -> parseMapInfo(d);
            case 40 -> parseTask(d);
            case 41 -> { taskIndex++; taskCount = 0; log("TASK next sub -> " + subName()); }
            case 43 -> { taskCount = d.readShort(); log("TASK count " + taskCount + "/" + subMax()); }
            case -25 -> { lastNotice = d.readUTF(); log("NOTICE: " + lastNotice.replace('\n', ' ')); }
            case -26 -> { lastNotice = d.readUTF(); log("POPUP: " + lastNotice.replace('\n', ' ')); }
            case 32 -> {
                int npc = d.readShort();
                String say = d.readUTF();
                int n = d.readByte();
                List<String> opts = new ArrayList<>();
                for (int i = 0; i < n; i++) opts.add(d.readUTF());
                lastMenu = npc + ":" + say;
                lastMenuOpts = opts;
                menuSeq++;
                log("MENU npc " + npc + ": " + say.replace('\n', ' ') + " " + opts);
            }
            case 68 -> {
                Item it = new Item();
                it.id = d.readShort(); it.temp = d.readShort(); it.x = d.readShort(); it.y = d.readShort();
                int owner = d.readInt();
                items.put(it.id, it);
                drops++;
                log("DROP item " + it.temp + " id " + it.id + " owner " + owner + " at " + it.x + "," + it.y);
            }
            case -12 -> { Mob mob = mobs.get((int) d.readByte()); if (mob != null) mob.dead = true; kills++; }
            case -9 -> { Mob mob = mobs.get((int) d.readByte()); if (mob != null) mob.hp = d.readInt(); hits++; }
            case -13 -> { Mob mob = mobs.get((int) d.readByte()); if (mob != null) mob.dead = false; }
            case -19 -> items.remove((int) d.readShort());
            default -> { }
        }
    }

    void parseMapInfo(DataInputStream d) throws IOException {
        mapId = d.readUnsignedByte();
        d.readByte(); d.readByte(); d.readByte(); d.readByte();
        mapName = d.readUTF();
        d.readByte();
        x = d.readShort(); y = d.readShort();
        wps = new ArrayList<>();
        int nw = d.readByte();
        for (int i = 0; i < nw; i++) {
            int a = d.readShort(), b = d.readShort(), c = d.readShort(), e = d.readShort();
            d.readBoolean(); d.readBoolean();
            wps.add(new Wp(d.readUTF(), a, b, c, e, -1));
        }
        mobs = new LinkedHashMap<>();
        int nm = d.readByte();
        for (int i = 0; i < nm; i++) {
            for (int k = 0; k < 5; k++) d.readBoolean();
            Mob mob = new Mob();
            mob.id = i;
            mob.temp = d.readByte(); d.readByte();
            mob.hp = d.readInt(); d.readByte(); d.readInt();
            mob.x = d.readShort(); mob.y = d.readShort();
            mob.dead = d.readByte() == 0; // MA_INHELL = 0
            d.readByte(); d.readBoolean();
            mobs.put(i, mob);
        }
        d.readByte();
        npcs = new ArrayList<>();
        int nn = d.readByte();
        for (int i = 0; i < nn; i++) {
            Npc n = new Npc();
            d.readByte(); n.x = d.readShort(); n.y = d.readShort(); n.temp = d.readByte(); d.readShort();
            npcs.add(n);
        }
        items = new LinkedHashMap<>();
        int ni = d.readUnsignedByte();
        for (int i = 0; i < ni; i++) {
            Item it = new Item();
            it.id = d.readShort(); it.temp = d.readShort(); it.x = d.readShort(); it.y = d.readShort();
            if (d.readInt() == -2) d.readShort();
            items.put(it.id, it);
        }
        inGame = true;
        StringBuilder sb = new StringBuilder();
        for (Npc n : npcs) sb.append(n.temp).append('@').append(n.x).append(',').append(n.y).append(' ');
        log("MAP " + mapId + " '" + mapName + "' pos " + x + "," + y + " mobs=" + mobs.size()
                + " npcs=[" + sb.toString().trim() + "] items=" + items.size());
        send(-39, null);          // finish load map
        send(-28, o -> o.writeByte(13)); // client ok
    }

    void parseTask(DataInputStream d) throws IOException {
        taskId = d.readShort();
        taskIndex = d.readByte();
        taskName = d.readUTF();
        d.readUTF();
        int n = d.readByte();
        subs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Sub s = new Sub();
            s.name = d.readUTF(); s.npc = d.readByte(); s.map = d.readShort(); d.readUTF();
            subs.add(s);
        }
        taskCount = d.readShort();
        for (Sub s : subs) s.max = d.readShort();
        log("TASK " + taskName + " sub " + taskIndex + ": " + subName() + " " + taskCount + "/" + subMax());
    }

    String subName() { return taskIndex < subs.size() ? subs.get(taskIndex).name : "?"; }
    int subMax() { return taskIndex < subs.size() ? subs.get(taskIndex).max : 0; }
    Sub sub() { return taskIndex < subs.size() ? subs.get(taskIndex) : null; }

    // ---------- actions ----------
    void move(int tx, int ty) throws IOException {
        send(-7, o -> { o.writeByte(1); o.writeShort(tx); o.writeShort(ty); });
        x = tx; y = ty;
        pump(150);
    }

    /** Walk in short steps like a client would. */
    void walk(int tx, int ty) throws IOException {
        while (Math.abs(tx - x) > 60) {
            move(x + Integer.signum(tx - x) * 60, ty);
        }
        move(tx, ty);
    }

    boolean gotoMap(int targetMap) throws IOException {
        int target = targetMap;
        for (int hop = 0; hop < 12 && mapId != target; hop++) {
            List<Integer> path = bfs(mapId, target);
            if (path == null && target >= 39 && target <= 41 && bfs(mapId, target + 3) != null) {
                finding("Nhiệm vụ chỉ tới map " + target + " (không có waypoint vào), bot đi map " + (target + 3) + " cùng tên thay thế");
                target += 3;
                path = bfs(mapId, target);
            }
            if (path == null) {
                finding("Không tìm được đường từ map " + mapId + " tới map " + target + " qua waypoint");
                return false;
            }
            int next = path.get(1);
            Wp wp = graph.getOrDefault(mapId, List.of()).stream().filter(w -> w.goMap == next).findFirst().orElse(null);
            if (wp == null) return false;
            int before = mapId;
            walk((wp.minX + wp.maxX) / 2, wp.maxY);
            send(-23, null);
            pump(1500);
            if (mapId == before) {
                send(-33, null);
                pump(1500);
            }
            if (mapId == before) {
                finding("Đứng trong waypoint '" + wp.name + "' (map " + before + ") nhưng không chuyển được map: " + lastNotice);
                return false;
            }
            log("ARRIVED map " + mapId + " via '" + wp.name + "'");
        }
        return mapId == target;
    }

    List<Integer> bfs(int from, int to) {
        Map<Integer, Integer> prev = new HashMap<>();
        Deque<Integer> dq = new ArrayDeque<>(List.of(from));
        prev.put(from, from);
        while (!dq.isEmpty()) {
            int c = dq.poll();
            if (c == to) break;
            for (Wp w : graph.getOrDefault(c, List.of())) {
                if (!prev.containsKey(w.goMap)) { prev.put(w.goMap, c); dq.add(w.goMap); }
            }
        }
        if (!prev.containsKey(to)) return null;
        LinkedList<Integer> p = new LinkedList<>();
        for (int c = to; c != from; c = prev.get(c)) p.addFirst(c);
        p.addFirst(from);
        return p;
    }

    Npc findNpc(int temp) {
        return npcs.stream().filter(n -> n.temp == temp).findFirst().orElse(null);
    }

    boolean talk(int npcTemp, Integer select) throws IOException {
        Npc n = findNpc(npcTemp);
        if (n == null) {
            finding("Map " + mapId + " không có NPC " + npcTemp + " mà nhiệm vụ '" + subName() + "' yêu cầu");
            return false;
        }
        walk(n.x, n.y);
        lastMenu = "";
        send(33, o -> o.writeShort(npcTemp));
        pump(800);
        if (select != null) {
            send(32, o -> { o.writeShort(npcTemp); o.writeByte(select); });
            pump(800);
        }
        return true;
    }

    void fightAndLoot(int mobTemp, long ms) throws IOException {
        long end = System.currentTimeMillis() + ms;
        long beat = 0;
        while (System.currentTimeMillis() < end) {
            if (dead) {
                log("Revive: send -15 (về nhà), harvest + eat pea");
                send(-15, null);
                pump(3000);
                dead = false;
                if (mapId == homeMap(0)) talk(4, 0);
                eatPea();
                return;
            }
            if (System.currentTimeMillis() - beat > 20000) {
                beat = System.currentTimeMillis();
                long alive = mobs.values().stream().filter(mb -> !mb.dead).count();
                log("FIGHT map " + mapId + " alive mobs " + alive + "/" + mobs.size() + " hits=" + hits + " kills=" + kills
                        + " drops=" + drops + " picks=" + picks + " deaths=" + deaths + " peas=" + peas);
                eatPea();
            }
            Mob target = mobs.values().stream()
                    .filter(mb -> !mb.dead && (mobTemp < 0 || mb.temp == mobTemp))
                    .min(Comparator.comparingInt(mb -> Math.abs(mb.x - x))).orElse(null);
            if (target != null) {
                if (Math.abs(target.x - x) > 40) walk(target.x, target.y);
                int id = target.id;
                send(54, o -> o.writeByte(id));
                pump(500);
            } else {
                pump(500);
            }
            for (Item it : new ArrayList<>(items.values())) {
                walk(it.x, it.y);
                int iid = it.id;
                send(-20, o -> o.writeShort(iid));
                items.remove(iid);
                picks++;
                pump(300);
            }
            if (stepAdvanced()) return;
        }
    }

    int peas;

    void eatPea() throws IOException {
        send(-43, o -> { o.writeByte(0); o.writeByte(1); o.writeByte(-1); });
        peas++;
        pump(500);
    }

    int lastTask = -2, lastIdx = -2, lastCnt = -2;

    boolean stepAdvanced() {
        return taskId != lastTask || taskIndex != lastIdx || taskCount != lastCnt;
    }

    int homeMap(int gender) { return 21 + gender; }

    // ---------- quest brain ----------
    boolean doStep(int gender) throws IOException {
        Sub s = sub();
        if (s == null) return false;
        String n = s.name.toLowerCase();
        int oldNpc = gender == 0 ? 0 : gender == 1 ? 2 : 1; // Gohan / Moori / Paragus
        int npc = s.npc == -2 ? oldNpc : s.npc;
        int map = s.map == -2 ? homeMap(gender) : s.map;
        log("STEP '" + s.name + "' npc=" + s.npc + " map=" + s.map + " (at map " + mapId + " " + x + "," + y + ")");

        if (n.contains("mũi tên")) {
            walk(700, y);
            pump(1000);
            if (!stepAdvanced()) {
                finding("Nhiệm vụ 0 bước 1 'Di chuyển tới mũi tên' chỉ hoàn thành khi vào map 39-41 với x>=635"
                        + " (TaskService.checkDoneTaskGoToMap); đi bộ tới x=700 trong map " + mapId + " không tính");
                gotoMap(homeMap(gender));
            }
        } else if (n.contains("đi đến nhà")) {
            gotoMap(homeMap(gender));
        } else if (n.contains("rương")) {
            if (gotoMap(map)) { talk(3, null); send(-40, o -> { o.writeByte(0); o.writeByte(0); }); pump(800); }
        } else if (n.contains("đậu thần")) {
            if (gotoMap(map)) talk(4, 0);
        } else if (n.contains("nói chuyện") || n.contains("báo cáo")) {
            if (gotoMap(map)) {
                talk(npc, null);
                if (!stepAdvanced()) { send(32, o -> { o.writeShort(npc); o.writeByte(0); }); pump(800); }
            }
        } else if (n.contains("tiềm năng")) {
            send(-30, o -> { o.writeByte(16); o.writeByte(0); o.writeShort(1); });
            pump(1000);
        } else if (n.contains("mộc nhân")) {
            if (gotoMap(map >= 0 ? map : gender * 7)) fightAndLoot(0, 60000);
        } else if (n.startsWith("đánh") && map < 0 && mobTempFromName(n) >= 0) {
            int temp = mobTempFromName(n);
            Integer best = null;
            int bestLen = Integer.MAX_VALUE;
            for (int mp : mobMaps.getOrDefault(temp, Set.of())) {
                List<Integer> p = bfs(mapId, mp);
                if (p != null && p.size() < bestLen) { best = mp; bestLen = p.size(); }
            }
            if (best == null) {
                finding("Không có map nào đi bộ (waypoint) tới được có quái '" + mobNames.get(temp) + "' (temp " + temp
                        + ", maps " + mobMaps.get(temp) + "), cần tàu vũ trụ, bot chưa hỗ trợ");
                return false;
            }
            if (gotoMap(best)) fightAndLoot(temp, 90000);
        } else if (n.contains("đánh") || n.contains("tiêu diệt") || n.contains("thu thập") || n.contains("khám phá")) {
            if (map >= 0 && !gotoMap(map)) return false;
            fightAndLoot(-1, 90000);
        } else {
            finding("Bot chưa biết làm bước '" + s.name + "' (task " + taskId + ")");
            return false;
        }
        return true;
    }

    // ---------- main ----------
    public static void main(String[] a) throws Exception {
        String user = a[0], pass = a[1], name = a[2];
        int minutes = Integer.parseInt(a[3]);
        PlayBot b = new PlayBot(a[5]);
        b.loadGraph(Path.of(a[4]));
        Path dir = Path.of(a[4]).toAbsolutePath().getParent();
        b.loadMobs(dir.resolve("mobs.tsv"), dir.resolve("mapmobs.tsv"));
        int exit = 0;
        try {
            b.run(user, pass, name, minutes);
        } catch (Exception e) {
            b.finding("Bot dừng vì lỗi: " + e);
            exit = 1;
        } finally {
            b.log("SUMMARY task=" + b.taskId + " '" + b.taskName + "' sub=" + b.taskIndex + " '" + b.subName() + "' count=" + b.taskCount);
            b.log("STEPS DONE " + b.doneSteps);
            b.log("STATS hits=" + b.hits + " kills=" + b.kills + " drops=" + b.drops + " picks=" + b.picks + " deaths=" + b.deaths + " peas=" + b.peas);
            b.log("RECV cmd counts " + b.recv);
            b.log("FINDINGS " + b.findings.size());
            for (String f : b.findings) b.log(" - " + f);
            b.sock.close();
        }
        System.exit(exit);
    }

    /** Reproduce the two exploits from the code audit with a normal (non-admin) account. */
    void exploitChecks() throws IOException {
        int startMap = mapId;
        for (int i = 0; i < 40 && mapId == startMap; i++) {
            int idx = i;
            send(-91, o -> o.writeByte(idx));
            pump(700);
        }
        if (mapId != startMap) {
            finding("EXPLOIT -91: tài khoản thường gửi -91 <index> là dịch chuyển miễn phí tới boss, từ map " + startMap
                    + " sang map " + mapId + " '" + mapName + "'");
        } else {
            log("-91: không dịch chuyển được (" + lastNotice + ")");
        }
        int t0 = taskId, i0 = taskIndex;
        send(44, o -> o.writeUTF("nnvquanct"));
        pump(1500);
        if (taskId != t0 || taskIndex != i0) {
            finding("EXPLOIT chat 'nnvquanct': tài khoản thường nhảy nhiệm vụ " + t0 + "." + i0 + " -> " + taskId + "." + taskIndex);
        } else {
            log("nnvquanct: nhiệm vụ không đổi");
        }
        // B04: -30 sub 64 opens the admin "ban player" confirm menu (target = self, menu BAN = 500)
        int selfId = Integer.getInteger("bot.playerId", -1);
        if (selfId < 0) {
            log("B04: bỏ qua, thiếu -Dbot.playerId");
        } else {
            lastMenu = "";
            send(-30, o -> { o.writeByte(64); o.writeInt(selfId); o.writeShort(500); });
            pump(1200);
            if (lastMenu.toLowerCase().contains("ban")) {
                finding("EXPLOIT -30 64: tài khoản thường mở được menu ban người chơi: '" + lastMenu.replace('\n', ' ') + "'");
            } else {
                log("B04: -30 64 không mở menu ban");
            }
        }
        // B20: claiming the same finished achievement twice must not pay twice
        int claimed = 0;
        for (int id = 0; id < 16; id++) {
            int aid = id;
            long r0 = ruby;
            send(-76, o -> o.writeByte(aid));
            pump(500);
            long r1 = ruby;
            send(-76, o -> o.writeByte(aid));
            pump(500);
            if (r1 > r0) claimed++;
            if (r1 > r0 && ruby > r1) {
                finding("EXPLOIT -76: nhận thưởng thành tựu " + aid + " hai lần, hồng ngọc " + r0 + " -> " + r1 + " -> " + ruby);
                break;
            }
        }
        log("B20: số thành tựu nhận được lần đầu = " + claimed + (claimed == 0 ? " (không có thành tựu xong, chưa kiểm được)" : ""));
        // B03: bad coordinates; the next login shows whether the server kept them
        if (x < 0 || y < 0 || x > 5000 || y > 5000) {
            finding("EXPLOIT -7: server giữ tọa độ ngoài map từ lần trước: " + x + "," + y);
        } else {
            log("-7: vị trí lúc vào game hợp lệ " + x + "," + y);
        }
        send(-7, o -> { o.writeByte(1); o.writeShort(-4668); o.writeShort(25981); });
        pump(1000);
    }

    /** Visit every map reachable by waypoint; open each NPC and try every menu option two levels deep. */
    final boolean teleport = Boolean.getBoolean("bot.teleport"); // admin account: chat m<mapId>

    boolean reach(int target) throws IOException {
        if (!teleport) return gotoMap(target);
        if (mapId == target) return true;
        send(44, o -> o.writeUTF("m" + target));
        pump(1500);
        return mapId == target;
    }

    void crawl(int minutes) throws IOException {
        long end = System.currentTimeMillis() + minutes * 60_000L;
        Set<Integer> done = new HashSet<>();
        int actions = 0;
        while (System.currentTimeMillis() < end) {
            Integer next = null;
            int best = Integer.MAX_VALUE;
            String only = System.getProperty("bot.maps", "");
            Set<Integer> mapSet = new TreeSet<>(graph.keySet());
            if (!only.isBlank()) { mapSet.clear(); for (String x : only.split(",")) mapSet.add(Integer.parseInt(x.trim())); }
            for (int m : mapSet) {
                if (done.contains(m)) continue;
                if (teleport) { next = m; break; }
                List<Integer> p = bfs(mapId, m);
                if (p != null && p.size() < best) { best = p.size(); next = m; }
            }
            if (next == null) break;
            done.add(next);
            if (!reach(next)) { log("CRAWL skip map " + next + ": " + lastNotice); continue; }
            int here = mapId;
            log("CRAWL map " + here + " '" + mapName + "' npcs=" + npcs.size() + " mobs=" + mobs.size());
            for (Npc n : new ArrayList<>(npcs)) {
                if (System.currentTimeMillis() > end) break;
                actions += crawlNpc(n.temp, here);
                if (mapId != here && !reach(here)) break;
            }
            if (mapId == here && !mobs.isEmpty()) { log("ACTION map " + here + " fight"); fightAndLoot(-1, 4000); actions++; }
            if (dead) { send(-15, null); pump(3000); dead = false; talk(4, 0); eatPea(); }
        }
        log("CRAWL done: maps=" + done.size() + " actions=" + actions);
    }

    int crawlNpc(int npc, int here) throws IOException {
        int actions = 0;
        int seq = menuSeq;
        log("ACTION map " + here + " npc " + npc + " open");
        talk(npc, null);
        actions++;
        if (menuSeq == seq) return actions; // no menu (shop, box, or too far)
        List<String> top = new ArrayList<>(lastMenuOpts);
        for (int i = 0; i < Math.min(top.size(), 8); i++) {
            if (mapId != here && !reach(here)) return actions;
            int a = i;
            talk(npc, null);
            int seq2 = menuSeq;
            log("ACTION map " + here + " npc " + npc + " select " + i + " '" + top.get(i).replace('\n', ' ') + "'");
            send(32, o -> { o.writeShort(npc); o.writeByte(a); });
            pump(700);
            actions++;
            if (menuSeq == seq2 || mapId != here) continue;
            List<String> sub = new ArrayList<>(lastMenuOpts);
            for (int j = 0; j < Math.min(sub.size(), 6); j++) {
                if (mapId != here && !reach(here)) return actions;
                int b = j;
                talk(npc, null);
                send(32, o -> { o.writeShort(npc); o.writeByte(a); });
                pump(500);
                log("ACTION map " + here + " npc " + npc + " select " + i + "/" + j + " '" + sub.get(j).replace('\n', ' ') + "'");
                send(32, o -> { o.writeShort(npc); o.writeByte(b); });
                pump(600);
                actions++;
            }
        }
        return actions;
    }

    int mobTempFromName(String step) {
        int best = -1, len = 0;
        for (var e : mobNames.entrySet()) {
            if (step.contains(e.getValue()) && e.getValue().length() > len) { best = e.getKey(); len = e.getValue().length(); }
        }
        return best;
    }

    void loadMobs(Path names, Path mapMobs) throws IOException {
        for (String line : Files.readAllLines(names, StandardCharsets.UTF_8)) {
            String[] p = line.split("\t", 2);
            if (p.length == 2 && !p[1].isBlank()) mobNames.put(Integer.parseInt(p[0].trim()), p[1].trim());
        }
        Pattern mob = Pattern.compile("\\[(\\d+),\\d+,\\d+,\\d+,\\d+\\]");
        for (String line : Files.readAllLines(mapMobs, StandardCharsets.UTF_8)) {
            String[] p = line.split("\t", 2);
            if (p.length < 2) continue;
            Matcher m = mob.matcher(p[1]);
            while (m.find()) mobMaps.computeIfAbsent(Integer.parseInt(m.group(1)), k -> new TreeSet<>()).add(Integer.parseInt(p[0].trim()));
        }
    }

    void loadGraph(Path p) throws IOException {
        Pattern wp = Pattern.compile("\\[\"([^\"]*)\",(-?\\d+),(-?\\d+),(-?\\d+),(-?\\d+),(\\d+),(\\d+),(\\d+),(-?\\d+),(-?\\d+)\\]");
        for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
            String[] parts = line.split("\t", 2);
            if (parts.length < 2) continue;
            List<Wp> list = new ArrayList<>();
            Matcher m = wp.matcher(parts[1]);
            while (m.find()) {
                list.add(new Wp(m.group(1), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                        Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(8))));
            }
            graph.put(Integer.parseInt(parts[0].trim()), list);
        }
    }

    void run(String user, String pass, String name, int minutes) throws Exception {
        send(-27, null);
        pump(500);
        send(-29, o -> {
            o.writeByte(2); o.writeByte(4); o.writeByte(1); o.writeBoolean(false);
            o.writeInt(1024); o.writeInt(600); o.writeBoolean(true); o.writeBoolean(true);
            o.writeUTF("pc|2.4.0|playbot");
        });
        pump(1000);
        send(-29, o -> { o.writeByte(0); o.writeUTF(user); o.writeUTF(pass); });
        pump(4000);
        send(-38, null); // finish update
        pump(3000);
        if (wantCreateChar) {
            log("CREATE CHAR " + name);
            send(-28, o -> { o.writeByte(2); o.writeUTF(name); o.writeByte(0); o.writeByte(64); });
            pump(4000);
        }
        if (!inGame) {
            finding("Không vào được game sau login/tạo nhân vật. Thông báo cuối: " + lastNotice);
            return;
        }
        if (minutes == 0) {
            exploitChecks();
            return;
        }
        if (minutes == -2) {
            crawl(Integer.getInteger("bot.crawlMinutes", 15));
            return;
        }
        if (minutes < 0) { // admin regression: list bosses, then teleport via -91
            int start = mapId;
            send(44, o -> o.writeUTF("a"));
            pump(1500);
            for (int i = 0; i < 40 && mapId == start; i++) {
                int idx = i;
                send(-91, o -> o.writeByte(idx));
                pump(1000);
                if (mapId == start) { send(44, o -> o.writeUTF("a")); pump(1000); }
            }
            log(mapId != start ? "ADMIN boss teleport OK: map " + start + " -> " + mapId + " '" + mapName + "'"
                    : "ADMIN boss teleport FAILED: " + lastNotice);
            return;
        }
        long end = System.currentTimeMillis() + minutes * 60_000L;
        int stall = 0;
        while (System.currentTimeMillis() < end) {
            lastTask = taskId; lastIdx = taskIndex; lastCnt = taskCount;
            String label = taskId + "." + taskIndex + " " + subName();
            boolean known = doStep(0);
            pump(1500);
            if (stepAdvanced()) {
                stall = 0;
                if (taskId != lastTask || taskIndex != lastIdx) doneSteps.merge(label, 1, Integer::sum);
            } else if (++stall >= 4 || !known) {
                finding("Kẹt ở nhiệm vụ " + label + " (map " + mapId + "), thông báo cuối: '" + lastNotice.replace('\n', ' ')
                        + "', menu cuối: '" + lastMenu.replace('\n', ' ') + "'");
                return;
            }
        }
        log("Hết thời gian chơi " + minutes + " phút");
    }
}
