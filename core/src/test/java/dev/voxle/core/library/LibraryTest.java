package dev.voxle.core.library;

import static org.junit.Assert.*;

import dev.voxle.core.TestApp;
import dev.voxle.core.model.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class LibraryTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void playlistsFavoritesAndSearchPersist() throws Exception {
        Path dir = tmp.getRoot().toPath();
        for (String n : new String[] {"Mira Vale - Redstone Heart", "Ferrous - Glass Harbor", "Ferrous - Low Tide"}) TestApp.wav(dir.resolve("music/" + n + ".wav"), 0.2, 8000, 200);
        ExecutorService io = Executors.newSingleThreadExecutor();
        Library a = new Library(dir, io);
        a.filter(0, true);
        a.rescan();
        TestApp.await("scan", 5000, () -> !a.isScanning());
        assertEquals(3, a.tracks().size());
        assertEquals(2, a.search("ferr").size());
        assertEquals(1, a.search("harbor FERROUS").size());
        Playlist p = a.createPlaylist("  Mine  ");
        assertTrue(a.addToPlaylist(p.id, a.tracks().get(0)));
        assertFalse("no duplicates", a.addToPlaylist(p.id, a.tracks().get(0)));
        a.addToPlaylist(p.id, a.tracks().get(1));
        a.moveInPlaylist(p.id, a.tracks().get(1), -1);
        a.renamePlaylist(p.id, "Caves");
        a.deletePlaylist(a.createPlaylist("Temp").id);
        a.toggleFavorite(a.tracks().get(2));
        a.played(a.tracks().get(0));
        a.played(a.tracks().get(1));
        a.played(a.tracks().get(0));
        a.save();
        Library b = new Library(dir, io);
        b.filter(0, true);
        assertEquals(1, b.playlists().size());
        assertEquals("Caves", b.playlists().get(0).name);
        assertEquals(a.tracks().get(1), b.playlists().get(0).tracks.get(0));
        assertTrue(b.isFavorite(a.tracks().get(2)));
        assertEquals(2, b.recent().size());
        assertEquals(a.tracks().get(0), b.recent().get(0));
        io.shutdownNow();
    }

    @Test public void corruptLibraryIsKeptAside() throws Exception {
        Path dir = tmp.getRoot().toPath();
        Files.write(dir.resolve("library.json"), "{oops".getBytes(StandardCharsets.UTF_8));
        ExecutorService io = Executors.newSingleThreadExecutor();
        assertTrue(new Library(dir, io).playlists().isEmpty());
        assertTrue(Files.exists(dir.resolve("library.json.bad")));
        io.shutdownNow();
    }

    private static void frame(ByteArrayOutputStream o, String id, byte[] body) throws IOException {
        DataOutputStream d = new DataOutputStream(o);
        d.writeBytes(id);
        d.writeInt(body.length);
        d.writeShort(0);
        d.write(body);
    }

    private static byte[] cat(Object... parts) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (Object p : parts) if (p instanceof Integer) o.write((Integer) p); else o.write((byte[]) p);
        return o.toByteArray();
    }

    @Test public void id3TagsArtAndTimedLyrics() throws Exception {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        frame(f, "TIT2", cat(1, "Ünïcode ☾".getBytes("UTF-16"), 0, 0));
        frame(f, "TPE1", cat(0, "Someone".getBytes("ISO-8859-1")));
        frame(f, "APIC", cat(0, "image/png".getBytes("US-ASCII"), 0, 3, 0, new byte[] {1, 2, 3}));
        frame(f, "SYLT", cat(3, "eng".getBytes("US-ASCII"), 2, 1, 0, "\nhel".getBytes("UTF-8"), 0, new byte[] {0, 0, 3, (byte) 0xe8}, "lo ".getBytes("UTF-8"), 0, new byte[] {0, 0, 7, (byte) 0xd0}));
        int n = f.size();
        byte[] all = cat("ID3".getBytes("US-ASCII"), 3, 0, 0, n >> 21 & 127, n >> 14 & 127, n >> 7 & 127, n & 127, f.toByteArray(), new byte[64]);
        File file = tmp.newFile("x.mp3");
        Files.write(file.toPath(), all);
        AudioTags t = AudioTags.read(file, true);
        assertEquals("Ünïcode ☾", t.title);
        assertEquals("Someone", t.artist);
        assertArrayEquals(new byte[] {1, 2, 3}, t.art);
        dev.voxle.core.lyrics.Lyrics l = dev.voxle.core.lyrics.LrcParser.parse(t.syncedLyrics);
        assertEquals("hello", l.lines.get(0).text);
        assertEquals(2000, l.lines.get(0).words.get(1).startMs);
    }
}
