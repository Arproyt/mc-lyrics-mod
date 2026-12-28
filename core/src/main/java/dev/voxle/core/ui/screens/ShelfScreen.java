package dev.voxle.core.ui.screens;

import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Shelf;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.TrackList;
import dev.voxle.core.ui.Ui;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One playlist, album, mix or other collection. */
public final class ShelfScreen implements PlayerApp.Screen {
    private String filter = "", seen = "";

    @Override public void draw(final PlayerApp p, final Ui ui, float x, float y, float w, float h) {
        final Shelf s = (Shelf) p.arg();
        if (!s.id.equals(seen)) { seen = s.id; filter = ""; ui.jumpTo("shelf", 0); }
        if (s.id.startsWith("pl:") && s.playlist() == null) { p.leave(); return; }
        List<Track> all = s.tracks(), t = all;
        String q = filter.trim().toLowerCase(Locale.ROOT);
        if (!q.isEmpty()) { t = new ArrayList<Track>(); for (Track k : all) if ((k.title + " " + k.artist + " " + k.album).toLowerCase(Locale.ROOT).contains(q)) t.add(k); }
        float pad = 30, cx = x + pad, cw = w - 2 * pad, head = 306;
        BufferedImage cover = s.cover(p.app, ui.images);
        int tint = s.tile() != null ? s.tile()[0] : cover == null ? p.app.settings.accent : Theme.accentOf(cover);
        float off = ui.beginScroll("shelf", x, y, w, h, head + Math.max(3, t.size()) * TrackList.ROW + 24), cy = y - off;
        // Once the big header has scrolled away, a small one takes its place.
        float bar = Math.max(0, Math.min(1, (off - 210) / 40)) * 60;
        ui.fadeIn(x, cy, w, 340, 14, cy, 300, Theme.alpha(new Color(tint), 0.5f), Theme.alpha(new Color(tint), 0));
        float side = 206;
        ui.shadow(cx, cy + 34, side, side, 16);
        ui.cover(cover, s.seed(), cx, cy + 34, side, 16);
        float tx = cx + side + 30, tw = cw - side - 30;
        if (Catalog.sample(all.isEmpty() ? null : all.get(all.size() - 1)) && p.app.wholeSongs() == null) ui.text("Online songs play as 30-second samples. Set up whole songs in Settings", tx, cy + 146 + size(ui, s, tw) * 0.86f, Theme.REGULAR, 13, Theme.MUTED, tw);
        ui.text(s.kind(), tx, cy + 88, Theme.MEDIUM, 14, Theme.alpha(Theme.TEXT, 0.75f), tw);
        float size = size(ui, s, tw);
        ui.text(s.title(), tx - 2, cy + 100 + size * 0.86f, Theme.DISPLAY, size, Theme.TEXT, tw);
        long ms = 0;
        for (Track k : all) ms += k.durationMs;
        String meta = Shelf.songs(all.size()) + (ms > 0 ? ", " + length(ms) : "");
        ui.text(all.isEmpty() ? "" : meta, tx, cy + 124 + size * 0.86f, Theme.REGULAR, 14.5f, Theme.alpha(Theme.TEXT, 0.7f), tw);

        float bx = tx, by = cy + 214;
        if (!all.isEmpty()) {
            if (ui.button("shp", "Play", Icons.PLAY, bx, by, true)) p.app.play(t.isEmpty() ? all : t, 0, q.isEmpty() ? s.context() : null);
            bx += ui.buttonWidth("Play", Icons.PLAY) + 8;
            if (ui.button("shs", "Shuffle", Icons.SHUFFLE, bx, by, false)) p.playShelf(s, true);
            bx += ui.buttonWidth("Shuffle", Icons.SHUFFLE) + 8;
        }
        if (s.group() != null && !all.isEmpty()) {
            if (ui.button("shsave", "Save to library", Icons.PLUS, bx, by, false)) p.app.saveGroup(s.group());
            bx += ui.buttonWidth("Save to library", Icons.PLUS) + 8;
        }
        if (s.youtube() != null && all.isEmpty() && !p.app.youtube.hasKey()) {
            if (ui.button("shread", "Read songs", Icons.IMPORT, bx, by, true)) p.app.youtube.read(s.youtube());
            bx += ui.buttonWidth("Read songs", Icons.IMPORT) + 8;
        }
        if (s.id.equals("fixed:DEVICE")) {
            if (ui.button("sha", "Add folder", Icons.PLUS, bx, by, all.isEmpty())) p.askFolder(ui);
            bx += ui.buttonWidth("Add folder", Icons.PLUS) + 8;
        }
        if (s.playlist() != null || s.id.startsWith("yt:") || s.id.startsWith("sp:") && p.app.spotify.linked(s.id.substring(3))) { if (ui.iconButton("shm", Icons.MORE, bx + 20, by + 18, 20, Theme.TEXT)) menu(p, ui, s); }
        if (all.size() > 5) {
            String f = ui.field("shf", filter, "Find in here", cx + cw - 220, by, 220, 36, Icons.SEARCH, 14);
            if (!f.equals(filter)) filter = f;
        }
        cy += head - 36;
        if (t.isEmpty()) ui.paragraph(all.isEmpty() ? s.empty() : "No song here matches “" + filter.trim() + "”", cx, cy + 40, 16, 24, Theme.MUTED, Math.min(640, cw));
        TrackList.draw(p, ui, "sh", t, q.isEmpty() ? s.playlist() : null, q.isEmpty() ? s.context() : null, cx - 10, cy, cw + 14, ui.top, ui.bottom);
        ui.endScroll();
        if (bar <= 0) return;
        ui.fadeIn(x, y, w, h, 14, y, bar, Theme.mix(Theme.SURFACE, new Color(tint), 0.3f), Theme.mix(Theme.SURFACE, new Color(tint), 0.3f));
        ui.round(x, y + bar - 1, w, 1, 0, Theme.veil(40));
        if (bar < 60) return;
        ui.cover(cover, s.seed(), cx, y + 10, 40, 8);
        ui.text(s.title(), cx + 54, y + 36, Theme.BOLD, 18, Theme.TEXT, cw - 330);
        float sb = cx + cw - ui.buttonWidth("Play", Icons.PLAY), ss = sb - ui.buttonWidth("Shuffle", Icons.SHUFFLE) - 8;
        if (!all.isEmpty() && ui.button("stp", "Play", Icons.PLAY, sb, y + 12, true)) p.app.play(t.isEmpty() ? all : t, 0, q.isEmpty() ? s.context() : null);
        if (!all.isEmpty() && ui.button("sts", "Shuffle", Icons.SHUFFLE, ss, y + 12, false)) p.playShelf(s, true);
    }

