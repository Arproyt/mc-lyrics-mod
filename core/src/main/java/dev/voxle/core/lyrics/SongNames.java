package dev.voxle.core.lyrics;

import dev.voxle.core.model.Track;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Works out which song a file is, when its name is the title of an upload such as "artist - song (slowed + reverb)". */
public final class SongNames {
    enum Speed { NORMAL, SLOWED, FASTER }

    private static final Pattern GROUP = Pattern.compile("[(\\[{][^()\\[\\]{}]*[)\\]}]");
    private static final Pattern EXTRA = Pattern.compile("(?i)\\b((super|ultra|extra|perfectly)\\s+)*(slowed(\\s+down)?|sped\\s*up|speed\\s*up|nightcore|daycore|reverb(ed)?|bass\\s*boost(ed)?|8d(\\s+audio)?|official\\s+(music\\s+)?(video|audio)|lyrics?(\\s+video)?|visuali[sz]er|audio|hq|hd|4k|full\\s+(song|version)|tiktok(\\s+(remix|version|sounds?))?|to\\s+perfection)\\b");
    private static final Pattern GUEST = Pattern.compile("(?i)\\s+(ft|feat|featuring)\\.?\\s.*");
    private static final Pattern VOICELESS = Pattern.compile("(?i)\\b(instrumental|karaoke|type\\s+beat|no\\s+vocals)\\b");

    private SongNames() {}

    /** Turns decorative letters into plain ones. */
    static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFKC).replace('\uff89', '/').replaceAll("[\u3014\u3010\u300c\u300e]", "(").replaceAll("[\u3015\u3011\u300d\u300f]", ")"); }

    /** Letters only, so "s l o w e d" counts too. */
    private static String joined(Track t) { return plain(t.title).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    static Speed speed(Track t) {
        String j = joined(t);
        if (j.contains("slowed") || j.contains("daycore")) return Speed.SLOWED;
        return j.contains("spedup") || j.contains("speedup") || j.contains("nightcore") ? Speed.FASTER : Speed.NORMAL;
    }

    public static boolean slowed(Track t) { return speed(t) == Speed.SLOWED; }
    public static boolean faster(Track t) { return speed(t) == Speed.FASTER; }

    static boolean voiceless(Track t) { return VOICELESS.matcher(plain(t.title)).find(); }

    public static String clean(String s) {
        s = plain(s);
        for (String before = ""; !before.equals(s);) { before = s; s = GROUP.matcher(s).replaceAll(" "); }
        s = s.replaceAll("[|~\u2022].*", " ");
        s = EXTRA.matcher(s).replaceAll(" ");
        s = GUEST.matcher(s).replaceAll("");
        return s.replaceAll("\\s[+&x]\\s*$", " ").replaceAll("[^\\p{L}\\p{N}\\p{M} '\u2019,.&!?/+:$-]", " ").replaceAll("[\\s+&-]+$", "").replaceAll("^[\\s+-]+", "").replaceAll("\\s+", " ").trim();
    }

    /** Pairs of artist and title to look a song up by; the file's own tags come first unless it is clearly an upload. */
    public static List<String[]> pairs(Track t) {
        List<String[]> r = new ArrayList<String[]>();
        List<String[]> g = guesses(t);
        if (!clean(t.title).matches(".*\\s-+\\s.*")) add(r, clean(t.artist), clean(t.title));
        for (String[] p : g) add(r, p[0], p[1]);
        return r;
    }

    /** Names the song's artist may have, most likely first. */
    public static List<String> artists(Track t) {
        List<String> r = new ArrayList<String>();
        if (t.provider.equals("local")) { String[] p = clean(t.title).split("\\s+-+\\s+"); if (p.length >= 2) one(r, p[p.length - 2]); }
        one(r, plain(t.artist));
        return r;
    }

    private static void one(List<String> r, String artists) {
        String n = artists.split("(?i)\\s*(?:,|;|/| & | x | feat\\.? | ft\\.? | and the )\\s*")[0].trim();
        for (String s : new String[] {artists.trim(), n}) if (!s.isEmpty() && !s.equalsIgnoreCase("unknown artist") && !r.contains(s)) r.add(s);
    }

    /** Pairs of artist and title to try, most likely first. */
    static List<String[]> guesses(Track t) {
        List<String[]> r = new ArrayList<String[]>();
        String[] p = clean(t.title).split("\\s+-+\\s+|\\s*\\u2013\\s*|(?<=\\w)-\\s+");
        String artist = clean(t.artist);
        if (p.length >= 2) {
            add(r, p[p.length - 2], p[p.length - 1]);
            add(r, p[p.length - 1], p[p.length - 2]);
        }
        if (p.length > 0) add(r, artist, p[p.length - 1]);
        return r;
    }

    private static void add(List<String[]> r, String artist, String title) {
        if (title.trim().isEmpty() || artist.trim().isEmpty()) return;
        for (String[] o : r) if (o[0].equalsIgnoreCase(artist) && o[1].equalsIgnoreCase(title)) return;
        r.add(new String[] {artist.trim(), title.trim()});
    }
}
