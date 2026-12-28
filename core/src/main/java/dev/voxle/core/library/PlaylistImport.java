package dev.voxle.core.library;

import dev.voxle.core.model.Track;
import dev.voxle.core.util.Files2;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads playlists exported from other apps: Apple Music and iTunes (.txt, .xml), CSV files from Spotify exporters and
 * Google Takeout, M3U, and plain "Artist - Title" lists. Songs found in the library play as files; the rest are kept
 * as online songs that open in YouTube Music.
 */
public final class PlaylistImport {
    public static final String ONLINE = "youtube";

    public static final class Result {
        public final String name;
        public final List<Track> tracks;
        public final int local;
        Result(String name, List<Track> tracks, int local) { this.name = name; this.tracks = tracks; this.local = local; }
    }

    private static final class Song { String title = "", artist = "", album = "", uri = "", path = ""; long ms; }

    private PlaylistImport() {}

    public static Result read(File f, Library lib) throws IOException {
        if (!f.isFile()) throw new IOException("That file wasn't found");
        if (f.length() > 40L << 20) throw new IOException("That file is too large to be a playlist");
        String n = f.getName();
        return parse(n.contains(".") ? n.substring(0, n.lastIndexOf('.')) : n, Files2.extension(n), decode(Files.readAllBytes(f.toPath())), f.getParentFile(), lib);
    }

    /** Apple writes UTF-16, spreadsheets often UTF-8 with a marker. */
    static String decode(byte[] b) {
        Charset c = StandardCharsets.UTF_8;
        int skip = 0;
        if (b.length > 1 && (b[0] & 255) == 0xff && (b[1] & 255) == 0xfe) { c = StandardCharsets.UTF_16LE; skip = 2; }
        else if (b.length > 1 && (b[0] & 255) == 0xfe && (b[1] & 255) == 0xff) { c = StandardCharsets.UTF_16BE; skip = 2; }
        else if (b.length > 2 && (b[0] & 255) == 0xef && (b[1] & 255) == 0xbb) skip = 3;
        return new String(b, skip, b.length - skip, c);
    }

    /** A list copied from somewhere: one song per line, or a table copied out of iTunes or a spreadsheet. */
    public static Result text(String text, Library lib) throws IOException { return parse("Pasted songs", "txt", text, null, lib); }

    static Result parse(String name, String ext, String text, File base, Library lib) throws IOException {
        List<Song> songs;
        if (ext.equals("xml") || text.trim().startsWith("<?xml")) songs = plist(text);
        else if (ext.startsWith("m3u")) songs = m3u(text);
        else {
            String first = text.split("\\r\\n|\\r|\\n", 2)[0];
            songs = first.contains("\t") ? table(text, '\t') : ext.equals("csv") ? table(text, first.contains(";") && !first.contains(",") ? ';' : ',') : lines(text);
        }
        Map<String, Track> index = new HashMap<String, Track>();
        for (Track t : lib.tracks()) {
            index.put(norm(t.title) + "|" + norm(first(t.artist)), t);
            index.put("path|" + new File(t.uri).getName().toLowerCase(Locale.ROOT), t);
        }
        List<Track> out = new ArrayList<Track>();
        int local = 0;
        for (Song s : songs) {
            if (s.title.isEmpty() && s.path.isEmpty() && s.uri.isEmpty()) continue;
            Track t = s.path.isEmpty() ? null : index.get("path|" + new File(s.path.replace('\\', '/')).getName().toLowerCase(Locale.ROOT));
            if (t == null) t = index.get(norm(s.title) + "|" + norm(first(s.artist)));
            if (t != null) local++;
            else if (s.uri.startsWith("spotify:track:")) t = new Track("spotify", s.uri, s.title, s.artist, s.album, s.ms, null);
            else if (!s.uri.isEmpty()) t = new Track(ONLINE, s.uri, s.title.isEmpty() ? "YouTube video " + s.uri : s.title, s.artist, s.album, s.ms, "https://i.ytimg.com/vi/" + s.uri + "/mqdefault.jpg");
            else if (!s.title.isEmpty()) t = new Track(ONLINE, "q:" + (s.artist + " " + s.title).trim(), s.title, s.artist, s.album, s.ms, null);
            if (t != null && !out.contains(t)) out.add(t);
        }
        if (out.isEmpty()) throw new IOException("No songs were found in that file");
        return new Result(name.replace('_', ' ').trim(), out, local);
    }

