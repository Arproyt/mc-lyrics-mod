package dev.voxle.core.ui.screens;

import dev.voxle.core.library.Album;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.Link;
import dev.voxle.core.online.YouTube;
import dev.voxle.core.provider.SpotifyProvider;
import dev.voxle.core.ui.Cards;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Shelf;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.TrackList;
import dev.voxle.core.ui.Ui;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** One search for the user's own music and every online catalog. The text comes from the box at the top. */
public final class SearchScreen implements PlayerApp.Screen {
    /** Results of one online service. */
    private static final class Remote {
        volatile String asked = "", status = "";
        volatile List<Track> tracks = Collections.emptyList();
        volatile Catalog.Results all = Catalog.Results.NONE;
    }

    private static final String[] SOURCES = {"Everything", "My music", "All songs", "Free full songs", "YouTube", "Spotify"};
    private final Remote youtube = new Remote(), spotify = new Remote(), web = new Remote(), free = new Remote();
    private int source;
    private String query = "", localFor;
    private Object libraryFor;
    private List<Track> local = Collections.emptyList();
    private List<Shelf> shelves = Collections.emptyList();
    private double typedAt;
    private Cards cards;
    private float height = 800;

    private void to(Ui ui, int s) { source = s; ui.jumpTo("srch", 0); }

    @Override public void draw(final PlayerApp p, final Ui ui, float x, float y, float w, float h) {
        if (cards == null) cards = new Cards(p);
        float pad = 24, cx = x + pad, cw = w - 2 * pad;
        final String q = p.query.trim();
        if (!p.query.equals(query)) { query = p.query; typedAt = ui.time; ui.jumpTo("srch", 0); }
        if (!q.equals(localFor) || libraryFor != p.app.library.tracks()) find(p, q);
        boolean spot = p.app.spotify.connection() == SpotifyProvider.Connection.CONNECTED;
        final Link link = Link.of(q);
        boolean song = link.kind == Link.Kind.YOUTUBE_SONG, list = link.kind != Link.Kind.UNKNOWN && !song;

        float top = y;
        if (!q.isEmpty() && !list) {
            int hit = ui.segmented("src", cx, y + 18, SOURCES, source);
            if (hit >= 0) to(ui, hit);
            top += 62;
        }
        // Online catalogs are asked after a pause in typing. YouTube allows about a hundred searches a day, so it waits for Enter.
        if (!q.isEmpty() && !song && !list && q.length() > 1) {
            boolean rested = ui.time - typedAt > 0.4;
            if (!q.equals(web.asked) || spot && !q.equals(spotify.asked)) { ui.keepMoving(); if (rested) { if (!q.equals(web.asked)) askWeb(p, q); if (spot && !q.equals(spotify.asked)) askSpotify(p, q); } }
            if ((source == 3 || source == 0) && rested && !q.equals(free.asked)) askFree(p, q);
        }
        if (ui.enter && "search".equals(ui.focus) && !q.isEmpty() && p.app.youtube.hasKey() && !list) askYouTube(p, q);

        float vh = y + h - top;
        float cy = top - ui.beginScroll("srch", x, top, w, vh, height) + 8, start = cy;
        if (q.isEmpty()) cy += idle(p, ui, cx, cy, cw);
        else if (list) {
            ui.text("That's a " + link.kind.label, cx, cy + 40, Theme.DISPLAY, 26, Theme.TEXT, cw);
            if (ui.button("addlist", "Add it to my library", Icons.PLUS, cx, cy + 60, true)) p.askImport(ui, q);
            cy += 120;
        } else if (song) cy += youtube(p, ui, q, true, cx, cy, cw);
        else {
            if (source == 0) cy += best(p, ui, q, cx, cy, cw);
            if (source == 0 || source == 1) {
                if (!local.isEmpty() || source == 1) cy += section(p, ui, "In your library", local, source == 0 ? 4 : Integer.MAX_VALUE, 1, "None of your own songs match", cx, cy, cw);
                if (!shelves.isEmpty()) cy += cards.shelves(ui, "srs", "Your albums and playlists", shelves, null, cx, cy, cw);
            }
            if (source == 0 || source == 2) {
                if (source == 2) {
                    cy += whole(p, ui, cx, cy, cw);
                    cy += section(p, ui, "Songs", web.all.tracks, Integer.MAX_VALUE, 2, web.status, cx, cy, cw);
                }
                List<Shelf> l = new ArrayList<Shelf>();
                for (Catalog.Artist a : web.all.artists) l.add(Shelf.of(p.app, p.app.catalog.open(a)));
                if (l.size() > 1) cy += faces(p, ui, l, cx, cy, cw);
                l = new ArrayList<Shelf>();
                for (Catalog.Group g : web.all.albums) l.add(Shelf.of(p.app, g));
                if (!l.isEmpty()) cy += cards.shelves(ui, "wal", "Albums", l, null, cx, cy, cw);
                l = new ArrayList<Shelf>();
                for (Catalog.Group g : web.all.playlists) l.add(Shelf.of(p.app, g));
                if (!l.isEmpty()) cy += cards.shelves(ui, "wpl", "Playlists", l, null, cx, cy, cw);
            }
            if (source == 0 && !free.tracks.isEmpty() || source == 3) cy += section(p, ui, "Free full songs", free.tracks, source == 0 ? 4 : Integer.MAX_VALUE, 3, free.status, cx, cy, cw);
            if (source == 3) { ui.text("Shared by their artists on Audius. They play completely, with your effects.", cx, cy, Theme.REGULAR, 13.5f, Theme.MUTED, cw); cy += 24; }
            if (source == 4) cy += youtube(p, ui, q, false, cx, cy, cw);
            if (source == 5 || source == 0 && spot) {
                if (spot) cy += section(p, ui, "Spotify", spotify.tracks, source == 0 ? 5 : Integer.MAX_VALUE, 5, spotify.status, cx, cy, cw);
                else {
                    ui.text("Connect your account once to search Spotify, play whole songs and use your playlists.", cx, cy + 30, Theme.REGULAR, 15, Theme.MUTED, cw);
                    if (ui.button("spset", "Connect Spotify", Icons.LINK, cx, cy + 48, true)) p.open(PlayerApp.Page.SETTINGS, "services");
                    cy += 110;
                }
            }
            if (source == 0 || source == 2) { ui.text("Public search by Deezer", cx, cy + 4, Theme.REGULAR, 12.5f, Theme.FAINT, cw); cy += 16; }
        }
        height = cy - start + 34;
        ui.endScroll();
    }

