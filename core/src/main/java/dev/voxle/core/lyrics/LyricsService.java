package dev.voxle.core.lyrics;

import dev.voxle.core.audio.Voice;
import dev.voxle.core.library.AudioTags;
import dev.voxle.core.library.Library;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;

/**
 * Finds lyrics for the current track: a .lrc file next to the song, the user's lyrics folder, tags embedded in
 * the file, then (when allowed) LRCLIB. Results are cached on disk.
 */
public final class LyricsService {
    public enum State { IDLE, LOADING, READY, NOT_FOUND, OFFLINE }

    public static final class Result {
        public final Track track;
        public final State state;
        public final Lyrics lyrics;
        public final String source;
        /** The lyrics as they came, before missing word times were filled in. */
        private final Lyrics raw;
        Result(Track track, State state, Lyrics lyrics, String source) { this(track, state, lyrics, source, null); }
        Result(Track track, State state, Lyrics raw, String source, Voice voice) { this.track = track; this.state = state; this.raw = raw; this.lyrics = Timing.fill(raw, voice); this.source = source; this.voice = voice; }
        /** What the song sounds like, or null while that isn't known. */
        public final Voice voice;
    }

    private final Path userDir, cacheDir;
    private final ExecutorService net;
    private final String baseUrl;
    private volatile Result current = new Result(null, State.IDLE, Lyrics.NONE, "");

    public LyricsService(Path dataDir, ExecutorService net, String baseUrl) {
        this.userDir = dataDir.resolve("lyrics");
        this.cacheDir = dataDir.resolve("cache").resolve("lyrics");
        this.net = net;
        this.baseUrl = baseUrl;
    }

    public Path userDir() { return userDir; }
    public Result current() { return current; }

    /** Re-checks local/cached lyrics for the current track (e.g. after importing a dropped .lrc file). */
    public void reloadCurrent(boolean online) {
        Track t = current.track;
        if (t == null) return;
        ahead.remove(t.key() + online);
        asked = "";
        load(t, online);
    }

    /** Starts a lookup. {@code online} must be false when the track's provider forbids outside lyrics. */
    public void load(final Track t, final boolean online) {
        if (t == null) { current = new Result(null, State.IDLE, Lyrics.NONE, ""); return; }
        Result early = ahead.remove(t.key() + online);
        if (early != null) { current = early; return; } // looked up while the song before it was playing
        current = new Result(t, State.LOADING, Lyrics.NONE, "");
        net.execute(new Runnable() {
            @Override public void run() {
                if (!t.equals(current.track)) return; // the user already skipped on
                Result r;
                try { r = find(t, online); }
                catch (IOException e) { Log.info("Lyrics lookup failed: " + e); r = new Result(t, State.OFFLINE, Lyrics.NONE, ""); }
                catch (RuntimeException e) { Log.warn("Lyrics lookup failed", e); r = new Result(t, State.NOT_FOUND, Lyrics.NONE, ""); }
                if (t.equals(current.track)) current = r;
            }
        });
    }

    private final java.util.Map<String, Result> ahead = new java.util.concurrent.ConcurrentHashMap<String, Result>();
    private volatile String asked = "";

    /** Looks up the next song's lyrics early, so they are there from its first word. Safe to call often. */
    public void prepare(final Track t, final boolean online) {
        final String k = t.key() + online;
        if (k.equals(asked) || t.equals(current.track)) return;
        asked = k;
        net.execute(() -> {
            try { Result r = find(t, online); if (ahead.size() > 8) ahead.clear(); if (r.state == State.READY) ahead.put(k, r); }
            catch (IOException | RuntimeException e) { /* asked again when the song starts */ }
        });
    }

    /** Adds what was heard in the song itself, which sharpens guessed word times. */
    public void heard(Track t, Voice v) {
        Result r = current;
        if (v != null && t.equals(r.track) && r.state == State.READY && r.voice == null) current = new Result(t, r.state, r.raw, r.source, v);
    }

    private Result ready(Track t, Lyrics l, String source) { return new Result(t, State.READY, l, source); }

