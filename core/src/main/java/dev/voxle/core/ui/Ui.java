package dev.voxle.core.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Immediate-mode toolkit used by every screen. Widgets draw themselves and report interaction in one call;
 * animation state is kept here under string ids. Used only from the UI thread.
 */
public final class Ui {
    public Graphics2D g;
    public float scale = 1, w, h;
    public final Images images = new Images();

    // Input for the current frame, in logical units.
    public float mx = -1, my = -1, pressX, pressY, wheel;
    public boolean down, pressed, released, rightPressed;
    /** While true, widgets draw but ignore input: something is open above them. */
    public boolean blocked;
    /** Id of the text field with keyboard focus, or null. */
    public String focus;
    public String typed = "";
    public boolean backspace, enter;
    private int focusUnseen;
    private String dragging;
    private boolean dragMoved;

    public Color accent = new Color(Theme.DEFAULT_ACCENT);
    /** Readable text colour on top of the accent. */
    public Color onAccent = Theme.INK;
    /** Area widgets must not react in because a floating panel covers it; null when there is none. */
    public Rectangle2D.Float covered;
    public float speed = 1;
    public double time;
    private float dt;
    private boolean moving;
    private final Map<String, float[]> anims = new HashMap<String, float[]>();
    private final Map<String, Scroller> scrollers = new HashMap<String, Scroller>();

    /** Lets the surface move a scrolling area's content onto the graphics card. */
    interface Stage {
        boolean begin(String id, Scroller s, float x, float y, float w, float h);
        void end();
    }
    Stage stage;
    /** Set by the stage: the offset to draw at. */
    float offset;
    /** Rows above or below these are not worth drawing. Valid between {@link #beginScroll} and {@link #endScroll}. */
    public float top, bottom;
    private Rectangle2D.Float clip;

    public void begin(Graphics2D g, float scale, float w, float h, float dt, float speed) {
        this.g = g;
        this.scale = scale;
        this.w = w;
        this.h = h;
        this.dt = dt;
        this.speed = speed;
        time += dt;
        moving = false;
        ambient = false;
        zones = new Glide.Zones();
        restless = new Glide.Zones();
        clip = null;
        clips.clear();
        if (pressed) { pressX = mx; pressY = my; dragMoved = false; }
        if (Math.abs(mx - pressX) + Math.abs(my - pressY) > 5) dragMoved = true;
        Images.quality(g);
    }

    /** Clears one-frame input. Returns true when something is still animating. */
    public boolean end() {
        pressed = released = rightPressed = backspace = enter = false;
        wheel = 0;
        typed = "";
        if (!down) dragging = null;
        if (focus != null && ++focusUnseen > 2) focus = null; // its field is no longer on screen
        return moving;
    }

    public void keepMoving() { moving = true; }

    private boolean ambient;
    /** Asks for more frames, but at a gentle rate that costs little. For decoration. */
    public void ambient() { ambient = true; }
    public boolean isAmbient() { return ambient; }

    /** Eases a named value towards a target. The first call jumps straight to it. */
    public float anim(String id, float target, float rate) {
        float[] v = anims.get(id);
        if (v == null) {
            if (anims.size() > 4000) anims.clear();
            anims.put(id, v = new float[] {target});
        }
        float d = target - v[0];
        if (Math.abs(d) < 0.002f * Math.max(1, Math.abs(target)) || speed <= 0) v[0] = target;
        else { v[0] += d * (1 - (float) Math.exp(-rate * speed * dt)); moving = true; }
        return v[0];
    }

    public float animFrom(String id, float from, float target, float rate) {
        if (!anims.containsKey(id)) anims.put(id, new float[] {speed <= 0 ? target : from});
        return anim(id, target, rate);
    }

    public void forget(String id) { anims.remove(id); }

    // ---- hit testing ----

    public boolean inside(float x, float y, float w, float h) {
        return mx >= x && my >= y && mx < x + w && my < y + h && (clip == null || clip.contains(mx, my)) && (covered == null || !covered.contains(mx, my));
    }

    /** Areas that change on their own, such as a moving progress bar. */
    Glide.Zones restless = new Glide.Zones();
    public void restless(float x, float y, float w, float h) { restless.add(x * scale + (staged ? scrollX : zoneX), y * scale + (staged ? scrollY : zoneY), w * scale, h * scale, 0, staged ? Glide.Zones.SCROLLS : 0); }
    /** While only part of the window is painted: that part, in pixels. */
    java.awt.Rectangle pagePart;

    /** What can be pointed at on this page, for the render thread. */
    Glide.Zones zones = new Glide.Zones();
    /** Set by the surface: how to turn units into pixels of the page or of its scrolling part. */
    float zoneX, zoneY, scrollX, scrollY;

