package dev.voxle.core.online;

import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shows the current song on the user's Discord profile through the desktop app's local connection. */
public final class Discord {
    /** A byte pipe to Discord. */
    public interface Pipe extends Closeable {
        void write(byte[] b) throws IOException;
        void readFully(byte[] b) throws IOException;
    }

    public interface Connector { Pipe connect() throws IOException; }

    public static final class Song {
        final String title, artist, album, artUrl;
        final long startMs, endMs;
        public Song(String title, String artist, String album, String artUrl, long startMs, long endMs) { this.title = title; this.artist = artist; this.album = album; this.artUrl = artUrl; this.startMs = startMs; this.endMs = endMs; }

        boolean same(Song o) { return o != null && o.title.equals(title) && o.artist.equals(artist) && Math.abs(o.startMs - startMs) < 2500; }
    }

    private static final long GAP_MS = 4000; // Discord accepts five updates per twenty seconds

    private final Connector connector;
    private final Thread thread;
    private final Object lock = new Object();
    private String appId;
    private Song wanted;
    private boolean closed;
    private volatile String status = "Off";

    public Discord(Connector connector) {
        this.connector = connector;
        thread = new Thread(new Runnable() { @Override public void run() { loop(); } }, "Voxle Discord");
        thread.setDaemon(true);
        thread.start();
    }

    public String status() { return status; }

    /** Sets what to show. A null app id disconnects; a null song clears the status. Returns immediately. */
    public void show(String app, Song song) {
        synchronized (lock) {
            appId = app;
            wanted = song;
            lock.notifyAll();
        }
    }

    public void close() {
        synchronized (lock) { closed = true; lock.notifyAll(); }
        thread.interrupt();
    }

    private void loop() {
        Pipe pipe = null;
        String connected = null;
        Song sent = null;
        long lastSend = 0, retryAt = 0;
        while (true) {
            String app;
            Song song;
            synchronized (lock) {
                if (closed) break;
                app = appId;
                song = wanted;
            }
            try {
                long now = System.currentTimeMillis();
                if (pipe != null && !connected.equals(app)) { pipe.close(); pipe = null; sent = null; }
                if (app == null) status = "Off";
                else if (pipe == null && now >= retryAt) {
                    pipe = connector.connect();
                    connected = app;
                    Map<String, Object> hello = new LinkedHashMap<String, Object>();
                    hello.put("v", 1);
                    hello.put("client_id", app);
                    String answer = exchange(pipe, 0, hello);
                    if (!answer.contains("READY")) throw new IOException(answer.contains("4000") || answer.contains("nvalid") ? "Discord doesn't know that Application ID" : "Discord refused the connection");
                    status = "Connected";
                    sent = null;
                    lastSend = 0;
                }
                if (pipe != null && now - lastSend >= GAP_MS && (song == null ? sent != null : !song.same(sent))) {
                    exchange(pipe, 1, activity(song));
                    sent = song;
                    lastSend = now;
                }
            } catch (IOException e) {
                status = e.getMessage() != null && e.getMessage().startsWith("Discord ") ? e.getMessage() : "Discord isn't running";
                if (pipe != null) try { pipe.close(); } catch (IOException ignored) { /* gone */ }
                pipe = null;
                retryAt = System.currentTimeMillis() + 15000;
            } catch (RuntimeException e) { Log.warn("Discord status failed", e); retryAt = System.currentTimeMillis() + 60000; }
            synchronized (lock) {
                try { if (!closed) lock.wait(1000); } catch (InterruptedException e) { break; }
            }
        }
        if (pipe != null) try { pipe.close(); } catch (IOException ignored) { /* Discord clears the status when the pipe closes */ }
    }

    private static String clip(String s) { return s.length() > 128 ? s.substring(0, 127) + "…" : s.length() < 2 ? s + "  " : s; } // Discord wants 2 to 128 characters

    static Map<String, Object> activity(Song s) {
        Map<String, Object> args = new LinkedHashMap<String, Object>(), m = new LinkedHashMap<String, Object>();
        args.put("pid", pid());
        if (s != null) {
            Map<String, Object> a = new LinkedHashMap<String, Object>();
            a.put("type", 2); // listening
            a.put("status_display_type", 2); // the song, not the app, in the member list
            a.put("details", clip(s.title));
            if (!s.artist.isEmpty()) a.put("state", clip(s.artist));
            Map<String, Object> time = new LinkedHashMap<String, Object>();
            time.put("start", s.startMs);
            if (s.endMs > s.startMs) time.put("end", s.endMs);
            a.put("timestamps", time);
            Map<String, Object> art = new LinkedHashMap<String, Object>();
            art.put("large_image", s.artUrl != null ? s.artUrl : "logo");
            if (!s.album.isEmpty()) art.put("large_text", clip(s.album));
            a.put("assets", art);
            args.put("activity", a);
        }
        m.put("cmd", "SET_ACTIVITY");
        m.put("args", args);
        m.put("nonce", java.util.UUID.randomUUID().toString());
        return m;
    }

    private static int pid() {
        String n = ManagementFactory.getRuntimeMXBean().getName();
        try { return Integer.parseInt(n.substring(0, n.indexOf('@'))); } catch (RuntimeException e) { return 0; }
    }

    /** Sends one frame and waits for the reply: opcode and length as little-endian ints, then JSON. */
    private static String exchange(Pipe p, int op, Object body) throws IOException {
        byte[] b = Json.write(body).getBytes(StandardCharsets.UTF_8);
        p.write(ByteBuffer.allocate(8 + b.length).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(b.length).put(b).array());
        for (int i = 0; i < 8; i++) {
            byte[] h = new byte[8];
            p.readFully(h);
            ByteBuffer q = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            int code = q.getInt(), n = q.getInt();
            if (n < 0 || n > 1 << 20) throw new IOException("Unexpected data");
            byte[] d = new byte[n];
            p.readFully(d);
            if (code == 3) { p.write(ByteBuffer.allocate(8 + n).order(ByteOrder.LITTLE_ENDIAN).putInt(4).putInt(n).put(d).array()); continue; } // ping
            return new String(d, StandardCharsets.UTF_8);
        }
        throw new IOException("No answer");
    }

    /** Windows named pipes open like files. Other systems need Java 16 sockets, which 1.8.9 can't rely on. */
    public static final Connector WINDOWS = new Connector() {
        @Override public Pipe connect() throws IOException {
            if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows")) throw new IOException("Discord status only works on Windows for now");
            for (int i = 0; i < 10; i++) {
                final RandomAccessFile f;
                try { f = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw"); } catch (IOException e) { continue; }
                return new Pipe() {
                    @Override public void write(byte[] b) throws IOException { f.write(b); }
                    @Override public void readFully(byte[] b) throws IOException { f.readFully(b); }
                    @Override public void close() throws IOException { f.close(); }
                };
            }
            throw new IOException("Discord isn't running");
        }
    };
}
