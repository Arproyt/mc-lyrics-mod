package dev.voxle.core.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;

/**
 * The soft light under the pointer. It flows from one button to the next like a drop of jelly and is drawn by the render
 * thread, so it moves at the game's own frame rate however long the page itself takes to paint.
 */
final class Glide {
    /** Where the pointer can do something, as published with every painted page. */
    static final class Zones {
        static final int SIZE = 6, HOT = 1, SCROLLS = 2, UNDER = 4;
        float[] z = new float[SIZE * 128];
        int n;
        void add(float x, float y, float w, float h, float r, int kind) {
            if (n * SIZE == z.length) z = java.util.Arrays.copyOf(z, z.length * 2);
            int o = n++ * SIZE;
            z[o] = x; z[o + 1] = y; z[o + 2] = w; z[o + 3] = h; z[o + 4] = r; z[o + 5] = kind;
        }

        /** Set once the page is finished: the scrolling part, if there is one, and what covers the page. */
        ScrollLayer.Shot shot;
        java.awt.geom.Rectangle2D.Float covered;

        private boolean in(int o, float px, float py) {
            int kind = (int) z[o + 5];
            if ((kind & UNDER) != 0 && covered != null && covered.contains(px, py)) return false;
            if ((kind & SCROLLS) != 0) {
                if (shot == null || px < shot.x || py < shot.y || px >= shot.x + shot.w || py >= shot.y + shot.h) return false;
                py += shot.scroller.pos * shot.scale - shot.y;
                px -= shot.x;
            }
            return px >= z[o] && py >= z[o + 1] && px < z[o] + z[o + 2] && py < z[o + 1] + z[o + 3];
        }

        /** Everything the pointer is in, as x, y, width, height and whether it scrolls. */
        java.util.List<float[]> list(float px, float py) {
            java.util.List<float[]> l = new java.util.ArrayList<float[]>();
            for (int i = 0; i < n; i++) if (in(i * SIZE, px, py)) l.add(rect(i));
            return l;
        }
        float[] rect(int i) { int o = i * SIZE; return new float[] {z[o], z[o + 1], z[o + 2], z[o + 3], (int) z[o + 5] & SCROLLS}; }

        /** Changes exactly when the pointer enters or leaves something. */
        long signature(float px, float py) {
            long s = 17;
            for (int i = 0; i < n; i++) if (in(i * SIZE, px, py)) s = s * 1099511628211L + i + 1;
            return s;
        }

        /** The smallest clickable thing under the pointer as x, y, width, height, radius; or null. */
        float[] under(float px, float py, float most) {
            int best = -1;
            float area = most;
            for (int i = 0; i < n; i++) { int o = i * SIZE; if (((int) z[o + 5] & HOT) != 0 && z[o + 2] * z[o + 3] < area && in(o, px, py)) { area = z[o + 2] * z[o + 3]; best = o; } }
            if (best < 0) return null;
            float x = z[best], y = z[best + 1], w = z[best + 2], h = z[best + 3];
            if (((int) z[best + 5] & SCROLLS) != 0) {
                x += shot.x; y += shot.y - shot.scroller.pos * shot.scale;
                float top = Math.max(y, shot.y), end = Math.min(y + h, shot.y + shot.h);
                y = top; h = end - top;
            }
            return h < 4 ? null : new float[] {x, y, w, h, z[best + 4]};
        }
    }

    private final float[] at = new float[5], speed = new float[5];
    private float seen, tapX, tapY;
    private long tap;
    private static PixelImage dot;

    void tap(float x, float y) { tapX = x; tapY = y; tap = System.nanoTime(); }

