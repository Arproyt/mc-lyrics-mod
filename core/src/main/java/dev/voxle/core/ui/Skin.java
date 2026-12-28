package dev.voxle.core.ui;

import dev.voxle.core.util.Json;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A complete look: colours, type, shapes, layout and backdrop. Built-in skins are plain values; a player's own skin is
 * the same thing stored as JSON, so everything a built-in skin can do, a shared one can do too.
 */
public final class Skin {
    /** How buttons and panels are built. */
    public enum Shape { FLAT, OUTLINE, BLOCK, BEVEL, GLOSS, MENU, GUMMY }
    public enum Nav { SIDEBAR, ICONS }
    public enum Covers { ROUNDED, SQUARE, RECORD }
    /** Drawn over everything. */
    public enum Veil { NONE, SCANLINES, HALFTONE, GRAIN }
    /** Moves behind the window's content. */
    public enum Drift { NONE, SNOW, PETALS, RAIN, STARS, EMBERS, BUBBLES, PIXELS, NOTES }

    public String id, name, about = "";
    public int shell, panel, surface, text, muted, faint, accent, ink, line;
    /** How solid the big panel is, 0 to 1. */
    public float solid = 0.9f;
    public String display = "Bricolage", body = "Instrument";
    /** Multiplier for every corner: 0 is square. */
    public float round = 1;
    public float border;
    public Shape shape = Shape.FLAT;
    public Nav nav = Nav.SIDEBAR;
    public Covers covers = Covers.ROUNDED;
    public Veil veil = Veil.NONE;
    public Drift drift = Drift.NONE;
    /** Name of a wallpaper. */
    public String scene = "none";
    public boolean right, docked, coverAccent;

    private Skin(String id, String name) { this.id = id; this.name = name; }

    private Skin colors(int shell, int panel, int surface, int text, int muted, int faint, int accent, int ink, int line) {
        this.shell = shell; this.panel = panel; this.surface = surface; this.text = text; this.muted = muted; this.faint = faint; this.accent = accent; this.ink = ink; this.line = line;
        return this;
    }
    private Skin type(String display, String body) { this.display = display; this.body = body; return this; }
    private Skin build(Shape shape, float round, float border, float solid) { this.shape = shape; this.round = round; this.border = border; this.solid = solid; return this; }
    private Skin place(Nav nav, boolean right, boolean docked, Covers covers) { this.nav = nav; this.right = right; this.docked = docked; this.covers = covers; return this; }
    private Skin back(String scene, Drift drift, Veil veil) { this.scene = scene; this.drift = drift; this.veil = veil; return this; }
    private Skin about(String s) { about = s; return this; }

