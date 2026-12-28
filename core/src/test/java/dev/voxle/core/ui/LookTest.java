package dev.voxle.core.ui;

import static org.junit.Assert.*;

import dev.voxle.core.Voxle;
import dev.voxle.core.TestApp;
import dev.voxle.core.util.Json;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;
import org.junit.Test;

/** Themes, GIFs, and the partial updates the graphics card gets. */
public class LookTest {
    private static File gif(Path dir, String name, String... args) throws Exception {
        File f = dir.resolve(name).toFile();
        java.util.List<String> c = new java.util.ArrayList<>(java.util.Arrays.asList("ffmpeg", "-v", "error", "-y"));
        c.addAll(java.util.Arrays.asList(args));
        c.add(f.toString());
        assertEquals(0, new ProcessBuilder(c).inheritIO().start().waitFor());
        return f;
    }

    @Test public void gifsPlayAtTheirOwnSpeedAndFitTheMemory() throws Exception {
        Path dir = Files.createTempDirectory("gif");
        File f = gif(dir, "a.gif", "-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=2");
        Gif g = Gif.read(f, 1600);
        assertEquals(20, g.frames.size());
        assertEquals(2000, g.length());
        assertEquals(0, g.at(50)); assertEquals(5, g.at(550)); assertEquals("repeats", 5, g.at(2550));
        // The same moments, decoded by ffmpeg, must look the same: frames that only store changes have to be combined correctly.
        for (int i : new int[] {3, 11, 19}) {
            BufferedImage want = javax.imageio.ImageIO.read(gif(dir, "f" + i + ".png", "-i", f.toString(), "-vf", "select=eq(n\\," + i + ")", "-frames:v", "1"));
            long off = 0;
            for (int y = 0; y < 180; y += 3) for (int x = 0; x < 320; x += 3) for (int s = 0; s < 24; s += 8) off += Math.abs((want.getRGB(x, y) >> s & 255) - (g.frames.get(i).getRGB(x, y) >> s & 255));
            assertTrue("frame " + i + " differs by " + off, off / (60 * 107 * 3.0) < 1.5);
        }
        Gif big = Gif.read(gif(dir, "b.gif", "-f", "lavfi", "-i", "testsrc=size=1280x720:rate=20:duration=8"), 1600);
        long px = big.frames.size() * (long) big.width * big.height;
        assertTrue(px + " pixels", px <= 21L << 20);
        assertEquals("shorter in frames, not in time", 8000, big.length(), 60);
        try { Gif.read(dir.resolve("none.gif").toFile(), 100); fail(); } catch (java.io.IOException e) { assertTrue(e.getMessage().contains("isn't there")); }
        Files.write(dir.resolve("c.gif"), "not a picture".getBytes());
        try { Gif.read(dir.resolve("c.gif").toFile(), 100); fail(); } catch (java.io.IOException expected) { /* says so */ }
        byte[] b = Files.readAllBytes(f.toPath());
        Files.write(dir.resolve("d.gif"), java.util.Arrays.copyOf(b, b.length / 2));
        try { assertTrue(Gif.read(dir.resolve("d.gif").toFile(), 400).frames.size() < 20); } catch (java.io.IOException expected) { /* either is fine, crashing isn't */ }
    }

    @Test public void themesCanBeChangedSavedAndShared() throws Exception {
        Path dir = Files.createTempDirectory("theme");
        Voxle app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        Themes t = new Themes(app);
        HashSet<String> ids = new HashSet<>();
        for (Skin k : Skin.built()) { t.choose(k); assertTrue(ids.add(k.id)); assertEquals(k.toJson(), t.now().toJson()); }
        t.choose(Skin.builtIn("phosphor"));
        t.edit(k -> { k.round = 1.2f; k.panel = 0x123456; });
        assertTrue(t.edited());
        String code = t.code();
        t.save("Mine: one/two");
        assertEquals("a name can't leave the folder", 1, dir.resolve("themes").toFile().list().length);
        assertEquals(0x123456, t.now().panel);
        t.choose(Skin.builtIn("skyline"));
        assertTrue(t.paste(code));
        assertEquals(0x123456, t.now().panel);
        assertEquals(1.2f, t.now().round, 0.001f);
        assertFalse(t.paste("hello"));
        assertFalse(t.paste("{\"a\":1}"));
        assertTrue("odd values are pulled into range", t.paste("{\"voxleTheme\":1,\"name\":\"../../x\",\"round\":99,\"panel\":\"red\",\"shape\":\"NOPE\",\"border\":-4,\"display\":\"No Such Font\"}"));
        assertEquals(2f, t.now().round, 0f);
        assertEquals(3, dir.resolve("themes").toFile().list().length);
        for (Skin k : t.own()) t.delete(k);
        assertTrue(t.own().isEmpty());
        assertEquals("skyline", app.settings.theme);
        app.close();
    }

    /** Whatever changes, the graphics card's copy must end up identical to the picture, even when frames are skipped. */
    @Test public void partialUploadsNeverLeaveStalePixels() throws Exception {
        Random r = new Random(5);
        SoftCanvas c = new SoftCanvas(8, 8);
        PixelImage p = new PixelImage();
        BufferedImage[] im = new BufferedImage[4];
        for (int i = 0; i < 4; i++) im[i] = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB_PRE);
        BufferedImage last = im[0];
        p.set(last);
        java.lang.reflect.Field f = SoftCanvas.class.getDeclaredField("textures");
        f.setAccessible(true);
        for (int n = 1; n < 600; n++) {
            BufferedImage next = im[n % 4];
            next.setData(last.getData());
            for (int k = r.nextInt(4); k > 0; k--) { int x = r.nextInt(300), y = r.nextInt(200); for (int w = r.nextInt(60); w >= 0; w--) next.setRGB(Math.min(299, x + w), y, r.nextInt()); }
            p.set(next, PixelImage.diff(last, next));
            last = next;
            if (r.nextInt(3) == 0) continue; // this frame was never drawn
            c.quad(p, new float[] {0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0}, 0, 0, 1, 1, -1, -1);
            BufferedImage card = (BufferedImage) ((java.util.Map<?, ?>) f.get(c)).get(p);
            assertArrayEquals("frame " + n, ((java.awt.image.DataBufferInt) next.getRaster().getDataBuffer()).getData(), ((java.awt.image.DataBufferInt) card.getRaster().getDataBuffer()).getData());
        }
        assertTrue("and far less than whole pictures", c.uploaded < 600L * 300 * 200 / 8);
    }

    @Test public void stickersSurviveOddData() throws Exception {
        Path dir = Files.createTempDirectory("st");
        Voxle app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        Media m = new Media(dir.resolve("gifs").toFile());
        Stickers s = new Stickers(app, m);
        app.settings.stickers = "[{\"src\":\"builtin:cat\",\"x\":9,\"w\":-3},{\"x\":1},{\"src\":\"nowhere.gif\"}]";
        assertEquals(2, s.count());
        TestApp.await("cat", 3000, () -> s.draw().size() == 1);
        assertEquals(1f, s.draw().get(0).x, 0f);
        for (String n : Critters.NAMES) assertTrue(Critters.make(n).frames.size() > 1);
        app.settings.stickers = "broken";
        assertEquals(0, s.count());
        for (int i = 0; i < 20; i++) s.add("builtin:duck");
        assertEquals(12, s.count());
        assertEquals(12, Json.list(java.util.Collections.singletonMap("a", Json.parse(app.settings.stickers)), "a").size());
        app.close();
    }
}
