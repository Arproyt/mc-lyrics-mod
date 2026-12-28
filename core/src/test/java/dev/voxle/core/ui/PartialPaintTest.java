package dev.voxle.core.ui;

import static org.junit.Assert.*;

import dev.voxle.core.TestApp;
import dev.voxle.core.Voxle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Painting only what the pointer touches has to give the same picture as painting everything. */
public class PartialPaintTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    private static Object get(Object o, String name) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    private static void set(Object o, String name, Object v) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); f.set(o, v); }

    private static int[] all(PlayerSurface s) throws Exception {
        int[] a = Fast.pixels((BufferedImage) get(s, "lastBase")), b = Fast.pixels((BufferedImage) get(s, "lastTop")), r = new int[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private static java.util.Map<Integer, int[]> strips(PlayerSurface s) throws Exception {
        java.util.Map<Integer, int[]> m = new java.util.HashMap<Integer, int[]>();
        ScrollLayer l = (ScrollLayer) get(s, "layer");
        for (java.util.Map.Entry<Integer, ScrollLayer.Band> e : l.bands.entrySet()) if (e.getValue().last != null) m.put(e.getKey(), Fast.pixels(e.getValue().last).clone());
        return m;
    }

    private void run(PlayerSurface s, Canvas c, int ms) throws Exception { for (int i = 0; i < ms / 8; i++) { s.draw(c, 1280, 720); Thread.sleep(8); } }

    @Test public void samePictureEitherWay() throws Exception {
        Path dir = tmp.getRoot().toPath();
        for (int i = 0; i < 40; i++) TestApp.wav(dir.resolve("music/Artist " + i % 5 + " - Song " + i + ".wav"), 1, 8000, 200);
        Voxle app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), TestApp.offline(dir));
        TestApp.await("scan", 9000, () -> !app.library.isScanning() && app.library.tracks().size() == 40);
        PlayerSurface s = new PlayerSurface(app);
        s.show();
        Canvas c = new SoftCanvas(1280, 720);
        for (String theme : new String[] {"skyline", "savepoint"}) {
            app.settings.theme = theme;
            for (PlayerApp.Page page : new PlayerApp.Page[] {PlayerApp.Page.HOME, PlayerApp.Page.STYLE}) {
                s.player.open(page, null);
                run(s, c, 1500);
                long before = s.partial;
                for (int k = 0; k < 9; k++) {
                    s.mouseMoved(90 + k * 137 % 1100, 120 + k * 211 % 500);
                    run(s, c, 60);
                }
                run(s, c, 330); // hover effects are over, the closing full repaint isn't due yet
                assertTrue(theme + " " + page + ": partial painting is in use", s.partial > before);
                set(s, "fullUntil", Long.MAX_VALUE);
                Thread.sleep(40);
                int[] had = all(s);
                java.util.Map<Integer, int[]> strips = strips(s);
                for (int k = 0; k < 3; k++) { s.mouseMoved(0, 0); s.wheel(0); run(s, c, 0); }
                long paints = s.paints;
                s.mouseMoved(90 + 8 * 137 % 1100, 120 + 8 * 211 % 500);
                TestApp.await("repaint", 4000, () -> { s.draw(c, 1280, 720); return s.paints > paints + 3; });
                run(s, c, 700);
                int[] now = all(s);
                int off = 0;
                for (int i = 0; i < now.length; i++) if (differs(had[i], now[i])) off++;
                for (java.util.Map.Entry<Integer, int[]> e : strips(s).entrySet()) if (strips.containsKey(e.getKey())) { int[] q = strips.get(e.getKey()), w = e.getValue(); for (int i = 0; i < w.length; i++) if (differs(q[i], w[i])) off++; }
                assertTrue(theme + " " + page + ": " + off + " pixels differ", off < 400);
                set(s, "fullUntil", 0L);
            }
        }
        s.close();
        app.close();
    }

    /** Ignores the last shades of a fading highlight. */
    private static boolean differs(int a, int b) { for (int i = 0; i < 32; i += 8) if (Math.abs((a >>> i & 255) - (b >>> i & 255)) > 9) return true; return false; }
}
