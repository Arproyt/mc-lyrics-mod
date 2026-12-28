package dev.voxle.core.provider;

import dev.voxle.core.Settings;
import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Remote control for the user's own Spotify app through the official Web API. Audio always plays in Spotify;
 * nothing here streams or decodes Spotify content. Controls need Spotify Premium.
 */
public final class SpotifyProvider implements MusicProvider {
    public static final String ID = "spotify";
    public enum Connection { DISCONNECTED, CONNECTING, CONNECTED }

    public static final class RemotePlaylist {
        public final String id, uri, name, owner, artUrl;
        public final int count;
        RemotePlaylist(String id, String uri, String name, String owner, String artUrl, int count) { this.id = id; this.uri = uri; this.name = name; this.owner = owner; this.artUrl = artUrl; this.count = count; }
    }

    public interface Browser { void open(String url); }
    public interface Callback<T> { void done(T value, String error); }

    private interface Job { void run() throws IOException; }

    private final Settings settings;
    private final LocalProvider.Messages messages;
    private final SpotifyAuth auth;
    private final String api;
    private final Browser browser;
    private final ScheduledExecutorService exec;
    private final ScheduledExecutorService loginExec;
    private ScheduledFuture<?> poll;

    private volatile Connection connection = Connection.DISCONNECTED;
    private volatile String status = "Not connected";
    private volatile boolean active;
    private volatile PlayState state = PlayState.IDLE;
    private volatile double basePosition;
    private volatile long baseNanos;
    private volatile String device = "";
    private volatile List<RemotePlaylist> playlists = Collections.emptyList();
    private long blockedUntil;
    /** After a command, ignore polls that were answered before Spotify caught up. */
    private volatile long settleUntil;

    public SpotifyProvider(Settings settings, LocalProvider.Messages messages, Path tokenFile, Browser browser, String accountsUrl, String apiUrl) {
        this.settings = settings;
        this.messages = messages;
        this.browser = browser;
        this.api = apiUrl;
        this.auth = new SpotifyAuth(accountsUrl, tokenFile);
        exec = thread("Voxle Spotify");
        loginExec = thread("Voxle Spotify Login");
        if (auth.loggedIn()) {
            connection = Connection.CONNECTED;
            status = "Connected";
            job(new Job() { @Override public void run() throws IOException { loadPlaylists(); } });
        }
    }

