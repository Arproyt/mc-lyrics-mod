package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import dev.voxle.core.audio.Decoders;
import dev.voxle.core.library.Album;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.model.Playlist;
import dev.voxle.core.model.RepeatMode;
import dev.voxle.core.model.Track;
import dev.voxle.core.online.Catalog;
import dev.voxle.core.online.Link;
import dev.voxle.core.online.YouTube;
import dev.voxle.core.provider.PlayState;
import dev.voxle.core.provider.SpotifyProvider;
import dev.voxle.core.ui.screens.HomeScreen;
import dev.voxle.core.ui.screens.LibraryScreen;
import dev.voxle.core.ui.screens.NowPlayingView;
import dev.voxle.core.ui.screens.SearchScreen;
import dev.voxle.core.ui.screens.SettingsScreen;
import dev.voxle.core.ui.screens.ShelfScreen;
import dev.voxle.core.util.FilePicker;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/** The full player: navigation, player bar, floating panels, menus and dialogs around the individual pages. */
public final class PlayerApp {
    public interface Screen { void draw(PlayerApp p, Ui ui, float x, float y, float w, float h); }

    public enum Page { HOME, SEARCH, LIBRARY, SHELF, STYLE, SETTINGS, GENRE }
    public enum Panel { NONE, EFFECTS, EQUALIZER, QUEUE }

    private static final class Route {
        final Page page;
        final Object arg;
        final int id;
        Route(Page page, Object arg, int id) { this.page = page; this.arg = arg; this.id = id; }
    }

    public static final class MenuItem {
        final Icons icon;
        final String label;
        final Runnable action;
        public MenuItem(Icons icon, String label, Runnable action) { this.icon = icon; this.label = label; this.action = action; }
    }

    public interface Submit { void accept(String text); }

    private static final class Dialog {
        String title, body, confirm, text = "", hint = "Name";
        boolean danger, field, paste, add;
        /** Picture or list filter for the file window; null hides its button. */
        String pick;
        String error;
        Submit submit;
    }

    static final float BAR = 76, HEADER = 62, GAP = 10;
    /** Where things are in this frame; themes move them. {@code left} and {@code wide} describe the page. */
    float left, wide, navX, navW, barTop, pageBottom;

    public final Voxle app;
    public final Wallpapers wallpapers = new Wallpapers();
    public final Themes themes;
    final Media media;
    final Stickers stickers;

    // What the Style page may do with pictures and stickers.
    public List<File> gifs() { return media.files(); }
    public File gifFolder() { return media.folder(); }
    public BufferedImage thumb(String path) { return media.thumb(path); }
    /** One frame of a picture, larger. */
    public BufferedImage thumb(String path, int side) { Gif g = path.isEmpty() ? null : media.picture(path, side); return g == null ? null : g.frames.get(g.frames.size() / 3); }
    public String problem(String path) { return media.problem(path); }
    public void retry(String path) { media.retry(path); }
    public void addSticker(String path) { stickers.add(path); }
    public void arrangeStickers() { stickers.arranging = true; }
    public void clearStickers() { stickers.clear(); }
    public int stickerCount() { return stickers.count(); }
    public static String[] builtStickers() { return Critters.NAMES; }
    public static String[] builtStickerLabels() { return Critters.LABELS; }
    private final dev.voxle.core.ui.screens.StyleScreen style = new dev.voxle.core.ui.screens.StyleScreen();
    private int routes;
    private Route route = new Route(Page.HOME, null, 0);
    private final Deque<Route> back = new ArrayDeque<Route>(), forward = new ArrayDeque<Route>();
    private final HomeScreen home = new HomeScreen();
    private final SearchScreen search = new SearchScreen();
    private final LibraryScreen library = new LibraryScreen();
    private final ShelfScreen shelf = new ShelfScreen();
    private final SettingsScreen settings = new SettingsScreen();
    private final dev.voxle.core.ui.screens.GenreScreen genre = new dev.voxle.core.ui.screens.GenreScreen();
    private final NowPlayingView nowPlaying = new NowPlayingView();
    private final Panels panels;
    /** Text in the search box at the top. */
    public String query = "";

    private volatile boolean fullscreen;
    private volatile Dialog dialog;
    private volatile List<MenuItem> menu;
    private volatile Panel panel = Panel.NONE;
    private Panel lastPanel = Panel.QUEUE;
    private float menuX, menuY;
    private boolean menuFresh;
    private volatile boolean closeRequested;
    private volatile boolean positionRequested;

    public PlayerApp(Voxle app) {
        this.app = app;
        this.themes = new Themes(app);
        this.media = new Media(app.platform.dataDir().resolve("gifs").toFile());
        this.stickers = new Stickers(app, media);
        this.panels = new Panels(this);
        themes.refresh();
    }

    // ---- called from other threads ----

    /** Handles Escape. Returns true when something inside the player closed, false when the player itself should. */
    public boolean escape() {
        if (menu != null) { menu = null; return true; }
        if (stickers.arranging) { stickers.arranging = false; return true; }
        if (dialog != null) { dialog = null; return true; }
        if (panel != Panel.NONE) { panel = Panel.NONE; return true; }
        if (fullscreen) { fullscreen = false; return true; }
        return false;
    }

    public boolean pollClose() { boolean c = closeRequested; closeRequested = false; return c; }
    /** True once after the user asked to position the lyrics in the world. */
    public boolean pollPosition() { boolean c = positionRequested; positionRequested = false; return c; }
    public void close() { closeRequested = true; }
    public void positionLyrics() { positionRequested = true; }

    private volatile Rectangle2D.Float covering;
    Rectangle2D.Float covering() { return covering; }
    /** True while only the page itself is open, so what a pointer changes stays where the pointer is. */
    boolean plain() { return menu == null && dialog == null && panel == Panel.NONE && !fullscreen && !stickers.arranging && !wallpapers.busy() && toastGone(); }
    /** Differs whenever something other than the pointer changed the page. */
    String state() { PlayState s = app.state(); return route.id + "|" + s.playing + s.shuffle + s.repeat + "|" + (s.track == null ? "" : s.track.key() + app.library.isFavorite(s.track)) + "|" + Theme.version + "|" + app.mode() + "|" + query + "|" + app.library.playlists().size() + app.library.tracks().size(); }
    private boolean toastGone() { Voxle.Message m = app.message(); return m == null || System.nanoTime() - m.nanos > 4000000000L; }
    /** True while something is being moved with the mouse and every movement counts. */
    boolean followsPointer() { return stickers.arranging; }

    // ---- navigation for pages ----

