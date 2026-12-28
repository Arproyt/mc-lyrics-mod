package dev.voxle.core;

import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Answers like Deezer, Audius, Apple's lookup and YouTube's title service, with invented artists. */
public final class FakeCatalog implements AutoCloseable {
    private final HttpServer s;
    public final List<String> asked = new CopyOnWriteArrayList<String>();
    public volatile byte[] sound = new byte[0];
    public static final String[] ARTISTS = {"Hollow Coast", "Mira Vale", "Ferrous", "June Atlas", "Oslo Parade", "Night Ferry", "Kite Season", "Vera Quill", "Low Sun", "Palisade", "Glass Animals Club", "Northern Dial"};
    private static final String[] TITLES = {"Paper Lanterns", "Half the City", "Moonlight Tax", "Overtime", "Good Bones", "Seventeen Floors", "Tell It to the Rain", "Backseat Weather", "Cold Coffee", "Satellite Kids", "Long Way Down", "Porch Light"};

    public FakeCatalog() throws Exception {
        s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(Executors.newFixedThreadPool(8, r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        s.createContext("/", x -> {
            String p = x.getRequestURI().getPath(), q = x.getRequestURI().getRawQuery() == null ? "" : URLDecoder.decode(x.getRequestURI().getRawQuery(), "UTF-8");
            asked.add(p + "?" + q);
            byte[] b;
            int code = 200;
            if (p.startsWith("/pic/")) b = picture(p);
            else if (p.startsWith("/sound") || p.endsWith("/stream")) b = sound;
            else if (p.startsWith("/oembed")) b = ("{\"title\":\"Artist " + q.replaceAll(".*v=(\\w).*", "$1") + " - Video song\",\"author_name\":\"A channel\"}").getBytes("UTF-8");
            else b = json(p, q).getBytes("UTF-8");
            x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        s.start();
    }

    public String url() { return "http://127.0.0.1:" + s.getAddress().getPort(); }
    public Voxle.Endpoints into(Voxle.Endpoints e) { e.deezer = e.audius = e.itunes = e.youtubeSite = e.musicbrainz = e.wikidata = e.audiodb = url(); return e; }

    private String artist(int i) { i = Math.floorMod(i, ARTISTS.length); return "{\"id\":" + (i + 1) + ",\"name\":\"" + ARTISTS[i] + "\",\"nb_fan\":" + (91234 * (i + 3)) + ",\"picture_medium\":\"" + url() + "/pic/artist/" + i + "\",\"picture_xl\":\"" + url() + "/pic/artist/" + i + "\"}"; }
    private String track(int n) { int i = Math.floorMod(n * 5 + n / 12, ARTISTS.length); return "{\"id\":" + (1000 + n) + ",\"rank\":" + (n * 7919 % 1000) + ",\"isrc\":\"" + String.format("QZTST260%04d", n) + "\",\"title\":\"" + TITLES[Math.floorMod(n, TITLES.length)] + (n >= 12 ? " " + (n / 12 + 1) : "") + "\",\"duration\":" + (150 + n * 7 % 90) + ",\"preview\":\"" + url() + "/sound/" + n + "\",\"artist\":" + artist(i) + ",\"album\":{\"id\":" + n + ",\"title\":\"" + TITLES[(n * 3 + 1) % 12] + "\",\"cover_big\":\"" + url() + "/pic/cover/" + n + "\"}}"; }
    private String tracks(int from, int n) { StringBuilder b = new StringBuilder("{\"data\":["); for (int i = 0; i < n; i++) b.append(i > 0 ? "," : "").append(track(from + i)); return b.append("],\"total\":").append(n).append("}").toString(); }

    private String json(String p, String q) {
        if (q.contains("missing")) return "{\"data\":[]}";
        if (p.equals("/search/artist")) {
            String want = q.replaceAll(".*q=([^&]*).*", "$1");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < ARTISTS.length; i++) if (ARTISTS[i].equalsIgnoreCase(want)) b.append(artist(i));
            for (int i = 0; i < 6; i++) b.append(b.length() > 0 ? "," : "").append(artist(i + want.length()));
            return "{\"data\":[" + b + "]}";
        }
        if (p.equals("/search/album")) { StringBuilder b = new StringBuilder(); for (int i = 0; i < 9; i++) b.append(i > 0 ? "," : "").append("{\"id\":" + i + ",\"title\":\"" + TITLES[i] + "\",\"cover_big\":\"" + url() + "/pic/cover/" + (i + 40) + "\",\"artist\":" + artist(i) + "}"); return "{\"data\":[" + b + "]}"; }
        if (p.equals("/search/playlist")) { StringBuilder b = new StringBuilder(); String[] n = {"Night drive", "Gym", "Rain on glass", "Bed Wars grind", "Focus", "Throwbacks"}; for (int i = 0; i < 6; i++) b.append(i > 0 ? "," : "").append("{\"id\":" + i + ",\"title\":\"" + n[i] + "\",\"picture_big\":\"" + url() + "/pic/cover/" + (i + 60) + "\",\"nb_tracks\":" + (40 + i) + ",\"user\":{\"name\":\"somebody\"}}"); return "{\"data\":[" + b + "]}"; }
        if (p.equals("/search")) return q.contains("track:") ? "{\"data\":[]}" : q.contains("index=100") ? "{\"data\":[]}" : tracks(0, 30);
        if (p.startsWith("/track/")) return track(Integer.parseInt(p.substring(7)) - 1000);
        if (p.startsWith("/playlist/") && p.endsWith("/tracks")) { int from = Integer.parseInt(q.replaceAll(".*index=(\\d+).*", "$1")); return tracks(from, Math.min(100, 230 - from)); }
        if (p.startsWith("/playlist/")) return "{\"title\":\"Late bus home\",\"nb_tracks\":230,\"picture_big\":\"" + url() + "/pic/cover/77\",\"tracks\":" + tracks(0, 100) + "}";
        if (p.startsWith("/album/")) return "{\"title\":\"Night Shift\",\"nb_tracks\":9,\"cover_big\":\"" + url() + "/pic/cover/3\",\"artist\":" + artist(2) + ",\"tracks\":" + tracks(3, 9) + "}";
        // The next answers have the layout the real services gave in December 2026.
        if (p.startsWith("/chart/") && p.endsWith("/artists")) { StringBuilder b = new StringBuilder(); for (int i = 0; i < 10; i++) b.append(i > 0 ? "," : "").append(artist(i + p.length())); return "{\"data\":[" + b + "],\"total\":10}"; }
        if (p.startsWith("/chart/") && p.endsWith("/albums")) return json("/search/album", q);
        if (p.startsWith("/ws/2/isrc/")) return p.endsWith("0002") ? "{\"recordings\":[{\"id\":\"x\",\"relations\":[],\"title\":\"Moonlight Tax\",\"length\":164000}],\"isrc\":\"QZTST2600002\"}"
            : "{\"isrc\":\"a\",\"recordings\":[{\"relations\":[{\"type\":\"free streaming\",\"ended\":false,\"url\":{\"resource\":\"https://www.youtube.com/watch?v=VIDEOvideo1\"}},{\"type\":\"free streaming\",\"ended\":false,\"url\":{\"resource\":\"https://music.youtube.com/watch?v=AUDIOaudio1\"}},{\"type\":\"streaming\",\"ended\":false,\"url\":{\"resource\":\"https://tidal.com/track/1\"}}]}]}";
        if (p.equals("/w/api.php") && q.contains("list=search")) return "{\"query\":{\"search\":[{\"ns\":0,\"title\":\"Q1\"},{\"ns\":0,\"title\":\"Q2\"}]}}";
        if (p.equals("/w/api.php")) return "{\"entities\":{\"Q1\":{\"labels\":{\"en\":{\"value\":\"Moonlight Tax\"}},\"descriptions\":{\"en\":{\"value\":\"2011 song by Somebody Else\"}},\"claims\":{\"P1651\":[{\"mainsnak\":{\"datavalue\":{\"value\":\"WRONGwrong1\"}}}]}},"
            + "\"Q2\":{\"labels\":{\"en\":{\"value\":\"Moonlight Tax\"}},\"descriptions\":{\"en\":{\"value\":\"2022 song by " + ARTISTS[10] + "\"}},\"claims\":{\"P1651\":[{\"mainsnak\":{\"datavalue\":{\"value\":\"LONGcutLONG\"}},\"qualifiers\":{\"P2047\":[{\"datavalue\":{\"value\":{\"amount\":\"+223.0\"}}}]}},{\"mainsnak\":{\"datavalue\":{\"value\":\"RIGHTright1\"}},\"qualifiers\":{\"P2047\":[{\"datavalue\":{\"value\":{\"amount\":\"+175.0\"}}}]}}]}}}}";
        if (p.equals("/api/v1/json/123/searchtrack.php")) return "{\"track\":null}";
        if (p.startsWith("/artist/") || p.startsWith("/chart/")) return tracks(p.length() * 3 % 20, 24);
        if (p.startsWith("/v1/tracks/")) return "{\"data\":[{\"id\":\"aBc12\",\"title\":\"Free as Air\",\"duration\":201,\"is_streamable\":true,\"user\":{\"name\":\"Open Studio\"},\"artwork\":{\"480x480\":null}},{\"id\":\"dEf34\",\"title\":\"Hidden one\",\"is_streamable\":false,\"user\":{\"name\":\"X\"}},{\"id\":\"gHi56\",\"title\":\"Basement Tape\",\"duration\":188,\"is_streamable\":true,\"user\":{\"name\":\"Marrow\"}}]}";
        if (p.equals("/lookup")) return "{\"results\":[{\"wrapperType\":\"collection\",\"collectionName\":\"Harbor\",\"artistName\":\"Night Ferry\"},{\"wrapperType\":\"track\",\"trackName\":\"Salt\",\"artistName\":\"Night Ferry\",\"collectionName\":\"Harbor\",\"trackTimeMillis\":181000},{\"wrapperType\":\"track\",\"trackName\":\"Crossing\",\"artistName\":\"Night Ferry\",\"collectionName\":\"Harbor\",\"trackTimeMillis\":201000}]}";
        return "{\"error\":{\"code\":800}}";
    }

    /** Invented people: a head and shoulders in two or three inks. Covers are simple geometry. */
    private static byte[] picture(String p) throws java.io.IOException {
        int k = Integer.parseInt(p.substring(p.lastIndexOf('/') + 1));
        int[][] c = {{0xe8b04a, 0x5a2a1a, 0x1d3a5a}, {0x9fc7d8, 0xc98a62, 0xb3202a}, {0x2d2f3a, 0xe0a07a, 0xf2f2f2}, {0xd86a4a, 0x7a4a30, 0x16231c}, {0x6a8f5a, 0xf0c4a0, 0x2a2238}, {0x3a3f7a, 0x9a6040, 0xf4c542}, {0xf0d8c0, 0x4a2a20, 0x2f7f6a}, {0xb8a0d0, 0xe8b894, 0x222222}, {0x20444a, 0xc08050, 0xe8e0d0}, {0xf2a0a8, 0x6a3a28, 0x3a49a0}, {0x88b04a, 0xe8c0a0, 0x7a2030}, {0x404048, 0x8a5a40, 0xff7a3d}};
        int[] q = c[k % c.length];
        BufferedImage i = new BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        Images_quality(g);
        g.setColor(new Color(q[0])); g.fillRect(0, 0, 600, 600);
        if (p.contains("artist")) {
            g.setPaint(new java.awt.GradientPaint(0, 0, new Color(255, 255, 255, 70), 600, 600, new Color(0, 0, 0, 120))); g.fillRect(0, 0, 600, 600);
            g.setColor(new Color(q[2])); g.fill(new java.awt.geom.Ellipse2D.Float(90, 400, 420, 460));
            g.setColor(new Color(q[1]).darker()); g.fillRoundRect(255, 330, 90, 120, 40, 40);
            g.setColor(new Color(q[1])); g.fill(new java.awt.geom.Ellipse2D.Float(205, 150, 190, 240));
            g.setColor(new Color(0x1a1414)); g.fill(new java.awt.geom.Arc2D.Float(190, 110 + k % 3 * 8, 220, 220 + k % 4 * 20, 0, 180, java.awt.geom.Arc2D.CHORD));
            if (k % 3 == 0) { g.setStroke(new java.awt.BasicStroke(9)); g.drawOval(222, 245, 66, 50); g.drawOval(312, 245, 66, 50); g.drawLine(288, 268, 312, 268); }
        } else { g.setColor(new Color(q[2])); if (k % 3 == 0) g.fillOval(140, 140, 320, 320); else if (k % 3 == 1) for (int n = 0; n < 6; n++) g.fillRect(0, n * 100, 600, 46); else g.fillPolygon(new int[] {0, 600, 600}, new int[] {600, 0, 600}, 3); g.setColor(new Color(q[1])); g.fillRect(60, 480, 200, 40); }
        g.dispose();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(i, "png", o);
        return o.toByteArray();
    }
    private static void Images_quality(Graphics2D g) { g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON); }

    @Override public void close() { s.stop(0); }
}
