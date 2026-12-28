package dev.voxle.core.provider;

import static org.junit.Assert.*;

import dev.voxle.core.FakeCatalog;
import dev.voxle.core.TestApp;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.Genre;
import dev.voxle.core.online.Whole;
import dev.voxle.core.Settings;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Whole songs from open databases, and genre pages. */
public class WholeTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private final ExecutorService exec = Executors.newFixedThreadPool(2);
    private FakeCatalog web;

    @Before public void start() throws Exception { web = new FakeCatalog(); }
    @After public void stop() { exec.shutdownNow(); web.close(); }

    private Whole whole() { return new Whole(exec, tmp.getRoot().toPath(), web.url(), web.url(), web.url(), web.url()); }

    private String find(Whole w, Track t) throws Exception {
        BlockingQueue<String> q = new ArrayBlockingQueue<String>(1);
        w.find(t, id -> q.add(id == null ? "none" : id));
        return q.poll(8, TimeUnit.SECONDS);
    }

    private static Track song(int n, String title, String artist, int seconds) { return new Track(Catalog.DEEZER, String.valueOf(1000 + n), title, artist, "", seconds * 1000L, null); }

    @Test public void prefersTheRecordingThenAVideoThatReallyFits() throws Exception {
        assertEquals("the audio, not the video", "AUDIOaudio1", find(whole(), song(5, "Seventeen Floors", "Mira Vale", 185)));
        assertEquals("right artist, closest length", "RIGHTright1", find(whole(), song(2, "Moonlight Tax", FakeCatalog.ARTISTS[10], 164)));
        assertEquals("another artist's song of that name is refused", "none", find(whole(), song(2, "Moonlight Tax", "Ferrous", 164)));
        int calls = web.asked.size();
        assertEquals("remembered next time", "RIGHTright1", find(whole(), song(2, "Moonlight Tax", FakeCatalog.ARTISTS[10], 164)));
        assertEquals(calls, web.asked.size());
    }

    @Test public void genresFillWithSongsArtistsAndLists() throws Exception {
        Catalog c = new Catalog(new Settings(tmp.getRoot().toPath()), exec, tmp.getRoot().toPath(), web.url(), web.url(), web.url());
        assertTrue(Genre.all().size() >= 20);
        for (Genre g : Genre.all()) {
            c.load(g);
            TestApp.await(g.name, 8000, () -> !g.status.equals("Loading songs"));
            if (g.name.equals("Slowed + reverb")) { assertTrue("only songs that are slowed", g.songs.isEmpty()); continue; }
            if (g.name.equals("Pop")) { TestApp.await("artists", 4000, () -> !g.artists.isEmpty() && !g.playlists.isEmpty() && !g.whole.isEmpty()); assertEquals(24, g.songs.size()); assertEquals("Pop", c.songs(g).title); }
        }
        c.close();
    }
}
