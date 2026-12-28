package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import dev.voxle.core.library.Album;
import dev.voxle.core.library.Mix;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.YouTube;
import dev.voxle.core.provider.SpotifyProvider;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Any named collection of songs, so one page and one card design serve them all. */
public abstract class Shelf {
    public final String id;
    protected Shelf(String id) { this.id = id; }

    public abstract String title();
    public abstract String subtitle();
    public abstract List<Track> tracks();
    /** Line above the title on the shelf's own page. */
    public String kind() { return "Playlist"; }
    /** Shown when there are no songs. */
    public String empty() { return "No songs yet"; }
    public Playlist playlist() { return null; }
    /** Service context that keeps the service's own queue going. */
    public String context() { return null; }
    public String remoteArt() { return null; }
    /** Gradient colours and icon for built-in shelves; null means use cover art. */
    public int[] tile() { return null; }
    public Icons icon() { return null; }
    public Catalog.Group group() { return null; }
    public YouTube.List2 youtube() { return null; }

    /** Finished cover image, or null when a generated tile should be used. */
    public BufferedImage cover(Voxle app, Images images) {
        if (tile() != null) return images.gradientTile(id, tile(), icon());
        List<Track> t = tracks();
        if (remoteArt() != null) return app.artwork.getUrl(remoteArt());
        List<BufferedImage> four = new ArrayList<BufferedImage>();
        for (Track x : t.subList(0, Math.min(24, t.size()))) {
            BufferedImage i = app.artwork.get(x);
            if (i != null && !shown(four, i)) four.add(i);
            if (four.size() == 4) return images.collage(four);
        }
        return four.isEmpty() ? null : four.get(0);
    }

    /** Songs of one album carry separate copies of the same picture, so compare a few pixels. */
    private static boolean shown(List<BufferedImage> have, BufferedImage i) {
        for (BufferedImage o : have) {
            if (o == i) return true;
            if (o.getWidth() != i.getWidth() || o.getHeight() != i.getHeight()) continue;
            boolean same = true;
            for (int k = 1; k < 12 && same; k++) { int x = i.getWidth() * k / 12, y = i.getHeight() * (k * 5 % 12) / 12; same = o.getRGB(x, y) == i.getRGB(x, y); }
            if (same) return true;
        }
        return false;
    }

    public String seed() { return tracks().isEmpty() ? id : tracks().get(0).key(); }

    public static String songs(int n) { return n + (n == 1 ? " song" : " songs"); }

    public static Shelf of(final Voxle app, final Playlist p) {
        return new Shelf("pl:" + p.id) {
            private Playlist now() { Playlist q = app.library.playlist(p.id); return q == null ? p : q; }
            @Override public String title() { return now().name; }
            @Override public String subtitle() { return songs(now().tracks.size()); }
            @Override public List<Track> tracks() { return now().tracks; }
            @Override public Playlist playlist() { return app.library.playlist(p.id); }
            @Override public String empty() { return "Add songs from their three-dot menu, or import a list from another app."; }
        };
    }

    public static Shelf of(final Album a) {
        return new Shelf("al:" + a.id()) {
            @Override public String title() { return a.name; }
            @Override public String subtitle() { return a.artist; }
            @Override public String kind() { return "Album by " + a.artist; }
            @Override public List<Track> tracks() { return a.tracks; }
        };
    }

    public static Shelf of(final Mix m) {
        return new Shelf("mix:" + m.id + m.tracks.hashCode()) {
            @Override public String title() { return m.title; }
            @Override public String subtitle() { return m.about; }
            @Override public String kind() { return "Made for you today"; }
            @Override public List<Track> tracks() { return m.tracks; }
            @Override public BufferedImage cover(Voxle app, Images images) {
                BufferedImage p = app.artwork.getUrl(app.catalog.artistPicture(m.lead));
                for (int i = 0; p == null && i < Math.min(6, m.tracks.size()); i++) p = app.artwork.get(m.tracks.get(i));
                return images.mixCover(p, m.title, m.id);
            }
        };
    }

    /** Everything by one artist: the user's own songs first, then the best known ones from the catalog. */
    public static Shelf artist(final Voxle app, final String name) {
        final Catalog.Group g = app.catalog.artist(name);
        return new Shelf("who:" + g.path) {
            private Object for1, for2;
            private List<Track> all = Collections.emptyList();
            @Override public String title() { return g.title; }
            @Override public String subtitle() { return g.subtitle; }
            @Override public String kind() { return g.subtitle.equals("Artist") ? "Artist" : "Artist with " + g.subtitle; }
            @Override public String empty() { return g.status; }
            @Override public String remoteArt() { return app.catalog.artistPicture(name) != null ? app.catalog.artistPicture(name) : g.art; }
            @Override public String seed() { return g.path; }
            @Override public void opened() { app.catalog.load(g); }
            @Override public List<Track> tracks() {
                if (for1 != app.library.tracks() || for2 != g.tracks) {
                    for1 = app.library.tracks();
                    for2 = g.tracks;
                    List<Track> l = new ArrayList<Track>();
                    for (Track t : app.library.tracks()) for (String n : dev.voxle.core.lyrics.SongNames.artists(t)) if (n.equalsIgnoreCase(name)) { l.add(t); break; }
                    l.addAll(g.tracks);
                    all = Collections.unmodifiableList(l);
                }
                return all;
            }
        };
    }

