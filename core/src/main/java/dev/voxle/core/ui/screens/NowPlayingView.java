package dev.voxle.core.ui.screens;

import dev.voxle.core.lyrics.Lyrics;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.provider.PlayState;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.LyricLayout;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.TrackList;
import dev.voxle.core.ui.Ui;
import java.awt.Color;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/** Full-window view: cover and controls on the left, synchronized lyrics or the queue on the right. */
public final class NowPlayingView implements PlayerApp.Screen {
    private volatile boolean lyricsTab = true;
    private Lyrics laidOut;
    private float laidOutWidth;
    private final List<LyricLayout> lines = new ArrayList<LyricLayout>();
    private float[] tops = new float[1];
    private double browsingUntil;
    private float browse;

    public void showLyrics(boolean on) { lyricsTab = on; }

    @Override public void draw(PlayerApp p, Ui ui, float x, float y, float w, float h) {
        PlayState s = p.app.state();
        Track t = s.track;
        if (p.artistArt() != null) staged(p, ui, s, t, x, y, w, h); else plain(p, ui, s, t, x, y, w, h);

        String[] tabs = {"Lyrics", "Queue"};
        float rx = x + w * 0.52f, rw = w * 0.44f;
        int hit = ui.segmented("nptab", rx, y - 39, tabs, lyricsTab ? 0 : 1);
        if (hit >= 0) lyricsTab = hit == 0;
        if (lyricsTab && t != null && p.app.lyrics.current().lyrics.synced) {
            boolean room = rx + ui.segmentedWidth(tabs) + 230 < ui.w - 380; // beside the tabs, or below the lyrics in a small window
            nudge(p, ui, t, room ? rx + ui.segmentedWidth(tabs) + 14 : rx, room ? y - 39 : y + h - 48);
        }
        Shape clip = ui.clip(rx - 12, y + 10, rw + 24, h - 24);
        if (lyricsTab) lyrics(p, ui, s, rx, y + 10, rw, h - (rx + ui.segmentedWidth(tabs) + 230 < ui.w - 380 ? 24 : 70)); else queue(p, ui, rx, y + 10, rw, h - 24);
        ui.unclip(clip);
    }

    /** The artist fills the left of the window; the song and its controls sit along the foot. */
    private void staged(PlayerApp p, Ui ui, PlayState s, Track t, float x, float y, float w, float h) {
        float side = Math.min(168, h * 0.22f), lx = x + 44, ly = y + h - side - 134, tw = w * 0.45f - side - 40, tx = lx + side + 26;
        ui.shadow(lx, ly, side, side, 14);
        ui.cover(p.app.artwork.get(t), t.key(), lx, ly, side, 14);
        float size = 46;
        while (size > 24 && ui.width(t.title, Theme.DISPLAY, size) > tw - 50) size -= 2;
        ui.text(t.title, tx, ly + side - 58, Theme.DISPLAY, size, Theme.TEXT, tw - 50);
        float badge = badge(ui, t, tx, ly + side - 37);
        ui.text(t.artist, tx + badge, ly + side - 24, Theme.MEDIUM, 18, Theme.TEXT, tw - badge);
        if (ui.click(tx, ly + side - 42, Math.min(tw, 320), 26) && !t.artist.isEmpty()) p.openArtist(t);
        boolean fav = p.app.library.isFavorite(t);
        float full = w * 0.45f;
        if (ui.iconButton("npfav", fav ? Icons.HEART_FULL : Icons.HEART, lx + full - 14, ly + side - 34, 22, fav ? ui.accent : Theme.TEXT)) p.app.library.toggleFavorite(t);
        p.progress(ui, "np", s, lx, ly + side + 30, full, true);
        p.transport(ui, "np", s, lx + full / 2, ly + side + 84, 1.25f);
        panelX = lx + full - 20;
        panelY = ly + side + 84;
        p.panelButtons(ui, "np", panelX, panelY, 21);
    }

    private static float badge(Ui ui, Track t, float x, float y) {
        if (Catalog.sample(t)) return ui.badge("30 s", x, y, false) + 9;
        return t.provider.equals("local") ? ui.badge(dev.voxle.core.audio.Decoders.label(t.uri), x, y, dev.voxle.core.audio.Decoders.lossless(t.uri)) + 9 : 0;
    }

