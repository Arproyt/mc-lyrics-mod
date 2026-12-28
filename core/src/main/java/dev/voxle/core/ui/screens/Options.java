package dev.voxle.core.ui.screens;

import dev.voxle.core.Settings;
import dev.voxle.core.sky.SkyLettering;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.Ui;
import java.awt.Color;

/** Rows, tiles and pickers shared by the pages that change settings. Every change applies immediately. */
abstract class Options {
    Ui ui;
    PlayerApp p;
    Settings s;
    /** Left edge, width and the next free row. */
    float x, w, cy;

    void on(PlayerApp p, Ui ui, float x, float w) { this.p = p; this.ui = ui; this.s = p.app.settings; this.x = x; this.w = w; }

    /** Choices as chips that wrap onto more rows. Returns the clicked one or {@code selected}. */
    int chips(String id, String[] labels, int selected) {
        float at = x;
        for (int i = 0; i < labels.length; i++) {
            float cw = ui.chipWidth(labels[i]) + 6;
            if (at + cw > x + w && at > x) { at = x; cy += 36; }
            if (ui.chip(id + i, labels[i], at, cy, cw, i == selected)) { selected = i; s.changed(); }
            at += cw + 8;
        }
        cy += 46;
        return selected;
    }

    void label(String t) { ui.text(t, x, cy + 16, Theme.MEDIUM, 14.5f, Theme.TEXT, w); cy += 28; }

    /** A grid of tiles; advances past it. */
    interface Tile { void draw(int i, float tx, float ty, float tw); }
    void grid(int n, float least, float gap, float ratio, float below, Tile t) {
        int cols = Math.max(2, (int) ((w + gap) / (least + gap)));
        float tw = (w - (cols - 1) * gap) / cols, th = tw * ratio + below;
        for (int i = 0; i < n; i++) { float ty = cy + i / cols * (th + gap); if (ty < ui.bottom && ty + th > ui.top) t.draw(i, x + i % cols * (tw + gap), ty, tw); }
        cy += (n + cols - 1) / cols * (th + gap) + 6;
    }

    /** Outline that shows a tile is chosen or under the pointer. */
    boolean pick(String id, boolean on, float tx, float ty, float tw, float th) {
        boolean over = ui.hover(tx, ty, tw, th);
        if (on || over) ui.frame(tx - 4, ty - 4, tw + 8, th + 8, 15, on ? 3 : 1.5f, on ? ui.accent : Theme.MUTED);
        return ui.click(tx, ty, tw, th);
    }

    // ---- row helpers ----

    void heading(String t) { ui.text(t, x, cy + 34, Theme.DISPLAY, 21, Theme.TEXT, w); cy += 50; }

    float row(String label, String hint) {
        ui.text(label, x, cy + (hint == null ? 29 : 21), Theme.MEDIUM, 14.5f, Theme.TEXT, w * 0.5f);
        if (hint != null) ui.text(hint, x, cy + 40, Theme.REGULAR, 13, Theme.MUTED, w * 0.52f);
        float mid = cy + 24;
        cy += 52;
        return mid;
    }

    boolean toggle(String label, String hint, boolean v) {
        float mid = row(label, hint);
        if (!ui.toggle(label, x + w - 48, mid, v)) return v;
        s.changed();
        return !v;
    }

    float slider(String label, String hint, float v, float lo, float hi, String shown) {
        float mid = row(label, hint);
        ui.text(shown, x + w - 8 - ui.width(shown, Theme.REGULAR, 13), mid + 5, Theme.REGULAR, 13, Theme.MUTED, 80);
        float r = ui.slider("st" + label, x + w - 262, mid, 184, (v - lo) / (hi - lo), true);
        if (r < 0) return v;
        s.changed();
        return lo + r * (hi - lo);
    }

    int choice(String label, String hint, String[] options, int v) {
        float mid = row(label, hint);
        int r = ui.segmented("st" + label, x + w - 8 - ui.segmentedWidth(options), mid - 16, options, v);
        if (r < 0) return v;
        s.changed();
        return r;
    }

    static String pct(float v) { return Math.round(v * 100) + "%"; }

