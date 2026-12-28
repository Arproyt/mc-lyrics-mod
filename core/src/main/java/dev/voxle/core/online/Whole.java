package dev.voxle.core.online;

import dev.voxle.core.lyrics.SongNames;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Finds the official YouTube page of a song without a key, from open databases that link the two: MusicBrainz knows
 * the exact recording by its ISRC, Wikidata and TheAudioDB know official videos. Nothing is read from YouTube itself.
 */
public final class Whole {
    public interface Callback { void done(String videoId); }

    private final ExecutorService exec;
    private final String deezer, musicbrainz, wikidata, audiodb;
    private final Path file;
    private final Map<String, String> known = new ConcurrentHashMap<String, String>();
    private long nextBrainz;

    public Whole(ExecutorService exec, Path dataDir, String deezer, String musicbrainz, String wikidata, String audiodb) {
        this.exec = exec;
        this.deezer = deezer;
        this.musicbrainz = musicbrainz;
        this.wikidata = wikidata;
        this.audiodb = audiodb;
        this.file = dataDir.resolve("whole-songs.json");
        try {
            if (Files.isRegularFile(file)) for (Map.Entry<String, Object> e : Json.parseObject(Files2.read(file)).entrySet()) if (id(String.valueOf(e.getValue()))) known.put(e.getKey(), (String) e.getValue());
        } catch (IOException | RuntimeException e) { Log.info("Song links ignored: " + e.getMessage()); }
    }

    private static boolean id(String s) { return s != null && s.matches("[\\w-]{11}"); }

    /** Answers with a video's id, or null when nobody has linked this song yet. */
    public void find(final Track t, final Callback cb) {
        final String k = Catalog.key(t.artist + t.title);
        String v = known.get(k);
        if (v != null) { cb.done(v); return; }
        if (exec.isShutdown()) return;
        exec.execute(() -> {
            String found = null;
            for (int source = 0; source < 3 && found == null; source++) {
                try { found = source == 0 ? recording(t) : source == 1 ? wikidata(t) : audiodb(t); }
                catch (IOException | RuntimeException e) { Log.info("Song link lookup " + source + " failed: " + e.getMessage()); }
                if (!id(found)) found = null;
            }
            if (found != null) { known.put(k, found); save(); }
            cb.done(found);
        });
    }

    private Object ask(String url) throws IOException {
        Http.Response r = Http.get(url);
        if (r.status == 404) return new LinkedHashMap<String, Object>();
        if (!r.ok()) throw new IOException("Answered " + r.status);
        return Json.parse(r.text());
    }

    /** The recording itself, so its length and lyrics match. */
    private String recording(Track t) throws IOException {
        if (!t.provider.equals(Catalog.DEEZER)) return null;
        String isrc = Json.str(ask(deezer + "/track/" + Http.enc(t.uri)), "isrc");
        if (isrc == null || !isrc.matches("[A-Za-z0-9]{12}")) return null;
        long wait;
        synchronized (this) { long now = System.currentTimeMillis(); wait = Math.max(0, nextBrainz - now); nextBrainz = Math.max(now, nextBrainz) + 1100; } // MusicBrainz asks for one call a second
        try { if (wait > 0) Thread.sleep(wait); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        String music = null, any = null;
        for (Object r : Json.list(ask(musicbrainz + "/ws/2/isrc/" + isrc + "?inc=url-rels&fmt=json"), "recordings")) for (Object l : Json.list(r, "relations")) {
            String u = Json.str(l, "url", "resource");
            if (u == null || Json.bool(l, false, "ended")) continue;
            String v = YouTube.videoId(u);
            if (v == null) continue;
            if (u.contains("music.youtube.com")) music = v; else if (any == null) any = v;
        }
        return music != null ? music : any;
    }

    /** The official video. Both the title and the artist have to agree, and the video closest in length wins. */
    private String wikidata(Track t) throws IOException {
        String title = SongNames.clean(t.title);
        Object hits = ask(wikidata + "/w/api.php?action=query&list=search&format=json&srlimit=6&srsearch=" + Http.enc(title + " " + t.artist + " haswbstatement:P1651"));
        StringBuilder ids = new StringBuilder();
        for (Object o : Json.list(hits, "query", "search")) { String q = Json.str(o, "title"); if (q != null && q.matches("Q\\d+")) ids.append(ids.length() > 0 ? "|" : "").append(q); }
        if (ids.length() == 0) return null;
        Object all = Json.get(ask(wikidata + "/w/api.php?action=wbgetentities&format=json&languages=en&props=labels%7Cdescriptions%7Cclaims&ids=" + Http.enc(ids.toString())), "entities");
        String best = null;
        double closest = 90;
        if (all instanceof Map) for (Object e : ((Map<?, ?>) all).values()) {
            String label = Json.str(e, "labels", "en", "value"), about = Json.str(e, "descriptions", "en", "value");
            if (label == null || about == null || !Catalog.same(label, title) || !Catalog.key(about).contains(Catalog.key(t.artist))) continue;
            for (Object c : Json.list(e, "claims", "P1651")) {
                String v = Json.str(c, "mainsnak", "datavalue", "value");
                List<?> length = Json.list(c, "qualifiers", "P2047");
                String amount = length.isEmpty() ? null : Json.str(length.get(0), "datavalue", "value", "amount");
                double off = 60;
                if (amount != null && t.durationMs > 0) try { off = Math.abs(Double.parseDouble(amount) - t.durationMs / 1000.0); } catch (NumberFormatException x) { /* keep the default */ }
                if (id(v) && off < closest) { closest = off; best = v; }
            }
        }
        return best;
    }

    private String audiodb(Track t) throws IOException {
        for (Object o : Json.list(ask(audiodb + "/api/v1/json/123/searchtrack.php?" + Http.form("s", t.artist, "t", SongNames.clean(t.title))), "track")) {
            String u = Json.str(o, "strMusicVid"), a = Json.str(o, "strArtist"), n = Json.str(o, "strTrack");
            if (u != null && a != null && n != null && Catalog.same(a, t.artist) && Catalog.same(n, t.title)) return YouTube.videoId(u);
        }
        return null;
    }

    private synchronized void save() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, String> e : known.entrySet()) if (m.size() < 4000) m.put(e.getKey(), e.getValue());
        try { Files2.writeAtomic(file, Json.write(m)); } catch (IOException e) { Log.info("Song links not saved: " + e.getMessage()); }
    }
}
