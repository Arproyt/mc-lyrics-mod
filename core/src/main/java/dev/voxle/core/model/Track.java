package dev.voxle.core.model;

import dev.voxle.core.util.Json;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable track description. {@code uri} identifies it within its provider. */
public final class Track {
    public final String provider;
    public final String uri;
    public final String title;
    public final String artist;
    public final String album;
    public final long durationMs;
    /** Remote artwork address, or null when artwork comes from the file itself. */
    public final String artUrl;

    public Track(String provider, String uri, String title, String artist, String album, long durationMs, String artUrl) {
        this.provider = provider;
        this.uri = uri;
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.album = album == null ? "" : album;
        this.durationMs = durationMs;
        this.artUrl = artUrl;
    }

    public static String count(int n) { return n + (n == 1 ? " song" : " songs"); }

    public String key() { return provider + "|" + uri; }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("provider", provider);
        m.put("uri", uri);
        m.put("title", title);
        m.put("artist", artist);
        m.put("album", album);
        m.put("durationMs", (double) durationMs);
        if (artUrl != null) m.put("artUrl", artUrl);
        return m;
    }

    public static Track fromJson(Object o) {
        String p = Json.str(o, "provider"), u = Json.str(o, "uri");
        if (p == null || u == null) return null;
        return new Track(p, u, Json.str(o, "title"), Json.str(o, "artist"), Json.str(o, "album"), (long) Json.num(o, 0, "durationMs"), Json.str(o, "artUrl"));
    }

    @Override public boolean equals(Object o) { return o instanceof Track && ((Track) o).key().equals(key()); }
    @Override public int hashCode() { return key().hashCode(); }
}