    void draw(Canvas c, Zones zones, float px, float py, float k, float most, float dt, boolean light, boolean bubbly, float unit) {
        if (dot == null) {
            BufferedImage b = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = b.createGraphics();
            Images.quality(g);
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Float(0, 0, 128, 128));
            g.dispose();
            dot = new PixelImage(b);
        }
        float[] to = zones == null ? null : zones.under(px / k, py / k, most);
        if (to != null) {
            float[] goal = {to[0] * k, to[1] * k, (to[0] + to[2]) * k, (to[1] + to[3]) * k, to[4] * k};
            if (seen < 0.02f) { System.arraycopy(goal, 0, at, 0, 5); float cx = (goal[0] + goal[2]) / 2, cy = (goal[1] + goal[3]) / 2; for (int i = 0; i < 4; i++) { at[i] = (at[i] - (i % 2 == 0 ? cx : cy)) * 0.86f + (i % 2 == 0 ? cx : cy); speed[i] = 0; } }
            for (float left = Math.min(dt, 0.05f); left > 0; left -= 0.004f) {
                float d = Math.min(left, 0.004f);
                for (int i = 0; i < 5; i++) { // each edge on its own spring: the one in front hurries, the one behind follows
                    boolean front = i < 4 && (goal[i] > at[i]) == (i >= 2);
                    float w = front ? 34 : 23;
                    speed[i] += ((goal[i] - at[i]) * w * w - speed[i] * 2 * 0.74f * w) * d;
                    at[i] += speed[i] * d;
                }
            }
        }
        seen += ((to == null ? 0 : 1) - seen) * (1 - (float) Math.exp(-dt * (to == null ? 14 : 20)));
        if (seen > 0.02f && at[2] > at[0] && at[3] > at[1]) {
            int a = Math.round(255 * (light ? 0.075f : 0.12f) * seen);
            blob(c, at[0], at[1], at[2] - at[0], at[3] - at[1], Math.max(0, at[4]), light ? a << 24 : a * 0x01010101);
        }
        float age = (System.nanoTime() - tap) / 4.2e8f;
        if (tap != 0 && age < 1) {
            float r = unit * (6 + 26 * (1 - (1 - age) * (1 - age))), v = (1 - age) * (1 - age);
            int a = Math.round(255 * 0.26f * v), tint = light ? a << 24 : a * 0x01010101;
            round(c, tapX, tapY, r, tint);
            if (bubbly) for (int i = 0; i < 6; i++) { double q = i * 1.047 + 0.4; float s = r * (1.05f + 0.25f * (i % 2)); round(c, tapX + (float) Math.cos(q) * s, tapY + (float) Math.sin(q) * s, unit * (3.6f - 2.4f * age) * (i % 2 == 0 ? 1 : 0.7f), tint); }
        }
    }

    private static void round(Canvas c, float x, float y, float r, int tint) { ScrollLayer.rect(c, dot, x - r, y - r, 2 * r, 2 * r, 0, 1, tint); }

    /** A rounded box from one round picture: its quarters in the corners, stretched in between. */
    private static void blob(Canvas c, float x, float y, float w, float h, float r, int tint) {
        r = Math.min(r, Math.min(w, h) / 2);
        boolean thin = h - 2 * r < 1.5f, narrow = w - 2 * r < 1.5f;
        if (thin || narrow) { // a pill or a circle: two caps and a middle, so no seam runs through it
            if (thin && narrow) { ScrollLayer.rect(c, dot, x, y, w, h, 0, 1, tint); return; }
            for (int i = 0; i < 3; i++) {
                float a = i == 0 ? 0 : i == 1 ? r : (thin ? w : h) - r, b = i == 0 ? r : i == 1 ? (thin ? w : h) - r : thin ? w : h, u0 = i == 0 ? 0 : 0.5f, u1 = i == 2 ? 1 : 0.5f;
                if (thin) c.quad(dot, new float[] {x + a, y, 0, x + a, y + h, 0, x + b, y + h, 0, x + b, y, 0}, u0, 0, u1, 1, tint, tint);
                else c.quad(dot, new float[] {x, y + a, 0, x, y + b, 0, x + w, y + b, 0, x + w, y + a, 0}, 0, u0, 1, u1, tint, tint);
            }
            return;
        }
        float[] xs = {x, x + r, x + w - r, x + w}, ys = {y, y + r, y + h - r, y + h}, uv = {0, 0.5f, 0.5f, 1};
        for (int j = 0; j < 3; j++) for (int i = 0; i < 3; i++) {
            if (xs[i + 1] - xs[i] <= 0 || ys[j + 1] - ys[j] <= 0) continue;
            c.quad(dot, new float[] {xs[i], ys[j], 0, xs[i], ys[j + 1], 0, xs[i + 1], ys[j + 1], 0, xs[i + 1], ys[j], 0}, uv[i], uv[j], uv[i + 1], uv[j + 1], tint, tint);
        }
    }
}