    /** The likeliest answer large on the left, the best songs on the right. */
    private float best(final PlayerApp p, Ui ui, String q, float x, float y, float w) {
        List<Track> t = web.all.tracks;
        if (t.isEmpty()) {
            if (!local.isEmpty()) return 0;
            ui.text(web.status.isEmpty() ? "Searching" : web.status, x, y + 36, Theme.DISPLAY, 22, Theme.TEXT, w);
            return 64;
        }
        float left = Math.min(330, w * 0.34f), h = 40 + 5 * TrackList.ROW;
        Catalog.Artist a = web.all.artists.isEmpty() ? null : web.all.artists.get(0);
        final Track first = t.get(0);
        boolean person = a != null && a.name.equalsIgnoreCase(q);
        String name = person ? a.name : first.title, sub = person ? "Artist" : first.artist;
        java.awt.image.BufferedImage i = person ? p.app.artwork.getUrl(a.picture) : p.app.artwork.get(first);
        ui.banner(i != null ? i : ui.images.plain(name), "best", x, y + 6, left, h - 10, 14, 0.25f);
        ui.fadeIn(x, y + 6, left, h - 10, 14, y + h * 0.32f, h * 0.68f, new java.awt.Color(0, 0, 0, 0), new java.awt.Color(0, 0, 0, 215));
        float size = 30;
        while (size > 18 && ui.width(name, Theme.DISPLAY, size) > left - 36) size -= 1;
        ui.text(name, x + 18, y + h - 82, Theme.DISPLAY, size, java.awt.Color.WHITE, left - 36);
        ui.text(sub, x + 18, y + h - 60, Theme.REGULAR, 14.5f, new java.awt.Color(255, 255, 255, 215), left - 36);
        String l = person ? "Open" : "Play";
        if (ui.button("bestgo", l, person ? Icons.PERSON : Icons.PLAY, x + 18, y + h - 48, true) || ui.click(x, y + 6, left, h - 70)) {
            if (person) p.open(Shelf.of(p.app, p.app.catalog.open(a))); else p.app.play(t, 0, null);
        }
        float sx = x + left + 22, sw = w - left - 22;
        if (cards.title(ui, "sbest", "Songs", sx, y + 24, true)) to(ui, 2);
        TrackList.draw(p, ui, "sb", t.subList(0, Math.min(5, t.size())), null, null, sx - 8, y + 38, sw + 12, ui.top, ui.bottom);
        return h + 14 + whole(p, ui, x, y + h + 8, w);
    }

