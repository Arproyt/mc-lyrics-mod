package dev.voxle.core.online;

import dev.voxle.core.Settings;
import dev.voxle.core.library.PlaylistImport;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds songs and playlists with the official YouTube Data API and the user's own free key. Audio is never fetched:
 * YouTube forbids that, so songs open in the browser and Voxle controls them through the system's media controls.
 */
public final class YouTube {
    public static final String ID = PlaylistImport.ONLINE;

    public static final class List2 {
        public final String id;
        public volatile String title = "YouTube playlist", owner = "", artUrl;
        public volatile int count;
        public volatile List<Track> tracks = Collections.emptyList();
        public volatile String status = "Loading songs";
        volatile boolean loading;
        /** When it was read without a key; 0 if it wasn't. */
        volatile long read;
        List2(String id) { this.id = id; }
    }

    public interface Callback { void done(List<Track> tracks, String error); }

    private static final class Problem extends IOException { Problem(String m) { super(m); } }

    private static final Pattern VIDEO = Pattern.compile("(?:youtu\\.be/|[?&]v=|/shorts/|/embed/)([\\w-]{11})");
    private static final Pattern PLAYLIST = Pattern.compile("[?&]list=([\\w-]{12,})");

    private dev.voxle.core.provider.SpotifyProvider.Browser browser;
    private java.nio.file.Path store;
    /** Playlists read without a key are kept for a while, because reading them opens a browser page. */
    public void enableReader(dev.voxle.core.provider.SpotifyProvider.Browser browser, java.nio.file.Path store) {
        this.browser = browser;
        this.store = store;
        try {
            if (!java.nio.file.Files.isRegularFile(store)) return;
            Map<String, Object> m = Json.parseObject(dev.voxle.core.util.Files2.read(store));
            for (Map.Entry<String, Object> e : m.entrySet()) {
                if (System.currentTimeMillis() - Json.num(e.getValue(), 0, "read") > 28L * 86400000) continue; // YouTube asks apps not to keep its data longer than a month
                List2 l = new List2(e.getKey());
                l.title = Json.str(e.getValue(), "title");
                l.read = (long) Json.num(e.getValue(), 0, "read");
                List<Track> t = new ArrayList<Track>();
                for (Object o : Json.list(e.getValue(), "tracks")) { Track k = Track.fromJson(o); if (k != null) t.add(k); }
                l.tracks = Collections.unmodifiableList(t);
                l.count = t.size();
                if (!t.isEmpty()) l.artUrl = t.get(0).artUrl;
                lists.put(l.id, l);
            }
        } catch (IOException | RuntimeException e) { Log.info("Saved YouTube playlists ignored: " + e.getMessage()); }
    }

    private synchronized void keep() {
        if (store == null) return;
        Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
        for (List2 l : lists.values()) if (l.read > 0 && !l.tracks.isEmpty()) {
            Map<String, Object> o = new java.util.LinkedHashMap<String, Object>();
            List<Object> t = new ArrayList<Object>();
            for (Track k : l.tracks) t.add(k.toJson());
            o.put("title", l.title); o.put("read", (double) l.read); o.put("tracks", t);
            m.put(l.id, o);
        }
        try { dev.voxle.core.util.Files2.writeAtomic(store, Json.write(m)); } catch (IOException e) { Log.info("YouTube playlists not saved: " + e.getMessage()); }
    }

    /** Reads a playlist through a page in the browser; no key needed. Titles arrive one after another. */
    public void read(final List2 l) {
        if (browser == null || l.loading || exec.isShutdown()) return;
        l.loading = true;
        l.status = "Reading the playlist in your browser";
        Thread t = new Thread(() -> {
            try { ListReader.read(l.id, browser, (ids, error) -> { if (error != null) l.status = error; else name(l, ids); }); }
            finally { l.loading = false; }
        }, "Voxle Playlist Reader");
        t.setDaemon(true);
        t.start();
    }

