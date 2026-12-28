package dev.voxle.core.ui.screens;

import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.Genre;
import dev.voxle.core.ui.Cards;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Shelf;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.TrackList;
import dev.voxle.core.ui.Ui;
import java.awt.Color;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Everything about one kind of music: its biggest songs, the people who make it, and a way to be surprised. */
public final class GenreScreen implements PlayerApp.Screen {
    private Cards cards;
    private float height = 1200;

    @Override public void draw(final PlayerApp p, final Ui ui, float x, float y, float w, float h) {
        if (!(p.arg() instanceof Genre)) return;
        final Genre g = (Genre) p.arg();
        if (cards == null) cards = new Cards(p);
        p.app.catalog.load(g);
        if (!g.status.isEmpty()) ui.ambient();
        float pad = 24, cx = x + pad, cw = w - 2 * pad, off = ui.beginScroll("genre" + g.name, x, y, w, h, height), cy = y - off, start = cy;
        cy += head(p, ui, g, x, cy, w) + 24;
        if (g.songs.isEmpty()) { ui.text(g.status, cx, cy + 30, Theme.DISPLAY, 22, Theme.TEXT, cw); cy += 60; }
        else {
            if (cards.title(ui, "gs", "Most played", cx, cy + 22, true)) p.open(Shelf.of(p.app, p.app.catalog.songs(g)));
            cy += 38 + TrackList.columns(p, ui, "gs", g.songs, 5, cx, cy + 38, cw) + 28;
        }
        if (!g.artists.isEmpty()) cy += faces(p, ui, g, cx, cy, cw);
        cy += shelves(p, ui, "gp", "Playlists", g.playlists, cx, cy, cw);
        cy += shelves(p, ui, "ga", "Albums", g.albums, cx, cy, cw);
        if (!g.whole.isEmpty()) {
            cards.title(ui, "gf", "Free full songs", cx, cy + 22, false);
            cy += 38 + TrackList.columns(p, ui, "gf", g.whole, 4, cx, cy + 38, cw) + 10;
            ui.text("From smaller artists on Audius. These play right here, with your effects", cx, cy + 14, Theme.REGULAR, 12.5f, Theme.FAINT, cw);
            cy += 30;
        }
        height = cy - start + 30;
        ui.endScroll();
    }

    private float shelves(PlayerApp p, Ui ui, String id, String title, List<Catalog.Group> l, float x, float y, float w) {
        if (l.isEmpty()) return 0;
        List<Shelf> s = new ArrayList<Shelf>();
        for (Catalog.Group g : l) s.add(Shelf.of(p.app, g));
        return cards.shelves(ui, id, title, s, null, x, y, w);
    }

    /** The genre's colour, its name, and the artists people play most, in bubbles. */
    private float head(final PlayerApp p, Ui ui, final Genre g, float x, float y, float w) {
        float h = 262;
        Color paper = new Color(g.paper), ink = new Color(g.ink);
        java.awt.Shape clip = ui.g.getClip();
        ui.g.clip(Ui.shape(x, y, w, h + 30, 14));
        ui.g.setColor(paper);
        ui.g.fill(new java.awt.geom.Rectangle2D.Float(x, y, w, h));
        Random r = new Random(g.name.hashCode());
        for (int i = 0; i < 9; i++) { float q = 30 + r.nextFloat() * 120; ui.g.setColor(Theme.alpha(ink, 0.05f + 0.05f * r.nextFloat())); ui.g.fill(new Ellipse2D.Float(x + r.nextFloat() * w - q, y + r.nextFloat() * h - q, 2 * q, 2 * q)); }
        ui.g.setClip(clip);
        float size = 62;
        while (size > 30 && ui.width(g.name, Theme.DISPLAY, size) > w * 0.5f) size -= 2;
        ui.text(g.name, x + 32, y + 116, Theme.DISPLAY, size, ink, w * 0.52f);
        ui.text(g.about, x + 34, y + 148, Theme.REGULAR, 17, Theme.alpha(ink, 0.85f), w * 0.5f);
        float bx = x + 32, by = y + 178;
        final List<Track> s = g.songs;
        if (!s.isEmpty()) {
            if (ui.button("gplay", "Play the biggest", Icons.PLAY, bx, by, true)) p.app.play(s, 0, null);
            bx += ui.buttonWidth("Play the biggest", Icons.PLAY) + 10;
            if (ui.button("grand", "Surprise me", Icons.SHUFFLE, bx, by, true)) { List<Track> t = new ArrayList<Track>(s); Collections.shuffle(t); p.app.play(t, 0, null); }
        }
        float[][] at = {{0.61f, 0.52f, 74}, {0.74f, 0.32f, 52}, {0.755f, 0.76f, 44}, {0.86f, 0.55f, 66}, {0.945f, 0.27f, 38}, {0.955f, 0.82f, 34}};
        for (int i = 0; i < Math.min(at.length, g.artists.size()); i++) {
            final Catalog.Artist a = g.artists.get(i);
            float q = at[i][2], mx = x + at[i][0] * w, my = y + at[i][1] * h;
            boolean over = ui.hover(mx - q, my - q, 2 * q, 2 * q);
            float big = ui.spring("gb" + i, over ? 1.08f : 1), k = q * big;
            BufferedImage face = p.app.artwork.getUrl(a.picture);
            ui.g.setColor(ink);
            ui.g.fill(new Ellipse2D.Float(mx - k - 4, my - k - 4, 2 * k + 8, 2 * k + 8));
            ui.portrait(face, a.name, mx - k, my - k, 2 * k);
            if (over) p.hint(a.name);
            if (ui.click(mx - q, my - q, 2 * q, 2 * q)) p.open(Shelf.of(p.app, p.app.catalog.open(a)));
        }
        return h;
    }

