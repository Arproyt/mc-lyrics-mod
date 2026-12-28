package dev.voxle.core.sky;

import dev.voxle.core.Voxle;
import dev.voxle.core.ui.Canvas;
import dev.voxle.core.ui.PixelImage;
import dev.voxle.core.util.Log;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Random;

/**
 * Custom skies: nebulas, sunsets and auroras generated from noise, so there are no image files and no seams.
 * A sky is painted once in the background and then costs six textured squares per frame.
 */
public final class SkyDome {
    /** zenith, middle, horizon; two cloud colours; cloud amount, streak (1 = round clouds), stars. */
    public enum Sky {
        GALAXY("Galaxy", 0x0a0420, 0x1d0a45, 0x32135e, 0xb04be8, 0x5a37d6, 1.15f, 1f, 1f),
        CRIMSON("Crimson nebula", 0x0c0209, 0x2c0514, 0x4a0a1c, 0xc4223f, 0xe07a2c, 1f, 1.6f, 0.9f),
        SUNSET("Burning sunset", 0xd9691e, 0xf08f35, 0xffd08a, 0xffbe6e, 0xb4481c, 0.85f, 3.2f, 0f),
        LAVENDER("Lavender dusk", 0x2a1c5c, 0x6d4aa8, 0xe7a3cf, 0xc79bff, 0xff9ec4, 0.8f, 2.6f, 0.35f),
        AURORA("Aurora", 0x020a16, 0x06202c, 0x0c3a3c, 0x2ff0a2, 0x4a7dff, 1f, 0.35f, 0.9f),
        COTTON("Cotton candy", 0x63a8f2, 0xa8c6ff, 0xffd3ea, 0xffb3dc, 0xffffff, 0.9f, 2f, 0f),
        OCEAN("Deep ocean", 0x010b1d, 0x04264a, 0x0a5573, 0x1fa9d6, 0x1b57c9, 0.9f, 1.8f, 0.7f),
        EMERALD("Emerald", 0x02120d, 0x063524, 0x0f5a3c, 0x29cf86, 0xa7e34d, 0.85f, 1.3f, 0.8f),
        ROSE("Rose night", 0x12041a, 0x3a0d3d, 0x7a1f5c, 0xff5fa8, 0xa03df0, 1f, 1.5f, 0.9f),
        MIDNIGHT("Midnight", 0x02030b, 0x070c22, 0x101b3c, 0x2b3f86, 0x4a3a8f, 0.6f, 1.4f, 1.6f),
        EMBER("Ember", 0x0b0403, 0x2a0c04, 0x6a2208, 0xff7a1f, 0xd7301a, 1f, 2.2f, 0.5f),
        STORM("Storm", 0x14181f, 0x2a313c, 0x55606d, 0x8a97a8, 0x1a1f28, 1f, 2.4f, 0f),
        DAWN("First light", 0x23336f, 0x8d6fae, 0xffc79a, 0xffa9a0, 0x6a5cb0, 0.8f, 3.4f, 0.15f),
        BLOSSOM("Cherry sky", 0xf08fb8, 0xffc4d8, 0xfff0e8, 0xffffff, 0xf26fa5, 0.8f, 2.2f, 0f),
        TOXIC("Toxic", 0x0a1204, 0x1f3508, 0x54700f, 0xb6ff2e, 0x3fae5a, 1f, 1.5f, 0.5f),
        VAPOR("Vaporwave", 0x1b1464, 0x7a2fa8, 0xff8bc8, 0x35e0ff, 0xff5fb4, 0.8f, 3f, 0.4f),
        GOLDEN("Golden hour", 0x5f86c4, 0xe9b77a, 0xffe3a6, 0xfff2cf, 0xe58a4a, 0.9f, 3.6f, 0f),
        ARCTIC("Arctic", 0x5fa8d8, 0xb9e3f2, 0xf2fcff, 0xffffff, 0x8accea, 0.8f, 2.6f, 0f),
        BLOOD("Blood moon", 0x050102, 0x1a0204, 0x5a0a0a, 0x8f1414, 0x2a0508, 0.8f, 1.9f, 1.1f),
        INK("Black ink", 0x000000, 0x05060a, 0x0e1118, 0x20263a, 0x0a0c14, 0.5f, 1.4f, 1.8f),
        PEACH("Peach fizz", 0xff9a76, 0xffc19a, 0xffecc8, 0xfff4e0, 0xff7a8a, 0.8f, 2.4f, 0f),
        TWILIGHT("Twilight", 0x0d1b4c, 0x2f4a9a, 0x9fb2e8, 0x7fa0ff, 0xc79bff, 0.7f, 3f, 0.7f),
        JADE("Jade storm", 0x0b1f22, 0x1d4a48, 0x6fb59a, 0xa7f0cf, 0x13363a, 1f, 2.8f, 0.2f),
        NEBULA("Rainbow nebula", 0x07041a, 0x1b1145, 0x203a6a, 0xff5fae, 0x32d6ff, 1.2f, 1f, 1.2f);

