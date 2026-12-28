package dev.voxle.core.ui.screens;

import dev.voxle.core.library.Album;
import dev.voxle.core.library.FolderFinder;
import dev.voxle.core.library.Mix;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.provider.MediaSessionProvider;
import dev.voxle.core.provider.SpotifyProvider;
import dev.voxle.core.ui.Cards;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Scenes;
import dev.voxle.core.ui.Shelf;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.TrackList;
import dev.voxle.core.ui.Ui;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** The stage, daily mixes, artists, playlists and songs from outside; or a short setup when there is no music yet. */
public final class HomeScreen implements PlayerApp.Screen {
    private Cards cards;
    private float height = 1200;

    @Override public void draw(final PlayerApp p, final Ui ui, float x, float y, float w, float h) {
        if (cards == null) cards = new Cards(p);
        List<Track> all = p.app.library.tracks(), recent = p.app.library.recent(), top = p.app.library.mostPlayed(), fav = p.app.library.favorites();
        List<Shelf> lists = p.playlists();
        float pad = 24, cx = x + pad, cw = w - 2 * pad;
        float off = ui.beginScroll("home", x, y, w, h, height), cy = y - off, start = cy;
        boolean empty = all.isEmpty() && recent.isEmpty();
        if (empty) cy += 18 + setup(p, ui, cx, cy + 18, cw);
        else {
            cy += hero(p, ui, x, cy, w) + 26;
            List<Shelf> mixes = new ArrayList<Shelf>();
            for (Mix m : p.app.mixes()) mixes.add(Shelf.of(m));
            if (!mixes.isEmpty()) cy += cards.shelves(ui, "mix", "Today's mixes", mixes, null, cx, cy, cw);
            if (!recent.isEmpty()) cy += quick(p, ui, recent, cx, cy, cw);
            cy += artists(p, ui, all, cx, cy, cw);
        }
        if (p.app.settings.onlinePictures) {
            if (cards.title(ui, "gen", "Find something", cx, cy + 22, true)) p.open(PlayerApp.Page.SEARCH, null);
            cy += 44 + GenreScreen.bubbles(p, ui, cx, cy + 44, cw) + 30;
        }
        if (!lists.isEmpty()) cy += cards.shelves(ui, "pl", "Your playlists", lists, () -> p.open(PlayerApp.Page.LIBRARY, "playlists"), cx, cy, cw);
        if (!empty) {
            if (!top.isEmpty()) cy += columns(p, ui, "top", "Most played", top, Shelf.Fixed.TOP, cx, cy, cw);
            List<Shelf> albums = new ArrayList<Shelf>();
            for (Album a : p.app.albums()) { albums.add(Shelf.of(a)); if (albums.size() == 24) break; }
            if (!albums.isEmpty()) cy += cards.shelves(ui, "alb", "Albums", albums, () -> p.open(PlayerApp.Page.LIBRARY, "albums"), cx, cy, cw);
            if (!all.isEmpty()) cy += columns(p, ui, "new", "Recently added", p.app.library.newest(), Shelf.Fixed.NEW, cx, cy, cw);
            if (!fav.isEmpty()) cy += cards.songs(ui, "fav", "Your favorites", fav, () -> p.open(Shelf.of(p.app, Shelf.Fixed.FAVORITES)), cx, cy, cw);
        }
        if (p.app.settings.onlinePictures) cy += outside(p, ui, cx, cy, cw);
        height = cy - start + 30;
        ui.endScroll();
    }

