package dev.voxle.core;

import dev.voxle.core.audio.PcmSink;
import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Tests for bugs fixed and features added in Voxle 0.6.0 (Minecraft 26.2). */
public final class Features262Test {
    private static Platform stubPlatform(final Path dir) {
        return new Platform() {
            @Override public Path dataDir() { return dir; }
            @Override public void openUrl(String url) {}
            @Override public void openFolder(Path folder) {}
            @Override public String clipboard() { return ""; }
            @Override public List<? extends KeyBind> keyBinds() { return Collections.emptyList(); }
            @Override public boolean bedWars() { return true; }
        };
    }

    private static PcmSink nullSink() {
        return new PcmSink() {
            @Override public void open(int rate) throws IOException {}
            @Override public void write(byte[] data, int len) {}
            @Override public long queuedFrames() { return 0; }
            @Override public void flush() {}
            @Override public void close() {}
        };
    }

    @Test public void sleepTimerCyclesAndClears() throws Exception {
        Path dir = Files.createTempDirectory("voxle-sleep");
        Voxle.Endpoints ep = new Voxle.Endpoints();
        ep.secretsDir = dir.resolve("secrets");
        ep.oldSecretsDir = dir.resolve("old");
        Voxle app = new Voxle(stubPlatform(dir), nullSink(), ep);
        try {
            assertEquals(0, app.sleepTimerMinutes());
            assertEquals(0, app.sleepTimerRemainingMs());
            int[] expected = {15, 30, 45, 60, 90, 0};
            for (int m : expected) {
                app.cycleSleepTimer();
                assertEquals(m, app.sleepTimerMinutes());
                if (m > 0) assertTrue(app.sleepTimerRemainingMs() > 0);
                else assertEquals(0, app.sleepTimerRemainingMs());
            }
        } finally {
            app.close();
        }
    }

    @Test public void repeatModeClampsOutOfRange() throws Exception {
        Path dir = Files.createTempDirectory("voxle-repeat");
        Voxle.Endpoints ep = new Voxle.Endpoints();
        ep.secretsDir = dir.resolve("secrets");
        ep.oldSecretsDir = dir.resolve("old");
        Voxle app = new Voxle(stubPlatform(dir), nullSink(), ep);
        try {
            app.settings.repeat = 99;
            assertEquals(RepeatMode.ONE, app.local.state().repeat);
            app.settings.repeat = -5;
            assertEquals(RepeatMode.OFF, app.local.state().repeat);
        } finally {
            app.close();
        }
    }

