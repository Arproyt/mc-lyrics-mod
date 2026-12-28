package dev.voxle.core.ui;

import dev.voxle.core.Settings;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Finished backgrounds at window size, with the window's corners cut. */
public final class Wallpapers {
    private String key = "";
    private BufferedImage wall;

    private static BufferedImage cut(int w, int h, float radius) {
        BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = r.createGraphics();
        Images.quality(g);
        g.setColor(Theme.SHELL);
        g.fill(radius < 0.5f ? new java.awt.geom.Rectangle2D.Float(0, 0, w, h) : new java.awt.geom.RoundRectangle2D.Float(0, 0, w, h, radius * 2, radius * 2));
        g.dispose();
        return r;
    }

    private static void dim(Graphics2D g, Settings s, int w, int h) {
        if (s.wallpaperDim <= 0) return;
        g.setColor(Theme.alpha(Theme.SHELL, s.wallpaperDim));
        g.fillRect(0, 0, w, h);
    }

    /** {@code art} is the cover or artist picture for walls made from one. */
    BufferedImage window(Settings s, Images images, BufferedImage art, String seed, int accent, int w, int h, float radius) {
        Scenes scene = Scenes.of(s.wallpaper);
        boolean cover = s.wallpaper.equals("cover"), artist = s.wallpaper.equals("artist");
        String k = s.wallpaper + "|" + Math.round(s.wallpaperDim * 40) + "|" + w + "x" + h + ":" + radius + ":" + Theme.version;
        if (scene == Scenes.SKYLINE) k += "|" + Math.round(Scenes.now() * 6);
        if (cover || artist) k += "|" + (art == null ? seed : System.identityHashCode(art)) + (artist ? accent : 0);
        if (k.equals(key)) return wall;
        key = k;
        BufferedImage r = cut(w, h, radius);
        Graphics2D g = r.createGraphics();
        Images.quality(g);
        g.setComposite(AlphaComposite.SrcAtop);
        if (scene != null) g.drawImage(scene.paint(w, h, Scenes.now()), 0, 0, null);
        else if (cover) g.drawImage(images.backdrop(art, seed, w, h, 0, null), 0, 0, null);
        else if (artist && art != null) stage(g, art, accent, w, h);
        dim(g, s, w, h);
        g.dispose();
        return wall = r;
    }

    /** The artist, printed across the whole window in the theme's ink. Dots hide that the photo is small. */
    private static void stage(Graphics2D g, BufferedImage art, int accent, int w, int h) {
        int cell = Math.max(4, Math.round(h / 170f)), cols = w / cell + 2, rows = h / cell + 2;
        BufferedImage s = new BufferedImage(cols, rows, BufferedImage.TYPE_INT_RGB);
        Graphics2D q = s.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        BufferedImage a = art;
        while (a.getWidth() / 2 >= cols) { BufferedImage half = new BufferedImage(a.getWidth() / 2, a.getHeight() / 2, BufferedImage.TYPE_INT_RGB); Graphics2D z = half.createGraphics(); z.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); z.drawImage(a, 0, 0, half.getWidth(), half.getHeight(), null); z.dispose(); a = half; }
        int side = Math.max(cols, rows);
        q.drawImage(a, (cols - side) / 2, Math.round((rows - side) * 0.28f), side, side, null); // faces sit in the upper part of a portrait
        q.dispose();
        boolean light = Theme.skin.light();
        Color ink = Theme.mix(new Color(accent), light ? Color.BLACK : Color.WHITE, 0.15f);
        float[] v = new float[cols * rows];
        float lo = 1, hi = 0;
        for (int i = 0; i < v.length; i++) { int c = s.getRGB(i % cols, i / cols); v[i] = ((c >> 16 & 255) * 0.3f + (c >> 8 & 255) * 0.59f + (c & 255) * 0.11f) / 255; lo = Math.min(lo, v[i]); hi = Math.max(hi, v[i]); }
        g.setColor(Theme.alpha(ink, 0.85f));
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
            float t = (v[y * cols + x] - lo) / Math.max(0.2f, hi - lo);
            if (light) t = 1 - t;
            float d = cell * 0.62f * (float) Math.sqrt(t) * (float) (0.55 + 0.45 * Math.min(1, x / (cols * 0.4)));
            if (d < 0.35f) continue;
            float cx = x * cell + (y % 2) * cell / 2f, cy = y * cell;
            g.fill(new java.awt.geom.Ellipse2D.Float(cx - d, cy - d, 2 * d, 2 * d));
        }
    }

    private final Map<String, BufferedImage> thumbs = new java.util.concurrent.ConcurrentHashMap<String, BufferedImage>();
    private final java.util.Set<String> asked = new java.util.HashSet<String>() { @Override public boolean add(String k) { boolean fresh = super.add(k); if (fresh) waiting.incrementAndGet(); return fresh; } };
    private final java.util.concurrent.atomic.AtomicInteger waiting = new java.util.concurrent.atomic.AtomicInteger();
    /** Skies take a moment to paint, so that happens beside the interface and never holds it up. */
    private static final java.util.concurrent.ExecutorService MAKER = java.util.concurrent.Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "Voxle Sky Pictures"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); return t; });
    boolean busy() { return waiting.get() > 0; }

    /** Minecraft's own night sky, for comparison with the custom ones. */
    public BufferedImage night() {
        BufferedImage i = thumbs.get("night");
        if (i != null) return i;
        i = new BufferedImage(960, 540, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x04050c), 0, 540, new Color(0x131a30)));
        g.fillRect(0, 0, 960, 540);
        Random r = new Random(4);
        for (int k = 0; k < 190; k++) { g.setColor(new Color(255, 255, 255, 60 + r.nextInt(150))); int z = 2 + r.nextInt(2); g.fillRect(r.nextInt(960), r.nextInt(530), z, z); }
        g.dispose();
        thumbs.put("night", i);
        return i;
    }

    /** A scene as a wide strip, for banners and tiles. */
    public BufferedImage strip(Scenes s) {
        String k = s.name() + (s == Scenes.SKYLINE ? Math.round(Scenes.now() * 6) : 0);
        BufferedImage i = thumbs.get(k);
        if (i == null) thumbs.put(k, i = s.paint(960, 540, Scenes.now()));
        return i;
    }

    public BufferedImage thumb(dev.voxle.core.sky.SkyDome.Sky s) {
        BufferedImage i = thumbs.get("sky" + s.name());
        if (i != null) return i;
        String k = "sky" + s.name();
        if (asked.add(k)) MAKER.execute(() -> { try { thumbs.put(k, s.preview(480, 220)); } catch (RuntimeException e) { dev.voxle.core.util.Log.warn("A sky could not be painted", e); } finally { waiting.decrementAndGet(); } });
        return night();
    }
}