    private void plain(PlayerApp p, Ui ui, PlayState s, Track t, float x, float y, float w, float h) {
        float side = Math.min(Math.min(h - 290, w * 0.32f), 560);
        float lx = x + w * 0.27f - side / 2, ly = y + Math.max(0, (h - side - 280) / 2);
        ui.shadow(lx, ly, side, side, 18);
        ui.cover(p.app.artwork.get(t), t == null ? "none" : t.key(), lx, ly, side, 18);
        float ty = ly + side + 34;
        ui.text(t == null ? "Nothing playing" : t.title, lx, ty, Theme.DISPLAY, 25, Theme.TEXT, side - 40);
        float badge = t == null ? 0 : badge(ui, t, lx, ty + 13);
        ui.text(t == null ? "Pick a song to start" : t.artist, lx + badge, ty + 25, Theme.REGULAR, 15.5f, Theme.alpha(Theme.TEXT, 0.72f), side - 40 - badge);
        if (t != null) {
            boolean fav = p.app.library.isFavorite(t);
            if (ui.iconButton("npfav", fav ? Icons.HEART_FULL : Icons.HEART, lx + side - 14, ty - 2, 21, fav ? ui.accent : Theme.TEXT)) p.app.library.toggleFavorite(t);
        }
        p.progress(ui, "np", s, lx, ty + 54, side, true);
        p.transport(ui, "np", s, lx + side / 2, ty + 116, 1.3f);
        panelX = lx + side / 2 + 44;
        panelY = ty + 176;
        p.panelButtons(ui, "np", panelX, panelY, 22);
    }

    /** Moves this song's lyrics earlier or later; remembered per song. */
    private void nudge(PlayerApp p, Ui ui, Track t, float x, float y) {
        int ms = p.app.library.lyricOffset(t);
        String l = ms == 0 ? "Lyric timing" : (ms > 0 ? "+" : "−") + String.format(java.util.Locale.ROOT, "%.1f s", Math.abs(ms) / 1000.0);
        if ("Fitted".equals(p.app.lyrics.current().source) && ms == 0) l = "Fitted to this version";
        float w = ui.width(l, Theme.MEDIUM, 13);
        ui.round(x, y, w + 76, 32, 10, Theme.RAISED);
        if (ui.iconButton("nudgem", Icons.MINUS, x + 18, y + 16, 14, Theme.TEXT)) p.app.library.setLyricOffset(t, ms - 250);
        ui.text(l, x + 38, y + 20.5f, Theme.MEDIUM, 13, Theme.TEXT, w + 2);
        if (ui.iconButton("nudgep", Icons.PLUS, x + w + 58, y + 16, 14, Theme.TEXT)) p.app.library.setLyricOffset(t, ms + 250);
    }

    private float panelX, panelY;

    public boolean overPanelButtons(Ui ui) { return ui.inside(panelX - 110, panelY - 22, 132, 44); }

    private void queue(PlayerApp p, Ui ui, float x, float y, float w, float h) {
        if (p.app.provider() != p.app.local) { message(ui, "The queue lives in " + p.app.provider().displayName(), "", x, y, w, h); return; }
        final List<Track> q = p.app.local.queue();
        if (q.isEmpty()) { message(ui, "Nothing queued", "Play a song or a playlist to fill the queue.", x, y, w, h); return; }
        int cur = p.app.local.queueIndex();
        float off = ui.beginScroll("npqueue", x, y, w, h, q.size() * TrackList.ROW);
        for (int i = Math.max(0, (int) ((ui.top - y + off) / TrackList.ROW)); i < q.size() && y + i * TrackList.ROW - off < ui.bottom; i++) {
            Track t = q.get(i);
            float ry = y + i * TrackList.ROW - off, cy = ry + TrackList.ROW / 2;
            float a = ui.anim("q" + i, ui.hover(x, ry, w - 14, TrackList.ROW) ? 1 : 0, 20);
            if (i == cur || a > 0.01f) ui.round(x, ry + 1, w - 14, TrackList.ROW - 2, 10, Theme.veil(i == cur ? 34 : Math.round(20 * a)));
            ui.cover(p.app.artwork.get(t), t.key(), x + 9, cy - 19, 38, 7);
            Color c = i < cur ? Theme.alpha(Theme.TEXT, 0.5f) : Theme.TEXT;
            ui.text(t.title, x + 60, cy - 2, Theme.MEDIUM, 14.5f, c, w - 150);
            ui.text(t.artist, x + 60, cy + 16, Theme.REGULAR, 13, Theme.alpha(c, 0.68f), w - 150);
            if (ui.click(x, ry, w - 14, TrackList.ROW)) p.app.local.jumpTo(i);
        }
        ui.endScroll();
    }

    private static void message(Ui ui, String title, String body, float x, float y, float w, float h) {
        ui.text(title, x, y + h * 0.42f, Theme.BOLD, 24, Theme.TEXT, w);
        ui.paragraph(body, x, y + h * 0.42f + 30, 15, 22, Theme.alpha(Theme.TEXT, 0.72f), w - 20);
    }