    @Test public void extensionlessTrackDoesNotCrashLyricsLookup() throws Exception {
        Path dir = Files.createTempDirectory("voxle-noext");
        Path file = dir.resolve("songwithoutext");
        Files.write(file, new byte[] {0, 1, 2});
        Path lrc = dir.resolve("songwithoutext.lrc");
        Files.writeString(lrc, "[00:01.00]Hello 26.2\n");
        Voxle.Endpoints ep = new Voxle.Endpoints();
        ep.secretsDir = dir.resolve("secrets");
        ep.oldSecretsDir = dir.resolve("old");
        Voxle app = new Voxle(stubPlatform(dir), nullSink(), ep);
        try {
            app.settings.onlineLyrics = false;
            Track t = new Track("local", file.toString(), "NoExt", "Artist", "", 10000, null);
            app.lyrics.load(t, false);
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline && app.lyrics.current().state == dev.voxle.core.lyrics.LyricsService.State.LOADING) {
                Thread.sleep(20);
            }
            assertEquals(dev.voxle.core.lyrics.LyricsService.State.READY, app.lyrics.current().state);
            assertEquals("LRC file", app.lyrics.current().source);
        } finally {
            app.close();
        }
    }

    @Test public void bedDuckClampsSafely() throws Exception {
        Path dir = Files.createTempDirectory("voxle-duck");
        Voxle.Endpoints ep = new Voxle.Endpoints();
        ep.secretsDir = dir.resolve("secrets");
        ep.oldSecretsDir = dir.resolve("old");
        Voxle app = new Voxle(stubPlatform(dir), nullSink(), ep);
        try {
            app.settings.bedDuck = 5.0f;
            app.game(true, true);
            assertTrue(app.fighting());
            app.settings.bedDuck = -2.0f;
            app.game(true, false);
            assertTrue(app.fighting());
        } finally {
            app.close();
        }
    }

    @Test public void spectrumSeparatesBassAndTreble() {
        int rate = 44100;
        int frames = 2048;
        dev.voxle.core.audio.Spectrum low = new dev.voxle.core.audio.Spectrum();
        low.setSampleRate(rate);
        dev.voxle.core.audio.Spectrum high = new dev.voxle.core.audio.Spectrum();
        high.setSampleRate(rate);

        float[] bassBuf = new float[frames * 2];
        float[] trebBuf = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            float b = (float) Math.sin(2.0 * Math.PI * 95.0 * i / rate) * 0.8f;
            float t = (float) Math.sin(2.0 * Math.PI * 6500.0 * i / rate) * 0.8f;
            bassBuf[i * 2] = bassBuf[i * 2 + 1] = b;
            trebBuf[i * 2] = trebBuf[i * 2 + 1] = t;
        }
        low.analyze(bassBuf, frames);
        high.analyze(trebBuf, frames);

        float[] lb = new float[dev.voxle.core.audio.Spectrum.BANDS];
        float[] hb = new float[dev.voxle.core.audio.Spectrum.BANDS];
        low.copy(lb);
        high.copy(hb);
        assertTrue("Expected low tone to light bass > treble", lb[1] > hb[1] && lb[1] > lb[10]);
        assertTrue("Expected high tone to light treble > bass", hb[10] > lb[10] && hb[10] > hb[1]);
        assertTrue(low.bass() > high.bass());
    }

    @Test public void stopAfterTrackAndSleepTimerAreMutuallyExclusive() throws Exception {
        Path dir = Files.createTempDirectory("voxle-stopafter");
        Voxle.Endpoints ep = new Voxle.Endpoints();
        ep.secretsDir = dir.resolve("secrets");
        ep.oldSecretsDir = dir.resolve("old");
        Voxle app = new Voxle(stubPlatform(dir), nullSink(), ep);
        try {
            app.setSleepTimerMinutes(15);
            assertEquals(15, app.sleepTimerMinutes());
            assertNotNull(app.sleepTimerText());
            assertFalse(app.stopAfterTrack());

            app.toggleStopAfterTrack();
            assertTrue(app.stopAfterTrack());
            assertEquals(0, app.sleepTimerMinutes());
            assertEquals("After song", app.sleepTimerText());

            app.setSleepTimerMinutes(30);
            assertFalse(app.stopAfterTrack());
            assertEquals(30, app.sleepTimerMinutes());
        } finally {
            app.close();
        }
    }

    @Test public void sleepTimerAndVisualizerSettingsPersist() throws Exception {
        Path dir = Files.createTempDirectory("voxle-vispersist");
        Settings s1 = new Settings(dir);
        s1.hudVisualizer = false;
        s1.visualizerStyle = Settings.VisualizerStyle.MIRROR;
        s1.hudSleepTimer = false;
        s1.changed();
        s1.flush();

        Settings s2 = new Settings(dir);
        assertFalse(s2.hudVisualizer);
        assertEquals(Settings.VisualizerStyle.MIRROR, s2.visualizerStyle);
        assertFalse(s2.hudSleepTimer);
    }

    @Test public void remainingQueueDurationSumsCurrentAndUpcoming() {
        Settings s = new Settings(java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "voxle-qdur-" + System.nanoTime()));
        dev.voxle.core.provider.LocalProvider lp = new dev.voxle.core.provider.LocalProvider(s, nullSink(), msg -> {});
        try {
            Track a = new Track("local", "/a.mp3", "A", "", "", 120000, null);
            Track b = new Track("local", "/b.mp3", "B", "", "", 180000, null);
            lp.playAll(java.util.Arrays.asList(a, b), 0);
            assertEquals(300000L, lp.remainingQueueDurationMs());
        } finally {
            lp.close();
        }
    }

    @Test public void dropFileImportsLrcIntoLyricsDir() throws Exception {
        Path dir = Files.createTempDirectory("voxle-droplrc");
        Path dropped = dir.resolve("demo.lrc");
        Files.writeString(dropped, "[00:00.50]Dropped lyric\n");
        Voxle.Endpoints ep = new Voxle.Endpoints();
        ep.secretsDir = dir.resolve("secrets");
        ep.oldSecretsDir = dir.resolve("old");
        Voxle app = new Voxle(stubPlatform(dir), nullSink(), ep);
        try {
            app.dropFile(dropped.toFile());
            assertTrue(Files.isRegularFile(app.lyrics.userDir().resolve("demo.lrc")));
        } finally {
            app.close();
        }
    }
}
