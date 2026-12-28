package dev.voxle.core.audio;

import static org.junit.Assert.*;

import dev.voxle.core.TestApp;
import dev.voxle.core.library.AudioTags;
import dev.voxle.core.library.Library;
import dev.voxle.core.model.Track;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.Test;

public class FormatsTest {
    private static File res(String n) throws Exception { return new File(FormatsTest.class.getResource("/" + n).toURI()); }

    @Test public void videoIsNeverMusic() {
        for (String n : new String[] {"a.mp4", "a.MP4", "a.mov", "a.webm", "a.mkv", "a.avi", "a.txt", "a.sfk"}) assertFalse(n, Decoders.supports(n));
        for (String n : new String[] {"a.FLAC", "a.m4a", "a.mp3", "a.opus", "a.wma", "a.aiff", "a.ape", "a.wv"}) assertTrue(n, Decoders.supports(n));
    }

    @Test public void tagsAndCoversOfEveryContainer() throws Exception {
        for (String n : new String[] {"tone.flac", "tone.m4a", "lossless.m4a", "tone.opus"}) {
            AudioTags t = AudioTags.read(res(n), true);
            assertEquals(n, "T\u00ebst", t.title);
            assertEquals(n, "\u00c4rtist", t.artist);
            assertEquals(n, "Alb\u00fcm", t.album);
            if (n.equals("tone.flac") || n.equals("tone.m4a")) assertNotNull(n, javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(t.art)));
        }
    }

    @Test public void contentBeatsTheFileName() throws Exception {
        Path d = Files.createTempDirectory("names");
        Files.copy(res("tone.flac").toPath(), d.resolve("a.mp3"));
        try (PcmSource s = Decoders.open(d.resolve("a.mp3").toFile())) { assertEquals(8000, s.durationMs(), 1); }
    }

    @Test public void damagedFilesFailCleanly() throws Exception {
        Path d = Files.createTempDirectory("broken");
        java.util.Random r = new java.util.Random(1);
        for (String n : new String[] {"tone.flac", "tone.m4a", "lossless.m4a", "tone.aac", "tone.aiff"}) {
            byte[] good = Files.readAllBytes(res(n).toPath());
            for (int k = 0; k < 40; k++) {
                byte[] b = k % 4 == 0 ? java.util.Arrays.copyOf(good, r.nextInt(good.length)) : good.clone();
                for (int i = 0; i < 20 && b.length > 200; i++) b[(k % 2 == 0 ? 100 : b.length / 2) + r.nextInt(Math.max(1, b.length / 2 - 100))] = (byte) r.nextInt();
                Path p = d.resolve(k + n);
                Files.write(p, b);
                AudioTags.read(p.toFile(), true);
                float[] out = new float[2048];
                try (PcmSource s = Decoders.open(p.toFile())) {
                    long frames = 0;
                    for (int x; (x = s.read(out, 1024)) >= 0;) { frames += x; assertTrue("endless " + p, frames < 10000000); }
                    s.seek(4000);
                    s.read(out, 1024);
                } catch (java.io.IOException expected) { /* a clear error is fine, anything else is not */ }
            }
        }
    }

    @Test public void soundEffectsStayOut() throws Exception {
        Path dir = Files.createTempDirectory("lib"), dl = dir.resolve("Downloads");
        TestApp.wav(dl.resolve("Song.wav"), 40, 8000, 300);
        TestApp.wav(dl.resolve("Voice clip.wav"), 12, 8000, 300);
        TestApp.wav(dl.resolve("SFX/SFX/Long boom.wav"), 45, 8000, 300);
        TestApp.wav(dl.resolve("SFX/__MACOSX/x.wav"), 45, 8000, 300);
        TestApp.wav(dl.resolve("Albums/One.wav"), 40, 8000, 300);
        TestApp.wav(dl.resolve("._Song.wav"), 40, 8000, 300);
        Files.write(dl.resolve("clip.mp4"), new byte[5000]);
        ExecutorService io = Executors.newSingleThreadExecutor();
        Library l = new Library(dir.resolve("data"), io);
        l.addFolder(dl.toFile());
        TestApp.await("scan", 5000, () -> !l.isScanning());
        assertEquals(2, l.tracks().size());
        assertEquals(1, l.skipped());
        l.filter(0, true);
        assertEquals("short clips come back without a new scan", 3, l.tracks().size());
        l.hide(dl.resolve("Albums").toString());
        assertEquals(2, l.tracks().size());
        l.filter(30, false);
        TestApp.await("scan", 5000, () -> !l.isScanning());
        assertEquals(2, l.tracks().size());
        Track t = l.tracks().get(0);
        l.setLyricOffset(t, 500);
        l.save();
        Library again = new Library(dir.resolve("data"), io);
        assertEquals("choices are remembered", 2, again.tracks().size());
        assertEquals(500, again.lyricOffset(t));
        l.unhideAll();
        assertEquals(3, l.tracks().size());
        l.addFolder(dl.resolve("SFX").toFile());
        l.filter(30, true);
        TestApp.await("scan", 5000, () -> !l.isScanning());
        l.rescan();
        TestApp.await("scan", 5000, () -> !l.isScanning());
        assertEquals("a folder added on purpose is read", 3, l.tracks().size());
        io.shutdown();
    }
}
