package dev.voxle.core.lyrics;

import java.util.Collections;
import java.util.List;

/** Parsed lyrics. Lines are ordered by start time; plain lyrics have no usable times. */
public final class Lyrics {
    public static final Lyrics NONE = new Lyrics(Collections.<Line>emptyList(), false);

    public static final class Word {
        public final long startMs, endMs;
        /** Text including any trailing space. */
        public final String text;
        public Word(long startMs, long endMs, String text) { this.startMs = startMs; this.endMs = endMs; this.text = text; }
    }

    public static final class Line {
        public final long startMs, endMs;
        public final String text;
        /** Empty unless the source supplied word timestamps. */
        public final List<Word> words;
        public Line(long startMs, long endMs, String text, List<Word> words) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.text = text;
            this.words = words;
        }
    }

    public final List<Line> lines;
    public final boolean synced;

    /** True when word times were worked out from line times rather than supplied. */
    public final boolean estimated;

    public Lyrics(List<Line> lines, boolean synced) { this(lines, synced, false); }
    Lyrics(List<Line> lines, boolean synced, boolean estimated) { this.lines = lines; this.synced = synced; this.estimated = estimated; }

    public boolean isEmpty() { return lines.isEmpty(); }

    public boolean hasWords() {
        for (Line l : lines) if (!l.words.isEmpty()) return true;
        return false;
    }

    /** Index of the line that has most recently started, or -1 before the first. */
    public int indexAt(double ms) {
        int lo = 0, hi = lines.size() - 1, r = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).startMs <= ms) { r = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return r;
    }

    /** How many characters of the line have been sung, as a fraction of a character count. */
    public static float sungChars(Line l, double ms) {
        float n = 0;
        for (Word w : l.words) {
            if (ms >= w.endMs) n += w.text.length();
            else {
                if (ms > w.startMs) n += w.text.length() * (float) ((ms - w.startMs) / Math.max(1, w.endMs - w.startMs));
                break;
            }
        }
        return n;
    }
}
