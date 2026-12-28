package dev.voxle.core.ui.screens;

import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Scenes;
import dev.voxle.core.ui.Skin;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.Ui;
import java.awt.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Themes, backgrounds, GIFs, stickers, and every part of the look the player can change. */
public final class StyleScreen extends Options implements PlayerApp.Screen {
    private static final String[] TABS = {"Themes", "Background", "Stickers", "Make your own"};
    private static final int[] ACCENTS = {0xffcf4f, 0xff7a3d, 0xe8354f, 0xf0559f, 0xa06bff, 0x4f7bff, 0x2fb8e6, 0x24c08a, 0x9ad63c, 0xf2f2f2};
    private static final String[] SHAPES = {"Flat", "Outlined", "Cut-out", "Stone", "Glossy", "Text box"}, COVERS = {"Rounded", "Square", "Records"}, VEILS = {"None", "Scanlines", "Print dots", "Grain"},
        DRIFTS = {"Nothing", "Snow", "Petals", "Rain", "Stars", "Embers", "Bubbles", "Pixels", "Notes"};
    private int tab;
    private float height = 900;

    @Override public void draw(final PlayerApp p, final Ui ui, float x, float y, float w, float h) {
        on(p, ui, x + 28, Math.min(w - 56, tab == 3 ? 1100 : 1560));
        ui.text("Style", this.x, y + 50, Theme.DISPLAY, 34, Theme.TEXT, this.w);
        int hit = ui.segmented("sttab", this.x, y + 68, TABS, tab);
        if (hit >= 0) { tab = hit; ui.jumpTo("style", 0); }
        if (p.themes.edited()) {
            float bw = ui.buttonWidth("Undo my changes", null);
            if (ui.button("streset", "Undo my changes", null, this.x + this.w - bw - 8, y + 66, false)) p.themes.reset();
        }
        float top = y + 114;
        cy = top - ui.beginScroll("style", x, top, w, y + h - top, height) + 8;
        float start = cy;
        if (tab == 0) themes(); else if (tab == 1) background(); else if (tab == 2) stickers(); else make();
        height = cy - start + 40;
        ui.endScroll();
    }

    private void themes() {
        final List<Skin> all = new ArrayList<Skin>(Skin.built());
        grid(all.size(), 268, 18, 0.62f, 48, (i, tx, ty, tw) -> card(all.get(i), tx, ty, tw));
        List<Skin> mine = p.themes.own();
        if (!mine.isEmpty()) { heading("Yours"); grid(mine.size(), 268, 18, 0.62f, 48, (i, tx, ty, tw) -> card(p.themes.own().get(Math.min(i, p.themes.own().size() - 1)), tx, ty, tw)); }
        heading("Share");
        cy = ui.paragraph("A theme is one piece of text. Copy yours and send it to a friend; they paste it here. Theme files also work: put them in the themes folder.", x, cy, 14.5f, 22, Theme.MUTED, Math.min(w, 760)) + 2;
        float bx = x;
        if (ui.button("tcopy", "Copy this theme", Icons.COPY, bx, cy, true)) { p.app.platform.copy(p.themes.code()); p.app.show("Theme copied. Paste it anywhere"); }
        bx += ui.buttonWidth("Copy this theme", Icons.COPY) + 10;
        if (ui.button("tpaste", "Paste a theme", Icons.IMPORT, bx, cy, false)) p.app.show(p.themes.paste(p.app.platform.clipboard()) ? "Theme added" : "There's no theme on your clipboard");
        bx += ui.buttonWidth("Paste a theme", Icons.IMPORT) + 10;
        if (ui.button("tdir", "Open themes folder", Icons.FOLDER, bx, cy, false)) p.app.platform.openFolder(p.themes.folder().toPath());
        cy += 48;
    }

