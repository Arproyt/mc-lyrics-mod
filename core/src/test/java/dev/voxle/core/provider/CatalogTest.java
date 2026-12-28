package dev.voxle.core.provider;

import static org.junit.Assert.*;

import dev.voxle.core.FakeCatalog;
import dev.voxle.core.Platform;
import dev.voxle.core.Voxle;
import dev.voxle.core.TestApp;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.Link;
import dev.voxle.core.online.YouTube;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The public search, artist pictures, online playback and every way of adding a playlist, against invented services. */
public class CatalogTest {
    private FakeCatalog web;
    private Path dir;
    private Voxle app;
    private final List<String> opened = Collections.synchronizedList(new ArrayList<String>());

    @Before public void start() throws Exception {
        web = new FakeCatalog();
        dir = Files.createTempDirectory("cat");
        TestApp.wav(dir.resolve("music/Night Ferry - Salt.wav"), 40, 8000, 200);
        TestApp.wav(dir.resolve("s.wav"), 3, 8000, 300);
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", dir.resolve("s.wav").toString(), dir.resolve("s.mp3").toString()).inheritIO().start();
        p.waitFor();
        web.sound = Files.readAllBytes(dir.resolve("s.mp3"));
        app = open();
    }

    private Voxle open() throws Exception {
        final Platform base = TestApp.platform(dir);
        Voxle a = new Voxle((Platform) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Platform.class}, (o, m, x) -> { if (m.getName().equals("openUrl")) { opened.add((String) x[0]); return null; } if (m.isDefault()) return m.getReturnType() == boolean.class ? (Object) true : null; return m.invoke(base, x); }), new TestApp.FakeSink(1), web.into(TestApp.offline(dir)));
        TestApp.await("scan", 5000, () -> !a.library.isScanning() && a.library.tracks().size() == 1);
        return a;
    }

    @After public void stop() { app.close(); web.close(); }

    @Test public void searchReturnsSongsArtistsAlbumsAndPlaylists() throws Exception {
        Catalog.Results[] r = {null};
        app.catalog.search("paper", (v, e) -> { assertNull(e); r[0] = v; });
        TestApp.await("results", 5000, () -> r[0] != null && !r[0].playlists.isEmpty());
        assertEquals(30, r[0].tracks.size());
        assertEquals("Paper Lanterns", r[0].tracks.get(0).title);
        assertFalse(r[0].artists.isEmpty());
        assertEquals(9, r[0].albums.size());
        List<Track> free = new ArrayList<>();
        app.catalog.searchFree("air", (v, e) -> free.addAll(v));
        TestApp.await("free", 3000, () -> !free.isEmpty());
        assertEquals("songs that may not be streamed are left out", 2, free.size());
    }

    @Test public void samplesAndFreeSongsPlayHereInOneQueueWithFiles() throws Exception {
        app.settings.fullSongs = "SAMPLE";
        Track sample = new Track(Catalog.DEEZER, "1004", "Good Bones", "Low Sun", "", 180000, null), free = new Track(Catalog.AUDIUS, "aBc12", "Free as Air", "Open Studio", "", 201000, null), file = app.library.tracks().get(0);
        List<Track> l = new ArrayList<>();
        l.add(sample); l.add(free); l.add(file);
        app.play(l, 0, null);
        TestApp.await("sample", 6000, () -> app.state().playing && app.positionMs() > 50);
        assertEquals(sample, app.state().track);
        assertTrue("the length is that of the sample", app.state().durationMs < 5000);
        app.provider().next();
        TestApp.await("free song", 6000, () -> app.state().playing && free.equals(app.state().track));
        app.provider().next();
        TestApp.await("own file", 6000, () -> app.state().playing && file.equals(app.state().track));
        assertEquals(3, app.local.queue().size());
    }

    @Test public void skippingWhileLoadingPlaysOnlyTheLastChoice() throws Exception {
        app.settings.fullSongs = "SAMPLE";
        List<Track> l = new ArrayList<>();
        for (int i = 0; i < 6; i++) l.add(new Track(Catalog.DEEZER, String.valueOf(1000 + i), "Song " + i, "X", "", 0, null));
        app.play(l, 0, null);
        for (int i = 0; i < 5; i++) app.provider().next();
        TestApp.await("last", 6000, () -> app.state().playing && app.state().track.title.equals("Song 5"));
        Thread.sleep(400);
        assertEquals("Song 5", app.state().track.title);
        app.play(l, 1, null);
        app.provider().pause();
        Thread.sleep(600);
        assertFalse("pausing while it loads keeps it quiet", app.state().playing);
        app.provider().play();
        TestApp.await("resumes", 3000, () -> app.state().playing);
    }

    @Test public void aSearchedSongOpensWholeWithoutAnySetup() throws Exception {
        app.play(java.util.Collections.singletonList(new Track(Catalog.DEEZER, "1005", "Seventeen Floors", "Mira Vale", "", 185000, null)), 0, null);
        TestApp.await("page", 6000, () -> !opened.isEmpty());
        assertEquals("https://music.youtube.com/watch?v=AUDIOaudio1", opened.get(0));
        opened.clear();
        app.play(java.util.Collections.singletonList(new Track(Catalog.DEEZER, "1002", "Moonlight Tax", "Ferrous", "", 164000, null)), 0, null);
        TestApp.await("search page", 6000, () -> !opened.isEmpty());
        assertTrue(opened.get(0).startsWith("https://music.youtube.com/search?q=Ferrous"));
    }

    @Test public void artistPicturesNeedTheExactName() throws Exception {
        TestApp.await("picture", 4000, () -> app.catalog.artistPicture("mira vale") != null);
        assertTrue(app.catalog.artistPicture("Mira Vale").endsWith("/pic/artist/1"));
        app.catalog.artistPicture("Mira Valentine");
        Thread.sleep(700);
        assertNull("a similar name is not enough", app.catalog.artistPicture("Mira Valentine"));
        app.settings.onlinePictures = false;
        int before = web.asked.size();
        assertNull(app.catalog.artistPicture("Ferrous"));
        assertNull(app.catalog.cover(app.library.tracks().get(0)));
        Thread.sleep(200);
        assertEquals("nothing is sent when pictures are off", before, web.asked.size());
    }

    @Test public void recognisesEveryKindOfLink() {
        String[][] c = {{"https://www.youtube.com/playlist?list=PLabcdefghijklmnop", "YOUTUBE_LIST"}, {"https://music.youtube.com/playlist?list=PLabcdefghijklmnop&si=xx", "YOUTUBE_LIST"}, {"https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabcdefghijklmnop&index=3", "YOUTUBE_LIST"},
            {"https://youtu.be/dQw4w9WgXcQ?si=1", "YOUTUBE_SONG"}, {"https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ", "YOUTUBE_SONG"}, {"https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=ab", "SPOTIFY_LIST"}, {"https://open.spotify.com/intl-de/playlist/37i9dQZF1DXcBWIGoYBM5M", "SPOTIFY_LIST"},
            {"spotify:playlist:37i9dQZF1DXcBWIGoYBM5M", "SPOTIFY_LIST"}, {"https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC", "SPOTIFY_OTHER"}, {"https://music.apple.com/us/album/harbor/1440857781?i=1", "APPLE_ALBUM"}, {"https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb", "APPLE_LIST"},
            {"https://www.deezer.com/en/playlist/908622995", "DEEZER_LIST"}, {"https://www.deezer.com/album/302127", "DEEZER_ALBUM"}, {"A - B\nC - D", "SONGS"}, {"hello", "UNKNOWN"}, {"", "UNKNOWN"}, {null, "UNKNOWN"}, {dir.toString(), "FOLDER"}, {"\"" + dir.resolve("s.wav") + "\"", "FILE"}};
        for (String[] k : c) assertEquals(String.valueOf(k[0]), k[1], Link.of(k[0]).kind.name());
        assertEquals("pl.f4d106fed2bd41149aaacabb233eb5eb", Link.of(c[10][0]).id);
        assertEquals("1440857781", Link.of(c[9][0]).id);
    }

    @Test public void addsListsFromEverywhere() throws Exception {
        Object[] got = new Object[1];
        Voxle.Added a = (p, o) -> got[0] = p != null ? p : o;
        assertNull(app.add("https://www.deezer.com/playlist/9", a));
        TestApp.await("all pages", 8000, () -> ((Catalog.Group) got[0]).tracks.size() == 230);
        assertEquals("Late bus home", ((Catalog.Group) got[0]).title);
        app.saveGroup((Catalog.Group) got[0]);
        assertEquals(230, app.library.playlists().get(0).tracks.size());

        assertNull(app.add("https://music.apple.com/us/album/harbor/1440857781", a));
        TestApp.await("apple album", 4000, () -> got[0] instanceof Playlist);
        assertEquals("Harbor", ((Playlist) got[0]).name);
        assertEquals("the song that is here plays from the file", "local", ((Playlist) got[0]).tracks.get(0).provider);
        assertEquals(YouTube.ID, ((Playlist) got[0]).tracks.get(1).provider);

        got[0] = null;
        assertNull(app.add("Night Ferry - Salt\nSomeone - Else", a));
        TestApp.await("pasted", 3000, () -> got[0] != null);
        assertEquals(2, ((Playlist) got[0]).tracks.size());

        assertNotNull(app.add("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", a));
        assertTrue("kept for when Spotify is connected", app.spotify.linked("37i9dQZF1DXcBWIGoYBM5M"));
        assertNotNull(app.add("https://music.apple.com/us/playlist/x/pl.f4d106fed2bd41149aaacabb233eb5eb", a));
        assertNotNull(app.add("what is this", a));
    }

    private static int post(String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        if (body != null) { c.setDoOutput(true); c.setRequestMethod("POST"); try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); } }
        int s = c.getResponseCode();
        try (InputStream in = s < 400 ? c.getInputStream() : c.getErrorStream()) { if (in != null) while (in.read() >= 0) { /* drain */ } }
        return s;
    }

    @Test public void readsAYouTubePlaylistWithoutAKeyAndKeepsIt() throws Exception {
        Object[] got = new Object[1];
        app.add("https://www.youtube.com/playlist?list=PLabcdefghijklmnop", (p, o) -> got[0] = o);
        TestApp.await("page opens", 3000, () -> !opened.isEmpty());
        String page = opened.get(0), root = page.substring(0, page.indexOf('/', 8));
        assertTrue(page, page.startsWith("http://127.0.0.1:"));
        assertEquals("no secret, no page", 404, post(root + "/", null));
        assertEquals("nor any answer", 404, post(root + "/ids?k=wrong", "aaaaaaaaaaa"));
        assertEquals(200, post(page, null));
        assertEquals(200, post(root + "/ids" + page.substring(page.indexOf('?')), "aaaaaaaaaaa,bbbbbbbbbbb,<script>,aaaaaaaaaaa"));
        YouTube.List2 l = (YouTube.List2) got[0];
        TestApp.await("names", 5000, () -> l.tracks.size() == 2 && l.status.isEmpty());
        assertEquals("Video song", l.tracks.get(0).title);
        app.close();
        app = open();
        assertEquals("still there after a restart", 2, app.youtube.linked().get(0).tracks.size());
    }
}
