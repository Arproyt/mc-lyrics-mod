package dev.voxle.core.library;

import dev.voxle.core.audio.Decoders;
import dev.voxle.core.audio.PcmSource;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

/**
 * Local tracks, playlists, favourites and history. State is held in immutable snapshots, so the UI can read
 * without locking; writes are synchronized and persisted on a background thread.
 */
public final class Library {
    public static final String LOCAL = "local";
    private static final int MAX_RECENT = 60;

    private static final class Entry {
        final Track track;
        final long modified;
        Entry(Track track, long modified) { this.track = track; this.modified = modified; }
    }

    private final Path file;
    private final Path defaultFolder;
    private final ExecutorService io;
    private Map<String, Entry> scanned = new HashMap<String, Entry>();
    private volatile List<Track> tracks = Collections.emptyList();
    private volatile List<Playlist> playlists = Collections.emptyList();
    private volatile List<Track> favorites = Collections.emptyList();
    private volatile List<Track> recent = Collections.emptyList();
    private volatile List<String> folders = Collections.emptyList();
    /** Finished listens per track key. */
    private volatile Map<String, Integer> plays = Collections.emptyMap();
    /** Remembers details of tracks that were played, so non-local ones can be shown too. */
    private volatile List<Track> newest = Collections.emptyList();
    private volatile boolean scanning;
    /** Files and folders the user took out of the library. */
    private volatile List<String> hidden = Collections.emptyList();
    /** Lyric timing corrections per track key, in milliseconds. */
    private volatile Map<String, Integer> offsets = Collections.emptyMap();
    private volatile int minSeconds = 30;
    private volatile boolean skipEffects = true;
    private volatile int skipped;
    private boolean savePending;

    public Library(Path dataDir, ExecutorService io) {
        this.file = dataDir.resolve("library.json");
        this.defaultFolder = dataDir.resolve("music");
        this.io = io;
        load();
    }

    public Path defaultFolder() { return defaultFolder; }
    public List<Track> tracks() { return tracks; }
    public List<Playlist> playlists() { return playlists; }
    public List<Track> favorites() { return favorites; }
    public List<Track> recent() { return recent; }
    public List<String> folders() { return folders; }
    public boolean isScanning() { return scanning; }
    public boolean isFavorite(Track t) { return favorites.contains(t); }

    /** How many sound files the filter below currently leaves out. */
    public int skipped() { return skipped; }
    public List<String> hidden() { return hidden; }

    /** Leaves out clips shorter than {@code seconds} and folders of sound effects. */
    public void filter(int seconds, boolean effects) {
        if (seconds == minSeconds && effects == skipEffects) return;
        boolean again = effects != skipEffects;
        minSeconds = seconds;
        skipEffects = effects;
        if (again) rescan(); else refresh();
    }

    /** Hides a file, or everything in a folder. Nothing on disk is touched. */
    public synchronized void hide(String path) {
        List<String> l = new ArrayList<String>(hidden);
        if (!l.contains(path)) l.add(path);
        hidden = l;
        refresh();
        changed();
    }

    public synchronized void unhideAll() { hidden = Collections.emptyList(); refresh(); changed(); }

    public int lyricOffset(Track t) { Integer n = t == null ? null : offsets.get(t.key()); return n == null ? 0 : n; }

    public synchronized void setLyricOffset(Track t, int ms) {
        Map<String, Integer> m = new HashMap<String, Integer>(offsets);
        if (ms == 0) m.remove(t.key()); else m.put(t.key(), ms);
        offsets = m;
        changed();
    }

    private synchronized void refresh() {
        tracks = sorted(scanned);
        newest = newestOf(scanned);
    }

    private boolean shown(Track t) {
        if (t.durationMs > 0 && t.durationMs < minSeconds * 1000L) return false;
        for (String h : hidden) if (t.uri.equals(h) || t.uri.startsWith(h) && t.uri.length() > h.length() && (t.uri.charAt(h.length()) == '/' || t.uri.charAt(h.length()) == '\\')) return false;
        return true;
    }

    public Playlist playlist(String id) {
        for (Playlist p : playlists) if (p.id.equals(id)) return p;
        return null;
    }

    // ---- persistence ----

