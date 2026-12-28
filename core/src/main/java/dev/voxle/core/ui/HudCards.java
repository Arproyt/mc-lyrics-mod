package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Log;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Small, short-lived cards during play: the song that just started (Player mode) and brief answers to key
 * presses (Player and Sky modes). The song bar sits at the top in both. Hidden mode never draws anything.
 */
public final class HudCards {
    private static final double TRACK_SECONDS = 4.2, MESSAGE_SECONDS = 2.2;

    private static final class Card { volatile PixelImage image; volatile String key = ""; }

    private final Voxle app;
    private final Images images = new Images();
    private final Card track = new Card(), message = new Card();
    private final ExecutorService exec = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "Voxle Cards"); t.setDaemon(true); return t; }
    });

    private final Hud bar;
    private final Card sleepCard = new Card();
    private final PixelImage white = new PixelImage(new int[] {0xffffffff}, 1, 1);
    private final float[] rawSpectrum = new float[dev.voxle.core.audio.Spectrum.BANDS];
    private final float[] eqBars = new float[dev.voxle.core.audio.Spectrum.BANDS];
    private final float[] eqPeaks = new float[dev.voxle.core.audio.Spectrum.BANDS];
    private long lastVisNanos;

    public HudCards(Voxle app) { this.app = app; this.bar = new Hud(app, exec); }

    /** Coordinates are framebuffer pixels. */
    public void draw(Canvas canvas, int w, int h) {
        DisplayMode mode = app.mode();
        if (mode == DisplayMode.HIDDEN) return;
        final float scale = Math.max(1, Math.min(4, Math.min(w / 1500f, h / 860f)));
        long now = System.nanoTime();
        if (app.settings.lite) lite(canvas, w, h, now); else bar.draw(canvas, w, h);
        float visWidth = 0f;
        if (app.settings.hudVisualizer && mode != DisplayMode.BEDWARS && !app.settings.lite) {
            visWidth = drawVisualizer(canvas, w, h, scale, now);
        }
        String sleep = app.settings.hudSleepTimer && mode != DisplayMode.BEDWARS ? app.sleepTimerText() : null;
        if (sleep != null) {
            final String label = sleep;
            prepare(sleepCard, Theme.version + label + scale, new Painter() { @Override public BufferedImage paint() { return sleepPill(label, scale); } });
            PixelImage si = sleepCard.image;
            if (si != null) {
                float sx = visWidth > 0 ? 16f * scale + visWidth + 10f * scale : 16f * scale;
                quad(canvas, si, sx, h - 14f * scale - si.height, 0.94f);
            }
        }
        final Voxle.Message m = app.message();
        if (m != null) {
            float a = fade((now - m.nanos) / 1e9, MESSAGE_SECONDS);
            if (a > 0) {
                prepare(message, Theme.version + m.text + m.nanos + scale, new Painter() { @Override public BufferedImage paint() { return message(m.text, scale); } });
                PixelImage i = message.image;
                if (i != null) quad(canvas, i, (w - i.width) / 2f, h * 0.7f + (1 - a) * 8 * scale, a);
            }
        }
        final Track t = app.state().track;
        if (mode != DisplayMode.PLAYER || !app.settings.trackToast || t == null || app.settings.topBar && app.settings.hudX > 0.7f && app.settings.hudY < 0.3f) return;
        float a = fade((now - app.trackChangedNanos()) / 1e9, TRACK_SECONDS);
        if (a <= 0) return;
        final BufferedImage art = app.artwork.get(t);
        prepare(track, Theme.version + t.key() + (art != null) + scale, new Painter() { @Override public BufferedImage paint() { return track(t, art, scale); } });
        PixelImage i = track.image;
        if (i != null) quad(canvas, i, w - i.width - 16 * scale + (1 - a) * 24 * scale, 16 * scale + (app.settings.topBar ? Math.max(0, app.topInset) : 0), a);
    }

    /** With low-end mode on, the display is worked out a few times a second and otherwise shown as it was. */
    private void lite(Canvas canvas, int w, int h, long now) {
        if (now - keptNanos > 1000000000L / Math.max(5, app.settings.liteFps) || keptW != w || keptH != h) {
            keptNanos = now; keptW = w; keptH = h;
            kept.clear();
            bar.draw((i, q, u0, v0, u1, v1, l, r) -> kept.add(new Object[] {i, q.clone(), new float[] {u0, v0, u1, v1}, l, r}), w, h);
        }
        for (Object[] o : kept) { float[] u = (float[]) o[2]; canvas.quad((PixelImage) o[0], (float[]) o[1], u[0], u[1], u[2], u[3], (Integer) o[3], (Integer) o[4]); }
    }
    private final java.util.List<Object[]> kept = new java.util.ArrayList<Object[]>();
    private long keptNanos;
    private int keptW, keptH;

    private static float fade(double age, double life) { return (float) Math.max(0, Math.min(1, Math.min(age / 0.2, (life - age) / 0.35))); }

    private static void quad(Canvas c, PixelImage i, float x, float y, float a) {
        int tint = Math.round(a * 255) * 0x01010101;
        c.quad(i, new float[] {x, y, 0, x, y + i.height, 0, x + i.width, y + i.height, 0, x + i.width, y, 0}, 0, 0, 1, 1, tint, tint);
    }

    private interface Painter { BufferedImage paint(); }

    private void prepare(final Card c, String key, final Painter p) {
        if (key.equals(c.key) || exec.isShutdown()) return;
        c.key = key;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    PixelImage old = c.image;
                    c.image = new PixelImage(p.paint());
                    if (old != null) old.dispose();
                } catch (RuntimeException e) { Log.warn("Could not draw a card", e); }
            }
        });
    }

    private Ui begin(BufferedImage i, float scale) {
        Graphics2D g = i.createGraphics();
        g.scale(scale, scale);
        Ui ui = new Ui();
        ui.begin(g, scale, i.getWidth() / scale, i.getHeight() / scale, 0, 0);
        return ui;
    }

    private static BufferedImage canvas(float w, float h, float scale) { return new BufferedImage(Math.round(w * scale), Math.round(h * scale), BufferedImage.TYPE_INT_ARGB_PRE); }

    private BufferedImage message(String text, float scale) {
        float w = Math.min(460, Theme.width(Theme.font(Theme.MEDIUM, 14, text), text) + 36);
        BufferedImage i = canvas(w, 36, scale);
        Ui ui = begin(i, scale);
        ui.round(0, 0, w, 36, 12, Theme.alpha(Theme.SURFACE, 0.92f));
        ui.text(text, 18, 23, Theme.MEDIUM, 14, Theme.TEXT, w - 34);
        ui.g.dispose();
        return i;
    }

    private BufferedImage track(Track t, BufferedImage art, float scale) {
        float text = Math.max(Theme.width(Theme.font(Theme.BOLD, 15, t.title), t.title), Theme.width(Theme.font(Theme.REGULAR, 13, t.artist), t.artist));
        float w = Math.max(170, Math.min(320, text + 92));
        BufferedImage i = canvas(w, 66, scale);
        Ui ui = begin(i, scale);
        ui.round(0, 0, w, 66, 14, Theme.alpha(Theme.SURFACE, 0.92f));
        ui.g.drawImage(images.rounded(art, t.key(), Math.round(48 * scale), 9 * scale), coverPlace(scale), null);
        ui.text(t.title, 70, 30, Theme.BOLD, 15, Theme.TEXT, w - 86);
        ui.text(t.artist, 70, 49, Theme.REGULAR, 13, Theme.MUTED, w - 86);
        ui.g.dispose();
        return i;
    }

    /** The cover is already at device resolution, so undo the canvas scale when placing it. */
    private static java.awt.geom.AffineTransform coverPlace(float scale) {
        java.awt.geom.AffineTransform a = java.awt.geom.AffineTransform.getTranslateInstance(9, 9);
        a.scale(1 / scale, 1 / scale);
        return a;
    }

    private BufferedImage sleepPill(String text, float scale) {
        float w = Math.max(58, Theme.width(Theme.font(Theme.MEDIUM, 12, text), text) + 22);
        BufferedImage i = canvas(w, 24, scale);
        Ui ui = begin(i, scale);
        ui.round(0, 0, w, 24, 10, Theme.alpha(Theme.SURFACE, 0.88f));
        ui.centered(text, w / 2f, 16.5f, Theme.MEDIUM, 12, Theme.TEXT, w - 10);
        ui.g.dispose();
        return i;
    }

    private static int premul(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
        int r = ((rgb >> 16) & 255) * a / 255;
        int g = ((rgb >> 8) & 255) * a / 255;
        int b = (rgb & 255) * a / 255;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void solidRect(Canvas canvas, float x, float y, float w, float h, int tint) {
        canvas.quad(white, new float[] {x, y, 0, x, y + h, 0, x + w, y + h, 0, x + w, y, 0}, 0, 0, 1, 1, tint, tint);
    }

    private float drawVisualizer(Canvas canvas, int w, int h, float scale, long now) {
        float dt = lastVisNanos == 0 ? 0.016f : Math.min(0.1f, (now - lastVisNanos) / 1e9f);
        lastVisNanos = now;
        boolean localActive = app.provider() == app.local && app.local.level() > 0.01f;
        if (localActive) app.local.spectrum(rawSpectrum);
        else java.util.Arrays.fill(rawSpectrum, 0f);

        float maxAny = 0f;
        for (int i = 0; i < eqBars.length; i++) {
            float target = localActive ? Math.max(0f, Math.min(1f, rawSpectrum[i])) : 0f;
            float rate = target > eqBars[i] ? 22f : 8f;
            eqBars[i] += (target - eqBars[i]) * (1f - (float) Math.exp(-rate * dt));
            if (eqBars[i] >= eqPeaks[i]) eqPeaks[i] = eqBars[i];
            else eqPeaks[i] = Math.max(0f, eqPeaks[i] - dt * 0.55f);
            if (eqBars[i] > maxAny) maxAny = eqBars[i];
            if (eqPeaks[i] > maxAny) maxAny = eqPeaks[i];
        }
        if (maxAny < 0.015f) return 0f;

        Skin skin = Theme.skin;
        int rgb = (skin != null ? skin.accent : Theme.DEFAULT_ACCENT) & 0xffffff;
        float barW = 3.5f * scale, gap = 2.5f * scale, maxH = 28f * scale;
        float startX = 16f * scale, baseY = h - 14f * scale;
        float totalW = eqBars.length * barW + (eqBars.length - 1) * gap;
        dev.voxle.core.Settings.VisualizerStyle style = app.settings.visualizerStyle;

        switch (style) {
            case MIRROR: {
                float midY = baseY - maxH * 0.5f;
                for (int i = 0; i < eqBars.length; i++) {
                    float half = Math.max(1f * scale, eqBars[i] * maxH * 0.5f);
                    float bx = startX + i * (barW + gap);
                    int tint = premul(rgb, 0.35f + 0.55f * eqBars[i]);
                    solidRect(canvas, bx, midY - half, barW, half * 2f, tint);
                }
                return totalW;
            }
            case WAVE: {
                float midY = baseY - maxH * 0.45f;
                for (int i = 0; i < eqBars.length; i++) {
                    // Fold spectrum into a pleasing symmetric center-weighted wave.
                    int band = Math.min(eqBars.length - 1, Math.abs(i - eqBars.length / 2) * 2);
                    float amp = eqBars[band];
                    float half = Math.max(1.2f * scale, amp * maxH * 0.48f);
                    float bx = startX + i * (barW + gap);
                    int tint = premul(rgb, 0.4f + 0.52f * amp);
                    solidRect(canvas, bx, midY - half, barW, half * 2f, tint);
                }
                return totalW;
            }
            case MINIMAL: {
                float energy = Math.min(1f, (app.local.bass() * 0.65f + app.local.level() * 0.55f));
                float lineW = totalW * (0.25f + 0.75f * energy);
                float lineH = Math.max(2f * scale, 3f * scale);
                solidRect(canvas, startX, baseY - lineH, lineW, lineH, premul(rgb, 0.45f + 0.5f * energy));
                return totalW;
            }
            default: { // BARS with peak-hold caps
                int peakTint = premul(0xffffff, 0.72f);
                float capH = Math.max(1.5f * scale, 2f * scale);
                for (int i = 0; i < eqBars.length; i++) {
                    float bx = startX + i * (barW + gap);
                    float bh = Math.max(2f * scale, eqBars[i] * maxH);
                    solidRect(canvas, bx, baseY - bh, barW, bh, premul(rgb, 0.35f + 0.55f * eqBars[i]));
                    if (eqPeaks[i] > 0.06f) {
                        float py = baseY - Math.max(bh + 2f * scale, eqPeaks[i] * maxH);
                        solidRect(canvas, bx, py - capH, barW, capH, peakTint);
                    }
                }
                return totalW;
            }
        }
    }

    public void close() { white.dispose(); exec.shutdownNow(); }
}