    private void card(final Skin k, float tx, float ty, float tw) {
        float th = tw * 0.62f;
        boolean on = p.themes.chosen(k), hit = pick("th" + k.id, on, tx, ty, tw, th);
        ui.banner(ui.images.theme(k), "th" + k.id, tx, ty, tw, th, 12);
        ui.text(k.name, tx + 1, ty + th + 23, Theme.DISPLAY, 17, on ? ui.accent : Theme.TEXT, tw - 40);
        ui.text(k.about, tx + 1, ty + th + 42, Theme.REGULAR, 13, Theme.MUTED, tw - 4);
        if (k.id.startsWith("file:") && ui.iconButton("tdel" + k.id, Icons.TRASH, tx + tw - 14, ty + th + 18, 15, Theme.MUTED)) { p.confirm("Delete “" + k.name + "”?", "The theme's file is removed.", "Delete", () -> p.themes.delete(k)); return; }
        if (hit) p.themes.choose(k);
    }

    private void wall(String name) { s.wallpaper = name; s.changed(); }

    private void background() {
        heading("Your own GIF or picture");
        final List<File> own = p.gifs();
        final int n = own.size() + 1;
        grid(n, 168, 14, 0.58f, 24, (i, tx, ty, tw) -> {
            float th = tw * 0.58f;
            if (i == 0) {
                boolean hit = pick("bgadd", false, tx, ty, tw, th);
                ui.round(tx, ty, tw, th, 12, Theme.HOVER);
                ui.icon(Icons.GIF, tx + tw / 2, ty + th / 2, 34, ui.accent);
                ui.centered("Add a GIF or picture", tx + tw / 2, ty + th + 19, Theme.MEDIUM, 13, Theme.TEXT, tw);
                if (hit) p.askPicture(ui, path -> { p.retry(path); s.wallpaperPath = path; wall("file"); });
                return;
            }
            File f = own.get(i - 1);
            file(f.getPath(), f.getName(), tx, ty, tw, th);
        });
        boolean listed = false;
        for (File f : own) listed |= f.getPath().equals(s.wallpaperPath);
        if (s.wallpaper.equals("file") && !listed && !s.wallpaperPath.isEmpty()) grid(1, 168, 14, 0.58f, 24, (i, tx, ty, tw) -> file(s.wallpaperPath, new File(s.wallpaperPath).getName(), tx, ty, tw, tw * 0.58f));
        String why = s.wallpaper.equals("file") ? p.problem(s.wallpaperPath) : null;
        if (why != null) { ui.text(why, x, cy + 6, Theme.MEDIUM, 14, Theme.DANGER, w); cy += 26; }
        if (ui.button("gifdir", "Open gifs folder", Icons.FOLDER, x, cy, false)) p.app.platform.openFolder(p.gifFolder().toPath());
        ui.text("Anything you put in there shows up here", x + ui.buttonWidth("Open gifs folder", Icons.FOLDER) + 14, cy + 23, Theme.REGULAR, 14, Theme.MUTED, w);
        cy += 46;

        heading("From the music");
        final String[] live = {"artist", "cover", "none"}, names = {"The artist", "The song's cover", "Plain color"};
        grid(3, 168, 14, 0.58f, 24, (i, tx, ty, tw) -> {
            float th = tw * 0.58f;
            boolean on = s.wallpaper.equals(live[i]), hit = pick("lv" + i, on, tx, ty, tw, th);
            java.awt.image.BufferedImage pic = i == 0 ? p.artistArt() : i == 1 ? p.app.artwork.get(p.app.state().track) : ui.images.flat(p.themes.now().shell);
            ui.banner(pic != null ? pic : ui.images.plain(live[i]), "lv" + i, tx, ty, tw, th, 12);
            ui.centered(names[i], tx + tw / 2, ty + th + 19, Theme.REGULAR, 13, on ? Theme.TEXT : Theme.MUTED, tw);
            if (hit) wall(live[i]);
        });
        heading("Scenes");
        final Scenes[] all = Scenes.values();
        grid(all.length, 168, 14, 0.58f, 24, (i, tx, ty, tw) -> {
            float th = tw * 0.58f;
            boolean on = s.wallpaper.equalsIgnoreCase(all[i].name()), hit = pick("sc" + i, on, tx, ty, tw, th);
            ui.banner(p.wallpapers.strip(all[i]), "sc" + i, tx, ty, tw, th, 12);
            ui.centered(all[i].label, tx + tw / 2, ty + th + 19, Theme.REGULAR, 13, on ? Theme.TEXT : Theme.MUTED, tw);
            if (hit) wall(all[i].name().toLowerCase(Locale.ROOT));
        });
        heading("How much of it shows");
        final float solid = p.themes.now().solid, v = slider("See through the panels", "Higher shows more of the background", 1 - solid, 0, 0.9f, pct(1 - solid));
        if (Math.abs(1 - v - solid) > 0.004f) p.themes.edit(k -> k.solid = 1 - v);
        s.wallpaperDim = slider("Tone it down", "Mixes in the theme's color", s.wallpaperDim, 0, 0.9f, pct(s.wallpaperDim));
        heading("Moving in front of it");
        int d = p.themes.now().drift.ordinal(), nd = chips("dr", DRIFTS, d);
        if (nd != d) p.themes.edit(k -> k.drift = Skin.Drift.values()[nd]);
    }