    /** Wide tiles for picking up where you left off: denser than cards, so eight songs fit without scrolling. */
    private float quick(PlayerApp p, Ui ui, List<Track> recent, float x, float y, float w) {
        if (cards.title(ui, "rec", "Jump back in", x, y + 22, true)) p.open(Shelf.of(p.app, Shelf.Fixed.RECENT));
        int cols = w > 1000 ? 4 : w > 720 ? 3 : 2, n = Math.min(recent.size(), cols * 2);
        float gap = 10, tw = (w - (cols - 1) * gap) / cols, th = 60;
        Track now = p.app.state().track;
        for (int i = 0; i < n; i++) {
            Track t = recent.get(i);
            float tx = x + i % cols * (tw + gap), ty = y + 40 + i / cols * (th + gap);
            boolean over = ui.hover(tx, ty, tw, th), cur = t.equals(now);
            float a = ui.anim("qk" + i, over ? 1 : cur ? 0.6f : 0, 16);
            boolean soft = p.themes.now().round > 1.4f;
            ui.round(tx, ty, tw, th, soft ? 30 : 10, Theme.mix(Theme.RAISED, Theme.HOVER, a));
            if (soft) ui.portrait(p.app.artwork.get(t), t.key(), tx + 5, ty + 5, th - 10); else ui.cover(p.app.artwork.get(t), t.key(), tx, ty, th, 10);
            ui.text(t.title, tx + th + 12, ty + 27, Theme.MEDIUM, 14, cur ? ui.accent : Theme.TEXT, tw - th - (over ? 54 : 24));
            ui.text(t.artist, tx + th + 12, ty + 44, Theme.REGULAR, 12.5f, Theme.MUTED, tw - th - (over ? 54 : 24));
            if (over) ui.icon(cur && p.app.state().playing ? Icons.PAUSE : Icons.PLAY, tx + tw - 24, ty + th / 2, 19, ui.accent);
            if (ui.rightPressed && over) p.trackMenu(ui, t, null);
            else if (ui.click(tx, ty, tw, th)) { if (cur) p.app.togglePlay(); else p.app.play(recent, i, null); }
        }
        return 40 + (n + cols - 1) / cols * (th + gap) + 20;
    }

    private Object artistsFor;
    private List<String> artists = new ArrayList<String>();

    /** The artists you have most of, with their real pictures. */
    private float artists(PlayerApp p, Ui ui, List<Track> all, float x, float y, float w) {
        if (artistsFor != all) {
            artistsFor = all;
            java.util.Map<String, Integer> n = new java.util.LinkedHashMap<String, Integer>();
            for (Track t : all) { List<String> a = dev.voxle.core.lyrics.SongNames.artists(t); if (!a.isEmpty()) { String k = a.get(a.size() - 1); n.put(k, (n.containsKey(k) ? n.get(k) : 0) + 1 + p.app.library.plays(t)); } }
            artists = new ArrayList<String>(n.keySet());
            java.util.Collections.sort(artists, (a, b) -> n.get(b) - n.get(a));
        }
        int cols = Math.max(4, (int) ((w + 18) / 148));
        if (artists.size() < 3) return 0;
        cards.title(ui, "art", "Your artists", x, y + 22, false);
        float side = (w - (cols - 1) * 18) / cols;
        for (int i = 0; i < Math.min(cols, artists.size()); i++) {
            String a = artists.get(i);
            BufferedImage face = p.app.artwork.getUrl(p.app.catalog.artistPicture(a));
            float ax = x + i * (side + 18), ay = y + 40;
            boolean over = ui.hover(ax, ay, side, side + 26);
            ui.portrait(face, a, ax, ay, side);
            if (over) ui.ring(ax, ay, side, 3, ui.accent);
            ui.centered(a, ax + side / 2, ay + side + 22, Theme.MEDIUM, 14, over ? ui.accent : Theme.TEXT, side);
            if (ui.click(ax, ay, side, side + 26)) p.open(Shelf.artist(p.app, a));
        }
        return 40 + side + 50;
    }

