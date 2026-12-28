package dev.voxle.core.ui;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A page's content cut into strips that the graphics card slides up and down. Scrolling then costs a few textured
 * squares per frame; the interface thread only paints strips that come near the window.
 */
final class ScrollLayer {
    static final int BAND = 256;

    /** One strip. {@code tex} belongs to the render thread; the images are swapped under the surface's lock. */
    static final class Band {
        final PixelImage tex = new PixelImage();
        volatile BufferedImage shown, pending;
        BufferedImage last;
        int[] changed;
        // Prepared by the interface thread, handed over together with the frame that needs it.
        BufferedImage made;
        int[] madeChanged;
        int painted = -1;
        final BufferedImage[] pool = new BufferedImage[3];

        BufferedImage free(int w) {
            for (int i = 0; i < 3; i++) {
                if (pool[i] == null || pool[i].getWidth() != w) return pool[i] = new BufferedImage(w, BAND, BufferedImage.TYPE_INT_ARGB_PRE);
                if (pool[i] != shown && pool[i] != pending && pool[i] != last && pool[i] != made) return pool[i];
            }
            return new BufferedImage(w, BAND, BufferedImage.TYPE_INT_ARGB_PRE);
        }
    }

    /** What the render thread needs for one frame. Immutable apart from the bands' textures. */
    static final class Shot {
        Scroller scroller;
        Band[] bands;
        /** Which strip each band holds. */
        int[] index;
        float x, y, w, h, dy, alpha, scale;
        boolean blocked;
        Rectangle2D.Float covered;
    }

    final String id;
    final int w;
    final Map<Integer, Band> bands = new HashMap<Integer, Band>();
    private final List<Band> spare = new ArrayList<Band>();
    BufferedImage scratch;
    /** First and one past the last strip being painted. */
    int from, to;
    int moves = -1;
    /** Strips with a lower stamp were painted before the current scroll began. */
    int stamp;

    ScrollLayer(String id, int w) { this.id = id; this.w = w; }

    /** True when every strip between two offsets (in pixels) has been painted since the scroll began. */
    boolean covers(float top, float bottom, float content) {
        for (int k = Math.max(0, (int) Math.floor(top / BAND)); k * BAND < Math.min(bottom, content); k++) { Band b = bands.get(k); if (b == null || b.painted < stamp) return false; }
        return true;
    }

    Graphics2D begin(int from, int to) {
        this.from = from;
        this.to = to;
        int h = (to - from) * BAND;
        if (scratch == null || scratch.getHeight() < h) scratch = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Fast.clear(Fast.pixels(scratch), w * h);
        Graphics2D g = scratch.createGraphics();
        g.clipRect(0, 0, w, h);
        return g;
    }

    /** Prepares strips of which only one area is painted again: they start out as they were. False when one of them doesn't exist yet. */
    boolean reload() {
        int[] px = Fast.pixels(scratch);
        for (int k = from; k < to; k++) { Band b = bands.get(k); if (b == null || b.last == null || b.last.getWidth() != w) return false; }
        for (int k = from; k < to; k++) System.arraycopy(Fast.pixels(bands.get(k).last), 0, px, (k - from) * BAND * w, BAND * w);
        return true;
    }

    /** Cuts what was painted into strips, skipping those that didn't change. Nothing the render thread uses is touched yet. */
    void finish(int keepFrom, int keepTo) {
        for (java.util.Iterator<Map.Entry<Integer, Band>> i = bands.entrySet().iterator(); i.hasNext();) {
            Map.Entry<Integer, Band> e = i.next();
            if (e.getKey() >= keepFrom && e.getKey() < keepTo) continue;
            spare.add(e.getValue());
            i.remove();
        }
        if (from >= to) return;
        int[] px = ((DataBufferInt) scratch.getRaster().getDataBuffer()).getData();
        for (int k = from; k < to; k++) {
            Band b = bands.get(k);
            if (b == null) { bands.put(k, b = spare.isEmpty() ? new Band() : spare.remove(spare.size() - 1)); }
            b.painted = stamp;
            int off = (k - from) * BAND * w;
            if (b.last != null && b.last.getWidth() == w) {
                int[] was = ((DataBufferInt) b.last.getRaster().getDataBuffer()).getData();
                int i = 0, n = BAND * w;
                while (i < n && was[i] == px[off + i]) i++;
                if (i == n) continue;
            }
            BufferedImage n = b.free(w);
            System.arraycopy(px, off, ((DataBufferInt) n.getRaster().getDataBuffer()).getData(), 0, BAND * w);
            b.madeChanged = b.last == null || b.last.getWidth() != w ? null : PixelImage.diff(b.last, n);
            b.made = b.last = n;
        }
        while (spare.size() > 6) spare.remove(0).tex.dispose();
    }

