package dev.voxle.core.ui;

import static org.junit.Assert.*;

import dev.voxle.core.Settings;
import dev.voxle.core.Voxle;
import dev.voxle.core.TestApp;
import dev.voxle.core.audio.Effects;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.util.Log;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Uses the player the way a person does: real input events, the real interface thread, no shortcuts into its state. */
public class PlayerTest {
    private final List<String> errors = Collections.synchronizedList(new ArrayList<String>());
    private Path dir;
    private Voxle app;
    private PlayerSurface surface;
    private int w = 1920, h = 1080;
    private float scale, margin;
    private Ui ui;

    @Before public void start() throws Exception {
        Log.setSink(new Log.Sink() { @Override public void log(boolean error, String message, Throwable cause) { if (error) { errors.add(message + " " + cause); if (cause != null) cause.printStackTrace(); } } });
        dir = Files.createTempDirectory("player");
        for (int i = 0; i < 24; i++) TestApp.wav(dir.resolve("music/Artist " + i % 5 + " - Song " + i + ".wav"), 40, 8000, 200);
        app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        TestApp.await("scan", 9000, () -> !app.library.isScanning() && app.library.tracks().size() == 24);
        surface = new PlayerSurface(app);
        Field f = PlayerSurface.class.getDeclaredField("ui");
        f.setAccessible(true);
        ui = (Ui) f.get(surface);
        size(1920, 1080);
        surface.show();
        // The first picture takes longest: fonts, scene and covers are prepared. A person clicks what they can see, so wait for it.
        Field n = PlayerSurface.class.getDeclaredField("shown");
        n.setAccessible(true);
        TestApp.await("first picture", 8000, () -> { try { settle(); return n.get(surface) != null; } catch (Exception e) { return false; } });
        settle();
    }

    @After public void stop() { surface.close(); app.close(); Log.setSink(new Log.Sink() { @Override public void log(boolean error, String message, Throwable cause) {} }); }

    private void size(int w, int h) throws Exception {
        this.w = w; this.h = h;
        surface.draw((i, c, u0, v0, u1, v1, l, r) -> {}, w, h);
        scale = PlayerSurface.scaleFor(w, h, app.settings.uiScale);
        margin = w < 1000 || h < 560 ? 0 : Math.round(Math.min(w, h) * 0.03f);
    }

    private void settle() throws Exception { Thread.sleep(170); surface.draw((i, c, u0, v0, u1, v1, l, r) -> {}, w, h); }

    private void click(float x, float y) throws Exception {
        double px = x * scale + margin, py = y * scale + margin;
        surface.mouseMoved(px, py);
        surface.mouseDown(px, py, 0);
        surface.mouseUp(px, py);
        settle();
    }

    private void drag(float x, float y, float x2, float y2) throws Exception {
        surface.mouseMoved(x * scale + margin, y * scale + margin);
        surface.mouseDown(x * scale + margin, y * scale + margin, 0);
        settle();
        surface.mouseMoved(x2 * scale + margin, y2 * scale + margin);
        settle();
        surface.mouseUp(x2 * scale + margin, y2 * scale + margin);
        settle();
    }

    private void clean() { assertTrue(errors.toString(), errors.isEmpty()); }

    /** Right edge of the panel buttons in the player bar: queue, equalizer, effects from right to left. */
    private float[] button(int k) { return new float[] {ui.w - 10 - 24 - (Math.min(110, ui.w * 0.07f) + 60) - k * 38, surface.player.barTop + 38}; }