    /** Songs from beyond the library: similar artists, and what everyone plays. */
    private float outside(PlayerApp p, Ui ui, float x, float y, float w) {
        float cy = y;
        if (!artists.isEmpty()) {
            int day = (int) (System.currentTimeMillis() / 86400000L);
            for (int i = 0; i < Math.min(2, artists.size()); i++) {
                Catalog.Group g = p.app.catalog.similar(artists.get((day + i) % Math.min(6, artists.size())));
                p.app.catalog.load(g);
                if (g.tracks.size() > 3) cy += cards.songs(ui, "like" + i, g.title, g.tracks, () -> p.open(Shelf.of(p.app, g)), x, cy, w);
            }
        }
        Catalog.Group c = p.app.catalog.charts();
        p.app.catalog.load(c);
        if (c.tracks.isEmpty()) return cy - y;
        if (cards.title(ui, "chart", c.title, x, cy + 22, true)) p.open(Shelf.of(p.app, c));
        cy += 38 + TrackList.columns(p, ui, "chart", c.tracks, 5, x, cy + 38, w) + 8;
        ui.text("Song lists, samples and artist pictures come from Deezer", x, cy + 14, Theme.REGULAR, 12.5f, Theme.FAINT, w);
        return cy - y + 30;
    }

    private float columns(PlayerApp p, Ui ui, String id, String title, List<Track> t, Shelf.Fixed more, float x, float y, float w) {
        if (cards.title(ui, id, title, x, y + 22, true)) p.open(Shelf.of(p.app, more));
        return 38 + TrackList.columns(p, ui, id, t, 4, x, y + 38, w) + 28;
    }

    /** The theme's scene as a stage: the song on the left, the artist on the right, and blocks that rise with the music. */
    private float hero(final PlayerApp p, Ui ui, float x, float y, float w) {
        float h = 292;
        List<Mix> mixes = p.app.mixes();
        List<Track> all = p.app.library.tracks();
        Track now = p.app.state().track;
        Mix mix = mixes.isEmpty() ? null : mixes.get(0);
        Track lead = now != null ? now : mix != null ? mix.tracks.get(0) : all.isEmpty() ? p.app.library.recent().get(0) : all.get(0);
        BufferedImage cover = p.app.artwork.get(lead), face = p.app.artwork.getUrl(now == null && mix != null ? p.app.catalog.artistPicture(mix.lead) : p.app.catalog.artistPicture(lead));
        Scenes scene = Scenes.of(p.app.settings.wallpaper);
        if (scene == null) scene = Scenes.of(p.themes.now().scene);
        if (scene == null) scene = Scenes.CITY;
        String wall = p.app.settings.wallpaper;
        BufferedImage own = wall.equals("file") ? p.thumb(p.app.settings.wallpaperPath, 1100) : wall.equals("artist") ? face : wall.equals("cover") ? cover : null;
        ui.washed(own != null ? own : p.wallpapers.strip(scene), "hero", x, y, w, h, 14, own != null ? 0.4f : scene == Scenes.SKYLINE ? 0.45f : 0.6f, 0.68f, Theme.alpha(Theme.PANEL, 0.96f));
        blocks(p, ui, x, y, w, h);

        float tx = x + 32, tw = w - 390;
        String title = now != null ? now.title : mix != null ? mix.title : "Your music";
        float size = 54;
        while (size > 26 && ui.width(title, Theme.DISPLAY, size) > tw) size -= 2;
        float base = y + 124;
        ui.text(title, tx - 1, base, Theme.DISPLAY, size, Theme.TEXT, tw);
        if (now != null) {
            float ax = tx;
            BufferedImage small = p.artistArt();
            if (small != null) { ui.portrait(small, "ha", tx, base + 16, 32); ax += 42; }
            ui.text(now.artist.isEmpty() ? p.app.provider().displayName() : now.artist, ax, base + 38, Theme.MEDIUM, 17, Theme.TEXT, tw - 50);
            if (ui.click(tx, base + 14, Math.min(tw, 300), 36) && !now.artist.isEmpty()) p.openArtist(now);
        } else ui.text(mix != null ? mix.about : Shelf.songs(all.size()) + " ready to play", tx, base + 36, Theme.REGULAR, 16.5f, Theme.TEXT, tw);
        float bx = tx, by = base + 64;
        if (now != null) {
            boolean on = p.app.state().playing;
            if (ui.button("heroplay", on ? "Pause" : "Play", on ? Icons.PAUSE : Icons.PLAY, bx, by, true)) p.app.togglePlay();
            bx += ui.buttonWidth(on ? "Pause" : "Play", Icons.PLAY) + 10;
            if (ui.button("herolyr", "Lyrics", Icons.LYRICS, bx, by, false)) p.showNowPlaying(true);
            bx += ui.buttonWidth("Lyrics", Icons.LYRICS) + 10;
        } else if (mix != null) {
            if (ui.button("heromix", "Play this mix", Icons.PLAY, bx, by, true)) p.playShelf(Shelf.of(mix), false);
            bx += ui.buttonWidth("Play this mix", Icons.PLAY) + 10;
        }
        if (!all.isEmpty() && ui.button("heroall", "Shuffle my songs", Icons.SHUFFLE, bx, by, now == null && mix == null)) p.playShelf(Shelf.of(p.app, Shelf.Fixed.DEVICE), true);

        float side = 206, px = x + w - side - 40, py = y + 34;
        ui.shadow(px, py, side, side, 14);
        if (face != null) ui.picture(face, lead.key(), px, py, side, 14); else ui.cover(cover, lead.key(), px, py, side, 14);
        if (face != null) { // the record in front of the person who made it
            ui.shadow(px - 58, py + side - 92, 108, 108, 12);
            ui.cover(cover, lead.key(), px - 58, py + side - 92, 108, 12);
        }
        if (ui.click(px, py, side, side)) { if (now != null) p.showNowPlaying(true); else if (mix != null) p.open(Shelf.of(mix)); }
        return h;
    }

