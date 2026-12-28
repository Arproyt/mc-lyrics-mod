package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import dev.voxle.core.TestApp;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.Track;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Developer tool: renders every screen with a demo library and writes PNGs. */
public final class UiShots {
    static final String[] ARTISTS = {"Hollow Coast", "Mira Vale", "Ferrous", "June Atlas", "Oslo Parade", "Night Ferry", "Kite Season", "Vera Quill", "Low Sun", "Palisade", "Wren & Co", "Ninth Street"};
    static final String[] ALBUMS = {"Night Shift", "Overgrown", "Low Tide", "Postcards", "Fieldnotes", "Harbor Lights", "Paper Planes", "Small Rooms", "Afterglow", "Stone & Sky", "Letters Home", "Late Bus"};
    static final String[][] TITLES = {{"Paper Lanterns", "Slow Orbit", "Copper Sky", "Undertow"}, {"Redstone Heart", "Saltwater Radio", "Moss", "Bright Side"}, {"Glass Harbor", "Every Window Lit", "Tin Roof", "Anchor"},
        {"Amber Room", "Left on Read by the Moon", "Second Summer", "Static"}, {"Tall Grass", "Cartographer", "North of Here", "Dust"}, {"Lighthouse", "Quiet Engine", "Salt", "Crossing"}, {"Tailwind", "Loose Thread", "Up There", "Folded"},
        {"Kitchen Light", "Two Keys", "Hallway", "Soft Focus"}, {"Golden Hour", "Long Shadow", "Embers", "Last Warm Day"}, {"Granite", "Cloudbreak", "Summit", "Echo Lake"}, {"Dear You", "Postmark", "Ink", "Return Address"}, {"Last Stop", "Neon Rain", "Window Seat", "Transfer"}};

    static void cover(Path p, int k) throws Exception {
        dev.voxle.core.sky.SkyDome.Sky[] s = dev.voxle.core.sky.SkyDome.Sky.values();
        BufferedImage i = s[k % s.length].preview(600, 600);
        Graphics2D g = i.createGraphics();
        Images.quality(g);
        g.setColor(new Color(255, 255, 255, 235));
        if (k % 3 == 0) g.fill(new Ellipse2D.Float(210, 180, 180, 180));
        else if (k % 3 == 1) { g.setStroke(new BasicStroke(9)); for (int n = 1; n < 5; n++) g.draw(new Ellipse2D.Float(300 - n * 48, 300 - n * 48, n * 96, n * 96)); }
        else { Path2D q = new Path2D.Float(); q.moveTo(110, 440); q.lineTo(300, 150); q.lineTo(490, 440); q.closePath(); g.fill(q); }
        g.dispose();
        ImageIO.write(i, "png", p.toFile());
    }

    static final int SONGS = 48;

    /** Real, tagged MP3 files; silence compresses to almost nothing. */
    static void songs(Path dir) throws Exception {
        List<Process> run = new ArrayList<>();
        for (int a = 0; a < 12; a++) {
            Path d = Files.createDirectories(dir.resolve("music/" + ARTISTS[a] + "/" + ALBUMS[a]));
            cover(d.resolve("cover.png"), a);
            for (int n = 0; n < 4; n++) run.add(new ProcessBuilder("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=" + (200 + a * 30) + ":sample_rate=16000", "-t", String.valueOf(150 + (a * 37 + n * 23) % 110), "-b:a", "16k",
                "-metadata", "title=" + TITLES[a][n], "-metadata", "artist=" + ARTISTS[a], "-metadata", "album=" + ALBUMS[a], d.resolve((n + 1) + " " + TITLES[a][n] + ".mp3").toString()).inheritIO().start());
        }
        for (Process q : run) q.waitFor();
    }

    static PlayerSurface surface;
    static int W, H;

    static SoftCanvas card;
    static void frames(int n) throws Exception { for (int i = 0; i < n; i++) { if (i % 6 == 0 || i == n - 1) { card.sky(); surface.draw(card, W, H); } Thread.sleep(14); } }

    static void save(String name) throws Exception { frames(50); ImageIO.write(card.out, "png", new File(name)); }

