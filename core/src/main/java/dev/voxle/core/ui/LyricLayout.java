package dev.voxle.core.ui;

import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

/** Wraps one lyric line and maps sung characters to an x position for word highlighting. */
public final class LyricLayout {
    public static final class Row {
        public final int start, end;
        public final String text;
        public final float width;
        /** Advance after each character; length is text.length() + 1. */
        final float[] at;

        Row(String full, int start, int end, Font f) {
            this.start = start;
            this.end = end;
            this.text = full.substring(start, end);
            at = new float[text.length() + 1];
            java.awt.font.GlyphVector v = f.createGlyphVector(Theme.FRC, text);
            for (int i = 1; i <= text.length(); i++) at[i] = v.getNumGlyphs() == text.length() ? (float) v.getGlyphPosition(i).getX() : Theme.width(f, text.substring(0, i));
            width = at[text.length()];
        }

        /** X of the highlight edge when {@code sung} characters of the whole line are done. */
        public float sungX(float sung) {
            float c = Math.max(0, Math.min(text.length(), sung - start));
            int i = (int) c;
            return i >= text.length() ? width : at[i] + (at[i + 1] - at[i]) * (c - i);
        }
    }

    public final List<Row> rows = new ArrayList<Row>();
    public final Font font;
    public float width;

    public LyricLayout(String text, Font font, float maxWidth) {
        this.font = font;
        int start = 0;
        while (start < text.length()) {
            int end = text.length();
            if (Theme.width(font, text.substring(start)) > maxWidth) {
                end = start + 1;
                int lastBreak = -1;
                while (end < text.length() && Theme.width(font, text.substring(start, end + 1)) <= maxWidth) {
                    end++;
                    // Break at spaces; CJK text may break anywhere.
                    if (end < text.length() && (text.charAt(end) == ' ' || text.charAt(end) > 0x2e80)) lastBreak = end;
                }
                if (lastBreak > start) end = lastBreak;
            }
            rows.add(new Row(text, start, end, font));
            start = end;
            while (start < text.length() && text.charAt(start) == ' ') start++;
        }
        for (Row r : rows) width = Math.max(width, r.width);
    }
}