    private static List<Track> tracksOf(List<?> json) {
        List<Track> l = new ArrayList<Track>();
        for (Object o : json) { Track t = Track.fromJson(o); if (t != null) l.add(t); }
        return l;
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            Map<String, Object> m = Json.parseObject(Files2.read(file));
            List<String> f = new ArrayList<String>();
            for (Object o : Json.list(m, "folders")) if (o instanceof String) f.add((String) o);
            folders = f;
            List<String> hid = new ArrayList<String>();
            for (Object o : Json.list(m, "hidden")) if (o instanceof String) hid.add((String) o);
            hidden = hid;
            favorites = tracksOf(Json.list(m, "favorites"));
            recent = tracksOf(Json.list(m, "recent"));
            List<Playlist> pl = new ArrayList<Playlist>();
            for (Object o : Json.list(m, "playlists")) {
                String id = Json.str(o, "id"), name = Json.str(o, "name");
                if (id != null && name != null) pl.add(new Playlist(id, name, tracksOf(Json.list(o, "tracks"))));
            }
            playlists = pl;
            plays = numbers(m.get("plays"));
            offsets = numbers(m.get("lyricOffsets"));
            for (Object o : Json.list(m, "tracks")) {
                Track t = Track.fromJson(o);
                if (t != null) scanned.put(t.uri, new Entry(t, (long) Json.num(o, 0, "modified")));
            }
            tracks = sorted(scanned);
            newest = newestOf(scanned);
        } catch (IOException | RuntimeException e) {
            Log.warn("library.json is unreadable; it was kept as library.json.bad", e);
            try { Files.copy(file, file.resolveSibling("library.json.bad"), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (IOException ignored) { /* nothing more to do */ }
        }
    }

    private static Map<String, Integer> numbers(Object saved) {
        Map<String, Integer> r = new HashMap<String, Integer>();
        if (saved instanceof Map) for (Map.Entry<?, ?> e : ((Map<?, ?>) saved).entrySet()) if (e.getValue() instanceof Number) r.put(String.valueOf(e.getKey()), ((Number) e.getValue()).intValue());
        return r;
    }

    private static List<Object> json(List<Track> l) {
        List<Object> r = new ArrayList<Object>();
        for (Track t : l) r.add(t.toJson());
        return r;
    }

    private synchronized void changed() {
        if (savePending || io.isShutdown()) return;
        savePending = true;
        io.execute(new Runnable() { @Override public void run() { save(); } });
    }

    public void save() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        synchronized (this) {
            savePending = false;
            m.put("folders", folders);
            m.put("hidden", hidden);
            m.put("lyricOffsets", offsets);
            m.put("favorites", json(favorites));
            m.put("recent", json(recent));
            m.put("plays", plays);
            List<Object> pl = new ArrayList<Object>();
            for (Playlist p : playlists) {
                Map<String, Object> o = new LinkedHashMap<String, Object>();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("tracks", json(p.tracks));
                pl.add(o);
            }
            m.put("playlists", pl);
            List<Object> tr = new ArrayList<Object>();
            for (Entry e : scanned.values()) {
                Map<String, Object> o = e.track.toJson();
                o.put("modified", (double) e.modified);
                tr.add(o);
            }
            m.put("tracks", tr);
        }
        try { Files2.writeAtomic(file, Json.write(m)); }
        catch (IOException e) { Log.warn("Could not save the library", e); }
    }

    // ---- scanning ----

    public void rescan() {
        if (scanning || io.isShutdown()) return;
        scanning = true;
        io.execute(new Runnable() {
            @Override public void run() {
                try { scan(); }
                catch (RuntimeException e) { Log.warn("Library scan failed", e); }
                finally { scanning = false; }
            }
        });
    }

