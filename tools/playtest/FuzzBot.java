import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.*;

/**
 * Sends every command id (-128..127) with an empty and a short random payload,
 * once before login and once in game, and checks the server still answers.
 * Server-side exceptions are read from the server logs afterwards.
 *
 * Run: java FuzzBot.java <user> <pass> <logFile>
 */
public class FuzzBot {
    // commands a client never sends or that only reset the connection
    static final Set<Integer> SKIP = Set.of(-27);

    Socket s;
    DataInputStream in;
    DataOutputStream out;
    volatile int received;
    volatile boolean inGame;
    final PrintWriter log;

    FuzzBot(String logFile) throws IOException {
        log = new PrintWriter(new OutputStreamWriter(new FileOutputStream(logFile), StandardCharsets.UTF_8), true);
    }

    void log(String m) { log.println(LocalTime.now().withNano(0) + " " + m); }

    void connect() throws IOException {
        s = new Socket("127.0.0.1", 14445);
        s.setSoTimeout(0);
        in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
        out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
        received = 0;
        inGame = false;
        Thread t = new Thread(() -> {
            try {
                Set<Integer> big = Set.of(-32, -66, -74, 11, -67, -87, 66);
                while (true) {
                    int cmd = in.readByte();
                    int size = big.contains(cmd)
                            ? ((in.readByte() + 128) & 255) | ((in.readByte() + 128) & 255) << 8 | ((in.readByte() + 128) & 255) << 16
                            : in.readUnsignedShort();
                    in.readFully(new byte[size]);
                    received++;
                    if (cmd == -24) inGame = true;
                }
            } catch (IOException e) { /* closed */ }
        });
        t.setDaemon(true);
        t.start();
        send(-27, new byte[0]);
        sleep(300);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(bo);
        d.writeByte(2); d.writeByte(4); d.writeByte(1); d.writeBoolean(false);
        d.writeInt(1024); d.writeInt(600); d.writeBoolean(true); d.writeBoolean(true);
        d.writeUTF("pc|2.4.0|fuzz");
        send(-29, bo.toByteArray());
        sleep(500);
    }

    void login(String user, String pass) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(bo);
        d.writeByte(0); d.writeUTF(user); d.writeUTF(pass);
        send(-29, bo.toByteArray());
        sleep(3000);
        send(-38, new byte[0]);
        sleep(3000);
        send(-39, new byte[0]);
        send(-28, new byte[]{13});
        sleep(1000);
    }

    void send(int cmd, byte[] d) throws IOException {
        out.writeByte(cmd);
        out.writeShort(d.length);
        out.write(d);
        out.flush();
    }

    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { } }

    /** Server still processes this session if a client-ok (-28 13) yields any reply. */
    boolean alive() {
        try {
            int before = received;
            send(-28, new byte[]{13});
            for (int i = 0; i < 20 && received == before; i++) sleep(100);
            return received > before;
        } catch (IOException e) {
            return false;
        }
    }

    void round(String phase, boolean ingame, String user, String pass) throws IOException {
        Random r = new Random(42);
        connect();
        if (ingame) {
            login(user, pass);
            if (!inGame) { log(phase + ": could not enter game, abort phase"); return; }
        }
        log("=== " + phase + " start");
        for (int cmd = -128; cmd <= 127; cmd++) {
            if (SKIP.contains(cmd)) continue;
            for (int variant = 0; variant < 2; variant++) {
                byte[] payload = new byte[variant == 0 ? 0 : 6];
                r.nextBytes(payload);
                try {
                    send(cmd, payload);
                } catch (IOException e) {
                    log(phase + " cmd " + cmd + " v" + variant + ": socket closed by server");
                    sleep(2500);
                    connect();
                    if (ingame) login(user, pass);
                    continue;
                }
                sleep(40);
            }
            if (ingame && cmd % 16 == 0 && !alive()) {
                log(phase + " after cmd " + cmd + ": session no longer answers, reconnecting");
                sleep(2500);
                connect();
                login(user, pass);
            }
        }
        log("=== " + phase + " done, session alive=" + alive());
        s.close();
    }

    public static void main(String[] a) throws Exception {
        FuzzBot f = new FuzzBot(a[2]);
        f.round("pre-login", false, null, null);
        sleep(3000);
        f.round("in-game", true, a[0], a[1]);
        f.log("FINISHED");
    }
}