    private static String first(String artists) { return artists.split("(?i),|;| & | feat\\.? | ft\\.? ")[0]; }

    /** Ignores case, punctuation and bracketed extras such as "(Remastered)". */
    static String norm(String s) {
        String r = s.toLowerCase(Locale.ROOT).replaceAll("[(\\[](?:feat|ft|with|remaster|official|explicit|deluxe|bonus)[^)\\]]*[)\\]]", "").replaceAll(" - (?:remaster|\\d{4} remaster).*$", "");
        String k = r.replaceAll("[^\\p{L}\\p{N}]+", "");
        return k.isEmpty() ? r.trim() : k;
    }

    private static int column(List<String> head, String... names) {
        for (String n : names) for (int i = 0; i < head.size(); i++) if (head.get(i).trim().equalsIgnoreCase(n)) return i;
        return -1;
    }

    private static String cell(List<String> row, int i) { return i >= 0 && i < row.size() ? row.get(i).trim() : ""; }

    private static List<Song> table(String text, char sep) {
        List<List<String>> rows = rows(text, sep);
        List<Song> l = new ArrayList<Song>();
        if (rows.isEmpty()) return l;
        List<String> h = rows.get(0);
        int title = column(h, "Track Name", "Name", "Title", "Song", "Song Title", "Track"), artist = column(h, "Artist Name(s)", "Artist Name", "Artist", "Artists", "Artist name(s)"),
            album = column(h, "Album Name", "Album"), ms = column(h, "Track Duration (ms)", "Duration (ms)"), sec = column(h, "Time"), uri = column(h, "Track URI", "Spotify URI", "URI"), video = column(h, "Video ID"), path = column(h, "Location");
        boolean headed = title >= 0 || video >= 0;
        for (List<String> r : rows.subList(headed ? 1 : 0, rows.size())) {
            Song s = new Song();
            if (!headed) {
                boolean timed = cell(r, 1).matches("\\d{1,3}:\\d\\d"); // songs copied out of iTunes: name, time, artist, album
                s.title = cell(r, 0);
                s.artist = cell(r, timed ? 2 : 1);
                if (timed) { s.album = cell(r, 3); String[] t = cell(r, 1).split(":"); s.ms = (Integer.parseInt(t[0]) * 60 + Integer.parseInt(t[1])) * 1000L; }
                l.add(s);
                continue;
            }
            s.title = cell(r, title);
            s.artist = cell(r, artist);
            s.album = cell(r, album);
            s.path = cell(r, path);
            s.uri = cell(r, video >= 0 ? video : uri);
            if (video >= 0 && !s.uri.matches("[\\w-]{11}")) continue;
            if (video < 0 && !s.uri.startsWith("spotify:track:")) s.uri = "";
            try { s.ms = ms >= 0 ? Long.parseLong(cell(r, ms)) : sec >= 0 ? Long.parseLong(cell(r, sec)) * 1000 : 0; } catch (NumberFormatException ignored) { /* no length */ }
            l.add(s);
        }
        return l;
    }

