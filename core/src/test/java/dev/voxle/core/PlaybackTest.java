package dev.voxle.core;

import static org.junit.Assert.*;

import dev.voxle.core.model.*;
import dev.voxle.core.ui.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class PlaybackTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Voxle app;
    private TestApp.FakeSink sink;

    private void start(double speed, double... seconds) throws Exception {
        Path dir = tmp.getRoot().toPath();
        for (int i = 0; i < seconds.length; i++) TestApp.wav(dir.resolve("music/T" + i + ".wav"), seconds[i], 22050, 220 + 40 * i);
        sink = new TestApp.FakeSink(speed);
        app = new Voxle(TestApp.platform(dir), sink, TestApp.offline(dir));
        TestApp.await("scan", 5000, () -> !app.library.isScanning() && app.library.tracks().size() == seconds.length);
    }

    @After public void stop() { if (app != null) app.close(); }

    @Test public void playsInOrderAndStopsAtTheEnd() throws Exception {
        start(20, 1, 1, 1);
        app.play(app.library.tracks(), 0, null);
        TestApp.await("last song", 5000, () -> app.state().track.title.equals("T2"));
        TestApp.await("end", 5000, () -> !app.state().playing);
        assertEquals("every frame of all three songs", 3 * 22050 * 4, sink.size(), 22050 * 0.02);
        assertEquals("one output line, opened once", 1, sink.opened.size());
        assertFalse(sink.overlapping);
    }

    @Test public void changingModesAndMenusNeverTouchesPlayback() throws Exception {
        start(1, 30);
        app.play(app.library.tracks(), 0, null);
        TestApp.await("start", 3000, () -> app.positionMs() > 200);
        PlayerSurface ui = new PlayerSurface(app);
        Canvas none = (i, c, a, b, d, e, f, g) -> {};
        double before = app.positionMs();
        long t0 = System.nanoTime();
        for (int i = 0; i < 30; i++) {
            app.setMode(DisplayMode.values()[i % 3]);
            if (i % 2 == 0) { ui.show(); ui.draw(none, 1280, 720); } else ui.hide();
            app.toggleLyrics();
            app.tick();
            Thread.sleep(20);
            assertTrue(app.state().playing);
        }
        double wall = (System.nanoTime() - t0) / 1e6, heard = app.positionMs() - before;
        assertEquals("kept real time without restarting", wall, heard, 130);
        assertEquals(1, sink.opened.size());
        ui.close();
    }

    @Test public void pauseAndResumeContinuesFromTheSamePlace() throws Exception {
        start(1, 30);
        app.play(app.library.tracks(), 0, null);
        TestApp.await("start", 3000, () -> app.positionMs() > 400);
        app.togglePlay();
        Thread.sleep(400);
        double paused = app.positionMs();
        int size = sink.size();
        Thread.sleep(300);
        assertEquals("position holds", paused, app.positionMs(), 0.5);
        assertEquals("silent while paused", size, sink.size());
        app.togglePlay();
        Thread.sleep(300);
        assertTrue(app.positionMs() > paused + 100 && app.positionMs() < paused + 500);
    }

    @Test public void seekIsAccurateAndRapidSkippingKeepsOneSong() throws Exception {
        start(1, 30, 30, 30);
        app.play(app.library.tracks(), 0, null);
        app.provider().seek(20000);
        TestApp.await("seek", 2000, () -> app.positionMs() > 20050);
        assertTrue(app.positionMs() < 21000);
        for (int i = 0; i < 40; i++) { app.play(app.library.tracks(), i % 3, null); app.provider().next(); }
        Thread.sleep(300);
        assertEquals("T1", app.state().track.title);
        assertTrue(app.state().playing && app.positionMs() < 1500);
        assertFalse(sink.overlapping);
        assertEquals(1, sink.opened.size());
    }

    @Test public void volumeChangesAreSmooth() throws Exception {
        start(0, 3);
        app.provider().setVolume(1);
        app.play(app.library.tracks(), 0, null);
        TestApp.await("data", 3000, () -> sink.size() > 40000);
        app.provider().setVolume(0.1f);
        TestApp.await("end", 5000, () -> !app.state().playing);
        byte[] b = sink.bytes();
        int prev = 0, jump = 0;
        for (int i = 0; i + 3 < b.length; i += 4) { int v = (short) (b[i] & 255 | b[i + 1] << 8); jump = Math.max(jump, Math.abs(v - prev)); prev = v; }
        // A 220 Hz tone at this level moves at most ~755 per sample by itself.
        assertTrue("largest step " + jump, jump < 800);
    }

    @Test public void brokenFilesAreSkippedAndCloseReleasesEverything() throws Exception {
        Path bad = tmp.getRoot().toPath().resolve("music/A bad.mp3");
        Files.createDirectories(bad.getParent());
        Files.write(bad, new byte[5000]);
        Path dir = tmp.getRoot().toPath();
        TestApp.wav(dir.resolve("music/B good.wav"), 20, 22050, 200);
        sink = new TestApp.FakeSink(1);
        app = new Voxle(TestApp.platform(dir), sink, TestApp.offline(dir));
        TestApp.await("scan", 5000, () -> !app.library.isScanning() && app.library.tracks().size() == 2);
        app.play(app.library.tracks(), 0, null);
        TestApp.await("skip", 3000, () -> app.state().playing && app.state().track.title.equals("B good"));
        TestApp.await("sound", 3000, () -> app.positionMs() > 100);
        app.close();
        assertFalse("device closed", sink.open);
        int size = sink.size();
        Thread.sleep(150);
        assertEquals("no sound after close", size, sink.size());
        for (Thread t : Thread.getAllStackTraces().keySet()) assertNotEquals("Voxle Audio", t.getName());
    }

    @Test public void settingsSurviveARestart() throws Exception {
        start(1, 1);
        app.settings.skyMotion = Settings.SkyMotion.ORBIT;
        app.settings.skyColorA = 0x123456;
        app.settings.skyMaxWords = 7;
        app.settings.defaultMode = DisplayMode.SKY;
        app.provider().setVolume(0.33f);
        app.close();
        Settings s = new Settings(tmp.getRoot().toPath());
        assertEquals(Settings.SkyMotion.ORBIT, s.skyMotion);
        assertEquals(0x123456, s.skyColorA);
        assertEquals(7, s.skyMaxWords);
        assertEquals(DisplayMode.SKY, s.defaultMode);
        assertEquals(0.33f, s.volume, 1e-6);
    }

    @Test public void shuffleAndRepeat() {
        List<Track> l = new ArrayList<>();
        for (int i = 0; i < 20; i++) l.add(new Track("local", "" + i, "" + i, "", "", 0, null));
        dev.voxle.core.provider.PlayQueue q = new dev.voxle.core.provider.PlayQueue(new Random(4));
        q.set(l, 5, true);
        assertEquals("the chosen song plays first", "5", q.current().uri);
        Set<Track> seen = new HashSet<>();
        do seen.add(q.current()); while (q.next(RepeatMode.OFF, false) != null);
        assertEquals("every song once", 20, seen.size());
        Track cur = q.current();
        q.setShuffle(false);
        assertEquals(cur, q.current());
        assertEquals(l, q.tracks());
        assertEquals(cur, q.next(RepeatMode.ONE, false));
        assertNotEquals(cur, q.next(RepeatMode.ALL, true));
    }
}
