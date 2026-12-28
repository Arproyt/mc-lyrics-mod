package dev.voxle.core.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Backdrops painted by code: no picture files, sharp at any size. */
public enum Scenes {
    SKYLINE("Skyline"), HILLS("Block hills"), RUINS("Old ruins"), CITY("City rain"), ORBIT("Orbit"), DEEPSEA("Sea floor"), LISTENING("Listening room"), GRID("Neon grid"),
    BUBBLES("Bubbles"), BLOSSOM("Blossom"), STRIPES("Seventies"), FANS("Gold fans"), ZINE("Copy shop"), TERMINAL("Terminal"), CANDY("Candy hills"), LAVA("Lava lamp"), BOBA("Bubble tea"), CLOUDS("Cloud nine"), POCKET("Pocket screen");

    public final String label;
    Scenes(String label) { this.label = label; }

    public static Scenes of(String name) { for (Scenes s : values()) if (s.name().equalsIgnoreCase(name)) return s; return null; }

    /** {@code hour} runs from 0 to 24 and only matters to skies that follow the clock. */
    public BufferedImage paint(int w, int h, double hour) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        Images.quality(g);
        Random r = new Random(ordinal() * 991L + 7);
        switch (this) {
            case SKYLINE: land(g, w, h, hour, Math.max(5, Math.round(h / 100f)), r, false); break;
            case HILLS: land(g, w, h, 10.5, Math.max(8, Math.round(h / 46f)), r, true); break;
            case RUINS: ruins(g, w, h, r); break;
            case CITY: city(g, w, h, r); break;
            case ORBIT: orbit(g, w, h, r); break;
            case DEEPSEA: sea(g, w, h, r); break;
            case LISTENING: room(g, w, h, r); break;
            case GRID: grid(g, w, h, r); break;
            case BUBBLES: bubbles(g, w, h, r); break;
            case BLOSSOM: blossom(g, w, h, r); break;
            case STRIPES: stripes(g, w, h); break;
            case FANS: fans(g, w, h); break;
            case ZINE: zine(g, w, h, r); break;
            case CANDY: candy(g, w, h, r); break;
            case LAVA: lava(g, w, h, r); break;
            case BOBA: boba(g, w, h, r); break;
            case CLOUDS: clouds(g, w, h, r); break;
            case POCKET: pocket(g, w, h, r); break;
            default: terminal(g, w, h, r);
        }
        g.dispose();
        return i;
    }

    static Color c(int rgb) { return new Color(rgb); }
    static Color c(int rgb, int a) { return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a); }
    static Color mix(int a, int b, float t) { return Theme.mix(new Color(a), new Color(b), t); }

    // ---- the block sky ----

    /** Sky top, sky bottom, far hills, near hills, light on edges; at these hours. */
    private static final double[] HOURS = {0, 5, 6.6, 9, 16.5, 18.6, 20, 24};
    private static final int[][] SKIES = {
        {0x0b1434, 0x223368, 0x1b2b5c, 0x111d42, 0x5a6fb4}, {0x141d48, 0x40488a, 0x28356c, 0x17234c, 0x7a86c8}, {0x3b55a0, 0xffb48a, 0x6a6aa8, 0x32406f, 0xffd9a8},
        {0x3f8fe0, 0xb9e4ff, 0x6fa9cf, 0x3f7f63, 0xffffff}, {0x3a84d6, 0xcfe9ff, 0x78aacb, 0x44805a, 0xfff4cf}, {0x3a3f92, 0xff9a5c, 0x7a5590, 0x39305e, 0xffd07a}, {0x141b4a, 0x6a4a92, 0x35306e, 0x1b1c47, 0xb79be0}, {0x0b1434, 0x223368, 0x1b2b5c, 0x111d42, 0x5a6fb4}};

    static Color[] sky(double hour) {
        int k = 0;
        while (k < HOURS.length - 2 && hour >= HOURS[k + 1]) k++;
        float t = (float) ((hour - HOURS[k]) / (HOURS[k + 1] - HOURS[k]));
        Color[] o = new Color[5];
        for (int i = 0; i < 5; i++) o[i] = mix(SKIES[k][i], SKIES[k + 1][i], t);
        return o;
    }

    static double now() { java.util.Calendar n = java.util.Calendar.getInstance(); return n.get(java.util.Calendar.HOUR_OF_DAY) + n.get(java.util.Calendar.MINUTE) / 60.0; }

    private static float hill(Random r, int x, float[] ph, float wide) {
        float v = 0;
        for (int k = 0; k < 4; k++) v += (float) Math.sin(x / wide * (k + 1) * 1.7 + ph[k]) / (k + 1.4f);
        return v;
    }

    private static void land(Graphics2D g, int w, int h, double hour, int u, Random r, boolean close) {
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_OFF);
        Color[] s = sky(hour);
        int cols = w / u + 1, rows = h / u + 1;
        int bands = 14;
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x += 1) {
            float t = y / (rows * 0.78f) * bands;
            int b = (int) t;
            if (t - b > 0.7f && (x + y) % 2 == 0) b++; // a checkerboard row softens each step, the way pixel art does it
            if (x > 0 && !(t - b > 0.7f || t < b)) { if (x == 1) { g.setColor(Theme.mix(s[0], s[1], Math.min(1, b / (float) bands))); g.fillRect(0, y * u, w, u); } }
            if (t < b) { g.setColor(Theme.mix(s[0], s[1], Math.min(1, b / (float) bands))); g.fillRect(x * u, y * u, u, u); }
            else if (t - b > 0.7f) { g.setColor(Theme.mix(s[0], s[1], Math.min(1, b / (float) bands))); g.fillRect(x * u, y * u, u, u); }
        }
        boolean night = hour < 6 || hour > 19.4;
        if (night) for (int i = 0; i < 150; i++) { g.setColor(new Color(255, 255, 255, 60 + r.nextInt(170))); g.fillRect(r.nextInt(cols) * u, (int) (r.nextInt(rows) * 0.6f) * u, i % 9 == 0 ? u : Math.max(2, u / 2), i % 9 == 0 ? u : Math.max(2, u / 2)); }
        // Square sun or moon on its arc.
        double day = night ? ((hour + 24 - 19.4) % 24) / 10.6 : (hour - 6) / 13.4;
        int size = (close ? 6 : 13), sx = (int) (cols * (0.12 + 0.76 * day)), sy = (int) (rows * (0.62 - 0.46 * Math.sin(Math.PI * Math.max(0.05, Math.min(0.95, day)))));
        for (int k = 3; k > 0; k--) { g.setColor(new Color(255, 244, 200, night ? 12 : 26)); int e = size / 2 + k * size / 5; g.fillRect((sx - e) * u, (sy - e) * u, 2 * e * u, 2 * e * u); }
        g.setColor(night ? c(0xe8ecff) : c(0xfff3b8));
        g.fillRect((sx - size / 2) * u, (sy - size / 2) * u, size * u, size * u);
        if (night) { g.setColor(c(0xc3cbef)); g.fillRect((sx - size / 2 + 2) * u, (sy - size / 2 + 3) * u, 3 * u, 3 * u); g.fillRect((sx + 1) * u, (sy + 1) * u, 4 * u, 3 * u); g.fillRect((sx + 2) * u, (sy - size / 2 + 1) * u, 2 * u, 2 * u); }
        else { g.setColor(c(0xffe27a)); g.fillRect((sx - size / 2) * u, (sy + size / 2 - 1) * u, size * u, u); }
        for (int i = 0; i < (close ? 6 : 11); i++) { // flat, chunky clouds
            int cx = r.nextInt(cols), cy = 3 + r.nextInt(Math.max(1, (int) (rows * 0.42f))), len = 8 + r.nextInt(14);
            Color cl = Theme.mix(s[1], Color.WHITE, night ? 0.12f : 0.72f);
            g.setColor(new Color(cl.getRed(), cl.getGreen(), cl.getBlue(), night ? 120 : 225));
            g.fillRect(cx * u, cy * u, len * u, 2 * u);
            g.fillRect((cx + 2) * u, (cy - 1) * u, (len - 5) * u, u);
            if (len > 12) g.fillRect((cx + 4) * u, (cy - 2) * u, (len / 3) * u, u);
        }
        int layers = close ? 2 : 4;
        for (int l = 0; l < layers; l++) {
            float t = layers == 1 ? 1 : l / (float) (layers - 1);
            float[] ph = {r.nextFloat() * 6, r.nextFloat() * 6, r.nextFloat() * 6, r.nextFloat() * 6};
            Color body = Theme.mix(s[2], s[3], t), edge = Theme.mix(body, s[4], 0.3f);
            float base = rows * (close ? 0.62f + 0.2f * l : 0.62f + 0.11f * l), amp = rows * (close ? 0.07f : 0.05f + 0.02f * t);
            int tree = 6 + r.nextInt(8);
            for (int x = 0; x < cols; x++) {
                int top = Math.round(base + hill(r, x, ph, close ? 26 : 60 - 26 * t) * amp / (1.4f));
                g.setColor(body);
                g.fillRect(x * u, top * u, u, h - top * u);
                if (close && l == layers - 1 || close) {
                    g.setColor(Theme.mix(c(l == 0 ? 0x5f9f5a : 0x6cb93f), body, l == 0 ? 0.35f : 0));
                    g.fillRect(x * u, top * u, u, 2 * u);
                    g.setColor(Theme.mix(c(0x7a5434), body, l == 0 ? 0.45f : 0));
                    g.fillRect(x * u, (top + 2) * u, u, h);
                    for (int y = top + 2; y < rows; y++) if ((x * 7 + y * 13 + x * y) % 11 < 2) { g.setColor(new Color(0, 0, 0, 38)); g.fillRect(x * u, y * u, u, u); } else if ((x * 5 + y * 3) % 13 == 0) { g.setColor(new Color(255, 255, 255, 18)); g.fillRect(x * u, y * u, u, u); }
                } else { g.setColor(edge); g.fillRect(x * u, top * u, u, Math.max(1, u / 3)); }
                if (l > 0 && --tree <= 0) { // block trees stand on the nearer hills
                    int th = 4 + r.nextInt(4), cr = 2 + r.nextInt(2);
                    g.setColor(Theme.mix(close ? c(0x4f3420) : body, Color.BLACK, 0.12f));
                    g.fillRect(x * u, (top - th) * u, u, th * u);
                    Color leaf = close ? c(l == 0 ? 0x4c8a4a : 0x3f8a2c) : Theme.mix(body, Color.BLACK, 0.1f);
                    g.setColor(leaf);
                    g.fillRect((x - cr) * u, (top - th - 2) * u, (2 * cr + 1) * u, 3 * u);
                    g.fillRect((x - cr + 1) * u, (top - th - 4) * u, (2 * cr - 1) * u, 2 * u);
                    tree = 9 + r.nextInt(close ? 14 : 26);
                }
            }
        }
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
    }

    // ---- others ----

    private static void ruins(Graphics2D g, int w, int h, Random r) {
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_OFF);
        int u = Math.max(4, h / 120), cols = w / u + 1, rows = h / u + 1;
        g.setColor(c(0x05040c)); g.fillRect(0, 0, w, h);
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) { // dithered glow behind the pillars
            double d = Math.hypot((x - cols * 0.62) / cols, (y - rows * 0.75) / rows * 0.9), v = 0.5 - d;
            int[][] m = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
            if (v * 26 > m[y & 3][x & 3]) { g.setColor(v > 0.3 ? c(0x3c2a6b) : c(0x1d1640)); g.fillRect(x * u, y * u, u, u); }
        }
        for (int l = 0; l < 2; l++) {
            g.setColor(l == 0 ? c(0x241b4a) : c(0x0f0b22));
            int x = l == 0 ? -4 : 3;
            while (x < cols) {
                int pw = (l == 0 ? 7 : 12), ph = (int) (rows * (l == 0 ? 0.4 + r.nextFloat() * 0.25 : 0.3 + r.nextFloat() * 0.55));
                boolean broken = r.nextInt(3) == 0;
                g.fillRect(x * u, (rows - ph) * u, pw * u, ph * u);
                if (!broken) { g.fillRect((x - 1) * u, (rows - ph - 3) * u, (pw + 2) * u, 3 * u); g.fillRect((x - 2) * u, (rows - ph - 5) * u, (pw + 4) * u, 2 * u); }
                else for (int k = 0; k < pw; k++) { int e = r.nextInt(5); g.fillRect((x + k) * u, (rows - ph - e) * u, u, e * u); }
                x += pw + (l == 0 ? 12 : 26) + r.nextInt(20);
            }
            g.fillRect(0, (rows - (l == 0 ? 12 : 6)) * u, w, h);
        }
        for (int i = 0; i < 70; i++) { g.setColor(new Color(255, 255, 255, 50 + r.nextInt(150))); g.fillRect(r.nextInt(cols) * u, r.nextInt(rows * 2 / 3) * u, u / 2 + 1, u / 2 + 1); }
    }

    private static void city(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new GradientPaint(0, 0, c(0x14203a), 0, h, c(0x3a4668))); g.fillRect(0, 0, w, h);
        int[] lights = {0xffc46b, 0xff7d5a, 0x7fd6ff, 0xffe9b8, 0xff5b8d, 0x9fffcf};
        for (int l = 0; l < 3; l++) {
            int x = -20;
            while (x < w) {
                int bw = (int) (w * (0.04 + r.nextFloat() * 0.05)), bh = (int) (h * (0.25 + 0.16 * (2 - l) + r.nextFloat() * 0.26));
                g.setColor(mix(0x2b3a5e, 0x0e1526, l / 2f));
                g.fillRect(x, h - bh, bw, bh);
                int cw = Math.max(5, w / 210);
                for (int wy = h - bh + cw * 2; wy < h; wy += cw * 3) for (int wx = x + cw; wx < x + bw - cw; wx += cw * 2) if (r.nextInt(7) < 1 + l) { g.setColor(c(lights[r.nextInt(100) < 75 ? 3 : r.nextInt(6)], 90 + 50 * l)); g.fillRect(wx, wy, cw, (int) (cw * 1.5)); }
                x += bw + (int) (r.nextFloat() * w * 0.012);
            }
        }
        for (int i = 0; i < 46; i++) { // out-of-focus lights on wet glass
            float rad = h * (0.014f + r.nextFloat() * 0.05f), x = r.nextFloat() * w, y = h * (0.45f + r.nextFloat() * 0.6f);
            Color q = c(lights[r.nextInt(6)]);
            g.setColor(Theme.alpha(q, 0.16f + r.nextFloat() * 0.18f)); g.fill(new Ellipse2D.Float(x - rad, y - rad, 2 * rad, 2 * rad));
            g.setStroke(new BasicStroke(Math.max(1, rad * 0.06f))); g.setColor(Theme.alpha(q, 0.28f)); g.draw(new Ellipse2D.Float(x - rad, y - rad, 2 * rad, 2 * rad));
        }
        for (int i = 0; i < 420; i++) { // drops
            float x = r.nextFloat() * w, y = r.nextFloat() * h, d = h * (0.0016f + r.nextFloat() * r.nextFloat() * 0.007f);
            g.setColor(new Color(190, 215, 255, 60)); g.fill(new Ellipse2D.Float(x - d, y - d, 2 * d, 2.5f * d));
            g.setColor(new Color(255, 255, 255, 150)); g.fill(new Ellipse2D.Float(x - d * 0.4f, y - d * 0.6f, d * 0.6f, d * 0.6f));
        }
    }

    private static void orbit(Graphics2D g, int w, int h, Random r) {
        g.setColor(c(0x101429)); g.fillRect(0, 0, w, h);
        for (int i = 0; i < 260; i++) { float d = 1 + r.nextFloat() * r.nextFloat() * h * 0.004f; g.setColor(new Color(255, 250, 235, 70 + r.nextInt(180))); g.fill(new Ellipse2D.Float(r.nextFloat() * w, r.nextFloat() * h, d, d)); }
        float px = w * 0.72f, py = h * 0.62f, pr = h * 0.44f;
        g.setStroke(new BasicStroke(Math.max(1, h / 700f)));
        for (int k = 1; k < 6; k++) { g.setColor(new Color(150, 170, 255, 60 - k * 7)); float q = pr * (1.25f + k * 0.42f); g.draw(new Ellipse2D.Float(px - q, py - q * 0.42f, 2 * q, q * 0.84f)); }
        java.awt.Shape old = g.getClip();
        Ellipse2D planet = new Ellipse2D.Float(px - pr, py - pr, 2 * pr, 2 * pr);
        g.clip(planet);
        int[] b = {0xf2a65a, 0xe8854a, 0xf6c27a, 0xc9653f, 0xf2a65a, 0xa84f3c, 0xe8854a, 0x7d3c3a};
        float y = py - pr;
        for (int i = 0; y < py + pr; i++) { float bh = pr * (0.12f + r.nextFloat() * 0.22f); g.setColor(c(b[i % b.length])); Path2D p = new Path2D.Float(); p.moveTo(px - pr, y); p.curveTo(px - pr * 0.3, y + pr * 0.09, px + pr * 0.3, y - pr * 0.09, px + pr, y + pr * 0.03); p.lineTo(px + pr, y + bh + pr * 0.1); p.lineTo(px - pr, y + bh + pr * 0.1); p.closePath(); g.fill(p); y += bh; }
        g.setColor(c(0xb3452f)); g.fill(new Ellipse2D.Float(px - pr * 0.45f, py + pr * 0.18f, pr * 0.42f, pr * 0.2f));
        g.setPaint(new RadialGradientPaint(px - pr * 0.5f, py - pr * 0.5f, pr * 1.8f, new float[] {0, 0.55f, 1}, new Color[] {new Color(255, 255, 255, 30), new Color(16, 20, 41, 60), new Color(16, 20, 41, 240)}));
        g.fill(planet);
        g.setClip(old);
        g.setColor(c(0xd8def5)); g.fill(new Ellipse2D.Float(w * 0.2f, h * 0.16f, h * 0.1f, h * 0.1f));
        g.setColor(c(0xb4bee0)); g.fill(new Ellipse2D.Float(w * 0.2f + h * 0.02f, h * 0.18f, h * 0.024f, h * 0.024f)); g.fill(new Ellipse2D.Float(w * 0.2f + h * 0.055f, h * 0.215f, h * 0.016f, h * 0.016f));
    }

    private static void sea(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0, 0.5f, 1}, new Color[] {c(0x2aa6b8), c(0x0f5f86), c(0x082b52)})); g.fillRect(0, 0, w, h);
        for (int i = 0; i < 7; i++) { Path2D p = new Path2D.Float(); float x = w * (0.05f + i * 0.14f + r.nextFloat() * 0.05f), a = w * (0.02f + r.nextFloat() * 0.03f); p.moveTo(x, 0); p.lineTo(x + a, 0); p.lineTo(x + a * 4.5f - w * 0.1f, h); p.lineTo(x - a * 2 - w * 0.1f, h); p.closePath(); g.setPaint(new GradientPaint(0, 0, new Color(190, 255, 245, 46), 0, h * 0.8f, new Color(190, 255, 245, 0))); g.fill(p); }
        int[][] lay = {{0x0c4a74, 0x0a3c63}, {0x083257, 0x062746}};
        for (int l = 0; l < 2; l++) {
            Path2D p = new Path2D.Float(); p.moveTo(0, h);
            for (int x = 0; x <= w; x += 8) p.lineTo(x, h * (0.8 + l * 0.08) + Math.sin(x / (double) w * (6 + l * 3) + l) * h * 0.03);
            p.lineTo(w, h); p.closePath(); g.setColor(c(lay[l][0])); g.fill(p);
            for (int i = 0; i < 16; i++) { // kelp
                double x = r.nextFloat() * w, top = h * (0.35 + r.nextFloat() * 0.35 + l * 0.05); Path2D k = new Path2D.Double(); k.moveTo(x, h);
                for (double y = h; y > top; y -= h * 0.03) k.lineTo(x + Math.sin(y / h * 14 + i) * h * 0.018, y);
                g.setStroke(new BasicStroke(h * 0.009f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.setColor(c(lay[l][1])); g.draw(k);
                for (double y = h; y > top; y -= h * 0.034) { double lx = x + Math.sin(y / h * 14 + i) * h * 0.018, sgn = (int) (y / (h * 0.034)) % 2 == 0 ? 1 : -1; AffineTransform t = g.getTransform(); g.translate(lx, y); g.rotate(sgn * 0.9); g.fill(new Ellipse2D.Double(-h * 0.007, -h * 0.05, h * 0.014, h * 0.052)); g.setTransform(t); }
            }
        }
        for (int s = 0; s < 3; s++) { double cx = w * (0.2 + 0.3 * s), cy = h * (0.25 + 0.14 * (s % 2)); for (int i = 0; i < 16; i++) { double x = cx + (r.nextGaussian()) * w * 0.05, y = cy + r.nextGaussian() * h * 0.04, z = h * 0.012; g.setColor(new Color(6, 45, 76, 170)); Path2D f = new Path2D.Double(); f.moveTo(x - z, y); f.quadTo(x, y - z * 0.6, x + z, y); f.quadTo(x, y + z * 0.6, x - z, y); f.lineTo(x - z * 1.6, y - z * 0.45); f.lineTo(x - z * 1.6, y + z * 0.45); f.closePath(); g.fill(f); } }
    }

    private static void room(Graphics2D g, int w, int h, Random r) {
        int planks = 15;
        float x = 0;
        for (int i = 0; x < w; i++) { // walnut boards
            float bw = w / (float) planks * (0.8f + r.nextFloat() * 0.45f);
            Color base = mix(0x5a2f1c, 0x6e3a22, r.nextFloat());
            g.setColor(base); g.fill(new Rectangle2D.Float(x, 0, bw, h));
            for (int k = 0; k < 9; k++) { float gx = x + r.nextFloat() * bw; Path2D p = new Path2D.Float(); p.moveTo(gx, 0); p.curveTo(gx + bw * 0.12f, h * 0.3f, gx - bw * 0.12f, h * 0.65f, gx + bw * 0.04f, h); g.setStroke(new BasicStroke(1 + r.nextFloat() * 2)); g.setColor(new Color(40, 16, 6, 40)); g.draw(p); }
            g.setColor(new Color(20, 7, 2, 150)); g.fill(new Rectangle2D.Float(x + bw - 2, 0, 2.5f, h));
            x += bw;
        }
        g.setPaint(new RadialGradientPaint(w * 0.18f, h * 0.05f, h * 0.95f, new float[] {0, 1}, new Color[] {new Color(255, 178, 88, 150), new Color(255, 150, 60, 0)})); g.fillRect(0, 0, w, h);
        float cx = w * 0.86f, cy = h * 0.72f, rad = h * 0.62f;
        g.setColor(new Color(0, 0, 0, 90)); g.fill(new Ellipse2D.Float(cx - rad + h * 0.02f, cy - rad + h * 0.03f, 2 * rad, 2 * rad));
        g.setColor(c(0x17110f)); g.fill(new Ellipse2D.Float(cx - rad, cy - rad, 2 * rad, 2 * rad));
        g.setStroke(new BasicStroke(1.2f));
        for (float q = rad * 0.42f; q < rad * 0.98f; q += h * 0.0062f) { g.setColor(new Color(255, 235, 210, (int) (q * 7) % 9 == 0 ? 34 : 13)); g.draw(new Ellipse2D.Float(cx - q, cy - q, 2 * q, 2 * q)); }
        for (int k = 0; k < 2; k++) { g.setPaint(new RadialGradientPaint(cx, cy, rad, new float[] {0.35f, 1}, new Color[] {new Color(255, 214, 160, 0), new Color(255, 214, 160, 62)})); g.fill(new Arc2D.Float(cx - rad, cy - rad, 2 * rad, 2 * rad, 118 + 180 * k, 22, Arc2D.PIE)); }
        float q = rad * 0.36f; g.setColor(c(0xe2562c)); g.fill(new Ellipse2D.Float(cx - q, cy - q, 2 * q, 2 * q));
        g.setColor(c(0xffd9a0)); g.setStroke(new BasicStroke(h * 0.006f)); g.draw(new Ellipse2D.Float(cx - q * 0.84f, cy - q * 0.84f, q * 1.68f, q * 1.68f));
        g.setColor(c(0x17110f)); g.fill(new Ellipse2D.Float(cx - q * 0.09f, cy - q * 0.09f, q * 0.18f, q * 0.18f));
    }

    private static void grid(Graphics2D g, int w, int h, Random r) {
        float hz = h * 0.6f;
        g.setPaint(new LinearGradientPaint(0, 0, 0, hz, new float[] {0, 0.6f, 1}, new Color[] {c(0x120330), c(0x4a0f73), c(0xd92f8a)})); g.fillRect(0, 0, w, (int) hz + 1);
        for (int i = 0; i < 120; i++) { g.setColor(new Color(255, 255, 255, 50 + r.nextInt(150))); float d = 1 + r.nextFloat() * 2; g.fill(new Ellipse2D.Float(r.nextFloat() * w, r.nextFloat() * hz * 0.7f, d, d)); }
        float sr = h * 0.27f, sx = w * 0.62f, sy = hz - sr * 0.45f;
        java.awt.Shape old = g.getClip(); g.clipRect(0, 0, w, (int) hz);
        g.setPaint(new GradientPaint(0, sy - sr, c(0xffe45c), 0, sy + sr, c(0xff2f8e)));
        java.awt.geom.Area sun = new java.awt.geom.Area(new Ellipse2D.Float(sx - sr, sy - sr, 2 * sr, 2 * sr));
        for (int k = 0; k < 7; k++) { float y = sy - sr * 0.1f + k * sr * 0.17f; sun.subtract(new java.awt.geom.Area(new Rectangle2D.Float(sx - sr, y, 2 * sr, sr * (0.02f + k * 0.012f)))); }
        g.fill(sun);
        for (int l = 0; l < 2; l++) { Path2D p = new Path2D.Float(); p.moveTo(0, hz); float x = 0; while (x < w) { x += w * (0.03f + r.nextFloat() * 0.05f); p.lineTo(x, hz - h * (0.03f + r.nextFloat() * (0.13f - 0.05f * l))); x += w * 0.03f; p.lineTo(x, hz - h * 0.02f * r.nextFloat()); } p.lineTo(w, hz); p.closePath(); g.setColor(c(l == 0 ? 0x3a0f63 : 0x1c0740)); g.fill(p); g.setStroke(new BasicStroke(1.4f)); g.setColor(new Color(34, 230, 255, 70 + 60 * l)); g.draw(p); }
        g.setClip(old);
        g.setPaint(new GradientPaint(0, hz, c(0x2a0a55), 0, h, c(0x0c0222))); g.fillRect(0, (int) hz, w, h);
        for (int k = 0; k < 16; k++) { float t = k / 15f, y = hz + (h - hz) * t * t; g.setStroke(new BasicStroke(0.8f + 2.4f * t)); g.setColor(new Color(255, 63, 198, 110 + (int) (110 * t))); g.draw(new java.awt.geom.Line2D.Float(0, y, w, y)); }
        for (int k = -26; k <= 26; k++) { g.setStroke(new BasicStroke(1.5f)); g.setColor(new Color(255, 63, 198, 150)); g.draw(new java.awt.geom.Line2D.Float(sx + k * w * 0.022f, hz, sx + k * w * 0.17f, h)); }
        g.setPaint(new GradientPaint(0, hz - h * 0.05f, new Color(255, 120, 210, 0), 0, hz, new Color(255, 160, 220, 150))); g.fill(new Rectangle2D.Float(0, hz - h * 0.05f, w, h * 0.05f));
    }

    private static void bubbles(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0, 0.55f, 1}, new Color[] {c(0x3f9be8), c(0xb5e3ff), c(0xeafbff)})); g.fillRect(0, 0, w, h);
        for (int l = 0; l < 3; l++) { Path2D p = new Path2D.Float(); p.moveTo(0, h); for (int x = 0; x <= w; x += 8) p.lineTo(x, h * (0.74 + 0.08 * l) + Math.sin(x / (double) w * (4 + l) + l * 2) * h * 0.06); p.lineTo(w, h); p.closePath(); g.setPaint(new GradientPaint(0, h * 0.65f, c(new int[] {0xbff28a, 0x8be05a, 0x5cc23c}[l]), 0, h, c(new int[] {0x6fc95a, 0x46a83a, 0x2c8a36}[l]))); g.fill(p); g.setStroke(new BasicStroke(h * 0.004f)); g.setColor(new Color(255, 255, 255, 120)); g.draw(p); }
        for (int i = 0; i < 26; i++) bubble(g, r.nextFloat() * w, r.nextFloat() * h * 0.85f, h * (0.012f + r.nextFloat() * r.nextFloat() * 0.13f));
    }

    static void bubble(Graphics2D g, float x, float y, float q) {
        Ellipse2D e = new Ellipse2D.Float(x - q, y - q, 2 * q, 2 * q);
        g.setPaint(new RadialGradientPaint(x, y, q, new float[] {0, 0.72f, 1}, new Color[] {new Color(255, 255, 255, 14), new Color(255, 255, 255, 40), new Color(255, 255, 255, 170)})); g.fill(e);
        g.setPaint(new GradientPaint(0, y - q, new Color(255, 255, 255, 210), 0, y, new Color(255, 255, 255, 0))); g.fill(new Ellipse2D.Float(x - q * 0.62f, y - q * 0.88f, q * 1.24f, q * 0.8f));
        g.setColor(new Color(255, 255, 255, 190)); g.fill(new Ellipse2D.Float(x + q * 0.38f, y + q * 0.45f, q * 0.2f, q * 0.2f));
    }

    private static void hill(Graphics2D g, double x, double y, double rx, double ry, Color top, Color low) { g.setPaint(new GradientPaint(0, (float) (y - ry), top, 0, (float) (y + ry * 0.2), low)); g.fill(new Ellipse2D.Double(x - rx, y - ry, 2 * rx, 2 * ry)); }

    private static void puff(Graphics2D g, double x, double y, double q, Color c) {
        g.setColor(c);
        double[][] b = {{-1.5, 0.1, 0.62}, {-0.8, -0.28, 0.85}, {0.1, -0.5, 1.05}, {0.95, -0.2, 0.8}, {1.6, 0.12, 0.55}};
        java.awt.geom.Area a = new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Double(x - 2 * q, y - q * 0.2, 4.1 * q, q * 0.95, q, q));
        for (double[] k : b) a.add(new java.awt.geom.Area(new Ellipse2D.Double(x + (k[0] - k[2]) * q, y + (k[1] - k[2]) * q, 2 * k[2] * q, 2 * k[2] * q)));
        g.fill(a);
    }

    /** Round hills, lollipop trees and fat clouds. */
    private static void candy(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0, 0.6f, 1}, new Color[] {c(0x2fb7b0), c(0x9fe8cf), c(0xfff3c4)})); g.fillRect(0, 0, w, h);
        g.setColor(c(0xfff7d6)); g.fill(new Ellipse2D.Double(w * 0.72, h * 0.12, h * 0.2, h * 0.2));
        for (int i = 0; i < 7; i++) puff(g, w * (0.05 + i * 0.16 + r.nextDouble() * 0.05), h * (0.12 + r.nextDouble() * 0.26), h * (0.028 + r.nextDouble() * 0.032), c(0xffffff, 200));
        for (int i = 0; i < 6; i++) hill(g, w * (i * 0.21 - 0.02), h * 1.02, w * 0.17, h * (0.32 + r.nextDouble() * 0.12), c(0x7fdcb0), c(0x4fbf95));
        for (int i = 0; i < 9; i++) {
            double x = w * (0.04 + i * 0.118 + r.nextDouble() * 0.03), y = h * (0.79 + r.nextDouble() * 0.05), q = h * (0.035 + r.nextDouble() * 0.028);
            int[] inks = {0xff8fa8, 0xffd166, 0xff9f5a, 0xb79bff};
            g.setStroke(new BasicStroke((float) (q * 0.24), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.setColor(c(0xfff7e6)); g.draw(new java.awt.geom.Line2D.Double(x, y, x, y + q * 3.4));
            Color ink = c(inks[r.nextInt(4)]);
            g.setColor(ink); g.fill(new Ellipse2D.Double(x - q, y - q, 2 * q, 2 * q));
            g.setColor(new Color(255, 255, 255, 120)); g.setStroke(new BasicStroke((float) (q * 0.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(new java.awt.geom.Arc2D.Double(x - q * 0.58, y - q * 0.58, q * 1.16, q * 1.16, 40, 200, java.awt.geom.Arc2D.OPEN));
        }
        for (int i = 0; i < 5; i++) hill(g, w * (0.06 + i * 0.24), h * 1.1, w * 0.2, h * (0.25 + r.nextDouble() * 0.06), c(0x3aa57c), c(0x1f7a5e));
        for (int i = 0; i < 40; i++) { g.setColor(new Color(255, 255, 255, 90)); double q = h * 0.004; g.fill(new Ellipse2D.Double(r.nextDouble() * w, h * (0.9 + r.nextDouble() * 0.1), q, q)); }
    }

    /** Warm blobs that melt into each other. */
    private static void lava(Graphics2D g, int w, int h, Random r) {
        int s = 5, W = w / s + 1, H = h / s + 1, n = 15;
        double[][] b = new double[n][];
        for (int i = 0; i < n; i++) b[i] = new double[] {r.nextDouble() * W, r.nextDouble() * H, H * (0.07 + r.nextDouble() * r.nextDouble() * 0.2)};
        BufferedImage o = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            double f = 0;
            for (double[] k : b) { double dx = x - k[0], dy = (y - k[1]) * 0.82; f += k[2] * k[2] / (dx * dx + dy * dy + 1); }
            f += Math.exp(-(H - y) / (H * 0.06)) * 1.6;
            float v = (float) y / H, in = (float) Math.max(0, Math.min(1, (f - 0.92) / 0.09));
            Color back = Theme.mix(c(0x35104f), c(0x8a1c55), v), blob = Theme.mix(c(0xff5a5f), c(0xffb347), (float) Math.min(1, v * 0.8 + Math.min(0.5, (f - 1) * 0.12)));
            o.setRGB(x, y, Theme.mix(Theme.mix(back, c(0xff5a7a), (float) Math.min(0.35, f * 0.22)), blob, in).getRGB());
        }
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(o, 0, 0, W * s, H * s, null);
    }

    /** Milk tea from the side: swirls above, pearls below. */
    private static void boba(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0, 0.35f, 1}, new Color[] {c(0xfff4e2), c(0xe9c7a0), c(0xb87f56)})); g.fillRect(0, 0, w, h);
        for (int l = 0; l < 7; l++) { Path2D p = new Path2D.Float(); double y0 = h * (0.12 + l * 0.085), a = h * (0.02 + r.nextDouble() * 0.035), f = 3 + r.nextDouble() * 5, q = r.nextDouble() * 6; p.moveTo(0, y0); for (int x = 0; x <= w; x += 8) p.lineTo(x, y0 + Math.sin(x / (double) w * f + q) * a * 1.4); for (int x = w; x >= 0; x -= 8) p.lineTo(x, y0 + Math.sin(x / (double) w * f + q + 0.5) * a * 1.4 + a); p.closePath(); g.setColor(new Color(255, 250, 240, 46)); g.fill(p); }
        for (int i = 0; i < 90; i++) {
            double q = h * (0.03 + r.nextDouble() * 0.012), x = r.nextDouble() * w, y = h * (1.02 - Math.pow(r.nextDouble(), 1.8) * 0.3);
            g.setColor(c(0x2c1810)); g.fill(new Ellipse2D.Double(x - q, y - q, 2 * q, 2 * q));
            g.setColor(new Color(255, 235, 215, 70)); g.fill(new Ellipse2D.Double(x - q * 0.55, y - q * 0.7, q * 0.6, q * 0.42));
        }
        for (int i = 0; i < 14; i++) bubble(g, r.nextFloat() * w, h * (0.02f + r.nextFloat() * 0.12f), h * (0.008f + r.nextFloat() * 0.014f));
    }

    private static void clouds(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0, 0.5f, 1}, new Color[] {c(0x8fb8ff), c(0xd8d0ff), c(0xffd9e6)})); g.fillRect(0, 0, w, h);
        for (int l = 0; l < 4; l++) for (int i = 0; i < 8; i++) puff(g, w * (i * 0.15 - 0.03 + r.nextDouble() * 0.08), h * (0.3 + l * 0.2 + r.nextDouble() * 0.07), h * (0.045 + l * 0.022), Theme.alpha(Theme.mix(c(0xffe9f2), Color.WHITE, l / 3f), 0.5f + l * 0.15f));
    }

    /** Four shades of green and nothing else. */
    private static void pocket(Graphics2D g, int w, int h, Random r) {
        int u = Math.max(6, h / 72);
        int[] k = {0xb7c98a, 0x9db573, 0x7d9658, 0x5a7544};
        g.setColor(c(k[0])); g.fillRect(0, 0, w, h);
        for (int i = 0; i < 9; i++) { int x = r.nextInt(w) / u * u, y = r.nextInt(h / 2) / u * u, n = 5 + r.nextInt(8); g.setColor(c(k[1])); g.fillRect(x, y, n * u, u * 2); g.fillRect(x + 2 * u, y - u, (n - 4) * u, u); }
        for (int l = 1; l < 4; l++) { g.setColor(c(k[l])); double q = r.nextDouble() * 6; for (int x = 0; x < w; x += u) { double y = h * (0.56 + l * 0.12) + Math.sin(x / (double) w * (5 + l * 2) + q) * h * 0.06 + Math.sin(x / (double) w * 23 + q) * h * 0.012; int t = (int) (y / u) * u; g.fillRect(x, t, u, h - t); } }
    }

    private static void blossom(Graphics2D g, int w, int h, Random r) {
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[] {0, 0.6f, 1}, new Color[] {c(0xff9fc3), c(0xffd3e0), c(0xfff0ec)})); g.fillRect(0, 0, w, h);
        g.setColor(new Color(255, 255, 255, 150)); g.fill(new Ellipse2D.Float(w * 0.3f, h * 0.18f, h * 0.44f, h * 0.44f));
        for (int l = 0; l < 3; l++) { Path2D p = new Path2D.Float(); p.moveTo(0, h); for (int x = 0; x <= w; x += 6) p.lineTo(x, h * (0.72 + 0.09 * l) + Math.sin(x / (double) w * (5 + 2 * l) + l * 1.7) * h * 0.05 + Math.sin(x / (double) w * 21 + l) * h * 0.008); p.lineTo(w, h); p.closePath(); g.setColor(c(new int[] {0xf7b3cc, 0xee92b4, 0xdc6f9a}[l])); g.fill(p); }
        for (int s = 0; s < 2; s++) branch(g, s == 0 ? 0 : w, h * (s == 0 ? 0.08f : 0.2f), s == 0 ? 0.35 : Math.PI - 0.25, h * 0.2, h * 0.02, 5, r, h);
    }

    private static void branch(Graphics2D g, double x, double y, double a, double len, double wide, int depth, Random r, int h) {
        double nx = x + Math.cos(a) * len, ny = y + Math.sin(a) * len;
        g.setStroke(new BasicStroke((float) wide, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c(0x6a3148)); g.draw(new java.awt.geom.Line2D.Double(x, y, nx, ny));
        if (depth < 4) for (int i = 0; i < 3 + 2 * (4 - depth); i++) flower(g, x + (nx - x) * r.nextDouble() + r.nextGaussian() * h * 0.012, y + (ny - y) * r.nextDouble() + r.nextGaussian() * h * 0.012, h * (0.009 + r.nextDouble() * 0.011), r);
        if (depth == 0) return;
        for (int i = 0; i < 2; i++) branch(g, nx, ny, a + (r.nextDouble() - 0.5) * 1.5, len * (0.62 + r.nextDouble() * 0.2), wide * 0.62, depth - 1, r, h);
    }

    private static void flower(Graphics2D g, double x, double y, double q, Random r) {
        g.setColor(r.nextInt(3) == 0 ? c(0xffffff) : r.nextBoolean() ? c(0xffb7d2) : c(0xff8fb8));
        double a = r.nextDouble() * 6;
        for (int k = 0; k < 5; k++) { double px = x + Math.cos(a + k * 1.2566) * q * 0.62, py = y + Math.sin(a + k * 1.2566) * q * 0.62; g.fill(new Ellipse2D.Double(px - q * 0.5, py - q * 0.5, q, q)); }
        g.setColor(c(0xd63c78)); g.fill(new Ellipse2D.Double(x - q * 0.2, y - q * 0.2, q * 0.4, q * 0.4));
    }

    private static void stripes(Graphics2D g, int w, int h) {
        g.setColor(c(0x1f8f8a)); g.fillRect(0, 0, w, h);
        int[] cs = {0x7a2e1d, 0xd9482b, 0xf0862f, 0xf7bf4a, 0xfff0c4};
        float t = h * 0.075f, cx = w * 0.7f, cy = h * 0.52f, rad = h * 0.52f;
        for (int k = 0; k < 5; k++) { // one ribbon of five stripes: straight, round the bend, and off the page
            float q = rad - k * t;
            g.setStroke(new BasicStroke(t + 1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
            g.setColor(c(cs[k]));
            Path2D p = new Path2D.Float();
            p.moveTo(-t, cy + q); p.lineTo(cx, cy + q);
            p.append(new Arc2D.Float(cx - q, cy - q, 2 * q, 2 * q, 270, 180, Arc2D.OPEN), true);
            p.lineTo(w * 0.42f, cy - q);
            p.append(new Arc2D.Float(w * 0.42f - q * 0.8f - 0, cy - q, q * 1.6f, q * 1.6f, 90, 70, Arc2D.OPEN), true);
            g.draw(p);
        }
    }

    private static void fans(Graphics2D g, int w, int h) {
        g.setPaint(new GradientPaint(0, 0, c(0x124039), 0, h, c(0x07211c))); g.fillRect(0, 0, w, h);
        float q = h * 0.145f;
        for (int row = (int) (h / (q * 0.5f)) + 3; row >= -1; row--) for (int col = -1; col < w / (2 * q) + 2; col++) {
            float x = col * 2 * q + (row % 2 == 0 ? 0 : q), y = h - (row - 1) * q * 0.5f + q * 0.2f;
            Arc2D a = new Arc2D.Float(x - q, y - q, 2 * q, 2 * q, 0, 180, Arc2D.PIE);
            g.setPaint(new GradientPaint(0, y - q, c(0x17493f), 0, y, c(0x0b2b25))); g.fill(a);
            for (int k = 0; k < 4; k++) { float z = q * (1 - k * 0.2f); g.setStroke(new BasicStroke(k == 0 ? h * 0.0024f : h * 0.0011f)); g.setColor(new Color(227, 189, 87, k == 0 ? 150 : 74)); g.draw(new Arc2D.Float(x - z, y - z, 2 * z, 2 * z, 0, 180, Arc2D.OPEN)); }
            g.setStroke(new BasicStroke(h * 0.001f)); g.setColor(new Color(227, 189, 87, 52));
            for (int k = 1; k < 8; k++) { double an = Math.PI * k / 8; g.draw(new java.awt.geom.Line2D.Double(x + Math.cos(an) * q * 0.4, y - Math.sin(an) * q * 0.4, x + Math.cos(an) * q, y - Math.sin(an) * q)); }
        }
    }

    private static void zine(Graphics2D g, int w, int h, Random r) {
        g.setColor(c(0xe4e4df)); g.fillRect(0, 0, w, h);
        float cx = w * 0.2f, cy = h * 0.72f, rad = h * 0.62f, cell = h * 0.021f;
        g.setColor(c(0xff3d7f));
        for (float y = -h; y < h * 2; y += cell) for (float x = -w; x < w * 2; x += cell) { // halftone sun
            double px = cx + x * 0.92 - y * 0.38, py = cy + x * 0.38 + y * 0.92, d = Math.hypot(px - cx, py - cy) / rad;
            if (d > 1 || px < -cell || py < -cell || px > w + cell || py > h + cell) continue;
            double s = cell * 0.72 * Math.sqrt(Math.max(0, 1 - d * d * 0.96)); g.fill(new Ellipse2D.Double(px - s, py - s, 2 * s, 2 * s));
        }
        g.setColor(c(0x111111));
        AffineTransform t = g.getTransform();
        g.rotate(-0.13, w * 0.8, h * 0.1);
        float bx = w * 0.42f; // tape and torn bars
        for (int i = 0; i < 24; i++) { float bw = w * (0.004f + r.nextFloat() * 0.014f); g.fill(new Rectangle2D.Float(bx, -h * 0.1f, bw, h * 0.2f)); bx += bw + w * (0.004f + r.nextFloat() * 0.009f); }
        g.setTransform(t);
        g.rotate(0.06, w, h);
        g.fill(new Rectangle2D.Float(w * 0.5f, h * 0.93f, w * 0.7f, h * 0.09f));
        g.setTransform(t);
        for (int i = 0; i < w * h / 260; i++) { int v = r.nextInt(3); g.setColor(v == 0 ? new Color(0, 0, 0, 46) : new Color(255, 255, 255, 90)); g.fillRect(r.nextInt(w), r.nextInt(h), 1 + v / 2, 1); }
    }

    private static void terminal(Graphics2D g, int w, int h, Random r) {
        g.setColor(c(0x04110a)); g.fillRect(0, 0, w, h);
        java.awt.Font f = Theme.face("JetBrains", false).deriveFont(h / 52f);
        g.setFont(f);
        String glyphs = "01<>/\\|=+*:;{}[]#%&$@?!~^";
        float cw = h / 84f, ch = h / 40f;
        for (int x = 0; x * cw < w; x += 2) { int y = 0; while (y * ch < h) { int len = 2 + r.nextInt(14), gap = 2 + r.nextInt(16); for (int k = 0; k < len; k++) { g.setColor(new Color(77, 255, 154, 5 + k * 34 / len)); g.drawString(String.valueOf(glyphs.charAt(r.nextInt(glyphs.length()))), x * cw, (y + k) * ch); } y += len + gap; } }
        g.setStroke(new BasicStroke(Math.max(1.4f, h / 500f)));
        for (int k = 0; k < 3; k++) { Path2D p = new Path2D.Float(); for (int x = 0; x <= w; x += 3) { double e = Math.exp(-Math.pow((x / (double) w - 0.6) * 2.4, 2)), y = h * 0.78 - Math.sin(x / (double) w * (38 + 11 * k) + k) * e * h * (0.13 - k * 0.03); if (x == 0) p.moveTo(x, y); else p.lineTo(x, y); } g.setColor(new Color(77, 255, 154, 120 - 36 * k)); g.draw(p); }
        g.setPaint(new RadialGradientPaint(w / 2f, h / 2f, w * 0.7f, new float[] {0.4f, 1}, new Color[] {new Color(0, 0, 0, 0), new Color(0, 0, 0, 170)})); g.fillRect(0, 0, w, h);
    }
}
