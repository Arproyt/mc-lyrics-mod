package dev.voxle.core.ui.screens;

import dev.voxle.core.library.Album;
import dev.voxle.core.model.Track;
import dev.voxle.core.ui.Cards;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Shelf;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.TrackList;
import dev.voxle.core.ui.Ui;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Everything the user has: playlists from every service, albums and songs. */
public final class LibraryScreen implements PlayerApp.Screen {
    private static final String[] TABS = {"Playlists", "Albums", "Songs"}, SORTS = {"Title", "Artist", "Newest"};
    private int tab, sort;
    private Object seenArg = this;
    private String filter = "";
    private Cards cards;
    private float height = 800;
    private List<Track> songs = Collections.emptyList();
    private String songsKey = "";

    @Override public void draw(final PlayerApp p, final Ui ui, float x, float y, float w, float h) {
        if (cards == null) cards = new Cards(p);
        if (p.arg() != seenArg) { seenArg = p.arg(); if ("albums".equals(seenArg)) tab = 1; else if ("playlists".equals(seenArg)) tab = 0; }
        float pad = 28, cx = x + pad, cw = w - 2 * pad;
        ui.text("Library", cx, y + 56, Theme.DISPLAY, 34, Theme.TEXT, 300);
        int hit = ui.segmented("libtab", cx, y + 76, TABS, tab);
        if (hit >= 0) { tab = hit; ui.jumpTo("lib", 0); filter = ""; }
        float right = cx + cw, by = y + 74;
        if (tab == 0) {
            float a = ui.buttonWidth("New playlist", Icons.PLUS), b = ui.buttonWidth("Paste a playlist link", Icons.IMPORT);
            if (ui.button("lnew", "New playlist", Icons.PLUS, right - a, by, true)) p.newPlaylist(ui);
            if (ui.button("limp", "Paste a playlist link", Icons.IMPORT, right - a - b - 10, by, false)) p.askImport(ui);
        } else {
            float a = ui.buttonWidth("Add folder", Icons.PLUS), fw = Math.min(230, cw * 0.22f);
            if (ui.button("ladd", "Add folder", Icons.PLUS, right - a, by, false)) p.askFolder(ui);
            String f = ui.field("libf", filter, tab == 1 ? "Filter albums" : "Filter songs", right - a - fw - 10, by, fw, 36, null, 14);
            if (!f.equals(filter)) { filter = f; ui.jumpTo("lib", 0); }
            if (tab == 2) {
                int s = ui.segmented("libsort", cx + ui.segmentedWidth(TABS) + 12, y + 76, SORTS, sort);
                if (s >= 0) sort = s;
            }
        }
        float top = y + 128, vh = h - 128;
        float cy = top - ui.beginScroll("lib", x, top, w, vh, height) + 4, start = cy;
        String q = filter.trim().toLowerCase(Locale.ROOT);
        if (tab == 0) {
            List<Shelf> all = new ArrayList<Shelf>();
            for (Shelf.Fixed f : Shelf.Fixed.values()) all.add(Shelf.of(p.app, f));
            all.addAll(p.playlists());
            cy += cards.grid(ui, "lp", all, cx, cy, cw, ui.top, ui.bottom);
        } else if (tab == 1) {
            List<Shelf> all = new ArrayList<Shelf>();
            for (Album a : p.app.albums()) if ((a.name + " " + a.artist).toLowerCase(Locale.ROOT).contains(q)) all.add(Shelf.of(a));
            if (all.isEmpty()) none(ui, p.app.albums().isEmpty() ? "No albums yet" : "No album matches “" + filter.trim() + "”", p.app.albums().isEmpty() ? "Songs with an album tag are grouped here by themselves." : "Try fewer letters.", cx, cy, cw);
            else cy += cards.grid(ui, "la", all, cx, cy, cw, ui.top, ui.bottom);
        } else {
            List<Track> t = songs(p, q);
            if (t.isEmpty()) none(ui, q.isEmpty() ? p.app.library.isScanning() ? "Looking through your folders" : "No songs yet" : "No song matches “" + filter.trim() + "”", q.isEmpty() ? "Add a folder with FLAC, MP3, M4A or other music files." : "Try fewer letters.", cx, cy, cw);
            TrackList.draw(p, ui, "ls", t, null, null, cx - 10, cy, cw + 14, ui.top, ui.bottom);
            cy += t.size() * TrackList.ROW;
        }
        height = cy - start + 24;
        ui.endScroll();
    }

    private static void none(Ui ui, String title, String body, float x, float y, float w) {
        ui.text(title, x, y + 40, Theme.BOLD, 20, Theme.TEXT, w);
        ui.text(body, x, y + 66, Theme.REGULAR, 15, Theme.MUTED, w);
    }

    private List<Track> songs(PlayerApp p, String q) {
        String key = System.identityHashCode(p.app.library.tracks()) + "|" + sort + "|" + q;
        if (key.equals(songsKey)) return songs;
        songsKey = key;
        List<Track> l = new ArrayList<Track>();
        for (Track t : sort == 2 ? p.app.library.newest() : p.app.library.tracks()) if ((t.title + " " + t.artist + " " + t.album).toLowerCase(Locale.ROOT).contains(q)) l.add(t);
        if (sort < 2) Collections.sort(l, new Comparator<Track>() {
            @Override public int compare(Track a, Track b) { int c = sort == 1 ? a.artist.compareToIgnoreCase(b.artist) : 0; return c != 0 ? c : a.title.compareToIgnoreCase(b.title); }
        });
        return songs = l;
    }
}