    private static final List<Skin> BUILT = new ArrayList<Skin>();
    static {
        BUILT.add(new Skin("skyline", "Skyline").about("A block sky that follows your clock")
            .colors(0x1d2a52, 0x18234a, 0x24336a, 0xf1f4ff, 0xaab7e2, 0x7485bd, 0xffcf4f, 0x1a1f3a, 0x3a4c8c)
            .type("Bricolage", "Instrument").build(Shape.FLAT, 0.8f, 0, 0.91f).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("skyline", Drift.NONE, Veil.NONE));
        BUILT.add(new Skin("savepoint", "Save Point").about("Old school RPG menus, all text box")
            .colors(0x000000, 0x000000, 0x000000, 0xffffff, 0xc2c2c2, 0x8a8a8a, 0xffe14a, 0x000000, 0xffffff)
            .type("Pixelify", "Pixelify").build(Shape.MENU, 0, 3, 0.94f).place(Nav.SIDEBAR, false, true, Covers.SQUARE).back("ruins", Drift.PIXELS, Veil.NONE));
        BUILT.add(new Skin("blockhouse", "Blockhouse").about("Stone buttons and grassy hills")
            .colors(0x5a88c9, 0x3b2c20, 0x4a382a, 0xfff6e2, 0xd8c3a2, 0xa88f70, 0x8fd14f, 0x1c2a0e, 0x1d140d)
            .type("Silkscreen", "Instrument").build(Shape.BEVEL, 0, 3, 0.95f).place(Nav.ICONS, false, true, Covers.SQUARE).back("hills", Drift.NONE, Veil.NONE));
        BUILT.add(new Skin("photocopy", "Photocopy").about("A gig poster from the copy shop")
            .colors(0xe9e9e4, 0xfafaf6, 0xffffff, 0x111111, 0x4c4c4c, 0x858585, 0xff3d7f, 0xffffff, 0x111111)
            .type("Boldonse", "Instrument").build(Shape.BLOCK, 0, 2.5f, 1).place(Nav.SIDEBAR, true, true, Covers.SQUARE).back("zine", Drift.NONE, Veil.HALFTONE));
        BUILT.add(new Skin("phosphor", "Phosphor").about("A terminal that takes requests")
            .colors(0x04110a, 0x05160d, 0x082015, 0xa9ffcb, 0x5fc98c, 0x3a8a5e, 0x4dff9a, 0x04110a, 0x2f9a61)
            .type("JetBrains", "JetBrains").build(Shape.OUTLINE, 0, 1.2f, 0.9f).place(Nav.SIDEBAR, false, true, Covers.SQUARE).back("terminal", Drift.NONE, Veil.SCANLINES));
        BUILT.add(new Skin("sideb", "Side B").about("Records, warm wood and low light")
            .colors(0x3a1d12, 0x2a140c, 0x45241a, 0xffeed6, 0xd9ab84, 0xa27455, 0xff9d3c, 0x2a140c, 0x6b3a24)
            .type("Gloock", "Instrument").build(Shape.FLAT, 1.6f, 0, 0.88f).place(Nav.ICONS, false, false, Covers.RECORD).back("listening", Drift.NONE, Veil.GRAIN));
        BUILT.add(new Skin("dialup", "Dial-up").about("Chrome, bubbles and the early internet")
            .colors(0x9fd0f5, 0xe8f4fd, 0xf7fbff, 0x0b2a4a, 0x3f6489, 0x7595b3, 0x0a84ff, 0xffffff, 0x7fb3dc)
            .type("Tektur", "Tektur").build(Shape.GLOSS, 1.3f, 1.4f, 0.8f).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("bubbles", Drift.BUBBLES, Veil.NONE));
        BUILT.add(new Skin("arcade", "Night Arcade").about("Neon grid, two players, one coin")
            .colors(0x1a0636, 0x16042e, 0x280b52, 0xffe9ff, 0xcf94f2, 0x8d5cb8, 0x22e6ff, 0x12022a, 0xff3fc6)
            .type("Erica", "Tektur").build(Shape.OUTLINE, 0.5f, 1.8f, 0.8f).place(Nav.ICONS, false, false, Covers.ROUNDED).back("grid", Drift.STARS, Veil.SCANLINES));
        BUILT.add(new Skin("mixtape", "Mixtape").about("Marker pen on a cassette label")
            .colors(0x1f8f8a, 0xfff3cf, 0xfffaea, 0x2a2320, 0x7a5f4c, 0xa88d74, 0xf0562f, 0xffffff, 0x2a2320)
            .type("Marker", "Instrument").build(Shape.BLOCK, 0.7f, 2, 0.97f).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("stripes", Drift.NONE, Veil.GRAIN));
        BUILT.add(new Skin("ballroom", "Ballroom").about("Gold lines on deep green")
            .colors(0x0d3029, 0x0a2721, 0x12403a, 0xf6eccf, 0xc2b283, 0x8a8260, 0xe3bd57, 0x0a2721, 0xa98a3d)
            .type("Poiret", "Plex").build(Shape.OUTLINE, 0, 1, 0.9f).place(Nav.SIDEBAR, false, false, Covers.SQUARE).back("fans", Drift.NONE, Veil.NONE));
        BUILT.add(new Skin("sakura", "Sakura").about("Pink skies and falling petals")
            .colors(0xffc9dc, 0xfff1f5, 0xffffff, 0x54203a, 0x9a5a78, 0xc08aa3, 0xe0447f, 0xffffff, 0xf0a3c0)
            .type("Round", "Round").build(Shape.FLAT, 1.6f, 0, 0.88f).place(Nav.SIDEBAR, true, false, Covers.ROUNDED).back("blossom", Drift.PETALS, Veil.NONE));
        BUILT.add(new Skin("backstage", "Backstage").about("The artist fills the whole wall")
            .colors(0x2b2b30, 0x1d1d21, 0x34343b, 0xffffff, 0xc3c3cc, 0x8b8b96, 0xffffff, 0x17171a, 0x4a4a53)
            .type("Shoulders", "Instrument").build(Shape.FLAT, 0.35f, 0, 0.8f).place(Nav.ICONS, true, true, Covers.SQUARE).back("artist", Drift.NONE, Veil.GRAIN));
        BUILT.get(BUILT.size() - 1).coverAccent = true;
    }