    public void open(Page page, Object arg) {
        fullscreen = false;
        boolean same = page == route.page && (arg == route.arg || arg instanceof Shelf && route.arg instanceof Shelf && ((Shelf) arg).id.equals(((Shelf) route.arg).id));
        if (same) return;
        if (page != Page.SEARCH && page != Page.SHELF) query = "";
        back.push(route);
        while (back.size() > 30) back.removeLast();
        forward.clear();
        route = new Route(page, arg, ++routes);
        if (arg instanceof Shelf) ((Shelf) arg).opened();
    }

    public void open(Shelf s) { open(Page.SHELF, s); }

    public void showNowPlaying(boolean lyrics) { fullscreen = true; panel = Panel.NONE; nowPlaying.showLyrics(lyrics); }
    public Object arg() { return route.arg; }
    /** Goes back, for a page whose subject was deleted. */
    public void leave() { route = back.isEmpty() ? new Route(Page.HOME, null, ++routes) : back.pop(); }

    public void togglePanel(Panel p) { panel = panel == p ? Panel.NONE : p; if (panel != Panel.NONE) lastPanel = panel; }
    public Panel panel() { return panel; }

    public void menu(Ui ui, List<MenuItem> items) {
        menu = items;
        menuX = ui.mx;
        menuY = ui.my;
        menuFresh = true;
        ui.forget("menu");
    }

    public void ask(Ui ui, String title, String confirm, String initial, Submit submit) {
        Dialog d = new Dialog();
        d.title = title; d.confirm = confirm; d.text = initial; d.submit = submit; d.field = true;
        dialog = d;
        if (ui != null) ui.focus = "dialog";
    }

    /** Asks for a folder: with Windows' own window where there is one, otherwise by its path. */
    public void askFolder(Ui ui) {
        if (FilePicker.available()) { FilePicker.pick(true, "Choose a folder with music", null, f -> app.show(app.library.addFolder(new File(f)))); app.show("Choose a folder in the window that opens"); return; }
        ask(ui, "Add a music folder", "Add folder", "", t -> app.show(app.library.addFolder(new File(t.trim().replaceAll("^\"|\"$", ""))))); // Windows' "Copy as path" adds quotes
        dialog.body = "In File Explorer, hold Shift, right-click the folder and choose “Copy as path”. Then paste it here.";
        dialog.hint = "C:\\Users\\you\\Music";
        dialog.paste = true;
    }

    /** One box for links from any service, files and copied lists. Picks up a link that is already on the clipboard. */
    public void askImport(Ui ui) { askImport(ui, app.platform.clipboard()); }

    public void askImport(Ui ui, String c) {
        if (c == null) c = "";
        Link.Kind k = Link.of(c).kind;
        boolean useful = k != Link.Kind.UNKNOWN && k != Link.Kind.SONGS && k != Link.Kind.SPOTIFY_OTHER;
        ask(ui, "Add music", "Add", useful ? c.trim() : "", null);
        dialog.add = dialog.paste = true;
        dialog.pick = FilePicker.LISTS;
        dialog.body = "Paste a playlist link from YouTube, Spotify or Deezer, or an Apple Music album link. A list with one song per line works too, and so do songs copied from iTunes.";
        dialog.hint = "Paste a link here";
    }

    private void add(Dialog d) {
        String problem = app.add(d.text, (p, other) -> {
            if (p != null) open(Shelf.of(app, p));
            else if (other instanceof YouTube.List2) open(Shelf.of(app, (YouTube.List2) other));
            else if (other instanceof Catalog.Group) open(Shelf.of(app, (Catalog.Group) other));
            else if (other instanceof SpotifyProvider.RemotePlaylist) open(Shelf.of(app.spotify, (SpotifyProvider.RemotePlaylist) other));
        });
        if (problem == null) { dialog = null; return; }
        d.error = problem;
    }

    public void askPicture(Ui ui, Submit then) {
        ask(ui, "Use your own picture or GIF", "Use it", "", t -> then.accept(t.trim().replaceAll("^\"|\"$", "")));
        dialog.body = FilePicker.available() ? "Choose a GIF, PNG or JPG file. You can also drop files into Voxle's gifs folder; they show up on the Style page by themselves."
            : "Paste the path of a GIF, PNG or JPG file. Files in Voxle's gifs folder show up on the Style page by themselves.";
        dialog.hint = "C:\\Users\\you\\Pictures\\sky.gif";
        dialog.paste = true;
        dialog.pick = FilePicker.PICTURES;
    }

    public void confirm(String title, String body, String confirm, final Runnable yes) {
        Dialog d = new Dialog();
        d.title = title; d.body = body; d.confirm = confirm; d.danger = true;
        d.submit = t -> yes.run();
        dialog = d;
    }

    public void newPlaylist(Ui ui) { ask(ui, "New playlist", "Create", "", n -> open(Shelf.of(app, app.library.createPlaylist(n)))); }

    /** The actions available on any track. {@code inPlaylist} is the local playlist it is shown in, if any. */
    public void trackMenu(final Ui ui, final Track t, final Playlist inPlaylist) {
        List<MenuItem> m = new ArrayList<MenuItem>();
        final boolean local = t.provider.equals("local"), here = local || Catalog.streams(t);
        if (here) {
            m.add(new MenuItem(Icons.NEXT, "Play next", () -> { app.local.playNext(t); app.show("Playing next: " + t.title); }));
            m.add(new MenuItem(Icons.QUEUE, "Add to queue", () -> { app.local.addLast(t); app.show("Added to the queue: " + t.title); }));
        }
        m.add(new MenuItem(Icons.PLUS, "Add to playlist", () -> pickPlaylist(ui, t)));
        final boolean fav = app.library.isFavorite(t);
        m.add(new MenuItem(fav ? Icons.HEART_FULL : Icons.HEART, fav ? "Remove from favorites" : "Add to favorites", () -> app.library.toggleFavorite(t)));
        if (!t.artist.isEmpty()) m.add(new MenuItem(Icons.PERSON, "Go to artist", () -> openArtist(t)));
        if (Catalog.sample(t)) m.add(new MenuItem(Icons.PLAY, "Play a 30-second sample", () -> app.sample(t)));
        if (Catalog.sample(t)) m.add(new MenuItem(Icons.LINK, "Look it up on YouTube Music", () -> app.searchInBrowser(t.artist + " " + t.title)));
        if (local) for (final Album a : app.albums()) if (a.tracks.contains(t)) { m.add(new MenuItem(Icons.LIBRARY, "Go to album", () -> open(Shelf.of(a)))); break; }
        if (inPlaylist != null) {
            m.add(new MenuItem(Icons.BACK, "Move up", () -> app.library.moveInPlaylist(inPlaylist.id, t, -1)));
            m.add(new MenuItem(Icons.FORWARD, "Move down", () -> app.library.moveInPlaylist(inPlaylist.id, t, 1)));
            m.add(new MenuItem(Icons.TRASH, "Remove from playlist", () -> app.library.removeFromPlaylist(inPlaylist.id, t)));
        }
        if (local) {
            final File file = new File(t.uri);
            m.add(new MenuItem(Icons.CLOSE, "Hide from library", () -> { app.library.hide(t.uri); app.show("Hidden. Bring it back in Settings, Sound"); }));
            if (!app.library.folders().contains(file.getParent())) m.add(new MenuItem(Icons.CLOSE, "Hide folder “" + file.getParentFile().getName() + "”", () -> confirm("Hide this folder?", "Everything in “" + file.getParentFile().getName() + "” leaves your library. No files are deleted.", "Hide", () -> app.library.hide(file.getParent()))));
        }
        if (local) m.add(new MenuItem(Icons.FOLDER, "Show in folder", () -> app.platform.openFolder(new File(t.uri).getParentFile().toPath())));
        if (t.provider.equals(SpotifyProvider.ID)) m.add(new MenuItem(Icons.LINK, "Open in Spotify", () -> { String[] p = t.uri.split(":"); if (p.length == 3) app.platform.openUrl("https://open.spotify.com/" + p[1] + "/" + p[2]); }));
        if (t.provider.equals(YouTube.ID)) m.add(new MenuItem(Icons.LINK, "Open in YouTube Music", () -> app.platform.openUrl(YouTube.page(t, null))));
        menu(ui, m);
    }