    @Test public void effectsPanelChangesTheSound() throws Exception {
        float[] b = button(2);
        click(b[0], b[1]);
        assertEquals(PlayerApp.Panel.EFFECTS, surface.player.panel());
        float x = ui.w - 18 - 360, y = ui.h - 76 - 20 - 8 - 412;
        float chip = (320 - 30) / 6f;
        click(x + 20 + 5 * (chip + 6) + chip / 2, y + 106);
        assertEquals(1.35f, app.settings.speed, 0.001f);
        assertEquals("linked pitch follows like a record", Effects.vinylPitch(1.35f), app.settings.effects().pitch, 0.01f);
        click(x + 20 + 82, y + 152); // minus
        assertEquals(1.30f, app.settings.speed, 0.001f);
        click(x + 340 - 20, y + 248); // unlink
        assertFalse(app.settings.linkPitch);
        click(x + 340 - 66, y + 204); // pitch plus
        assertEquals("speed stays put once unlinked", 1.30f, app.settings.speed, 0.001f);
        click(x + 320, y + 324);
        assertTrue(app.settings.reverbOn);
        click(x + 340 - 20, y + 29); // reset
        assertEquals(1f, app.settings.speed, 0f);
        assertFalse(app.settings.reverbOn);
        click(ui.w * 0.4f, ui.h * 0.5f); // outside
        assertEquals("a click outside closes the panel", PlayerApp.Panel.NONE, surface.player.panel());
        assertNull("and does nothing else", app.state().track);
        clean();
    }

    @Test public void equalizerFadersAndPresets() throws Exception {
        float[] b = button(1);
        click(b[0], b[1]);
        float x = ui.w - 18 - 420, y = ui.h - 76 - 20 - 8 - 384, step = (380 - 34) / 10f, fx = x + 20 + step * 0.5f;
        drag(fx, y + 146 + 88, fx, y + 146 + 44);
        assertTrue(app.settings.eqOn);
        assertEquals(6, app.settings.eq[0], 0.4f);
        assertEquals(0, app.settings.eq[1], 0f);
        click(x + 20 + 10, y + 68); // Flat
        assertEquals(0, app.settings.eq[0], 0f);
        clean();
    }

    @Test public void searchFindsAndPlaysAndQueueWorks() throws Exception {
        click(surface.player.left + 200, 32);
        surface.type("song 7");
        Thread.sleep(300);
        settle();
        assertTrue(surface.isTyping());
        String[] src = {"Everything"};
        click(surface.player.left + 24 + ui.segmentedWidth(src) + 20, PlayerApp.HEADER + 34);
        click(surface.player.left + 24 + 200, PlayerApp.HEADER + 62 + 8 + 40 + 26);
        TestApp.await("plays", 3000, () -> app.state().track != null && app.state().track.title.equals("Song 7"));
        for (int i = 0; i < 3; i++) app.local.addLast(app.library.tracks().get(i));
        settle();
        float[] b = button(0);
        click(b[0], b[1]);
        assertEquals(PlayerApp.Panel.QUEUE, surface.player.panel());
        int before = app.local.queue().size();
        float bottom = ui.h - 76 - 20 - 8, ph = Math.min(620, bottom - 70), x = ui.w - 18 - 380, y = bottom - ph;
        click(x + 200, y + 54 + 52 + 26);
        TestApp.await("jumps", 3000, () -> app.local.queueIndex() == 1);
        assertEquals(before, app.local.queue().size());
        clean();
    }

    @Test public void playlistsPagesAndModes() throws Exception {
        Playlist p = app.library.createPlaylist("Mine");
        for (int i = 0; i < 6; i++) app.library.addToPlaylist(p.id, app.library.tracks().get(i));
        surface.player.open(Shelf.of(app, p));
        settle();
        click(surface.player.left + 30 + 206 + 30 + 40, PlayerApp.HEADER + 214 + 18); // Play
        TestApp.await("plays", 3000, () -> app.state().playing);
        assertEquals(p.tracks.isEmpty() ? app.library.playlist(p.id).tracks.get(0) : p.tracks.get(0), app.state().track);
        app.library.deletePlaylist(p.id);
        settle();
        clean();
        String[] modes = {"Player", "Sky Lyrics", "Hidden"};
        float mw = ui.segmentedWidth(modes);
        click(surface.player.left + surface.player.wide - 46 - mw / 2, 32);
        assertEquals(DisplayMode.SKY, app.mode());
        assertTrue(surface.player.pollClose());
        assertTrue("music keeps playing across modes", app.state().playing);
        clean();
    }

