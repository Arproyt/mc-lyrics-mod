package dev.voxle.core.lyrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses LRC, including repeated line stamps, the offset tag and enhanced {@code <mm:ss.xx>} word stamps. */
public final class LrcParser {
    private static final Pattern STAMP = Pattern.compile("\\G\\s*\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD = Pattern.compile("<(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?>");
    private static final Pattern TAG = Pattern.compile("^\\s*\\[([a-zA-Z#]+):(.*)\\]\\s*$");
    /** A line with no successor, or before a long gap, stays up at most this long. */
    private static final long MAX_LINE_MS = 12000;

    private LrcParser() {}

    private static long time(Matcher m) {
        String f = m.group(3);
        long ms = 0;
        if (f != null) ms = Long.parseLong(f) * (f.length() == 1 ? 100 : f.length() == 2 ? 10 : 1);
        return Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000 + ms;
    }

    private static final class Raw {
        final long start;
        final String body;
        Raw(long start, String body) { this.start = start; this.body = body; }
    }

    private static final Pattern ANY = Pattern.compile("([\\[<])(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?([\\]>])");

    /** Multiplies every timestamp, for a slowed or sped-up version of a song. */
    static String stretch(String lrc, double factor) {
        Matcher m = ANY.matcher(lrc);
        StringBuffer b = new StringBuffer("[re:fitted to this version]\n");
        while (m.find()) {
            String f = m.group(4);
            long ms = Long.parseLong(m.group(2)) * 60000 + Long.parseLong(m.group(3)) * 1000 + (f == null ? 0 : Long.parseLong(f) * (f.length() == 1 ? 100 : f.length() == 2 ? 10 : 1));
            ms = Math.round(ms * factor);
            m.appendReplacement(b, String.format(java.util.Locale.ROOT, "%s%02d:%02d.%03d%s", m.group(1), ms / 60000, ms / 1000 % 60, ms % 1000, m.group(5)));
        }
        return m.appendTail(b).toString();
    }

    public static Lyrics parse(String text) {
        List<Raw> raw = new ArrayList<Raw>();
        List<String> plain = new ArrayList<String>();
        long offset = 0;
        if (text.startsWith("\ufeff")) text = text.substring(1);
        for (String line : text.split("\\r\\n|\\r|\\n")) {
            Matcher m = STAMP.matcher(line);
            List<Long> at = new ArrayList<Long>();
            int end = 0;
            while (m.find()) { at.add(time(m)); end = m.end(); }
            if (at.isEmpty()) {
                Matcher t = TAG.matcher(line);
                if (t.matches()) {
                    if (t.group(1).equalsIgnoreCase("offset")) try { offset = Long.parseLong(t.group(2).trim().replace("+", "")); } catch (NumberFormatException ignored) { /* bad tag */ }
                } else plain.add(line.trim());
                continue;
            }
            // Word stamps are absolute, so they only make sense when the line is not repeated.
            String body = line.substring(end);
            for (long s : at) raw.add(new Raw(s, at.size() > 1 ? WORD.matcher(body).replaceAll("") : body));
        }
        if (raw.isEmpty()) return plain(plain);
        Collections.sort(raw, new Comparator<Raw>() { @Override public int compare(Raw a, Raw b) { return Long.compare(a.start, b.start); } });
        List<Lyrics.Line> lines = new ArrayList<Lyrics.Line>();
        for (int i = 0; i < raw.size(); i++) {
            Raw r = raw.get(i);
            long next = i + 1 < raw.size() ? raw.get(i + 1).start : r.start + MAX_LINE_MS;
            Lyrics.Line l = line(r, Math.min(next, r.start + MAX_LINE_MS), offset);
            if (!l.text.isEmpty()) lines.add(l); // an empty stamp only marks where the previous line ends
        }
        return lines.isEmpty() ? Lyrics.NONE : new Lyrics(lines, true);
    }

    private static Lyrics.Line line(Raw r, long end, long offset) {
        List<Lyrics.Word> words = new ArrayList<Lyrics.Word>();
        Matcher m = WORD.matcher(r.body);
        if (!m.find()) return new Lyrics.Line(r.start - offset, end - offset, r.body.trim().replaceAll("\\s+", " "), words);
        List<Long> times = new ArrayList<Long>();
        List<String> texts = new ArrayList<String>();
        String lead = r.body.substring(0, m.start());
        if (!lead.trim().isEmpty()) { times.add(r.start); texts.add(lead); }
        do {
            long t = time(m);
            int from = m.end();
            boolean more = m.find();
            times.add(t);
            texts.add(r.body.substring(from, more ? m.start() : r.body.length()));
            if (!more) break;
        } while (true);
        StringBuilder full = new StringBuilder();
        for (int i = 0; i < texts.size(); i++) {
            String s = texts.get(i).replaceAll("\\s+", " ");
            if (full.length() == 0 || full.charAt(full.length() - 1) == ' ') s = s.replaceFirst("^ ", "");
            if (s.trim().isEmpty() && !s.equals(" ")) continue; // closing stamp
            if (s.equals(" ")) { // a stamp around the gap itself: attach the space to the previous word
                if (words.isEmpty()) continue;
                Lyrics.Word w = words.remove(words.size() - 1);
                words.add(new Lyrics.Word(w.startMs, w.endMs, w.text + " "));
                full.append(' ');
                continue;
            }
            long stop = i + 1 < times.size() ? times.get(i + 1) : end;
            words.add(new Lyrics.Word(times.get(i) - offset, Math.max(times.get(i), stop) - offset, s));
            full.append(s);
        }
        return new Lyrics.Line(r.start - offset, end - offset, full.toString().replaceAll("\\s+$", ""), words);
    }

    public static Lyrics plain(List<String> text) {
        List<Lyrics.Line> lines = new ArrayList<Lyrics.Line>();
        for (String s : text) if (!s.isEmpty()) lines.add(new Lyrics.Line(0, 0, s, Collections.<Lyrics.Word>emptyList()));
        return lines.isEmpty() ? Lyrics.NONE : new Lyrics(lines, false);
    }
}
