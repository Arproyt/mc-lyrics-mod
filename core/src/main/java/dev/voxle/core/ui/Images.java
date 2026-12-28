package dev.voxle.core.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Scaled, rounded and blurred versions of covers, cached because Java2D would otherwise redo them every frame. */
public final class Images {
    private static final int MAX = 600;
    private final Map<String, BufferedImage> cache = new LinkedHashMap<String, BufferedImage>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) { return size() > MAX; }
    };

    static void quality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    private static BufferedImage scale(BufferedImage src, int side) {
        BufferedImage cur = src;
        while (cur.getWidth() / 2 >= side) cur = resize(cur, cur.getWidth() / 2, cur.getHeight() / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        return cur.getWidth() == side ? cur : resize(cur, side, side, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    private static BufferedImage resize(BufferedImage src, int w, int h, Object hint) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return o;
    }

    /** {@code seed} picks the generated tile used when {@code src} is null. */
    public BufferedImage rounded(BufferedImage src, String seed, int side, float radius) {
        String k = (src == null ? "g" + seed.hashCode() : "i" + System.identityHashCode(src)) + ":" + side + ":" + Math.round(radius * 10) + (radius < 0 ? Theme.version : 0);
        BufferedImage r = cache.get(k);
        if (r != null) return r;
        BufferedImage s = scale(src == null ? tile(seed) : src, side);
        r = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = r.createGraphics();
        quality(g);
        g.setColor(Color.WHITE);
        if (radius < 0) g.fill(new java.awt.geom.Ellipse2D.Float(0, 0, side, side)); else g.fill(new RoundRectangle2D.Float(0, 0, side, side, radius * 2, radius * 2));
        g.setComposite(AlphaComposite.SrcIn);
        g.drawImage(s, 0, 0, null);
        if (radius < 0) record(g, side);
        g.dispose();
        cache.put(k, r);
        return r;
    }

    /** Turns a round cover into a picture disc: grooves, a sheen and a centre hole. */
    private static void record(Graphics2D g, float side) {
        g.setComposite(AlphaComposite.SrcAtop);
        g.setStroke(new java.awt.BasicStroke(Math.max(0.6f, side / 260f)));
        for (float d = side * 0.4f; d < side * 0.98f; d += Math.max(2.4f, side / 46f)) { g.setColor(new Color(0, 0, 0, 30)); g.draw(new java.awt.geom.Ellipse2D.Float((side - d) / 2, (side - d) / 2, d, d)); }
        Color on = new Color(255, 255, 255, 46), off = new Color(255, 255, 255, 0);
        for (int k = 0; k < 2; k++) { g.setPaint(new java.awt.GradientPaint(side * 0.5f, side * 0.5f, off, side * (k == 0 ? 0.18f : 0.82f), side * (k == 0 ? 0.02f : 0.98f), on)); g.fill(new java.awt.geom.Arc2D.Float(0, 0, side, side, k == 0 ? 105 : 285, 34, java.awt.geom.Arc2D.PIE)); }
        g.setColor(new Color(0, 0, 0, 70));
        float r = side * 0.17f;
        g.fill(new java.awt.geom.Ellipse2D.Float(side / 2 - r - side * 0.012f, side / 2 - r - side * 0.012f, 2 * r + side * 0.024f, 2 * r + side * 0.024f));
        g.setColor(Theme.SURFACE);
        g.fill(new java.awt.geom.Ellipse2D.Float(side / 2 - r, side / 2 - r, 2 * r, 2 * r));
        r = side * 0.035f;
        g.setComposite(AlphaComposite.Clear);
        g.fill(new java.awt.geom.Ellipse2D.Float(side / 2 - r, side / 2 - r, 2 * r, 2 * r));
    }

    private final Map<String, BufferedImage> made = new LinkedHashMap<String, BufferedImage>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) { return size() > 60; }
    };

    /** A rounded cover turned by some degrees, with clean edges, on a square 1.4 times its side. */
    BufferedImage tilted(BufferedImage src, String seed, int side, float radius, float degrees) {
        String k = "r" + (src == null ? "g" + seed.hashCode() : "" + System.identityHashCode(src)) + ":" + side + ":" + degrees + ":" + radius;
        BufferedImage o = cache.get(k);
        if (o != null) return o;
        int n = Math.round(side * 1.4f);
        BufferedImage padded = new BufferedImage(side + 4, side + 4, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = padded.createGraphics();
        g.drawImage(rounded(src, seed, side, radius), 2, 2, null);
        g.dispose();
        o = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB_PRE);
        g = o.createGraphics();
        quality(g);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.rotate(Math.toRadians(degrees), n / 2.0, n / 2.0);
        g.drawImage(padded, (n - side) / 2 - 2, (n - side) / 2 - 2, null);
        g.dispose();
        cache.put(k, o);
        return o;
    }

    /** A single-colour tile. */
    public BufferedImage flat(int rgb) {
        BufferedImage o = made.get("f" + rgb);
        if (o == null) { o = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB); for (int i = 0; i < 64; i++) o.setRGB(i % 8, i / 8, rgb); made.put("f" + rgb, o); }
        return o;
    }

    /** Soft shadow for a box, 16 units larger on each side and falling 9 units down. */
    BufferedImage shadow(float w, float h, float r, float scale) {
        String k = "h" + w + "x" + h + ":" + r + ":" + scale;
        BufferedImage o = cache.get(k);
        if (o != null) return o;
        o = new BufferedImage(Math.round((w + 32) * scale), Math.round((h + 42) * scale), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = o.createGraphics();
        quality(g);
        g.scale(scale, scale);
        g.setColor(new Color(0, 0, 0, 9));
        for (int i = 9; i > 0; i--) { float d = i * 1.6f; g.fill(new RoundRectangle2D.Float(16 - d, 16 - d + 9, w + 2 * d, h + 2 * d, (r + d) * 2, (r + d) * 2)); }
        g.dispose();
        cache.put(k, o);
        return o;
    }

    /** The middle square of a picture. */
    public BufferedImage square(BufferedImage src) {
        String k = "s" + System.identityHashCode(src);
        BufferedImage o = made.get(k);
        if (o == null) { int n = Math.min(src.getWidth(), src.getHeight()); o = scale(resize(src.getSubimage((src.getWidth() - n) / 2, (src.getHeight() - n) / 2, n, n), n, n, RenderingHints.VALUE_INTERPOLATION_BILINEAR), 240); made.put(k, o); }
        return o;
    }

    /** Any picture cropped to fill w by h with rounded corners. */
    BufferedImage banner(BufferedImage src, String id, int w, int h, float radius) { return banner(src, id, w, h, radius, 0.5f); }

    BufferedImage banner(BufferedImage src, String id, int w, int h, float radius, float at) {
        String k = "n" + id + System.identityHashCode(src) + ":" + w + "x" + h + ":" + radius;
        BufferedImage o = cache.get(k);
        if (o != null) return o;
        o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = o.createGraphics();
        quality(g);
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(0, 0, w, h, radius * 2, radius * 2));
        g.setComposite(AlphaComposite.SrcIn);
        double f = Math.max(w / (double) src.getWidth(), h / (double) src.getHeight());
        int sw = (int) Math.ceil(src.getWidth() * f), sh = (int) Math.ceil(src.getHeight() * f);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, (w - sw) / 2, Math.round((h - sh) * at), sw, sh, null);
        g.dispose();
        cache.put(k, o);
        return o;
    }

    BufferedImage washed(BufferedImage b, float to, Color from) {
        String k = "w" + System.identityHashCode(b) + ":" + to + from.getRGB();
        BufferedImage o = cache.get(k);
        if (o != null) return o;
        o = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = o.createGraphics();
        g.drawImage(b, 0, 0, null);
        g.setComposite(AlphaComposite.SrcAtop);
        Color none = Theme.alpha(from, 0);
        g.setPaint(new java.awt.LinearGradientPaint(0, 0, to, 0, new float[] {0, 0.45f, 1}, new Color[] {from, Theme.mix(from, none, 0.28f), none}));
        g.fillRect(0, 0, Math.round(to), b.getHeight());
        g.dispose();
        cache.put(k, o);
        return o;
    }

    /** A theme in miniature: its scene, panels, headline font, covers and button, all in its own colours. */
    public BufferedImage theme(Skin k) {
        String id = "th" + k.id + k.toJson().hashCode();
        BufferedImage o = made.get(id);
        if (o != null) return o;
        int w = 520, h = 322;
        o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        quality(g);
        Scenes sc = Scenes.of(k.scene);
        g.setColor(new Color(k.shell));
        g.fillRect(0, 0, w, h);
        if (sc != null) g.drawImage(sc.paint(1040, 644, Scenes.now()), 0, 0, w, h, null);
        else g.drawImage(duotone(scale(tile("stage" + k.id), 520), k.shell, mixInk(k.shell, k.text)), 0, -100, null);
        Color panel = Theme.alpha(new Color(k.panel), k.solid), line = new Color(k.line), text = new Color(k.text), accent = new Color(k.accent);
        float nw = k.nav == Skin.Nav.SIDEBAR ? 118 : 42, nx = k.right ? w - nw - 12 : 12, cx = k.right ? 12 : nw + 24, cw = w - nw - 36, by = k.docked ? h - 48 : h - 58;
        box(g, k, nx, 12, nw, by - 22, panel, line);
        box(g, k, cx, 40, cw, by - 50, panel, line);
        if (k.docked) { g.setColor(Theme.alpha(new Color(k.panel), 0.95f)); g.fillRect(0, (int) by, w, 48); g.setColor(line); g.fillRect(0, (int) by, w, Math.max(1, Math.round(k.border))); } else box(g, k, 12, by, w - 24, 46, Theme.alpha(new Color(k.panel), 0.95f), line);
        for (int i = 0; i < 5; i++) {
            float y = 32 + i * 26;
            if (i == 0) { g.setColor(accent); g.fill(Ui2.shape(k, nx + 7, y - 9, nw - 14, 22, 7)); }
            g.setColor(i == 0 ? new Color(k.light() ? 0xffffff : k.ink) : new Color(k.muted));
            g.fill(new java.awt.geom.Rectangle2D.Float(nx + 14, y - 2, nw > 100 ? 34 + i * 9 % 30 : 14, 6));
        }
        java.awt.Font f = Theme.face(k.display, true);
        g.setFont(f.deriveFont(fit(f, k.name, cw - 40, 44)));
        g.setColor(text);
        g.drawString(k.name, cx + 18, 98);
        g.setColor(accent);
        g.fill(Ui2.shape(k, cx + 18, 112, 84, 24, 8));
        if (k.border > 0) { g.setColor(line); g.setStroke(new java.awt.BasicStroke(k.border)); g.draw(Ui2.shape(k, cx + 18, 112, 84, 24, 8)); }
        float side = (cw - 36 - 30) / 4;
        for (int i = 0; i < 4; i++) {
            float r = k.covers == Skin.Covers.RECORD ? -1 : k.covers == Skin.Covers.SQUARE ? 0 : 9 * k.round;
            int n = Math.round(side);
            BufferedImage c = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D q = c.createGraphics();
            quality(q);
            q.setColor(Color.WHITE);
            q.fill(r < 0 ? new java.awt.geom.Ellipse2D.Float(0, 0, n, n) : new RoundRectangle2D.Float(0, 0, n, n, r * 2, r * 2));
            q.setComposite(AlphaComposite.SrcIn);
            q.setColor(new Color(i % 2 == 0 ? k.accent : k.muted));
            q.fillRect(0, 0, n, n);
            q.setColor(new Color(i == 3 ? k.accent : k.surface));
            if (i == 0) q.fill(new java.awt.geom.Ellipse2D.Float(n * 0.22f, n * 0.22f, n * 0.56f, n * 0.56f)); else if (i == 1) for (int z = 0; z < 4; z++) q.fill(new java.awt.geom.Rectangle2D.Float(0, n * z / 4f, n, n / 8f)); else if (i == 2) { java.awt.geom.Path2D z = new java.awt.geom.Path2D.Float(); z.moveTo(0, n); z.lineTo(n, 0); z.lineTo(n, n); z.closePath(); q.fill(z); } else q.fill(new java.awt.geom.Rectangle2D.Float(n * 0.3f, 0, n * 0.4f, n));
            q.dispose();
            g.drawImage(c, Math.round(cx + 18 + i * (side + 10)), 158, null);
        }
        g.setColor(accent);
        g.fill(Ui2.shape(k, w / 2f - 13, by + 10, 26, 26, 13));
        g.setColor(Theme.alpha(text, 0.4f));
        g.fill(new java.awt.geom.Rectangle2D.Float(w / 2f + 30, by + 21, 110, 4));
        g.setColor(text);
        g.fill(new java.awt.geom.Rectangle2D.Float(28, by + 14, 78, 6));
        g.setColor(new Color(k.muted));
        g.fill(new java.awt.geom.Rectangle2D.Float(28, by + 26, 52, 5));
        g.dispose();
        made.put(id, o);
        return o;
    }

    private static int mixInk(int a, int b) { return Theme.mix(new Color(a), new Color(b), 0.45f).getRGB() & 0xffffff; }

    private static void box(Graphics2D g, Skin k, float x, float y, float w, float h, Color fill, Color line) {
        if (k.shape == Skin.Shape.BLOCK) { g.setColor(line); g.fill(Ui2.shape(k, x + 5, y + 5, w, h, 12)); }
        g.setColor(fill);
        g.fill(Ui2.shape(k, x, y, w, h, 12));
        if (k.border > 0) { g.setColor(line); g.setStroke(new java.awt.BasicStroke(k.border)); g.draw(Ui2.shape(k, x + k.border / 2, y + k.border / 2, w - k.border, h - k.border, 12)); }
    }

    /** Shapes of a theme other than the current one. */
    private static final class Ui2 {
        static java.awt.Shape shape(Skin k, float x, float y, float w, float h, float r) { r = Math.min(r * k.round, Math.min(w, h) / 2); return new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2); }
    }

    /** The generated tile that stands in for a missing cover. */
    public BufferedImage plain(String seed) { BufferedImage o = made.get("p" + seed); if (o == null) made.put("p" + seed, o = tile(seed)); return o; }

    BufferedImage stage(BufferedImage face, int w, int h, float radius) {
        String k = "bs" + System.identityHashCode(face) + ":" + w + "x" + h + ":" + Theme.version;
        BufferedImage r = cache.get(k);
        if (r != null) return r;
        for (java.util.Iterator<String> i = cache.keySet().iterator(); i.hasNext();) if (i.next().startsWith("bs")) i.remove();
        r = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = r.createGraphics();
        quality(g);
        g.setColor(Theme.SHELL);
        g.fill(new RoundRectangle2D.Float(0, 0, w, h, radius * 2, radius * 2));
        g.setComposite(AlphaComposite.SrcAtop);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int side = Math.max(Math.round(w * 0.56f), h);
        g.drawImage(face, Math.round(w * 0.56f) - side, Math.round((h - side) * 0.2f), side, side, null);
        Color c = Theme.SHELL, none = Theme.alpha(c, 0);
        g.setPaint(new java.awt.LinearGradientPaint(0, 0, w * 0.565f, 0, new float[] {0, 0.45f, 1}, new Color[] {Theme.alpha(c, 0.12f), Theme.alpha(c, 0.3f), c}));
        g.fillRect(0, 0, w, h);
        g.setPaint(new java.awt.LinearGradientPaint(0, h * 0.3f, 0, h, new float[] {0, 0.55f, 1}, new Color[] {none, Theme.alpha(c, 0.72f), c}));
        g.fillRect(0, 0, w, h);
        g.dispose();
        cache.put(k, r);
        return r;
    }

    /** Glowing sample text in a lyric font. */
    public BufferedImage sample(String t, dev.voxle.core.Settings.SkyFont f, dev.voxle.core.Settings.SkyColors mode, int a, int b, float size) {
        String k = "t" + t + f + mode + a + ":" + b + ":" + size;
        BufferedImage o = cache.get(k);
        if (o != null) return o;
        int pad = Math.round(size * 0.6f), w = Math.round(dev.voxle.core.sky.SkyLettering.width(t, f, size)) + 2 * pad, h = Math.round(size * 1.1f) + 2 * pad;
        BufferedImage mask = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = mask.createGraphics();
        quality(g);
        dev.voxle.core.sky.SkyLettering.draw(g, t, f, pad, h / 2f + size * 0.35f, size, Color.WHITE);
        g.dispose();
        float[] s = new float[w * h], glow;
        for (int i = 0; i < s.length; i++) s[i] = (mask.getRGB(i % w, i / w) >>> 24) / 255f;
        glow = s;
        int r = Math.max(1, Math.round(size * 0.11f));
        for (int n = 0; n < 2; n++) glow = blur(blur(glow, w, h, r, true), w, h, r, false);
        o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float at = Math.max(0, Math.min(1, (x - pad) / (float) Math.max(1, w - 2 * pad)));
            Color c = mode == dev.voxle.core.Settings.SkyColors.RAINBOW ? Color.getHSBColor(at * 0.82f, 0.6f, 1) : mode == dev.voxle.core.Settings.SkyColors.SOLID ? new Color(a) : Theme.mix(new Color(a), new Color(b), at);
            float m = s[y * w + x], gl = Math.min(1, glow[y * w + x] * 1.15f) * 0.75f;
            Color core = Theme.mix(c, Color.WHITE, 0.55f * m);
            o.setRGB(x, y, Math.round(255 * Math.max(m, gl)) << 24 | core.getRGB() & 0xffffff);
        }
        cache.put(k, o);
        return o;
    }

    private static float[] blur(float[] a, int w, int h, int r, boolean across) {
        float[] o = new float[a.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float v = 0;
            for (int d = -r; d <= r; d++) { int p = across ? x + d : y + d; if (p >= 0 && p < (across ? w : h)) v += across ? a[y * w + p] : a[p * w + x]; }
            o[y * w + x] = v / (2 * r + 1);
        }
        return o;
    }

    BufferedImage collage(java.util.List<BufferedImage> four) {
        StringBuilder k = new StringBuilder("c");
        for (BufferedImage i : four) k.append(System.identityHashCode(i)).append(',');
        BufferedImage o = made.get(k.toString());
        if (o != null) return o;
        o = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        for (int i = 0; i < 4; i++) g.drawImage(scale(four.get(i), 200), i % 2 * 200, i / 2 * 200, null);
        g.dispose();
        made.put(k.toString(), o);
        return o;
    }

    BufferedImage gradientTile(String id, int[] c, Icons icon) {
        BufferedImage o = made.get("t" + id);
        if (o != null) return o;
        o = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        quality(g);
        g.setColor(new Color(c[0]));
        g.fillRect(0, 0, 400, 400);
        for (int i = 3; i >= 0; i--) icon.draw(g, 200 + i * 26, 200 + i * 26, 250, Theme.mix(new Color(c[1]), new Color(c[0]), i * 0.27f)); // the icon and its echoes
        g.dispose();
        made.put("t" + id, o);
        return o;
    }

    private static final int[][] INKS = {{0xff4d2e, 0xffe9d6, 0x2a0b1f}, {0x1f3df0, 0xf4f1e6, 0x0b1033}, {0xffc62b, 0x1b1a17, 0x6b1f0f}, {0x0fa07a, 0xfff6dd, 0x05302a}, {0xf26bb5, 0x2a0f3a, 0x7a1149}, {0x7fd3f7, 0x10233f, 0x123a72}, {0xc8f04a, 0x17210a, 0x25501c}, {0xb01e3b, 0xffd9a8, 0x2d0713}, {0xf5f0e6, 0xd8321f, 0x1a1a1a}, {0x5b2fd0, 0xffd447, 0x190a45}};

    /** A small poster: the artist's picture in two inks and the mix's name set large. Six layouts, picked by name. */
    BufferedImage mixCover(BufferedImage photo, String title, String id) {
        String k = "m" + id + title + (photo == null ? "" : System.identityHashCode(photo));
        BufferedImage o = made.get(k);
        if (o != null) return o;
        int n = 480, h = (id + title).hashCode() * 31 >>> 1, layout = h / 7 % 6;
        int[] ink = INKS[h % INKS.length];
        Color flat = new Color(ink[0]), type = new Color(ink[1]);
        BufferedImage p = duotone(scale(photo == null ? tile(id) : photo, n), ink[2], ink[0]);
        o = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        quality(g);
        g.setColor(flat);
        g.fillRect(0, 0, n, n);
        java.awt.Font f = Theme.face("Shoulders", true);
        switch (layout) {
            case 0: // full picture, name across the foot
                g.drawImage(p, 0, 0, null);
                g.setPaint(new java.awt.GradientPaint(0, n * 0.35f, new Color(ink[2] >> 16 & 255, ink[2] >> 8 & 255, ink[2] & 255, 0), 0, n * 0.8f, new Color(ink[2])));
                g.fillRect(0, 0, n, n);
                stack(g, f, title, 26, n - 26, n - 52, n * 0.52f, 150, light(ink), false);
                break;
            case 1: { // name up the spine
                g.drawImage(p, 140, 0, null);
                g.setColor(flat);
                g.fillRect(0, 0, 140, n);
                java.awt.geom.AffineTransform t = g.getTransform();
                g.translate(140, n);
                g.rotate(-Math.PI / 2);
                stack(g, f, title, 22, -22, n - 44, 104, 118, type, false);
                g.setTransform(t);
                break;
            }
            case 2: // round picture on a flat ground
                g.setClip(new java.awt.geom.Ellipse2D.Float(120, 150, 400, 400));
                g.drawImage(p, 80, 110, null);
                g.setClip(null);
                stack(g, f, title, 26, 26, n - 52, n * 0.42f, 132, type, true);
                break;
            case 3: // three strips out of step
                for (int i = 0; i < 3; i++) g.drawImage(p, i * 160, -60 + i * 60, i * 160 + 160, n - 60 + i * 60, i * 160, 0, i * 160 + 160, n, null);
                g.setColor(flat);
                g.fillRect(0, 300, n, 138);
                stack(g, f, title, 24, 430, n - 48, 122, 120, type, false);
                break;
            case 4: { // printed dots
                BufferedImage s = scale(photo == null ? tile(id) : photo, 60);
                g.setColor(new Color(ink[2]));
                for (int y = 0; y < 60; y++) for (int x = 0; x < 60; x++) {
                    int c = s.getRGB(x, y);
                    float v = 1 - ((c >> 16 & 255) * 0.3f + (c >> 8 & 255) * 0.59f + (c & 255) * 0.11f) / 255, r = 5.7f * (float) Math.sqrt(Math.max(0, v));
                    float cx = x * 8 + (y % 2) * 4 + 4, cy = y * 8 + 4;
                    if (r > 0.6f) g.fill(new java.awt.geom.Ellipse2D.Float(cx - r, cy - r, 2 * r, 2 * r));
                }
                g.setColor(flat);
                g.fillRect(0, 0, n, 150);
                stack(g, f, title, 24, 18, n - 48, 118, 118, type, true);
                break;
            }
            default: // the name again and again behind a small picture
                float size = fit(f, title, n * 1.02f, 150), step = size * 1.06f;
                g.setFont(f.deriveFont(size));
                for (int i = 0; i < 8; i++) { g.setColor(Theme.alpha(i == 1 ? type : new Color(ink[2]), i == 1 ? 1 : 0.32f)); g.drawString(title, 20, size * 1.02f + i * step); }
                g.drawImage(p, 220, 220, 260, 260, null);
        }
        g.dispose();
        made.put(k, o);
        return o;
    }

    private static Color light(int[] ink) { Color b = new Color(ink[1]); return b.getRed() * 3 + b.getGreen() * 6 + b.getBlue() > 1500 ? b : Color.WHITE; }

    private static float fit(java.awt.Font f, String s, float w, float most) { return Math.min(most, 100 * w / Math.max(1, Theme.width(f.deriveFont(100f), s))); }

    /** Sets a name as large as its box allows, breaking it into rows where that makes it larger. */
    private static void stack(Graphics2D g, java.awt.Font f, String title, float x, float y, float w, float h, float most, Color c, boolean fromTop) {
        String[] words = title.split(" ");
        java.util.List<String> best = null;
        float size = 0;
        for (int rows = 1; rows <= Math.min(4, words.length); rows++) {
            int longest = 0;
            for (String s : words) longest = Math.max(longest, s.length());
            for (int limit = Math.max(longest, title.length() / rows); limit <= title.length(); limit++) {
                java.util.List<String> l = new java.util.ArrayList<String>();
                StringBuilder b = new StringBuilder();
                for (String s : words) { if (b.length() > 0 && b.length() + 1 + s.length() > limit) { l.add(b.toString()); b.setLength(0); } b.append(b.length() > 0 ? " " : "").append(s); }
                l.add(b.toString());
                if (l.size() > rows) continue;
                float z = Math.min(most, h / l.size() / 1.06f);
                for (String s : l) z = Math.min(z, fit(f, s, w, most));
                if (z > size) { size = z; best = l; }
                break;
            }
        }
        g.setFont(f.deriveFont(size));
        g.setColor(c);
        float lead = size * 1.06f, at = fromTop ? y + size * 0.95f : y - (best.size() - 1) * lead;
        for (String s : best) { g.drawString(s, x, at); at += lead; }
    }

    /** Maps dark to light onto two inks. */
    static BufferedImage duotone(BufferedImage src, int dark, int light) {
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        float lo = 1, hi = 0;
        float[] v = new float[w * h];
        for (int i = 0; i < v.length; i++) { int c = src.getRGB(i % w, i / w); v[i] = ((c >> 16 & 255) * 0.3f + (c >> 8 & 255) * 0.59f + (c & 255) * 0.11f) / 255; lo = Math.min(lo, v[i]); hi = Math.max(hi, v[i]); }
        for (int i = 0; i < v.length; i++) {
            float t = (v[i] - lo) / Math.max(0.15f, hi - lo);
            t = Math.max(0, Math.min(1, t * t * (3 - 2 * t)));
            int c = 0;
            for (int sh = 16; sh >= 0; sh -= 8) { int a = dark >> sh & 255, b = light >> sh & 255; c = c << 8 | Math.round(a + (b - a) * t); }
            o.setRGB(i % w, i / w, c);
        }
        return o;
    }

    /** A mirrored block pattern, so songs without a cover are still easy to tell apart. */
    private static BufferedImage tile(String seed) {
        Random r = new Random(seed.hashCode() * 31L + 7);
        float hue = r.nextFloat();
        BufferedImage o = new BufferedImage(320, 320, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 4; x++) {
            float lift = 0.13f + 0.05f * (7 - y) / 7f + (r.nextInt(3) == 0 ? 0.16f + r.nextFloat() * 0.3f : r.nextFloat() * 0.05f);
            g.setColor(Color.getHSBColor(hue + (r.nextFloat() - 0.5f) * 0.1f, 0.38f, lift));
            g.fillRect(x * 40, y * 40, 40, 40);
            g.fillRect((7 - x) * 40, y * 40, 40, 40);
        }
        g.dispose();
        return o;
    }

    /** A dark, heavily blurred cover filling w by h with rounded corners. */
    public BufferedImage backdrop(BufferedImage src, String seed, int w, int h, float radius, Color under) {
        String k = "b" + (src == null ? "g" + seed.hashCode() : "" + System.identityHashCode(src)) + ":" + w + "x" + h + (under == null ? "" : "u") + Theme.version + ":" + radius;
        BufferedImage r = cache.get(k);
        if (r != null) return r;
        int kept = 0;
        for (String o : cache.keySet()) if (o.startsWith("b")) kept++;
        for (java.util.Iterator<String> i = cache.keySet().iterator(); kept > 2 && i.hasNext();) if (i.next().startsWith("b")) { i.remove(); kept--; } // large: keep only a few
        int n = 40;
        BufferedImage s = scale(src == null ? tile(seed) : src, n);
        float[][] c = new float[3][n * n];
        for (int i = 0; i < n * n; i++) { int p = s.getRGB(i % n, i / n); c[0][i] = p >> 16 & 255; c[1][i] = p >> 8 & 255; c[2][i] = p & 255; }
        for (int ch = 0; ch < 3; ch++) for (int pass = 0; pass < 3; pass++) c[ch] = box(box(c[ch], n, 5, 1), n, 5, n);
        for (int i = 0; i < n * n; i++) {
            float lum = c[0][i] * 0.3f + c[1][i] * 0.59f + c[2][i] * 0.11f;
            float dim = Math.min(0.62f, 84f / Math.max(1, lum)); // bright covers are pulled down so white text stays readable
            boolean light = Theme.skin.light();
            int wash = Theme.skin.shell;
            for (int ch = 0; ch < 3; ch++) {
                float v = lum + (c[ch][i] - lum) * 1.25f;
                c[ch][i] = Math.max(0, Math.min(255, light ? v * 0.3f + (wash >> 16 - 8 * ch & 255) * 0.72f : v * dim));
            }
        }
        // Enlarged in floating point and dithered: rounding first would leave visible stripes.
        int m = Math.max(64, Math.max(w, h) / 2);
        BufferedImage mid = new BufferedImage(m, m, BufferedImage.TYPE_INT_RGB);
        int[] out = ((java.awt.image.DataBufferInt) mid.getRaster().getDataBuffer()).getData();
        int noise = 12345;
        for (int y = 0; y < m; y++) {
            float fy = y * (n - 1f) / m;
            int y0 = (int) fy;
            fy -= y0;
            for (int x = 0; x < m; x++) {
                float fx = x * (n - 1f) / m;
                int x0 = (int) fx, at = y0 * n + x0, rgb = 0;
                fx -= x0;
                noise = noise * 1103515245 + 12345;
                float d = (noise >>> 16 & 1023) / 1023f;
                for (int ch = 0; ch < 3; ch++) {
                    float[] p = c[ch];
                    float top = p[at] + (p[at + 1] - p[at]) * fx, low = p[at + n] + (p[at + n + 1] - p[at + n]) * fx;
                    rgb = rgb << 8 | Math.min(255, (int) (top + (low - top) * fy + d));
                }
                out[y * m + x] = rgb;
            }
        }
        r = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = r.createGraphics();
        quality(g);
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(0, 0, w, h, radius * 2, radius * 2));
        g.setComposite(AlphaComposite.SrcIn);
        int side = Math.max(w, h);
        g.drawImage(mid, (w - side) / 2, (h - side) / 2, side, side, null);
        if (under != null) { g.setComposite(AlphaComposite.DstOver); g.setColor(under); g.fillRect(0, 0, w, h); }
        g.dispose();
        cache.put(k, r);
        return r;
    }

    private static float[] box(float[] a, int n, int radius, int stride) {
        float[] o = new float[a.length];
        int other = stride == 1 ? n : 1;
        for (int line = 0; line < n; line++) for (int i = 0; i < n; i++) {
            float s = 0;
            for (int d = -radius; d <= radius; d++) s += a[line * other + Math.max(0, Math.min(n - 1, i + d)) * stride];
            o[line * other + i * stride] = s / (2 * radius + 1);
        }
        return o;
    }
}
