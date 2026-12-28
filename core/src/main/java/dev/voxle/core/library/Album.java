package dev.voxle.core.library;

import dev.voxle.core.model.Track;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Songs that share an album tag. */
public final class Album {
    public final String name, artist;
    public final List<Track> tracks;

    private Album(String name, String artist, List<Track> tracks) { this.name = name; this.artist = artist; this.tracks = tracks; }

    public String id() { return (name + "|" + tracks.get(0).uri).toLowerCase(Locale.ROOT); }

    /** Groups by album within a folder, so two different "Greatest Hits" stay apart. Most played come first. */
    public static List<Album> from(final Library lib) {
        Map<String, List<Track>> m = new LinkedHashMap<String, List<Track>>();
        for (Track t : lib.tracks()) {
            if (t.album.trim().isEmpty()) continue;
            int cut = Math.max(t.uri.lastIndexOf('/'), t.uri.lastIndexOf('\\'));
            String k = t.album.toLowerCase(Locale.ROOT) + "|" + t.uri.substring(0, Math.max(0, cut));
            if (!m.containsKey(k)) m.put(k, new ArrayList<Track>());
            m.get(k).add(t);
        }
        final Map<Album, Integer> score = new java.util.HashMap<Album, Integer>();
        List<Album> r = new ArrayList<Album>();
        for (List<Track> l : m.values()) {
            Collections.sort(l, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return a.uri.compareToIgnoreCase(b.uri); } }); // file names usually carry the track number
            String artist = l.get(0).artist;
            int n = 0;
            for (Track t : l) { if (!t.artist.equalsIgnoreCase(artist)) artist = "Various artists"; n += lib.plays(t); }
            Album a = new Album(l.get(0).album, artist, Collections.unmodifiableList(l));
            score.put(a, n);
            r.add(a);
        }
        Collections.sort(r, new Comparator<Album>() {
            @Override public int compare(Album a, Album b) {
                int c = score.get(b) - score.get(a);
                if (c == 0) c = b.tracks.size() - a.tracks.size();
                return c != 0 ? c : a.name.compareToIgnoreCase(b.name);
            }
        });
        return r;
    }
}
