package dev.voxle.core.sky;

import dev.voxle.core.ui.Canvas;
import dev.voxle.core.ui.PixelImage;
import java.awt.image.BufferedImage;

/** Software stand-in for Minecraft: a block landscape with a depth buffer, and a Canvas that respects it. */
public final class WorldPreview implements Canvas {
    public final int w, h;
    private final float[] r, g, b, depth;
    private final SkyLyrics.View v;
    private final double tan;
    private final double[] fwd, right, up;
    public boolean throughBlocks;
    /** Draws in colour behind the terrain, the way an adapter draws a custom sky. */
    public boolean skyOnly;

    public WorldPreview(int w, int h, SkyLyrics.View v, double fovV) {
        this.w = w; this.h = h; this.v = v;
        r = new float[w * h]; g = new float[w * h]; b = new float[w * h]; depth = new float[w * h];
        tan = Math.tan(Math.toRadians(fovV / 2));
        double y = Math.toRadians(v.yaw), p = Math.toRadians(v.pitch);
        fwd = new double[] {-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
        right = new double[] {-Math.cos(y), 0, -Math.sin(y)};
        up = new double[] {-Math.sin(y) * Math.sin(p), Math.cos(p), Math.cos(y) * Math.sin(p)};
        scene();
    }

    private double[] ray(int px, int py) {
        double sx = (px + 0.5 - w / 2.0) / (h / 2.0) * tan, sy = -(py + 0.5 - h / 2.0) / (h / 2.0) * tan;
        double[] d = new double[3];
        for (int i = 0; i < 3; i++) d[i] = fwd[i] + right[i] * sx + up[i] * sy;
        return d;
    }

    static int height(int x, int z) {
        double a = Math.sin(x * 0.045) * 5 + Math.cos(z * 0.06 + 1) * 5 + Math.sin((x + z) * 0.11) * 2.2 + Math.hypot(x, z) * 0.09;
        int base = (int) Math.floor(58 + a);
        if (Math.hypot(x, z) > 9 && Math.floorMod(x * 73 + z * 151, 97) < 1) return base + 6; // trees
        return base;
    }

    private void scene() {
        float day = v.daylight;
        for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
            double[] d = ray(px, py);
            double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            double el = d[1] / len;
            float t = (float) Math.max(0, Math.min(1, el * 1.5 + 0.1));
            float[] c = {mix(0.10f, 0.02f, t) * (1 - day) + mix(0.72f, 0.44f, t) * day, mix(0.12f, 0.025f, t) * (1 - day) + mix(0.84f, 0.66f, t) * day, mix(0.24f, 0.075f, t) * (1 - day) + mix(1f, 0.99f, t) * day};
            if (el > 0) {
                int sx = (int) Math.floor(Math.toDegrees(Math.atan2(d[0], d[2])) * 4), sy = (int) Math.floor(Math.toDegrees(Math.asin(el)) * 4);
                int hash = (sx * 374761393 + sy * 668265263); hash = (hash ^ hash >>> 13) * 1274126177;
                if ((hash >>> 16) % 260 == 0) for (int i = 0; i < 3; i++) c[i] += 0.55f * (1 - day);
            }
            int i = py * w + px;
            depth[i] = Float.MAX_VALUE;
            // voxel DDA
            int x = (int) Math.floor(v.x), y = (int) Math.floor(v.y), z = (int) Math.floor(v.z);
            int stx = d[0] > 0 ? 1 : -1, sty = d[1] > 0 ? 1 : -1, stz = d[2] > 0 ? 1 : -1;
            double tx = ((stx > 0 ? x + 1 : x) - v.x) / d[0], ty = ((sty > 0 ? y + 1 : y) - v.y) / d[1], tz = ((stz > 0 ? z + 1 : z) - v.z) / d[2];
            double at = 0;
            int face = 1;
            for (int n = 0; n < 260 && at < 130; n++) {
                int top = height(x, z);
                boolean tree = top > 0 && Math.floorMod(x * 73 + z * 151, 97) < 1 && Math.hypot(x, z) > 9;
                if (y <= top && y > 0) {
                    float shade = face == 1 ? 1 : face == 0 ? 0.72f : 0.55f;
                    float light = shade * (0.17f + 0.83f * day);
                    boolean grass = y == top;
                    float[] m = tree ? new float[] {0.24f, 0.42f, 0.18f} : grass ? new float[] {0.42f, 0.62f, 0.28f} : new float[] {0.45f, 0.33f, 0.23f};
                    float fog = (float) Math.min(1, Math.max(0, at - 50) / 80);
                    float speck = 0.92f + 0.08f * (Math.floorMod(x * 31 + y * 17 + z * 13, 5) / 4f);
                    for (int k = 0; k < 3; k++) c[k] = m[k] * light * speck * (1 - fog) + c[k] * fog;
                    c[2] += 0.03f * (1 - day);
                    depth[i] = (float) at;
                    break;
                }
                if (tx < ty && tx < tz) { at = tx; tx += Math.abs(1 / d[0]); x += stx; face = 0; }
                else if (ty < tz) { at = ty; ty += Math.abs(1 / d[1]); y += sty; face = 1; }
                else { at = tz; tz += Math.abs(1 / d[2]); z += stz; face = 2; }
            }
            r[i] = c[0]; g[i] = c[1]; b[i] = c[2];
        }
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    @Override public void quad(PixelImage im, float[] c, float u0, float v0, float u1, float v1, int left, int right2) {
        double[] o = {c[0], c[1], c[2]}, e1 = {c[9] - c[0], c[10] - c[1], c[11] - c[2]}, e2 = {c[3] - c[0], c[4] - c[1], c[5] - c[2]};
        double[] n = {e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0]};
        double on = o[0] * n[0] + o[1] * n[1] + o[2] * n[2], l1 = dot(e1, e1), l2 = dot(e2, e2);
        double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
        for (int k = 0; k < 4; k++) {
            double[] p = {c[k * 3], c[k * 3 + 1], c[k * 3 + 2]};
            double z = dot(p, fwd);
            if (z < 0.1) { minX = minY = 0; maxX = w; maxY = h; continue; }
            double sx = dot(p, right) / z / tan * h / 2 + w / 2.0, sy = h / 2.0 - dot(p, up) / z / tan * h / 2;
            minX = Math.min(minX, sx); maxX = Math.max(maxX, sx); minY = Math.min(minY, sy); maxY = Math.max(maxY, sy);
        }
        for (int py = Math.max(0, (int) minY); py <= Math.min(h - 1, (int) maxY); py++) for (int px = Math.max(0, (int) minX); px <= Math.min(w - 1, (int) maxX); px++) {
            double[] d = ray(px, py);
            double t = on / dot(d, n);
            if (t < 0.05 || !throughBlocks && t > depth[py * w + px]) continue;
            double[] p = {d[0] * t - o[0], d[1] * t - o[1], d[2] * t - o[2]};
            double a = dot(p, e1) / l1, q = dot(p, e2) / l2;
            if (a < 0 || a > 1 || q < 0 || q > 1) continue;
            if (skyOnly) {
                if (depth[py * w + px] < Float.MAX_VALUE) continue;
                int x = Math.min(im.width - 1, (int) ((u0 + (u1 - u0) * a) * im.width)), y = Math.min(im.height - 1, (int) ((v0 + (v1 - v0) * q) * im.height)), c0 = im.pixels[y * im.width + x], k = py * w + px;
                r[k] = (c0 >> 16 & 255) / 255f; g[k] = (c0 >> 8 & 255) / 255f; b[k] = (c0 & 255) / 255f;
                continue;
            }
            float tex = sample(im, (float) (u0 + (u1 - u0) * a), (float) (v0 + (v1 - v0) * q));
            if (tex <= 0) continue;
            int i = py * w + px;
            float s = (float) a;
            if (im.width == 64) { // small coloured pictures
                int c0 = im.pixels[Math.min(im.height - 1, (int) (q * im.height)) * im.width + Math.min(im.width - 1, (int) (a * im.width))];
                float al = (c0 >>> 24) / 255f * (left >>> 24) / 255f, m = (left >>> 24) / 255f;
                r[i] = r[i] * (1 - al) + (c0 >> 16 & 255) / 255f * m; g[i] = g[i] * (1 - al) + (c0 >> 8 & 255) / 255f * m; b[i] = b[i] * (1 - al) + (c0 & 255) / 255f * m;
                continue;
            }
            float cover = tex * mix(left >>> 24, right2 >>> 24, s) / 255f;
            r[i] = r[i] * (1 - cover) + tex * mix(left >> 16 & 255, right2 >> 16 & 255, s) / 255f;
            g[i] = g[i] * (1 - cover) + tex * mix(left >> 8 & 255, right2 >> 8 & 255, s) / 255f;
            b[i] = b[i] * (1 - cover) + tex * mix(left & 255, right2 & 255, s) / 255f;
        }
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static float sample(PixelImage im, float u, float v) {
        float x = u * im.width - 0.5f, y = v * im.height - 0.5f;
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        return mix(mix(px(im, x0, y0), px(im, x0 + 1, y0), fx), mix(px(im, x0, y0 + 1), px(im, x0 + 1, y0 + 1), fx), fy);
    }

    private static float px(PixelImage im, int x, int y) {
        x = Math.max(0, Math.min(im.width - 1, x)); y = Math.max(0, Math.min(im.height - 1, y));
        return (im.pixels[y * im.width + x] >>> 24) / 255f;
    }

    public BufferedImage image() {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < w * h; i++) o.setRGB(i % w, i / w, c8(r[i]) << 16 | c8(g[i]) << 8 | c8(b[i]));
        java.awt.Graphics2D q = o.createGraphics();
        q.setColor(java.awt.Color.WHITE);
        q.fillRect(w / 2 - 9, h / 2 - 1, 18, 2);
        q.fillRect(w / 2 - 1, h / 2 - 9, 2, 18);
        q.dispose();
        return o;
    }

    private static int c8(float v) { return Math.max(0, Math.min(255, Math.round(v * 255))); }
}
