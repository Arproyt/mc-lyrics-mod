package dev.voxle.core.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** Colours and type of the current {@link Skin}. */
public final class Theme {
    // Set by the current skin. Only the interface thread changes them.
    public static volatile Color SHELL, PANEL, RAISED, HOVER;
    /** Opaque background of menus, dialogs and floating panels. */
    public static volatile Color SURFACE, TEXT, MUTED, FAINT, INK, LINE, DANGER;
    public static final int DEFAULT_ACCENT = 0xffcf4f;
    static volatile Skin skin;
    /** Increases with every change of skin, for caches. */
    static volatile int version;

    // Fonts by the names skins use. The number makes every face sit at a similar size.
    private static final String[][] FACES = {
        {"Bricolage", "BricolageGrotesque-Regular", "BricolageGrotesque-Bold", "1"}, {"Instrument", "InstrumentSans-Regular", "InstrumentSans-Bold", "1"},
        {"Round", "DMSans-Regular", "DMSans-Bold", "1"}, {"Wide", "Montserrat-Display", "Montserrat-Display", "0.98"}, {"Shoulders", "BigShoulders-Bold", "BigShoulders-Bold", "1.3"},
        {"Boldonse", "Boldonse-Regular", "Boldonse-Regular", "0.6"}, {"Erica", "EricaOne-Regular", "EricaOne-Regular", "1"}, {"Gloock", "Gloock-Regular", "Gloock-Regular", "1.02"},
        {"Tektur", "Tektur-Medium", "Tektur-Medium", "0.96"}, {"Pixelify", "PixelifySans-Medium", "PixelifySans-Medium", "1.06"}, {"Silkscreen", "Silkscreen-Regular", "Silkscreen-Regular", "0.82"},
        {"JetBrains", "JetBrainsMono-Regular", "JetBrainsMono-Bold", "0.92"}, {"Poiret", "PoiretOne-Regular", "PoiretOne-Regular", "1.1"}, {"Marker", "NothingYouCouldDo-Regular", "NothingYouCouldDo-Regular", "0.95"},
        {"Plex", "IBMPlexSerif-Regular", "IBMPlexSerif-Bold", "0.96"}, {"Smooch", "SmoochSans-Medium", "SmoochSans-Medium", "1.28"}, {"Comic", "ComicRelief-Bold", "ComicRelief-Bold", "0.98"}, {"Poster", "Anton-Regular", "Anton-Regular", "1.08"}};

    public static volatile Font REGULAR, MEDIUM, BOLD, DISPLAY;

    // Lyric fonts never change with the skin.
    public static final Font SKY_ROUND = load("DMSans-Bold.ttf", Font.BOLD);
    public static final Font HEAVY = load("Montserrat-HeavyItalic.ttf", Font.BOLD | Font.ITALIC);
    public static final Font POSTER = load("Anton-Regular.ttf", Font.BOLD);
    public static final Font ELEGANT = load("CrimsonText-Bold.ttf", Font.BOLD);
    public static final Font MARKER = load("ComicRelief-Bold.ttf", Font.BOLD);

    public static String[] faces() { String[] r = new String[FACES.length]; for (int i = 0; i < r.length; i++) r[i] = FACES[i][0]; return r; }

    private static final Map<String, Font> LOADED = new ConcurrentHashMap<String, Font>();

    /** A bundled face, or a font installed on this computer when the name isn't one of ours. */
    public static Font face(String name, boolean bold) {
        String k = name + bold;
        Font f = LOADED.get(k);
        if (f != null) return f;
        for (String[] n : FACES) if (n[0].equals(name)) {
            double z = Double.parseDouble(n[3]);
            f = load(n[bold ? 2 : 1] + ".ttf", bold ? Font.BOLD : Font.PLAIN);
            if (z != 1) f = f.deriveFont(AffineTransform.getScaleInstance(z, z));
        }
        if (f == null) f = new Font(name, bold ? Font.BOLD : Font.PLAIN, 16);
        LOADED.put(k, f);
        return f;
    }

    /** The current look. */
    public static Skin skin() { return skin; }

    static void use(Skin s) {
        skin = s;
        SHELL = new Color(s.shell); PANEL = new Color(s.panel); SURFACE = new Color(s.surface); TEXT = new Color(s.text); MUTED = new Color(s.muted); FAINT = new Color(s.faint); INK = new Color(s.ink); LINE = new Color(s.line);
        RAISED = veil(s.light() ? 17 : 21);
        HOVER = veil(s.light() ? 32 : 40);
        DANGER = new Color(s.light() ? 0xc42a1c : 0xff9a8c);
        REGULAR = face(s.body, false);
        MEDIUM = s.body.equals("Round") ? load("DMSans-Medium.ttf", Font.PLAIN) : s.body.equals("Instrument") ? MEDIUM_INSTRUMENT : face(s.body, false);
        BOLD = face(s.body, true);
        DISPLAY = face(s.display, true);
        SIZED.clear();
        version++;
    }