    private void scan() {
        final Map<String, Entry> old;
        List<Path> roots = new ArrayList<Path>();
        synchronized (this) { old = new HashMap<String, Entry>(scanned); }
        try { Files.createDirectories(defaultFolder); } catch (IOException e) { Log.warn("Could not create the music folder", e); }
        roots.add(defaultFolder);
        for (String f : folders) roots.add(new File(f).toPath());
        final Map<String, Entry> found = new HashMap<String, Entry>();
        final long[] published = {System.nanoTime()};
        for (final Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            final boolean chosen = root.getFileName() != null && Filter.skipsFolder(root.getFileName().toString());
            try {
                Files.walkFileTree(root, EnumSet.of(FileVisitOption.FOLLOW_LINKS), 64, new SimpleFileVisitor<Path>() {
                    @Override public FileVisitResult preVisitDirectory(Path p, BasicFileAttributes a) {
                        // A folder the user added on purpose is always read, whatever it is called.
                        return !p.equals(root) && p.getFileName() != null && (skipEffects && !chosen && Filter.skipsFolder(p.getFileName().toString()) || p.getFileName().toString().equalsIgnoreCase("__MACOSX")) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFile(Path p, BasicFileAttributes a) {
                        if (!a.isRegularFile() || !Decoders.supports(p.getFileName().toString()) || Filter.skipsFile(p.getFileName().toString())) return FileVisitResult.CONTINUE;
                        String uri = p.toAbsolutePath().normalize().toString();
                        long mod = a.lastModifiedTime().toMillis();
                        Entry e = old.get(uri);
                        if (e == null || e.modified != mod || e.track.durationMs == 0 && !Decoders.slow(uri)) e = new Entry(describe(p.toFile(), uri), mod);
                        found.put(uri, e);
                        if (System.nanoTime() - published[0] > 400000000L) { // show progress on big folders
                            published[0] = System.nanoTime();
                            tracks = sorted(found);
                        }
                        return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFileFailed(Path p, IOException e) { return FileVisitResult.CONTINUE; }
                });
            } catch (IOException e) { Log.warn("Could not scan " + root, e); }
        }
        synchronized (this) {
            scanned = found;
            tracks = sorted(found);
            newest = newestOf(found);
        }
        changed();
    }

    private static Track describe(File f, String uri) {
        AudioTags t = AudioTags.read(f, false);
        long ms = 0;
        if (Decoders.slow(f.getName())) ms = AudioTags.oggLength(f);
        else try (PcmSource s = Decoders.open(f)) { ms = s.durationMs(); }
        catch (IOException | RuntimeException | LinkageError e) { Log.info("Could not read the length of " + f.getName() + ": " + e.getMessage()); }
        return new Track(LOCAL, uri, t.title, t.artist, t.album, ms, null);
    }

    private List<Track> sorted(Map<String, Entry> m) {
        List<Track> l = new ArrayList<Track>();
        int left = 0;
        for (Entry e : m.values()) if (shown(e.track)) l.add(e.track); else left++;
        skipped = left;
        Collections.sort(l, new Comparator<Track>() {
            @Override public int compare(Track a, Track b) {
                int c = a.title.compareToIgnoreCase(b.title);
                return c != 0 ? c : a.uri.compareTo(b.uri);
            }
        });
        return l;
    }

    private List<Track> newestOf(Map<String, Entry> m) {
        List<Entry> l = new ArrayList<Entry>(m.values());
        Collections.sort(l, new Comparator<Entry>() { @Override public int compare(Entry a, Entry b) { return Long.compare(b.modified, a.modified); } });
        List<Track> r = new ArrayList<Track>();
        for (Entry e : l) { if (r.size() == 40) break; if (shown(e.track)) r.add(e.track); }
        return r;
    }

    /** Local songs, newest files first. */
    public List<Track> newest() { return newest; }

    /** Records one real listen, as opposed to a skip. */
    public synchronized void listened(Track t) {
        Map<String, Integer> m = new HashMap<String, Integer>(plays);
        Integer n = m.get(t.key());
        m.put(t.key(), n == null ? 1 : n + 1);
        plays = m;
        changed();
    }

    public int plays(Track t) { Integer n = plays.get(t.key()); return n == null ? 0 : n; }

    /** Local songs with at least one listen, most played first. */
    public List<Track> mostPlayed() {
        final Map<String, Integer> p = plays;
        List<Track> l = new ArrayList<Track>();
        for (Track t : tracks) if (p.containsKey(t.key())) l.add(t);
        Collections.sort(l, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return p.get(b.key()) - p.get(a.key()); } });
        return l;
    }

