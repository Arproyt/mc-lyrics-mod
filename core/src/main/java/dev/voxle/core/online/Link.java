package dev.voxle.core.online;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out what a pasted text is, so one box can take links from any service, files and plain lists. */
public final class Link {
    public enum Kind {
        YOUTUBE_LIST("YouTube playlist"), YOUTUBE_SONG("YouTube song"), SPOTIFY_LIST("Spotify playlist"), SPOTIFY_OTHER("Spotify link"), APPLE_ALBUM("Apple Music album"), APPLE_LIST("Apple Music playlist"),
        DEEZER_LIST("Deezer playlist"), DEEZER_ALBUM("Deezer album"), PICTURE("Picture"), FILE("Playlist file"), FOLDER("Music folder"), SONGS("List of songs"), UNKNOWN("");
        public final String label;
        Kind(String label) { this.label = label; }
    }

    public final Kind kind;
    public final String id;
    private Link(Kind kind, String id) { this.kind = kind; this.id = id; }

    private static final Pattern SPOTIFY = Pattern.compile("(?:open\\.spotify\\.com/(?:intl-\\w+/)?|spotify:)(playlist|album|track|artist)[/:](\\w{10,})");
    private static final Pattern APPLE = Pattern.compile("(?:music|itunes)\\.apple\\.com/[^\\s?]*?(album|playlist)/(?:[^\\s/?]+/)?((?:pl\\.)?[\\w.-]+)");
    private static final Pattern DEEZER = Pattern.compile("deezer\\.com/(?:\\w{2}/)?(playlist|album)/(\\d+)");

    public static Link of(String text) {
        String s = text == null ? "" : text.trim().replaceAll("^\"|\"$", "");
        if (s.isEmpty()) return new Link(Kind.UNKNOWN, "");
        boolean one = s.indexOf('\n') < 0;
        if (one && s.matches("(?i).*(youtu\\.be|youtube\\.com).*")) {
            String l = YouTube.playlistId(s), v = YouTube.videoId(s);
            if (l != null && !(l.startsWith("RD") && v != null)) return new Link(Kind.YOUTUBE_LIST, l); // RD lists are endless mixes made for one viewer
            if (v != null) return new Link(Kind.YOUTUBE_SONG, v);
        }
        Matcher m = SPOTIFY.matcher(s);
        if (one && m.find()) return new Link(m.group(1).equals("playlist") ? Kind.SPOTIFY_LIST : Kind.SPOTIFY_OTHER, m.group(2));
        m = APPLE.matcher(s);
        if (one && m.find()) return new Link(m.group(1).equals("album") ? Kind.APPLE_ALBUM : Kind.APPLE_LIST, m.group(2));
        m = DEEZER.matcher(s);
        if (one && m.find()) return new Link(m.group(1).equals("album") ? Kind.DEEZER_ALBUM : Kind.DEEZER_LIST, m.group(2));
        if (one && s.length() < 500 && (s.indexOf('/') >= 0 || s.indexOf('\\') >= 0)) {
            File f = new File(s);
            if (f.isDirectory()) return new Link(Kind.FOLDER, s);
            if (f.isFile()) return new Link(Kind.FILE, s);
        }
        if (!one && s.split("\\R").length >= 2) return new Link(Kind.SONGS, s);
        return new Link(Kind.UNKNOWN, s);
    }
}
