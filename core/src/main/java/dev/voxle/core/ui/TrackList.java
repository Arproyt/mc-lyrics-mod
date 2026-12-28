package dev.voxle.core.ui;

import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.YouTube;
import java.awt.Color;
import java.util.List;

/** Song rows. Only visible rows are drawn, so very large libraries stay fast. */
public final class TrackList {
    public static final float ROW = 52;

    private TrackList() {}

    /** Draws rows from {@code y}; {@code top} and {@code bottom} bound the visible area. */
    public static void draw(PlayerApp p, Ui ui, String id, List<Track> tracks, Playlist playlist, String context, float x, float y, float w, float top, float bottom) {
        Track now = p.app.state().track;
        boolean playing = p.app.state().playing;
        boolean showAlbum = w > 760;
        int first = Math.max(0, (int) ((top - y) / ROW)), last = Math.min(tracks.size() - 1, (int) ((bottom - y) / ROW));
        for (int i = first; i <= last; i++) {
            Track t = tracks.get(i);
            float ry = y + i * ROW;
            boolean over = ui.hover(x, ry, w, ROW);
            boolean cur = t.equals(now);
            float a = ui.anim("row" + id + i, over ? 1 : 0, 20);
            if (cur || a > 0.01f) ui.round(x, ry + 1, w, ROW - 2, 10, Theme.veil(Math.round(cur ? 12 + 10 * a : 16 * a)));
            float cy = ry + ROW / 2;
            if (over) ui.icon(cur && playing ? Icons.PAUSE : Icons.PLAY, x + 24, cy, 17, Theme.TEXT);
            else if (cur) bars(ui, x + 24, cy, playing);
            else ui.centered(String.valueOf(i + 1), x + 24, cy + 4.6f, Theme.REGULAR, 13, Theme.FAINT, 44);
            ui.cover(p.app.artwork.get(t), t.key(), x + 48, cy - 19, 38, 7);
            float right = x + w - 12;
            boolean more = ui.iconButton("more" + id + i, Icons.MORE, right - 12, cy, 17, over ? Theme.TEXT : Theme.FAINT);
            boolean online = Catalog.streams(t), plus = online && !fromPlaylist(playlist) && ui.iconButton("add" + id + i, Icons.PLUS, right - 138, cy, 16, over ? ui.accent : Theme.FAINT);
            String d = t.durationMs > 0 ? Ui.time(t.durationMs) : "";
            ui.text(d, right - 40 - ui.width(d, Theme.REGULAR, 13), cy + 4.6f, Theme.REGULAR, 13, Theme.MUTED, 60);
            boolean fav = p.app.library.isFavorite(t), heart = false;
            if (fav || over) heart = ui.iconButton("fv" + id + i, fav ? Icons.HEART_FULL : Icons.HEART, right - 104, cy, 16, fav ? ui.accent : Theme.MUTED);
            float textW = right - (online ? 160 : 130) - (x + 100);
            float titleW = showAlbum ? textW * 0.54f : textW;
            ui.text(t.title, x + 100, cy - 2, Theme.MEDIUM, 14.5f, cur ? ui.accent : Theme.TEXT, titleW);
            ui.text(t.artist.isEmpty() ? "Unknown artist" : t.artist, x + 100, cy + 15.5f, Theme.REGULAR, 13, Theme.MUTED, titleW);
            if (showAlbum) ui.text(t.album.isEmpty() ? t.provider.equals(YouTube.ID) ? "YouTube" : t.provider.equals(Catalog.AUDIUS) ? "Audius" : "" : t.album, x + 100 + titleW + 16, cy + 4.6f, Theme.REGULAR, 13, Theme.MUTED, textW - titleW - 24);
            if (plus) p.pickPlaylist(ui, t);
            else if (heart) p.app.library.toggleFavorite(t);
            else if (more || ui.rightPressed && over) p.trackMenu(ui, t, playlist);
            else if (ui.click(x, ry, w, ROW)) {
                if (cur) p.app.togglePlay(); else p.app.play(tracks, i, context);
            }
        }
    }

    /** Compact songs in columns, filled downwards. Returns the height used. */
    public static float columns(PlayerApp p, Ui ui, String id, List<Track> tracks, int rows, float x, float y, float w) {
        int cols = w > 1250 ? 3 : 2;
        rows = Math.min(rows, (tracks.size() + cols - 1) / cols);
        float cw = (w - (cols - 1) * 18) / cols;
        Track now = p.app.state().track;
        for (int i = 0; i < Math.min(tracks.size(), rows * cols); i++) {
            Track t = tracks.get(i);
            float rx = x + i / rows * (cw + 18), ry = y + i % rows * ROW, cy = ry + ROW / 2;
            boolean over = ui.hover(rx, ry, cw, ROW), cur = t.equals(now);
            float a = ui.anim("tc" + id + i, over ? 1 : 0, 20);
            if (cur || a > 0.01f) ui.round(rx, ry + 1, cw, ROW - 2, 10, Theme.veil(Math.round(cur ? 14 + 10 * a : 18 * a)));
            ui.cover(p.app.artwork.get(t), t.key(), rx + 6, cy - 20, 40, 8);
            if (over) { ui.round(rx + 6, cy - 20, 40, 40, 8, new Color(0, 0, 0, 120)); ui.icon(cur && p.app.state().playing ? Icons.PAUSE : Icons.PLAY, rx + 26, cy, 16, Theme.TEXT); }
            ui.text(t.title, rx + 58, cy - 2, Theme.MEDIUM, 14, cur ? ui.accent : Theme.TEXT, cw - 104);
            ui.text(t.artist, rx + 58, cy + 15, Theme.REGULAR, 12.5f, Theme.MUTED, cw - 104);
            boolean more = false;
            if (over) more = ui.iconButton("tm" + id + i, Icons.MORE, rx + cw - 22, cy, 16, Theme.MUTED);
            else if (cur) bars(ui, rx + cw - 22, cy, p.app.state().playing);
            if (more || ui.rightPressed && over) p.trackMenu(ui, t, null);
            else if (ui.click(rx, ry, cw, ROW)) { if (cur) p.app.togglePlay(); else p.app.play(tracks, i, null); }
        }
        return rows * ROW;
    }

    private static boolean fromPlaylist(Playlist p) { return p != null; }

    static void bars(Ui ui, float cx, float cy, boolean moving) {
        if (moving) { ui.ambient(); ui.restless(cx - 12, cy - 12, 24, 24); }
        for (int k = 0; k < 3; k++) {
            float h = moving && ui.speed > 0 ? 5 + 9 * (float) Math.abs(Math.sin(ui.time * (3.1 + k * 0.9) + k * 1.7)) : 5;
            ui.round(cx - 7 + k * 5, cy + 7 - h, 3.2f, h, 1.4f, ui.accent);
        }
    }
}