    public static void main(String[] a) throws Exception {
        W = Integer.parseInt(a[1]); H = Integer.parseInt(a[2]);
        Path dir = Files.createTempDirectory("ui");
        songs(dir);
        Files.write(dir.resolve("music/Hollow Coast/Night Shift/1 Paper Lanterns.lrc"), ("[00:01.00]we folded all our summers into paper\n[00:05.00]and set them on the water after dark\n[00:09.00]<00:09.00>one <00:09.40>for <00:09.70>every <00:10.10>name <00:10.60>I <00:10.80>still <00:11.30>remember\n[00:14.00]one for every place we left a mark\n[00:18.00]float on, float on\n[00:22.00]I'll see you where the river meets the stars\n[00:27.00]float on, float on\n[00:31.00]").getBytes("UTF-8"));
        final Voxle app = new Voxle(TestApp.platform(dir), new TestApp.FakeSink(1), new dev.voxle.core.FakeCatalog().into(TestApp.offline(dir)));
        TestApp.await("scan", 9000, () -> !app.library.isScanning() && app.library.tracks().size() == SONGS);
        List<Track> t = app.library.tracks();
        Playlist p1 = app.library.createPlaylist("Mining at 2am"), p2 = app.library.createPlaylist("Boat rides"), p3 = app.library.createPlaylist("End game");
        for (int i = 0; i < 16; i++) app.library.addToPlaylist(p1.id, t.get((i * 3 + 1) % 48));
        for (int i = 0; i < 4; i++) app.library.addToPlaylist(p2.id, t.get(i * 2));
        app.library.addToPlaylist(p3.id, t.get(33));
        for (int i = 0; i < 22; i++) app.library.played(t.get((i * 7) % 48));
        for (int i = 0; i < 12; i++) app.library.toggleFavorite(t.get(i * 4));
        card = new SoftCanvas(W, H);
        surface = new PlayerSurface(app);
        surface.show();
        int k = 0;
        for (Track x : t) if (x.title.equals("Paper Lanterns")) k = t.indexOf(x);
        app.play(t, k, null);
        app.local.seek(10700);
        TestApp.await("lyrics", 5000, () -> { app.tick(); return app.lyrics.current().state == LyricsService.State.READY; });
        frames(60);
        app.local.pause();
        app.local.seek(11000);
        for (int i = 0; i < 14; i++) for (int n = 0; n <= 14 - i; n++) app.library.listened(t.get((i * 5) % 48));
        PlayerApp q = surface.player;
        String only = a.length > 3 ? a[3] : "";
        if (only.startsWith("gif:")) { app.settings.wallpaper = "file"; app.settings.wallpaperPath = only.substring(4); frames(160); save(a[0] + "gif.png"); System.exit(0); }
        if (only.startsWith("theme:")) {
            for (Skin z : Skin.built()) if (only.equals("theme:all") || only.contains(z.id)) { q.themes.choose(z); frames(40); save(a[0] + "t-" + z.id + ".png"); }
            System.exit(0);
        }
        frames(60);
        if (only.equals("new")) {
            save(a[0] + "home.png"); surface.mouseMoved(W / 2, H / 2); surface.wheel(-10); frames(60); save(a[0] + "home2.png");
            q.open(PlayerApp.Page.SEARCH, null); save(a[0] + "idle.png");
            q.open(PlayerApp.Page.GENRE, dev.voxle.core.online.Genre.all().get(1)); frames(120); save(a[0] + "genre.png");
            for (String t9 : new String[] {"hud", "sky"}) { q.open(PlayerApp.Page.HOME, null); q.open(PlayerApp.Page.SETTINGS, t9); frames(60); save(a[0] + t9 + ".png"); }
            q.open(PlayerApp.Page.HOME, null); q.query = "paper"; q.open(PlayerApp.Page.SEARCH, null); q.query = "paper"; frames(110); save(a[0] + "search.png");
            System.exit(0);
        }
        save(a[0] + "home.png");
        surface.mouseMoved(W / 2, H / 2); surface.wheel(-9); frames(40); save(a[0] + "home2.png"); surface.wheel(-12); frames(40); save(a[0] + "home3.png");
        q.open(PlayerApp.Page.SEARCH, null); save(a[0] + "idle.png");
        q.query = "paper"; frames(80); save(a[0] + "search.png");
        q.open(Shelf.of(app, p1)); save(a[0] + "playlist.png");
        q.open(Shelf.artist(app, "Mira Vale")); frames(40); save(a[0] + "artist.png");
        q.open(PlayerApp.Page.LIBRARY, "playlists"); save(a[0] + "library.png");
        q.open(PlayerApp.Page.STYLE, null); save(a[0] + "style.png");
        for (int i = 1; i < 4; i++) { Field f = PlayerApp.class.getDeclaredField("style"); f.setAccessible(true); Field t2 = f.get(q).getClass().getDeclaredField("tab"); t2.setAccessible(true); t2.setInt(f.get(q), i); frames(30); save(a[0] + "style" + i + ".png"); }
        q.open(PlayerApp.Page.SETTINGS, null); save(a[0] + "general.png");
        q.open(PlayerApp.Page.HOME, null); q.open(PlayerApp.Page.SETTINGS, "sky"); save(a[0] + "sky.png");
        q.open(PlayerApp.Page.HOME, null); q.open(PlayerApp.Page.SETTINGS, "services"); save(a[0] + "services.png");
        q.open(PlayerApp.Page.HOME, null);
        q.togglePanel(PlayerApp.Panel.EFFECTS); save(a[0] + "effects.png");
        q.togglePanel(PlayerApp.Panel.EQUALIZER); app.settings.eq = new float[] {7, 6, 4, 1.5f, 0, 0, 0, 0, 0, 0}; app.settings.eqOn = true; save(a[0] + "eq.png");
        q.togglePanel(PlayerApp.Panel.QUEUE); save(a[0] + "queue.png");
        q.togglePanel(PlayerApp.Panel.QUEUE); q.askImport(null, "https://www.youtube.com/playlist?list=PLabcdefghijklmnop"); save(a[0] + "add.png"); q.escape();
        q.addSticker("builtin:cat"); q.addSticker("builtin:record"); save(a[0] + "stickers.png"); q.escape();
        q.showNowPlaying(true); save(a[0] + "lyrics.png");
        System.exit(0);
    }
}