    private Result find(Track t, boolean online) throws IOException {
        Lyrics plain = null;
        if (t.provider.equals(Library.LOCAL)) {
            File f = new File(t.uri);
            String n = f.getName();
            int dot = n.lastIndexOf('.');
            String base = dot > 0 ? n.substring(0, dot) : n;
            File lrc = new File(f.getParentFile(), base + ".lrc");
            if (lrc.isFile()) {
                Lyrics l = LrcParser.parse(Files2.read(lrc.toPath()));
                if (!l.isEmpty()) return ready(t, l, "LRC file");
            }
            AudioTags tags = AudioTags.read(f, false);
            for (String s : new String[] {tags.syncedLyrics, tags.lyrics}) {
                if (s == null) continue;
                Lyrics l = LrcParser.parse(s);
                if (l.synced) return ready(t, l, "Embedded in file");
                if (!l.isEmpty()) plain = l;
            }
        }
        String name = Files2.safeName(t.artist + " - " + t.title);
        Path mine = userDir.resolve(name + ".lrc");
        if (Files.isRegularFile(mine)) {
            Lyrics l = LrcParser.parse(Files2.read(mine));
            if (!l.isEmpty()) return ready(t, l, "Your lyrics folder");
        }
        if (online && !t.title.isEmpty()) {
            Path cached = cacheDir.resolve(name + "-" + t.durationMs / 1000 + "-w.lrc"), older = cacheDir.resolve(name + "-" + t.durationMs / 1000 + ".lrc");
            String text = Files.isRegularFile(cached) ? Files2.read(cached) : null;
            if (text == null) {
                try { text = t.artist.isEmpty() ? null : fetch(t); }
                catch (IOException e) { // saved before word times existed: better than nothing without a connection
                    if (!Files.isRegularFile(older)) throw e;
                    return ready(t, LrcParser.parse(Files2.read(older)), "LRCLIB");
                }
                if (text == null || !text.contains("[")) {
                    String better = guess(t);
                    if (better != null) text = better;
                }
                if (text != null) Files2.writeAtomic(cached, text);
            }
            if (text != null) {
                Lyrics l = LrcParser.parse(text);
                if (l.synced || plain == null && !l.isEmpty()) return ready(t, l, text.startsWith("[re:") ? "Fitted" : "LRCLIB");
            }
        }
        if (plain != null) return ready(t, plain, "Embedded in file");
        return new Result(t, State.NOT_FOUND, Lyrics.NONE, "");
    }

    /**
     * Uploads are often named after the channel, with the real artist in the title, and many are slowed down or
     * sped up. This looks for the original song and stretches its lyrics to the length of this version.
     */
    private String guess(Track t) throws IOException {
        if (t.durationMs <= 0 || SongNames.voiceless(t)) return null;
        SongNames.Speed speed = SongNames.speed(t);
        double usual = speed == SongNames.Speed.SLOWED ? 1.2 : speed == SongNames.Speed.FASTER ? 0.82 : 1;
        for (String[] g : SongNames.guesses(t)) {
            Http.Response r = Http.get(baseUrl + "/api/search?" + Http.form("track_name", g[1], "artist_name", g[0]));
            if (!r.ok()) throw new IOException("LRCLIB answered " + r.status);
            Object list = Json.parse(r.text());
            String best = null;
            double factor = 1, closest = 9;
            for (Object o : list instanceof Iterable ? (Iterable<?>) list : Arrays.asList()) {
                String s = lrc(o);
                double length = Json.num(o, 0, "duration") * 1000;
                if (s == null || s.isEmpty() || length < 1000) continue;
                double f = t.durationMs / length;
                boolean fits = speed == SongNames.Speed.NORMAL ? Math.abs(t.durationMs - length) <= 2500 : speed == SongNames.Speed.SLOWED ? f > 1.02 && f < 1.75 : f > 0.55 && f < 0.98;
                double off = Math.abs(Math.log(f / usual));
                if (fits && off < closest) { closest = off; best = s; factor = f; }
            }
            if (best != null) return speed == SongNames.Speed.NORMAL ? best : LrcParser.stretch(best, factor);
        }
        return null;
    }

    /** The best timing an entry offers: by word where there is one, otherwise by line. */
    private static String lrc(Object o) { String w = WordSync.toLrc(Json.str(o, "lyricsfile")); return w != null ? w : Json.str(o, "syncedLyrics"); }

    /** Returns LRC or plain text, or null when LRCLIB has nothing suitable. */
    private String fetch(Track t) throws IOException {
        String q = Http.form("track_name", t.title, "artist_name", t.artist);
        if (t.durationMs > 0) {
            String exact = q + (t.album.isEmpty() ? "" : "&" + Http.form("album_name", t.album)) + "&duration=" + Math.round(t.durationMs / 1000.0);
            Http.Response r = Http.get(baseUrl + "/api/get?" + exact);
            if (r.ok()) {
                String s = lrc(Json.parse(r.text()));
                if (s != null && !s.isEmpty()) return s;
            } else if (r.status != 404) throw new IOException("LRCLIB answered " + r.status);
        }
        Http.Response r = Http.get(baseUrl + "/api/search?" + q);
        if (!r.ok()) throw new IOException("LRCLIB answered " + r.status);
        String plain = null, lines = null;
        Object list = Json.parse(r.text());
        for (Object o : list instanceof Iterable ? (Iterable<?>) list : Arrays.asList()) {
            // A different cut of the song would drift, so require a close duration match.
            if (t.durationMs > 0 && Math.abs(Json.num(o, 0, "duration") * 1000 - t.durationMs) > 2500) continue;
            String s = lrc(o);
            if (s != null && s.indexOf('<') >= 0) return s; // timed word by word
            if (lines == null && s != null && !s.isEmpty()) lines = s;
            if (plain == null) plain = Json.str(o, "plainLyrics");
        }
        if (lines != null) return lines;
        return plain == null || plain.isEmpty() ? null : plain;
    }
}