    private void file(String path, String name, float tx, float ty, float tw, float th) {
        boolean on = s.wallpaper.equals("file") && s.wallpaperPath.equals(path), hit = pick("fl" + path, on, tx, ty, tw, th);
        java.awt.image.BufferedImage pic = p.thumb(path);
        ui.banner(pic != null ? pic : ui.images.plain(path), "fl", tx, ty, tw, th, 12);
        ui.centered(name, tx + tw / 2, ty + th + 19, Theme.REGULAR, 13, on ? Theme.TEXT : Theme.MUTED, tw);
        if (hit) { p.retry(path); s.wallpaperPath = path; wall("file"); }
    }

    private void stickers() {
        cy = ui.paragraph("Put GIFs and pictures anywhere on the player. Click one to place it, then drag it where you like.", x, cy + 12, 15, 22, Theme.MUTED, Math.min(w, 760)) + 4;
        float bx = x;
        if (ui.button("stadd", "Add a GIF or picture", Icons.GIF, bx, cy, true)) p.askPicture(ui, path -> { p.retry(path); p.addSticker(path); });
        bx += ui.buttonWidth("Add a GIF or picture", Icons.GIF) + 10;
        if (p.stickerCount() > 0) {
            if (ui.button("starr", "Move them around", Icons.PEN, bx, cy, false)) p.arrangeStickers();
            bx += ui.buttonWidth("Move them around", Icons.PEN) + 10;
            if (ui.button("stclr", "Remove all", Icons.TRASH, bx, cy, false)) p.clearStickers();
        }
        cy += 50;
        final String[] ids = PlayerApp.builtStickers(), labels = PlayerApp.builtStickerLabels();
        heading("Ready to use");
        grid(ids.length, 130, 14, 0.9f, 24, (i, tx, ty, tw) -> sticker("builtin:" + ids[i], labels[i], tx, ty, tw));
        final List<File> own = p.gifs();
        if (own.isEmpty()) return;
        heading("From your gifs folder");
        grid(own.size(), 130, 14, 0.9f, 24, (i, tx, ty, tw) -> sticker(own.get(i).getPath(), own.get(i).getName(), tx, ty, tw));
    }

    private void sticker(String path, String name, float tx, float ty, float tw) {
        float th = tw * 0.9f;
        boolean hit = pick("sk" + path, false, tx, ty, tw, th);
        ui.round(tx, ty, tw, th, 12, Theme.RAISED);
        java.awt.image.BufferedImage i = p.thumb(path);
        if (i != null) ui.fitted(i, tx + 12, ty + 10, tw - 24, th - 20);
        ui.centered(name, tx + tw / 2, ty + th + 19, Theme.REGULAR, 13, Theme.MUTED, tw);
        if (hit) p.addSticker(path);
    }

