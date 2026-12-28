package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import dev.voxle.core.util.Json;
import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** GIFs and pictures the player puts anywhere on the window. */
final class Stickers {
    private static final int MAX = 12;

    private static final class Item { String src; float x = 0.5f, y = 0.4f, w = 0.14f, a = 1; boolean flip; }

    private final Voxle app;
    private final Media media;
    private List<Item> items = new ArrayList<Item>();
    private String loaded;
    /** True while they can be dragged around. */
    volatile boolean arranging;
    private Item held, picked;
    private boolean sizing;
    private float dx, dy;

    Stickers(Voxle app, Media media) { this.app = app; this.media = media; }

    int count() { load(); return items.size(); }

    private void load() {
        String s = app.settings.stickers;
        if (s.equals(loaded)) return;
        loaded = s;
        List<Item> l = new ArrayList<Item>();
        try {
            Object j = Json.parse(s);
            if (j instanceof Iterable) for (Object o : (Iterable<?>) j) {
                Item i = new Item();
                i.src = Json.str(o, "src");
                if (i.src == null || l.size() >= MAX) continue;
                i.x = clamp(Json.num(o, 0.5, "x"), 0, 1); i.y = clamp(Json.num(o, 0.4, "y"), 0, 1); i.w = clamp(Json.num(o, 0.14, "w"), 0.02f, 1); i.a = clamp(Json.num(o, 1, "a"), 0.1f, 1);
                i.flip = Json.bool(o, false, "flip");
                l.add(i);
            }
        } catch (RuntimeException e) { /* unreadable: start empty */ }
        items = l;
    }

    private static float clamp(double v, float lo, float hi) { return Double.isNaN(v) ? lo : (float) Math.max(lo, Math.min(hi, v)); }

    private void save() {
        List<Object> l = new ArrayList<Object>();
        for (Item i : items) { Map<String, Object> m = new LinkedHashMap<String, Object>(); m.put("src", i.src); m.put("x", i.x); m.put("y", i.y); m.put("w", i.w); m.put("a", i.a); m.put("flip", i.flip); l.add(m); }
        app.settings.stickers = loaded = Json.write(l);
        app.settings.changed();
    }

    void add(String src) {
        load();
        if (items.size() >= MAX) { app.show("Twelve stickers is the most. Remove one first"); return; }
        Item i = new Item();
        i.src = src;
        i.x = 0.42f + items.size() % 4 * 0.06f;
        i.y = 0.4f + items.size() % 3 * 0.07f;
        items.add(i);
        picked = i;
        save();
        arranging = true;
    }

    void clear() { load(); items.clear(); save(); }

    List<Backdrop.Sticker> draw() {
        load();
        List<Backdrop.Sticker> l = new ArrayList<Backdrop.Sticker>();
        for (Item i : items) { Gif g = media.picture(i.src, 420); if (g != null) l.add(new Backdrop.Sticker(g, i.x, i.y, i.w, i.a, i.flip)); }
        return l;
    }

    /** Frames, handles and a small toolbar while the player arranges their stickers. */
    void arrange(PlayerApp p, Ui ui) {
        load();
        float bw = 0;
        String[] l = {"Flip", "Fainter", "Remove", "Done"};
        for (String t : l) bw += ui.buttonWidth(t, null) + 8;
        float w = bw + 300, x = (ui.w - w) / 2, y = 14;
        if (ui.released) { if (held != null) save(); held = null; sizing = false; }
        boolean bar = ui.my < y + 62 && ui.mx > x && ui.mx < x + w;
        Item over = null;
        for (Item i : items) {
            Gif g = media.picture(i.src, 420);
            if (g == null) continue;
            float iw = i.w * ui.w, ih = iw * g.height / g.width, ix = i.x * ui.w - iw / 2, iy = i.y * ui.h - ih / 2;
            if (ui.mx >= ix - 8 && ui.my >= iy - 8 && ui.mx < ix + iw + 12 && ui.my < iy + ih + 12) over = i;
            boolean on = i == picked;
            ui.g.setColor(on ? ui.accent : new Color(255, 255, 255, 150));
            ui.g.setStroke(new java.awt.BasicStroke(on ? 2 : 1.2f, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER, 4, new float[] {6, 5}, 0));
            ui.g.draw(new java.awt.geom.Rectangle2D.Float(ix, iy, iw, ih));
            if (on) {
                ui.g.setColor(ui.accent);
                ui.g.fill(new java.awt.geom.Rectangle2D.Float(ix + iw - 8, iy + ih - 8, 16, 16));
                if (ui.pressed && !bar && Math.abs(ui.mx - ix - iw) < 14 && Math.abs(ui.my - iy - ih) < 14) { held = i; sizing = true; }
            }
        }
        if (ui.pressed && !bar && held == null) { held = picked = over; if (over != null) { dx = over.x * ui.w - ui.mx; dy = over.y * ui.h - ui.my; } }
        if (held != null && ui.down) {
            if (sizing) held.w = clamp(2 * Math.abs(ui.mx - held.x * ui.w) / ui.w, 0.02f, 1);
            else { held.x = clamp((ui.mx + dx) / ui.w, 0, 1); held.y = clamp((ui.my + dy) / ui.h, 0, 1); }
            ui.keepMoving();
        }
        if (ui.wheel != 0 && picked != null) { picked.w = clamp(picked.w * Math.pow(1.08, ui.wheel), 0.02f, 1); save(); }
        ui.panel(x, y, w, 56, 14, Theme.SURFACE);
        ui.text(items.isEmpty() ? "No stickers yet" : "Drag to move, scroll to resize", x + 20, y + 33, Theme.MEDIUM, 14.5f, Theme.TEXT, 280);
        float bx = x + 288;
        for (int k = 0; k < 4; k++) {
            if (ui.button("sticker" + k, l[k], null, bx, y + 10, k == 3)) {
                if (k == 3) arranging = false;
                else if (picked != null) {
                    if (k == 0) picked.flip = !picked.flip; else if (k == 1) picked.a = picked.a <= 0.35f ? 1 : picked.a - 0.2f; else { items.remove(picked); picked = null; }
                    save();
                }
            }
            bx += ui.buttonWidth(l[k], null) + 8;
        }
    }
}
