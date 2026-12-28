package dev.voxle.core.ui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Pixels an adapter can upload as a texture: premultiplied ARGB, one int per pixel, no padding.
 * {@link #version} increases whenever the content changes. {@link #handle} belongs to the adapter.
 */
public final class PixelImage {
    private static final ConcurrentLinkedQueue<PixelImage> DISPOSED = new ConcurrentLinkedQueue<PixelImage>();

    public int width, height;
    public int[] pixels;
    public int version = 1;
    public Object handle;
    public int uploadedVersion;
    /** Size of the adapter's texture, so it can be refilled instead of recreated. */
    public int textureWidth, textureHeight;

    public PixelImage() {}
    public PixelImage(BufferedImage i) { set(i); }

    /** Changed area per band of {@link #STRIPE} rows: first and last column, empty when last is lower. Null means everything. */
    private int[] stripes;
    static final int STRIPE = 32;

    /** Replaces the content with an image of the same size of which only {@code changed} differs from the current one. */
    void set(BufferedImage i, int[] changed) {
        boolean partial = changed != null && i.getWidth() == width && i.getHeight() == height && (uploadedVersion == version || stripes != null);
        int[] was = stripes;
        boolean clean = uploadedVersion == version;
        set(i);
        if (!partial) return;
        stripes = changed.clone();
        if (!clean) for (int k = 0; k < stripes.length; k += 2) { // the last change was never uploaded: keep it
            if (was[k + 1] < was[k]) continue;
            if (stripes[k + 1] < stripes[k]) { stripes[k] = was[k]; stripes[k + 1] = was[k + 1]; }
            else { stripes[k] = Math.min(stripes[k], was[k]); stripes[k + 1] = Math.max(stripes[k + 1], was[k + 1]); }
        }
    }

    /** Areas that differ between two images of the same size, in the form {@link #set} takes. */
    static int[] diff(BufferedImage before, BufferedImage after) { return diff(before, after, 0, after.getHeight()); }

    /** As above, when it is known that nothing changed outside some rows. */
    static int[] diff(BufferedImage before, BufferedImage after, int top, int end) {
        int w = after.getWidth(), h = after.getHeight();
        int[] a = ((DataBufferInt) before.getRaster().getDataBuffer()).getData(), b = ((DataBufferInt) after.getRaster().getDataBuffer()).getData();
        int[] r = new int[(h + STRIPE - 1) / STRIPE * 2];
        int from = Math.max(0, top / STRIPE), to = Math.min(r.length / 2, (end + STRIPE - 1) / STRIPE), n = Math.max(0, to - from), parts = w * (long) (end - top) < 300000 ? 1 : 4;
        for (int s = 0; s < r.length / 2; s++) if (s < from || s >= to) { r[s * 2] = w; r[s * 2 + 1] = -1; }
        java.util.stream.IntStream all = java.util.stream.IntStream.range(0, parts); // whole pictures are compared by several cores at once
        (parts > 1 ? all.parallel() : all).forEach(q -> { for (int s = from + n * q / parts; s < from + n * (q + 1) / parts; s++) compare(a, b, w, h, s, r); });
        return r;
    }

    private static void compare(int[] a, int[] b, int w, int h, int s, int[] r) {
            int lo = w, hi = -1;
            for (int y = s * STRIPE, end = Math.min(h, y + STRIPE); y < end; y++) {
                int o = y * w, x = 0;
                while (x < lo && a[o + x] == b[o + x]) x++;
                if (x < lo) lo = x;
                x = w - 1;
                while (x > hi && a[o + x] == b[o + x]) x--;
                if (x > hi) hi = x;
            }
            r[s * 2] = lo;
            r[s * 2 + 1] = hi;
    }

    /** Areas to upload as x, y, width, height; the whole image when it is new. Adapters call this once per upload. */
    public java.util.List<int[]> changes() {
        java.util.List<int[]> l = new java.util.ArrayList<int[]>();
        int[] s = stripes;
        stripes = null;
        if (s == null || textureWidth != width || textureHeight != height) { l.add(new int[] {0, 0, width, height}); return l; }
        int[] last = null;
        for (int k = 0; k < s.length / 2; k++) {
            if (s[k * 2 + 1] < s[k * 2]) { last = null; continue; }
            int x = s[k * 2], w = s[k * 2 + 1] - x + 1, y = k * STRIPE, h = Math.min(STRIPE, height - y);
            if (last != null) { // join neighbours unless that would send much more than needed
                int nx = Math.min(last[0], x), nw = Math.max(last[0] + last[2], x + w) - nx;
                if (nw * (last[3] + h) <= (last[2] * last[3] + w * h) * 1.3f + 4096) { last[0] = nx; last[2] = nw; last[3] += h; continue; }
            }
            l.add(last = new int[] {x, y, w, h});
        }
        return l;
    }

    /** Any texture of the right size and format, given as pixels. */
    PixelImage(int[] p, int w, int h) { pixels = p; width = w; height = h; }

    public void set(BufferedImage i) {
        stripes = null;
        width = i.getWidth();
        height = i.getHeight();
        pixels = ((DataBufferInt) i.getRaster().getDataBuffer()).getData();
        version++;
    }

    /** Queues the texture for deletion on the render thread. */
    public void dispose() { DISPOSED.add(this); }

    /** Adapters call this on the render thread and free each returned image's {@link #handle}. */
    public static PixelImage pollDisposed() { return DISPOSED.poll(); }
}
