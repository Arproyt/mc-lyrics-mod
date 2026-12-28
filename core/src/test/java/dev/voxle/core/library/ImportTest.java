package dev.voxle.core.library;

import static org.junit.Assert.*;

import dev.voxle.core.TestApp;
import dev.voxle.core.model.Track;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class ImportTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Library lib;
    private ExecutorService io;

    @Before public void open() throws Exception {
        Path dir = tmp.getRoot().toPath();
        String[] artists = {"Mira Vale", "Ferrous", "Oslo Parade", "June Atlas"};
        for (int i = 0; i < 40; i++) TestApp.wav(dir.resolve("music/" + artists[i % 4] + " - Song " + i + ".wav"), 0.1, 8000, 200);
        io = Executors.newSingleThreadExecutor();
        lib = new Library(dir, io);
        lib.filter(0, true);
        lib.rescan();
        TestApp.await("scan", 5000, () -> !lib.isScanning() && lib.tracks().size() == 40);
    }

    @After public void close() { io.shutdownNow(); }

    private PlaylistImport.Result parse(String ext, String text) throws Exception { return PlaylistImport.parse("My_list", ext, text, null, lib); }

    @Test public void appleMusicTextInUtf16() throws Exception {
        String t = "Name\tArtist\tComposer\tAlbum\tTime\tLocation\rSong 1\tFerrous\t\tLow Tide\t200\t\rSnow ❄ Day\tOutsider\t\tCold\t181\t\r";
        byte[] raw = t.getBytes(StandardCharsets.UTF_16LE), b = new byte[raw.length + 2];
        b[0] = (byte) 0xff; b[1] = (byte) 0xfe;
        System.arraycopy(raw, 0, b, 2, raw.length);
        PlaylistImport.Result r = parse("txt", PlaylistImport.decode(b));
        assertEquals("My list", r.name);
        assertEquals(1, r.local);
        assertEquals("local", r.tracks.get(0).provider);
        assertEquals("Snow ❄ Day", r.tracks.get(1).title);
        assertEquals("q:Outsider Snow ❄ Day", r.tracks.get(1).uri);
        assertEquals(181000, r.tracks.get(1).durationMs);
    }

    @Test public void spotifyAndTakeoutCsv() throws Exception {
        PlaylistImport.Result r = parse("csv", "Track URI,Track Name,Artist Name(s),Album Name,Track Duration (ms)\nspotify:track:9,\"Hello, \"\"you\"\"\",\"A, B\",X,1000\nspotify:track:8,Song 2 (Remastered 2011),Oslo Parade,Y,5\n");
        assertEquals("Hello, \"you\"", r.tracks.get(0).title);
        assertEquals("spotify", r.tracks.get(0).provider);
        assertEquals("matches the file on disk", "local", r.tracks.get(1).provider);
        r = parse("csv", "Video ID,Playlist Video Creation Timestamp\ndQw4w9WgXcQ,2024-01-01\nbad,x\n");
        assertEquals(1, r.tracks.size());
        assertEquals("dQw4w9WgXcQ", r.tracks.get(0).uri);
    }

    @Test public void m3uPlistAndPlainLines() throws Exception {
        assertEquals(2, parse("m3u8", "#EXTM3U\n#EXTINF:12,Ferrous - Song 5\nC:\\Music\\Ferrous - Song 5.wav\n#EXTINF:9,X - Y\nz.mp3").tracks.size());
        PlaylistImport.Result r = parse("xml", "<?xml version=\"1.0\"?><plist><dict><key>Tracks</key><dict><key>1</key><dict><key>Track ID</key><integer>1</integer><key>Name</key><string>Rock &#38; Roll</string><key>Artist</key><string>Z</string><key>Total Time</key><integer>5000</integer></dict><key>2</key><dict><key>Track ID</key><integer>2</integer><key>Name</key><string>Second</string></dict></dict><key>Playlists</key><array><dict><key>Name</key><string>L</string><key>Playlist Items</key><array><dict><key>Track ID</key><integer>2</integer></dict><dict><key>Track ID</key><integer>1</integer></dict></array></dict></array></dict></plist>");
        assertEquals("playlist order", "Second", r.tracks.get(0).title);
        assertEquals("Rock & Roll", r.tracks.get(1).title);
        assertEquals("Tame One", parse("txt", "1. Tame One – Drift\n\nJust a title").tracks.get(0).artist);
        Track itunes = parse("txt", "Drift\t3:41\tTame One\tOut West\tRock\nSecond\t0:59\tOther").tracks.get(0);
        assertEquals("Tame One", itunes.artist);
        assertEquals(221000, itunes.durationMs);
        try { parse("txt", "\n\n"); fail(); } catch (java.io.IOException expected) { /* says so */ }
    }

    @Test public void dailyMixes() {
        List<Mix> a = Mix.daily(lib, 100), b = Mix.daily(lib, 100), c = Mix.daily(lib, 101);
        assertTrue(a.size() >= 3 && a.size() <= 8);
        HashSet<String> titles = new HashSet<>();
        for (int i = 0; i < a.size(); i++) {
            assertEquals("stable all day", a.get(i).tracks, b.get(i).tracks);
            assertTrue(a.get(i).title, a.get(i).tracks.size() >= 6 && new HashSet<>(a.get(i).tracks).size() == a.get(i).tracks.size());
            assertFalse(a.get(i).about.isEmpty());
            assertTrue("every mix has its own name", titles.add(a.get(i).title));
        }
        boolean differs = false;
        for (int i = 0; i < Math.min(a.size(), c.size()); i++) differs |= !a.get(i).tracks.equals(c.get(i).tracks);
        assertTrue("new tomorrow", differs);
    }

    @Test public void listensAndAlbums() {
        Track t = lib.tracks().get(7);
        lib.listened(t); lib.listened(t); lib.listened(lib.tracks().get(3));
        assertEquals(t, lib.mostPlayed().get(0));
        lib.save();
        assertEquals(2, new Library(tmp.getRoot().toPath(), io).plays(t));
        assertTrue("no album tags here", Album.from(lib).isEmpty());
    }
}
