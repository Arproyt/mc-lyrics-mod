package dev.voxle.core.online;

import dev.voxle.core.Settings;
import dev.voxle.core.library.PlaylistImport;
import dev.voxle.core.lyrics.SongNames;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Public music catalogs that need no account. Deezer's API lists nearly every released song, with covers, artist
 * pictures and 30-second samples. Audius is an open platform whose artists allow whole songs to be streamed.
 */
public final class Catalog {
    public static final String DEEZER = "deezer", AUDIUS = "audius";

    public interface Callback<T> { void done(T value, String error); }

    public static final class Artist {
        public final String id, name, picture;
        public final long fans;
        Artist(String id, String name, String picture, long fans) { this.id = id; this.name = name; this.picture = picture; this.fans = fans; }
    }

    /** An album, playlist or artist whose songs are fetched when it is opened. */
    public static final class Group {
        /** Such as "album/123", as in the catalog's address. */
        public final String path;
        public volatile String title, subtitle, art;
        public final String kind;
        public volatile List<Track> tracks = Collections.emptyList();
        public volatile String status = "Loading songs";
        private volatile boolean asked;
        private volatile long retry;
        Group(String path, String kind, String title, String subtitle, String art) { this.path = path; this.kind = kind; this.title = title; this.subtitle = subtitle; this.art = art; }
    }

    public static final class Results {
        public final List<Track> tracks;
        public final List<Artist> artists;
        public final List<Group> albums;
        public final List<Group> playlists;
        Results(List<Track> t, List<Artist> a, List<Group> b, List<Group> p) { tracks = t; artists = a; albums = b; playlists = p; }
        public static final Results NONE = new Results(Collections.<Track>emptyList(), Collections.<Artist>emptyList(), Collections.<Group>emptyList(), Collections.<Group>emptyList());
        public boolean isEmpty() { return tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty(); }
    }

    private static final class Problem extends IOException { Problem(String m) { super(m); } }

    private final Settings settings;
    private final ExecutorService exec;
    private final String deezer, audius, itunes;
    private final Path pictureFile;
    private final File cache;
    private long nextCall;
    /** Addresses of artist pictures and covers by normalised name; an empty address means there is none. */
    private final Map<String, String> pictures = new ConcurrentHashMap<String, String>();
    private final Set<String> asked = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private volatile boolean dirty;
    private final Map<String, Results> searches = new ConcurrentHashMap<String, Results>();
    private final Map<String, Group> groups = new ConcurrentHashMap<String, Group>();

    public Catalog(Settings settings, ExecutorService exec, Path dataDir, String deezer, String audius, String itunes) {
        this.settings = settings;
        this.exec = exec;
        this.deezer = deezer;
        this.audius = audius;
        this.itunes = itunes;
        this.pictureFile = dataDir.resolve("pictures.json");
        this.cache = new File(System.getProperty("java.io.tmpdir"), "voxle-online");
        try {
            if (Files.isRegularFile(pictureFile) && System.currentTimeMillis() - Files.getLastModifiedTime(pictureFile).toMillis() < 30L * 86400000)
                for (Map.Entry<String, Object> e : Json.parseObject(Files2.read(pictureFile)).entrySet()) if (e.getValue() instanceof String && !((String) e.getValue()).isEmpty()) pictures.put(e.getKey(), (String) e.getValue());
        } catch (IOException | RuntimeException e) { Log.info("Picture list ignored: " + e.getMessage()); }
    }

    /** True for songs this class can turn into sound. */
    public static boolean streams(Track t) { return t != null && (t.provider.equals(DEEZER) || t.provider.equals(AUDIUS)); }
    /** True when only a short sample of the song can be played here. */
    public static boolean sample(Track t) { return t != null && t.provider.equals(DEEZER); }

    // ---- requests ----