    static {
        BUILT.add(0, new Skin("jelly", "Jelly").about("Soft, round and a little bit wobbly")
            .colors(0x0f5c50, 0x0c453d, 0x11594c, 0xf4fff4, 0xa8dcc6, 0x6fae99, 0xffe066, 0x1f3a16, 0x1f7a66)
            .type("Erica", "Round").build(Shape.GUMMY, 2, 0, 0.93f).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("candy", Drift.BUBBLES, Veil.NONE));
        BUILT.add(3, new Skin("lavalamp", "Lava Lamp").about("Warm blobs in a dark bedroom")
            .colors(0x35104f, 0x260b38, 0x3a1452, 0xffeede, 0xe0a9b8, 0xa8718f, 0xff8a3d, 0x2a0a18, 0x7a2a63)
            .type("Erica", "Round").build(Shape.GUMMY, 2, 0, 0.88f).place(Nav.ICONS, false, false, Covers.ROUNDED).back("lava", Drift.NONE, Veil.NONE));
        BUILT.add(5, new Skin("boba", "Boba").about("Milk tea with extra pearls")
            .colors(0xe9c7a0, 0xfff6e8, 0xfffbf3, 0x3d2417, 0x8a6248, 0xb18c70, 0x9a5230, 0xfff6e8, 0xdcb78f)
            .type("Bricolage", "Round").build(Shape.GUMMY, 2, 0, 0.92f).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("boba", Drift.BUBBLES, Veil.NONE));
        BUILT.add(7, new Skin("cloudnine", "Cloud Nine").about("Pastel sky, nothing to do today")
            .colors(0xc9d6ff, 0xf6f8ff, 0xffffff, 0x2c3866, 0x6b78a8, 0x98a3c9, 0xff7fae, 0xffffff, 0xd3dcff)
            .type("Comic", "Round").build(Shape.GUMMY, 2, 0, 0.9f).place(Nav.SIDEBAR, true, false, Covers.ROUNDED).back("clouds", Drift.NONE, Veil.NONE));
        BUILT.add(9, new Skin("pocket", "Pocket").about("Four shades of green and a click wheel")
            .colors(0x9db573, 0xb7c98a, 0xc4d49a, 0x1c2b1a, 0x405a35, 0x5f7a4d, 0x2f4a26, 0xd8e6ae, 0x1c2b1a)
            .type("Pixelify", "Pixelify").build(Shape.MENU, 0, 2, 0.95f).place(Nav.ICONS, false, true, Covers.SQUARE).back("pocket", Drift.NONE, Veil.NONE));
        BUILT.add(new Skin("reef", "Reef").about("Coral lights far below the boat")
            .colors(0x07405a, 0x06324a, 0x0a4a66, 0xeafcff, 0x8fcbd9, 0x5b99ab, 0xff8f6b, 0x3a1206, 0x137a94)
            .type("Bricolage", "Round").build(Shape.GUMMY, 1.8f, 0, 0.86f).place(Nav.ICONS, false, false, Covers.ROUNDED).back("deepsea", Drift.BUBBLES, Veil.NONE));
        BUILT.add(new Skin("comicbook", "Comic Book").about("Kapow, but for playlists")
            .colors(0xffd23f, 0xfffdf2, 0xffffff, 0x15151d, 0x55536b, 0x8a889c, 0x2a5bff, 0xffffff, 0x15151d)
            .type("Comic", "Round").build(Shape.BLOCK, 0.9f, 2.6f, 1).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("stripes", Drift.NONE, Veil.HALFTONE));
        BUILT.add(new Skin("snowday", "Snow Day").about("School is cancelled")
            .colors(0xbfe0f7, 0xf1f8fe, 0xffffff, 0x1b3350, 0x587a9c, 0x8aa8c4, 0x2f7dff, 0xffffff, 0xa9cdea)
            .type("Shoulders", "Round").build(Shape.GLOSS, 1.6f, 1.2f, 0.86f).place(Nav.SIDEBAR, false, false, Covers.ROUNDED).back("clouds", Drift.SNOW, Veil.NONE));
        BUILT.add(new Skin("firefly", "Firefly").about("Warm dots over a dark field")
            .colors(0x14261b, 0x0f1d15, 0x1a3324, 0xf3f7dd, 0xa9bf97, 0x718a66, 0xe2ff57, 0x1a2408, 0x2f5a3c)
            .type("Gloock", "Round").build(Shape.GUMMY, 1.6f, 0, 0.9f).place(Nav.SIDEBAR, false, false, Covers.RECORD).back("skyline", Drift.EMBERS, Veil.GRAIN));
    }

