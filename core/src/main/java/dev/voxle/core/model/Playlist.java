package dev.voxle.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable playlist snapshot. */
public final class Playlist {
    public final String id;
    public final String name;
    public final List<Track> tracks;

    public Playlist(String id, String name, List<Track> tracks) {
        this.id = id;
        this.name = name;
        this.tracks = Collections.unmodifiableList(new ArrayList<Track>(tracks));
    }

    public long durationMs() {
        long t = 0;
        for (Track k : tracks) t += k.durationMs;
        return t;
    }
}
