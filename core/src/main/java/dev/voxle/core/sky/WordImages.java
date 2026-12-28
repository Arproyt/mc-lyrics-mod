package dev.voxle.core.sky;

import dev.voxle.core.Settings;
import dev.voxle.core.ui.PixelImage;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.util.Log;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * White glyph and glow textures for floating words. The glow is blurred once, off the render thread, and
 * tinted when drawn, so changing or animating colours costs nothing.
 */
final class WordImages {
    static final float FONT_PX = 88;
    /** Transparent border around the text, in glyph pixels. Leaves room for the widest glow. */
    static final int PAD = 80;
    private static final int GLOW_DOWNSCALE = 4;
    private static final int MAX = 160;

    static final class Word {
        /** Text box without padding, in glyph pixels. */
        final float width, height;
        final PixelImage glyphs, glow;
        Word(float width, float height, PixelImage glyphs, PixelImage glow) { this.width = width; this.height = height; this.glyphs = glyphs; this.glow = glow; }
    }

    private final Map<String, Word> ready = new LinkedHashMap<String, Word>(64, 0.75f, true);
    private final Set<String> pending = new HashSet<String>();
    private final ExecutorService exec = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "Voxle Sky Text"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; }
    });

    /** Returns the word, or null while it is being prepared. */
    synchronized Word get(final String text, final Settings.SkyFont font) {
        final String key = font.name() + text;
        Word w = ready.get(key);
        if (w != null || exec.isShutdown() || !pending.add(key)) return w;
        exec.execute(new Runnable() {
            @Override public void run() {
                Word made = null;
                try { made = render(text, font); } catch (RuntimeException e) { Log.warn("Could not draw lyric text", e); }
                synchronized (WordImages.this) {
                    pending.remove(key);
                    if (made == null) return;
                    ready.put(key, made);
                    for (Iterator<Word> i = ready.values().iterator(); ready.size() > MAX && i.hasNext();) {
                        Word old = i.next();
                        old.glyphs.dispose();
                        old.glow.dispose();
                        i.remove();
                    }
                }
            }
        });
        return null;
    }

    /** Estimated width before the texture exists, so layout never waits for rendering. */
    static float measure(String text, Settings.SkyFont font) {
        if (font == Settings.SkyFont.PIXEL && PixelLetters.covers(text)) return PixelLetters.columns(text) * PixelLetters.CELL;
        return Theme.width(font(text, font), text);
    }

    private static Font hand;

    static Font font(String text, Settings.SkyFont f) {
        switch (f) {
            case HEAVY: return Theme.font(Theme.HEAVY, FONT_PX, text);
            case POSTER: return Theme.font(Theme.POSTER, FONT_PX * 1.12f, text);
            case ELEGANT: return Theme.font(Theme.ELEGANT, FONT_PX * 1.2f, text);
            case MARKER: return Theme.font(Theme.MARKER, FONT_PX, text);
            case HANDWRITTEN:
                if (hand == null) { // use a handwriting font the system already has
                    hand = Theme.MARKER;
                    java.util.Set<String> have = new HashSet<String>(java.util.Arrays.asList(java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
                    for (String n : new String[] {"Segoe Script", "Ink Free", "Bradley Hand", "Brush Script MT", "Snell Roundhand"}) if (have.contains(n)) { hand = new Font(n, Font.BOLD, 16); break; }
                }
                return Theme.font(hand, FONT_PX * 1.05f, text);
            case ROUND: return Theme.font(Theme.SKY_ROUND, FONT_PX, text);
            default: return Theme.font(Theme.lyric(f), FONT_PX, text);
        }
    }

    static Word render(String text, Settings.SkyFont font) {
        boolean pixel = font == Settings.SkyFont.PIXEL && PixelLetters.covers(text);
        Font f = pixel ? null : font(text, font);
        float w = measure(text, font), h = FONT_PX;
        int iw = align((int) Math.ceil(w) + 2 * PAD), ih = align((int) h + 2 * PAD);
        BufferedImage glyphs = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = glyphs.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setColor(Color.WHITE);
        if (pixel) PixelLetters.draw(g, text, Math.round((iw - w) / 2), Math.round(ih / 2f - 3.5f * PixelLetters.CELL));
        else {
            g.setFont(f);
            g.drawString(text, (iw - w) / 2, ih / 2f + FONT_PX * 0.33f);
        }
        g.dispose();
        return new Word(w, h, new PixelImage(glyphs), new PixelImage(glow(glyphs)));
    }

    private static int align(int v) { return (v + GLOW_DOWNSCALE - 1) / GLOW_DOWNSCALE * GLOW_DOWNSCALE; }

    /** Sum of a tight halo and a wide bloom of the glyph coverage. */
    private static BufferedImage glow(BufferedImage src) {
        int w = src.getWidth() / GLOW_DOWNSCALE, h = src.getHeight() / GLOW_DOWNSCALE;
        int[] s = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        float[] a = new float[w * h];
        for (int y = 0; y < h * GLOW_DOWNSCALE; y++) for (int x = 0; x < w * GLOW_DOWNSCALE; x++)
            a[y / GLOW_DOWNSCALE * w + x / GLOW_DOWNSCALE] += (s[y * src.getWidth() + x] >>> 24) / (255f * GLOW_DOWNSCALE * GLOW_DOWNSCALE);
        float[] tight = blur(a, w, h, 1), wide = blur(a, w, h, 5);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < d.length; i++) {
            int x = i % w, y = i / w;
            float edge = Math.min(1, Math.min(Math.min(x, w - 1 - x), Math.min(y, h - 1 - y)) / 4f); // never show the texture's border
            float v = (1 - (1 - Math.min(1, tight[i] * 0.75f)) * (1 - Math.min(1, wide[i] * 1.05f))) * edge;
            int c = Math.round(v * 255);
            d[i] = c << 24 | c << 16 | c << 8 | c;
        }
        return out;
    }

    /** Three box passes approximate a Gaussian. */
    private static float[] blur(float[] a, int w, int h, int r) {
        for (int pass = 0; pass < 3; pass++) {
            float[] o = new float[a.length];
            for (int y = 0; y < h; y++) {
                float sum = 0;
                for (int x = -r; x < w; x++) {
                    if (x + r < w) sum += a[y * w + x + r];
                    if (x - r - 1 >= 0) sum -= a[y * w + x - r - 1];
                    if (x >= 0) o[y * w + x] = sum / (2 * r + 1);
                }
            }
            a = o;
            o = new float[a.length];
            for (int x = 0; x < w; x++) {
                float sum = 0;
                for (int y = -r; y < h; y++) {
                    if (y + r < h) sum += a[(y + r) * w + x];
                    if (y - r - 1 >= 0) sum -= a[(y - r - 1) * w + x];
                    if (y >= 0) o[y * w + x] = sum / (2 * r + 1);
                }
            }
            a = o;
        }
        return a;
    }

    void close() { exec.shutdownNow(); }
}
