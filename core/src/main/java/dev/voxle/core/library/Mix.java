package dev.voxle.core.library;

import dev.voxle.core.audio.Decoders;
import dev.voxle.core.lyrics.SongNames;
import dev.voxle.core.model.Track;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Daily mixes made from the user's own songs. Each has a reason to exist: an artist, a sound such as slowed songs,
 * or a habit such as songs that haven't been played for a while. The same day always gives the same mixes.
 */
public final class Mix {
    private static final int SIZE = 30, MAX = 8;

    public final String id, title, about;
    /** Artist whose picture stands for the mix; may be empty. */
    public final String lead;
    public final List<Track> tracks;

    private Mix(String id, String title, String about, String lead, List<Track> tracks) { this.id = id; this.title = title; this.about = about; this.lead = lead; this.tracks = tracks; }

    private static String artist(Track t) { List<String> a = SongNames.artists(t); return a.isEmpty() ? "" : a.get(a.size() - 1); }

    private interface Test { boolean ok(Track t); }

    public static List<Mix> daily(final Library lib, long epochDay) {
        List<Track> all = lib.tracks();
        if (all.size() < 6) return Collections.emptyList();
        final Random r = new Random(epochDay * 1000003L + 17);
        final Map<Track, Double> weight = new HashMap<Track, Double>();
        Map<String, List<Track>> byArtist = new LinkedHashMap<String, List<Track>>();
        Map<String, String> names = new HashMap<String, String>();
        for (Track t : all) {
            weight.put(t, (1 + 2 * Math.log(1 + lib.plays(t)) + (lib.isFavorite(t) ? 2 : 0)) * (0.35 + r.nextDouble()));
            String name = artist(t), k = name.toLowerCase(Locale.ROOT);
            if (name.isEmpty()) continue;
            if (!byArtist.containsKey(k)) { byArtist.put(k, new ArrayList<Track>()); names.put(k, name); }
            byArtist.get(k).add(t);
        }
        Comparator<Track> heavyFirst = new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Double.compare(weight.get(b), weight.get(a)); } };
        final Map<String, Double> pull = new HashMap<String, Double>();
        for (Map.Entry<String, List<Track>> e : byArtist.entrySet()) { double w = 0; for (Track t : e.getValue()) w += weight.get(t); pull.put(e.getKey(), Math.sqrt(w) * (0.6 + 0.8 * r.nextDouble())); }
        List<String> order = new ArrayList<String>(byArtist.keySet());
        Collections.sort(order, new Comparator<String>() { @Override public int compare(String a, String b) { return Double.compare(pull.get(b), pull.get(a)); } });

        List<Mix> moods = new ArrayList<Mix>(), artists = new ArrayList<Mix>();
        final Set<Track> recent = new HashSet<Track>(lib.recent());
        final List<Track> top = lib.mostPlayed(), fresh = lib.newest().subList(0, Math.min(40, lib.newest().size()));
        if (top.size() >= 6) add(moods, "repeat", "On repeat", "The songs you keep coming back to", top.subList(0, Math.min(SIZE, top.size())), null, r, 6);
        add(moods, "slowed", "Slowed + reverb", "Everything you have at half speed", all, new Test() { @Override public boolean ok(Track t) { return SongNames.slowed(t); } }, r, 6);
        add(moods, "sped", "Sped up", "Faster, higher, louder", all, new Test() { @Override public boolean ok(Track t) { return SongNames.faster(t); } }, r, 6);
        if (!recent.isEmpty()) add(moods, "forgotten", "Been a while", "Songs you haven't played lately", all, new Test() { @Override public boolean ok(Track t) { return lib.plays(t) > 0 && !recent.contains(t); } }, r, 6);
        add(moods, "unheard", "Still unplayed", "In your folders, never pressed", all, new Test() { @Override public boolean ok(Track t) { return lib.plays(t) == 0 && !recent.contains(t); } }, r, 10);
        if (all.size() > 60) add(moods, "fresh", "Fresh files", "Newest in your folders", fresh, null, r, 10);
        add(moods, "lossless", "Lossless hour", "Only your best quality files", all, new Test() { @Override public boolean ok(Track t) { return Decoders.lossless(t.uri); } }, r, 12);

        List<String> small = new ArrayList<String>();
        for (String k : order) {
            List<Track> own = new ArrayList<Track>(byArtist.get(k));
            if (own.size() < 5 || artists.size() >= 4) { small.add(k); continue; }
            Collections.sort(own, heavyFirst);
            // An artist mix is mostly that artist, with company from others so it doesn't feel like an album.
            List<Track> pool = new ArrayList<Track>(own.subList(0, Math.min(18, own.size())));
            for (String o : order) { if (pool.size() >= SIZE) break; if (!o.equals(k) && r.nextInt(3) > 0) pool.add(byArtist.get(o).get(r.nextInt(byArtist.get(o).size()))); }
            artists.add(new Mix("a:" + k, names.get(k) + " mix", own.size() + " songs by them, and friends", names.get(k), Collections.unmodifiableList(spread(pool))));
        }
        // Everyone else is dealt out like cards, so each blend leads with a strong name.
        int blends = Math.max(1, Math.min(MAX - Math.min(4, artists.size()) - Math.min(3, moods.size()), small.size() / 3));
        for (int i = 0; i < blends && !small.isEmpty(); i++) {
            List<Track> pool = new ArrayList<Track>();
            List<String> who = new ArrayList<String>();
            for (int k = i; k < small.size(); k += blends) { who.add(names.get(small.get(k))); pool.addAll(byArtist.get(small.get(k))); }
            if (pool.size() < 8) { List<Track> rest = new ArrayList<Track>(all); rest.removeAll(new HashSet<Track>(pool)); Collections.shuffle(rest, r); pool.addAll(rest.subList(0, Math.min(12, rest.size()))); }
            Collections.sort(pool, heavyFirst);
            pool = spread(pool.subList(0, Math.min(SIZE, pool.size())));
            artists.add(new Mix("b:" + small.get(i), who.size() > 1 ? who.get(0) + " + " + who.get(1) : who.get(0) + " and more", who.size() > 2 ? "With " + who.get(2) + (who.size() > 3 ? ", " + who.get(3) : "") : Track.count(pool.size()), who.get(0), Collections.unmodifiableList(pool)));
        }
        // Alternate reasons, starting somewhere else each day.
        Collections.rotate(moods, (int) (epochDay % Math.max(1, moods.size())));
        List<Mix> out = new ArrayList<Mix>();
        for (int i = 0; out.size() < MAX && (i < artists.size() || i < moods.size()); i++) { if (i < artists.size()) out.add(artists.get(i)); if (i < moods.size() && out.size() < MAX) out.add(moods.get(i)); }
        return out;
    }

    private static void add(List<Mix> to, String id, String title, String about, List<Track> from, Test test, Random r, int atLeast) {
        List<Track> l = new ArrayList<Track>();
        for (Track t : from) if (test == null || test.ok(t)) l.add(t);
        if (l.size() < atLeast) return;
        Collections.shuffle(l, r);
        l = spread(l.subList(0, Math.min(SIZE, l.size())));
        String lead = "";
        for (Track t : l) if (!artist(t).isEmpty()) { lead = artist(t); break; }
        to.add(new Mix(id, title, about, lead, Collections.unmodifiableList(l)));
    }

    /** Keeps songs by the same artist apart where possible. */
    static List<Track> spread(List<Track> in) {
        List<Track> left = new ArrayList<Track>(in), out = new ArrayList<Track>();
        String last = null;
        while (!left.isEmpty()) {
            Map<String, Integer> n = new HashMap<String, Integer>();
            for (Track t : left) n.put(t.artist, n.containsKey(t.artist) ? n.get(t.artist) + 1 : 1);
            Track best = null;
            for (Track t : left) if (!t.artist.equals(last) && (best == null || n.get(t.artist) > (left.size() + 1) / 2 && n.get(best.artist) <= (left.size() + 1) / 2)) best = t;
            if (best == null) best = left.get(0);
            left.remove(best);
            out.add(best);
            last = best.artist;
        }
        return out;
    }
}
