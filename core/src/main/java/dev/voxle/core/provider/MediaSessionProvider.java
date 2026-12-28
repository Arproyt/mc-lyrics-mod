package dev.voxle.core.provider;

import dev.voxle.core.Settings;
import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Follows and controls whichever desktop player is using Windows' own media controls (the ones behind the
 * keyboard media keys). This is how Liner is supported: it has no public API, so the mod talks to Windows,
 * never to Liner's servers or files. Off until the user enables it. Windows 10 1809 or newer.
 */
public final class MediaSessionProvider implements MusicProvider {
    public static final String ID = "session";

    public interface ArtStore { void put(String key, byte[] image); }

    private final Settings settings;
    private final LocalProvider.Messages messages;
    private final ArtStore art;
    private volatile Process process;
    private volatile PlayState state = PlayState.IDLE;
    private volatile String status = "Off";
    private volatile String app = "";
    private volatile List<String> apps = Collections.emptyList();
    private volatile double basePosition;
    private volatile long baseNanos;
    private volatile double rate = 1;
    private volatile long settleUntil;

    public MediaSessionProvider(Settings settings, LocalProvider.Messages messages, ArtStore art) {
        this.settings = settings;
        this.messages = messages;
        this.art = art;
    }

    public static boolean supported() { return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"); }

    @Override public String id() { return ID; }
    @Override public String displayName() { return app.isEmpty() ? "Desktop player" : prettyApp(app); }
    @Override public boolean allowsOutsideLyrics() { return true; }
    @Override public PlayState state() { return state; }
    public String status() { return status; }
    public List<String> apps() { return apps; }

    /** "SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify" and "Liner.exe" become "Spotify" and "Liner". */
    public static String prettyApp(String id) {
        String s = id.substring(id.lastIndexOf('!') + 1);
        s = s.substring(Math.max(s.lastIndexOf('\\'), s.lastIndexOf('/')) + 1).replaceFirst("(?i)\\.exe$", "");
        s = s.substring(s.lastIndexOf('.') + 1);
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Override public double positionMs() {
        PlayState s = state;
        double p = basePosition + (s.playing ? (System.nanoTime() - baseNanos) / 1e6 * rate : 0);
        return s.durationMs > 0 ? Math.min(p, s.durationMs) : p;
    }

    @Override public synchronized void setActive(boolean on) {
        if (!on) { if (state.playing) send("pause"); stop(); return; }
        if (process != null || !settings.mediaSessionEnabled) return;
        if (!supported()) { status = "Only available on Windows"; return; }
        try (InputStream in = MediaSessionProvider.class.getResourceAsStream("/voxle/media-session.ps1")) {
            StringBuilder script = new StringBuilder();
            for (String line : new String(Http.readAll(in, 100000), StandardCharsets.UTF_8).split("\\r?\\n"))
                if (!line.trim().startsWith("#") && !line.trim().isEmpty()) script.append(line.trim()).append(' ');
            final Process p = new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", script.toString()).start();
            process = p;
            status = "Starting";
            reader("Voxle Media Session", p.getInputStream(), p, true);
            reader("Voxle Media Session Errors", p.getErrorStream(), p, false);
            if (!settings.mediaSessionApp.isEmpty()) send("app " + settings.mediaSessionApp);
        } catch (IOException e) {
            Log.warn("Could not start the Windows media helper", e);
            status = "Could not start the Windows media helper";
        }
    }

    private void reader(String name, final InputStream in, final Process p, final boolean output) {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    int logged = 0;
                    while ((line = r.readLine()) != null) {
                        if (output) { if (line.startsWith("{")) accept(line); }
                        else if (logged++ < 10 && !line.trim().isEmpty()) Log.info("Windows media helper: " + line);
                    }
                } catch (IOException ignored) { /* process ended */ }
                if (output && process == p) {
                    process = null;
                    state = PlayState.IDLE;
                    status = "The Windows media helper stopped";
                }
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    /** Handles one status line from the helper. */
    void accept(String line) {
        Object j;
        try { j = Json.parse(line); } catch (IllegalArgumentException e) { return; }
        List<String> seen = new ArrayList<String>();
        for (Object o : Json.list(j, "apps")) if (o instanceof String) seen.add((String) o);
        apps = seen;
        String id = Json.str(j, "app");
        if (id == null || Json.str(j, "title") == null || Json.str(j, "title").isEmpty()) {
            state = PlayState.IDLE;
            app = id == null ? "" : id;
            status = "No player is using Windows media controls";
            return;
        }
        app = id;
        status = "Following " + prettyApp(id);
        String title = Json.str(j, "title"), artist = Json.str(j, "artist");
        String uri = id + "|" + artist + "|" + title;
        String artKey = "session:" + uri;
        String img = Json.str(j, "art");
        if (img != null && !img.isEmpty()) try { art.put(artKey, Base64.getDecoder().decode(img)); } catch (IllegalArgumentException ignored) { /* bad image */ }
        long dur = (long) Json.num(j, 0, "duration");
        boolean playing = Json.bool(j, false, "playing");
        if (System.nanoTime() < settleUntil) return;
        Track t = new Track(ID, uri, title, artist, Json.str(j, "album"), dur, artKey);
        double p = Json.num(j, 0, "position"), speed = Json.num(j, 1, "rate"), age = System.currentTimeMillis() - Json.num(j, System.currentTimeMillis(), "at");
        speed = speed > 0.2 && speed < 4 ? speed : 1;
        if (playing && age > 0 && age < 4000) p += age * speed; // fetching a cover can hold a report up
        double off = p - positionMs();
        boolean same = t.equals(state.track) && playing == state.playing;
        // Small differences are taken out gently, so the words never drift behind the song and never jump either.
        if (!same || speed != rate || Math.abs(off) > 140) { rate = speed; basePosition = p; baseNanos = System.nanoTime(); }
        else { double now = positionMs() + off * 0.3; basePosition = now; baseNanos = System.nanoTime(); }
        state = new PlayState(t, playing, dur, false, RepeatMode.OFF, 1, Json.bool(j, false, "canSeek"), false, false);
    }

    private synchronized void send(String command) {
        Process p = process;
        if (p == null) return;
        try {
            OutputStream o = p.getOutputStream();
            o.write((command.replaceAll("[\\r\\n]", " ") + "\n").getBytes(StandardCharsets.UTF_8));
            o.flush();
        } catch (IOException e) { Log.info("Windows media helper is not responding"); }
    }

    private synchronized void stop() {
        final Process p = process;
        process = null;
        state = PlayState.IDLE;
        status = settings.mediaSessionEnabled ? "Idle" : "Off";
        if (p == null) return;
        try { p.getOutputStream().close(); } catch (IOException ignored) { /* already gone */ }
        // It ends by itself once it has passed on the last command; this is for when it doesn't.
        Thread t = new Thread(() -> { try { if (!p.waitFor(2500, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroy(); } catch (InterruptedException e) { p.destroy(); } }, "Voxle Media Session End");
        t.setDaemon(true);
        t.start();
    }

    /** Chooses which player to follow; empty follows whichever Windows considers current. */
    public void follow(String appId) {
        settings.mediaSessionApp = appId;
        settings.changed();
        send("app " + appId);
    }

    private void optimistic(boolean playing, double pos) {
        PlayState s = state;
        basePosition = pos;
        baseNanos = System.nanoTime();
        settleUntil = System.nanoTime() + 700000000L;
        state = new PlayState(s.track, playing, s.durationMs, false, RepeatMode.OFF, 1, s.canSeek, false, false);
    }

    @Override public void play() { if (state.track != null) { optimistic(true, positionMs()); send("play"); } }
    @Override public void pause() { if (state.track != null) { optimistic(false, positionMs()); send("pause"); } }
    @Override public void next() { send("next"); }
    @Override public void previous() { send("previous"); }
    @Override public void seek(long ms) { if (state.canSeek) { optimistic(state.playing, ms); send("seek " + ms); } }
    @Override public void setVolume(float v) { messages.show("Change the volume in " + displayName()); }
    @Override public void setShuffle(boolean on) { messages.show("Change shuffle in " + displayName()); }
    @Override public void setRepeat(RepeatMode m) { messages.show("Change repeat in " + displayName()); }
    @Override public void close() { stop(); }
}
