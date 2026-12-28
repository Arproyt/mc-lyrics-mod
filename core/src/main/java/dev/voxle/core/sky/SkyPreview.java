package dev.voxle.core.sky;

import dev.voxle.core.Voxle;
import dev.voxle.core.ui.Canvas;
import dev.voxle.core.ui.PixelImage;

/** Shows Sky Lyrics inside a rectangle of the player: the real thing, seen by a camera looking a little upwards. */
public final class SkyPreview {
    private final SkyLyrics words;
    private final SkyLyrics.View view = new SkyLyrics.View();
    private final Projector lens = new Projector();

    private final Voxle app;

    public SkyPreview(Voxle app) {
        this.app = app;
        words = new SkyLyrics(app);
        words.setDemo();
        view.y = 70;
        view.pitch = -17;
        view.night = true;
        view.horizontalFov = 96;
    }

    /** Coordinates are framebuffer pixels. {@code day} is 1 for a bright sky. */
    public void draw(Canvas c, float x, float y, float w, float h, float dt, float day) {
        view.daylight = day;
        view.horizontalFov = (float) Math.min(125, Math.toDegrees(2 * Math.atan(w / h * Math.tan(Math.toRadians(23)))));
        dev.voxle.core.Settings s = app.settings;
        int k = s.skyLayout.ordinal();
        float aim = k == 2 ? 9 + (s.skyHeight - 27) * 0.6f : k == 1 ? 13 : s.skyLayout == dev.voxle.core.Settings.SkyLayout.HORIZON ? 9 : s.skyHeight; // look where this arrangement puts its words
        if (s.skyMotion == dev.voxle.core.Settings.SkyMotion.FOLLOW && k != 2) aim *= k == 1 ? 1 : 1.95f;
        view.pitch = -Math.min(52, aim);
        lens.set(c, x, y, w, h, view);
        words.draw(lens, view, dt);
    }

    /** Turns quads around a camera into flat ones, cut off at the rectangle's edges. */
    static final class Projector implements Canvas {
        private Canvas to;
        private float x, y, w, h;
        private double sin, cos, focal;

        void set(Canvas to, float x, float y, float w, float h, SkyLyrics.View v) {
            this.to = to; this.x = x; this.y = y; this.w = w; this.h = h;
            sin = Math.sin(Math.toRadians(-v.pitch));
            cos = Math.cos(Math.toRadians(-v.pitch));
            focal = w / 2 / Math.tan(Math.toRadians(v.horizontalFov / 2));
        }

        @Override public void quad(PixelImage im, float[] c, float u0, float v0, float u1, float v1, int left, int right) {
            int nx = 10, ny = 5;
            float[] px = new float[(nx + 1) * (ny + 1)], py = new float[px.length];
            for (int j = 0; j <= ny; j++) for (int i = 0; i <= nx; i++) {
                double s = i / (double) nx, t = j / (double) ny, a = (1 - s) * (1 - t), b = (1 - s) * t, d = s * t, e = s * (1 - t);
                double wx = c[0] * a + c[3] * b + c[6] * d + c[9] * e, wy = c[1] * a + c[4] * b + c[7] * d + c[10] * e, wz = c[2] * a + c[5] * b + c[8] * d + c[11] * e;
                double z = wz * cos + wy * sin, up = wy * cos - wz * sin;
                if (z < 0.2) return;
                px[j * (nx + 1) + i] = (float) (x + w / 2 - wx / z * focal); // looking along +z, +x is to the left
                py[j * (nx + 1) + i] = (float) (y + h / 2 - up / z * focal);
            }
            float[] q = new float[12];
            for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
                int k = j * (nx + 1) + i, l = k + nx + 1;
                float x0 = px[k], x1 = px[l], x2 = px[l + 1], x3 = px[k + 1], y0 = py[k], y1 = py[l], y2 = py[l + 1], y3 = py[k + 1];
                float lo = Math.min(Math.min(x0, x1), Math.min(x2, x3)), hi = Math.max(Math.max(x0, x1), Math.max(x2, x3)), to2 = Math.min(Math.min(y0, y1), Math.min(y2, y3)), bo = Math.max(Math.max(y0, y1), Math.max(y2, y3));
                if (hi <= x || lo >= x + w || bo <= y || to2 >= y + h) continue;
                if (lo < x || hi > x + w || to2 < y || bo > y + h) { x0 = cx(x0); x1 = cx(x1); x2 = cx(x2); x3 = cx(x3); y0 = cy(y0); y1 = cy(y1); y2 = cy(y2); y3 = cy(y3); }
                q[0] = x0; q[1] = y0; q[3] = x1; q[4] = y1; q[6] = x2; q[7] = y2; q[9] = x3; q[10] = y3;
                float s0 = i / (float) nx, s1 = (i + 1) / (float) nx, t0 = j / (float) ny, t1 = (j + 1) / (float) ny;
                to.quad(im, q, u0 + (u1 - u0) * s0, v0 + (v1 - v0) * t0, u0 + (u1 - u0) * s1, v0 + (v1 - v0) * t1, mix(left, right, s0), mix(left, right, s1));
            }
        }

        private float cx(float v) { return Math.max(x, Math.min(x + w, v)); }
        private float cy(float v) { return Math.max(y, Math.min(y + h, v)); }
        private static int mix(int a, int b, float t) { int r = 0; for (int s = 0; s < 32; s += 8) { int p = a >>> s & 255, q = b >>> s & 255; r |= Math.round(p + (q - p) * t) << s; } return r; }
    }

    public void close() { words.close(); }
}
