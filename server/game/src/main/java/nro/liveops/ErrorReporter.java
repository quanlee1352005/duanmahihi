package nro.liveops;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.log4j.AppenderSkeleton;
import org.apache.log4j.Level;
import org.apache.log4j.Logger;
import org.apache.log4j.spi.LoggingEvent;
import org.json.JSONObject;

/**
 * Sends ERROR-level log4j events (every Log.error call) and uncaught exceptions to the dashboard as SERVER_ERROR.
 * One fingerprint is sent at most once per 10 s; repeats in between are counted and sent with the next one,
 * so an error loop cannot flood the telemetry queue and push heartbeats out.
 * shortcut: e.printStackTrace() goes straight to System.err and is not captured; switch those call sites to Log.error to see them.
 */
final class ErrorReporter extends AppenderSkeleton {

    private static final long THROTTLE_MS = 10_000;
    private static final int MAX_FINGERPRINTS = 2_000;
    private static final int MAX_FRAMES = 30;
    private static final int MAX_STACK_CHARS = 4_000;

    /** Per fingerprint: when it was last sent, repeats not sent yet, and the last payload (to send those repeats). */
    private static final class Slot {
        long sentAt;
        long pending;
        JSONObject last;
    }

    private static final Map<String, Slot> SEEN = new ConcurrentHashMap<>();
    private static ErrorReporter installed;

    static synchronized void install() {
        if (installed != null) {
            return;
        }
        installed = new ErrorReporter();
        installed.setName("liveops");
        installed.setThreshold(Level.ERROR);
        Logger.getRootLogger().addAppender(installed);
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            report("uncaught", "Uncaught exception in thread " + t.getName(), e, t.getName(), null);
            if (previous != null) {
                previous.uncaughtException(t, e);
            } else {
                e.printStackTrace();
            }
        });
    }

    static synchronized void uninstall() {
        if (installed != null) {
            Logger.getRootLogger().removeAppender(installed);
            installed = null;
        }
    }

    @Override
    protected void append(LoggingEvent e) {
        if (!e.getLevel().isGreaterOrEqual(Level.ERROR)) {
            return;
        }
        Throwable t = e.getThrowableInformation() == null ? null : e.getThrowableInformation().getThrowable();
        report("log", String.valueOf(e.getRenderedMessage()), t, e.getThreadName(), e.getLoggerName());
    }

    static void report(String source, String message, Throwable t, String thread, String logger) {
        try {
            if (!Telemetry.gI().enabled()) {
                return;
            }
            String fp = fingerprint(message, t, logger);
            long now = System.currentTimeMillis();
            if (SEEN.size() > MAX_FINGERPRINTS) {
                SEEN.clear();
            }
            Slot s = SEEN.computeIfAbsent(fp, k -> new Slot());
            JSONObject payload = new JSONObject()
                    .put("fingerprint", fp)
                    .put("source", source)
                    .put("message", cut(message, 500))
                    .put("thread", cut(thread, 64))
                    .put("logger", logger == null ? JSONObject.NULL : cut(logger, 128))
                    .put("exception", t == null ? JSONObject.NULL : t.getClass().getName())
                    .put("stack", t == null ? JSONObject.NULL : stack(t));
            synchronized (s) {
                s.last = payload;
                if (now - s.sentAt < THROTTLE_MS) {
                    s.pending++;
                    return;
                }
                payload.put("count", 1 + s.pending);
                s.sentAt = now;
                s.pending = 0;
            }
            Telemetry.gI().onError(payload);
        } catch (Throwable ignored) {
            // never let error reporting break the code that logged the error
        }
    }

    /** Sends the repeats still held back for fingerprints that went quiet. Called from the heartbeat tick. */
    static void flush() {
        long now = System.currentTimeMillis();
        for (Slot s : SEEN.values()) {
            JSONObject payload = null;
            synchronized (s) {
                if (s.pending > 0 && now - s.sentAt >= THROTTLE_MS) {
                    payload = new JSONObject(s.last.toString()).put("count", s.pending);
                    s.sentAt = now;
                    s.pending = 0;
                }
            }
            if (payload != null) {
                Telemetry.gI().onError(payload);
            }
        }
    }

    /** Same error, same fingerprint: exception class + first game frame, or the message with numbers masked. */
    static String fingerprint(String message, Throwable t, String logger) {
        String key;
        if (t != null) {
            StackTraceElement top = null;
            for (StackTraceElement f : t.getStackTrace()) {
                if (f.getClassName().startsWith("nro.")) {
                    top = f;
                    break;
                }
            }
            if (top == null && t.getStackTrace().length > 0) {
                top = t.getStackTrace()[0];
            }
            key = t.getClass().getName() + "@" + (top == null ? "?" : top.getClassName() + "." + top.getMethodName() + ":" + top.getLineNumber());
        } else {
            key = (logger == null ? "" : logger) + "|" + String.valueOf(message).replaceAll("\\d+", "#");
            key = cut(key, 200);
        }
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                sb.append(String.format("%02x", h[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(key.hashCode());
        }
    }

    private static String stack(Throwable t) {
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        for (Throwable c = t; c != null && depth < 5; c = c.getCause(), depth++) {
            sb.append(depth == 0 ? "" : "Caused by: ").append(c).append('\n');
            StackTraceElement[] frames = c.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, MAX_FRAMES); i++) {
                sb.append("\tat ").append(frames[i]).append('\n');
            }
            if (frames.length > MAX_FRAMES) {
                sb.append("\t... ").append(frames.length - MAX_FRAMES).append(" more\n");
            }
            if (c.getCause() == c) {
                break;
            }
        }
        return cut(sb.toString(), MAX_STACK_CHARS);
    }

    private static String cut(String s, int max) {
        return s == null ? "" : (s.length() <= max ? s : s.substring(0, max));
    }

    @Override
    public void close() {
    }

    @Override
    public boolean requiresLayout() {
        return false;
    }
}