    private Object ask(String url) throws IOException {
        for (int attempt = 0; ; attempt++) {
            long wait;
            synchronized (this) { long now = System.currentTimeMillis(); wait = Math.max(0, nextCall - now); nextCall = Math.max(now, nextCall) + 110; } // Deezer allows 50 calls in 5 seconds
            try { if (wait > 0) Thread.sleep(wait); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Stopped"); }
            Http.Response r = Http.get(url);
            if (!r.ok()) throw new IOException("Answered " + r.status);
            Object j = Json.parse(r.text());
            if (Json.get(j, "error") == null) return j;
            if (Json.num(j, 0, "error", "code") == 4 && attempt < 2) { synchronized (this) { nextCall = System.currentTimeMillis() + 2500; } continue; }
            throw new Problem(Json.num(j, 0, "error", "code") == 800 ? "That isn't available any more" : "The music catalog is busy. Try again in a moment");
        }
    }

    private static String explain(Exception e) {
        if (e instanceof Problem) return e.getMessage();
        Log.info("Catalog request failed: " + e);
        return "The online catalog can't be reached. Check your connection";
    }

    private void run(Runnable r) { if (!exec.isShutdown()) try { exec.execute(r); } catch (java.util.concurrent.RejectedExecutionException ignored) { /* closing */ } }

    private static String art(Object o, String name) {
        String s = Json.str(o, name + (name.equals("picture") ? "_xl" : "_big"));
        if (s == null) s = Json.str(o, name + "_medium");
        return s == null || s.contains("/" + (name.equals("picture") ? "artist" : "cover") + "//") ? null : s; // no picture: the address has an empty name
    }

    static Track track(Object o, String albumTitle, String albumArt) {
        if (Json.get(o, "id") == null || Json.str(o, "title") == null) return null;
        String art = art(Json.get(o, "album"), "cover"), album = Json.str(o, "album", "title");
        return new Track(DEEZER, String.valueOf((long) Json.num(o, 0, "id")), Json.str(o, "title"), Json.str(o, "artist", "name"), album == null ? albumTitle : album, (long) Json.num(o, 0, "duration") * 1000, art == null ? albumArt : art);
    }

    private static List<Track> tracks(List<?> l, String album, String art) {
        List<Track> r = new ArrayList<Track>();
        for (Object o : l) { Track t = track(o, album, art); if (t != null && !r.contains(t)) r.add(t); }
        return r;
    }

    private static Artist artist(Object o) { return Json.str(o, "name") == null ? null : new Artist(String.valueOf((long) Json.num(o, 0, "id")), Json.str(o, "name"), art(o, "picture"), (long) Json.num(o, 0, "nb_fan")); }

    /** Songs, artists, albums and playlists from the public catalog. */
    public void search(final String query, final Callback<Results> cb) {
        final String q = query.trim();
        Results known = searches.get(q);
        if (known != null) { cb.done(known, null); return; }
        run(() -> {
            try {
                Results first = new Results(tracks(Json.list(ask(deezer + "/search?" + Http.form("q", q, "limit", "40")), "data"), null, null), Collections.<Artist>emptyList(), Collections.<Group>emptyList(), Collections.<Group>emptyList());
                cb.done(first, null); // songs first; the rest follows
                List<Artist> artists = new ArrayList<Artist>();
                for (Object o : Json.list(ask(deezer + "/search/artist?" + Http.form("q", q, "limit", "8")), "data")) { Artist a = artist(o); if (a != null) { artists.add(a); if (a.picture != null) remember("a:" + key(a.name), a.picture); } }
                List<Group> albums = new ArrayList<Group>(), lists = new ArrayList<Group>();
                for (Object o : Json.list(ask(deezer + "/search/album?" + Http.form("q", q, "limit", "16")), "data")) albums.add(group("album/" + (long) Json.num(o, 0, "id"), "Album", Json.str(o, "title"), Json.str(o, "artist", "name"), art(o, "cover")));
                for (Object o : Json.list(ask(deezer + "/search/playlist?" + Http.form("q", q, "limit", "12")), "data")) lists.add(group("playlist/" + (long) Json.num(o, 0, "id"), "Playlist", Json.str(o, "title"), "By " + Json.str(o, "user", "name"), art(o, "picture")));
                Results all = new Results(first.tracks, artists, albums, lists);
                if (searches.size() > 80) searches.clear();
                searches.put(q, all);
                cb.done(all, null);
            } catch (IOException | RuntimeException e) { cb.done(null, explain(e)); }
        });
    }

    /** Whole songs their artists share for free. */
    public void searchFree(final String query, final Callback<List<Track>> cb) {
        run(() -> { try { cb.done(free(ask(audius + "/v1/tracks/search?" + Http.form("query", query.trim(), "limit", "30", "app_name", "Voxle"))), null); } catch (IOException | RuntimeException e) { cb.done(Collections.<Track>emptyList(), explain(e)); } });
    }

    private static List<Track> free(Object j) {
        List<Track> r = new ArrayList<Track>();
        for (Object o : Json.list(j, "data")) {
            if (Json.str(o, "id") == null || !Json.bool(o, true, "is_streamable") || !Json.bool(o, true, "access", "stream")) continue;
            String art = Json.str(o, "artwork", "480x480");
            r.add(new Track(AUDIUS, Json.str(o, "id"), Json.str(o, "title"), Json.str(o, "user", "name"), "", (long) Json.num(o, 0, "duration") * 1000, art != null && art.startsWith("https://") ? art : null));
        }
        return r;
    }

    // ---- groups ----

    private Group group(String path, String kind, String title, String subtitle, String art) {
        Group g = groups.get(path);
        if (g == null) groups.put(path, g = new Group(path, kind, title == null ? "" : title, subtitle == null ? "" : subtitle, art));
        else { if (title != null) g.title = title; if (art != null) g.art = art; }
        return g;
    }

    public Group open(Artist a) { return group("artist/" + a.id, "Artist", a.name, a.fans > 0 ? String.format(Locale.US, "%,d fans", a.fans) : "Artist", a.picture); }
    /** An artist known only by name. */
    public Group artist(String name) { return group("who/" + key(name), "Artist", name, "Artist", null); }
    public Group charts() { return group("chart/0", "Chart", "Top songs right now", "What everyone is playing", null); }
    /** Fresh songs by artists similar to one you know, or null while that artist is unknown. */
    public Group similar(String artistName) { final Group g = group("like/" + key(artistName), "Station", "More like " + artistName, "Songs you don't have yet", null); return g; }

    public Group album(String id) { return group("album/" + id, "Album", null, null, null); }
    public Group playlist(String id) { return group("playlist/" + id, "Playlist", null, null, null); }

    /** Fills a group in the background; safe to call every frame. */
    public void load(final Group g) {
        if (g.asked || exec.isShutdown() || System.currentTimeMillis() < g.retry) return;
        g.asked = true;
        run(() -> {
            try {
                String kind = g.path.substring(0, g.path.indexOf('/')), id = g.path.substring(kind.length() + 1);
                List<Track> l;
                if (kind.equals("who")) {
                    Artist a = match(g.title);
                    l = a == null ? new ArrayList<Track>() : tracks(Json.list(ask(deezer + "/artist/" + a.id + "/top?limit=50"), "data"), null, null);
                    if (a != null) { g.art = a.picture; if (a.fans > 0) g.subtitle = String.format(Locale.US, "%,d fans", a.fans); }
                } else if (kind.equals("artist")) l = tracks(Json.list(ask(deezer + "/artist/" + id + "/top?limit=50"), "data"), null, null);
                else if (kind.equals("chart")) l = tracks(Json.list(ask(deezer + "/chart/0/tracks?limit=60"), "data"), null, null);
                else if (kind.equals("like")) {
                    Artist a = match(g.title.substring("More like ".length()));
                    l = a == null ? new ArrayList<Track>() : tracks(Json.list(ask(deezer + "/artist/" + a.id + "/radio?limit=40"), "data"), null, null);
                    if (a != null) g.art = a.picture;
                } else {
                    Object j = ask(deezer + "/" + g.path);
                    boolean album = kind.equals("album");
                    if (Json.str(j, "title") != null) g.title = Json.str(j, "title");
                    if (g.subtitle.isEmpty()) g.subtitle = album ? Json.str(j, "artist", "name") : "Playlist";
                    String art = art(j, album ? "cover" : "picture");
                    if (art != null) g.art = art;
                    l = tracks(Json.list(j, "tracks", "data"), album ? g.title : null, album ? art : null);
                    int total = (int) Json.num(j, 0, "nb_tracks");
                    for (int from = l.size(); !album && from > 0 && from < Math.min(total, 2000); ) {
                        List<?> more = Json.list(ask(deezer + "/" + g.path + "/tracks?limit=100&index=" + from), "data");
                        if (more.isEmpty()) break;
                        from += more.size();
                        for (Track t : tracks(more, null, null)) if (!l.contains(t)) l.add(t);
                        g.tracks = Collections.unmodifiableList(new ArrayList<Track>(l));
                    }
                }
                g.tracks = Collections.unmodifiableList(l);
                g.status = l.isEmpty() ? "Nothing here right now" : "";
            } catch (IOException | RuntimeException e) { g.status = explain(e); g.asked = false; g.retry = System.currentTimeMillis() + 15000; }
        });
    }

    /** Songs of an Apple Music album, from Apple's public search service. */
    public void appleAlbum(final String id, final Callback<Group> cb) {
        run(() -> {
            try {
                Group g = new Group("apple/" + id, "Album", "", "", null);
                List<Track> l = new ArrayList<Track>();
                for (Object o : Json.list(ask(itunes + "/lookup?entity=song&limit=200&id=" + Http.enc(id)), "results")) {
                    if ("collection".equals(Json.str(o, "wrapperType"))) { g.title = Json.str(o, "collectionName"); g.subtitle = Json.str(o, "artistName"); }
                    else if ("track".equals(Json.str(o, "wrapperType"))) l.add(new Track(PlaylistImport.ONLINE, "q:" + Json.str(o, "artistName") + " " + Json.str(o, "trackName"), Json.str(o, "trackName"), Json.str(o, "artistName"), Json.str(o, "collectionName"), (long) Json.num(o, 0, "trackTimeMillis"), null));
                }
                g.tracks = l;
                cb.done(l.isEmpty() ? null : g, l.isEmpty() ? "Apple doesn't list that album" : null);
            } catch (IOException | RuntimeException e) { cb.done(null, explain(e)); }
        });
    }

    /** Fills a genre's page: what is popular, who makes it, and lists others have put together. */
    public void load(final Genre g) {
        if (g.asked || exec.isShutdown() || System.currentTimeMillis() < g.retry) return;
        g.asked = true;
        run(() -> {
            try {
                List<Track> l = new ArrayList<Track>();
                Map<String, Artist> who = new LinkedHashMap<String, Artist>();
                if (g.id > 0) l.addAll(tracks(Json.list(ask(deezer + "/chart/" + g.id + "/tracks?limit=100"), "data"), null, null));
                if (l.size() < 12) for (int from = 0; from < 200 && l.size() < 60; from += 100) { // styles without a chart: search, best known first
                    List<Object> found = new ArrayList<Object>(Json.list(ask(deezer + "/search?" + Http.form("q", g.query, "limit", "100", "index", String.valueOf(from))), "data"));
                    if (found.isEmpty()) break;
                    Collections.sort(found, (a, b) -> Double.compare(Json.num(b, 0, "rank"), Json.num(a, 0, "rank")));
                    for (Object o : found) {
                        Track t = track(o, null, null);
                        Artist a = artist(Json.get(o, "artist"));
                        if (t == null || !g.fits(t) || l.contains(t)) continue;
                        l.add(t);
                        if (a != null && a.picture != null && !who.containsKey(a.id)) who.put(a.id, a);
                    }
                }
                g.songs = Collections.unmodifiableList(l);
                g.status = l.isEmpty() ? "Nothing here right now" : "";
                if (g.id > 0) for (Object o : Json.list(ask(deezer + "/chart/" + g.id + "/artists?limit=20"), "data")) { Artist a = artist(o); if (a != null && a.picture != null) who.put(a.id, a); }
                g.artists = Collections.unmodifiableList(new ArrayList<Artist>(who.values()));
                List<Group> lists = new ArrayList<Group>(), albums = new ArrayList<Group>();
                for (Object o : Json.list(ask(deezer + "/search/playlist?" + Http.form("q", g.query, "limit", "40")), "data")) if (Json.num(o, 0, "nb_tracks") >= 20 && lists.size() < 18) lists.add(group("playlist/" + (long) Json.num(o, 0, "id"), "Playlist", Json.str(o, "title"), "By " + Json.str(o, "user", "name"), art(o, "picture")));
                g.playlists = Collections.unmodifiableList(lists);
                if (g.id > 0) for (Object o : Json.list(ask(deezer + "/chart/" + g.id + "/albums?limit=18"), "data")) albums.add(group("album/" + (long) Json.num(o, 0, "id"), "Album", Json.str(o, "title"), Json.str(o, "artist", "name"), art(o, "cover")));
                g.albums = Collections.unmodifiableList(albums);
                try { g.whole = free(ask(audius + (g.free != null ? "/v1/tracks/trending?" + Http.form("genre", g.free, "limit", "24", "app_name", "Voxle") : "/v1/tracks/search?" + Http.form("query", g.query, "limit", "24", "app_name", "Voxle")))); }
                catch (IOException | RuntimeException e) { /* the page is fine without them */ }
            } catch (IOException | RuntimeException e) { if (g.songs.isEmpty()) g.status = explain(e); g.asked = false; g.retry = System.currentTimeMillis() + 15000; }
        });
    }

    /** A genre's songs as something that can be opened and saved. */
    public Group songs(Genre g) {
        Group l = group("genre/" + key(g.name), "Songs", g.name, g.about, null);
        l.tracks = g.songs;
        l.status = g.status;
        l.asked = true;
        return l;
    }

    // ---- pictures ----

    static String key(String s) {
        String k = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
        return k.isEmpty() ? s.trim().toLowerCase(Locale.ROOT) : k;
    }

    private void remember(String k, String url) { if (!(url == null ? "" : url).equals(pictures.put(k, url == null ? "" : url))) dirty = true; }

    /** The catalog's artist of exactly this name; the best known one when several share it. */
    private Artist match(String name) throws IOException {
        Artist best = null;
        for (Object o : Json.list(ask(deezer + "/search/artist?" + Http.form("q", name, "limit", "10")), "data")) {
            Artist a = artist(o);
            if (a != null && key(a.name).equals(key(name)) && (best == null || a.fans > best.fans)) best = a;
        }
        return best;
    }

    /** Address of a real photo of the artist, or null while it is looked up or when there is none. */
    public String artistPicture(final String name) {
        if (!settings.onlinePictures || name == null || name.trim().isEmpty()) return null;
        final String k = "a:" + key(name), known = pictures.get(k);
        if (known != null) return known.isEmpty() ? null : known;
        if (System.currentTimeMillis() > quietUntil && asked.add(k)) run(() -> { try { Artist a = match(name); remember(k, a == null || a.fans < 500 ? null : a.picture); /* nearly unknown namesakes are usually somebody else */ } catch (IOException | RuntimeException e) { later(k, e); } });
        return null;
    }

    /**
     * Picture of whoever made a song. The song itself is looked up first, because its entry says exactly who that is;
     * only when nobody lists the song does the name have to do.
     */
    public String artistPicture(Track t) {
        if (t == null || !settings.onlinePictures) return null;
        String k = "w:" + key(t.artist + t.title), known = pictures.get(k);
        if (known == null) { song(t); return null; }
        if (!known.isEmpty()) return known;
        for (String n : SongNames.artists(t)) {
            String u = artistPicture(n);
            if (u != null) return u;
            if (!pictures.containsKey("a:" + key(n))) return null; // wait for the better name before trying the next
        }
        return null;
    }

    /** Address of a song's real cover, for files that carry none. */
    public String cover(final Track t) {
        if (!settings.onlinePictures || t == null) return null;
        String known = pictures.get("c:" + key(t.artist + t.title));
        if (known != null) return known.isEmpty() ? null : known;
        song(t);
        return null;
    }

    /** Finds a song's entry once, for its cover and its artist's picture. */
    private void song(final Track t) {
        final String name = key(t.artist + t.title), k = "c:" + name;
        if (System.currentTimeMillis() <= quietUntil || !asked.add(k)) return;
        run(() -> {
            try {
                String cover = null, face = null;
                for (String[] g : SongNames.pairs(t)) {
                    for (Object o : Json.list(ask(deezer + "/search?" + Http.form("q", "artist:\"" + g[0].replace("\"", "") + "\" track:\"" + g[1].replace("\"", "") + "\"", "limit", "6")), "data")) {
                        Track c = track(o, null, null);
                        if (c == null || !same(c.title, g[1]) || !same(c.artist, g[0])) continue;
                        if (cover == null) cover = c.artUrl;
                        if (face == null) face = art(Json.get(o, "artist"), "picture");
                    }
                    if (cover != null || face != null) break;
                }
                remember("w:" + name, face);
                remember(k, cover);
            } catch (IOException | RuntimeException e) { later(k, e); }
        });
    }

    /** A wrong picture is worse than none, so names have to agree, give or take a "(feat.)". */
    static boolean same(String a, String b) { String x = key(SongNames.clean(a)), y = key(SongNames.clean(b)); return x.equals(y) || Math.min(x.length(), y.length()) >= 4 && (x.startsWith(y) || y.startsWith(x)); }

    private void later(String k, Exception e) {
        long now = System.currentTimeMillis();
        if (now > quietUntil) { Log.info("Picture lookup failed, trying again in half a minute: " + e.getMessage()); quietUntil = now + 30000; } // offline: don't hammer or fill the log
        if (failures.size() > 400) return;
        failures.put(k, System.currentTimeMillis());
    }
    private volatile long quietUntil;
    private final Map<String, Long> failures = new ConcurrentHashMap<String, Long>();

    /** Call now and then: retries lookups that failed a while ago and saves new addresses. */
    public void maintain() {
        long now = System.currentTimeMillis();
        for (java.util.Iterator<Map.Entry<String, Long>> i = failures.entrySet().iterator(); i.hasNext();) { Map.Entry<String, Long> e = i.next(); if (now - e.getValue() > 30000) { asked.remove(e.getKey()); i.remove(); } }
        if (dirty) { dirty = false; run(this::save); }
    }

    private void save() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, String> e : pictures.entrySet()) if (m.size() < 6000 && !e.getValue().isEmpty()) m.put(e.getKey(), e.getValue());
        try { Files2.writeAtomic(pictureFile, Json.write(m)); } catch (IOException e) { Log.info("Picture list not saved: " + e.getMessage()); }
    }

    // ---- sound ----

    /** Loads a song's sound (or its sample) into a temporary file. */
    public void fetch(final Track t, final Callback<File> cb) {
        final File f = new File(cache, t.provider + "-" + t.uri.replaceAll("[^\\w-]", "") + ".mp3");
        if (f.isFile() && f.length() > 1000) { f.setLastModified(System.currentTimeMillis()); cb.done(f, null); return; }
        run(() -> {
            try {
                String url;
                if (t.provider.equals(DEEZER)) {
                    url = Json.str(ask(deezer + "/track/" + Http.enc(t.uri)), "preview"); // addresses expire, so ask each time
                    if (url == null || url.isEmpty()) throw new Problem("There's no sample of " + t.title);
                } else url = audius + "/v1/tracks/" + Http.enc(t.uri) + "/stream?app_name=Voxle";
                if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("No temporary folder");
                File part = File.createTempFile("part", ".tmp", cache);
                try {
                    Http.download(url, part, 90L << 20);
                    if (!part.renameTo(f) && !f.isFile()) throw new IOException("Could not keep the file");
                } finally { part.delete(); }
                trim(f);
                cb.done(f, null);
            } catch (IOException | RuntimeException e) { cb.done(null, e instanceof Problem ? e.getMessage() : t.title + " couldn't be loaded"); if (!(e instanceof Problem)) Log.info("Loading failed: " + e); }
        });
    }

    private void trim(File keep) {
        File[] all = cache.listFiles();
        if (all == null || all.length <= 16) return;
        java.util.Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 16; i < all.length; i++) if (!all[i].equals(keep)) all[i].delete();
    }

    public void close() {
        if (dirty) save();
        File[] all = cache.listFiles();
        if (all != null) for (File f : all) f.delete();
    }
}
