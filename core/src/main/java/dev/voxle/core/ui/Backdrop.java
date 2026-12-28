package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Draws what lies behind and above the painted interface: wallpaper, drifting shapes, stickers and screen texture. */
public final class Backdrop {
    static final class Sticker {
        final Gif gif;
        /** Centre and width as parts of the window; the window's width is 1. */
        final float x, y, w, alpha;
        final boolean flip;
        Sticker(Gif gif, float x, float y, float w, float alpha, boolean flip) { this.gif = gif; this.x = x; this.y = y; this.w = w; this.alpha = alpha; this.flip = flip; }
    }

    /** Draws something of its own inside the window, such as the live sky in the settings. */
    public interface Live { void draw(Canvas c, float x, float y, float w, float h, float dt); }

    static final class Scene {
        /** A finished picture at window size with its corners cut, or null. */
        BufferedImage wall;
        Gif gif;
        float dim, radius;
        int dimColor;
        Skin.Drift drift = Skin.Drift.NONE;
        Skin.Veil veil = Skin.Veil.NONE;
        int tint = 0xffffff;
        float speed = 1, density = 1;
        List<Sticker> stickers = Collections.emptyList();
        Live live;
        /** Place of {@link #live} in surface pixels. */
        float lx, ly, lw, lh;
        float scale = 1;
    }