    public void openArtist(Track t) { List<String> n = dev.voxle.core.lyrics.SongNames.artists(t); if (!n.isEmpty()) open(Shelf.artist(app, n.get(n.size() > 1 && !t.provider.equals("local") ? 1 : 0))); }

    /** Lists playlists to add a song to. */
    public void pickPlaylist(final Ui ui, final Track t) {
        List<MenuItem> m = new ArrayList<MenuItem>();
        m.add(new MenuItem(Icons.PLUS, "New playlist", () -> ask(ui, "New playlist", "Create", "", n -> app.addToPlaylist(app.library.createPlaylist(n), t))));
        List<Playlist> all = app.library.playlists();
        for (final Playlist p : all.subList(0, Math.min(12, all.size()))) m.add(new MenuItem(Icons.PLAYLISTS, p.name, () -> app.addToPlaylist(p, t)));
        float x = menuX, y = menuY;
        boolean submenu = menu != null || Math.abs(ui.mx - x) > 300;
        menu(ui, m);
        if (submenu && y > 0) { menuX = x; menuY = y; }
    }

    public void playShelf(Shelf s, boolean shuffled) {
        s.opened();
        List<Track> t = s.tracks();
        if (t.isEmpty()) { open(s); return; }
        if (shuffled) { t = new ArrayList<Track>(t); Collections.shuffle(t); }
        app.play(t, 0, shuffled ? null : s.context());
    }

    // ---- drawing ----

    private BufferedImage shell;
    private String shellKey = "";

    /** Decides where everything goes, from the theme and the window's size. */
    private void arrange(Ui ui) {
        Skin k = Theme.skin;
        boolean side = k.nav == Skin.Nav.SIDEBAR && ui.w >= 1080;
        navW = side ? 236 : 68;
        navX = k.right ? ui.w - navW - GAP : GAP;
        left = k.right ? GAP : navW + 2 * GAP;
        wide = ui.w - navW - 3 * GAP;
        barTop = k.docked ? ui.h - BAR : ui.h - BAR - GAP;
        pageBottom = barTop - GAP;
    }