    private static float size(Ui ui, Shelf s, float tw) { float z = 52; while (z > 28 && ui.width(s.title(), Theme.DISPLAY, z) > tw) z -= 2; return z; }

    static String length(long ms) {
        long m = Math.max(1, Math.round(ms / 60000.0));
        return m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " min";
    }

    private void menu(final PlayerApp p, final Ui ui, final Shelf s) {
        List<PlayerApp.MenuItem> m = new ArrayList<PlayerApp.MenuItem>();
        final Playlist l = s.playlist();
        if (l != null) {
            m.add(new PlayerApp.MenuItem(Icons.PEN, "Rename", () -> p.ask(ui, "Rename playlist", "Rename", l.name, n -> p.app.library.renamePlaylist(l.id, n))));
            m.add(new PlayerApp.MenuItem(Icons.TRASH, "Delete playlist", () -> p.confirm("Delete “" + l.name + "”?", "Your music files stay where they are.", "Delete", () -> p.app.library.deletePlaylist(l.id))));
        } else if (s.id.startsWith("sp:")) m.add(new PlayerApp.MenuItem(Icons.TRASH, "Remove from Voxle", () -> { p.app.spotify.unlink(s.id.substring(3)); p.leave(); }));
        else {
            if (!p.app.youtube.hasKey()) m.add(new PlayerApp.MenuItem(Icons.REPEAT, "Read the songs again", () -> p.app.youtube.read(s.youtube())));
            m.add(new PlayerApp.MenuItem(Icons.LINK, "Open on YouTube", () -> p.app.platform.openUrl("https://music.youtube.com/playlist?list=" + s.id.substring(3))));
            m.add(new PlayerApp.MenuItem(Icons.TRASH, "Remove from Voxle", () -> { p.app.youtube.unlink(s.id.substring(3)); p.leave(); }));
        }
        p.menu(ui, m);
    }
}