    private void lyrics(PlayerApp p, Ui ui, PlayState s, float x, float y, float w, float h) {
        LyricsService.Result r = p.app.lyrics.current();
        if (s.track == null) { message(ui, "Lyrics appear here", "Start a song and they will follow along.", x, y, w, h); return; }
        if (r.state == LyricsService.State.LOADING || r.state == LyricsService.State.IDLE) { ui.ambient(); message(ui, "Looking for lyrics", "", x, y, w, h); return; }
        if (r.lyrics.isEmpty()) {
            if (!p.app.provider().allowsOutsideLyrics()) message(ui, "No lyrics for Spotify songs", "Spotify doesn't provide lyrics to other apps and doesn't allow mixing in lyrics from elsewhere. You can add your own LRC file to the lyrics folder.", x, y, w, h);
            else if (r.state == LyricsService.State.OFFLINE) message(ui, "Lyrics are unreachable", "The lyrics service didn't answer. Local LRC files still work offline.", x, y, w, h);
            else message(ui, "No lyrics found", "Put an LRC file next to the song with the same name to add them.", x, y, w, h);
            return;
        }
        float size = Math.max(22, Math.min(42, h / 22));
        if (r.lyrics != laidOut || w != laidOutWidth) layout(r.lyrics, size, w);
        boolean synced = r.lyrics.synced;
        double ms = p.app.lyricMs();
        int cur = synced ? r.lyrics.indexAt(ms) : -1;
        float rowH = size * 1.24f;
        float content = tops[lines.size()];
        if (ui.wheel != 0 && !ui.blocked && ui.inside(x, y, w, h)) {
            if (ui.time > browsingUntil) browse = focusOffset(cur, h);
            browse = Math.max(-h * 0.35f, Math.min(content - h * 0.5f, browse - ui.wheel * 90));
            browsingUntil = ui.time + 4; // return to the current line after a moment
        }
        boolean browsing = !synced || ui.time < browsingUntil;
        if (synced && browsing) ui.ambient();
        float off = ui.anim("lyroff" + System.identityHashCode(laidOut), browsing ? (synced ? browse : Math.max(-20, browse)) : focusOffset(cur, h), browsing ? 16 : 7);
        for (int i = 0; i < lines.size(); i++) {
            float top = y + tops[i] - off;
            LyricLayout l = lines.get(i);
            float lh = l.rows.size() * rowH;
            if (top > y + h || top + lh < y) continue;
            Lyrics.Line line = r.lyrics.lines.get(i);
            boolean over = synced && s.canSeek && ui.hover(x, top, w, lh);
            float target = !synced ? 0.9f : i == cur ? 1 : over ? 0.7f : browsing ? 0.45f : Math.max(0.14f, 0.4f - Math.abs(i - cur) * 0.07f);
            float a = ui.anim("ly" + i, target, 9);
            // Dissolve towards the top and bottom instead of being cut off.
            a *= Math.max(0, Math.min(1, Math.min((top + size - y) / 90, (y + h - top - lh + size * 0.4f) / 90)));
            boolean words = i == cur && !line.words.isEmpty() && !r.lyrics.estimated;
            float sung = words ? Lyrics.sungChars(line, ms) : 0;
            if (words) ui.keepMoving();
            for (int k = 0; k < l.rows.size(); k++) {
                LyricLayout.Row row = l.rows.get(k);
                float base = top + k * rowH + size;
                ui.g.setFont(l.font);
                ui.g.setColor(Theme.alpha(Theme.TEXT, words ? 0.42f : a));
                ui.g.drawString(row.text, x, base);
                if (words && sung > row.start) {
                    Shape old = ui.g.getClip();
                    ui.g.clip(new Rectangle2D.Float(x - 2, base - size * 1.1f, row.sungX(sung) + 2, rowH + 4));
                    ui.g.setColor(ui.accent);
                    ui.g.drawString(row.text, x, base);
                    ui.g.setClip(old);
                }
            }
            if (over && ui.click(x, top, w, lh)) { p.app.provider().seek(Math.max(0, line.startMs - p.app.settings.lyricOffsetMs - p.app.library.lyricOffset(s.track))); browsingUntil = 0; }
        }
    }

    private float focusOffset(int cur, float h) { return cur < 0 ? -h * 0.32f : tops[cur] - h * 0.32f; }

    private void layout(Lyrics l, float size, float w) {
        laidOut = l;
        laidOutWidth = w;
        lines.clear();
        tops = new float[l.lines.size() + 1];
        for (int i = 0; i < l.lines.size(); i++) {
            LyricLayout k = new LyricLayout(l.lines.get(i).text, Theme.font(Theme.BOLD, size, l.lines.get(i).text), w - 12);
            lines.add(k);
            tops[i + 1] = tops[i] + k.rows.size() * size * 1.24f + size * 0.62f;
        }
        browse = l.synced ? 0 : -20;
        browsingUntil = 0;
    }
}