    /** Publishes the prepared strips. Quick; call with the surface's lock held, along with the frame. */
    void hand(Shot s) {
        s.bands = bands.values().toArray(new Band[0]);
        s.index = new int[s.bands.length];
        int i = 0;
        for (int k : bands.keySet()) s.index[i++] = k;
        for (Band b : s.bands) if (b.made != null) {
            b.changed = b.pending != null ? null : b.madeChanged; // if the previous version was never shown, its changes have to be included
            b.pending = b.made;
            b.made = null;
        }
    }

    void dispose() { for (Band b : bands.values()) b.tex.dispose(); for (Band b : spare) b.tex.dispose(); bands.clear(); spare.clear(); scratch = null; }

    private static final PixelImage DOT = dot();
    private static PixelImage dot() {
        BufferedImage i = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = i.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setComposite(AlphaComposite.Src);
        g.setColor(java.awt.Color.WHITE);
        g.fill(new java.awt.geom.Ellipse2D.Float(0, 0, 8, 8));
        g.dispose();
        return new PixelImage(i);
    }

    /** Draws the strips in view. {@code k} is screen pixels per painted pixel. Render thread only. */
    static void draw(Canvas c, Shot s, float k) {
        float off = Math.round(s.scroller.pos * s.scale);
        int tint = Math.round(255 * s.alpha) * 0x01010101;
        boolean warmed = false;
        for (int n = 0; n < s.bands.length; n++) {
            Band b = s.bands[n];
            if (b.tex.pixels == null) continue;
            float top = s.index[n] * BAND - off, lo = Math.max(0, top), hi = Math.min(s.h, top + BAND);
            if (hi <= lo) { // off screen: prepare at most one per frame, so a fast scroll never waits for an upload
                if (!warmed && b.tex.uploadedVersion != b.tex.version) { c.quad(b.tex, new float[12], 0, 0, 0, 0, 0, 0); warmed = true; }
                continue;
            }
            rect(c, b.tex, s.x * k, (s.y + lo + s.dy) * k, s.w * k, (hi - lo) * k, (lo - top) / BAND, (hi - top) / BAND, tint);
        }
        float max = s.scroller.max * s.scale;
        if (max < 1) return;
        float bar = Math.max(36 * s.scale, s.h * s.h / (s.h + max)), wide = 4 * s.scale, x = s.x + s.w - 8 * s.scale, y = s.y + s.dy + 2 + s.scroller.pos * s.scale / max * (s.h - bar - 4);
        java.awt.Color t = Theme.TEXT;
        float a = s.alpha * (s.scroller.moving() ? 0.42f : 0.2f);
        int bt = Math.round(255 * a) << 24 | Math.round(t.getRed() * a) << 16 | Math.round(t.getGreen() * a) << 8 | Math.round(t.getBlue() * a);
        rect(c, DOT, x * k, y * k, wide * k, wide / 2 * k, 0, 0.5f, bt);
        rect(c, DOT, x * k, (y + wide / 2) * k, wide * k, (bar - wide) * k, 0.5f, 0.5f, bt);
        rect(c, DOT, x * k, (y + bar - wide / 2) * k, wide * k, wide / 2 * k, 0.5f, 1, bt);
    }

    static void rect(Canvas c, PixelImage i, float x, float y, float w, float h, float v0, float v1, int tint) {
        c.quad(i, new float[] {x, y, 0, x, y + h, 0, x + w, y + h, 0, x + w, y, 0}, 0, v0, 1, v1, tint, tint);
    }
}