    /** CSV with quoted fields, which may contain separators and line breaks. */
    static List<List<String>> rows(String t, char sep) {
        List<List<String>> rows = new ArrayList<List<String>>();
        List<String> row = new ArrayList<String>();
        StringBuilder b = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i <= t.length(); i++) {
            char c = i < t.length() ? t.charAt(i) : '\n';
            if (quoted && i < t.length()) {
                if (c != '"') b.append(c);
                else if (i + 1 < t.length() && t.charAt(i + 1) == '"') { b.append('"'); i++; }
                else quoted = false;
            } else if (c == '"' && b.length() == 0 && sep != '\t') quoted = true;
            else if (c == sep) { row.add(b.toString()); b.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (b.length() > 0 || !row.isEmpty()) { row.add(b.toString()); rows.add(row); }
                row = new ArrayList<String>();
                b.setLength(0);
            } else b.append(c);
        }
        return rows;
    }

    private static List<Song> lines(String t) {
        List<Song> l = new ArrayList<Song>();
        for (String s : t.split("\\r\\n|\\r|\\n")) {
            s = s.trim().replaceFirst("^\\d{1,3}[.)]\\s+", "");
            if (!s.isEmpty()) l.add(named(s));
        }
        return l;
    }

    private static Song named(String s) {
        Song o = new Song();
        String[] p = s.split("\\s+[-–—]\\s+", 2);
        if (p.length == 2) { o.artist = p[0].trim(); o.title = p[1].trim(); } else o.title = s.trim();
        return o;
    }

    private static List<Song> m3u(String t) {
        List<Song> l = new ArrayList<Song>();
        Song next = null;
        for (String s : t.split("\\r\\n|\\r|\\n")) {
            s = s.trim();
            if (s.startsWith("#EXTINF:")) {
                int c = s.indexOf(',');
                next = named(c < 0 ? "" : s.substring(c + 1));
                try { next.ms = (long) (Double.parseDouble(s.substring(8, c < 0 ? s.length() : c).trim().split("\\s")[0]) * 1000); } catch (NumberFormatException ignored) { /* no length */ }
            } else if (!s.isEmpty() && !s.startsWith("#")) {
                if (next == null) next = named(new File(s.replace('\\', '/')).getName().replaceFirst("\\.[^.]+$", ""));
                next.path = s;
                l.add(next);
                next = null;
            }
        }
        return l;
    }

    private static final Pattern KEY = Pattern.compile("<key>(Name|Artist|Album|Total Time|Location|Track ID)</key>\\s*<(?:string|integer)>([^<]*)<");

    /** iTunes property list: tracks first, then the playlist's order. */
    private static List<Song> plist(String t) {
        Map<String, Song> byId = new HashMap<String, Song>();
        List<Song> order = new ArrayList<Song>();
        int lists = t.indexOf("<key>Playlists</key>");
        Song cur = null;
        Matcher m = KEY.matcher(lists < 0 ? t : t.substring(0, lists));
        while (m.find()) {
            String k = m.group(1), v = xml(m.group(2));
            if (k.equals("Track ID")) { cur = new Song(); byId.put(v, cur); order.add(cur); }
            else if (cur == null) continue;
            else if (k.equals("Name")) cur.title = v;
            else if (k.equals("Artist")) cur.artist = v;
            else if (k.equals("Album")) cur.album = v;
            else if (k.equals("Total Time")) try { cur.ms = Long.parseLong(v); } catch (NumberFormatException ignored) { /* no length */ }
            else if (k.equals("Location")) try { cur.path = java.net.URLDecoder.decode(v.replace("+", "%2B"), "UTF-8"); } catch (java.io.UnsupportedEncodingException | IllegalArgumentException ignored) { /* odd path */ }
        }
        if (lists < 0) return order;
        List<Song> r = new ArrayList<Song>();
        m = KEY.matcher(t.substring(lists));
        while (m.find()) if (m.group(1).equals("Track ID") && byId.containsKey(m.group(2))) r.add(byId.get(m.group(2)));
        return r.isEmpty() ? order : r;
    }

    private static String xml(String s) { return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#38;", "&").replace("&apos;", "'").replace("&amp;", "&"); }
}