    public synchronized Playlist importPlaylist(String name, List<Track> songs) {
        Playlist p = new Playlist(UUID.randomUUID().toString(), cleanName(name), songs);
        List<Playlist> l = new ArrayList<Playlist>(playlists);
        l.add(p);
        playlists = l;
        changed();
        return p;
    }

    /** Adds a folder (or the folder containing a dropped audio file) and returns a message for the user. */
    public synchronized String addFolder(File f) {
        File dir = f.isDirectory() ? f : f.isFile() && Decoders.supports(f.getName()) ? f.getParentFile() : null;
        if (dir == null) return "That isn't a folder or a supported audio file";
        String p = dir.toPath().toAbsolutePath().normalize().toString();
        if (folders.contains(p) || p.equals(defaultFolder.toAbsolutePath().normalize().toString())) { rescan(); return "Rescanning " + dir.getName(); }
        List<String> l = new ArrayList<String>(folders);
        l.add(p);
        folders = l;
        changed();
        rescan();
        return "Added " + dir.getName();
    }

    public synchronized void removeFolder(String path) {
        List<String> l = new ArrayList<String>(folders);
        l.remove(path);
        folders = l;
        changed();
        rescan();
    }

    // ---- favourites, history, playlists ----

    public synchronized boolean toggleFavorite(Track t) {
        List<Track> l = new ArrayList<Track>(favorites);
        boolean now = !l.remove(t);
        if (now) l.add(0, t);
        favorites = l;
        changed();
        return now;
    }

    public synchronized void played(Track t) {
        List<Track> l = new ArrayList<Track>(recent);
        l.remove(t);
        l.add(0, t);
        recent = l.size() > MAX_RECENT ? new ArrayList<Track>(l.subList(0, MAX_RECENT)) : l;
        changed();
    }

    public synchronized Playlist createPlaylist(String name) {
        Playlist p = new Playlist(UUID.randomUUID().toString(), cleanName(name), Collections.<Track>emptyList());
        List<Playlist> l = new ArrayList<Playlist>(playlists);
        l.add(p);
        playlists = l;
        changed();
        return p;
    }

    private static String cleanName(String n) {
        n = n.trim();
        return n.isEmpty() ? "New playlist" : n.length() > 80 ? n.substring(0, 80) : n;
    }

    public synchronized void renamePlaylist(String id, String name) {
        Playlist p = playlist(id);
        if (p != null) replace(new Playlist(id, cleanName(name), p.tracks));
    }

    public synchronized void deletePlaylist(String id) {
        List<Playlist> l = new ArrayList<Playlist>(playlists);
        l.remove(playlist(id));
        playlists = l;
        changed();
    }

    /** Returns false when the track is already in the playlist. */
    public synchronized boolean addToPlaylist(String id, Track t) {
        Playlist p = playlist(id);
        if (p == null || p.tracks.contains(t)) return false;
        List<Track> l = new ArrayList<Track>(p.tracks);
        l.add(t);
        replace(new Playlist(id, p.name, l));
        return true;
    }

    public synchronized void removeFromPlaylist(String id, Track t) {
        Playlist p = playlist(id);
        if (p == null) return;
        List<Track> l = new ArrayList<Track>(p.tracks);
        l.remove(t);
        replace(new Playlist(id, p.name, l));
    }

    /** Moves a track up (-1) or down (+1) within a playlist. */
    public synchronized void moveInPlaylist(String id, Track t, int delta) {
        Playlist p = playlist(id);
        if (p == null) return;
        List<Track> l = new ArrayList<Track>(p.tracks);
        int i = l.indexOf(t), j = i + delta;
        if (i < 0 || j < 0 || j >= l.size()) return;
        Collections.swap(l, i, j);
        replace(new Playlist(id, p.name, l));
    }

    private void replace(Playlist n) {
        List<Playlist> l = new ArrayList<Playlist>(playlists);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(n.id)) l.set(i, n);
        playlists = l;
        changed();
    }

    public List<Track> search(String query) {
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Track> r = new ArrayList<Track>();
        for (Track t : tracks) {
            String hay = (t.title + " " + t.artist + " " + t.album).toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String w : words) all &= hay.contains(w);
            if (all) r.add(t);
        }
        return r;
    }
}