    /** Says where an online song will play. */
    private float whole(PlayerApp p, Ui ui, float x, float y, float w) {
        String by = p.app.wholeSongs();
        ui.icon(Icons.SPARK, x + 9, y + 12, 15, ui.accent);
        ui.text(by == null ? "Songs play as 30-second samples. Change that in Settings, Services" : by.equals("SPOTIFY") ? "Whole songs, played by your Spotify app and controlled from here" : "Whole songs, played by YouTube Music in your browser and controlled from here", x + 26, y + 17, Theme.REGULAR, 13.5f, Theme.MUTED, w - 40);
        return 34;
    }

    private float faces(PlayerApp p, Ui ui, List<Shelf> l, float x, float y, float w) {
        cards.title(ui, "wfa", "Artists", x, y + 24, false);
        int cols = Math.max(4, (int) ((w + 18) / 148));
        float side = (w - (cols - 1) * 18) / cols;
        for (int i = 0; i < Math.min(cols, l.size()); i++) {
            float ax = x + i * (side + 18), ay = y + 42;
            boolean over = ui.hover(ax, ay, side, side + 26);
            ui.portrait(p.app.artwork.getUrl(l.get(i).remoteArt()), l.get(i).title(), ax, ay, side);
            if (over) ui.ring(ax, ay, side, 3, ui.accent);
            ui.centered(l.get(i).title(), ax + side / 2, ay + side + 22, Theme.MEDIUM, 14, over ? ui.accent : Theme.TEXT, side);
            if (ui.click(ax, ay, side, side + 26)) p.open(l.get(i));
        }
        return 42 + side + 48;
    }

    private float idle(final PlayerApp p, Ui ui, float x, float y, float w) {
        ui.text("Find something", x, y + 40, Theme.DISPLAY, 34, Theme.TEXT, w);
        ui.text("Type any song up there, or pop a bubble", x + 1, y + 66, Theme.REGULAR, 15.5f, Theme.MUTED, w);
        float cy = y + 82;
        cy += GenreScreen.bubbles(p, ui, x, cy, w) + 26;
        final Catalog.Group c = p.app.catalog.charts();
        if (p.app.settings.onlinePictures) p.app.catalog.load(c);
        if (!c.tracks.isEmpty()) {
            if (cards.title(ui, "ich", c.title, x, cy + 22, true)) p.open(Shelf.of(p.app, c));
            cy += 38 + TrackList.columns(p, ui, "ich", c.tracks, 8, x, cy + 38, w) + 26;
        }
        List<Track> r = p.app.library.recent();
        if (!r.isEmpty()) { cards.title(ui, "sir", "Recently played", x, cy + 22, false); cy += 38 + TrackList.columns(p, ui, "sir", r, 4, x, cy + 38, w); }
        return cy - y;
    }

    private float youtube(final PlayerApp p, Ui ui, final String q, boolean link, float x, float y, float w) {
        boolean asked = q.equals(youtube.asked);
        if (p.app.youtube.hasKey() && asked) return section(p, ui, "YouTube", youtube.tracks, Integer.MAX_VALUE, 4, youtube.status, x, y, w);
        ui.text(link ? "That's a YouTube song" : "YouTube", x, y + 30, Theme.DISPLAY, 24, Theme.TEXT, w);
        float bx = x, by = y + 72;
        if (p.app.youtube.hasKey() && !link) {
            ui.text("Press Enter to search. YouTube songs play in your browser and are controlled from here.", x, y + 56, Theme.REGULAR, 14.5f, Theme.MUTED, w);
            if (ui.button("ytgo", "Search YouTube", Icons.SEARCH, bx, by, true)) askYouTube(p, q);
        } else {
            ui.text(link ? "It plays in your browser. Voxle shows it and controls it." : "This opens the results in your browser. Add a free key once to see them right here.", x, y + 56, Theme.REGULAR, 14.5f, Theme.MUTED, w);
            String l = link ? "Play it" : "Search on YouTube Music";
            if (ui.button("ytopen", l, link ? Icons.PLAY : Icons.SEARCH, bx, by, true)) {
                if (link) p.app.add(q, (a, b) -> {}); else p.app.searchInBrowser(q);
            }
            bx += ui.buttonWidth(l, Icons.SEARCH) + 10;
            if (!p.app.youtube.hasKey() && ui.button("ytkey", "Add a free key", Icons.LINK, bx, by, false)) p.open(PlayerApp.Page.SETTINGS, "services");
        }
        return 136;
    }

