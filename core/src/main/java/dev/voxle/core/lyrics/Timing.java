package dev.voxle.core.lyrics;

import dev.voxle.core.audio.Voice;
import java.util.ArrayList;
import java.util.List;

/**
 * Gives every word a time when the lyrics only say when a line begins. Words are spread by their syllables at a singing
 * pace; when the song itself can be listened to, they only advance while somebody is singing.
 */
public final class Timing {
    private Timing() {}

    /** Vowel groups, which is close enough to syllables for placing words. */
    public static int syllables(String word) {
        String w = word.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}]", "");
        int n = 0;
        boolean was = false;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            boolean v = "aeiouyáéíóúàèìòùâêîôûäëïöüãõåæøœ".indexOf(c) >= 0;
            if (v && !was) n++;
            was = v;
        }
        if (n > 1 && w.endsWith("e") && !w.endsWith("le") && !w.endsWith("ee")) n--;
        if (n == 0 && w.length() > 0 && w.charAt(0) > 0x2e80) n = w.length(); // one sound per character in Chinese and Japanese
        return Math.max(1, n);
    }

    static Lyrics fill(Lyrics l, Voice voice) {
        if (!l.synced || l.isEmpty()) return l;
        boolean guess = false;
        List<Lyrics.Line> r = new ArrayList<Lyrics.Line>();
        for (Lyrics.Line x : l.lines) {
            if (!x.words.isEmpty() || x.text.isEmpty()) { r.add(x); continue; }
            guess = true;
            r.add(new Lyrics.Line(x.startMs, x.endMs, x.text, spread(x, voice)));
        }
        return guess ? new Lyrics(r, true, true) : l;
    }

    private static List<Lyrics.Word> spread(Lyrics.Line x, Voice voice) {
        String[] parts = x.text.split("(?<= )");
        double[] at = new double[parts.length + 1];
        for (int i = 0; i < parts.length; i++) at[i + 1] = at[i] + syllables(parts[i]) + 0.15 + (parts[i].matches(".*[,;:.!?…]\\s*$") ? 0.6 : 0);
        double total = at[parts.length], room = x.endMs - x.startMs, span = Math.min(room * 0.9, total * 260);
        List<Lyrics.Word> w = new ArrayList<Lyrics.Word>();
        for (int i = 0; i < parts.length; i++) w.add(new Lyrics.Word(place(x, voice, at[i] / total, span), place(x, voice, at[i + 1] / total, span), parts[i]));
        return w;
    }

    private static long place(Lyrics.Line x, Voice voice, double part, double span) {
        double even = x.startMs + part * span;
        if (voice == null || part <= 0) return Math.round(even);
        // Halfway between a steady pace and the sung parts of the line: a wrong guess about the singing then does little harm.
        return Math.round((even + voice.sungPoint(x.startMs, x.startMs + span * 1.15, part)) / 2);
    }
}