    public static List<Skin> built() { return Collections.unmodifiableList(BUILT); }

    static Skin builtIn(String id) { for (Skin s : BUILT) if (s.id.equals(id)) return s; return null; }

    /** True when text is dark, so backdrops and shadows have to be light. */
    public boolean light() { return (text >> 16 & 255) * 0.3f + (text >> 8 & 255) * 0.59f + (text & 255) * 0.11f < 128; }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("voxleTheme", 1);
        m.put("id", id); m.put("name", name); m.put("about", about);
        Object[][] c = {{"shell", shell}, {"panel", panel}, {"surface", surface}, {"text", text}, {"muted", muted}, {"faint", faint}, {"accent", accent}, {"ink", ink}, {"line", line}};
        for (Object[] k : c) m.put((String) k[0], String.format("#%06x", (Integer) k[1] & 0xffffff));
        m.put("solid", solid); m.put("display", display); m.put("body", body); m.put("round", round); m.put("border", border);
        m.put("shape", shape.name()); m.put("nav", nav.name()); m.put("covers", covers.name()); m.put("veil", veil.name()); m.put("drift", drift.name());
        m.put("scene", scene); m.put("right", right); m.put("docked", docked); m.put("coverAccent", coverAccent);
        return m;
    }

    private static int color(Object m, String k, int def) {
        String s = Json.str(m, k);
        return s != null && s.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(s.substring(1), 16) : def;
    }
    private static <E extends Enum<E>> E pick(Class<E> t, String s, E def) { if (s != null) for (E e : t.getEnumConstants()) if (e.name().equals(s)) return e; return def; }
    private static float num(Object m, String k, float def, float lo, float hi) { double v = Json.num(m, def, k); return Double.isNaN(v) ? def : (float) Math.max(lo, Math.min(hi, v)); }
    private static String word(Object m, String k, String def, int max) { String s = Json.str(m, k); if (s == null || s.trim().isEmpty()) return def; s = s.replaceAll("\\p{Cntrl}", " ").trim(); return s.length() > max ? s.substring(0, max) : s; }

    /** Reads a skin, keeping {@code base}'s value for anything missing or out of range. Never throws on odd values. */
    public static Skin fromJson(Object m, Skin base) {
        Skin s = new Skin(word(m, "id", base.id, 60), word(m, "name", base.name, 40));
        s.about = word(m, "about", base.about, 80);
        s.shell = color(m, "shell", base.shell); s.panel = color(m, "panel", base.panel); s.surface = color(m, "surface", base.surface);
        s.text = color(m, "text", base.text); s.muted = color(m, "muted", base.muted); s.faint = color(m, "faint", base.faint);
        s.accent = color(m, "accent", base.accent); s.ink = color(m, "ink", base.ink); s.line = color(m, "line", base.line);
        s.solid = num(m, "solid", base.solid, 0, 1); s.round = num(m, "round", base.round, 0, 2); s.border = num(m, "border", base.border, 0, 5);
        s.display = word(m, "display", base.display, 30); s.body = word(m, "body", base.body, 30);
        s.shape = pick(Shape.class, Json.str(m, "shape"), base.shape); s.nav = pick(Nav.class, Json.str(m, "nav"), base.nav);
        s.covers = pick(Covers.class, Json.str(m, "covers"), base.covers); s.veil = pick(Veil.class, Json.str(m, "veil"), base.veil); s.drift = pick(Drift.class, Json.str(m, "drift"), base.drift);
        s.scene = word(m, "scene", base.scene, 60);
        s.right = Json.bool(m, base.right, "right"); s.docked = Json.bool(m, base.docked, "docked"); s.coverAccent = Json.bool(m, base.coverAccent, "coverAccent");
        return s;
    }

    public Skin copy() { return fromJson(toJson(), this); }
}