    private float section(final PlayerApp p, Ui ui, String title, List<Track> t, int limit, int tab, String note, float x, float y, float w) {
        boolean more = t.size() > limit;
        if (cards.title(ui, "s" + title, title, x, y + 24, more)) to(ui, tab);
        if (t.isEmpty()) { ui.text(note.isEmpty() ? "Searching" : note, x, y + 54, Theme.REGULAR, 14.5f, Theme.MUTED, w); return 86; }
        List<Track> shown = more ? t.subList(0, limit) : t;
        TrackList.draw(p, ui, "s" + title, shown, null, null, x - 8, y + 40, w + 12, ui.top, ui.bottom);
        return 40 + shown.size() * TrackList.ROW + 24;
    }

    private void find(PlayerApp p, String q) {
        localFor = q;
        libraryFor = p.app.library.tracks();
        shelves = new ArrayList<Shelf>();
        if (q.isEmpty()) { local = Collections.emptyList(); return; }
        final String k = q.toLowerCase(Locale.ROOT);
        local = new ArrayList<Track>(p.app.library.search(q));
        Collections.sort(local, new java.util.Comparator<Track>() { // best matches first
            private int rank(Track t) { String n = t.title.toLowerCase(Locale.ROOT); return n.startsWith(k) ? 0 : n.contains(k) ? 1 : 2; }
            @Override public int compare(Track a, Track b) { return rank(a) - rank(b); }
        });
        for (Playlist l : p.app.library.playlists()) if (l.name.toLowerCase(Locale.ROOT).contains(k)) shelves.add(Shelf.of(p.app, l));
        for (Album a : p.app.albums()) if ((a.name + " " + a.artist).toLowerCase(Locale.ROOT).contains(k)) shelves.add(Shelf.of(a));
    }

    private void askWeb(PlayerApp p, final String q) {
        web.asked = q;
        web.all = Catalog.Results.NONE;
        web.status = "";
        p.app.catalog.search(q, (r, error) -> {
            if (!q.equals(web.asked)) return;
            if (r != null) web.all = r;
            web.status = error != null ? error : r.tracks.isEmpty() ? "No song matches “" + q + "”" : "";
        });
    }

    private void askFree(PlayerApp p, final String q) {
        free.asked = q;
        free.tracks = Collections.emptyList();
        free.status = "";
        p.app.catalog.searchFree(q, (v, error) -> { if (!q.equals(free.asked)) return; free.tracks = v; free.status = error != null ? error : "No free song matches"; });
    }

    private void askSpotify(PlayerApp p, final String q) {
        spotify.asked = q;
        spotify.tracks = Collections.emptyList();
        spotify.status = "";
        p.app.spotify.search(q, (v, error) -> {
            if (!q.equals(spotify.asked)) return;
            spotify.tracks = v;
            spotify.status = error != null ? error : "Nothing on Spotify matches";
        });
    }

    private void askYouTube(PlayerApp p, final String q) {
        source = 4;
        if (q.equals(youtube.asked) && !youtube.tracks.isEmpty()) return;
        youtube.asked = q;
        youtube.tracks = Collections.emptyList();
        youtube.status = "";
        p.app.youtube.search(q, (v, error) -> {
            if (!q.equals(youtube.asked)) return;
            youtube.tracks = v == null ? Collections.<Track>emptyList() : v;
            youtube.status = error != null ? error : "Nothing on YouTube matches";
        });
    }
}