    private void make() {
        final Skin k = p.themes.now();
        heading("Colors");
        boolean cover = toggle("Take the color from the song's cover", "Buttons and highlights change with every song", s.accentFromCover);
        s.accentFromCover = cover;
        if (!cover) {
            float mid = row("Highlight color", null), ax = x + w - 8;
            for (int i = ACCENTS.length - 1; i >= 0; i--) {
                ax -= 30;
                if (s.accent == ACCENTS[i]) ui.frame(ax - 1, mid - 15, 30, 30, 10, 2.5f, Theme.TEXT); else if (ui.hover(ax, mid - 14, 28, 28)) ui.frame(ax - 1, mid - 15, 30, 30, 10, 1.5f, Theme.MUTED);
                ui.round(ax + 4, mid - 10, 20, 20, 6, new Color(ACCENTS[i]));
                if (ui.click(ax, mid - 14, 28, 28)) { s.accent = ACCENTS[i]; s.changed(); }
                ax -= 6;
            }
            s.accent = colorRow("Any color", s.accent);
        }
        shade("Background", k.shell, (z, c) -> z.shell = c);
        shade("Panels", k.panel, (z, c) -> z.panel = c);
        shade("Text", k.text, (z, c) -> { z.text = c; z.muted = mixed(c, z.panel, 0.34f); z.faint = mixed(c, z.panel, 0.55f); });
        if (s.advanced) { shade("Menus and windows", k.surface, (z, c) -> z.surface = c); shade("Quiet text", k.muted, (z, c) -> z.muted = c); shade("Lines", k.line, (z, c) -> z.line = c); }

        heading("Shapes");
        label("Buttons and panels");
        int a = k.shape.ordinal(), b = chips("shp", SHAPES, a);
        if (a != b) p.themes.edit(z -> { z.shape = Skin.Shape.values()[b]; if (z.shape == Skin.Shape.FLAT) z.border = 0; else if (z.border < 1) z.border = z.shape == Skin.Shape.BLOCK || z.shape == Skin.Shape.BEVEL || z.shape == Skin.Shape.MENU ? 2.5f : 1.4f; });
        float r = slider("Corners", "From square to round", k.round, 0, 1.6f, pct(k.round / 1.6f));
        if (Math.abs(r - k.round) > 0.005f) p.themes.edit(z -> z.round = r < 0.04f ? 0 : r);
        if (s.advanced) { float q = slider("Line thickness", null, k.border, 0, 5, String.format(Locale.ROOT, "%.1f", k.border)); if (Math.abs(q - k.border) > 0.01f) p.themes.edit(z -> z.border = q); }
        label("Covers");
        int c0 = k.covers.ordinal(), c1 = chips("cov", COVERS, c0);
        if (c0 != c1) p.themes.edit(z -> z.covers = Skin.Covers.values()[c1]);
        label("Screen texture");
        int v0 = k.veil.ordinal(), v1 = chips("vei", VEILS, v0);
        if (v0 != v1) p.themes.edit(z -> z.veil = Skin.Veil.values()[v1]);

        heading("Fonts");
        faces("Headlines", "fd", k.display, true, (z, f) -> z.display = f);
        faces("Everything else", "fb", k.body, false, (z, f) -> z.body = f);

        heading("Layout");
        int n0 = k.nav == Skin.Nav.SIDEBAR ? 0 : 1, n1 = choice("Menu", "With names, or icons only", new String[] {"Names", "Icons"}, n0);
        if (n0 != n1) p.themes.edit(z -> z.nav = n1 == 0 ? Skin.Nav.SIDEBAR : Skin.Nav.ICONS);
        int l0 = k.right ? 1 : 0, l1 = choice("Menu side", null, new String[] {"Left", "Right"}, l0);
        if (l0 != l1) p.themes.edit(z -> z.right = l1 == 1);
        int d0 = k.docked ? 1 : 0, d1 = choice("Player bar", null, new String[] {"Floating", "Edge to edge"}, d0);
        if (d0 != d1) p.themes.edit(z -> z.docked = d1 == 1);
        boolean adv = toggle("Show advanced options", "More colors, line thickness, and extra Sky Lyrics settings", s.advanced);
        s.advanced = adv;
        cy += 12;
        if (ui.button("tsave", "Save as my theme", Icons.CHECK, x, cy, true)) p.ask(ui, "Name your theme", "Save", k.id.startsWith("file:") ? k.name : "My " + k.name, name -> p.themes.save(name.trim()));
        cy += 46;
    }