    private void zone(float x, float y, float w, float h, boolean hot) {
        if (blocked) return;
        float r = Math.abs(w - h) < 1 && w <= 64 ? Theme.corner(w / 2, w, h) : Theme.corner(12, w, h);
        int kind = (hot ? Glide.Zones.HOT : 0) | (covered != null ? Glide.Zones.UNDER : 0);
        if (staged) { zones.add(x * scale + scrollX, y * scale + scrollY, w * scale, h * scale, r * scale, kind | Glide.Zones.SCROLLS); return; }
        if (clip != null) { float x1 = Math.min(x + w, clip.x + clip.width), y1 = Math.min(y + h, clip.y + clip.height); x = Math.max(x, clip.x); y = Math.max(y, clip.y); w = x1 - x; h = y1 - y; if (w <= 0 || h <= 0) return; }
        zones.add(x * scale + zoneX, y * scale + zoneY, w * scale, h * scale, r * scale, kind);
    }

    private final Map<String, float[]> springs = new HashMap<String, float[]>();
    /** Like {@link #anim}, but bouncy: runs a little past the target and settles. */
    public float spring(String id, float target) {
        float[] v = springs.get(id);
        if (v == null) { if (springs.size() > 1500) springs.clear(); springs.put(id, v = new float[] {target, 0}); }
        if (speed <= 0) { v[0] = target; v[1] = 0; return target; }
        for (float left = dt * speed; left > 0; left -= 0.004f) { float d = Math.min(left, 0.004f); v[1] += ((target - v[0]) * 520 - v[1] * 24) * d; v[0] += v[1] * d; }
        if (Math.abs(target - v[0]) < 0.003f * Math.max(1, Math.abs(target)) && Math.abs(v[1]) < 0.05f * Math.max(1, Math.abs(target))) { v[0] = target; v[1] = 0; } else moving = true;
        return v[0];
    }

    public boolean hover(float x, float y, float w, float h) { zone(x, y, w, h, false); return !blocked && dragging == null && inside(x, y, w, h); }

    public boolean click(float x, float y, float w, float h) {
        zone(x, y, w, h, true);
        return released && !dragMoved && !blocked && dragging == null && inside(x, y, w, h) && pressX >= x && pressY >= y && pressX < x + w && pressY < y + h;
    }

    // ---- drawing ----

    public Shape clip(float x, float y, float cw, float ch) {
        Shape old = g.getClip();
        g.clip(new Rectangle2D.Float(x, y, cw, ch));
        Rectangle2D.Float r = new Rectangle2D.Float(x, y, cw, ch);
        clips.push(clip == null ? NONE : clip);
        if (clip != null) Rectangle2D.intersect(clip, r, r);
        clip = r;
        return old;
    }

    public void unclip(Shape old) { g.setClip(old); Rectangle2D.Float c = clips.isEmpty() ? NONE : clips.pop(); clip = c == NONE ? null : c; }

    private static final Rectangle2D.Float NONE = new Rectangle2D.Float();
    private final java.util.ArrayDeque<Rectangle2D.Float> clips = new java.util.ArrayDeque<Rectangle2D.Float>();