    private final float[] heights = new float[96], hillsA = new float[96], hillsB = new float[96];

    /** Joins every {@code n}-th height with soft curves. */
    private static void round(java.awt.geom.Path2D p, float[] v, float x, float foot, float w, int n, float lift, float k) {
        int m = v.length / n;
        float px = x, py = foot - lift - v[0] * k;
        p.lineTo(px, py);
        for (int i = 1; i <= m; i++) { float qx = x + w * i / m, qy = foot - lift - v[Math.min(v.length - 1, i * n)] * k, mx = (px + qx) / 2; p.curveTo(mx, py, mx, qy, qx, qy); px = qx; py = qy; }
    }

    /** A row of block hills along the foot of the stage. Their height is the music. */
    private void blocks(PlayerApp p, Ui ui, float x, float y, float w, float h) {
        boolean live = p.app.state().playing;
        float level = p.app.provider() == p.app.local ? p.app.local.level() : 0.35f;
        if (live && ui.speed > 0) { ui.ambient(); ui.restless(x, y, w, h); }
        float step = w / heights.length, unit = Math.max(4, step / 2);
        java.awt.geom.Path2D far = new java.awt.geom.Path2D.Float(), near = new java.awt.geom.Path2D.Float();
        boolean soft = p.themes.now().round > 1.4f; // round looks get round hills
        far.moveTo(x, y + h);
        near.moveTo(x, y + h);
        for (int i = 0; i < heights.length; i++) {
            float still = (float) (0.5 + 0.28 * Math.sin(i * 0.21) + 0.2 * Math.sin(i * 0.083 + 2)), move = (float) (0.5 + 0.5 * Math.sin(ui.time * (1.9 + i % 7 * 0.41) + i * 1.37));
            float t = live && ui.speed > 0 ? 14 + 34 * still + 78 * Math.max(0.06f, level) * move : 14 + 44 * still;
            heights[i] += (t - heights[i]) * (live ? 0.34f : 0.12f);
            float a = Math.round(heights[i] / unit) * unit, b = Math.round(heights[(i * 5 + 11) % heights.length] * 0.55f / unit) * unit;
            if (soft) { hillsA[i] = heights[i]; hillsB[i] = heights[(i * 5 + 11) % heights.length] * 0.55f; continue; }
            far.lineTo(x + i * step, y + h - a - unit); far.lineTo(x + (i + 1) * step, y + h - a - unit);
            near.lineTo(x + i * step, y + h - b); near.lineTo(x + (i + 1) * step, y + h - b);
        }
        if (soft) { round(far, hillsA, x, y + h, w, 5, 16, 1.2f); round(near, hillsB, x, y + h, w, 9, 4, 1.1f); }
        far.lineTo(x + w, y + h); far.closePath();
        near.lineTo(x + w, y + h); near.closePath();
        java.awt.Shape clip = ui.g.getClip();
        ui.g.clip(new java.awt.geom.Rectangle2D.Float(x, y, w, h + 1));
        ui.g.setColor(soft ? Theme.mix(Theme.PANEL, Theme.TEXT, 0.26f) : Theme.mix(Theme.PANEL, ui.accent, 0.42f));
        ui.g.fill(far);
        ui.g.setColor(Theme.PANEL);
        ui.g.fill(near);
        ui.g.setClip(clip);
    }