    private static int mixed(int a, int b, float t) { return Theme.mix(new Color(a), new Color(b), t).getRGB() & 0xffffff; }

    private interface Paint { void apply(Skin s, int color); }

    /** Hue, strength and brightness in one row. */
    private void shade(String label, int rgb, final Paint then) {
        float[] hsb = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        float mid = row(label, null), sw = 118, gap = 22, sx = x + w - 38 - 3 * sw - 2 * gap;
        float hue = hsb[1] < 0.02f || hsb[2] < 0.02f ? ui.anim("shue" + label, ui.anim("shue" + label, 0, 0), 0) : hsb[0];
        Color[] all = new Color[7];
        for (int i = 0; i < 7; i++) all[i] = Color.getHSBColor(i / 6f, 0.75f, 1);
        strip(sx, mid, sw, all);
        strip(sx + sw + gap, mid, sw, new Color[] {Color.getHSBColor(hue, 0, Math.max(0.25f, hsb[2])), Color.getHSBColor(hue, 1, Math.max(0.25f, hsb[2]))});
        strip(sx + 2 * (sw + gap), mid, sw, new Color[] {Color.BLACK, Color.getHSBColor(hue, hsb[1], 1)});
        float a = drag("sh" + label, sx, mid, sw), b = drag("ss" + label, sx + sw + gap, mid, sw), c = drag("sb" + label, sx + 2 * (sw + gap), mid, sw);
        knob(sx + sw * hue, mid); knob(sx + sw + gap + sw * hsb[1], mid); knob(sx + 2 * (sw + gap) + sw * hsb[2], mid);
        ui.round(x + w - 28, mid - 10, 20, 20, 6, new Color(rgb));
        ui.frame(x + w - 28, mid - 10, 20, 20, 6, 1, Theme.LINE);
        if (a < 0 && b < 0 && c < 0) return;
        final int now = Color.HSBtoRGB(a >= 0 ? Math.min(0.999f, a) : hue, b >= 0 ? b : a >= 0 ? Math.max(0.15f, hsb[1]) : hsb[1], c >= 0 ? c : Math.max(0.03f, hsb[2])) & 0xffffff;
        p.themes.edit(z -> then.apply(z, now));
    }

    private interface Face { void apply(Skin s, String face); }

    private void faces(String label, final String id, final String now, final boolean bold, final Face then) {
        label(label);
        final String[] all = Theme.faces();
        grid(all.length, 138, 10, 0, 58, (i, tx, ty, tw) -> {
            boolean on = all[i].equals(now), hit = pick(id + i, on, tx, ty, tw, 58);
            ui.round(tx, ty, tw, 58, 10, Theme.RAISED);
            ui.centered("Voxle", tx + tw / 2, ty + 27, Theme.face(all[i], bold), 18, Theme.TEXT, tw - 14);
            ui.centered(all[i], tx + tw / 2, ty + 47, Theme.REGULAR, 11.5f, Theme.MUTED, tw - 8);
            if (hit) p.themes.edit(z -> then.apply(z, all[i]));
        });
    }
}
