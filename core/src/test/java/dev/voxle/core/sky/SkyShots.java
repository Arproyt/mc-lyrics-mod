package dev.voxle.core.sky;

import dev.voxle.core.Settings;
import dev.voxle.core.Voxle;
import dev.voxle.core.TestApp;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.DisplayMode;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Developer tool: renders Sky Lyrics into a test world and writes PNGs. */
public final class SkyShots {
    static final String LRC = "[00:01.00]<00:01.00>we <00:01.40>left <00:01.80>the <00:02.10>lanterns <00:02.90>burning <00:03.50>on <00:03.80>the <00:04.10>hill\n[00:05.00]so the quiet stars could find us\n[00:09.00]and every block we ever placed is glowing in the rain tonight\n[00:13.00]";

    public static void main(String[] a) throws Exception {
        Path dir = Files.createTempDirectory("sky");
        TestApp.wav(dir.resolve("music/Demo - Lanterns.wav"), 20, 22050, 220);
        Files.write(dir.resolve("music/Demo - Lanterns.lrc"), LRC.getBytes("UTF-8"));
        final Voxle app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        TestApp.await("scan", 5000, () -> !app.library.isScanning() && !app.library.tracks().isEmpty());
        app.play(app.library.tracks(), 0, null);
        TestApp.await("lyrics", 5000, () -> { app.tick(); return app.lyrics.current().state == LyricsService.State.READY; });
        app.local.pause();
        app.setMode(DisplayMode.SKY);
        Settings s = app.settings;
        SkyLyrics sky = new SkyLyrics(app);
        // sky, preset, ms, layout, font, motion, pitch
        Object[][] shots = {
            {"GALAXY", SkyPreset.LAVENDER, 4600, Settings.SkyLayout.WORLD, Settings.SkyFont.HEAVY, Settings.SkyMotion.FIXED, -6f},
            {"CRIMSON", SkyPreset.WHITE, 7000, Settings.SkyLayout.CAPTION, Settings.SkyFont.ROUND, Settings.SkyMotion.FOLLOW, -9f},
            {"SUNSET", SkyPreset.WHITE, 11500, Settings.SkyLayout.CAPTION, Settings.SkyFont.HANDWRITTEN, Settings.SkyMotion.FOLLOW, -9f},
            {"ROSE", SkyPreset.PINK_NEON, 11500, Settings.SkyLayout.SKY, Settings.SkyFont.PIXEL, Settings.SkyMotion.FIXED, -16f},
            {"AURORA", SkyPreset.ICE, 7000, Settings.SkyLayout.WORLD, Settings.SkyFont.POSTER, Settings.SkyMotion.ORBIT, -8f},
            {"COTTON", SkyPreset.PURPLE_GALAXY, 11500, Settings.SkyLayout.WORLD, Settings.SkyFont.HEAVY, Settings.SkyMotion.FIXED, -8f}};
        SkyDome dome = new SkyDome(app);
        int W = 960, H = 540;
        BufferedImage sheet = new BufferedImage(W * 2, H * 3, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 0; i < shots.length; i++) {
            Object[] q = shots[i];
            ((SkyPreset) q[1]).apply(s);
            s.customSky = (String) q[0];
            s.skyLayout = (Settings.SkyLayout) q[3];
            s.skyFont = (Settings.SkyFont) q[4];
            s.skyMotion = (Settings.SkyMotion) q[5];
            app.local.seek(((Integer) q[2]).longValue());
            Thread.sleep(150);
            SkyLyrics.View v = new SkyLyrics.View();
            boolean bright = i == 2 || i == 5;
            v.y = 72; v.x = 0.5; v.z = 0.5; v.daylight = bright ? 1 : 0; v.night = !bright; v.pitch = (Float) q[6]; v.horizontalFov = 102;
            long t0 = System.nanoTime();
            for (int k = 0; k < 400 && dome.draw((im, c, u0, v0, u1, v1, l, r) -> {}, true) < 1; k++) Thread.sleep(16);
            System.out.println(q[0] + " ready in " + (System.nanoTime() - t0) / 1000000 + " ms");
            for (int k = 0; k < 40; k++) { sky.draw((im, c, u0, v0, u1, v1, l, r) -> {}, v, 0.05f); Thread.sleep(8); }
            WorldPreview w = new WorldPreview(W, H, v, 70);
            w.skyOnly = true; dome.draw(w, true); w.skyOnly = false;
            int n = sky.draw(w, v, 0.016f);
            System.out.println("words " + n);
            g.drawImage(w.image(), i % 2 * W, i / 2 * H, null);
        }
        ImageIO.write(sheet, "png", new File(a[0]));
        app.close();
        sky.close();
    }
}
