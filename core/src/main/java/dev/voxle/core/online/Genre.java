package dev.voxle.core.online;

import dev.voxle.core.model.Track;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A kind of music to look around in. Filled in the background by {@link Catalog#load(Genre)}. */
public final class Genre {
    public final String name, about;
    /** The catalog's own number for it, or 0 when it is found by searching. */
    final int id;
    final String query, free;
    /** Words of which one has to be in a title, for styles that say so. */
    final String[] must;
    /** Background, and ink on top of it. */
    public final int paper, ink;

    public volatile List<Track> songs = Collections.emptyList(), whole = Collections.emptyList();
    public volatile List<Catalog.Artist> artists = Collections.emptyList();
    public volatile List<Catalog.Group> playlists = Collections.emptyList(), albums = Collections.emptyList();
    public volatile String status = "Loading songs";
    volatile boolean asked;
    volatile long retry;

    private Genre(String name, String about, int id, String query, String free, int paper, int ink, String... must) { this.name = name; this.about = about; this.id = id; this.query = query; this.free = free; this.paper = paper; this.ink = ink; this.must = must; }

    private static final List<Genre> ALL = new ArrayList<Genre>();
    private static void add(String name, String about, int id, String query, String free, int paper, int ink, String... must) { ALL.add(new Genre(name, about, id, query, free, paper, ink, must)); }
    static {
        add("Slowed + reverb", "Half asleep, all echo", 0, "slowed reverb", null, 0x3b2a6b, 0xf3b6ff, "slow", "reverb");
        add("Pop", "The songs stuck in everyone's head", 132, "pop hits", "Pop", 0xff6fa8, 0x4a0a2a);
        add("R&B", "Smooth voices, late hours", 165, "r&b", "R&B/Soul", 0x7b2f55, 0xffd0b8);
        add("Funk", "Bass first, everything else second", 169, "funk", "Funk", 0xf28c28, 0x3d1500);
        add("Rock", "Turn it up", 152, "rock", "Rock", 0xc62f2f, 0xffe9c9);
        add("Country", "Boots, trucks and heartbreak", 84, "country", "Country", 0xb8733a, 0xfff1d6);
        add("Hip-hop", "Bars and 808s", 116, "hip hop", "Hip-Hop/Rap", 0x24242c, 0xffd23f);
        add("Phonk", "Cowbells at midnight", 0, "phonk", null, 0x14060f, 0xff3b5c);
        add("Lo-fi", "For building until 4am", 0, "lofi beats", "Lo-Fi", 0x5b7a6a, 0xf6efd6);
        add("Sped up", "Everything, but faster", 0, "sped up", null, 0x18b7c9, 0x062b33, "sped", "speed", "nightcore");
        add("Electronic", "Made with machines", 106, "edm", "Electronic", 0x2a3cff, 0xb9ffef);
        add("Metal", "Heavier than obsidian", 464, "metal", "Metal", 0x35373f, 0xe5e8f0);
        add("Indie", "Small rooms, big feelings", 85, "indie", "Alternative", 0xe5b93c, 0x3a2a08);
        add("Drill", "Sliding bass, sharp hats", 0, "drill rap", null, 0x43505e, 0xdff4ff);
        add("K-pop", "Hooks from Seoul", 0, "k-pop", null, 0xb79bff, 0x26104f);
        add("Latin", "Reggaeton, salsa and more", 197, "latin", "Latin", 0xe84b3c, 0xfff0a8);
        add("Reggae", "Easy does it", 144, "reggae", "Reggae", 0x2f8f4e, 0xffe66b);
        add("Jazz", "Smoke and brass", 129, "jazz", "Jazz", 0x1f3f63, 0xf3d9a4);
        add("Soul", "Straight from the chest", 0, "soul classics", "R&B/Soul", 0x8f4a2b, 0xffe3bf);
        add("Classical", "Older than the lyrics", 98, "classical", "Classical", 0xd9cdb5, 0x3a2c1a);
        add("Game music", "Boss fights and title screens", 0, "video game soundtrack", null, 0x2f9a4a, 0xf2ffd0);
        add("Throwbacks", "You still know every word", 0, "2000s hits", null, 0x0f8f8a, 0xffe7a3);
        add("Sad songs", "It's fine. Everything is fine", 0, "sad songs", null, 0x35507a, 0xcfe4ff);
        add("Gym", "One more set", 0, "workout motivation", null, 0xff4d2e, 0x2b0700);
    }

    public static List<Genre> all() { return Collections.unmodifiableList(ALL); }

    boolean fits(Track t) {
        if (must.length == 0) return true;
        String s = t.title.toLowerCase(java.util.Locale.ROOT);
        for (String m : must) if (s.contains(m)) return true;
        return false;
    }
}