    /** Runs following drawing at {@code a} times its opacity until {@link #opaque} is called with the result. */
    java.awt.Composite faded(float a) {
        java.awt.Composite old = g.getComposite();
        float now = old instanceof java.awt.AlphaComposite ? ((java.awt.AlphaComposite) old).getAlpha() : 1;
        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, now * a))));
        return old;
    }

    void opaque(java.awt.Composite old) { g.setComposite(old); }

    public void round(float x, float y, float w, float h, float r, Color c) {
        g.setColor(c);
        r = Theme.corner(r, w, h);
        if (r < 0.3f) g.fill(new Rectangle2D.Float(x, y, w, h)); else g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2));
    }

    /** Outline just inside a box. */
    public void frame(float x, float y, float w, float h, float r, float width, Color c) {
        if (width <= 0) return;
        java.awt.geom.Area a = new java.awt.geom.Area(shape(x, y, w, h, r));
        a.subtract(new java.awt.geom.Area(shape(x + width, y + width, w - 2 * width, h - 2 * width, Math.max(0, r - width))));
        g.setColor(c);
        g.fill(a);
    }

    public static Shape shape(float x, float y, float w, float h, float r) { r = Theme.corner(r, w, h); return r < 0.3f ? new Rectangle2D.Float(x, y, w, h) : new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2); }

    /** A surface built the way the current skin builds things: flat, outlined, raised, or with a hard shadow. */
    public void panel(float x, float y, float w, float h, float r, Color fill) {
        Skin s = Theme.skin;
        float b = s.border;
        switch (s.shape) {
            case BLOCK:
                round(x + b * 2, y + b * 2, w, h, r, Theme.LINE);
                round(x, y, w, h, r, fill);
                frame(x, y, w, h, r, b, Theme.LINE);
                break;
            case BEVEL:
                round(x, y, w, h, r, fill);
                bevel(x, y, w, h, b, false);
                break;
            case GLOSS:
                round(x, y, w, h, r, fill);
                g.setPaint(new GradientPaint(0, y, new Color(255, 255, 255, 120), 0, y + Math.min(h, 60), new Color(255, 255, 255, 0)));
                g.fill(shape(x, y, w, h, r));
                frame(x, y, w, h, r, b, Theme.LINE);
                break;
            case GUMMY:
                round(x, y, w, h, r, fill);
                g.setPaint(new GradientPaint(0, y, new Color(255, 255, 255, s.light() ? 120 : 30), 0, y + Math.min(h * 0.5f, 90), new Color(255, 255, 255, 0)));
                g.fill(shape(x + 1.5f, y + 1.5f, w - 3, h - 3, r - 1));
                break;
            case FLAT: round(x, y, w, h, r, fill); break;
            default:
                round(x, y, w, h, r, fill);
                frame(x, y, w, h, r, b, Theme.LINE);
        }
    }

    /** Lit upper left, shaded lower right. */
    private void bevel(float x, float y, float w, float h, float b, boolean in) {
        Color lit = new Color(255, 255, 255, in ? 30 : 74), dark = new Color(0, 0, 0, in ? 130 : 110);
        if (in) { Color t = lit; lit = dark; dark = t; }
        g.setColor(Theme.LINE);
        float e = Math.max(1, b * 0.6f);
        g.fill(new Rectangle2D.Float(x, y, w, e)); g.fill(new Rectangle2D.Float(x, y + h - e, w, e)); g.fill(new Rectangle2D.Float(x, y + e, e, h - 2 * e)); g.fill(new Rectangle2D.Float(x + w - e, y + e, e, h - 2 * e));
        x += e; y += e; w -= 2 * e; h -= 2 * e;
        g.setColor(lit);
        g.fill(new Rectangle2D.Float(x, y, w, b * 0.8f)); g.fill(new Rectangle2D.Float(x, y + b * 0.8f, b * 0.8f, h - b * 1.6f));
        g.setColor(dark);
        g.fill(new Rectangle2D.Float(x, y + h - b * 0.8f, w, b * 0.8f)); g.fill(new Rectangle2D.Float(x + w - b * 0.8f, y + b * 0.8f, b * 0.8f, h - b * 1.6f));
    }

    /** Rounds off a rectangular area after the fact by painting its corners in the surrounding colour. */
    public void corners(float x, float y, float w, float h, float r, Color outside) {
        java.awt.geom.Area a = new java.awt.geom.Area(new Rectangle2D.Float(x - 0.6f, y - 0.6f, w + 1.2f, h + 1.2f));
        a.subtract(new java.awt.geom.Area(new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2)));
        g.setColor(outside);
        g.fill(a);
    }

    /** Vertical fade confined to a rounded panel, so its corners stay round. */
    public void fadeIn(float px, float py, float pw, float ph, float r, float y, float h, Color top, Color bottom) {
        if (y + h <= py) return;
        java.awt.geom.Area a = new java.awt.geom.Area(shape(px, py, pw, ph, r));
        a.intersect(new java.awt.geom.Area(new Rectangle2D.Float(px, Math.max(py, y), pw, y + h - Math.max(py, y))));
        g.setPaint(new GradientPaint(0, y, top, 0, y + h, bottom));
        g.fill(a);
    }

    public void shadow(float x, float y, float w, float h, float r) { if (Theme.skin.shape == Skin.Shape.FLAT || Theme.skin.shape == Skin.Shape.GLOSS) device(images.shadow(w, h, Theme.corner(r, w, h), scale), x - 16, y - 16); }

    public void fade(float x, float y, float w, float h, Color top, Color bottom) {
        g.setPaint(new GradientPaint(0, y, top, 0, y + h, bottom));
        g.fill(new Rectangle2D.Float(x, y, w, h));
    }

    public float width(String s, Font base, float size) { return Theme.width(Theme.font(base, size, s), s); }

    /** Draws text on a baseline, shortened with an ellipsis to fit {@code maxW}. Returns its width. */
    public float text(String s, float x, float baseline, Font base, float size, Color c, float maxW) {
        if (s.isEmpty() || maxW <= 0) return 0;
        Font f = Theme.font(base, size, s);
        float tw = Theme.width(f, s);
        if (tw > maxW) {
            int lo = 0, hi = s.length();
            while (lo < hi) {
                int mid = (lo + hi + 1) / 2;
                if (Theme.width(f, s.substring(0, mid) + "…") <= maxW) lo = mid; else hi = mid - 1;
            }
            s = s.substring(0, lo).trim() + "…";
            tw = Theme.width(f, s);
        }
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, x, baseline);
        return tw;
    }

    public void centered(String s, float cx, float baseline, Font base, float size, Color c, float maxW) {
        text(s, cx - Math.min(maxW, width(s, base, size)) / 2, baseline, base, size, c, maxW);
    }

    /** Draws wrapped text and returns the baseline after the last row. */
    public float paragraph(String s, float x, float baseline, float size, float lead, Color c, float maxW) {
        for (LyricLayout.Row r : new LyricLayout(s, Theme.font(Theme.REGULAR, size, s), maxW).rows) {
            text(r.text, x, baseline, Theme.REGULAR, size, c, maxW + 2);
            baseline += lead;
        }
        return baseline;
    }

    /** Fades sideways, within a rounded box. */
    public void across(float x, float y, float w, float h, float r, Color from, Color to) {
        Shape old = g.getClip();
        g.clip(shape(x, y, w + r * 3, h, r));
        g.setPaint(new java.awt.LinearGradientPaint(x, 0, x + w, 0, new float[] {0, 0.45f, 1}, new Color[] {from, Theme.mix(from, to, 0.28f), to}));
        g.fill(new Rectangle2D.Float(x, y, w, h));
        g.setClip(old);
    }

    /** A banner that turns into a colour towards the left, for text on top of it. Prepared once. */
    public void washed(BufferedImage src, String id, float x, float y, float bw, float bh, float radius, float at, float part, Color from) {
        int pw = Math.round(bw * scale), ph = Math.round(bh * scale);
        float r = Theme.corner(radius, bw, bh) * scale;
        device(images.washed(images.banner(src, id + at, pw, ph, r, at), pw * part, from), x, y);
    }

    /** A square picture that keeps its shape even in themes that show covers as records. */
    public void picture(BufferedImage art, String seed, float x, float y, float side, float radius) { device(images.rounded(art, seed, Math.max(1, Math.round(side * scale)), Theme.corner(radius, side, side) * scale), x, y); }

    /** Draws a picture as large as fits a box, keeping its shape. */
    public void fitted(BufferedImage i, float x, float y, float w, float h) {
        float k = Math.min(w / i.getWidth(), h / i.getHeight()), iw = i.getWidth() * k, ih = i.getHeight() * k;
        g.drawImage(i, new AffineTransform(k, 0, 0, k, x + (w - iw) / 2, y + (h - ih) / 2), null);
    }

    /** Somebody's picture: round, except in themes that have no curves. */
    public void portrait(BufferedImage i, String seed, float x, float y, float side) {
        boolean square = Theme.skin.round == 0;
        device(images.rounded(i, seed, Math.max(1, Math.round(side * scale)), square ? 0 : side * scale / 2), x, y);
        if (i == null && side > 60) icon(Icons.PERSON, x + side / 2, y + side / 2, side * 0.42f, new Color(255, 255, 255, 150));
        if (square && Theme.skin.border > 0) frame(x, y, side, side, 0, Theme.skin.border, Theme.LINE);
    }

    public void ring(float x, float y, float side, float t, Color c) {
        g.setColor(c);
        g.setStroke(new java.awt.BasicStroke(t));
        g.draw(Theme.skin.round == 0 ? new Rectangle2D.Float(x, y, side, side) : new java.awt.geom.Ellipse2D.Float(x, y, side, side));
    }

    public void icon(Icons i, float cx, float cy, float size, Color c) { i.draw(g, cx, cy, size, c); }

    /** Draws an image prepared at device resolution without resampling it. */
    public void device(BufferedImage i, float x, float y) {
        AffineTransform t = g.getTransform();
        double[] p = {x, y};
        t.transform(p, 0, p, 0, 1);
        g.setTransform(new AffineTransform());
        g.drawImage(i, (int) Math.round(p[0]), (int) Math.round(p[1]), null);
        g.setTransform(t);
    }

    /** The picture {@link #g} paints on while the window itself is being drawn, set by the surface. */
    BufferedImage page;

    /** Copies a prepared image over the window without blending, which is several times faster. */
    void replace(BufferedImage i) {
        if (page != null) { AffineTransform t = g.getTransform(); int px = (int) Math.round(t.getTranslateX()), py = (int) Math.round(t.getTranslateY()); if (pagePart != null) Fast.copy(i, page, px, py, pagePart); else Fast.copy(i, page, px, py); return; }
        java.awt.Composite c = g.getComposite();
        g.setComposite(java.awt.AlphaComposite.Src);
        device(i, 0, 0);
        g.setComposite(c);
    }

    public void cover(BufferedImage art, String seed, float x, float y, float side, float radius) {
        boolean record = Theme.skin.covers == Skin.Covers.RECORD && side > 32;
        device(images.rounded(art, seed, Math.max(1, Math.round(side * scale)), record ? -1 : Theme.skin.covers == Skin.Covers.SQUARE ? 0 : Theme.corner(radius, side, side) * scale), x, y);
    }

    public void tilted(BufferedImage art, String seed, float cx, float cy, float side, float radius, float degrees) {
        BufferedImage i = images.tilted(art, seed, Math.max(1, Math.round(side * scale)), Theme.skin.covers == Skin.Covers.RECORD ? -1 : Theme.corner(radius, side, side) * scale, degrees);
        device(i, cx - i.getWidth() / scale / 2, cy - i.getHeight() / scale / 2);
    }

    public void banner(BufferedImage src, String id, float x, float y, float bw, float bh, float radius) {
        device(images.banner(src, id, Math.round(bw * scale), Math.round(bh * scale), Theme.corner(radius, bw, bh) * scale), x, y);
    }

    /** A banner whose crop favours a height: 0 keeps the top, 1 the bottom. */
    public void banner(BufferedImage src, String id, float x, float y, float bw, float bh, float radius, float at) {
        device(images.banner(src, id + at, Math.round(bw * scale), Math.round(bh * scale), Theme.corner(radius, bw, bh) * scale, at), x, y);
    }

    /** The artist across the left of the window, fading into the theme's colour where lyrics stand. */
    void stage(BufferedImage face, BufferedImage art, String seed, boolean solidNow) {
        BufferedImage i = images.stage(face, Math.round(w * scale), Math.round(h * scale), Theme.corner(18, w, h) * scale);
        if (solidNow) replace(i); else device(i, 0, 0);
    }

    public void backdrop(BufferedImage art, String seed, float x, float y, float bw, float bh, float radius) {
        device(images.backdrop(art, seed, Math.round(bw * scale), Math.round(bh * scale), Theme.corner(radius, bw, bh) * scale, null), x, y);
    }

    /** A backdrop for the whole window. Once nothing shows through it, it is copied instead of blended. */
    void windowBackdrop(BufferedImage art, String seed, float radius, boolean solid) {
        BufferedImage i = images.backdrop(art, seed, Math.round(w * scale), Math.round(h * scale), Theme.corner(radius, w, h) * scale, null);
        if (solid) replace(i); else device(i, 0, 0);
    }

    // ---- widgets ----

    public boolean iconButton(String id, Icons i, float cx, float cy, float size, Color c) {
        float r = size * 0.92f;
        boolean over = hover(cx - r, cy - r, 2 * r, 2 * r);
        float a = anim("ib" + id, over ? 1 : 0, 16);
        if (a > 0.01f) round(cx - r, cy - r, 2 * r, 2 * r, r, Theme.veil(Math.round(28 * a)));
        icon(i, cx, cy, size * (over && down ? 0.92f : 1), Theme.mix(c, Theme.TEXT, a * (c == Theme.MUTED ? 1 : 0)));
        return click(cx - r, cy - r, 2 * r, 2 * r);
    }

    /** Set while drawing on the bare wallpaper: controls then bring their own background. */
    boolean solid;

    /** Square icon button with a background of its own. */
    boolean boxButton(String id, Icons i, float x, float cy, boolean enabled) {
        boolean over = enabled && hover(x, cy - 18, 36, 36);
        float a = anim("bb" + id, over ? 1 : 0, 16);
        if (solid) round(x, cy - 18, 36, 36, 10, Theme.alpha(Theme.PANEL, 0.88f));
        if (a > 0.01f) round(x, cy - 18, 36, 36, 10, Theme.alpha(Theme.HOVER, a));
        icon(i, x + 18, cy, 17, enabled ? Theme.mix(Theme.MUTED, Theme.TEXT, a) : Theme.alpha(Theme.FAINT, 0.6f));
        return enabled && click(x, cy - 18, 36, 36);
    }

    /** A button stretched to a given width. */
    boolean wideButton(String id, String label, Icons icon, float x, float y, float w) {
        stretch = w;
        boolean hit = button(id, label, icon, x, y, true);
        stretch = 0;
        return hit;
    }
    private float stretch;

    public float buttonWidth(String label, Icons icon) { return width(label, Theme.MEDIUM, 14) + (icon == null ? 32 : 54); }

    public boolean button(String id, String label, Icons icon, float x, float y, boolean primary) {
        float own = buttonWidth(label, icon), bw = stretch > 0 ? stretch : own, bh = 36, ix = x + (bw - own) / 2;
        float a = anim("b" + id, hover(x, y, bw, bh) ? 1 : 0, 16), press = spring("bp" + id, down && hover(x, y, bw, bh) ? 1 : 0);
        AffineTransform before = g.getTransform();
        if (Math.abs(press) > 0.01f) { g.translate(x + bw / 2, y + bh / 2); g.scale(1 - 0.05 * press, 1 - 0.09 * press); g.translate(-x - bw / 2, -y - bh / 2); }
        Skin k = Theme.skin;
        Color bg = primary ? Theme.mix(accent, k.light() ? Color.BLACK : Color.WHITE, a * (k.light() ? 0.14f : 0.35f)) : Theme.mix(Theme.RAISED, Theme.HOVER, a);
        Color fg = primary ? onAccent : Theme.TEXT;
        switch (k.shape) {
            case MENU: // a text box choice: a cursor appears beside the one you're about to pick
                round(x, y, bw, bh, 0, Theme.SURFACE);
                frame(x, y, bw, bh, 0, a > 0.4f || primary ? 3 : 2, a > 0.4f || primary ? accent : Theme.LINE);
                fg = a > 0.4f || primary ? accent : Theme.TEXT;
                break;
            case OUTLINE:
                round(x, y, bw, bh, 10, primary ? bg : Theme.alpha(Theme.LINE, 0.12f + 0.3f * a));
                if (!primary) frame(x, y, bw, bh, 10, Math.max(1, k.border), Theme.mix(Theme.LINE, accent, a));
                break;
            case BLOCK:
                float push = 3 - 1.5f * a;
                round(x + push, y + push, bw, bh, 8, Theme.LINE);
                round(x, y, bw, bh, 8, primary ? bg : Theme.mix(Theme.SURFACE, accent, a * 0.18f));
                frame(x, y, bw, bh, 8, k.border * 0.85f, Theme.LINE);
                break;
            case BEVEL:
                round(x, y, bw, bh, 0, primary ? accent : Theme.mix(new Color(0x8a8a8a), Color.WHITE, 0.2f * a));
                bevel(x, y, bw, bh, 2.6f, false);
                fg = primary ? onAccent : Color.WHITE;
                break;
            case GLOSS:
                Color low = primary ? bg : Theme.mix(Theme.SURFACE, Theme.LINE, 0.55f);
                g.setPaint(new GradientPaint(0, y, primary ? Theme.mix(bg, Color.WHITE, 0.6f) : Color.WHITE, 0, y + bh, low));
                g.fill(shape(x, y, bw, bh, 18));
                g.setPaint(new GradientPaint(0, y, new Color(255, 255, 255, 170), 0, y + bh * 0.52f, new Color(255, 255, 255, 40)));
                g.fill(shape(x + 2, y + 1.5f, bw - 4, bh * 0.46f, 16));
                frame(x, y, bw, bh, 18, 1.2f, primary ? Theme.mix(bg, Color.BLACK, 0.25f) : Theme.LINE);
                break;
            case GUMMY: // soft and thick, pressed in when clicked
                float deep = 4 * (1 - Math.max(0, press) * 0.8f);
                Color low2 = primary ? Theme.mix(bg, k.light() ? new Color(k.shell) : Color.BLACK, 0.3f) : Theme.veil(k.light() ? 34 : 30);
                if (primary) round(x, y + 4, bw, bh, 18, low2);
                AffineTransform sunk = g.getTransform();
                g.translate(0, 4 - deep);
                round(x, y, bw, bh, 18, bg);
                g.setPaint(new GradientPaint(0, y, new Color(255, 255, 255, primary ? 105 : 26), 0, y + bh * 0.55f, new Color(255, 255, 255, 0)));
                g.fill(shape(x + 3, y + 2, bw - 6, bh * 0.5f, 16));
                if (icon != null) icon(icon, ix + 22, y + bh / 2, 17, fg);
                text(label, ix + (icon == null ? 16 : 38), y + 23, Theme.MEDIUM, 14, fg, bw);
                g.setTransform(sunk);
                g.setTransform(before);
                return click(x, y, bw, bh);
            default: round(x, y, bw, bh, 10, bg);
        }
        if (icon != null) icon(icon, ix + 22, y + bh / 2, 17, fg);
        text(label, ix + (icon == null ? 16 : 38), y + 23, Theme.MEDIUM, 14, fg, bw);
        g.setTransform(before);
        return click(x, y, bw, bh);
    }

    /** Seconds since the last frame, at the chosen animation speed. */
    float step() { return dt * speed; }

    /** Small outlined label such as FLAC. Returns its width. */
    public float badge(String s, float x, float y, boolean strong) {
        float bw = width(s, Theme.BOLD, 8.5f) + 9;
        round(x, y, bw, 13, 4, strong ? Theme.alpha(accent, 0.24f) : Theme.RAISED);
        text(s, x + 4.5f, y + 9.6f, Theme.BOLD, 8.5f, strong ? Theme.skin.light() ? Theme.mix(accent, Color.BLACK, 0.35f) : Theme.mix(accent, Color.WHITE, 0.35f) : Theme.MUTED, bw);
        return bw;
    }

    public float chipWidth(String s) { return width(s, Theme.MEDIUM, 12.5f) + 22; }

    public boolean chip(String id, String label, float x, float y, float cw, boolean on) {
        float a = anim("ch" + id, on ? 1 : hover(x, y, cw, 28) ? 0.35f : 0, 18);
        round(x, y, cw, 28, 8, on ? Theme.mix(Theme.RAISED, accent, a) : Theme.mix(Theme.RAISED, Theme.HOVER, a * 2.5f));
        centered(label, x + cw / 2, y + 18.4f, Theme.MEDIUM, 12.5f, on ? onAccent : Theme.TEXT, cw - 8);
        return click(x, y, cw, 28);
    }

    /** A tuning dial: ticks slide under a fixed pointer while dragging. Returns the value. */
    public float dial(String id, float x, float cy, float w, float value, float lo, float hi, float perTick) {
        String key = "dial" + id;
        if (pressed && !blocked && dragging == null && inside(x, cy - 14, w, 28)) { dragging = key; dialX = mx; dialFrom = value; }
        boolean drag = key.equals(dragging);
        if (drag) value = Math.max(lo, Math.min(hi, dialFrom - (mx - dialX) / 8 * perTick));
        float shown = drag ? value : anim(key, value, 18);
        if (drag) anims.put(key, new float[] {value});
        float mid = x + w / 2;
        int from = (int) Math.floor((shown / perTick) - w / 16) - 1, to = (int) Math.ceil(shown / perTick + w / 16) + 1;
        for (int t = from; t <= to; t++) {
            float v = t * perTick, tx = mid + (t - shown / perTick) * 8;
            if (v < lo - perTick * 0.01f || v > hi + perTick * 0.01f || tx < x || tx > x + w) continue;
            float f = 1 - Math.abs(tx - mid) / (w / 2);
            boolean major = t % 5 == 0;
            float h = major ? 15 : 9;
            round(tx - 0.9f, cy - h / 2, 1.8f, h, 0.9f, Theme.veil(Math.round(255 * f * (major ? 0.62f : 0.34f))));
        }
        round(mid - 1.4f, cy - 13, 2.8f, 26, 1.4f, accent);
        return value;
    }

    private float dialX, dialFrom;

    /** Vertical equalizer fader. Returns the new value. */
    public float fader(String id, float cx, float y, float h, float value, float range, boolean on) {
        String key = "fader" + id;
        boolean over = inside(cx - 12, y - 8, 24, h + 16);
        if (pressed && !blocked && dragging == null && over) dragging = key;
        boolean drag = key.equals(dragging);
        if (drag) { value = Math.max(-range, Math.min(range, (0.5f - (my - y) / h) * 2 * range)); if (Math.abs(value) < 0.4f) value = 0; }
        float s = drag ? value : anim(key, value, 16);
        if (drag) anims.put(key, new float[] {value});
        float ky = y + h / 2 - s / range * h / 2;
        round(cx - 1.5f, y, 3, h, 1.5f, Theme.veil(34));
        Color c = on ? accent : Theme.FAINT;
        round(cx - 1.5f, Math.min(ky, y + h / 2), 3, Math.abs(ky - y - h / 2), 1.5f, c);
        round(cx - 7, ky - 4.5f, 14, 9, 4.5f, over && !blocked || drag ? Theme.TEXT : on ? Theme.mix(accent, Theme.TEXT, 0.4f) : Theme.MUTED);
        return value;
    }

    /** Horizontal slider. Returns the new value while dragging, or -1 when untouched. */
    public float slider(String id, float x, float cy, float sw, float value, boolean enabled) {
        boolean over = enabled && (hover(x - 6, cy - 11, sw + 12, 22) || id.equals(dragging));
        if (pressed && enabled && !blocked && dragging == null && inside(x - 6, cy - 11, sw + 12, 22)) dragging = id;
        boolean drag = id.equals(dragging);
        if (drag) value = Math.max(0, Math.min(1, (mx - x) / sw));
        float a = anim("s" + id, over ? 1 : 0, 16);
        float t = 4 + a * 1.5f;
        round(x, cy - t / 2, sw, t, t / 2, Theme.veil(46));
        if (value > 0) round(x, cy - t / 2, Math.max(t, sw * value), t, t / 2, enabled ? accent : Theme.FAINT);
        float big = spring("sk" + id, over ? drag ? 1.3f : 1 : 0);
        if (big > 0.02f) round(x + sw * value - 6 * big, cy - 6 * big, 12 * big, 12 * big, 6 * big, Theme.TEXT);
        return drag ? value : -1;
    }

    public boolean isDragging(String id) { return id.equals(dragging); }
    /** True on the frame a drag that began on {@code id} ends. */
    public boolean dropped(String id) { return released && id.equals(dragging); }

    public boolean toggle(String id, float x, float cy, boolean on) {
        float q = spring("t" + id, on ? 1 : 0), a = Math.max(0, Math.min(1, q)), fat = 1 + 1.4f * Math.abs(q - (on ? 1 : 0)) * (1 - Math.abs(2 * a - 1)); // the knob stretches on its way
        round(x, cy - 11, 40, 22, 11, Theme.mix(Theme.HOVER, accent, a));
        float kw = 16 * Math.min(1.5f, fat), kx = Math.max(x + 2, Math.min(x + 38 - kw, x + 3 + q * 18 - (kw - 16) / 2));
        round(kx, cy - 8, kw, 16, 8, Theme.mix(Theme.MUTED, onAccent, a));
        return click(x, cy - 14, 40, 28);
    }

    public float segmentedWidth(String[] labels) {
        float t = 6;
        for (String l : labels) t += width(l, Theme.MEDIUM, 13) + 26;
        return t;
    }

    /** Row of exclusive choices. Returns the clicked index or -1. */
    public int segmented(String id, float x, float y, String[] labels, int selected) {
        if (solid) round(x, y, segmentedWidth(labels), 32, 10, Theme.alpha(Theme.PANEL, 0.88f));
        round(x, y, segmentedWidth(labels), 32, 10, Theme.RAISED);
        float at = x + 3;
        int hit = -1;
        float[] xs = new float[labels.length + 1];
        for (int i = 0; i < labels.length; i++) { xs[i] = at; at += width(labels[i], Theme.MEDIUM, 13) + 26; }
        xs[labels.length] = at;
        if (selected >= 0) {
            float sx = Math.max(3, spring("sx" + id, xs[selected] - x)), sw = Math.min(at - x - sx, spring("sw" + id, xs[selected + 1] - xs[selected]));
            round(x + sx, y + 3, sw, 26, 8, accent);
        }
        for (int i = 0; i < labels.length; i++) {
            float iw = xs[i + 1] - xs[i];
            boolean over = hover(xs[i], y, iw, 32);
            text(labels[i], xs[i] + 13, y + 20.5f, Theme.MEDIUM, 13, i == selected ? onAccent : over ? Theme.TEXT : Theme.MUTED, iw);
            if (click(xs[i], y, iw, 32)) hit = i;
        }
        return hit;
    }

    /** Single-line text field. Returns the edited value. */
    public String field(String id, String value, String placeholder, float x, float y, float fw, float fh, Icons icon) { return field(id, value, placeholder, x, y, fw, fh, icon, 15); }

    /** A field whose content is hidden while it isn't being edited. */
    public String secret(String id, String value, String placeholder, float x, float y, float fw, float fh) {
        if (id.equals(focus) || value.isEmpty()) return field(id, value, placeholder, x, y, fw, fh, null);
        String mask = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022" + value.substring(Math.max(0, value.length() - 4));
        field(id, mask, placeholder, x, y, fw, fh, null);
        return value;
    }

    public String field(String id, String value, String placeholder, float x, float y, float fw, float fh, Icons icon, float size) {
        boolean focused = id.equals(focus);
        if (focused) focusUnseen = 0;
        if (pressed && !blocked) {
            if (inside(x, y, fw, fh)) { focus = id; focused = true; }
            else if (focused) { focus = null; focused = false; }
        }
        float a = anim("f" + id, focused ? 1 : 0, 16);
        if (solid) round(x, y, fw, fh, Math.min(12, fh / 3.2f), Theme.alpha(Theme.PANEL, 0.88f));
        round(x, y, fw, fh, Math.min(12, fh / 3.2f), Theme.mix(Theme.RAISED, Theme.HOVER, a));
        if (Theme.skin.border > 0) frame(x, y, fw, fh, Math.min(12, fh / 3.2f), Math.max(1, Theme.skin.border * 0.7f), Theme.mix(Theme.LINE, accent, a));
        if (focused && !blocked) {
            if (backspace && !value.isEmpty()) value = value.substring(0, value.offsetByCodePoints(value.length(), -1));
            value += typed;
            if (value.length() > 400) value = value.substring(0, 400);
        }
        float tx = x + 14;
        if (icon != null) { icon(icon, x + 22, y + fh / 2, 18, Theme.MUTED); tx = x + 42; }
        float max = x + fw - 14 - tx;
        String shown = value;
        while (shown.length() > 1 && width(shown, Theme.REGULAR, size) > max) shown = shown.substring(1); // keep the end visible
        float base = y + fh / 2 + 5.3f;
        if (value.isEmpty()) text(placeholder, tx, base, Theme.REGULAR, size, Theme.FAINT, max);
        else text(shown, tx, base, Theme.REGULAR, size, Theme.TEXT, max + 2);
        if (focused && time % 1.06 < 0.53) round(tx + (value.isEmpty() ? 0 : width(shown, Theme.REGULAR, size)) + 1.5f, y + fh / 2 - 9, 1.6f, 18, 0.8f, accent);
        return value;
    }

    Scroller scroller(String id) { Scroller s = scrollers.get(id); if (s == null) scrollers.put(id, s = new Scroller()); return s; }

    private Scroller range(String id, float x, float y, float sw, float sh, float content) {
        Scroller s = scroller(id);
        s.max = Math.max(0, content - sh);
        if (wheel != 0 && !blocked && inside(x, y, sw, sh)) s.by(-wheel * 104);
        float barH = Math.max(36, sh * sh / Math.max(content, 1));
        String drag = "scroll" + id;
        if (s.max > 0 && pressed && !blocked && dragging == null && inside(x + sw - 12, y, 12, sh)) dragging = drag;
        if (drag.equals(dragging)) s.to((my - y - barH / 2) / (sh - barH) * s.max);
        return s;
    }

    /** Smooth vertical scrolling. Returns the current offset; the caller draws content shifted up by it. */
    public float scroll(String id, float x, float y, float sw, float sh, float content) {
        Scroller s = range(id, x, y, sw, sh, content);
        s.step(dt, speed);
        if (s.moving()) moving = true;
        float off = Math.round(s.pos * scale) / scale, barH = Math.max(36, sh * sh / Math.max(content, 1)); // whole screen pixels, so text and covers move as one
        if (s.max > 0) {
            float a = anim("sb" + id, inside(x, y, sw, sh) || ("scroll" + id).equals(dragging) ? 1 : 0.35f, 8);
            round(x + sw - 7, y + off / s.max * (sh - barH), 4, barH, 2, Theme.veil(Math.round(66 * a)));
        }
        return off;
    }

    private java.awt.Shape scrollClip;
    private boolean staged;

    /**
     * Starts a page's scrolling content: clips it, and where possible hands it to the graphics card. Draw at
     * {@code y - result}, then call {@link #endScroll}. Only one such area may be open at a time.
     */
    public float beginScroll(String id, float x, float y, float sw, float sh, float content) {
        Scroller s = range(id, x, y, sw, sh, content);
        staged = stage != null && stage.begin(id, s, x, y, sw, sh);
        if (staged) {
            Rectangle2D.Float r = new Rectangle2D.Float(x, y, sw, sh);
            clips.push(clip == null ? NONE : clip);
            if (clip != null) Rectangle2D.intersect(clip, r, r);
            clip = r;
            return offset;
        }
        scrollClip = clip(x, y, sw, sh);
        top = y;
        bottom = y + sh;
        s.step(dt, speed);
        if (s.moving()) moving = true;
        return Math.round(s.pos * scale) / scale;
    }

    public void endScroll() {
        if (!staged) { unclip(scrollClip); return; }
        staged = false;
        Rectangle2D.Float c = clips.pop();
        clip = c == NONE ? null : c;
        stage.end();
    }

    public void scrollTo(String id, float v) { Scroller s = scroller(id); s.target = Math.max(0, v); s.moves++; }
    public void jumpTo(String id, float v) { scroller(id).jump(v); }

    static String time(double ms) {
        long s = Math.max(0, (long) (ms / 1000));
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }
}