    private static ScheduledExecutorService thread(final String name) {
        return Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, name); t.setDaemon(true); return t; }
        });
    }

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Spotify"; }
    /** Spotify's developer policy (section III.5) forbids combining its content with lyrics from another service. */
    @Override public boolean allowsOutsideLyrics() { return false; }
    @Override public PlayState state() { return state; }
    public Connection connection() { return connection; }
    public String status() { return status; }
    public String device() { return device; }
    public List<RemotePlaylist> playlists() { return playlists; }
    public String redirectUri() { return SpotifyAuth.REDIRECT; }

    @Override public double positionMs() {
        PlayState s = state;
        double p = basePosition + (s.playing ? (System.nanoTime() - baseNanos) / 1e6 : 0);
        return s.durationMs > 0 ? Math.min(p, s.durationMs) : p;
    }

    private void anchor(double ms) { basePosition = ms; baseNanos = System.nanoTime(); }

    // ---- connection ----

    public void connect() {
        final String id = settings.spotifyClientId.trim();
        if (!id.matches("[0-9a-fA-F]{32}")) { messages.show("Paste your 32-character Spotify Client ID first"); return; }
        if (connection == Connection.CONNECTING) return;
        connection = Connection.CONNECTING;
        status = "Waiting for you to approve in the browser";
        loginExec.execute(new Runnable() {
            @Override public void run() {
                try {
                    auth.login(id, browser);
                    connection = Connection.CONNECTED;
                    status = "Connected";
                    messages.show("Spotify connected");
                    job(new Job() { @Override public void run() throws IOException { loadPlaylists(); refresh(); } });
                } catch (IOException | RuntimeException e) {
                    connection = auth.loggedIn() ? Connection.CONNECTED : Connection.DISCONNECTED;
                    status = e.getMessage() == null ? "Login failed" : e.getMessage();
                    messages.show(status);
                }
            }
        });
    }

    public void cancelConnect() { auth.cancelLogin(); }

    public void disconnect() {
        auth.logout();
        connection = Connection.DISCONNECTED;
        status = "Not connected";
        playlists = Collections.emptyList();
        state = PlayState.IDLE;
    }

    @Override public synchronized void setActive(boolean on) {
        active = on;
        if (poll != null) { poll.cancel(false); poll = null; }
        if (!on) {
            if (state.playing) pause();
            return;
        }
        poll = exec.scheduleWithFixedDelay(new Runnable() {
            @Override public void run() { if (connection == Connection.CONNECTED) attempt(new Job() { @Override public void run() throws IOException { refresh(); } }); }
        }, 0, 3, TimeUnit.SECONDS);
    }

    private void job(final Job j) {
        try { exec.execute(new Runnable() { @Override public void run() { attempt(j); } }); }
        catch (RejectedExecutionException ignored) { /* shutting down */ }
    }

    private void attempt(Job j) {
        if (System.currentTimeMillis() < blockedUntil) return;
        try { j.run(); }
        catch (SpotifyAuth.LoginException e) {
            connection = Connection.DISCONNECTED;
            status = e.getMessage();
            state = PlayState.IDLE;
            messages.show(status);
        } catch (IOException e) {
            Log.info("Spotify request failed: " + e);
            status = "Spotify can't be reached right now";
        } catch (RuntimeException e) { Log.warn("Spotify request failed", e); }
    }

    /** Sends a request. Returns null after telling the user about a problem they can act on. */
    private Http.Response call(String method, String path, Object body) throws IOException {
        Http.Response r = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            Map<String, String> h = new LinkedHashMap<String, String>();
            h.put("Authorization", "Bearer " + auth.accessToken(attempt > 0));
            if (body != null) h.put("Content-Type", "application/json");
            r = Http.request(method, api + path, h, body == null ? null : Json.write(body).getBytes(StandardCharsets.UTF_8));
            if (r.status != 401) break;
        }
        if (r.ok()) { if (connection == Connection.CONNECTED) status = "Connected"; return r; }
        if (r.status == 429) {
            int wait = Math.max(5, r.retryAfterSeconds);
            blockedUntil = System.currentTimeMillis() + wait * 1000L;
            status = "Spotify asked the mod to slow down; retrying in " + wait + " s";
            return null;
        }
        String reason = "", message = "";
        try { Object j = Json.parse(r.text()); reason = Json.str(j, "error", "reason") + ""; message = Json.str(j, "error", "message") + ""; } catch (IllegalArgumentException ignored) { /* no JSON body */ }
        if (reason.equals("PREMIUM_REQUIRED") || r.status == 403 && message.toLowerCase(java.util.Locale.ROOT).contains("premium")) messages.show("Spotify only allows this with Premium");
        else if (r.status == 404 && path.startsWith("/me/player")) messages.show("Open Spotify on your computer or phone, then try again");
        else if (r.status == 403) messages.show(method.equals("GET") ? "Spotify doesn't share this with third-party apps" : "Spotify didn't allow that right now");
        else throw new IOException("Spotify answered " + r.status + " " + message);
        return null;
    }

    // ---- reading ----

    private static String image(List<?> images) {
        String best = null;
        double bestW = 0;
        for (Object o : images) {
            double w = Json.num(o, 1, "width");
            if (best == null || w > bestW) { best = Json.str(o, "url"); bestW = w; }
        }
        return best;
    }

    static Track track(Object t) {
        if (Json.str(t, "uri") == null) return null;
        StringBuilder a = new StringBuilder();
        for (Object o : Json.list(t, "artists")) a.append(a.length() > 0 ? ", " : "").append(Json.str(o, "name"));
        boolean episode = "episode".equals(Json.str(t, "type"));
        String album = episode ? Json.str(t, "show", "name") : Json.str(t, "album", "name");
        List<?> art = episode ? Json.list(t, "images") : Json.list(t, "album", "images");
        return new Track(ID, Json.str(t, "uri"), Json.str(t, "name"), a.length() == 0 && album != null ? album : a.toString(), album, (long) Json.num(t, 0, "duration_ms"), image(art));
    }

    private void refresh() throws IOException {
        long sent = System.nanoTime();
        boolean settling = System.nanoTime() < settleUntil;
        Http.Response r = call("GET", "/me/player", null);
        if (r == null || settling) return;
        if (r.status == 204 || r.body.length == 0) { state = PlayState.IDLE; device = ""; status = "Connected, but Spotify isn't open on any device"; return; }
        Object j = Json.parse(r.text());
        Track t = track(Json.get(j, "item"));
        String rep = Json.str(j, "repeat_state");
        boolean playing = Json.bool(j, false, "is_playing");
        device = Json.str(j, "device", "name") == null ? "" : Json.str(j, "device", "name");
        double p = Json.num(j, 0, "progress_ms") + (playing ? (System.nanoTime() - sent) / 2e6 : 0);
        boolean same = t != null && t.equals(state.track) && playing == state.playing;
        // Small disagreements are network jitter; correcting them would make lyrics stutter.
        if (!same || Math.abs(p - positionMs()) > 250) anchor(p);
        state = new PlayState(t, playing && t != null, t == null ? 0 : t.durationMs, Json.bool(j, false, "shuffle_state"),
            "track".equals(rep) ? RepeatMode.ONE : "context".equals(rep) ? RepeatMode.ALL : RepeatMode.OFF,
            (float) Json.num(j, 100, "device", "volume_percent") / 100, true, Json.bool(j, true, "device", "supports_volume"), true);
    }

    private void loadPlaylists() throws IOException {
        List<RemotePlaylist> l = new ArrayList<RemotePlaylist>();
        for (int off = 0; off < 200; off += 50) {
            Http.Response r = call("GET", "/me/playlists?limit=50&offset=" + off, null);
            if (r == null) return;
            Object j = Json.parse(r.text());
            for (Object o : Json.list(j, "items")) {
                if (Json.str(o, "id") == null) continue;
                // "tracks" was renamed to "items" in the February 2026 API; accept both.
                int count = (int) Json.num(o, Json.num(o, 0, "tracks", "total"), "items", "total");
                l.add(new RemotePlaylist(Json.str(o, "id"), Json.str(o, "uri"), Json.str(o, "name"), Json.str(o, "owner", "display_name"), image(Json.list(o, "images")), count));
            }
            if (Json.get(j, "next") == null) break;
        }
        for (String id : settings.spotifyPlaylists.split(",")) { // added by link, so not in the user's own list
            boolean have = id.isEmpty();
            for (RemotePlaylist p : l) have |= p.id.equals(id);
            if (have) continue;
            Http.Response r = call("GET", "/playlists/" + Http.enc(id), null);
            if (r == null) continue;
            Object o = Json.parse(r.text());
            l.add(0, new RemotePlaylist(id, Json.str(o, "uri"), Json.str(o, "name"), Json.str(o, "owner", "display_name"), image(Json.list(o, "images")), (int) Json.num(o, Json.num(o, 0, "tracks", "total"), "items", "total")));
        }
        playlists = Collections.unmodifiableList(l);
    }

    /** Adds a playlist by its id. It loads now when connected, otherwise as soon as Spotify is. */
    public void link(String id, final Callback<RemotePlaylist> then) {
        if (!Arrays.asList(settings.spotifyPlaylists.split(",")).contains(id)) { settings.spotifyPlaylists = settings.spotifyPlaylists.isEmpty() ? id : settings.spotifyPlaylists + "," + id; settings.changed(); }
        if (connection != Connection.CONNECTED) return;
        final String want = id;
        job(new Job() {
            @Override public void run() throws IOException {
                loadPlaylists();
                for (RemotePlaylist p : playlists) if (p.id.equals(want)) { then.done(p, null); return; }
                then.done(null, "Spotify didn't share that playlist. Private ones can't be read");
            }
        });
    }

    public boolean linked(String id) { return Arrays.asList(settings.spotifyPlaylists.split(",")).contains(id); }

    public void unlink(String id) {
        java.util.List<String> l = new ArrayList<String>(Arrays.asList(settings.spotifyPlaylists.split(",")));
        l.remove(id);
        StringBuilder b = new StringBuilder();
        for (String s : l) if (!s.isEmpty()) b.append(b.length() > 0 ? "," : "").append(s);
        settings.spotifyPlaylists = b.toString();
        settings.changed();
        List<RemotePlaylist> left = new ArrayList<RemotePlaylist>();
        for (RemotePlaylist p : playlists) if (!p.id.equals(id)) left.add(p);
        playlists = Collections.unmodifiableList(left);
    }

    public void playlistTracks(final RemotePlaylist p, final Callback<List<Track>> cb) {
        job(new Job() {
            @Override public void run() throws IOException {
                List<Track> l = new ArrayList<Track>();
                try {
                    for (int off = 0; off < 2000; off += 50) {
                        Http.Response r = call("GET", "/playlists/" + Http.enc(p.id) + "/items?limit=50&offset=" + off, null);
                        if (r == null) { cb.done(l, "Spotify didn't share this playlist's songs"); return; }
                        Object j = Json.parse(r.text());
                        for (Object o : Json.list(j, "items")) {
                            Object item = Json.get(o, "item");
                            Track t = track(item != null ? item : Json.get(o, "track"));
                            if (t != null) l.add(t);
                        }
                        if (Json.get(j, "next") == null) break;
                    }
                    cb.done(l, null);
                } catch (IOException e) { cb.done(l, "Spotify can't be reached right now"); throw e; }
            }
        });
    }

    public void search(final String query, final Callback<List<Track>> cb) {
        job(new Job() {
            @Override public void run() throws IOException {
                try {
                    Http.Response r = call("GET", "/search?" + Http.form("type", "track", "limit", "10", "q", query), null); // 10 is Spotify's maximum
                    List<Track> l = new ArrayList<Track>();
                    if (r != null) for (Object o : Json.list(Json.parse(r.text()), "tracks", "items")) { Track t = track(o); if (t != null) l.add(t); }
                    cb.done(l, r == null ? "Search isn't available right now" : null);
                } catch (IOException e) { cb.done(Collections.<Track>emptyList(), "Spotify can't be reached right now"); throw e; }
            }
        });
    }

    // ---- control ----

    private void command(final String method, final String path, final Object body) {
        settleUntil = System.nanoTime() + 1000000000L;
        job(new Job() { @Override public void run() throws IOException { call(method, path, body); } });
        try {
            exec.schedule(new Runnable() { @Override public void run() { attempt(new Job() { @Override public void run() throws IOException { settleUntil = 0; refresh(); } }); } }, 700, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) { /* shutting down */ }
    }

    private void optimistic(boolean playing, boolean shuffle, RepeatMode repeat, float volume) {
        PlayState s = state;
        double p = positionMs();
        state = new PlayState(s.track, playing, s.durationMs, shuffle, repeat, volume, s.canSeek, s.canSetVolume, s.canSetModes);
        anchor(p);
    }

    /** Plays tracks in order starting at {@code index}. A context (playlist) keeps Spotify's own queue intact. */
    public void playTracks(List<Track> tracks, int index, String contextUri) {
        final Map<String, Object> body = new LinkedHashMap<String, Object>();
        if (contextUri != null) {
            body.put("context_uri", contextUri);
            body.put("offset", Collections.singletonMap("uri", tracks.get(index).uri));
        } else {
            List<Object> uris = new ArrayList<Object>();
            for (int i = index; i < Math.min(tracks.size(), index + 50); i++) uris.add(tracks.get(i).uri);
            body.put("uris", uris);
        }
        settleUntil = System.nanoTime() + 1500000000L;
        job(new Job() {
            @Override public void run() throws IOException {
                String dev = "";
                if (device.isEmpty()) { // nothing active: wake the first available device
                    Http.Response r = call("GET", "/me/player/devices", null);
                    if (r == null) return;
                    for (Object o : Json.list(Json.parse(r.text()), "devices"))
                        if (!Json.bool(o, false, "is_restricted") && Json.str(o, "id") != null) { dev = "?device_id=" + Http.enc(Json.str(o, "id")); break; }
                    if (dev.isEmpty()) { messages.show("Open Spotify on your computer or phone, then try again"); return; }
                }
                call("PUT", "/me/player/play" + dev, body);
                try { Thread.sleep(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                settleUntil = 0;
                refresh();
            }
        });
    }

    @Override public void play() { PlayState s = state; optimistic(true, s.shuffle, s.repeat, s.volume); command("PUT", "/me/player/play", null); }
    @Override public void pause() { PlayState s = state; optimistic(false, s.shuffle, s.repeat, s.volume); command("PUT", "/me/player/pause", null); }
    @Override public void next() { command("POST", "/me/player/next", null); }
    @Override public void previous() { if (positionMs() > 3000) seek(0); else command("POST", "/me/player/previous", null); }
    @Override public void seek(long ms) { anchor(ms); command("PUT", "/me/player/seek?position_ms=" + ms, null); }
    @Override public void setShuffle(boolean on) { PlayState s = state; optimistic(s.playing, on, s.repeat, s.volume); command("PUT", "/me/player/shuffle?state=" + on, null); }

    @Override public void setRepeat(RepeatMode m) {
        PlayState s = state;
        optimistic(s.playing, s.shuffle, m, s.volume);
        command("PUT", "/me/player/repeat?state=" + (m == RepeatMode.ONE ? "track" : m == RepeatMode.ALL ? "context" : "off"), null);
    }

    private ScheduledFuture<?> volumeSend;

    @Override public synchronized void setVolume(float v) {
        final float vol = Math.max(0, Math.min(1, v));
        PlayState s = state;
        optimistic(s.playing, s.shuffle, s.repeat, vol);
        settleUntil = System.nanoTime() + 1500000000L;
        if (volumeSend != null) volumeSend.cancel(false); // while dragging, send only the final value
        try { volumeSend = exec.schedule(new Runnable() { @Override public void run() { command("PUT", "/me/player/volume?volume_percent=" + Math.round(vol * 100), null); } }, 200, TimeUnit.MILLISECONDS); }
        catch (RejectedExecutionException ignored) { /* shutting down */ }
    }

    @Override public void close() {
        auth.cancelLogin();
        exec.shutdownNow();
        loginExec.shutdownNow();
    }
}