    /** A picture tile with a label and a ring when chosen. Returns true when clicked. */
    boolean tile(String id, java.awt.image.BufferedImage img, String seed, String label, boolean on, float tx, float ty, float side) {
        boolean over = ui.hover(tx, ty, side, side + 24);
        float a = ui.anim("tl" + id, on ? 1 : over ? 0.4f : 0, 16);
        if (a > 0.01f) ui.round(tx - 3 * a, ty - 3 * a, side + 6 * a, side + 6 * a, 15, Theme.alpha(ui.accent, a));
        ui.picture(img, seed, tx, ty, side, 12);
        ui.centered(label, tx + side / 2, ty + side + 19, Theme.REGULAR, 12.5f, on ? Theme.TEXT : Theme.MUTED, side + 10);
        return ui.click(tx, ty, side, side + 24);
    }

    /** Words in a lyric font with the glow they have in the sky. */
    void sample(String t, Settings.SkyFont f, Settings.SkyColors mode, int a, int b, float cx, float base, float size, float max) {
        float tw = SkyLettering.width(t, f, size);
        if (tw > max) { size *= max / tw; tw = max; }
        java.awt.image.BufferedImage i = ui.images.sample(t, f, mode, a, b, size * ui.scale);
        ui.device(i, cx - i.getWidth() / ui.scale / 2, base - (i.getHeight() / ui.scale + size * 0.7f) / 2);
    }

    /** Hue strip plus a softness strip, which together cover the neon range. */
    int colorRow(String label, int rgb) {
        float mid = row(label, null);
        float[] hsb = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        // Remember the hue while saturation is zero, where RGB can no longer express it.
        float hue = hsb[1] < 0.02f ? ui.anim("hue" + label, ui.anim("hue" + label, 0, 0), 0) : hsb[0];
        float sx = x + w - 262, sw = 150, sx2 = sx + sw + 18, sw2 = 60;
        strip(sx, mid, sw, new Color[] {Color.getHSBColor(0, 0.7f, 1), Color.getHSBColor(1 / 6f, 0.7f, 1), Color.getHSBColor(2 / 6f, 0.7f, 1), Color.getHSBColor(3 / 6f, 0.7f, 1), Color.getHSBColor(4 / 6f, 0.7f, 1), Color.getHSBColor(5 / 6f, 0.7f, 1), Color.getHSBColor(0, 0.7f, 1)});
        strip(sx2, mid, sw2, new Color[] {Color.WHITE, Color.getHSBColor(hue, 1, 1)});
        float nh = drag("h" + label, sx, mid, sw), ns = drag("s" + label, sx2, mid, sw2);
        knob(sx + sw * hue, mid);
        knob(sx2 + sw2 * hsb[1], mid);
        ui.round(x + w - 26, mid - 9, 18, 18, 6, new Color(rgb));
        if (nh < 0 && ns < 0) return rgb;
        s.changed();
        return Color.HSBtoRGB(nh >= 0 ? Math.min(0.999f, nh) : hue, ns >= 0 ? ns : Math.max(0.03f, hsb[1]), 1) & 0xffffff;
    }

    void strip(float sx, float mid, float sw, Color[] c) {
        float[] f = new float[c.length];
        for (int i = 0; i < f.length; i++) f[i] = i / (float) (f.length - 1);
        ui.g.setPaint(new java.awt.LinearGradientPaint(sx, 0, sx + sw, 0, f, c));
        ui.g.fill(new java.awt.geom.RoundRectangle2D.Float(sx, mid - 4, sw, 8, 8, 8));
    }

    float drag(String id, float sx, float mid, float sw) {
        java.awt.Composite old = ui.g.getComposite();
        ui.g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0f)); // reuse slider behaviour, draw our own strip
        float v = ui.slider("c" + id, sx, mid, sw, 0, true);
        ui.g.setComposite(old);
        return v;
    }

    void knob(float kx, float ky) { ui.round(kx - 6, ky - 8, 12, 16, 6, Color.WHITE); ui.round(kx - 4, ky - 6, 8, 12, 4, new Color(0x222625)); }

}