    private static final PixelImage WHITE = solid();
    private static PixelImage solid() { BufferedImage i = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB_PRE); for (int k = 0; k < 16; k++) i.setRGB(k % 4, k / 4, -1); return new PixelImage(i); }

    private BufferedImage wallNow;
    private PixelImage wall, before;
    private float fade = 1;
    private double clock;

    static int premul(int rgb, float a) { return Hud.premul(rgb, a); }

    void behind(Canvas c, Scene s, int w, int h, float margin, float dt, Voxle app) {
        clock += dt * app.settings.animationSpeed;
        ScrollLayer.rect(c, WHITE, 0, 0, w, h, 0.4f, 0.6f, premul(0, 0.47f));
        if (s == null) return;
        float x = margin, y = margin, ww = w - 2 * margin, wh = h - 2 * margin;
        if (s.gif != null) {
            drop();
            cover(c, s.gif.now(app.settings.animationSpeed <= 0 ? 0 : clock * 1000), s.gif.width, s.gif.height, x, y, ww, wh, 1);
            if (s.dim > 0) ScrollLayer.rect(c, WHITE, x, y, ww, wh, 0.4f, 0.6f, premul(s.dimColor, s.dim));
        } else {
            if (s.wall != wallNow) {
                if (before != null) before.dispose();
                before = wall;
                wall = s.wall == null ? null : new PixelImage(s.wall);
                wallNow = s.wall;
                fade = before == null || app.settings.animationSpeed <= 0 ? 1 : 0;
            }
            fade = Math.min(1, fade + dt * 2);
            float e = fade * fade * (3 - 2 * fade);
            if (before != null && fade < 1) ScrollLayer.rect(c, before, x, y, ww, wh, 0, 1, 0xffffffff);
            else if (before != null) { before.dispose(); before = null; }
            if (wall != null) ScrollLayer.rect(c, wall, x, y, ww, wh, 0, 1, premul(0xffffff, e));
        }
        if (s.drift != Skin.Drift.NONE && app.settings.animationSpeed > 0) drift(c, s, x, y, ww, wh);
    }

    private void drop() { if (wall != null) wall.dispose(); if (before != null) before.dispose(); wall = before = null; wallNow = null; }

    /** Fills a box with a picture, cropping what doesn't fit. */
    private static void cover(Canvas c, PixelImage i, int iw, int ih, float x, float y, float w, float h, float a) {
        float k = Math.max(w / iw, h / ih), u = Math.min(0.5f, w / (iw * k) / 2), v = Math.min(0.5f, h / (ih * k) / 2);
        int t = premul(0xffffff, a);
        c.quad(i, new float[] {x, y, 0, x, y + h, 0, x + w, y + h, 0, x + w, y, 0}, 0.5f - u, 0.5f - v, 0.5f + u, 0.5f + v, t, t);
    }

    void between(Canvas c, Scene s, int w, int h, float margin, Voxle app) {
        if (s == null) return;
        long now = System.nanoTime();
        float dt = liveNanos == 0 ? 0 : Math.min(0.1f, (now - liveNanos) / 1e9f);
        liveNanos = now;
        if (s.live != null) s.live.draw(c, margin + s.lx * s.scale, margin + s.ly * s.scale, s.lw * s.scale, s.lh * s.scale, dt);
        float ww = w - 2 * margin, wh = h - 2 * margin;
        for (Sticker k : s.stickers) {
            float sw = k.w * ww, sh = sw * k.gif.height / k.gif.width, x = margin + k.x * ww - sw / 2, y = margin + k.y * wh - sh / 2;
            int t = premul(0xffffff, k.alpha);
            c.quad(k.gif.now(app.settings.animationSpeed <= 0 ? 0 : clock * 1000), new float[] {x, y, 0, x, y + sh, 0, x + sw, y + sh, 0, x + sw, y, 0}, k.flip ? 1 : 0, 0, k.flip ? 0 : 1, 1, t, t);
        }
    }
    private long liveNanos;

    private Skin.Veil veilNow = Skin.Veil.NONE;
    private int veilW, veilH;
    private PixelImage veil;

    void above(Canvas c, Scene s, int w, int h, float margin, Voxle app) {
        if (s == null || s.veil == Skin.Veil.NONE) return;
        int vw = Math.round(w - 2 * margin), vh = Math.round(h - 2 * margin);
        if (veil == null || s.veil != veilNow || vw != veilW || vh != veilH) {
            if (veil != null) veil.dispose();
            veil = new PixelImage(texture(s.veil, vw, vh));
            veilNow = s.veil; veilW = vw; veilH = vh;
        }
        ScrollLayer.rect(c, veil, margin, margin, vw, vh, 0, 1, 0xffffffff);
    }

    private static BufferedImage texture(Skin.Veil v, int w, int h) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        int[] p = ((java.awt.image.DataBufferInt) i.getRaster().getDataBuffer()).getData();
        int u = Math.max(1, Math.round(h / 700f)), noise = 9;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a;
            if (v == Skin.Veil.SCANLINES) { a = y / u % 3 == 0 ? 46 : 0; double dx = x / (double) w - 0.5, dy = y / (double) h - 0.5; a += (int) (90 * Math.max(0, dx * dx + dy * dy - 0.26)); }
            else if (v == Skin.Veil.HALFTONE) { int q = 4 * u; double d = Math.hypot((x + y) % q - q / 2.0, (x - y + 4096 * q) % q - q / 2.0); a = d < u * 0.75 ? 13 : 0; }
            else { noise = noise * 1103515245 + 12345; int n = noise >>> 16 & 255; a = n > 128 ? (n - 128) / 9 : 0; if ((noise >>> 24 & 1) == 0) { p[y * w + x] = a * 0x01010101; continue; } }
            p[y * w + x] = Math.min(255, a) << 24;
        }
        return i;
    }

    // ---- drifting shapes ----

    private final PixelImage[] shapes = new PixelImage[Skin.Drift.values().length];

    private PixelImage shape(Skin.Drift d) {
        PixelImage p = shapes[d.ordinal()];
        if (p != null) return p;
        BufferedImage i = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = i.createGraphics();
        Images.quality(g);
        g.setColor(Color.WHITE);
        switch (d) {
            case PETALS: { Path2D q = new Path2D.Float(); q.moveTo(32, 6); q.curveTo(58, 14, 54, 46, 32, 58); q.curveTo(10, 46, 6, 14, 32, 6); g.fill(q); break; }
            case PIXELS: g.fillRect(12, 12, 40, 40); break;
            case RAIN: g.setPaint(new java.awt.GradientPaint(0, 2, new Color(255, 255, 255, 0), 0, 60, Color.WHITE)); g.fillRect(29, 2, 6, 58); break;
            case STARS: { Path2D q = new Path2D.Float(); q.moveTo(32, 2); q.quadTo(34, 30, 62, 32); q.quadTo(34, 34, 32, 62); q.quadTo(30, 34, 2, 32); q.quadTo(30, 30, 32, 2); g.fill(q); break; }
            case BUBBLES: Scenes.bubble(g, 32, 32, 28); break;
            case NOTES: g.fill(new Ellipse2D.Float(8, 40, 20, 16)); g.fillRect(23, 8, 5, 41); { Path2D q = new Path2D.Float(); q.moveTo(28, 8); q.curveTo(30, 20, 50, 20, 46, 38); q.curveTo(46, 28, 34, 26, 28, 24); q.closePath(); g.fill(q); } break;
            default: g.setPaint(new java.awt.RadialGradientPaint(32, 32, 30, new float[] {0, 0.35f, 1}, new Color[] {Color.WHITE, new Color(255, 255, 255, 170), new Color(255, 255, 255, 0)})); g.fillRect(0, 0, 64, 64);
        }
        g.dispose();
        return shapes[d.ordinal()] = new PixelImage(i);
    }

    private static float hash(int i, int k) { int n = i * 374761393 + k * 668265263; n = (n ^ n >>> 13) * 1274126177; return ((n ^ n >>> 16) & 0xffff) / 65536f; }

    /** Every shape's place follows from the clock alone, so nothing has to be stored or can pile up. */
    private void drift(Canvas c, Scene s, float x, float y, float w, float h) {
        PixelImage p = shape(s.drift);
        int n = Math.round((s.drift == Skin.Drift.RAIN ? 90 : s.drift == Skin.Drift.STARS ? 46 : 38) * s.density);
        float u = h / 1000f;
        double t = clock * s.speed;
        for (int i = 0; i < n; i++) {
            float a = hash(i, 1), b = hash(i, 2), z = hash(i, 3), q = hash(i, 4), px, py, size, turn = 0, al;
            switch (s.drift) {
                case RAIN: { float f = frac(b + t * (0.9 + z * 0.7)); px = a + 0.06f * f; py = f * 1.1f - 0.05f; size = 20 + 26 * z; turn = -0.1f; al = 0.2f + 0.25f * z; break; }
                case STARS: px = a; py = b; size = 8 + 18 * z; al = (float) Math.pow(0.5 + 0.5 * Math.sin(t * (0.8 + q * 1.6) + a * 40), 3) * 0.9f; break;
                case BUBBLES: { float f = frac(b + t * (0.02 + 0.03 * z)); px = a + 0.012f * (float) Math.sin(t * 0.8 + i); py = 1.06f - f * 1.12f; size = 18 + 70 * z * z; al = 0.8f; break; }
                case EMBERS: { float f = frac(b + t * (0.04 + 0.06 * z)); px = a + 0.03f * (float) Math.sin(t * 0.9 + i * 1.7); py = 1.03f - f * 1.05f; size = 7 + 12 * z; al = (1 - f) * (0.6f + 0.4f * (float) Math.sin(t * 5 + i)); break; }
                case PIXELS: { float f = frac(b + t * (0.012 + 0.02 * z)); px = a; py = 1.03f - f * 1.06f; size = 7 + 9 * Math.round(z * 2); al = 0.28f + 0.3f * q; break; }
                case NOTES: { float f = frac(b + t * (0.025 + 0.03 * z)); px = a + 0.02f * (float) Math.sin(t + i * 2); py = 1.05f - f * 1.1f; size = 24 + 22 * z; turn = 0.3f * (float) Math.sin(t * 0.9 + i); al = 0.6f * Math.min(1, (1 - f) * 3); break; }
                case PETALS: { float f = frac(b + t * (0.035 + 0.035 * z)); px = frac(a + 0.16 * f + 0.02 * Math.sin(t * 0.7 + i)); py = f * 1.1f - 0.05f; size = 13 + 16 * z; turn = (float) (t * (0.4 + q) + i); al = 0.85f; break; }
                default: { float f = frac(b + t * (0.03 + 0.05 * z)); px = a + 0.02f * (float) Math.sin(t * 0.5 + i); py = f * 1.1f - 0.05f; size = 6 + 12 * z; al = 0.35f + 0.5f * z; }
            }
            float cx = x + px * w, cy = y + py * h, r = size * u / 2 * 1.5f;
            float edge = Math.min(1, Math.min(Math.min(cx - x - r, x + w - r - cx), Math.min(cy - y - r, y + h - r - cy)) / (24 * u)); // never leave the window
            if (edge <= 0 || al <= 0.01f) continue;
            float co = (float) Math.cos(turn) * r, si = (float) Math.sin(turn) * r, sq = s.drift == Skin.Drift.PETALS ? 0.45f + 0.55f * Math.abs((float) Math.sin(t * (0.9 + q) + i)) : 1;
            int tint = premul(s.tint, al * edge);
            c.quad(p, new float[] {cx - co * sq + si, cy - si * sq - co, 0, cx - co * sq - si, cy - si * sq + co, 0, cx + co * sq - si, cy + si * sq + co, 0, cx + co * sq + si, cy + si * sq - co, 0}, 0, 0, 1, 1, tint, tint);
        }
    }

    private static float frac(double v) { return (float) (v - Math.floor(v)); }
}