    private static final Font MEDIUM_INSTRUMENT = load("InstrumentSans-Bold.ttf", Font.PLAIN);

    /** The text colour, thinned out: lightens dark skins and darkens light ones. */
    public static Color veil(int alpha) { Color t = TEXT; return new Color(t.getRed(), t.getGreen(), t.getBlue(), Math.max(0, Math.min(255, alpha))); }

    /** A corner radius as the current skin wants it. */
    static float corner(float r, float w, float h) { return Math.min(r * skin.round, Math.min(w, h) / 2); }

    /** The lyric fonts added with version 0.4, by setting name. */
    public static Font lyric(dev.voxle.core.Settings.SkyFont f) {
        switch (f) {
            case BLOCKY: return face("Silkscreen", true);
            case SERIF: return face("Gloock", true);
            case ARCADE: return face("Erica", true);
            case TECH: return face("Tektur", true);
            case TYPE: return face("JetBrains", true);
            case PEN: return face("Marker", true);
            case DECO: return face("Poiret", true);
            case BOLD: return face("Boldonse", true);
            case SLIM: return face("Shoulders", true);
            case STORY: return face("Pixelify", true);
            default: return null;
        }
    }

    static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final Map<BufferedImage, Integer> ACCENTS = new WeakHashMap<BufferedImage, Integer>();
    private static final Map<String, Font> SIZED = new ConcurrentHashMap<String, Font>();

    static { use(Skin.builtIn("skyline")); }

    private Theme() {}

    private static Font load(String name, int fallbackStyle) {
        try (InputStream in = Theme.class.getResourceAsStream("/voxle/fonts/" + name)) {
            return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(16f);
        } catch (Exception e) {
            dev.voxle.core.util.Log.warn("Font " + name + " could not be loaded; using the system font", e);
            return new Font(Font.SANS_SERIF, fallbackStyle, 16);
        }
    }

    /** Returns {@code base} at a size, or the system font when the text needs characters it lacks (CJK, emoji...). */
    public static Font font(Font base, float size, String text) {
        boolean covered = base.canDisplayUpTo(text) < 0;
        String k = (covered ? base.getFontName() + base.getTransform().getScaleX() : bold(base) ? "sys-b" : "sys") + size;
        Font f = SIZED.get(k);
        if (f == null) {
            f = covered ? base.deriveFont(size) : new Font(Font.SANS_SERIF, bold(base) ? Font.BOLD : Font.PLAIN, 16).deriveFont(size);
            if (SIZED.size() > 400) SIZED.clear();
            SIZED.put(k, f);
        }
        return f;
    }

    private static boolean bold(Font f) { return f != REGULAR && f != MEDIUM; }

    public static float width(Font sized, String s) { return (float) sized.getStringBounds(s, FRC).getWidth(); }

    public static Color alpha(Color c, float a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(c.getAlpha() * a)))); }

    public static Color mix(Color a, Color b, float t) {
        t = Math.max(0, Math.min(1, t));
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t), Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t), Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    /** A pale tint of the cover's dominant hue, always light enough for dark text on top. */
    public static synchronized int accentOf(BufferedImage img) {
        if (img == null) return DEFAULT_ACCENT;
        Integer known = ACCENTS.get(img);
        if (known != null) return known;
        float[] weight = new float[24];
        float[] hsb = new float[3];
        int step = Math.max(1, img.getWidth() / 48), n = 0;
        for (int y = 0; y < img.getHeight(); y += step) for (int x = 0; x < img.getWidth(); x += step) {
            int p = img.getRGB(x, y);
            Color.RGBtoHSB(p >> 16 & 255, p >> 8 & 255, p & 255, hsb);
            weight[Math.min(23, (int) (hsb[0] * 24))] += hsb[1] * hsb[1] * hsb[2];
            n++;
        }
        int best = 0;
        for (int i = 1; i < 24; i++) if (weight[i] > weight[best]) best = i;
        int accent = weight[best] / n < 0.012f ? 0xe4e2ea : Color.HSBtoRGB((best + 0.5f) / 24, 0.45f, 1f) & 0xffffff;
        ACCENTS.put(img, accent);
        return accent;
    }
}
