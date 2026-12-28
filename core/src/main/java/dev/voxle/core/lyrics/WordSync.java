package dev.voxle.core.lyrics;

import java.util.Locale;

/**
 * Reads the word-by-word timing LRCLIB publishes in its "lyricsfile" (a small, regular piece of YAML) and turns it into
 * enhanced LRC, the format everything else here already understands.
 */
final class WordSync {
    private WordSync() {}

    /** Enhanced LRC, or null when the text holds no usable word times. */
    static String toLrc(String yaml) {
        if (yaml == null) return null;
        StringBuilder out = new StringBuilder(), words = null;
        boolean inLines = false, inWords = false;
        int wordIndent = 0, timed = 0;
        long lineStart = -1, lineEnd = -1, last = -1;
        String word = null;
        for (String raw : yaml.split("\\r?\\n")) {
            String t = raw.trim();
            int indent = 0;
            while (indent < raw.length() && raw.charAt(indent) == ' ') indent++;
            if (!inLines) { inLines = t.equals("lines:"); continue; }
            if (indent == 0 && !t.startsWith("-") && !t.isEmpty()) break; // the next section
            if (t.startsWith("- text:") && (!inWords || indent < wordIndent)) { // a new line
                timed += line(out, words, lineStart, lineEnd);
                words = new StringBuilder();
                lineStart = lineEnd = last = -1;
                inWords = false;
                word = null;
            } else if (t.equals("words:")) { inWords = true; wordIndent = indent; }
            else if (inWords && t.startsWith("- text:")) word = scalar(t.substring(7).trim());
            else if (t.startsWith("start_ms:")) {
                long ms = number(t.substring(9));
                if (ms < 0) return null;
                if (!inWords) lineStart = ms;
                else if (word != null) {
                    if (ms < last) ms = last; // times never run backwards
                    last = ms;
                    words.append('<').append(stamp(ms)).append('>').append(word.replace('<', ' ').replace('>', ' '));
                    word = null;
                }
            } else if (!inWords && t.startsWith("end_ms:")) lineEnd = number(t.substring(7));
        }
        timed += line(out, words, lineStart, lineEnd);
        return timed < 2 ? null : out.toString();
    }

    private static int line(StringBuilder out, StringBuilder words, long start, long end) {
        if (words == null || words.length() == 0 || start < 0) return 0;
        out.append('[').append(stamp(start)).append(']').append(words);
        if (end > start) out.append('<').append(stamp(end)).append(">\n[").append(stamp(end)).append("]\n"); else out.append('\n');
        return 1;
    }

    private static long number(String s) { try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return -1; } }

    private static String stamp(long ms) { return String.format(Locale.ROOT, "%02d:%02d.%03d", ms / 60000, ms / 1000 % 60, ms % 1000); }

    /** A plain, 'single' or "double" quoted YAML value. */
    static String scalar(String s) {
        if (s.length() > 1 && s.startsWith("'") && s.endsWith("'")) return s.substring(1, s.length() - 1).replace("''", "'");
        if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) {
            StringBuilder b = new StringBuilder();
            for (int i = 1; i < s.length() - 1; i++) {
                char c = s.charAt(i);
                if (c != '\\' || i + 1 >= s.length() - 1) { b.append(c); continue; }
                c = s.charAt(++i);
                int n = c == 'x' ? 2 : c == 'u' ? 4 : 0;
                if (n > 0 && i + n < s.length()) try { b.append((char) Integer.parseInt(s.substring(i + 1, i + 1 + n), 16)); i += n; continue; } catch (NumberFormatException e) { /* keep the letter */ }
                b.append(c == 'n' || c == 't' || c == '_' ? ' ' : c);
            }
            return b.toString();
        }
        return s;
    }
}