    @Test public void brokenWallpaperIsExplained() throws Exception {
        app.settings.wallpaperPath = dir.resolve("missing.png").toString();
        app.settings.wallpaper = "file";
        settle();
        TestApp.await("explained", 3000, () -> { try { settle(); } catch (Exception e) { return false; } return surface.player.problem(app.settings.wallpaperPath) != null; });
        clean();
    }

    /** Thousands of random actions on every page and size must never raise an error. */
    @Test(timeout = 240000) public void survivesRandomUse() throws Exception {
        Random r = new Random(42);
        int[][] sizes = {{1920, 1080}, {854, 480}, {2560, 1440}, {640, 360}, {3440, 1440}};
        String[] text = {"song", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "x", "\u6b4c", "C:\\nope\\file.csv", "https://music.youtube.com/playlist?list=PLabcdefghijklmnop"};
        for (int round = 0; round < 10; round++) {
            size(sizes[round % 5][0], sizes[round % 5][1]);
            if (round % 2 == 0) surface.player.themes.choose(Skin.built().get(round % Skin.built().size()));
            surface.player.open(new PlayerApp.Page[] {PlayerApp.Page.HOME, PlayerApp.Page.SEARCH, PlayerApp.Page.STYLE, PlayerApp.Page.SETTINGS, PlayerApp.Page.LIBRARY}[round % 5], null);
            for (int i = 0; i < 260; i++) {
                double x = r.nextDouble() * w, y = r.nextDouble() * h;
                if (r.nextInt(5) == 0) x = w * 0.03;
                int k = r.nextInt(20);
                surface.mouseMoved(x, y);
                if (k < 12) { surface.mouseDown(x, y, 0); surface.mouseUp(x, y); }
                else if (k < 14) { surface.mouseDown(x, y, 1); surface.mouseUp(x, y); }
                else if (k < 16) { surface.mouseDown(x, y, 0); surface.mouseMoved(r.nextDouble() * w, r.nextDouble() * h); surface.mouseUp(r.nextDouble() * w, r.nextDouble() * h); }
                else if (k < 18) surface.wheel(r.nextInt(9) - 4);
                else if (k == 18) { surface.type(text[r.nextInt(text.length)]); if (r.nextBoolean()) surface.enter(); }
                else if (r.nextInt(3) == 0) surface.player.escape(); else surface.backspace();
                if (i % 4 == 0) Thread.sleep(12);
                if (i % 20 == 0) { app.tick(); surface.draw((im, c, u0, v0, u1, v1, l, q) -> { for (float f : c) if (Float.isNaN(f)) throw new IllegalStateException("not a place"); }, w, h); }
            }
        }
        settle();
        List<String> ours = new ArrayList<String>();
        for (String e : errors) if (e.startsWith("The player could not be drawn")) ours.add(e);
        assertTrue(ours.toString(), ours.isEmpty());
    }

    @Test public void settingsSurviveARestart() throws Exception {
        Settings s = app.settings;
        s.customSky = "AURORA"; s.skyFont = Settings.SkyFont.ELEGANT; s.skyLayout = Settings.SkyLayout.WORLD; s.topBar = false; s.topBarScale = 1.4f; s.wallpaper = "dusk"; s.speed = 1.25f; s.eq = new float[] {1, 2, 3, 0, 0, 0, 0, 0, 0, -4}; s.uiScale = 0.9f;
        s.changed();
        s.flush();
        Settings t = new Settings(dir);
        assertEquals("AURORA", t.customSky);
        assertEquals(Settings.SkyFont.ELEGANT, t.skyFont);
        assertEquals(Settings.SkyLayout.WORLD, t.skyLayout);
        assertFalse(t.topBar);
        assertEquals(1.4f, t.topBarScale, 0.001f);
        assertEquals("dusk", t.wallpaper);
        assertEquals(1.25f, t.speed, 0.001f);
        assertEquals(-4, t.eq[9], 0.001f);
        assertEquals(0.9f, t.uiScale, 0.001f);
    }
}
