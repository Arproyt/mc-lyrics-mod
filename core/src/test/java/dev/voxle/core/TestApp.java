package dev.voxle.core;

import dev.voxle.core.audio.PcmSink;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Shared fixtures: a headless platform, a fake audio device and generated songs. */
public final class TestApp {
    private TestApp() {}

    /** Behaves like a sound card: accepts data in real time, or instantly when {@code speed} is 0. */
    public static final class FakeSink implements PcmSink {
        public final ByteArrayOutputStream data = new ByteArrayOutputStream();
        public final List<Integer> opened = new ArrayList<Integer>();
        public volatile boolean open;
        public volatile boolean overlapping;
        private volatile Thread writer;
        private final double speed;
        private long written, startNanos;
        private int rate;

        public FakeSink(double speed) { this.speed = speed; }
        @Override public void open(int r) { rate = r; opened.add(r); open = true; written = 0; startNanos = System.nanoTime(); }
        private long heard() { return speed == 0 ? written : (long) ((System.nanoTime() - startNanos) / 1e9 * rate * speed); }
        @Override public void write(byte[] d, int n) {
            if (writer != null) overlapping = true;
            writer = Thread.currentThread();
            if (heard() > written) { startNanos = System.nanoTime() - (speed == 0 ? 0 : (long) (written / (rate * speed) * 1e9)); }
            synchronized (data) { data.write(d, 0, n); }
            written += n / 4;
            while (open && queuedFrames() > rate / 8) try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            writer = null;
        }
        @Override public long queuedFrames() { return Math.max(0, written - heard()); }
        @Override public void flush() { written = 0; startNanos = System.nanoTime(); }
        @Override public void close() { open = false; }
        public int size() { synchronized (data) { return data.size(); } }
        public byte[] bytes() { synchronized (data) { return data.toByteArray(); } }
    }

    public static Platform platform(final Path dir) {
        try { // test songs are short
            Files.createDirectories(dir);
            if (!Files.exists(dir.resolve("settings.json"))) Files.write(dir.resolve("settings.json"), "{\"minSeconds\":0}".getBytes());
        } catch (IOException e) { throw new IllegalStateException(e); }
        return new Platform() {
            @Override public Path dataDir() { return dir; }
            @Override public void openUrl(String url) {}
            @Override public void openFolder(Path folder) {}
            @Override public String clipboard() { return ""; }
            @Override public List<? extends KeyBind> keyBinds() {
                List<KeyBind> l = new ArrayList<KeyBind>();
                String[][] k = {{"Open music player", "M"}, {"Toggle Sky Lyrics", "K"}, {"Hide or show lyrics", "J"}, {"Position lyrics", "O"}, {"Hidden mode", "H"}, {"Play or pause", "Keypad 5"}, {"Next song", "Keypad 6"}};
                for (final String[] b : k) l.add(new KeyBind() {
                    @Override public String label() { return b[0]; }
                    @Override public String boundKey() { return b[1]; }
                    @Override public void rebind() {}
                    @Override public boolean isListening() { return false; }
                });
                return l;
            }
        };
    }

    public static Voxle.Endpoints offline(Path dir) {
        Voxle.Endpoints e = new Voxle.Endpoints();
        e.lrclib = e.spotifyApi = e.spotifyAccounts = "http://127.0.0.1:9"; // nothing listens here
        e.secretsDir = dir.resolve("secrets");
        e.oldSecretsDir = dir.resolve("old-secrets");
        e.youtubeApi = e.youtubeSite = e.deezer = e.audius = e.itunes = e.musicbrainz = e.wikidata = e.audiodb = "http://127.0.0.1:9";
        e.discord = () -> { throw new IOException("offline"); };
        e.home = dir.resolve("home").toFile();
        return e;
    }

    /** Writes a 16-bit stereo WAV holding a sine tone. */
    public static void wav(Path p, double seconds, int rate, double hz) throws IOException {
        int n = (int) (seconds * rate);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + n * 4).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 2).putInt(rate).putInt(rate * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes(StandardCharsets.US_ASCII)).putInt(n * 4);
        for (int i = 0; i < n; i++) { short v = (short) (Math.sin(2 * Math.PI * hz * i / rate) * 12000); b.putShort(v).putShort(v); }
        Files.createDirectories(p.getParent());
        Files.write(p, b.array());
    }

    public interface Check { boolean ok(); }

    public static void await(String what, long timeoutMs, Check c) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!c.ok()) {
            if (System.currentTimeMillis() > end) throw new AssertionError("Timed out waiting for " + what);
            Thread.sleep(4);
        }
    }
}