    /** An album, playlist, chart or artist from the public catalog. */
    public static Shelf of(final Voxle app, final Catalog.Group g) {
        return new Shelf("cat:" + g.path) {
            @Override public String title() { return g.title.isEmpty() ? g.kind : g.title; }
            @Override public String subtitle() { return g.subtitle; }
            @Override public String kind() { return g.kind.equals("Album") && !g.subtitle.isEmpty() ? "Album by " + g.subtitle : g.kind; }
            @Override public List<Track> tracks() { return g.tracks; }
            @Override public String empty() { return g.status; }
            @Override public String remoteArt() { return g.art; }
            @Override public String seed() { return g.path; }
            @Override public Catalog.Group group() { return g; }
            @Override public void opened() { app.catalog.load(g); }
        };
    }

    public static Shelf of(final SpotifyProvider sp, final SpotifyProvider.RemotePlaylist r) {
        return new Shelf("sp:" + r.id) {
            private volatile List<Track> tracks;
            private volatile String status = "Loading songs";
            @Override public String title() { return r.name; }
            @Override public String subtitle() { return "Spotify" + (r.count > 0 ? ", " + songs(r.count) : ""); }
            @Override public String kind() { return "Spotify playlist"; }
            @Override public String empty() { return status; }
            @Override public String context() { return r.uri; }
            @Override public String remoteArt() { return r.artUrl; }
            @Override public String seed() { return r.id; }
            @Override public List<Track> tracks() {
                if (tracks == null) { return Collections.emptyList(); }
                return tracks;
            }
            @Override public void opened() {
                if (tracks != null) return;
                tracks = Collections.emptyList();
                sp.playlistTracks(r, new SpotifyProvider.Callback<List<Track>>() {
                    @Override public void done(List<Track> v, String error) { tracks = Collections.unmodifiableList(v); status = error != null ? error : "This playlist is empty"; if (error != null && v.isEmpty()) tracks = null; }
                });
            }
        };
    }

    public static Shelf of(final Voxle app, final YouTube.List2 l) {
        return new Shelf("yt:" + l.id) {
            @Override public String title() { return l.title; }
            @Override public String subtitle() { return "YouTube" + (l.count > 0 ? ", " + songs(l.count) : ""); }
            @Override public String kind() { return "YouTube playlist" + (l.owner == null || l.owner.isEmpty() ? "" : " by " + l.owner); }
            @Override public String empty() { return l.status; }
            @Override public String context() { return l.id; }
            @Override public String remoteArt() { return l.artUrl; }
            @Override public String seed() { return l.id; }
            @Override public List<Track> tracks() { return l.tracks; }
            @Override public YouTube.List2 youtube() { return l; }
        };
    }

    /** Called when the shelf's page opens. */
    public void opened() {}

    public enum Fixed {
        FAVORITES("Favorites", new int[] {0xe8354f, 0xffc9c2}, Icons.HEART_FULL, "Tap the heart on a song to keep it here."),
        RECENT("Recently played", new int[] {0xf4a62a, 0x5c2a06}, Icons.CLOCK, "Songs you play will show up here."),
        DEVICE("On this device", new int[] {0x1c8f6e, 0xd6ffe9}, Icons.FOLDER_NOTE, "Add a music folder to see your songs."),
        TOP("Most played", new int[] {0x3a49e0, 0xffd84a}, Icons.CHART, "Your most played songs will show up here."),
        NEW("Recently added", new int[] {0x7ec9f2, 0x123a6b}, Icons.SPARK, "New files in your music folders will show up here.");
        final String label;
        final int[] colors;
        final Icons icon;
        final String empty;
        Fixed(String label, int[] colors, Icons icon, String empty) { this.label = label; this.colors = colors; this.icon = icon; this.empty = empty; }
    }

    public static Shelf of(final Voxle app, final Fixed f) {
        return new Shelf("fixed:" + f) {
            @Override public String title() { return f.label; }
            @Override public String subtitle() { return songs(tracks().size()); }
            @Override public String kind() { return f == Fixed.DEVICE ? "Your own files. They never leave this computer" : "Your library"; }
            @Override public String empty() { return f.empty; }
            @Override public int[] tile() { return f.colors; }
            @Override public Icons icon() { return f.icon; }
            @Override public List<Track> tracks() {
                switch (f) {
                    case FAVORITES: return app.library.favorites();
                    case RECENT: return app.library.recent();
                    case TOP: return app.library.mostPlayed();
                    case NEW: return app.library.newest();
                    default: return app.library.tracks();
                }
            }
        };
    }
}