    // ---- first start ----

    private float setup(final PlayerApp p, final Ui ui, float x, float y, float w) {
        ui.text("Let's get your music in", x, y + 58, Theme.DISPLAY, 40, Theme.TEXT, w);
        ui.text("Pick any of these. You can add the others later.", x + 2, y + 90, Theme.REGULAR, 16, Theme.MUTED, w);
        float cy = y + 122, half = (w - 18) / 2;
        List<FolderFinder.Found> found = p.app.suggestedFolders();
        for (int i = 0; i < Math.min(2, found.size()); i++) {
            final FolderFinder.Found f = found.get(i);
            option(ui, "ff" + i, Icons.FOLDER_NOTE, "Your " + f.folder.getName() + " folder", f.songs + " music files found. Short clips and sound effects are skipped", "Add", true, x, cy, w, () -> p.app.show(p.app.library.addFolder(f.folder)));
            cy += 92;
        }
        boolean spot = p.app.spotify.connection() == SpotifyProvider.Connection.CONNECTED;
        option(ui, "o1", Icons.FOLDER, "Choose a folder", "FLAC, MP3, M4A, OGG, WAV and more. Never MP4", "Add folder", found.isEmpty(), x, cy, half, () -> p.askFolder(ui));
        option(ui, "o2", Icons.GLOBE, "Search every song", "Play samples and free songs without an account", "Search", false, x + half + 18, cy, half, () -> { p.open(PlayerApp.Page.SEARCH, null); ui.focus = "search"; });
        cy += 92;
        option(ui, "o3", Icons.LINK, "Spotify", spot ? "Connected. Your playlists are below" : "Your playlists and search. Needs Premium", spot ? "Open library" : "Connect", false, x, cy, half, () -> { if (spot) p.open(PlayerApp.Page.LIBRARY, "playlists"); else p.open(PlayerApp.Page.SETTINGS, "services"); });
        option(ui, "o4", Icons.IMPORT, "Add a playlist", "Paste a link from YouTube, Spotify or Deezer", "Paste link", false, x + half + 18, cy, half, () -> p.askImport(ui));
        cy += 92;
        if (MediaSessionProvider.supported()) {
            option(ui, "o5", Icons.NOW, "Follow Liner, your browser or another player", "Shows its song and lyrics here, with working controls", "Follow", false, x, cy, w, () -> { p.app.setMediaSessionEnabled(true); p.app.use(p.app.session); p.app.show("Following your desktop player"); });
            cy += 92;
        }
        return cy - y + 10;
    }

    private void option(Ui ui, String id, Icons icon, String title, String sub, String action, boolean primary, float x, float y, float w, Runnable run) {
        float a = ui.anim("op" + id, ui.hover(x, y, w, 78) ? 1 : 0, 14);
        ui.round(x, y, w, 78, 14, Theme.mix(Theme.RAISED, Theme.HOVER, a * 0.6f));
        ui.round(x + 16, y + 17, 44, 44, 12, ui.accent);
        ui.icon(icon, x + 38, y + 39, 21, ui.onAccent);
        float bw = ui.buttonWidth(action, null);
        ui.text(title, x + 76, y + 35, Theme.MEDIUM, 15.5f, Theme.TEXT, w - 110 - bw);
        ui.text(sub, x + 76, y + 55, Theme.REGULAR, 13.5f, Theme.MUTED, w - 110 - bw);
        if (ui.button("ob" + id, action, null, x + w - bw - 18, y + 21, primary)) run.run();
    }
}