        public final String label;
        final int[] base;
        final int a, b;
        final float amount, streak, stars;
        Sky(String label, int top, int mid, int low, int a, int b, float amount, float streak, float stars) { this.label = label; this.base = new int[] {top, mid, low}; this.a = a; this.b = b; this.amount = amount; this.streak = streak; this.stars = stars; }

        public static Sky of(String name) { for (Sky s : values()) if (s.name().equals(name)) return s; return null; }

        /** 0 for a night sky to 1 for a bright one, so words know how much contrast they need. */
        public float brightness() { int m = base[1]; return Math.max(0, Math.min(1, (((m >> 16 & 255) * 0.3f + (m >> 8 & 255) * 0.59f + (m & 255) * 0.11f) / 255 - 0.28f) * 2.6f)); }

        /** Small flat preview, looking at the horizon. */
        public BufferedImage preview(int w, int h) {
            BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Noise n = new Noise(ordinal() * 77L + 5);
            float[] c = new float[3];
            Random r = new Random(ordinal());
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                double az = (x / (double) w - 0.5) * 1.7, el = (1 - y / (double) h) * 1.0 + 0.02;
                colour(n, Math.sin(az) * Math.cos(el), Math.sin(el), Math.cos(az) * Math.cos(el), c);
                if (stars > 0 && r.nextInt(260) == 0) for (int k = 0; k < 3; k++) c[k] += 0.5f * r.nextFloat() * stars;
                i.setRGB(x, y, pack(c, 0));
            }
            return i;
        }