    private float faces(PlayerApp p, Ui ui, Genre g, float x, float y, float w) {
        cards.title(ui, "gfa", "Artists", x, y + 22, false);
        int cols = Math.max(4, (int) ((w + 18) / 148));
        float side = (w - (cols - 1) * 18) / cols;
        for (int i = 0; i < Math.min(cols, g.artists.size()); i++) {
            Catalog.Artist a = g.artists.get(i);
            float ax = x + i * (side + 18), ay = y + 40;
            boolean over = ui.hover(ax, ay, side, side + 26);
            ui.portrait(p.app.artwork.getUrl(a.picture), a.name, ax, ay, side);
            if (over) ui.ring(ax, ay, side, 3, ui.accent);
            ui.centered(a.name, ax + side / 2, ay + side + 22, Theme.MEDIUM, 14, over ? ui.accent : Theme.TEXT, side);
            if (ui.click(ax, ay, side, side + 26)) p.open(Shelf.of(p.app, p.app.catalog.open(a)));
        }
        return 40 + side + 50;
    }

    // ---- the field of bubbles that leads here ----

    private static float[][] spots;
    private static float spotsW, spotsH;
    private static int packedFor;

    /** Every genre as a bubble; pointing at one makes it swell. Returns the height used. */
    static float bubbles(final PlayerApp p, Ui ui, float x, float y, float w) {
        List<Genre> all = Genre.all();
        if (spots == null || Math.abs(spotsW - w) > 1 || packedFor != Theme.skin().display.hashCode()) { packedFor = Theme.skin().display.hashCode(); pack(ui, all, w); }
        float k = Theme.skin().round;
        for (int i = 0; i < all.size(); i++) {
            final Genre g = all.get(i);
            float[] s = spots[i];
            float q = s[2], cx = x + s[0], cy = y + s[1];
            boolean over = ui.hover(cx - q, cy - q, 2 * q, 2 * q);
            float b = ui.spring("bub" + i, over ? 1.09f : 1), r = q * b;
            Color paper = new Color(g.paper), ink = new Color(g.ink);
            ui.g.setColor(paper);
            java.awt.Shape shape = k == 0 ? new java.awt.geom.Rectangle2D.Float(cx - r * 0.94f, cy - r * 0.94f, 1.88f * r, 1.88f * r) : new Ellipse2D.Float(cx - r, cy - r, 2 * r, 2 * r);
            ui.g.fill(shape);
            if (k > 0) { // light on the upper left, as on a real bubble
                ui.g.setPaint(new java.awt.RadialGradientPaint(cx - r * 0.35f, cy - r * 0.45f, r * 1.1f, new float[] {0, 1}, new Color[] {new Color(255, 255, 255, 62), new Color(255, 255, 255, 0)}));
                ui.g.fill(shape);
            }
            String[] words = g.name.contains(" + ") ? g.name.split(" (?=\\+)") : g.name.split(" ");
            float size = 26;
            for (String l : words) while (size > 11 && ui.width(l, Theme.DISPLAY, size) > q * 1.56f) size -= 1;
            size = Math.min(size, q * 0.5f) * b;
            for (int n = 0; n < words.length; n++) ui.centered(words[n], cx, cy + size * 0.36f + (n - (words.length - 1) / 2f) * size * 1.02f, Theme.DISPLAY, size, ink, 2 * r);
            if (ui.click(cx - q, cy - q, 2 * q, 2 * q)) p.open(PlayerApp.Page.GENRE, g);
        }
        return spotsH;
    }

    /** Lets the bubbles push each other apart until none overlap, once per width. */
    private static void pack(Ui ui, List<Genre> all, float w) {
        int n = all.size();
        float least = w > 1200 ? 46 : 36, most = w > 1200 ? 78 : 60;
        Random r = new Random(5);
        float[][] s = new float[n][];
        float area = 0;
        for (int i = 0; i < n; i++) { float q = i < 7 ? most * (0.86f + 0.14f * r.nextFloat()) : least + (most - least) * r.nextFloat() * 0.6f; for (String l : all.get(i).name.split(" (?=\\+)|(?<!\\+) ")) q = Math.max(q, ui.width(l, Theme.DISPLAY, w > 1200 ? 17 : 14) / 1.56f); area += Math.PI * q * q; s[i] = new float[] {0, 0, q}; }
        float h = Math.max(2 * most + 20, area / w / 0.74f);
        for (int i = 0; i < n; i++) { s[i][0] = (i * 0.618f % 1) * w; s[i][1] = r.nextFloat() * h; }
        for (int round = 0; round < 1500; round++) {
            boolean hit = false;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < i; j++) {
                    float dx = s[i][0] - s[j][0], dy = s[i][1] - s[j][1], d = (float) Math.sqrt(dx * dx + dy * dy) + 0.01f, want = s[i][2] + s[j][2] + 9;
                    if (d >= want) continue;
                    hit = true;
                    float m = (want - d) / d * 0.5f;
                    s[i][0] += dx * m; s[i][1] += dy * m; s[j][0] -= dx * m; s[j][1] -= dy * m;
                }
                float q = s[i][2] + 4;
                s[i][0] = Math.max(q, Math.min(w - q, s[i][0]));
                s[i][1] = Math.max(q, Math.min(h - q, s[i][1]));
            }
            if (!hit) break;
            if (round % 60 == 59) h += 6;
        }
        float low = 0;
        for (float[] q : s) low = Math.max(low, q[1] + q[2]);
        spots = s; spotsW = w; spotsH = low + 4;
    }
}
