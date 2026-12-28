package dev.voxle.core.ui;

import dev.voxle.core.model.Track;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cover cards, section titles and rows that page sideways. */
public final class Cards {
    public static final float GAP = 18;
    /** First visible card of each row, by row id. */
    private final Map<String, Integer> at = new HashMap<String, Integer>();
    private final PlayerApp p;

    public Cards(PlayerApp p) { this.p = p; }

    public static int columns(float w) { return Math.max(4, Math.round((w + GAP) / (172 + GAP))); }
    public static float side(float w, int cols) { return (w - (cols - 1) * GAP) / cols; }
    public static float height(float side) { return side + 52; }

    /** A clickable section title. Returns true when it was clicked. */
    public boolean title(Ui ui, String id, String text, float x, float base, boolean link) {
        float w = ui.width(text, Theme.DISPLAY, 21);
        boolean over = link && ui.hover(x, base - 20, w + 26, 28);
        ui.text(text, x, base, Theme.DISPLAY, 21, Theme.TEXT, 600);
        float a = link ? ui.anim("tt" + id, over ? 1 : 0, 16) : 0;
        if (link) ui.icon(Icons.FORWARD, x + w + 14 + 3 * a, base - 6.5f, 14, Theme.mix(Theme.FAINT, Theme.TEXT, a));
        return link && ui.click(x, base - 20, w + 26, 28);
    }

    /** One row of shelves with arrows when they don't all fit. Returns the height used, title included. */
    public float shelves(Ui ui, String id, String title, List<Shelf> all, Runnable more, float x, float y, float w) {
        int cols = columns(w);
        float side = side(w, cols);
        if (title(ui, id, title, x, y + 22, more != null) && more != null) more.run();
        int first = page(ui, id, all.size(), cols, x + w, y + 14);
        float shift = ui.anim("row" + id, first * (side + GAP), 13), top = y + 40;
        java.awt.Shape clip = ui.clip(x - 16, top - 12, w + 32, height(side) + 14);
        for (int i = 0; i < all.size(); i++) {
            float cx = x + i * (side + GAP) - shift;
            if (cx > x + w + 2 || cx + side < x - 2) continue;
            shelf(ui, id + i, all.get(i), cx, top, side);
        }
        ui.unclip(clip);
        return 40 + height(side) + 26;
    }

    /** One row of songs shown as cards. */
    public float songs(Ui ui, String id, String title, List<Track> all, Runnable more, float x, float y, float w) {
        int cols = columns(w), n = Math.min(all.size(), 40);
        float side = side(w, cols);
        if (title(ui, id, title, x, y + 22, more != null) && more != null) more.run();
        int first = page(ui, id, n, cols, x + w, y + 14);
        float shift = ui.anim("row" + id, first * (side + GAP), 13), top = y + 40;
        java.awt.Shape clip = ui.clip(x - 16, top - 12, w + 32, height(side) + 14);
        for (int i = 0; i < n; i++) {
            float cx = x + i * (side + GAP) - shift;
            if (cx > x + w + 2 || cx + side < x - 2) continue;
            Track t = all.get(i);
            if (ui.rightPressed && ui.hover(cx, top, side, height(side))) p.trackMenu(ui, t, null);
            if (card(ui, id + i, p.app.artwork.get(t), t.key(), t.title, t.artist, cx, top, side, true) > 0) p.app.play(all, i, null);
        }
        ui.unclip(clip);
        return 40 + height(side) + 26;
    }

    private int page(Ui ui, String id, int n, int cols, float right, float cy) {
        Integer v = at.get(id);
        int first = Math.max(0, Math.min(v == null ? 0 : v, n - cols));
        if (n > cols) {
            boolean l = first > 0, r = first < n - cols;
            if (ui.iconButton("rl" + id, Icons.BACK, right - 46, cy, 17, l ? Theme.TEXT : Theme.FAINT) && l) first = Math.max(0, first - cols);
            if (ui.iconButton("rr" + id, Icons.FORWARD, right - 14, cy, 17, r ? Theme.TEXT : Theme.FAINT) && r) first = Math.min(n - cols, first + cols);
        }
        at.put(id, first);
        return first;
    }

    /** Fills rows of cards from {@code y} and returns the height used. */
    public float grid(Ui ui, String id, List<Shelf> all, float x, float y, float w, float top, float bottom) {
        int cols = columns(w);
        float side = side(w, cols), row = height(side) + 16;
        for (int i = 0; i < all.size(); i++) {
            float cy = y + i / cols * row;
            if (cy > bottom || cy + row < top) continue;
            shelf(ui, id + i, all.get(i), x + i % cols * (side + GAP), cy, side);
        }
        return (all.size() + cols - 1) / cols * row;
    }

    public void shelf(Ui ui, String id, Shelf s, float x, float y, float side) {
        int hit = card(ui, id, s.cover(p.app, ui.images), s.seed(), s.title(), s.subtitle(), x, y, side, true);
        if (hit == 2) p.playShelf(s, false); else if (hit == 1) p.open(s);
    }

    /** Returns 2 when the play button was clicked, 1 for the rest of the card, otherwise 0. */
    public static int card(Ui ui, String id, BufferedImage img, String seed, String name, String sub, float x, float y, float side, boolean playable) {
        boolean over = ui.hover(x, y, side, side + 46);
        float a = ui.anim("card" + id, over ? 1 : 0, 14);
        y -= Math.round(5 * a * ui.scale) / ui.scale;
        if (a > 0.01f) { java.awt.Composite old = ui.faded(a); ui.shadow(x, y, side, side, 12); ui.opaque(old); }
        if (id.startsWith("mix")) ui.picture(img, seed, x, y, side, 12); else ui.cover(img, seed, x, y, side, 12); // mix covers are posters: their words need the corners
        if (a > 0.01f) ui.round(x, y, side, side, 12, new Color(0, 0, 0, Math.round(46 * a)));
        ui.text(name, x + 1, y + side + 21, Theme.MEDIUM, 14, Theme.TEXT, side - 2);
        ui.text(sub, x + 1, y + side + 39, Theme.REGULAR, 12.5f, Theme.MUTED, side - 2);
        float r = Math.min(20, side * 0.14f), bx = x + side - r - 10, by = y + side - r - 10 + (1 - a) * 7;
        if (playable && a > 0.05f) {
            float g = ui.anim("cardp" + id, ui.hover(bx - r, by - r, 2 * r, 2 * r) ? 1 : 0, 18) * r * 0.1f;
            ui.round(bx - r - g, by - r - g, 2 * (r + g), 2 * (r + g), r + g, Theme.alpha(ui.accent, a));
            ui.icon(Icons.PLAY, bx, by, r, Theme.alpha(ui.onAccent, a));
            if (ui.click(bx - r, by - r, 2 * r, 2 * r)) return 2;
        }
        return ui.click(x, y, side, side + 46) ? 1 : 0;
    }

    static List<Track> first(List<Track> l, int n) { return new ArrayList<Track>(l.subList(0, Math.min(n, l.size()))); }
}
