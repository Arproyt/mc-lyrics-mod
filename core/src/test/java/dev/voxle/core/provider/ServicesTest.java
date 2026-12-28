package dev.voxle.core.provider;

import static org.junit.Assert.*;

import dev.voxle.core.*;
import dev.voxle.core.lyrics.*;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Http;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class ServicesTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private MockServer web;
    private Voxle app;

    private static final String TRACK = "{'type':'track','uri':'spotify:track:1','name':'Lantern','duration_ms':200000,'artists':[{'name':'A'},{'name':'B'}],'album':{'name':'Al','images':[]}}".replace('\'', '"');
    private static String player(boolean playing, int ms) { return "{\"is_playing\":" + playing + ",\"progress_ms\":" + ms + ",\"shuffle_state\":true,\"repeat_state\":\"context\",\"device\":{\"id\":\"d\",\"name\":\"PC\",\"volume_percent\":40},\"item\":" + TRACK + "}"; }

    @Before public void open() throws Exception { web = new MockServer(); }
    @After public void done() { if (app != null) app.close(); web.close(); }

    private void start(Platform p) {
        Voxle.Endpoints e = TestApp.offline(tmp.getRoot().toPath());
        e.spotifyAccounts = web.url();
        e.spotifyApi = web.url() + "/v1";
        e.lrclib = web.url();
        app = new Voxle(p, new TestApp.FakeSink(1), e);
    }

    /** Stands in for the user's browser approving the login. */
    private Platform approving(final List<String> opened) {
        final Platform base = TestApp.platform(tmp.getRoot().toPath());
        return new Platform() {
            @Override public Path dataDir() { return base.dataDir(); }
            @Override public void openFolder(Path f) {}
            @Override public String clipboard() { return ""; }
            @Override public List<? extends KeyBind> keyBinds() { return base.keyBinds(); }
            @Override public void openUrl(final String url) {
                opened.add(url);
                new Thread(() -> {
                    try {
                        Map<String, String> q = Http.parseQuery(url.substring(url.indexOf('?') + 1));
                        assertEquals(404, Http.get(q.get("redirect_uri") + "?code=evil&state=forged").status);
                        assertEquals(200, Http.get(q.get("redirect_uri") + "?code=good&state=" + q.get("state")).status);
                    } catch (Exception e) { e.printStackTrace(); }
                }).start();
            }
        };
    }

    private void connect() throws Exception {
        List<String> opened = new ArrayList<>();
        web.replies.put("POST /api/token", "{\"access_token\":\"AT\",\"refresh_token\":\"RT\",\"expires_in\":3600}");
        web.replies.put("GET /v1/me/player", player(true, 5000));
        web.replies.put("GET /v1/me/playlists", "{\"items\":[{\"id\":\"p\",\"uri\":\"spotify:playlist:p\",\"name\":\"Mix\",\"images\":[],\"items\":{\"total\":1}}],\"next\":null}");
        start(approving(opened));
        app.settings.spotifyClientId = "0123456789abcdef0123456789abcdef";
        app.spotify.connect();
        TestApp.await("login", 5000, () -> app.spotify.connection() == SpotifyProvider.Connection.CONNECTED);
        assertTrue(opened.get(0).contains("code_challenge_method=S256"));
        assertTrue(web.saw("code_verifier="));
        assertFalse("no secret is ever sent", web.saw("client_secret"));
        assertFalse(web.saw("code=evil"));
        app.use(app.spotify);
        TestApp.await("state", 5000, () -> app.state().track != null);
    }

    @Test public void spotifyLoginStateAndControls() throws Exception {
        connect();
        assertEquals("Lantern", app.state().track.title);
        assertEquals("A, B", app.state().track.artist);
        assertEquals(0.4f, app.state().volume, 1e-6);
        assertEquals("Bearer AT", web.headers.get("GET /v1/me/player"));
        assertTrue(app.positionMs() >= 5000);
        TestApp.await("playlists", 3000, () -> app.spotify.playlists().size() == 1);
        assertEquals(1, app.spotify.playlists().get(0).count);

        web.replies.put("PUT /v1/me/player/pause", new String[] {"204", ""});
        web.replies.put("GET /v1/me/player", player(false, 9000));
        app.togglePlay();
        assertFalse("responds at once", app.state().playing);
        TestApp.await("pause sent", 3000, () -> web.saw("PUT /v1/me/player/pause"));

        web.replies.put("GET /v1/playlists/p/items", "{\"items\":[{\"item\":" + TRACK + "},{\"item\":null}],\"next\":null}");
        List<Track> got = new ArrayList<>();
        app.spotify.playlistTracks(app.spotify.playlists().get(0), (v, err) -> got.addAll(v));
        TestApp.await("songs", 3000, () -> got.size() == 1);

        app.tick();
        assertFalse("policy: outside lyrics are never requested for Spotify", app.spotify.allowsOutsideLyrics());
        Thread.sleep(200);
        assertFalse(web.saw("/api/get") || web.saw("/api/search"));
        assertTrue(Files.exists(tmp.getRoot().toPath().resolve("secrets/spotify.json")));
        assertFalse(new String(Files.readAllBytes(tmp.getRoot().toPath().resolve("secrets/spotify.json"))).contains("AT\""));
        app.spotify.disconnect();
        assertFalse("logout deletes the token", Files.exists(tmp.getRoot().toPath().resolve("secrets/spotify.json")));
    }

    @Test public void spotifyProblemsAreExplained() throws Exception {
        connect();
        web.replies.put("POST /v1/me/player/next", new String[] {"403", "{\"error\":{\"status\":403,\"reason\":\"PREMIUM_REQUIRED\",\"message\":\"x\"}}"});
        app.provider().next();
        TestApp.await("message", 3000, () -> app.message() != null && app.message().text.contains("Premium"));
        web.replies.put("GET /v1/me/player", new int[] {429});
        TestApp.await("backoff", 6000, () -> app.spotify.status().contains("slow down"));
        int n = web.log.size();
        Thread.sleep(3300);
        assertEquals("no requests while backing off", n, web.log.size());
    }

    @Test public void onlineLyricsAreFetchedOnceAndMatchedByLength() throws Exception {
        start(TestApp.platform(tmp.getRoot().toPath()));
        Track t = new Track("session", "x", "Song", "Artist", "", 180000, null);
        web.replies.put("GET /api/search", "[{\"duration\":240,\"syncedLyrics\":\"[00:01.00]wrong cut\"},{\"duration\":181,\"syncedLyrics\":\"[00:01.00]right cut\"}]");
        for (int i = 0; i < 2; i++) {
            app.lyrics.load(null, true);
            app.lyrics.load(t, true);
            TestApp.await("lyrics", 3000, () -> app.lyrics.current().state == LyricsService.State.READY);
            assertEquals("right cut", app.lyrics.current().lyrics.lines.get(0).text);
        }
        int searches = 0;
        for (String l : web.log) if (l.contains("/api/search")) searches++;
        assertEquals("second time comes from the cache", 1, searches);
    }

    @Test public void slowedUploadsGetTheOriginalsLyricsStretched() throws Exception {
        start(TestApp.platform(tmp.getRoot().toPath()));
        Track t = new Track("session", "x", "Some Band - Real Song (slowed + reverb)", "uploader99", "", 240000, null);
        web.replies.put("GET /api/search", "[{\"duration\":200,\"syncedLyrics\":\"[00:10.00]first\\n[01:40.00]second\"},{\"duration\":100,\"syncedLyrics\":\"[00:01.00]other\"}]");
        app.lyrics.load(t, true);
        TestApp.await("lyrics", 3000, () -> app.lyrics.current().state == LyricsService.State.READY);
        assertEquals(12000, app.lyrics.current().lyrics.lines.get(0).startMs, 2);
        assertEquals(120000, app.lyrics.current().lyrics.lines.get(1).startMs, 2);
        assertEquals("Fitted", app.lyrics.current().source);
    }

    @Test public void desktopPlayerStatusLines() {
        start(TestApp.platform(tmp.getRoot().toPath()));
        MediaSessionProvider p = app.session;
        p.accept("{\"apps\":[\"Liner.exe\"],\"app\":\"Liner.exe\",\"title\":\"Song\",\"artist\":\"Artist\",\"album\":\"\",\"playing\":true,\"position\":61000,\"duration\":180000,\"canSeek\":true}");
        assertEquals("Liner", p.displayName());
        assertEquals("Song", p.state().track.title);
        assertEquals(61000, p.positionMs(), 60);
        p.accept("not json");
        p.accept("{\"apps\":[]}");
        assertNull(p.state().track);
        assertEquals("Spotify", MediaSessionProvider.prettyApp("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"));
    }
}
