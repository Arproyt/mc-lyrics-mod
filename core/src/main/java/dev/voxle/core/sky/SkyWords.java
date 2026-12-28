package dev.voxle.core.sky;

import dev.voxle.core.lyrics.Lyrics;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Splits a lyric line into the pieces that float separately, each with the time it should appear. */
final class SkyWords {
    static final class Piece {
        final String text;
        final double startMs;
        /** When the word ends; the next one starts here or later. */
        double endMs;
        /** True when the time came from the lyrics rather than from the line's own timestamp. */
        final boolean timed;
        Piece(String text, double startMs, double endMs, boolean timed) { this.text = text; this.startMs = startMs; this.endMs = endMs; this.timed = timed; }
    }

    private SkyWords() {}

    /**
     * With word timestamps every word gets its own time. Without them, all words belong to the line's time;
     * they are only offset by {@code cascadeMs} each so that they don't pop in as a block.
     */
    static List<Piece> split(Lyrics.Line line, int maxPieces, double cascadeMs) {
        List<Piece> r = new ArrayList<Piece>();
        if (!line.words.isEmpty()) {
            StringBuilder b = new StringBuilder();
            double start = 0;
            for (Lyrics.Word w : line.words) { // syllables without a trailing space join into one word
                if (b.length() == 0) start = w.startMs;
                b.append(w.text);
                if (w.text.endsWith(" ")) { r.add(new Piece(b.toString().trim(), start, w.endMs, true)); b.setLength(0); }
            }
            if (b.length() > 0) r.add(new Piece(b.toString().trim(), start, line.words.get(line.words.size() - 1).endMs, true));
            if (r.size() == 1 && line.words.size() > 2) { // languages written without spaces
                r.clear();
                for (Lyrics.Word w : line.words) if (!w.text.trim().isEmpty()) r.add(new Piece(w.text.trim(), w.startMs, w.endMs, true));
            }
        } else for (String s : words(line.text)) r.add(new Piece(s, line.startMs, line.endMs, false));

        // Join neighbours instead of dropping words when there are more than the player wants to see.
        if (r.size() > maxPieces) {
            List<Piece> joined = new ArrayList<Piece>();
            int n = r.size();
            for (int k = 0; k < maxPieces; k++) {
                int from = k * n / maxPieces, to = (k + 1) * n / maxPieces;
                StringBuilder b = new StringBuilder();
                for (int i = from; i < to; i++) b.append(i > from ? " " : "").append(r.get(i).text);
                joined.add(new Piece(b.toString(), r.get(from).startMs, r.get(to - 1).endMs, r.get(from).timed));
            }
            r = joined;
        }
        for (int i = 0; i < r.size(); i++) if (!r.get(i).timed) r.set(i, new Piece(r.get(i).text, line.startMs + i * cascadeMs, line.endMs, false));
        // The last word of a line lasts until its closing stamp, but nobody holds a note through a long pause.
        if (!r.isEmpty()) { Piece l = r.get(r.size() - 1); l.endMs = Math.min(l.endMs, l.startMs + 3600); }
        return r;
    }

    private static List<String> words(String text) {
        List<String> r = new ArrayList<String>();
        for (String s : text.trim().split("\\s+")) {
            if (s.length() < 7 || s.charAt(0) < 0x2e80) { if (!s.isEmpty()) r.add(s); continue; }
            BreakIterator b = BreakIterator.getWordInstance(Locale.ROOT);
            b.setText(s);
            StringBuilder cur = new StringBuilder();
            int from = b.first();
            for (int to = b.next(); to != BreakIterator.DONE; from = to, to = b.next()) {
                cur.append(s, from, to);
                if (cur.length() >= 3) { r.add(cur.toString()); cur.setLength(0); }
            }
            if (cur.length() > 0) r.add(cur.toString());
        }
        return r;
    }
}