        void colour(Noise n, double x, double y, double z, float[] out) {
            double up = Math.max(0, y);
            float t = (float) Math.pow(up, 0.62);
            for (int k = 0; k < 3; k++) {
                int sh = 16 - 8 * k;
                float top = (base[0] >> sh & 255) / 255f, mid = (base[1] >> sh & 255) / 255f, low = (base[2] >> sh & 255) / 255f;
                out[k] = t < 0.45f ? low + (mid - low) * smooth(t / 0.45f) : mid + (top - mid) * smooth((t - 0.45f) / 0.55f);
            }
            // Clouds live on a flattened sphere: larger streak values stretch them along the horizon.
            double sy = y * streak, f = 2.1;
            double wx = n.fbm(x * 1.7 + 11, sy * 1.7, z * 1.7, 3), wy = n.fbm(x * 1.7, sy * 1.7 + 23, z * 1.7, 3);
            float c1 = band((float) n.fbm(x * f + wx * 1.6, sy * f + wy * 1.6, z * f + wx, 5), 0.02f, 0.62f);
            float c2 = band((float) n.fbm(x * f * 1.3 - wy * 1.4 + 40, sy * f * 1.3 + wx, z * f * 1.3 + 17, 4), 0.08f, 0.7f);
            float fade = (float) Math.min(1, 0.35 + up * 1.8) * amount;
            for (int k = 0; k < 3; k++) {
                int sh = 16 - 8 * k;
                float ca = (a >> sh & 255) / 255f, cb = (b >> sh & 255) / 255f;
                float m1 = Math.min(1, c1 * 0.85f * fade), m2 = Math.min(1, c2 * 0.6f * fade);
                out[k] += (cb - out[k]) * m2;
                out[k] += (ca - out[k]) * m1;
                if (stars > 0) out[k] += ca * c1 * c1 * 0.22f * fade; // bright cores
            }
            if (y < 0) { float d = (float) Math.max(0.35, 1 + y * 1.4); for (int k = 0; k < 3; k++) out[k] *= d; }
        }
    }

    private static final int SIZE = 1024;
    private static final float HALF = 10; // close, because the far plane is close at the shortest render distance; drawn without a depth test
    /** Right, up and forward of each face. */
    private static final float[][] FACES = {
        {1, 0, 0, 0, 1, 0, 0, 0, 1}, {-1, 0, 0, 0, 1, 0, 0, 0, -1}, {0, 0, -1, 0, 1, 0, 1, 0, 0},
        {0, 0, 1, 0, 1, 0, -1, 0, 0}, {1, 0, 0, 0, 0, -1, 0, 1, 0}, {1, 0, 0, 0, 0, 1, 0, -1, 0}};

    private final Voxle app;
    private volatile Sky painted, painting;
    private volatile PixelImage[] faces;
    private volatile boolean closed;
    private int warm;
    private Object warmed;
    private float visible;
    private double spin;
    private long lastNanos;
    private final float[] corners = new float[12];

    public SkyDome(Voxle app) { this.app = app; }

    /**
     * Draws the chosen sky around the camera, before the terrain. {@code hasSky} is false in the Nether and
     * the End. Returns how much of Minecraft's own sky it covers, 0 to 1.
     */
    public float draw(Canvas canvas, boolean hasSky) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        Sky want = Sky.of(app.settings.customSky);
        if (want != null && want != painted) paint(want);
        boolean show = want != null && want == painted && hasSky && app.mode() != dev.voxle.core.model.DisplayMode.HIDDEN && app.mode() != dev.voxle.core.model.DisplayMode.BEDWARS;
        if (show && warmed != faces) { // upload one face per frame, so a new sky never causes a stutter
            warmed = faces;
            warm = 0;
        }
        if (show && warm < 6) {
            canvas.quad(faces[warm++], corners, 0, 0, 0, 0, 0, 0);
            visible = 0;
            show = false;
        }
        visible = Math.max(0, Math.min(1, visible + (show ? dt : -dt) / 0.8f));
        PixelImage[] f = faces;
        if (visible <= 0 || f == null) return 0;
        spin = (spin + dt * 0.12 * app.settings.skySpin) % 360;
        double c = Math.cos(Math.toRadians(spin)), s = Math.sin(Math.toRadians(spin));
        int tint = Math.round(visible * 255) * 0x01010101;
        for (int i = 0; i < 6; i++) {
            float[] m = FACES[i];
            for (int k = 0; k < 4; k++) {
                float u = k < 2 ? -1 : 1, v = k == 0 || k == 3 ? 1 : -1;
                double x = (m[0] * u + m[3] * v + m[6]) * HALF, y = (m[1] * u + m[4] * v + m[7]) * HALF, z = (m[2] * u + m[5] * v + m[8]) * HALF;
                corners[k * 3] = (float) (x * c - z * s);
                corners[k * 3 + 1] = (float) y;
                corners[k * 3 + 2] = (float) (x * s + z * c);
            }
            float e = 0.5f / SIZE; // stay inside the edge texels, or thin seams appear
            canvas.quad(f[i], corners, e, e, 1 - e, 1 - e, tint, tint);
        }
        return visible;
    }

    /** Blends the horizon into a fog colour (red, green, blue), so distant land fades into the sky behind it. */
    public boolean tintFog(float[] rgb) {
        Sky s = painted;
        if (visible <= 0 || s == null) return false;
        for (int k = 0; k < 3; k++) rgb[k] += ((s.base[2] >> 16 - 8 * k & 255) / 255f - rgb[k]) * visible;
        return true;
    }

    private synchronized void paint(final Sky sky) {
        if (painting != null || closed) return;
        painting = sky;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    PixelImage[] made = render(sky, SIZE);
                    PixelImage[] old = faces;
                    if (closed) return;
                    faces = made;
                    painted = sky;
                    if (old != null) for (PixelImage i : old) i.dispose();
                } catch (RuntimeException e) { Log.warn("The sky could not be painted", e); }
                finally { painting = null; }
            }
        }, "Voxle Sky Painter");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    static PixelImage[] render(Sky sky, int size) {
        Noise n = new Noise(sky.ordinal() * 77L + 5);
        Random r = new Random(sky.ordinal() * 31L + 9);
        double[][] stars = new double[Math.round(sky.stars * 2600)][];
        for (int i = 0; i < stars.length; i++) {
            double z = r.nextDouble(), a = r.nextDouble() * Math.PI * 2, h = Math.sqrt(1 - z * z);
            stars[i] = new double[] {h * Math.cos(a), z, h * Math.sin(a), Math.pow(r.nextFloat(), 5) * 1.5 + 0.16, r.nextFloat()};
        }
        PixelImage[] out = new PixelImage[6];
        Random dither = new Random(1);
        float[] px = new float[size * size * 3]; // one face at a time, to stay light on Minecraft's memory
        float[] c = new float[3];
        // Clouds are soft: sample every fourth pixel and interpolate, then add sharp stars on top.
        int step = 4, g = size / step + 2;
        for (int f = 0; f < 6; f++) {
            float[] m = FACES[f];
            float[] grid = new float[g * g * 3];
            for (int y = 0; y < g; y++) for (int x = 0; x < g; x++) {
                double u = (x * step + 0.5) / size * 2 - 1, v = 1 - (y * step + 0.5) / size * 2;
                double dx = m[0] * u + m[3] * v + m[6], dy = m[1] * u + m[4] * v + m[7], dz = m[2] * u + m[5] * v + m[8], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
                sky.colour(n, dx / l, dy / l, dz / l, c);
                System.arraycopy(c, 0, grid, (y * g + x) * 3, 3);
            }
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                int gx = x / step, gy = y / step;
                float tx = x % step / (float) step, ty = y % step / (float) step;
                for (int k = 0; k < 3; k++) {
                    float a = grid[(gy * g + gx) * 3 + k], b = grid[(gy * g + gx + 1) * 3 + k], d = grid[((gy + 1) * g + gx) * 3 + k], e = grid[((gy + 1) * g + gx + 1) * 3 + k];
                    px[(y * size + x) * 3 + k] = a + (b - a) * tx + (d + (e - d) * tx - a - (b - a) * tx) * ty;
                }
            }
            for (double[] t : stars) star(px, size, m, t[0], t[1], t[2], (float) t[3], (float) t[4]);
            BufferedImage im = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE);
            int[] d = ((DataBufferInt) im.getRaster().getDataBuffer()).getData();
            for (int i = 0; i < d.length; i++) {
                System.arraycopy(px, i * 3, c, 0, 3);
                d[i] = 0xff000000 | pack(c, (dither.nextInt(256) - 128) / 256f); // dithering hides colour bands in dark skies
            }
            out[f] = new PixelImage(im);
        }
        return out;
    }

    private static void star(float[] px, int size, float[] m, double x, double y, double z, float power, float hue) {
        double w = x * m[6] + y * m[7] + z * m[8];
        if (w <= 0.3) return;
        double u = (x * m[0] + y * m[1] + z * m[2]) / w, v = (x * m[3] + y * m[4] + z * m[5]) / w;
        double cx = (u + 1) / 2 * size - 0.5, cy = (1 - v) / 2 * size - 0.5;
        int r = power > 0.9f ? 5 : 2;
        if (cx < -r || cy < -r || cx > size + r || cy > size + r) return;
        for (int py = (int) cy - r; py <= cy + r + 1; py++) for (int qx = (int) cx - r; qx <= cx + r + 1; qx++) {
            if (qx < 0 || py < 0 || qx >= size || py >= size) continue;
            double d = Math.hypot(qx - cx, py - cy);
            float s = power * (float) (Math.exp(-d * d * 1.6) + (power > 0.9f ? 0.14 * Math.exp(-d * 0.8) : 0));
            int i = (py * size + qx) * 3;
            px[i] += s * (0.8f + 0.2f * hue);
            px[i + 1] += s * 0.88f;
            px[i + 2] += s * (1.1f - 0.2f * hue);
        }
    }

    static int pack(float[] c, float dither) {
        int r = 0;
        for (int k = 0; k < 3; k++) r = r << 8 | Math.max(0, Math.min(255, Math.round(c[k] * 255 + dither)));
        return r;
    }

    static float smooth(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
    static float band(float v, float lo, float hi) { return smooth((v - lo) / (hi - lo)); }

    /** Gradient noise in three dimensions. */
    static final class Noise {
        private final int[] p = new int[512];
        Noise(long seed) {
            Random r = new Random(seed);
            for (int i = 0; i < 256; i++) p[i] = i;
            for (int i = 255; i > 0; i--) { int j = r.nextInt(i + 1), t = p[i]; p[i] = p[j]; p[j] = t; }
            System.arraycopy(p, 0, p, 256, 256);
        }
        private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
        private static double lerp(double t, double a, double b) { return a + t * (b - a); }
        private static double grad(int h, double x, double y, double z) { h &= 15; double u = h < 8 ? x : y, v = h < 4 ? y : h == 12 || h == 14 ? x : z; return ((h & 1) == 0 ? u : -u) + ((h & 2) == 0 ? v : -v); }
        double at(double x, double y, double z) {
            int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
            x -= xi; y -= yi; z -= zi;
            xi &= 255; yi &= 255; zi &= 255;
            double u = fade(x), v = fade(y), w = fade(z);
            int a = p[xi] + yi, aa = p[a & 255] + zi, ab = p[(a + 1) & 255] + zi, b = p[xi + 1] + yi, ba = p[b & 255] + zi, bb = p[(b + 1) & 255] + zi;
            return lerp(w, lerp(v, lerp(u, grad(p[aa & 511], x, y, z), grad(p[ba & 511], x - 1, y, z)), lerp(u, grad(p[ab & 511], x, y - 1, z), grad(p[bb & 511], x - 1, y - 1, z))),
                lerp(v, lerp(u, grad(p[(aa + 1) & 511], x, y, z - 1), grad(p[(ba + 1) & 511], x - 1, y, z - 1)), lerp(u, grad(p[(ab + 1) & 511], x, y - 1, z - 1), grad(p[(bb + 1) & 511], x - 1, y - 1, z - 1))));
        }
        double fbm(double x, double y, double z, int octaves) {
            double s = 0, a = 0.6;
            for (int i = 0; i < octaves; i++) { s += a * at(x, y, z); x = x * 2.03 + 7.1; y = y * 2.03 + 3.3; z = z * 2.03 + 5.7; a *= 0.5; }
            return s;
        }
    }

    public void close() { closed = true; }
}
