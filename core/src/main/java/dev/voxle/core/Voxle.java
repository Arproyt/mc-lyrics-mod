package dev.voxle.core;

import dev.voxle.core.audio.JavaSoundSink;
import dev.voxle.core.audio.PcmSink;
import dev.voxle.core.library.Library;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.library.Album;
import dev.voxle.core.library.FolderFinder;
import dev.voxle.core.library.Mix;
import dev.voxle.core.library.PlaylistImport;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.Discord;
import dev.voxle.core.online.Link;
import dev.voxle.core.online.YouTube;
import dev.voxle.core.provider.LocalProvider;
import dev.voxle.core.provider.MediaSessionProvider;
import dev.voxle.core.provider.MusicProvider;
import dev.voxle.core.provider.PlayState;
import dev.voxle.core.provider.SpotifyProvider;
import dev.voxle.core.util.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * The music application, independent of Minecraft. An adapter creates one instance, calls {@link #tick} about
 * twenty times a second and {@link #close} on exit. Nothing here blocks the calling thread.
 */
public final class Voxle implements LocalProvider.Messages {
    /** Service addresses, replaceable in tests. */
    public static final class Endpoints {
        public String spotifyAccounts = "https://accounts.spotify.com";
        public String spotifyApi = "https://api.spotify.com/v1";
        public String lrclib = "https://lrclib.net";
        public String youtubeApi = "https://www.googleapis.com/youtube/v3";
        public String youtubeSite = "https://www.youtube.com";
        public String deezer = "https://api.deezer.com", audius = "https://discoveryprovider.audius.co", itunes = "https://itunes.apple.com";
        public String musicbrainz = "https://musicbrainz.org", wikidata = "https://www.wikidata.org", audiodb = "https://www.theaudiodb.com";
        public dev.voxle.core.online.Discord.Connector discord = Discord.WINDOWS;
        public java.io.File home = new java.io.File(System.getProperty("user.home"));
        public Path secretsDir = Paths.get(System.getProperty("user.home"), ".voxle"), oldSecretsDir = Paths.get(System.getProperty("user.home"), ".skysong");
    }

    public static final class Message {
        public final String text;
        public final long nanos;
        Message(String text) { this.text = text; this.nanos = System.nanoTime(); }
    }

    public final Platform platform;
    public final Settings settings;
    public final Library library;
    public final LyricsService lyrics;
    public final Artwork artwork;
    public final LocalProvider local;
    public final SpotifyProvider spotify;
    public final MediaSessionProvider session;
    public final YouTube youtube;
    public final Discord discord;
    public final Catalog catalog;
    private final dev.voxle.core.online.Whole whole;
    public final FolderFinder finder;
    private final List<MusicProvider> providers;

    private final ExecutorService io = pool("Voxle Library", 1);
    private final ExecutorService lyricsExec = pool("Voxle Lyrics", 2);
    private final ExecutorService artExec = pool("Voxle Artwork", 2);

    private final ExecutorService webExec = pool("Voxle Web", 2);
    private final ExecutorService catalogExec = pool("Voxle Catalog", 3);

    private volatile MusicProvider active;
    private volatile DisplayMode mode;
    private volatile boolean lyricsVisible = true;
    private volatile boolean hideGameHud;
    private volatile Message message;
    private volatile long trackChangedNanos;
    private Track lastTrack;
    private boolean lastOnline;
    private int ticks;
    private volatile boolean closed;

    public Voxle(Platform platform) { this(platform, new JavaSoundSink(), new Endpoints()); }

    public Voxle(final Platform platform, PcmSink sink, Endpoints e) {
        this.platform = platform;
        Path dir = platform.dataDir();
        Path before = Migration.run(dir, dir.resolveSibling("skysong"), e.secretsDir, e.oldSecretsDir);
        for (String sub : new String[] {"music", "lyrics", "gifs", "themes"}) try { Files.createDirectories(dir.resolve(sub)); } catch (IOException x) { Log.warn("Could not create " + dir.resolve(sub), x); }
        settings = new Settings(dir);
        library = new Library(dir, io);
        java.io.File oldMusic = before == null ? null : before.resolve("music").toFile();
        if (oldMusic != null && oldMusic.isDirectory() && !library.folders().contains(oldMusic.getPath())) library.addFolder(oldMusic); // songs stay where they are
        library.filter(settings.minSeconds, settings.skipEffectFolders);
        lyrics = new LyricsService(dir, lyricsExec, e.lrclib);
        artwork = new Artwork(artExec);
        local = new LocalProvider(settings, sink, this);
        spotify = new SpotifyProvider(settings, this, e.secretsDir.resolve("spotify.json"), new SpotifyProvider.Browser() { @Override public void open(String url) { platform.openUrl(url); } }, e.spotifyAccounts, e.spotifyApi);
        session = new MediaSessionProvider(settings, this, artwork);
        youtube = new YouTube(settings, webExec, e.youtubeApi, e.youtubeSite);
        youtube.enableReader(platform::openUrl, dir.resolve("youtube-playlists.json"));
        discord = new Discord(e.discord);
        catalog = new Catalog(settings, catalogExec, dir, e.deezer, e.audius, e.itunes);
        whole = new dev.voxle.core.online.Whole(webExec, dir, e.deezer, e.musicbrainz, e.wikidata, e.audiodb);
        artwork.setFinder(catalog::cover);
        local.setLoader((t, then) -> catalog.fetch(t, then::done));
        finder = new FolderFinder(e.home);
        providers = Arrays.<MusicProvider>asList(local, spotify, session);
        mode = settings.defaultMode == DisplayMode.BEDWARS && !platform.bedWars() ? DisplayMode.PLAYER : settings.defaultMode;
        active = local;
        for (MusicProvider p : providers) if (p.id().equals(settings.provider)) active = p;
        if (active == session && !settings.mediaSessionEnabled) active = local;
        active.setActive(true);
        library.rescan();
    }

    private static ExecutorService pool(final String name, int threads) {
        return Executors.newFixedThreadPool(threads, new ThreadFactory() {
            @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, name); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; }
        });
    }

    // ---- providers and playback ----

    public MusicProvider provider() { return active; }
    public PlayState state() { return active.state(); }
    public double positionMs() { return active.positionMs(); }

    /** Playback position used for lyrics, including the user's timing offset. */
    public double lyricMs() { return active.positionMs() + settings.lyricOffsetMs + library.lyricOffset(active.state().track); }

    /** Hands control to another provider. The previous one is paused first, so two never play together. */
    public synchronized void use(MusicProvider p) {
        if (p == active || closed) return;
        active.setActive(false);
        active = p;
        p.setActive(true);
        settings.provider = p.id();
        settings.changed();
    }

    public void setMediaSessionEnabled(boolean on) {
        settings.mediaSessionEnabled = on;
        settings.changed();
        if (!on && active == session) use(local);
    }

    /** Plays a list of tracks from one provider. {@code context} is a Spotify playlist URI or null. */
    public void play(List<Track> tracks, int index, String context) {
        if (index < 0 || index >= tracks.size()) return;
        if (Catalog.sample(tracks.get(index)) && playWhole(tracks.get(index))) return;
        if (tracks.get(index).provider.equals(YouTube.ID)) { playOnline(tracks.get(index), context); return; }
        if (tracks.get(index).provider.equals(SpotifyProvider.ID)) {
            if (spotify.connection() != SpotifyProvider.Connection.CONNECTED) { show("Connect Spotify in Settings first"); return; }
            use(spotify);
            java.util.ArrayList<Track> l = new java.util.ArrayList<Track>();
            Track chosen = tracks.get(index);
            for (Track t : tracks) if (t.provider.equals(SpotifyProvider.ID)) l.add(t);
            spotify.playTracks(l, l.indexOf(chosen), context);
        } else {
            java.util.ArrayList<Track> l = new java.util.ArrayList<Track>();
            Track chosen = tracks.get(index);
            for (Track t : tracks) if (t.provider.equals(Library.LOCAL) || Catalog.streams(t)) l.add(t);
            if (!l.contains(chosen)) return;
            use(local);
            local.playAll(l, l.indexOf(chosen));
        }
    }

    /** Which service plays the whole of a song from the public search: "SPOTIFY", "YOUTUBE", or null when only samples are wanted. */
    public String wholeSongs() {
        String w = settings.fullSongs;
        if (w.equals("SAMPLE")) return null;
        return spotify.connection() == SpotifyProvider.Connection.CONNECTED && !w.equals("YOUTUBE") ? "SPOTIFY" : "YOUTUBE";
    }

    private boolean playWhole(final Track t) {
        String by = wholeSongs();
        if (by == null) return false;
        show("Finding " + t.title);
        if (by.equals("SPOTIFY")) spotify.search(t.artist + " " + t.title, (r, error) -> { if (error == null && !r.isEmpty()) play(r, 0, null); else onYouTube(t); });
        else onYouTube(t);
        return true;
    }

    /** Opens the song itself where it is known; otherwise the search page, where it is one click away. */
    private void onYouTube(final Track t) {
        whole.find(t, id -> {
            if (closed) return;
            if (id != null) { browse(YouTube.page(new Track(YouTube.ID, id, t.title, t.artist, t.album, t.durationMs, t.artUrl), null), t.title); return; }
            if (youtube.hasKey()) youtube.search(t.artist + " " + t.title, (r, error) -> { if (error == null && !r.isEmpty()) browse(YouTube.page(r.get(0), null), t.title); else pick(t); });
            else pick(t);
        });
    }

    private void pick(Track t) { browse(YouTube.searchPage(t.artist + " " + t.title), t.title); show("Press play on " + t.title + " in your browser"); }

    /** Plays the 30-second sample of a catalog song here. */
    public void sample(Track t) { use(local); local.playAll(java.util.Collections.singletonList(t), 0); }

    /** Opens a song in YouTube Music and follows the browser from then on. */
    private void playOnline(final Track t, String playlist) {
        if (t.uri.startsWith("q:") && youtube.hasKey()) { // known only by name: look up the actual song first
            show("Finding " + t.title);
            youtube.search(t.uri.substring(2), new YouTube.Callback() {
                @Override public void done(List<Track> r, String error) { if (error == null && !r.isEmpty()) browse(YouTube.page(r.get(0), null), r.get(0).title); else browse(YouTube.page(t, null), t.title); }
            });
        } else browse(YouTube.page(t, playlist), t.title);
    }

    private void browse(String url, String title) {
        if (active == session && session.state().playing) session.pause(); // the tab before it would play on
        platform.openUrl(url);
        if (MediaSessionProvider.supported()) {
            settings.mediaSessionEnabled = true;
            session.follow(""); // whichever player starts next
            use(session);
            show("Opening " + title + " in your browser");
        } else show("Opened " + title + " in your browser");
    }

    public void searchInBrowser(String q) { browse(YouTube.searchPage(q), "“" + q + "”"); }

    // ---- made from the library, recalculated only when it changes ----

    private Object albumsFor, mixesFor;
    private long mixDay;
    private List<Album> albums = java.util.Collections.emptyList();
    private List<Mix> mixes = java.util.Collections.emptyList();

    public synchronized List<Album> albums() {
        if (albumsFor != library.tracks()) { albumsFor = library.tracks(); albums = Album.from(library); }
        return albums;
    }

    public synchronized List<Mix> mixes() {
        long day = java.time.LocalDate.now().toEpochDay();
        if (mixesFor != library.tracks() || day != mixDay) { mixesFor = library.tracks(); mixDay = day; mixes = Mix.daily(library, day); }
        return mixes;
    }

    /** Suggests folders to add; safe to call repeatedly. */
    public List<FolderFinder.Found> suggestedFolders() { finder.start(webExec); return finder.found(); }

    public interface Imported { void done(Playlist p); }

    /** Something was added; exactly one of the two is given. */
    public interface Added { void done(Playlist p, Object other); }

    /**
     * Adds whatever was pasted: a link from YouTube, Spotify, Apple Music or Deezer, a playlist file, a folder, or a
     * list of songs. Returns a sentence when something is still needed from the user, otherwise null.
     */
    public String add(final String text, final Added then) {
        final Link l = Link.of(text);
        switch (l.kind) {
            case YOUTUBE_LIST: {
                YouTube.List2 y = youtube.link(l.id);
                if (!youtube.hasKey() && y.tracks.isEmpty()) { youtube.read(y); show("A page opens in your browser to read the playlist"); }
                then.done(null, y);
                return null;
            }
            case YOUTUBE_SONG: play(java.util.Collections.singletonList(new Track(YouTube.ID, l.id, "your YouTube song", "", "", 0, null)), 0, null); return null;
            case SPOTIFY_LIST:
                if (spotify.connection() != SpotifyProvider.Connection.CONNECTED) { spotify.link(l.id, null); return "Connect Spotify once and this playlist loads by itself. It's saved until then."; }
                show("Loading the playlist from Spotify");
                spotify.link(l.id, (p, error) -> { if (p == null) show(error); else then.done(null, p); });
                return null;
            case SPOTIFY_OTHER: return "That's a single Spotify song or album. Paste a playlist link here, or find the song in Search.";
            case APPLE_ALBUM:
                show("Loading the album");
                catalog.appleAlbum(l.id.replaceAll("\\D", ""), (g, error) -> { if (g == null) show(error); else then.done(library.importPlaylist(g.title, own(g.tracks)), null); });
                return null;
            case APPLE_LIST: return "Apple keeps playlist links closed to apps. In iTunes, open the playlist, press Ctrl+A and Ctrl+C, then paste here. That works for any size.";
            case DEEZER_LIST: case DEEZER_ALBUM: { Catalog.Group g = l.kind == Link.Kind.DEEZER_LIST ? catalog.playlist(l.id) : catalog.album(l.id); catalog.load(g); then.done(null, g); return null; }
            case FOLDER: show(library.addFolder(new java.io.File(l.id))); return null;
            case FILE: case SONGS:
                webExec.execute(() -> {
                    try {
                        PlaylistImport.Result r = l.kind == Link.Kind.FILE ? PlaylistImport.read(new java.io.File(l.id), library) : PlaylistImport.text(l.id, library);
                        Playlist p = library.importPlaylist(r.name, r.tracks);
                        show("Added " + r.tracks.size() + (r.tracks.size() == 1 ? " song, " : " songs, ") + r.local + " of them on this computer");
                        then.done(p, null);
                    } catch (IOException | RuntimeException e) { show(e.getMessage() == null ? "That playlist couldn't be read" : e.getMessage()); }
                });
                return null;
            default: return "That doesn't look like a playlist. Paste a link, a file's path, or a list with one song per line.";
        }
    }

    /** Swaps songs for the user's own files where they have them. */
    private List<Track> own(List<Track> l) {
        List<Track> r = new java.util.ArrayList<Track>();
        for (Track t : l) { Track mine = null; for (Track o : library.tracks()) if (o.title.equalsIgnoreCase(t.title) && o.artist.equalsIgnoreCase(t.artist)) { mine = o; break; } r.add(mine == null ? t : mine); }
        return r;
    }

    public void saveGroup(Catalog.Group g) { Playlist p = library.importPlaylist(g.title, own(g.tracks)); show("Saved to your library as " + p.name); }

    public void togglePlay() {
        PlayState s = state();
        if (s.playing) { active.pause(); return; }
        if (s.track == null && active == local) { // nothing loaded yet: start with something sensible
            List<Track> l = library.recent().isEmpty() ? library.tracks() : library.recent();
            if (l.isEmpty()) show("Add some music first"); else play(l, 0, null);
            return;
        }
        active.play();
    }

    public void changeVolume(float delta) {
        PlayState s = state();
        if (!s.canSetVolume) { active.setVolume(0); return; }
        float v = Math.max(0, Math.min(1, s.volume + delta));
        active.setVolume(v);
        show("Volume " + Math.round(v * 100) + "%");
    }

    /** Moves this song's lyrics a little earlier or later, and remembers it. */
    public void nudgeLyrics(int ms) {
        Track t = state().track;
        if (t == null) return;
        int n = Math.max(-5000, Math.min(5000, library.lyricOffset(t) + ms));
        library.setLyricOffset(t, n);
        show(n == 0 ? "Lyrics on time" : "Lyrics " + Math.abs(n) + " ms " + (n > 0 ? "earlier" : "later") + " for this song");
    }

    public void addToPlaylist(Playlist p, Track t) { show(library.addToPlaylist(p.id, t) ? "Added to " + p.name : "Already in " + p.name); }

    // ---- display ----

    public DisplayMode mode() { return mode; }

    /** Only changes what is drawn; playback is untouched. */
    public void setMode(DisplayMode m) { mode = m; beforeBed = null; }
    public void toggleMode(DisplayMode m) { beforeBed = null; mode = mode == m ? DisplayMode.PLAYER : m; }

    // ---- Bed Wars ----

    private DisplayMode beforeBed;
    private long boardSeen, hurtAt;
    private boolean onBoard;

    /** True for a few seconds after taking damage in Bed Wars mode. */
    public boolean fighting() { return mode == DisplayMode.BEDWARS && hurtAt != 0 && System.nanoTime() - hurtAt < 5000000000L; }

    /** The adapter reports, every tick, whether the game's own scoreboard says Bed Wars and whether the player was just hurt. */
    public void game(boolean board, boolean hurt) {
        long now = System.nanoTime();
        if (hurt) hurtAt = now;
        if (board) {
            boardSeen = now;
            if (!onBoard) {
                onBoard = true;
                if (settings.bedAuto && mode != DisplayMode.BEDWARS && mode != DisplayMode.HIDDEN) { beforeBed = mode; mode = DisplayMode.BEDWARS; show("Bed Wars mode is on"); }
            }
        } else if (onBoard && now - boardSeen > 4000000000L) { // the board also disappears for a moment between rounds
            onBoard = false;
            if (beforeBed != null && mode == DisplayMode.BEDWARS) mode = beforeBed;
            beforeBed = null;
        }
        local.duck(duckFactor());
    }

    // ---- Sleep timer & quick actions ----

    private static final int[] SLEEP_PRESETS = {0, 15, 30, 45, 60, 90};
    private volatile long sleepEndsNanos;
    private volatile int sleepMinutes;

    /** Minutes currently selected for the sleep timer, or 0 when off. */
    public int sleepTimerMinutes() { return sleepMinutes; }

    /** True when playback is scheduled to pause automatically after the current song ends. */
    public boolean stopAfterTrack() { return local.stopAfterTrack(); }

    /** Toggles pausing automatically at the end of the current local track. */
    public void toggleStopAfterTrack() {
        boolean next = !local.stopAfterTrack();
        local.setStopAfterTrack(next);
        if (next) {
            sleepMinutes = 0;
            sleepEndsNanos = 0;
            local.duck(duckFactor());
            show("Will pause after this song");
        } else {
            show("Stop after song off");
        }
    }

    /** Short status label for the active sleep timer, or null when inactive. */
    public String sleepTimerText() {
        if (local.stopAfterTrack()) return "After song";
        long leftMs = sleepTimerRemainingMs();
        if (sleepEndsNanos == 0 || leftMs <= 0) return null;
        long totalSec = (leftMs + 999L) / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return mins >= 60 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", mins / 60, mins % 60, secs)
            : String.format(java.util.Locale.ROOT, "%d:%02d", mins, secs);
    }

    /** Milliseconds remaining on the sleep timer, or 0 when off. */
    public long sleepTimerRemainingMs() {
        long end = sleepEndsNanos;
        if (end == 0) return 0;
        long left = (end - System.nanoTime()) / 1_000_000L;
        return Math.max(0, left);
    }

    /** Sets the sleep timer (0 turns it off, clamped to 1440 min). Fades out gently over the final 10 seconds. */
    public void setSleepTimerMinutes(int minutes) {
        int clamped = Math.max(0, Math.min(1440, minutes));
        if (clamped == 0) {
            sleepMinutes = 0;
            sleepEndsNanos = 0;
            local.duck(duckFactor());
            show("Sleep timer off");
            return;
        }
        local.setStopAfterTrack(false);
        sleepMinutes = clamped;
        sleepEndsNanos = System.nanoTime() + clamped * 60_000_000_000L;
        local.duck(duckFactor());
        show("Sleep timer set for " + clamped + " min");
    }

    /** Handles a file or folder dropped onto the game window (folders, audio files, or .lrc lyrics). */
    public void dropFile(java.io.File file) {
        if (file == null) return;
        if (file.isDirectory()) { show(library.addFolder(file)); return; }
        if (!file.isFile()) return;
        String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".lrc")) {
            Track cur = state().track;
            boolean named = cur != null && (!cur.title.isEmpty() || !cur.artist.isEmpty());
            String destName = named ? dev.voxle.core.util.Files2.safeName(cur.artist + " - " + cur.title) + ".lrc" : file.getName();
            try {
                Path target = lyrics.userDir().resolve(destName);
                Files.createDirectories(lyrics.userDir());
                Files.copy(file.toPath(), target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                if (cur != null) lyrics.reloadCurrent(settings.onlineLyrics && active.allowsOutsideLyrics() && !Catalog.sample(cur));
                show("Imported lyrics: " + destName);
            } catch (IOException e) {
                Log.warn("Could not import dropped lyrics file", e);
                show("Could not import lyrics file");
            }
            return;
        }
        if (dev.voxle.core.audio.Decoders.supports(file.getName())) {
            String title = file.getName();
            int dot = title.lastIndexOf('.');
            if (dot > 0) title = title.substring(0, dot);
            Track t = new Track(Library.LOCAL, file.getAbsolutePath(), title, "", "", 0, null);
            play(java.util.Collections.singletonList(t), 0, null);
            show("Playing " + title);
            return;
        }
        show("Unsupported drop: " + file.getName());
    }

    /** Cycles Off -> 15 -> 30 -> 45 -> 60 -> 90 min -> Off. */
    public void cycleSleepTimer() {
        int next = 0;
        for (int i = 0; i < SLEEP_PRESETS.length; i++) {
            if (SLEEP_PRESETS[i] == sleepMinutes) { next = SLEEP_PRESETS[(i + 1) % SLEEP_PRESETS.length]; break; }
        }
        setSleepTimerMinutes(next);
    }

    /** Seeks forward or backward by {@code deltaMs} milliseconds if the active provider allows seeking. */
    public void seekBy(long deltaMs) {
        PlayState s = state();
        if (s.track == null || !s.canSeek) return;
        long dur = s.durationMs > 0 ? s.durationMs : Long.MAX_VALUE;
        long target = Math.max(0, Math.min(dur, (long) positionMs() + deltaMs));
        active.seek(target);
        show((deltaMs >= 0 ? "+" : "−") + Math.abs(deltaMs / 1000) + " s");
    }

    /** Toggles favorite status for the currently playing track. */
    public void toggleFavoriteCurrent() {
        Track t = state().track;
        if (t == null) { show("No song playing"); return; }
        boolean fav = library.toggleFavorite(t);
        show((fav ? "Saved to Favorites: " : "Removed from Favorites: ") + t.title);
    }

    private float duckFactor() {
        float d = 1f;
        if (fighting()) d = Math.min(d, 1f - Math.max(0f, Math.min(1f, settings.bedDuck)));
        long leftMs = sleepTimerRemainingMs();
        if (sleepEndsNanos != 0 && leftMs < 10_000L) d = Math.min(d, Math.max(0f, leftMs / 10_000f));
        return d;
    }

    public boolean lyricsVisible() { return lyricsVisible; }
    public void toggleLyrics() { lyricsVisible = !lyricsVisible; }
    public boolean hideGameHud() { return hideGameHud; }
    public void setHideGameHud(boolean on) { hideGameHud = on; }

    /** Frames per second, latency in milliseconds (-1 when there is none) and pixels to leave free at the top (-1 hides the song bar). */
    public volatile int fps, ping = -1, topInset;

    /** The adapter reports these about twice a second. */
    public void stats(int fps, int ping, int topInset) { this.fps = fps; this.ping = ping; this.topInset = topInset; }

    public long trackChangedNanos() { return trackChangedNanos; }
    public Message message() { return message; }

    @Override public void show(String text) { message = new Message(text); }

    /** Call regularly from the game thread. */
    public void tick() {
        if (closed) return;
        MusicProvider p = active;
        Track t = p.state().track;
        boolean online = settings.onlineLyrics && p.allowsOutsideLyrics() && !Catalog.sample(t); // a sample starts somewhere inside the song, so timed lyrics would be wrong
        boolean changed = t == null ? lastTrack != null : !t.equals(lastTrack);
        if (changed || online != lastOnline) {
            lyrics.load(t, online);
            if (changed && t != null) {
                trackChangedNanos = System.nanoTime();
                if (p != session) library.played(t);
            }
            if (changed) heardMs = 0;
            lastTrack = t;
            lastOnline = online;
        }
        if (sleepEndsNanos != 0) {
            if (System.nanoTime() >= sleepEndsNanos) {
                sleepEndsNanos = 0;
                sleepMinutes = 0;
                boolean wasPlaying = active.state().playing;
                if (wasPlaying) active.pause();
                local.duck(duckFactor());
                show(wasPlaying ? "Sleep timer finished — paused" : "Sleep timer finished");
            } else {
                local.duck(duckFactor());
            }
        }
        if (p == local && ticks % 20 == 10) listenAndLookAhead(t);
        long now = System.nanoTime();
        if (t != null && p.state().playing && lastTickNanos != 0) {
            double before = heardMs;
            heardMs += Math.min(250, (now - lastTickNanos) / 1e6);
            double enough = Math.min(30000, Math.max(5000, t.durationMs * 0.5));
            if (before < enough && heardMs >= enough && p != session) library.listened(t);
        }
        lastTickNanos = now;
        if (ticks % 200 == 0) catalog.maintain();
        if (ticks % 20 == 0) presence(p);
        if (++ticks % 40 == 0) io.execute(new Runnable() { @Override public void run() { settings.flush(); } });
    }

    private Track listened;

    /** Fetches the next song's lyrics, and listens to this song so its words can follow the singing. */
    private void listenAndLookAhead(final Track t) {
        Track next = local.upNext();
        if (next != null && !Catalog.sample(next)) lyrics.prepare(next, settings.onlineLyrics);
        final java.io.File f = local.file();
        if (t == null || f == null || t.equals(listened) || settings.lite || !settings.skyMelody || mode != DisplayMode.SKY || dev.voxle.core.audio.Decoders.slow(f.getName())) return;
        LyricsService.Result r = lyrics.current();
        if (r.state != LyricsService.State.READY || !r.lyrics.synced) return;
        listened = t;
        webExec.execute(() -> {
            try {
                dev.voxle.core.audio.Voice v = dev.voxle.core.audio.Voice.listen(f, () -> closed || !t.equals(local.state().track));
                if (closed || !t.equals(local.state().track)) { if (t.equals(listened)) listened = null; return; }
                lyrics.heard(t, v);
            }
            catch (IOException | RuntimeException e) { Log.info("This song can't be listened to: " + e.getMessage()); }
        });
    }

    private double heardMs;
    private long lastTickNanos;

    private void presence(MusicProvider p) {
        String id = settings.discordAppId.trim();
        if (!settings.discordEnabled || !id.matches("\\d{17,20}")) { discord.show(null, null); return; }
        PlayState s = p.state();
        // Spotify and Liner have their own Discord status; showing the song twice would look broken.
        String name = p.displayName().toLowerCase(java.util.Locale.ROOT);
        boolean elsewhere = p == spotify || p == session && (name.contains("spotify") || name.contains("liner"));
        if (s.track == null || !s.playing || elsewhere) { discord.show(id, null); return; }
        double speed = p == local ? Math.max(0.1, settings.speed) : 1;
        long start = System.currentTimeMillis() - (long) (p.positionMs() / speed);
        Track t = s.track;
        String art = t.artUrl != null && t.artUrl.startsWith("https://") ? t.artUrl : null;
        discord.show(id, new Discord.Song(t.title, t.artist, t.album, art, start, s.durationMs > 0 ? start + (long) (s.durationMs / speed) : 0));
    }

    /** Stops audio, ends helper processes and saves everything. */
    public synchronized void close() {
        if (closed) return;
        closed = true;
        for (MusicProvider p : providers) try { p.close(); } catch (RuntimeException e) { Log.warn("Closing " + p.id() + " failed", e); }
        discord.close();
        youtube.close();
        catalogExec.shutdownNow();
        catalog.close();
        webExec.shutdownNow();
        artExec.shutdownNow();
        lyricsExec.shutdownNow();
        io.shutdown();
        try { io.awaitTermination(2, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        settings.flush();
        library.save();
    }
}