    /** The panels behind the page, the navigation and the player bar, painted once. The wallpaper shows through them. */
    private BufferedImage shell(Ui ui) {
        int pw = Math.round(ui.w * ui.scale), ph = Math.round(ui.h * ui.scale);
        String key = pw + "x" + ph + ":" + Theme.version + ":" + navW;
        if (key.equals(shellKey)) return shell;
        shellKey = key;
        shell = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB_PRE);
        java.awt.Graphics2D g = shell.createGraphics();
        Images.quality(g);
        g.scale(ui.scale, ui.scale);
        java.awt.Graphics2D old = ui.g;
        ui.g = g;
        BufferedImage page = ui.page;
        ui.page = null;
        Skin k = Theme.skin;
        g.clip(Ui.shape(0, 0, ui.w, ui.h, 18));
        Color fill = Theme.alpha(Theme.PANEL, k.solid);
        ui.panel(navX, GAP, navW, pageBottom - GAP, 14, fill);
        ui.panel(left, HEADER, wide, pageBottom - HEADER, 14, fill);
        if (k.docked) { ui.round(0, barTop, ui.w, BAR, 0, Theme.alpha(Theme.PANEL, Math.max(k.solid, 0.92f))); ui.round(0, barTop, ui.w, Math.max(1, k.border), 0, Theme.alpha(Theme.LINE, k.border > 0 ? 1 : 0.35f)); }
        else ui.panel(GAP, barTop, ui.w - 2 * GAP, BAR, 14, Theme.alpha(Theme.PANEL, Math.max(k.solid, 0.92f)));
        ui.g = old;
        ui.page = page;
        g.dispose();
        return shell;
    }

    /** Picture of the artist who is playing, or null. */
    public BufferedImage artistArt() { return app.artwork.getUrl(app.catalog.artistPicture(app.state().track)); }

    private Backdrop.Scene scene;
    private Ui lastUi;
    private Backdrop.Live live;
    private float liveX, liveY, liveW, liveH;

    /** Lets a page show something drawn by the graphics card, for this frame only. */
    public void live(Backdrop.Live l, float x, float y, float w, float h) { live = l; liveX = x; liveY = y; liveW = w; liveH = h; }

    /** What the surface draws behind and above the picture just painted. */
    Backdrop.Scene scene() { return scene; }

    private void backdrop(Ui ui, Track t, BufferedImage art) {
        Backdrop.Scene b = new Backdrop.Scene();
        Skin k = Theme.skin;
        int pw = Math.round(ui.w * ui.scale), ph = Math.round(ui.h * ui.scale);
        float radius = Theme.corner(18, ui.w, ui.h) * ui.scale;
        String path = app.settings.wallpaperPath;
        b.gif = app.settings.wallpaper.equals("file") && !path.isEmpty() ? media.wall(path, pw, ph, radius) : null;
        b.dim = app.settings.wallpaperDim;
        b.dimColor = k.shell;
        if (b.gif == null) {
            BufferedImage from = art;
            if (app.settings.wallpaper.equals("artist")) {
                BufferedImage a = artistArt();
                from = a != null ? a : art;
                if (from == null) { List<dev.voxle.core.library.Mix> m = app.mixes(); if (!m.isEmpty()) from = app.artwork.getUrl(app.catalog.artistPicture(m.get(0).lead)); }
            }
            b.wall = wallpapers.window(app.settings, ui.images, from, t == null ? "none" : t.key(), app.settings.accentFromCover && art != null ? Theme.accentOf(art) : app.settings.accent, pw, ph, radius);
        }
        b.drift = app.settings.lite ? Skin.Drift.NONE : k.drift;
        b.tint = k.drift == Skin.Drift.PETALS ? 0xff8fb4 : k.drift == Skin.Drift.EMBERS ? 0xffa24a : k.drift == Skin.Drift.RAIN ? 0xcfe2ff : k.light() && k.drift != Skin.Drift.BUBBLES && k.drift != Skin.Drift.SNOW ? k.accent : 0xffffff;
        b.veil = k.veil;
        b.stickers = stickers.draw();
        b.live = live;
        b.lx = liveX * ui.scale; b.ly = liveY * ui.scale; b.lw = liveW * ui.scale; b.lh = liveH * ui.scale;
        scene = b;
    }

    void draw(Ui ui) {
        themes.refresh();
        if (wallpapers.busy()) ui.ambient(); // a picture is on its way
        arrange(ui);
        live = null;
        PlayState s = app.state();
        BufferedImage art = app.artwork.get(s.track);
        Color target = new Color(app.settings.accentFromCover && s.track != null ? Theme.accentOf(art) : app.settings.accent);
        if (Theme.skin.light() && app.settings.accentFromCover) target = Theme.mix(target, Color.BLACK, 0.45f); // cover colours are pale, so they need depth on paper
        ui.accent = new Color(clamp(ui.anim("acR", target.getRed(), 5)), clamp(ui.anim("acG", target.getGreen(), 5)), clamp(ui.anim("acB", target.getBlue(), 5)));
        ui.onAccent = ui.accent.getRed() * 0.3f + ui.accent.getGreen() * 0.59f + ui.accent.getBlue() * 0.11f > 140 ? Theme.skin.light() ? new Color(0x141414) : Theme.INK : Color.WHITE;
        if (ui.onAccent != Color.WHITE && ui.onAccent.getRed() + ui.onAccent.getGreen() + ui.onAccent.getBlue() > 380) ui.onAccent = new Color(0x141414);

        boolean overlay = menu != null || dialog != null || stickers.arranging;
        float open = ui.anim("full", fullscreen ? 1 : 0, 13), pop = ui.anim("panel", panel != Panel.NONE ? 1 : 0, 20);
        Rectangle2D.Float pr = panels.bounds(ui, lastPanel, fullscreen);
        boolean modal = panel == Panel.EFFECTS || panel == Panel.EQUALIZER;
        boolean outside = modal && !overlay && ui.pressed && !pr.contains(ui.mx, ui.my) && !(ui.my > barTop && !fullscreen) && !(fullscreen && nowPlaying.overPanelButtons(ui));
        ui.covered = panel != Panel.NONE ? pr : null;
        covering = ui.covered;
        ui.blocked = overlay || fullscreen;
        if (open < 0.999f) {
            ui.replace(shell(ui));
            float x = left, y = HEADER, w = wide, h = pageBottom - HEADER;
            boolean was = ui.blocked;
            if (modal) ui.blocked = true;
            float enter = Math.round(ui.animFrom("page" + route.id, 14, 0, 15) * ui.scale) / ui.scale;
            Composite page = enter > 0 ? ui.faded(1 - enter / 14) : ui.g.getComposite();
            ui.g.translate(0, enter);
            Shape clip = ui.clip(x, y - enter, w, h);
            screen().draw(this, ui, x, y, w, h);
            ui.unclip(clip);
            ui.g.translate(0, -enter);
            ui.opaque(page);
            nav(ui, s, art);
            header(ui, true);
            ui.blocked = was;
            playerBar(ui, s, art);
            tip(ui);
            if (hint != null) { float tw = ui.width(hint, Theme.MEDIUM, 13.5f) + 26, hx = Math.min(ui.w - tw - 8, ui.mx + 14), hy = Math.max(6, ui.my - 40); ui.round(hx, hy, tw, 30, 12, Theme.SURFACE); ui.text(hint, hx + 13, hy + 20, Theme.MEDIUM, 13.5f, Theme.TEXT, tw); }
            hint = null;
        }
        ui.blocked = overlay || !fullscreen;
        if (open > 0.001f) {
            Composite old = ui.g.getComposite();
            if (open < 1) ui.g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, open));
            BufferedImage face = artistArt();
            if (face != null) ui.stage(face, art, s.track.key(), open >= 0.999f); else ui.windowBackdrop(art, s.track == null ? "none" : s.track.key(), 18, open >= 0.999f);
            header(ui, false);
            nowPlaying.draw(this, ui, 0, HEADER, ui.w, ui.h - HEADER);
            ui.g.setComposite(old);
        }
        ui.covered = null;
        ui.blocked = overlay;
        if (pop > 0.002f) panels.draw(ui, lastPanel, pr, pop, panel == Panel.NONE);
        if (outside) panel = Panel.NONE;
        ui.blocked = false;
        if (stickers.arranging) stickers.arrange(this, ui);
        dialog(ui);
        menu(ui);
        toast(ui);
        backdrop(ui, s.track, art);
        if (fullscreen && open > 0.5f) scene.stickers = Collections.emptyList();
    }

    private static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v))); }

    private Screen screen() {
        switch (route.page) {
            case SEARCH: return search;
            case LIBRARY: return library;
            case SHELF: return shelf;
            case SETTINGS: return settings;
            case STYLE: return style;
            case GENRE: return genre;
            default: return home;
        }
    }

    private void header(Ui ui, boolean main) {
        float cy = HEADER / 2 + 1;
        String[] modes = app.platform.bedWars() ? new String[] {"Player", "Sky Lyrics", "Hidden", "Bed Wars"} : new String[] {"Player", "Sky Lyrics", "Hidden"};
        float w = ui.segmentedWidth(modes), end = main ? left + wide : ui.w - 16;
        ui.solid = main;
        if (main) {
            if (ui.boxButton("back", Icons.BACK, left, cy, !back.isEmpty()) && !back.isEmpty()) { forward.push(route); route = back.pop(); }
            if (ui.boxButton("fwd", Icons.FORWARD, left + 42, cy, !forward.isEmpty()) && !forward.isEmpty()) { back.push(route); route = forward.pop(); }
            float sw = Math.min(520, end - left - w - 160);
            boolean had = "search".equals(ui.focus);
            String q = ui.field("search", query, "Search any song, or paste a link", left + 90, cy - 19, sw, 38, Icons.SEARCH, 14.5f);
            if (!q.equals(query) || !had && "search".equals(ui.focus)) { query = q; open(Page.SEARCH, null); }
            if (!query.isEmpty() && ui.iconButton("clearq", Icons.CLOSE, left + 90 + sw - 20, cy, 13, Theme.MUTED)) { query = ""; ui.focus = "search"; }
        } else if (ui.iconButton("collapse", Icons.BACK, 32, cy, 21, Theme.TEXT)) fullscreen = false;
        int hit = ui.segmented("mode", end - 46 - w, cy - 16, modes, app.mode().ordinal());
        if (hit >= 0) {
            app.setMode(DisplayMode.values()[hit]);
            if (hit > 0) closeRequested = true; // these modes are about the game view, so go there
        }
        if (ui.boxButton("close", Icons.CLOSE, end - 36, cy, true)) closeRequested = true;
        ui.solid = false;
    }

    private String navTip;
    private float navTipY;

    private void mark(Ui ui, float x, float y) { Critters.mark(ui.g, x - 3, y - 4, 32); }

    private void nav(Ui ui, PlayState s, BufferedImage art) {
        boolean full = navW > 100;
        float x = navX, w = navW, mid = x + w / 2, y = GAP;
        navTip = null;
        mark(ui, full ? x + 20 : mid - 13, y + 17);
        if (full) ui.text("Voxle", x + 56, y + 37, Theme.DISPLAY, 22, Theme.TEXT, w - 66);
        Icons[] icons = {Icons.HOME, Icons.SEARCH, Icons.LIBRARY, Icons.LYRICS, Icons.BRUSH, Icons.SETTINGS};
        String[] names = {"Home", "Search", "Library", "Lyrics", "Style", "Settings"};
        Page[] pages = {Page.HOME, Page.SEARCH, Page.LIBRARY, null, Page.STYLE, Page.SETTINGS};
        float row = full ? 38 : 44;
        y += full ? 60 : 56;
        int chosen = -1;
        for (int i = 0; i < pages.length; i++) if (pages[i] == route.page || route.page == Page.GENRE && pages[i] == Page.SEARCH) chosen = i;
        if (chosen >= 0 && Theme.skin.shape != Skin.Shape.MENU) { // one piece of jelly that hops to the page you chose
            float to = y + chosen * row, sy = ui.spring("navsel", to), far = Math.min(1, Math.abs(sy - to) / 60), bx = full ? x + 10 : mid - 21, bw = full ? w - 20 : 42, bh = full ? 36 : 42;
            ui.round(bx + far * 5, sy - far * 3, bw - far * 10, bh + far * 6, 9, ui.accent);
        }
        for (int i = 0; i < icons.length; i++, y += row) {
            boolean sel = i == chosen;
            float bx = full ? x + 10 : mid - 21, bw = full ? w - 20 : 42, bh = full ? 36 : 42;
            boolean over = ui.hover(bx, y, bw, bh);
            float a = ui.anim("rail" + i, sel ? 1 : over ? 0.5f : 0, 16);
            if (Theme.skin.shape == Skin.Shape.MENU) { if (sel) cursor(ui, bx + 3, y + bh / 2); } // the selection is a cursor, as in old menus
            else if (a > 0.01f && !sel) ui.round(bx, y, bw, bh, 9, Theme.alpha(Theme.HOVER, a));
            boolean menuLook = Theme.skin.shape == Skin.Shape.MENU;
            Color c = sel ? menuLook ? ui.accent : ui.onAccent : Theme.mix(Theme.MUTED, Theme.TEXT, Math.min(1, a * 2));
            float ix = full ? bx + (menuLook ? 28 : 20) : mid;
            if (full || !menuLook || !sel) ui.icon(icons[i], ix, y + bh / 2, full ? 18 : 21, c);
            if (full) ui.text(names[i], ix + 20, y + bh / 2 + 5, Theme.MEDIUM, 14.5f, c, bw - 50); else if (over) tip(names[i], y + 21);
            if (ui.click(bx, y, bw, bh)) {
                if (pages[i] == null) showNowPlaying(true);
                else { open(pages[i], null); if (pages[i] == Page.SEARCH) ui.focus = "search"; }
            }
        }
        y += full ? 14 : 8;
        if (full) {
            if (ui.wideButton("addmusic", "Add music", Icons.PLUS, x + 12, y, w - 24)) addMenu(ui);
            y += 50;
        }
        // Collections, scrolled when there are many.
        List<Shelf> all = new ArrayList<Shelf>();
        for (Shelf.Fixed f : new Shelf.Fixed[] {Shelf.Fixed.FAVORITES, Shelf.Fixed.RECENT, Shelf.Fixed.DEVICE}) all.add(Shelf.of(app, f));
        all.addAll(playlists());
        float card = full && s.track != null && pageBottom - y > 330 ? 158 : 0;
        float bottom = pageBottom - 6 - card, vh = bottom - y, step = full ? 48 : 51, content = all.size() * step + (full ? 4 : 48);
        Shape clip = ui.clip(x + 2, y, w - 4, vh);
        float off = ui.scroll("rail", x, y, w, vh, content), at = y - off;
        for (Shelf f : all) {
            if (at > y - step && at < bottom) {
                boolean sel = route.page == Page.SHELF && route.arg instanceof Shelf && ((Shelf) route.arg).id.equals(f.id);
                float bx = full ? x + 10 : mid - 21, bw = full ? w - 22 : 42, bh = full ? 46 : 42;
                boolean over = ui.hover(bx, at, bw, bh);
                float a = ui.anim("rs" + f.id, sel ? 1 : over ? 0.55f : 0, 16);
                if (full) {
                    if (a > 0.01f) ui.round(bx, at, bw, bh, 9, Theme.alpha(Theme.HOVER, a));
                    ui.picture(f.cover(app, ui.images), f.seed(), bx + 5, at + 5, 36, 7);
                    ui.text(f.title(), bx + 51, at + 20, Theme.MEDIUM, 13.5f, sel ? ui.accent : Theme.TEXT, bw - 58);
                    ui.text(f.subtitle(), bx + 51, at + 36, Theme.REGULAR, 11.5f, Theme.MUTED, bw - 58);
                } else {
                    ui.picture(f.cover(app, ui.images), f.seed(), mid - 21, at, 42, 10);
                    if (a > 0.01f) ui.round(mid - 21, at, 42, 42, 10, Theme.veil(Math.round(38 * a)));
                    if (sel) ui.round(x + 4, at + 8, 3.5f, 26, 1.75f, ui.accent);
                    if (over) tip(f.title(), at + 21);
                }
                if (ui.click(bx, at, bw, bh)) open(f);
            }
            at += step;
        }
        if (!full && at < bottom) {
            boolean over = ui.hover(mid - 21, at, 42, 42);
            ui.round(mid - 21, at, 42, 42, 10, over ? Theme.HOVER : Theme.RAISED);
            ui.icon(Icons.PLUS, mid, at + 21, 17, over ? Theme.TEXT : Theme.MUTED);
            if (over) tip("Add music", at + 21);
            if (ui.click(mid - 21, at, 42, 42)) addMenu(ui);
        }
        ui.unclip(clip);
        if (card > 0) artistCard(ui, s.track, art, x + 12, pageBottom - card + 2, w - 24, card - 14);
    }

    /** The artist who is playing, with their picture. Opens their page. */
    private void artistCard(Ui ui, Track t, BufferedImage art, float x, float y, float w, float h) {
        BufferedImage face = artistArt();
        List<String> names = dev.voxle.core.lyrics.SongNames.artists(t);
        String name = names.isEmpty() ? app.provider().displayName() : names.get(0);
        ui.banner(face != null ? face : art != null ? art : ui.images.plain(t.key()), "ac", x, y, w, h, 12, 0.22f);
        ui.fadeIn(x, y, w, h, 12, y + h * 0.35f, h * 0.65f, new Color(0, 0, 0, 0), new Color(0, 0, 0, 190));
        ui.text(name, x + 13, y + h - 15, Theme.DISPLAY, 19, Color.WHITE, w - 26);
        if (ui.hover(x, y, w, h)) ui.frame(x, y, w, h, 12, 2, ui.accent);
        if (ui.click(x, y, w, h)) openArtist(t);
    }

    static void cursor(Ui ui, float x, float cy) {
        java.awt.geom.Path2D p = new java.awt.geom.Path2D.Float();
        p.moveTo(x, cy - 7); p.lineTo(x + 11, cy); p.lineTo(x, cy + 7); p.closePath();
        ui.g.setColor(ui.accent);
        ui.g.fill(p);
    }

    public void addMenu(Ui ui) {
        List<MenuItem> m = new ArrayList<MenuItem>();
        m.add(new MenuItem(Icons.IMPORT, "Paste a playlist link or list", () -> askImport(ui)));
        m.add(new MenuItem(Icons.FOLDER, "Add a music folder", () -> askFolder(ui)));
        m.add(new MenuItem(Icons.PLUS, "New empty playlist", () -> newPlaylist(ui)));
        if (app.spotify.connection() != SpotifyProvider.Connection.CONNECTED) m.add(new MenuItem(Icons.LINK, "Connect Spotify", () -> open(Page.SETTINGS, "services")));
        menu(ui, m);
    }

    /** Playlists from every connected place, the user's own first. */
    public List<Shelf> playlists() {
        List<Shelf> l = new ArrayList<Shelf>();
        for (Playlist p : app.library.playlists()) l.add(Shelf.of(app, p));
        for (YouTube.List2 y : app.youtube.linked()) l.add(Shelf.of(app, y));
        if (app.spotify.connection() == SpotifyProvider.Connection.CONNECTED) l.addAll(spotifyShelves());
        return l;
    }

    private Object spotifyFor;
    private List<Shelf> spotifyShelves = Collections.emptyList();

    /** Kept between frames because these shelves hold the songs they have loaded. */
    private List<Shelf> spotifyShelves() {
        List<SpotifyProvider.RemotePlaylist> r = app.spotify.playlists();
        if (r != spotifyFor) {
            spotifyFor = r;
            spotifyShelves = new ArrayList<Shelf>();
            for (SpotifyProvider.RemotePlaylist p : r) spotifyShelves.add(Shelf.of(app.spotify, p));
        }
        return spotifyShelves;
    }

    private String hint;
    /** A name to show beside the pointer in this frame. */
    public void hint(String text) { hint = text; }

    private void tip(String text, float y) { navTip = text; navTipY = y; }

    private void tip(Ui ui) {
        if (navTip == null || ui.blocked) return;
        float w = Math.min(280, ui.width(navTip, Theme.MEDIUM, 13)) + 24, x = Theme.skin.right ? navX - w - 4 : navX + navW + 4;
        ui.panel(x, navTipY - 15, w, 30, 8, Theme.SURFACE);
        ui.text(navTip, x + 12, navTipY + 4.8f, Theme.MEDIUM, 13, Theme.TEXT, 280);
    }

    private float unmute = 0.6f;

    private void playerBar(Ui ui, PlayState s, BufferedImage art) {
        float x0 = GAP, w0 = ui.w - 2 * GAP, y = barTop, cy = y + BAR / 2, mid = ui.w / 2;
        float side = Math.max(230, ui.w * 0.27f);
        if (s.playing) ui.restless(x0, y, w0, BAR);
        float lx = x0 + 13;
        if (s.track != null) {
            Track t = s.track;
            ui.cover(art, t.key(), lx, cy - 25, 50, 9);
            if (ui.hover(lx, cy - 25, 50, 50)) { ui.round(lx, cy - 25, 50, 50, 9, new Color(0, 0, 0, 90)); ui.icon(Icons.LYRICS, lx + 25, cy, 20, Theme.TEXT); }
            if (ui.click(lx, cy - 25, 50, 50)) showNowPlaying(true);
            float tw = side - 120, used = Math.min(tw, Math.max(ui.width(t.title, Theme.MEDIUM, 14.5f), Math.min(tw, ui.width(t.artist, Theme.REGULAR, 13) + 42)));
            ui.text(t.title, lx + 63, cy - 3, Theme.MEDIUM, 14.5f, Theme.TEXT, tw);
            float badge = t.provider.equals("local") ? ui.badge(Decoders.label(t.uri), lx + 63, cy + 7, Decoders.lossless(t.uri)) + 7 : Catalog.sample(t) ? ui.badge("30 s", lx + 63, cy + 7, false) + 7 : 0;
            if (ui.click(lx + 60, cy + 4, tw, 16) && !t.artist.isEmpty()) openArtist(t);
            ui.text(app.provider() == app.local && app.local.loading() ? "Loading" : dev.voxle.core.audio.Converter.busy() ? "Preparing this file" : t.artist.isEmpty() ? app.provider().displayName() : t.artist, lx + 63 + badge, cy + 16, Theme.REGULAR, 13, Theme.MUTED, tw - badge);
            boolean fav = app.library.isFavorite(t);
            if (ui.iconButton("fav", fav ? Icons.HEART_FULL : Icons.HEART, lx + 63 + Math.max(used, 60) + 22, cy, 18, fav ? ui.accent : Theme.MUTED)) app.library.toggleFavorite(t);
        } else ui.text("Nothing playing", lx + 4, cy + 5, Theme.REGULAR, 14, Theme.FAINT, side);
        transport(ui, "bar", s, mid, cy - 12, 1);
        float pw = Math.min(520, ui.w - 2 * side - 130);
        progress(ui, "bar", s, mid - pw / 2, cy + 22, pw, false);

        float x = x0 + w0 - 24;
        if (s.canSetVolume) {
            float vw = Math.min(110, ui.w * 0.07f), v = ui.slider("vol", x - vw, cy, vw, s.volume, true);
            if (v >= 0) app.provider().setVolume(v);
            if (ui.iconButton("mute", s.volume > 0 ? Icons.VOLUME : Icons.MUTE, x - vw - 22, cy, 19, Theme.MUTED)) {
                if (s.volume > 0) { unmute = s.volume; app.provider().setVolume(0); } else app.provider().setVolume(unmute);
            }
            x -= vw + 60;
        }
        panelButtons(ui, "bar", x, cy, 19);
        if (ui.iconButton("lyr", Icons.LYRICS, x - 114, cy, 19, Theme.MUTED)) showNowPlaying(true);
    }

    /** Queue, equalizer and effects buttons, right-aligned at {@code x}. */
    public void panelButtons(Ui ui, String id, float x, float cy, float size) {
        Icons[] i = {Icons.QUEUE, Icons.SLIDERS, Icons.EFFECTS};
        Panel[] p = {Panel.QUEUE, Panel.EQUALIZER, Panel.EFFECTS};
        boolean[] active = {false, app.settings.eqOn, app.settings.speed != 1 || app.settings.reverbOn || !app.settings.linkPitch && app.settings.pitch != 0};
        for (int k = 0; k < 3; k++) {
            float bx = x - k * 38 * size / 19;
            if (panel == p[k]) ui.round(bx - 17, cy - 17, 34, 34, 10, Theme.HOVER);
            if (ui.iconButton(id + p[k], i[k], bx, cy, size, panel == p[k] || active[k] ? ui.accent : id.equals("bar") ? Theme.MUTED : Theme.TEXT)) togglePanel(p[k]);
            if (active[k]) ui.round(bx - 2, cy + size * 0.75f, 4, 4, 2, ui.accent);
        }
    }

    /** Shuffle, previous, play, next and repeat, centred on {@code cx}. */
    public void transport(Ui ui, String id, PlayState s, float cx, float cy, float k) {
        Color on = ui.accent, off = Theme.mix(Theme.MUTED, Theme.TEXT, k > 1 ? 0.5f : 0);
        if (s.canSetModes) {
            if (ui.iconButton(id + "sh", Icons.SHUFFLE, cx - 88 * k, cy, 18 * k, s.shuffle ? on : off)) app.provider().setShuffle(!s.shuffle);
            boolean r = s.repeat != RepeatMode.OFF;
            if (ui.iconButton(id + "re", Icons.REPEAT, cx + 88 * k, cy, 18 * k, r ? on : off)) app.provider().setRepeat(s.repeat.next());
            if (s.repeat == RepeatMode.ONE) {
                ui.round(cx + 93 * k, cy - 11 * k, 11 * k, 11 * k, 5.5f * k, on);
                ui.centered("1", cx + 98.5f * k, cy - 2.6f * k, Theme.BOLD, 8.5f * k, ui.onAccent, 20);
            }
        }
        if (ui.iconButton(id + "pr", Icons.PREVIOUS, cx - 46 * k, cy, 20 * k, Theme.TEXT)) app.provider().previous();
        if (ui.iconButton(id + "nx", Icons.NEXT, cx + 46 * k, cy, 20 * k, Theme.TEXT)) app.provider().next();
        float r = 18 * k;
        boolean over = ui.hover(cx - r, cy - r, 2 * r, 2 * r);
        float grow = ui.anim(id + "play", over ? (ui.down ? -0.4f : 1) : 0, 20);
        float rr = r * (1 + 0.06f * grow);
        ui.round(cx - rr, cy - rr, 2 * rr, 2 * rr, rr, id.equals("np") ? Theme.TEXT : ui.accent);
        final Color ink = id.equals("np") ? Theme.skin.light() ? Color.WHITE : Theme.INK : ui.onAccent;
        ui.icon(s.playing ? Icons.PAUSE : Icons.PLAY, cx, cy, 19 * k, ink);
        if (ui.click(cx - r, cy - r, 2 * r, 2 * r)) app.togglePlay();
    }

    private double scrub;

    public void progress(Ui ui, String id, PlayState s, float x, float cy, float w, boolean below) {
        String sid = id + "seek";
        double pos = ui.isDragging(sid) ? scrub * s.durationMs : app.positionMs();
        float f = s.durationMs > 0 ? (float) Math.max(0, Math.min(1, pos / s.durationMs)) : 0;
        boolean usable = s.canSeek && s.durationMs > 0;
        boolean dropped = ui.dropped(sid);
        float v = ui.slider(sid, x, cy, w, f, usable);
        if (v >= 0) scrub = v;
        if (dropped) app.provider().seek((long) (scrub * s.durationMs)); // one seek per drag, on release
        if (s.track == null) return;
        String a = Ui.time(pos), b = Ui.time(s.durationMs);
        Color c = below ? Theme.alpha(Theme.TEXT, 0.7f) : Theme.MUTED;
        if (below) {
            ui.text(a, x, cy + 22, Theme.REGULAR, 12.5f, c, 80);
            ui.text(b, x + w - ui.width(b, Theme.REGULAR, 12.5f), cy + 22, Theme.REGULAR, 12.5f, c, 80);
        } else {
            ui.text(a, x - 12 - ui.width(a, Theme.REGULAR, 12), cy + 4, Theme.REGULAR, 12, c, 80);
            ui.text(b, x + w + 12, cy + 4, Theme.REGULAR, 12, c, 80);
        }
    }

    private void menu(Ui ui) {
        List<MenuItem> m = menu;
        if (m == null) return;
        float w = 180;
        for (MenuItem i : m) w = Math.max(w, Math.min(290, ui.width(i.label, Theme.MEDIUM, 13.5f) + 62));
        float h = m.size() * 36 + 12;
        float x = Math.min(menuX, ui.w - w - 10), y = menuY + h > ui.h - 10 ? Math.max(10, menuY - h) : menuY;
        float a = ui.animFrom("menu", 0, 1, 24);
        y += (1 - a) * -6;
        ui.shadow(x, y, w, h, 13);
        ui.panel(x, y, w, h, 13, Theme.SURFACE);
        for (int i = 0; i < m.size(); i++) {
            float iy = y + 6 + i * 36;
            boolean over = ui.hover(x + 6, iy, w - 12, 36);
            if (over) ui.round(x + 6, iy, w - 12, 36, 9, Theme.HOVER);
            ui.icon(m.get(i).icon, x + 25, iy + 18, 17, over ? Theme.TEXT : Theme.MUTED);
            ui.text(m.get(i).label, x + 44, iy + 22.6f, Theme.MEDIUM, 13.5f, Theme.TEXT, w - 56);
            if (!menuFresh && ui.click(x + 6, iy, w - 12, 36)) {
                menu = null;
                m.get(i).action.run(); // may open another menu or a dialog
                return;
            }
        }
        if (!menuFresh && ui.pressed && !ui.inside(x, y, w, h)) menu = null;
        menuFresh = false;
    }

    private void dialog(Ui ui) {
        Dialog d = dialog;
        if (d == null) { ui.forget("dlg"); return; }
        float a = ui.animFrom("dlg", 0, 1, 18);
        ui.round(0, 0, ui.w, ui.h, 18, new Color(0, 0, 0, Math.round(150 * a)));
        float w = d.add ? 580 : 480, body = d.body == null ? 0 : new LyricLayout(d.body, Theme.font(Theme.REGULAR, 14, d.body), w - 52).rows.size() * 21 + 12;
        Link link = d.add ? Link.of(d.text) : null;
        boolean known = link != null && link.kind != Link.Kind.UNKNOWN;
        String note = d.error != null ? d.error : known ? link.kind == Link.Kind.SONGS ? "List of " + d.text.trim().split("\\R").length + " songs" : link.kind.label : null;
        int lines = note == null ? 0 : new LyricLayout(note, Theme.font(Theme.REGULAR, 13.5f, note), w - 82).rows.size();
        boolean picks = d.pick != null && FilePicker.available();
        float h = 122 + body + (d.field ? 58 : 0) + lines * 20 + (lines > 0 ? 12 : 0), x = (ui.w - w) / 2, y = (ui.h - h) / 2 + (1 - a) * 12;
        ui.shadow(x, y, w, h, 18);
        ui.panel(x, y, w, h, 18, Theme.SURFACE);
        ui.text(d.title, x + 26, y + 44, Theme.DISPLAY, 21, Theme.TEXT, w - 52);
        if (d.body != null) ui.paragraph(d.body, x + 26, y + 73, 14, 21, Theme.MUTED, w - 52);
        float fy = y + 62 + body;
        if (d.field) {
            float pb = d.paste ? ui.buttonWidth("Paste", null) + 8 : 0;
            String was = d.text;
            boolean many = d.text.indexOf('\n') >= 0;
            if (many) { ui.round(x + 26, fy, w - 52 - pb, 42, 10, Theme.RAISED); ui.text(d.text.trim().split("\\R")[0] + " and more", x + 40, fy + 26, Theme.REGULAR, 14.5f, Theme.TEXT, w - 90 - pb); if (ui.backspace) d.text = ""; }
            else d.text = ui.field("dialog", d.text, d.hint, x + 26, fy, w - 52 - pb, 42, null);
            if (d.paste && ui.button("dpaste", "Paste", null, x + w - 26 - pb + 8, fy + 3, false)) {
                String c = app.platform.clipboard();
                if (c != null && !c.trim().isEmpty()) d.text = d.add ? c.trim() : c.trim().split("[\\r\\n]")[0];
                ui.focus = "dialog";
            }
            if (!was.equals(d.text)) d.error = null;
        }
        if (note != null) {
            ui.icon(d.error != null ? Icons.CLOSE : Icons.CHECK, x + 36, fy + 62, 15, d.error != null ? Theme.DANGER : ui.accent);
            ui.paragraph(note, x + 54, fy + 67, 13.5f, 20, d.error != null ? Theme.TEXT : Theme.MUTED, w - 82);
        }
        float bw = ui.buttonWidth(d.confirm, null), by = y + h - 54;
        boolean go = ui.button("dok", d.confirm, null, x + w - 26 - bw, by, true) || ui.enter && d.field;
        if (ui.button("dno", "Cancel", null, x + w - 36 - bw - ui.buttonWidth("Cancel", null), by, false)) { dialog = null; ui.focus = null; return; }
        if (picks && ui.button("dpick", "Choose a file", Icons.FOLDER, x + 26, by, false)) FilePicker.pick(false, d.title, d.pick, f -> { d.text = f; d.error = null; });
        if (d.error != null && link.kind == Link.Kind.SPOTIFY_LIST && !picks && ui.button("dspot", "Connect Spotify", Icons.LINK, x + 26, by, true) || d.error != null && link.kind == Link.Kind.SPOTIFY_LIST && go) { dialog = null; ui.focus = null; open(Page.SETTINGS, "services"); return; }
        if (go && (!d.field || !d.text.trim().isEmpty())) {
            ui.focus = null;
            if (d.add) { add(d); return; }
            dialog = null;
            d.submit.accept(d.text);
        }
    }

    private void toast(Ui ui) {
        Voxle.Message m = app.message();
        if (m == null) return;
        double age = (System.nanoTime() - m.nanos) / 1e9;
        if (age > 3.4) return;
        ui.keepMoving();
        float a = (float) Math.max(0, Math.min(1, Math.min(age / 0.18, (3.4 - age) / 0.3)));
        float w = Math.min(ui.w - 80, ui.width(m.text, Theme.MEDIUM, 14) + 36);
        float x = (ui.w - w) / 2, y = ui.h - BAR - 66 + (1 - a) * 8;
        ui.round(x, y, w, 38, 10, Theme.alpha(Theme.TEXT, a));
        ui.text(m.text, x + 18, y + 24, Theme.MEDIUM, 14, Theme.alpha(Theme.skin.light() ? Color.WHITE : new Color(0x15151c), a), w - 34);
    }
}
