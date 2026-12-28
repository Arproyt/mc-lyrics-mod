package dev.voxle.core.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** A software graphics card for previews and tests: textured, tinted quads with the same blending as the game. It keeps its own copy of every texture, updated only by the areas each image reports as changed. */
public final class SoftCanvas implements Canvas {
    public final BufferedImage out;
    private final java.util.Map<PixelImage, BufferedImage> textures = new java.util.WeakHashMap<PixelImage, BufferedImage>();
    /** Pixels sent to the graphics card, and squares drawn, since the last reset. */
    public long uploaded;
    public int quads;

    public SoftCanvas(int w, int h) { out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); }

    private BufferedImage texture(PixelImage i) {
        BufferedImage t = textures.get(i);
        if (t != null && i.uploadedVersion == i.version) return t;
        boolean same = t != null && t.getWidth() == i.width && t.getHeight() == i.height;
        if (!same) textures.put(i, t = new BufferedImage(i.width, i.height, BufferedImage.TYPE_INT_ARGB_PRE));
        if (!same) { i.textureWidth = 0; }
        int[] d = ((DataBufferInt) t.getRaster().getDataBuffer()).getData();
        for (int[] r : i.changes()) { uploaded += r[2] * (long) r[3]; for (int y = r[1]; y < r[1] + r[3]; y++) System.arraycopy(i.pixels, y * i.width + r[0], d, y * i.width + r[0], r[2]); }
        i.textureWidth = i.width; i.textureHeight = i.height;
        i.uploadedVersion = i.version;
        if (i.handle == null) i.handle = 1;
        return t;
    }

    @Override public void quad(PixelImage im, float[] c, float u0, float v0, float u1, float v1, int l, int r) {
        BufferedImage t = texture(im);
        quads++;
        if (u0 == u1 && v0 == v1) return;
        boolean straight = c[0] == c[3] && c[6] == c[9] && c[1] == c[10] && c[4] == c[7] && l == r && u1 > u0 && c[6] > c[0] && c[4] > c[1];
        int a = l >>> 24;
        if (straight && (l & 255) == a && (l >> 8 & 255) == a && (l >> 16 & 255) == a) { // plain image: let Java2D do it
            Graphics2D g = out.createGraphics();
            double sx = (c[6] - c[0]) / ((u1 - u0) * im.width), sy = (c[4] - c[1]) / ((v1 - v0) * im.height);
            g.clip(new java.awt.geom.Rectangle2D.Float(c[0], c[1], c[6] - c[0], c[4] - c[1]));
            if (a < 255) g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, a / 255f));
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, Math.abs(sx - 1) < 0.01 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(t, new AffineTransform(sx, 0, 0, sy, c[0] - u0 * im.width * sx, c[1] - v0 * im.height * sy), null);
            g.dispose();
            return;
        }
        int[] tex = ((DataBufferInt) t.getRaster().getDataBuffer()).getData(), o = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        double ex = c[9] - c[0], ey = c[10] - c[1], fx = c[3] - c[0], fy = c[4] - c[1], det = ex * fy - ey * fx;
        if (Math.abs(det) < 1e-9) return;
        int x0 = (int) Math.floor(Math.min(Math.min(c[0], c[3]), Math.min(c[6], c[9]))), x1 = (int) Math.ceil(Math.max(Math.max(c[0], c[3]), Math.max(c[6], c[9]))), y0 = (int) Math.floor(Math.min(Math.min(c[1], c[4]), Math.min(c[7], c[10]))), y1 = (int) Math.ceil(Math.max(Math.max(c[1], c[4]), Math.max(c[7], c[10])));
        for (int y = Math.max(0, y0); y < Math.min(out.getHeight(), y1); y++) for (int x = Math.max(0, x0); x < Math.min(out.getWidth(), x1); x++) {
            double px = x + 0.5 - c[0], py = y + 0.5 - c[1], s = (px * fy - py * fx) / det, q = (ex * py - ey * px) / det;
            if (s < 0 || q < 0 || s >= 1 || q >= 1) continue;
            int tx = Math.max(0, Math.min(im.width - 1, (int) ((u0 + (u1 - u0) * s) * im.width))), ty = Math.max(0, Math.min(im.height - 1, (int) ((v0 + (v1 - v0) * q) * im.height)));
            int p = tex[ty * im.width + tx], d = o[y * out.getWidth() + x], n = 0;
            double alpha = (p >>> 24) / 255.0 * ((l >>> 24) + ((r >>> 24) - (l >>> 24)) * s) / 255;
            for (int k = 16; k >= 0; k -= 8) { double v = (p >> k & 255) / 255.0 * ((l >> k & 255) + ((r >> k & 255) - (l >> k & 255)) * s) + (d >> k & 255) * (1 - alpha); n = n << 8 | (int) Math.min(255, Math.round(v)); }
            o[y * out.getWidth() + x] = n;
        }
    }

    public void sky() { Graphics2D g = out.createGraphics(); g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x6fa5ff), 0, out.getHeight(), new Color(0x6c9c49))); g.fillRect(0, 0, out.getWidth(), out.getHeight()); g.dispose(); }
}
