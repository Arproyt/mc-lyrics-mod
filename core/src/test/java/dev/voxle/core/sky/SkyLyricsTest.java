package dev.voxle.core.sky;

import static org.junit.Assert.*;

import dev.voxle.core.*;
import dev.voxle.core.lyrics.*;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.ui.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class SkyLyricsTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Voxle app;
    private SkyLyrics sky;
    private final SkyLyrics.View view = new SkyLyrics.View();
    private final List<float[]> quads = new ArrayList<>();
    private final Canvas record = (i, c, u0, v0, u1, v1, l, r) -> quads.add(c.clone());

    @Before public void start() throws Exception {
        Path dir = tmp.getRoot().toPath();
        TestApp.wav(dir.resolve("music/A - B.wav"), 40, 8000, 200);
        Files.write(dir.resolve("music/A - B.lrc"), "[00:02.00]<00:02.00>one <00:03.00>two <00:04.00>three\n[00:06.00]four five\n[00:09.00]".getBytes("UTF-8"));
        app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        TestApp.await("scan", 5000, () -> !app.library.isScanning() && !app.library.tracks().isEmpty());
        app.play(app.library.tracks(), 0, null);
        TestApp.await("lyrics", 5000, () -> { app.tick(); return app.lyrics.current().state == LyricsService.State.READY; });
        app.local.pause();
        app.setMode(DisplayMode.SKY);
        app.settings.skySmoothness = 0.2f;
        app.settings.skyLayout = Settings.SkyLayout.SKY;
        sky = new SkyLyrics(app);
        view.y = 70; view.night = true;
        words(5000); words(7000); // let textures load
        Thread.sleep(600);
    }

    @After public void stop() { sky.close(); app.close(); }

    private int words(long ms) throws Exception {
        app.local.seek(ms);
        TestApp.await("seek", 2000, () -> Math.abs(app.positionMs() - ms) < 30);
        sky.draw(record, view, 0.05f);
        quads.clear();
        return sky.draw(record, view, 0.05f);
    }

    @Test public void wordsAppearAtTheirOwnTimestamps() throws Exception {
        assertEquals(0, words(1000));
        assertEquals(1, words(2600));
        assertEquals(2, words(3600));
        assertEquals(3, words(4600));
        assertEquals("line-level fallback", 2, words(7500));
        assertEquals("gone after the last line ends", 0, words(9500));
        assertEquals("seeking back works", 1, words(2600));
    }

    @Test public void hidingIsInstantAndTimeOfDayApplies() throws Exception {
        assertEquals(3, words(4600));
        app.toggleLyrics();
        assertEquals(0, sky.draw(record, view, 0.001f));
        app.toggleLyrics();
        app.setMode(DisplayMode.HIDDEN);
        assertEquals(0, sky.draw(record, view, 0.001f));
        app.setMode(DisplayMode.SKY);
        app.settings.skyTime = Settings.SkyTime.DAY;
        assertEquals(0, sky.draw(record, view, 0.05f));
        view.night = false;
        for (int i = 0; i < 40; i++) sky.draw(record, view, 0.05f);
        assertEquals(3, sky.draw(record, view, 0.05f));
    }

    private double[] centre() {
        double[] s = new double[3];
        for (float[] c : quads) for (int i = 0; i < 12; i++) s[i % 3] += c[i] / 4 / quads.size();
        return s;
    }

    @Test public void fixedWordsStayInTheWorldAndFollowingWordsStayWithTheCamera() throws Exception {
        app.settings.skyMotion = Settings.SkyMotion.FIXED;
        words(4600);
        double[] a = centre();
        assertTrue("above the player", a[1] > 5);
        assertTrue("in front (+z at yaw 0)", a[2] > 10);
        view.x += 6; view.yaw = 50;
        words(4600);
        double[] b = centre();
        assertEquals("the camera moved 6 blocks, so relative x drops by 6", a[0] - 6, b[0], 0.6);
        assertEquals(a[2], b[2], 0.6);

        app.settings.skyMotion = Settings.SkyMotion.FOLLOW;
        for (int i = 0; i < 60; i++) words(4600);
        double yaw = Math.toDegrees(Math.atan2(-centre()[0], centre()[2]));
        assertEquals(50, yaw, 14);
    }

    @Test public void wordsStayClearOfTheCrosshairLine() throws Exception {
        for (Settings.SkyMotion m : Settings.SkyMotion.values()) {
            app.settings.skyMotion = m;
            words(4600);
            for (double[] w : new double[][] {centre()}) assertTrue(m + "", Math.toDegrees(Math.atan2(w[1], Math.hypot(w[0], w[2]))) > 7);
        }
    }

    @Test public void everyLayoutAndFontKeepsTheTiming() throws Exception {
        for (Settings.SkyLayout l : Settings.SkyLayout.values()) for (Settings.SkyFont f : Settings.SkyFont.values()) {
            app.settings.skyLayout = l;
            app.settings.skyFont = f;
            words(4600);
            TestApp.await("textures", 3000, () -> { quads.clear(); int n = sky.draw(record, view, 0.01f); return l == Settings.SkyLayout.SPOTLIGHT ? n == 1 : l == Settings.SkyLayout.RUSH ? n >= 1 : n == 3; });
            for (float[] c : quads) for (float x : c) assertTrue(!Float.isNaN(x) && Math.abs(x) < 200);
            assertEquals(l + " " + f, l == Settings.SkyLayout.CAPTION || l == Settings.SkyLayout.CAROUSEL ? 3 : 1, words(2600));
        }
        assertTrue(PixelLetters.covers("don\u2019t caf\u00e9!"));
        assertFalse(PixelLetters.covers("\u6b4c"));
    }

    @Test public void maximumWordsJoinsInsteadOfDropping() {
        Lyrics.Line l = LrcParser.parse("[00:00.00]a b c d e f g h i j").lines.get(0);
        List<SkyWords.Piece> p = SkyWords.split(l, 4, 0);
        assertEquals(4, p.size());
        StringBuilder s = new StringBuilder();
        for (SkyWords.Piece x : p) s.append(x.text).append(' ');
        assertEquals("a b c d e f g h i j", s.toString().trim());
    }
}
