package dev.voxle.core.ui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.stream.IntStream;

/** Clearing and copying whole pictures, shared between processor cores: at 1440p each touches fifteen megabytes. */
final class Fast {
    private Fast() {}

    static int[] pixels(BufferedImage i) { return ((DataBufferInt) i.getRaster().getDataBuffer()).getData(); }

    static void clear(int[] p, int n) {
        if (n < 400000) { Arrays.fill(p, 0, n, 0); return; }
        IntStream.range(0, 4).parallel().forEach(q -> Arrays.fill(p, (int) ((long) n * q / 4), (int) ((long) n * (q + 1) / 4), 0));
    }

    static void clear(BufferedImage i, java.awt.Rectangle r) { int[] p = pixels(i); int w = i.getWidth(); for (int y = r.y; y < r.y + r.height; y++) Arrays.fill(p, y * w + r.x, y * w + r.x + r.width, 0); }

    /** Puts part of one picture into another; {@code r} is in the second one's pixels. */
    static void copy(BufferedImage from, BufferedImage to, int x, int y, java.awt.Rectangle r) {
        java.awt.Rectangle q = r.intersection(new java.awt.Rectangle(x, y, from.getWidth(), from.getHeight())).intersection(new java.awt.Rectangle(0, 0, to.getWidth(), to.getHeight()));
        if (q.width <= 0 || q.height <= 0) return;
        int[] a = pixels(from), b = pixels(to);
        for (int k = q.y; k < q.y + q.height; k++) System.arraycopy(a, (k - y) * from.getWidth() + q.x - x, b, k * to.getWidth() + q.x, q.width);
    }

    /** Puts one picture into another without blending. */
    static void copy(BufferedImage from, BufferedImage to, int x, int y) {
        int[] a = pixels(from), b = pixels(to);
        int fw = from.getWidth(), tw = to.getWidth(), x0 = Math.max(0, -x), w = Math.min(fw, tw - x) - x0, y0 = Math.max(0, -y), h = Math.min(from.getHeight(), to.getHeight() - y);
        if (w <= 0) return;
        IntStream.range(0, 4).parallel().forEach(q -> { for (int r = y0 + (h - y0) * q / 4; r < y0 + (h - y0) * (q + 1) / 4; r++) System.arraycopy(a, r * fw + x0, b, (r + y) * tw + x + x0, w); });
    }
}