    private void name(List2 l, List<String> ids) {
        l.count = ids.size();
        l.status = "Loading song names";
        l.artUrl = "https://i.ytimg.com/vi/" + ids.get(0) + "/mqdefault.jpg";
        final Track[] found = new Track[ids.size()];
        java.util.concurrent.ExecutorService four = java.util.concurrent.Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r, "Voxle Titles"); t.setDaemon(true); return t; });
        for (int i = 0; i < found.length; i++) { final int n = i; four.execute(() -> { try { found[n] = video(ids.get(n)); } catch (IOException | RuntimeException e) { /* removed or private video */ } show(l, found); }); }
        four.shutdown();
        try { four.awaitTermination(4, java.util.concurrent.TimeUnit.MINUTES); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        try { // the playlist's own name
            Http.Response r = Http.get(site + "/oembed?format=json&url=" + Http.enc("https://www.youtube.com/playlist?list=" + l.id));
            if (r.ok() && Json.str(Json.parse(r.text()), "title") != null) { l.title = Json.str(Json.parse(r.text()), "title"); String a = Json.str(Json.parse(r.text()), "author_name"); if (a != null) l.owner = a; }
        } catch (IOException | RuntimeException e) { /* keeps its general name */ }
        l.status = l.tracks.isEmpty() ? "None of these videos can be shown" : "";
        l.read = System.currentTimeMillis();
        keep();
    }

    private static synchronized void show(List2 l, Track[] found) { List<Track> t = new ArrayList<Track>(); for (Track k : found) if (k != null) t.add(k); l.tracks = Collections.unmodifiableList(t); }

    public void close() { ListReader.close(); }

    private final Settings settings;
    private final ExecutorService exec;
    private final String api, site;
    private final Map<String, List2> lists = new ConcurrentHashMap<String, List2>();
    private final Map<String, List<Track>> searches = new ConcurrentHashMap<String, List<Track>>();

    public YouTube(Settings settings, ExecutorService exec, String api, String site) { this.settings = settings; this.exec = exec; this.api = api; this.site = site; }

    public boolean hasKey() { return settings.youtubeKey.trim().length() > 20; }

    public static String videoId(String url) { Matcher m = VIDEO.matcher(url); return m.find() ? m.group(1) : null; }
    public static String playlistId(String url) { Matcher m = PLAYLIST.matcher(url); return m.find() ? m.group(1) : null; }

    /** The page to open for a song. With a playlist, YouTube itself moves on to the next song. */
    public static String page(Track t, String playlist) {
        if (t.uri.startsWith("q:")) return "https://music.youtube.com/search?q=" + Http.enc(t.uri.substring(2));
        return "https://music.youtube.com/watch?v=" + t.uri + (playlist == null ? "" : "&list=" + playlist);
    }

    public static String searchPage(String q) { return "https://music.youtube.com/search?q=" + Http.enc(q); }

    // ---- linked playlists ----

    public List<List2> linked() {
        List<List2> r = new ArrayList<List2>();
        for (String id : settings.youtubePlaylists.split(",")) if (!id.isEmpty()) r.add(list(id));
        return r;
    }

    public List2 link(String id) {
        List<String> ids = new ArrayList<String>(Arrays.asList(settings.youtubePlaylists.split(",")));
        ids.remove("");
        if (!ids.contains(id)) ids.add(id);
        store(ids);
        return list(id);
    }

    public void unlink(String id) {
        lists.remove(id);
        keep();
        List<String> ids = new ArrayList<String>(Arrays.asList(settings.youtubePlaylists.split(",")));
        ids.remove(id);
        store(ids);
    }

    private void store(List<String> ids) {
        StringBuilder b = new StringBuilder();
        for (String s : ids) if (!s.isEmpty()) b.append(b.length() > 0 ? "," : "").append(s);
        settings.youtubePlaylists = b.toString();
        settings.changed();
    }

    /** Returns the playlist at once and fills it in the background. */
    private List2 list(String id) {
        List2 l = lists.get(id);
        if (l == null) lists.put(id, l = new List2(id));
        if (!l.loading && l.tracks.isEmpty()) {
            if (!hasKey()) l.status = l.status.equals("Loading songs") ? "Press Read songs to load this playlist" : l.status;
            else if (!l.status.startsWith("YouTube")) load(l);
        }
        return l;
    }

    /** Tries failed playlists again, for example after the key changed. */
    public void retry() { for (List2 l : lists.values()) if (l.tracks.isEmpty()) l.status = "Loading songs"; }

    private void load(final List2 l) {
        if (exec.isShutdown()) return;
        l.loading = true;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    List<?> head = Json.list(call("playlists", "part", "snippet,contentDetails", "id", l.id), "items");
                    if (head.isEmpty()) throw new Problem("YouTube can't find that playlist. It has to be public or unlisted");
                    l.title = Json.str(head.get(0), "snippet", "title");
                    l.owner = Json.str(head.get(0), "snippet", "channelTitle");
                    l.artUrl = Json.str(head.get(0), "snippet", "thumbnails", "medium", "url");
                    l.count = (int) Json.num(head.get(0), 0, "contentDetails", "itemCount");
                    List<Track> t = new ArrayList<Track>();
                    String page = "";
                    for (int i = 0; i < 10 && page != null; i++) {
                        Object j = call("playlistItems", "part", "snippet", "maxResults", "50", "playlistId", l.id, "pageToken", page);
                        List<Object> found = new ArrayList<Object>();
                        for (Object o : Json.list(j, "items")) if (Json.get(o, "snippet", "thumbnails", "default") != null) found.add(o); // deleted videos have none
                        t.addAll(tracks(found, "videoOwnerChannelTitle", true));
                        l.tracks = Collections.unmodifiableList(new ArrayList<Track>(t));
                        page = Json.str(j, "nextPageToken");
                    }
                    l.status = t.isEmpty() ? "YouTube says this playlist is empty" : "";
                } catch (IOException | RuntimeException e) { l.status = explain(e); }
                finally { l.loading = false; }
            }
        });
    }

    // ---- search ----

    /** Accepts words or a pasted video link. */
    public void search(final String query, final Callback cb) {
        final String q = query.trim();
        List<Track> known = searches.get(q);
        if (known != null) { cb.done(known, null); return; }
        if (exec.isShutdown()) return;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    String id = videoId(q);
                    List<Track> r = id != null ? Collections.singletonList(video(id)) : tracks(Json.list(call("search", "part", "snippet", "type", "video", "videoCategoryId", "10", "maxResults", "25", "q", q), "items"), "channelTitle", false);
                    if (searches.size() > 200) searches.clear();
                    searches.put(q, r); // repeats cost nothing: only 100 searches are allowed a day
                    cb.done(r, null);
                } catch (IOException | RuntimeException e) { cb.done(Collections.<Track>emptyList(), explain(e)); }
            }
        });
    }

    /** A single video's title is public, so this works without a key. */
    private Track video(String id) throws IOException {
        Http.Response r = Http.get(site + "/oembed?format=json&url=" + Http.enc("https://www.youtube.com/watch?v=" + id));
        if (!r.ok()) throw new Problem("YouTube can't find that video");
        Object j = Json.parse(r.text());
        return track(id, Json.str(j, "title"), Json.str(j, "author_name"), 0);
    }

    private List<Track> tracks(List<?> items, String channel, boolean playlist) throws IOException {
        StringBuilder ids = new StringBuilder();
        List<Object> ok = new ArrayList<Object>();
        for (Object o : items) {
            String id = playlist ? Json.str(o, "snippet", "resourceId", "videoId") : Json.str(o, "id", "videoId");
            if (id == null) continue;
            ids.append(ids.length() > 0 ? "," : "").append(id);
            ok.add(o);
        }
        Map<String, Long> length = new HashMap<String, Long>();
        if (!ok.isEmpty()) for (Object o : Json.list(call("videos", "part", "contentDetails", "id", ids.toString()), "items")) length.put(Json.str(o, "id"), duration(Json.str(o, "contentDetails", "duration")));
        List<Track> r = new ArrayList<Track>();
        for (Object o : ok) {
            String id = playlist ? Json.str(o, "snippet", "resourceId", "videoId") : Json.str(o, "id", "videoId");
            r.add(track(id, Json.str(o, "snippet", "title"), Json.str(o, "snippet", channel), length.containsKey(id) ? length.get(id) : 0));
        }
        return r;
    }

    static long duration(String iso) {
        if (iso == null) return 0;
        Matcher m = Pattern.compile("P(?:(\\d+)D)?T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matcher(iso);
        if (!m.matches()) return 0;
        long s = 0;
        int[] unit = {86400, 3600, 60, 1};
        for (int i = 0; i < 4; i++) if (m.group(i + 1) != null) s += Long.parseLong(m.group(i + 1)) * unit[i];
        return s * 1000;
    }

    /** Turns "Artist - Song (Official Video)" and "Artist - Topic" channels into clean fields. */
    static Track track(String id, String title, String channel, long ms) {
        String t = title == null ? "" : title.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">");
        String a = channel == null ? "" : channel.replaceFirst(" - Topic$", "").replaceFirst("VEVO$", "");
        t = t.replaceAll("(?i)\\s*[(\\[](?:official[^)\\]]*|lyrics?|lyric video|audio|music video|visuali[sz]er|hd|4k|mv)[)\\]]", "").trim();
        String[] p = t.split("\\s+[-–—]\\s+", 2);
        if (p.length == 2 && channel != null && !channel.endsWith(" - Topic")) { a = p[0].trim(); t = p[1].trim(); }
        return new Track(ID, id, t, a, "", ms, "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg");
    }

    private Object call(String method, String... params) throws IOException {
        if (!hasKey()) throw new Problem("Add your YouTube key in Settings first");
        StringBuilder q = new StringBuilder(api).append('/').append(method).append('?');
        for (int i = 0; i < params.length; i += 2) if (!params[i + 1].isEmpty()) q.append(Http.form(params[i], params[i + 1])).append('&');
        Http.Response r = Http.request("GET", q.substring(0, q.length() - 1), Collections.singletonMap("X-Goog-Api-Key", settings.youtubeKey.trim()), null); // in a header, so it can't end up in a logged address
        if (r.ok()) return Json.parse(r.text());
        String why = r.text();
        if (why.contains("quota")) throw new Problem("YouTube's free daily limit is used up. It resets at midnight Pacific time");
        if (r.status == 400 && why.contains("API key") || r.status == 403) throw new Problem("YouTube didn't accept the key. Check it in Settings, and that YouTube Data API v3 is enabled");
        if (r.status == 404) throw new Problem("YouTube can't find that. It has to be public or unlisted");
        throw new IOException("YouTube answered " + r.status);
    }

    private static String explain(Exception e) {
        if (e instanceof Problem) return e.getMessage();
        Log.info("YouTube request failed: " + e);
        return "YouTube can't be reached right now";
    }
}
