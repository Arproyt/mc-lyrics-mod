package dev.voxle.core.ui;

import dev.voxle.core.Settings;
import dev.voxle.core.Voxle;
import dev.voxle.core.lyrics.Lyrics;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Log;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * What is playing, on screen while you play: one of nine designs, from a plain bar to a cassette or a little buddy that
 * sings along. Everything is a handful of textured quads; text and pictures are only painted again when they change, on
 * another thread, so it costs the game next to nothing.
 */
public final class Hud {
    private static final float H = 34;

    private static final class Item { volatile PixelImage image; volatile float[] at; String text = "", last = ""; volatile String key = ""; long used; }

    private final Voxle app;
    private final ExecutorService exec;
    private final Images images = new Images();
    private final Map<String, Item> items = new HashMap<String, Item>();
    private final Map<String, Float> values = new HashMap<String, Float>();
    private long lastNanos, frame;
    private float dt, spin;
    private float k;
    private Canvas c;

    Hud(Voxle app, ExecutorService exec) { this.app = app; this.exec = exec; }

    private interface Painter { BufferedImage paint(Item i); }

    /** The newest finished image for a slot; repaints in the background when {@code key} changes. */
    private Item item(String slot, String wanted, final Painter p) {
        String key = wanted;
        final Item i;
        if (items.containsKey(slot)) i = items.get(slot); else items.put(slot, i = new Item());
        i.used = frame;
        key += Theme.version;
        if (!key.equals(i.text) && !exec.isShutdown()) {
            i.text = key;
            exec.execute(() -> {
                try {
                    PixelImage old = i.image;
                    i.image = new PixelImage(p.paint(i));
                    if (old != null) old.dispose();
                } catch (RuntimeException e) { Log.warn("The song bar could not be drawn", e); }
            });
        }
        return i;
    }

    private float ease(String id, float target, float rate) {
        Float v = values.get(id);
        float r = v == null || app.settings.animationSpeed <= 0 ? target : v + (target - v) * (1 - (float) Math.exp(-rate * dt));
        values.put(id, r);
        return r;
    }

    /** A pretend song, for trying designs out before any music plays. */
    static final Track SAMPLE = new Track("sample", "sample", "Paper Lanterns", "Hollow Coast", "", 184000, null);
    private static final Lyrics WORDS = dev.voxle.core.lyrics.LrcParser.parse("[00:00.00]<00:00.00>this <00:00.30>is <00:00.60>how <00:00.95>your <00:01.30>lyrics <00:01.90>look<00:02.70>\n[00:03.00]<00:03.00>one <00:03.40>word <00:03.80>at <00:04.05>a <00:04.25>tiiime<00:05.60>\n[00:06.00]");
    private boolean preview;
    /** Always visible, with a sample when nothing plays; used in the settings. */
    void setPreview() { preview = true; }

    // Where the last frame was drawn, for dragging it.
    float X, Y, pw, ph;
    private int sw, sh;
    private float shown, pulse, slow;
    private double sec;

    // This frame's song.
    private Track t;
    private Lyrics.Line line;
    private float sungTo, part, level;
    private double ms;
    private boolean playing;

    private int paper() { return app.settings.hudCoverColors ? mixRgb(accent(), 0x0c0a14, 0.78f) : Theme.skin.surface; }
    private int ink() { return app.settings.hudCoverColors ? 0xffffff : Theme.skin.text; }
    static int mixRgb(int a, int b, float t) { int r = 0; for (int s = 0; s < 24; s += 8) { int p = a >> s & 255, q = b >> s & 255; r |= Math.round(p + (q - p) * t) << s; } return r; }

    void draw(Canvas canvas, int w, int h) {
        long now = System.nanoTime();
        dt = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        sec += dt;
        frame++;
        t = app.state().track;
        if (t == null && preview) t = SAMPLE;
        boolean bed = app.mode() == dev.voxle.core.model.DisplayMode.BEDWARS && !preview;
        shown = ease("shown", preview || (bed || app.settings.topBar) && t != null && app.topInset >= 0 ? 1 : 0, 12);
        if (shown < 0.01f || t == null) return;
        c = canvas;
        sw = w; sh = h;
        k = Math.max(0.75f, Math.min(4, Math.min(w / 1500f, h / 860f))) * (bed ? 0.85f : app.settings.topBarScale);
        if (preview) k = h / 860f * app.settings.topBarScale * 1.5f;
        listen();
        Settings.HudStyle style = bed ? null : app.settings.hudStyle;
        float a = shown * (bed ? app.settings.bedOpacity : app.settings.hudOpacity);
        if (style == null) bed(a);
        else switch (style) {
            case BUDDY: buddy(a); break;
            case CLOUD: cloud(a); break;
            case TAPE: tape(a); break;
            case RECORD: record(a); break;
            case HANDHELD: handheld(a); break;
            case TICKET: ticket(a); break;
            case WORDS: words(a); break;
            case EDGE: edge(a); break;
            default:
                k = Math.round(H * k) / H; // whole pixels keep the edges crisp
                song(t, w, 0, H * k, a);
        }
        if (style != null && style != Settings.HudStyle.BAR && app.settings.topBarStats && !preview) stats(a);
        if (frame % 600 == 0) for (Iterator<Item> i = items.values().iterator(); i.hasNext();) { Item x = i.next(); if (frame - x.used > 600) { if (x.image != null) x.image.dispose(); i.remove(); } }
    }

    private void listen() {
        playing = app.state().playing || preview && app.state().track == null;
        Lyrics l;
        if (t == SAMPLE) { ms = sec * 1000 % 6000; l = WORDS; part = (float) (sec / 60 % 1); }
        else {
            ms = app.lyricMs();
            LyricsService.Result r = app.lyrics.current();
            l = app.lyricsVisible() && r.state == LyricsService.State.READY && r.lyrics.synced && t.equals(r.track) ? r.lyrics : null;
            long d = app.state().durationMs;
            part = d <= 0 ? 0 : (float) Math.max(0, Math.min(1, app.positionMs() / d));
        }
        int i = l == null ? -1 : l.indexAt(ms);
        line = i < 0 || l.lines.get(i).text.trim().isEmpty() || ms > l.lines.get(i).endMs + 1200 ? null : l.lines.get(i);
        sungTo = line == null ? 0 : Lyrics.sungChars(line, ms);
        float v = !playing ? 0 : app.provider() == app.local && t != SAMPLE ? app.local.level() : 0.42f + 0.3f * (float) Math.pow(Math.abs(Math.sin(sec * 6.2)), 5);
        level += (v - level) * (1 - (float) Math.exp(-dt * 20));
        slow += (v - slow) * (1 - (float) Math.exp(-dt * 1.6));
        float hit = Math.max(0, Math.min(1, (v - slow) * 5));
        pulse = Math.max(pulse * (float) Math.exp(-dt * 7), hit);
        if (app.settings.animationSpeed <= 0) pulse = 0;
    }

    /** Decides where a design of this size goes. */
    private void place(float w, float h) { place(w, h, app.settings.hudX, app.settings.hudY); }
    private void place(float w, float h, float fx, float fy) {
        float m = 8 * k, inset = preview || fy > 0.3f ? 0 : ease("inset", Math.max(0, app.topInset), 10);
        pw = ease("pw", w, 16); ph = h;
        X = m + fx * (sw - pw - 2 * m);
        Y = m + fy * (sh - h - 2 * m) + inset + (1 - shown) * (fy < 0.5f ? -1 : 1) * 40 * k;
    }

    // ---- designs ----

    /** A little friend who bobs to the beat and says the words. */
    private void buddy(float a) {
        String who = app.settings.hudBuddy;
        PixelImage[] f = friend(who);
        float side = 62 * k, bh = 40 * k, max = 330 * k;
        String text = line != null ? line.text : t.title;
        Item words = run("say", text, Theme.BOLD, 15.5f * k, new Color(0x9a93a8), new Color(0x1d1828), null);
        if (words.image == null) return;
        float tw = Math.min(max, words.image.width), bw = tw + 30 * k;
        boolean left = app.settings.hudX <= 0.5f;
        place(side + 8 * k + bw, 72 * k);
        float bob = pulse * 7 * k, by = Y + 2 * k, bx = left ? X + side + 8 * k : X, cx = left ? X + side / 2 : X + pw - side / 2;
        float w = pw - side - 8 * k;
        boxed(bx, by, w, bh, 16 * k, premul(0xffffff, a));
        tri(left ? bx + 7 * k : bx + w - 7 * k, by + bh - 20 * k, left ? -15 * k : 15 * k, 17 * k, premul(0xffffff, a));
        karaoke(words, bx + 15 * k, by + bh / 2, w - 30 * k, line == null ? -1 : sungTo, a);
        String small = line != null ? t.title + "  " + t.artist : t.artist;
        Item s = run("who", small, Theme.MEDIUM, 12 * k, Color.WHITE, Color.WHITE, new Color(0, 0, 0, 170));
        if (s.image != null && s.image.width > 1) clipped(s, bx + 6 * k, by + bh + 14 * k, w - 8 * k, a);
        if (f.length > 0) {
            int n = playing ? (int) (sec * 9) % f.length : 0;
            float squash = pulse * 0.13f, hh = side * (1 - squash), ww = side * (1 + squash);
            quad(f[n], cx - ww / 2, Y + 72 * k - hh - bob + 3 * k, ww, hh, 0, 1, white(a));
        }
        if (playing && line != null) for (int i = 0; i < 2; i++) { // notes on their way out
            float age = (float) ((sec * 0.6 + i * 0.5) % 1), nx = cx + (left ? 1 : -1) * (6 + 16 * age) * k + (float) Math.sin(age * 7 + i) * 4 * k;
            PixelImage note = note();
            quad(note, nx - 6 * k, Y + (8 - 14 * age) * k, 12 * k, 12 * k, 0, 1, premul(accent(), a * (1 - age)));
        }
    }

    /** A cloud of soft bubbles that breathes with the music. */
    private void cloud(float a) {
        String text = line != null ? line.text : t.title;
        Item words = run("cl", text, Theme.BOLD, 16 * k, new Color(mixRgb(ink(), paper(), 0.5f)), new Color(ink()), null);
        if (words.image == null) return;
        float art = 46 * k, tw = Math.min(330 * k, words.image.width), h = 60 * k;
        place(art + tw + 52 * k, h + 12 * k);
        float cy = Y + h / 2 + 6 * k, x0 = X + 30 * k, x1 = X + pw - 24 * k;
        int col = premul(paper(), a * 0.96f), n = Math.max(4, Math.round((x1 - x0) / (30 * k)));
        boxed(X + 12 * k, cy - 19 * k, pw - 24 * k, 38 * k, 19 * k, premul(paper(), a * 0.96f));
        for (int i = 0; i <= n; i++) {
            float u = i / (float) n, big = (float) (0.72 + 0.28 * Math.sin(i * 2.4 + 1)), r = (19 + 9 * big + pulse * 5 * (i % 2 == 0 ? 1 : 0.4f) + 1.6f * (float) Math.sin(sec * 1.7 + i * 1.3)) * k;
            disc(x0 + (x1 - x0) * u, cy + (float) Math.sin(sec * 1.2 + i * 1.9) * 2.4f * k + (i % 2 == 0 ? -3 : 3) * k, r, col);
        }
        for (int i = 0; i < 5; i++) { // little ones that get away
            float age = (float) ((sec * (0.22 + i * 0.03) + i * 0.37) % 1), r = (2.5f + i % 3 * 1.6f) * k;
            disc(X + pw * (0.12f + 0.19f * i) + (float) Math.sin(age * 6 + i) * 6 * k, Y + 8 * k - age * 26 * k, r, premul(i % 2 == 0 ? accent() : paper(), a * 0.9f * Math.min(1, age * 5) * (1 - age)));
        }
        cover(X + 32 * k, cy, art / 2 * (1 + pulse * 0.05f), spin(0.6f), a, false);
        ring(X + 32 * k, cy, art / 2 + 4 * k, a);
        karaoke(words, X + 64 * k, cy, pw - 90 * k, line == null ? -1 : sungTo, a);
    }

    /** A cassette whose tape moves from one reel to the other as the song goes on. */
    private void tape(float a) {
        final float s = k;
        final int col = accent();
        final Track song = t;
        Item body = item("tape", t.key() + col + s, i -> {
            BufferedImage b = image(158 * s, 100 * s);
            Graphics2D g = graphics(b);
            g.scale(s, s);
            java.awt.geom.Area shell = new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Float(1, 1, 156, 98, 14, 14));
            shell.subtract(new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Float(43, 46, 72, 25, 8, 8)));
            g.setColor(new Color(0x23202b)); g.fill(shell);
            g.setColor(new Color(255, 255, 255, 26)); g.draw(new java.awt.geom.RoundRectangle2D.Float(2.5f, 2.5f, 153, 95, 12, 12));
            java.awt.geom.Area label = new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Float(10, 8, 138, 68, 9, 9));
            label.subtract(new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Float(37, 42, 84, 33, 13, 13)));
            g.setColor(new Color(0xfbf3df)); g.fill(label);
            java.awt.Shape was = g.getClip();
            g.clip(label);
            g.setColor(new Color(col)); g.fill(new java.awt.geom.Rectangle2D.Float(10, 56, 138, 7));
            g.setColor(Theme.mix(new Color(col), Color.BLACK, 0.3f)); g.fill(new java.awt.geom.Rectangle2D.Float(10, 64, 138, 4));
            g.setClip(was);
            g.setColor(new Color(0x2b2438));
            String name = song.artist.isEmpty() ? song.title : song.title;
            Font f = Theme.font(Theme.MARKER, 14.5f, name);
            while (name.length() > 4 && Theme.width(f, name) > 122) name = name.substring(0, name.length() - 2).trim() + "\u2026";
            g.setFont(f); g.drawString(name, 18, 27);
            g.setColor(new Color(0x7f7590));
            String by = song.artist; Font f2 = Theme.font(Theme.MEDIUM, 9.5f, by);
            while (by.length() > 4 && Theme.width(f2, by) > 120) by = by.substring(0, by.length() - 2).trim() + "\u2026";
            g.setFont(f2); g.drawString(by, 18, 39);
            g.setColor(new Color(0x15131b)); g.fill(new java.awt.geom.Area(new java.awt.Polygon(new int[] {34, 124, 130, 28}, new int[] {80, 80, 99, 99}, 4)));
            g.setColor(new Color(0x4a4556)); for (int x : new int[] {44, 63, 95, 114}) g.fill(new java.awt.geom.Ellipse2D.Float(x - 2.5f, 87, 5, 5));
            g.dispose();
            return b;
        });
        if (body.image == null) return;
        String text = line == null ? "" : line.text;
        Item words = run("tw", text.isEmpty() ? " " : text, Theme.BOLD, 16 * k, new Color(255, 255, 255, 130), Color.WHITE, new Color(0, 0, 0, 190));
        place(158 * k, 100 * k + (text.isEmpty() ? 0 : 26 * k));
        float cy = Y + 58.5f * k, l = X + 57 * k, r = X + 101 * k, tilt = pulse * 0.012f;
        fill(X + 40 * k, Y + 44 * k, 78 * k, 30 * k, premul(0x0d0b12, a * 0.55f));
        float ra = 9 + 13 * (float) Math.sqrt(1 - part), rb = 9 + 13 * (float) Math.sqrt(part);
        clipX0 = X + 43 * k; clipX1 = X + 115 * k; clipY0 = Y + 46 * k; clipY1 = Y + 71 * k;
        discClipped(l, cy, ra * k, premul(0x3a2a22, a)); discClipped(r, cy, rb * k, premul(0x3a2a22, a));
        PixelImage hub = hub();
        spinning(hub, l, cy, 8.5f * k, spin(1.9f), a); spinning(hub, r, cy, 8.5f * k, spin(1.9f), a);
        quad(body.image, X - tilt * 40 * k, Y - pulse * 1.5f * k, body.image.width * (1 + tilt), body.image.height * (1 + tilt), 0, 1, white(a));
        if (!text.isEmpty() && words.image != null) { float w = Math.min(words.image.width, 420 * k), x = Math.max(8 * k, Math.min(sw - w - 8 * k, X + pw / 2 - w / 2)); karaoke(words, x, Y + 113 * k, w, sungTo, a); }
    }

    /** The record slides out of its sleeve while it plays. */
    private void record(float a) {
        Item art = art(76 * k, 7 * k);
        String text = line != null ? line.text : t.artist;
        Item title = run("rt", t.title, Theme.DISPLAY, 21 * k, Color.WHITE, Color.WHITE, new Color(0, 0, 0, 185)), words = run("rw", text.isEmpty() ? " " : text, Theme.BOLD, 15 * k, new Color(255, 255, 255, 135), Color.WHITE, new Color(0, 0, 0, 185));
        if (title.image == null || words.image == null) return;
        float tw = Math.max(Math.min(320 * k, title.image.width), Math.min(320 * k, words.image.width)), out = ease("out", playing ? 38 * k : 6 * k, 5);
        boolean flip = app.settings.hudX > 0.6f;
        place(76 * k + 52 * k + tw, 78 * k);
        float sx = flip ? X + pw - 76 * k : X, vx = flip ? sx + 38 * k - out : sx + 38 * k + out, cy = Y + 39 * k;
        vinyl(vx, cy, 36 * k, a);
        if (art.image != null) quad(art.image, sx, Y + k, 76 * k, 76 * k, 0, 1, white(a));
        float tx = flip ? X : X + 128 * k, room = pw - 128 * k;
        clippedAt(title, tx, Y + 24 * k, room, a, flip);
        if (flip) tx += Math.max(0, room - words.image.width);
        karaoke(words, tx, Y + 50 * k, Math.min(room, words.image.width), line == null ? -1 : sungTo, a);
        track(flip ? X : X + 130 * k, Y + 68 * k, room - 4 * k, a);
    }

    private static final int[] LCD = {0x1c2b1a, 0xb7c98a, 0x4c6340, 0x8ea36b};

    /** A pocket game's little green screen. */
    private void handheld(float a) {
        final float s = k;
        Item shell = item("hh", s + ":" + accent(), i -> {
            BufferedImage b = image(228 * s, 92 * s);
            Graphics2D g = graphics(b);
            g.scale(s, s);
            Color c = Theme.mix(new Color(accent()), Color.WHITE, 0.15f);
            g.setColor(Theme.mix(c, Color.BLACK, 0.35f)); g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 3, 228, 89, 24, 24));
            g.setColor(c); g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, 228, 88, 24, 24));
            g.setColor(new Color(0x2a2833)); g.fill(new java.awt.geom.RoundRectangle2D.Float(30, 7, 168, 74, 12, 12));
            g.setColor(new Color(LCD[1])); g.fill(new java.awt.geom.Rectangle2D.Float(38, 13, 152, 62));
            g.setColor(new Color(0x2a2833)); g.fill(new java.awt.geom.Rectangle2D.Float(12, 33, 6, 18)); g.fill(new java.awt.geom.Rectangle2D.Float(6, 39, 18, 6));
            g.setColor(Theme.mix(c, Color.BLACK, 0.5f)); g.fill(new java.awt.geom.Ellipse2D.Float(206, 26, 13, 13)); g.fill(new java.awt.geom.Ellipse2D.Float(203, 46, 13, 13));
            g.dispose();
            return b;
        });
        Font px = Theme.face("Pixelify", false);
        Item title = run("ht", t.title, px, 15 * k, new Color(LCD[0]), new Color(LCD[0]), null), words = run("hw", line != null ? line.text : t.artist.isEmpty() ? " " : t.artist, px, 14 * k, new Color(LCD[3]), new Color(LCD[0]), null);
        if (shell.image == null || title.image == null || words.image == null) return;
        place(228 * k, 92 * k);
        quad(shell.image, X, Y, shell.image.width, shell.image.height, 0, 1, white(a));
        marquee(title, X + 43 * k, Y + 23 * k, 142 * k, a);
        karaoke(words, X + 43 * k, Y + 41 * k, 142 * k, line == null ? -1 : sungTo, a);
        for (int i = 0; i < 20; i++) { // whole pixels, like the real thing
            int n = Math.round((playing ? 1 + 5 * Math.min(1, level * 1.5f) * (float) Math.abs(Math.sin(sec * (2.2 + i % 5 * 0.6) + i * 1.7)) : 1));
            for (int j = 0; j < n; j++) fill(X + (43 + i * 7.1f) * k, Y + (68 - j * 3) * k, 5.6f * k, 2.2f * k, premul(LCD[i / 20f < part ? 0 : 2], a));
        }
        fill(X + 24.5f * k, Y + 14 * k, 3 * k, 3 * k, premul(playing ? 0xff3b3b : 0x5a2020, a * (0.6f + 0.4f * pulse)));
    }

    /** A concert ticket; its bar code is the sound. */
    private void ticket(float a) {
        final float s = k;
        Item title = run("kt", t.title, Theme.face("Shoulders", true), 23 * k, new Color(0x2a2130), new Color(0x2a2130), null), words = run("kw", line != null ? line.text : t.artist.isEmpty() ? " " : t.artist, Theme.BOLD, 14 * k, new Color(0xa89a92), new Color(0x2a2130), null);
        if (title.image == null || words.image == null) return;
        final float tw = Math.max(150 * k, Math.max(Math.min(300 * k, title.image.width), Math.min(300 * k, words.image.width)));
        place(tw + 118 * k, 66 * k);
        final int w = Math.round(pw), col = accent();
        final int wide = Math.max(4, Math.round(w / (4 * s))) ; // a few pixels' difference isn't worth another picture
        Item card = item("tk", wide + ":" + s + col, i -> {
            BufferedImage b = image(wide * 4 * s, 66 * s);
            Graphics2D g = graphics(b);
            g.scale(s, s);
            float W = wide * 4, cut = W - 66;
            java.awt.geom.Area p = new java.awt.geom.Area(new java.awt.geom.RoundRectangle2D.Float(0, 0, W, 66, 8, 8));
            for (float y = 3; y < 66; y += 10) { p.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Float(-3.5f, y, 7, 7))); p.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Float(W - 3.5f, y, 7, 7))); }
            p.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Float(cut - 6, -6, 12, 12))); p.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Float(cut - 6, 60, 12, 12)));
            g.setColor(new Color(0xfff4de)); g.fill(p);
            g.clip(p);
            g.setColor(new Color(col)); g.fill(new java.awt.geom.Rectangle2D.Float(0, 0, 14, 66));
            g.setColor(new Color(0x2a2130)); for (float y = 9; y < 58; y += 7) g.fill(new java.awt.geom.Rectangle2D.Float(cut - 0.7f, y, 1.4f, 3.5f));
            g.dispose();
            return b;
        });
        if (card.image == null) return;
        quad(card.image, X, Y, pw, card.image.height, 0, 1, white(a));
        clippedAt(title, X + 24 * k, Y + 23 * k, pw - 104 * k, a, false);
        karaoke(words, X + 24 * k, Y + 46 * k, pw - 104 * k, line == null ? -1 : sungTo, a);
        float bx = X + pw - 56 * k;
        for (int i = 0; i < 13; i++) {
            float bw = (i * 7 % 3 + 1) * 1.05f * k, hh = (16 + 30 * (playing ? Math.min(1, level * 1.5f) * (float) (0.4 + 0.6 * Math.abs(Math.sin(sec * (2 + i % 4 * 0.7) + i))) : 0.15f)) * k;
            fill(bx, Y + 33 * k - hh / 2, bw, hh, premul(i / 13f < part ? col : 0x2a2130, a));
            bx += bw + 1.7f * k;
        }
    }

    /** No box at all: the line itself, large, with an outline that reads on any background. */
    private void words(float a) {
        String text = line != null ? line.text : t.title;
        Item w = run("ww", text, Theme.DISPLAY, 27 * k, new Color(255, 255, 255, 150), Theme.mix(new Color(accent()), Color.WHITE, 0.25f), new Color(10, 6, 18, 215));
        Item s = run("ws", line != null ? t.title + "  \u2022  " + t.artist : t.artist, Theme.MEDIUM, 12.5f * k, Color.WHITE, Color.WHITE, new Color(10, 6, 18, 190));
        if (w.image == null) return;
        float max = Math.min(sw * 0.5f, 640 * k), tw = Math.min(max, w.image.width);
        place(tw, 56 * k);
        float fx = app.settings.hudX, x = X + (pw - tw) * fx;
        karaoke(w, x, Y + 20 * k - pulse * 1.6f * k, tw, line == null ? -1 : sungTo, a);
        if (s.image != null && s.image.width > 2) { float q = Math.min(max, s.image.width); clippedAt(s, X + (pw - q) * fx, Y + 45 * k, q, a * 0.9f, false); }
    }

    /** Sound along the edge of the screen, with the words just inside it. */
    private void edge(float a) {
        boolean top = app.settings.hudY < 0.5f;
        int n = 96;
        float step = sw / (float) n, max = 26 * k;
        for (int i = 0; i < n; i++) {
            float mid = 1 - Math.abs(i / (n - 1f) - 0.5f) * 2, v = playing ? Math.min(1, level * 1.6f) * (0.25f + 0.75f * mid) * (float) Math.abs(Math.sin(sec * (1.7 + i % 7 * 0.33) + i * 1.31)) : 0;
            v = ease("ed" + i, 2 * k + max * v, 14);
            int col = mixRgb(accent(), 0xffffff, 0.45f * mid);
            fill(i * step, top ? 0 : sh - v, step - Math.max(1, k), v, premul(col, a * (i / (float) n < part ? 0.95f : 0.38f)));
        }
        String text = line != null ? line.text : t.title + "  " + t.artist;
        Item w = run("ew", text, Theme.BOLD, 17 * k, new Color(255, 255, 255, 140), Color.WHITE, new Color(0, 0, 0, 200));
        if (w.image == null) return;
        float tw = Math.min(sw * 0.5f, w.image.width);
        pw = tw; ph = 60 * k; X = (sw - tw) / 2; Y = top ? 0 : sh - ph;
        karaoke(w, X, top ? 44 * k + Math.max(0, preview ? 0 : app.topInset) : sh - 74 * k, tw, line == null ? -1 : sungTo, a);
    }

    /** Bed Wars: small, still, see-through, away from the middle, and gone during a fight. */
    private void bed(float a) {
        a *= ease("fight", app.fighting() && app.settings.bedHide ? 0.12f : 1, app.fighting() ? 14 : 2.5f);
        boolean lyrics = app.settings.bedLyrics && line != null;
        Item w = run("bw", lyrics ? line.text : t.title, Theme.MEDIUM, 13 * k, Color.WHITE, Color.WHITE, new Color(0, 0, 0, 170));
        if (w.image == null) return;
        int c0 = app.settings.bedCorner;
        float tw = Math.min(210 * k, w.image.width);
        place(tw + 12 * k, 20 * k, c0 % 2, c0 < 2 ? 0 : 1);
        disc(X + 4 * k, Y + 10 * k, 2.6f * k, premul(accent(), a));
        clippedAt(w, X + 12 * k, Y + 10 * k, tw, a, false);
    }

    private void stats(float a) {
        if (app.fps <= 0) return;
        Item f = run("st", app.fps + " FPS" + (app.ping >= 0 ? "   " + app.ping + " ms" : ""), Theme.MEDIUM, 12 * k, Color.WHITE, Color.WHITE, new Color(0, 0, 0, 170));
        if (f.image != null) clippedAt(f, X + (pw - f.image.width) * app.settings.hudX, app.settings.hudY > 0.6f ? Y - 10 * k : Y + ph + 12 * k, f.image.width, a * 0.9f, false);
    }

    // ---- parts ----

    /** Text painted twice, one above the other: not yet sung and sung. */
    private Item run(String slot, final String text, final Font base, final float size, final Color dim, final Color lit, final Color edge) {
        return item(slot, text + "|" + size + dim.getRGB() + lit.getRGB(), i -> {
            Font f = Theme.font(base, size, text);
            float[] at = new float[text.length() + 1];
            for (int n = 1; n <= text.length(); n++) at[n] = Theme.width(f, text.substring(0, n));
            float pad = edge == null ? 1 : size * 0.18f, high = Math.round(size * 1.6f);
            BufferedImage b = image(at[text.length()] + 2 * pad, high * 2);
            Graphics2D g = graphics(b);
            java.awt.Shape s = f.createGlyphVector(Theme.FRC, text).getOutline(pad, high * 0.5f + size * 0.36f);
            for (int n = 0; n < 2; n++) {
                if (edge != null) { g.setColor(edge); g.setStroke(new java.awt.BasicStroke(size * 0.24f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)); g.draw(s); }
                g.setColor(n == 0 ? dim : lit);
                g.fill(s);
                g.translate(0, high);
            }
            g.dispose();
            for (int n = 0; n < at.length; n++) at[n] += pad;
            i.at = at;
            i.key = text;
            return b;
        });
    }

    private void part(PixelImage i, float x, float y, float w, float h, float u0, float u1, float v0, float v1, int tint) {
        if (w <= 0) return;
        c.quad(i, new float[] {x, y, 0, x, y + h, 0, x + w, y + h, 0, x + w, y, 0}, u0, v0, u1, v1, tint, tint);
    }

    /** One line of text up to {@code max} wide; the sung part is lit, and long lines slide along with the singer. */
    private void karaoke(Item i, float x, float cy, float max, float sung, float a) {
        PixelImage im = i.image;
        float[] at = i.at;
        if (im == null || at == null) return;
        float full = im.width, h = im.height / 2f, vis = Math.min(max, full), to = full, scroll = 0;
        if (sung >= 0) {
            int n = Math.max(0, Math.min(at.length - 1, (int) sung));
            to = at[n] + (n + 1 < at.length ? (at[n + 1] - at[n]) * (sung - n) : 0);
            if (full > vis + 1) scroll = Math.max(0, Math.min(full - vis, to - vis * 0.45f));
            String id = "ks" + System.identityHashCode(i);
            if (!i.key.equals(i.last)) { i.last = i.key; values.remove(id); }
            scroll = ease(id, scroll, 8);
        }
        float cut = Math.max(0, Math.min(vis, to - scroll)), y = cy - h / 2;
        float e = Math.min(vis / 3, 20 * k), in = Math.min(1, scroll / e), out = Math.min(1, (full - vis - scroll) / e); // soft ends where there is more to read
        float[] stops = {0, e, vis - e, vis}, seen = {1 - in, 1, 1, 1 - out};
        for (int n = 0; n < 3; n++) for (int half = 0; half < 2; half++) {
            float p = Math.max(stops[n], half == 0 ? 0 : cut), q = Math.min(stops[n + 1], half == 0 ? cut : vis);
            if (q <= p) continue;
            float l = stops[n + 1] - stops[n], ap = seen[n] + (seen[n + 1] - seen[n]) * (p - stops[n]) / l, aq = seen[n] + (seen[n + 1] - seen[n]) * (q - stops[n]) / l;
            c.quad(im, new float[] {x + p, y, 0, x + p, y + h, 0, x + q, y + h, 0, x + q, y, 0}, (scroll + p) / full, half == 0 ? 0.5f : 0, (scroll + q) / full, half == 0 ? 1 : 0.5f, white(a * ap), white(a * aq));
        }
    }

    private void clipped(Item i, float x, float cy, float max, float a) { clippedAt(i, x, cy, max, a, false); }
    private void clippedAt(Item i, float x, float cy, float max, float a, boolean right) {
        if (i.image == null) return;
        float w = Math.min(max, i.image.width), h = i.image.height / 2f;
        part(i.image, right ? x + max - w : x, cy - h / 2, w, h, 0, w / i.image.width, 0.5f, 1, white(a));
    }

    /** Long titles glide to their end and back. */
    private void marquee(Item i, float x, float cy, float max, float a) {
        if (i.image == null) return;
        float w = Math.min(max, i.image.width), over = i.image.width - w, u = over <= 0 ? 0 : over * (float) Math.max(0, Math.min(1, 0.5 - 0.75 * Math.cos(sec * 0.5))), h = i.image.height / 2f;
        part(i.image, x, cy - h / 2, w, h, u / i.image.width, (u + w) / i.image.width, 0.5f, 1, white(a));
    }

    private void track(float x, float y, float w, float a) {
        fill(x, y, w, 2.6f * k, premul(0xffffff, a * 0.3f));
        fill(x, y, w * part, 2.6f * k, premul(accent(), a));
    }

    private float turned;
    private long turnedFrame;
    private float spin(float speed) { if (turnedFrame != frame) { turnedFrame = frame; if (playing) turned = (turned + dt) % 10000; } return turned * speed; }

    private Item art(final float side, final float radius) {
        final BufferedImage src = app.artwork.get(t);
        final String seed = t.key();
        return item("art" + Math.round(side), seed + (src == null ? "" : System.identityHashCode(src)) + side, i -> { BufferedImage b = image(side, side); Graphics2D g = graphics(b); g.drawImage(images.rounded(src, seed, Math.round(side), radius), 0, 0, null); g.dispose(); return b; });
    }

    private void cover(float cx, float cy, float r, float angle, float a, boolean hole) {
        final float size = 24 * Math.max(1, k);
        final BufferedImage src = app.artwork.get(t);
        final String seed = t.key();
        Item d = item(hole ? "cdh" : "cdc", seed + (src == null ? "" : System.identityHashCode(src)) + size, i -> {
            if (hole) return disc(src, seed, size);
            int n = Math.round(size) * 2;
            BufferedImage b = image(n, n);
            Graphics2D g = graphics(b);
            g.drawImage(images.rounded(src, seed, n - 4, (n - 4) / 2f), 2, 2, null);
            g.dispose();
            return b;
        });
        if (d.image != null) spinning(d.image, cx, cy, r, angle, a);
    }

    private void vinyl(float cx, float cy, float r, float a) {
        final float s = k;
        Item v = item("vinyl", "v" + s, i -> {
            int n = Math.round(76 * s);
            BufferedImage b = image(n, n);
            Graphics2D g = graphics(b);
            g.setColor(new Color(0x121016)); g.fill(new java.awt.geom.Ellipse2D.Float(1, 1, n - 2, n - 2));
            g.setStroke(new java.awt.BasicStroke(0.8f * s));
            for (int q = 0; q < 7; q++) { float m = (4 + q * 2.6f) * s; g.setColor(new Color(255, 255, 255, q % 2 == 0 ? 26 : 14)); g.draw(new java.awt.geom.Ellipse2D.Float(m, m, n - 2 * m, n - 2 * m)); }
            g.setColor(new Color(255, 255, 255, 34)); g.fill(new java.awt.geom.Arc2D.Float(2, 2, n - 4, n - 4, 25, 26, java.awt.geom.Arc2D.PIE)); g.fill(new java.awt.geom.Arc2D.Float(2, 2, n - 4, n - 4, 205, 26, java.awt.geom.Arc2D.PIE));
            g.dispose();
            return b;
        });
        if (v.image != null) spinning(v.image, cx, cy, r, 0, a); // light stays where it is; only the label turns
        cover(cx, cy, r * 0.42f, spin(3.4f), a, true);
    }

    /** How far along the song is, as a string of beads around a circle. */
    private void ring(float cx, float cy, float r, float a) {
        int n = 40;
        for (int i = 0; i < n; i++) { double q = Math.PI * 2 * i / n - Math.PI / 2; boolean on = i / (float) n <= part; disc(cx + (float) Math.cos(q) * r, cy + (float) Math.sin(q) * r, (on ? 1.9f : 1.1f) * k, premul(on ? accent() : ink(), a * (on ? 1 : 0.3f))); }
    }

    private PixelImage circle;
    private void disc(float cx, float cy, float r, int tint) {
        if (circle == null) { BufferedImage b = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D g = graphics(b); g.setColor(Color.WHITE); g.fill(new java.awt.geom.Ellipse2D.Float(1, 1, 126, 126)); g.dispose(); circle = new PixelImage(b); }
        c.quad(circle, new float[] {cx - r, cy - r, 0, cx - r, cy + r, 0, cx + r, cy + r, 0, cx + r, cy - r, 0}, 0, 0, 1, 1, tint, tint);
    }

    private float clipX0, clipX1, clipY0, clipY1;
    private void discClipped(float cx, float cy, float r, int tint) {
        disc(cx, cy, 0, 0); // makes sure the picture exists
        float x0 = Math.max(clipX0, cx - r), x1 = Math.min(clipX1, cx + r), y0 = Math.max(clipY0, cy - r), y1 = Math.min(clipY1, cy + r);
        if (x1 <= x0 || y1 <= y0) return;
        part(circle, x0, y0, x1 - x0, y1 - y0, (x0 - cx + r) / (2 * r), (x1 - cx + r) / (2 * r), (y0 - cy + r) / (2 * r), (y1 - cy + r) / (2 * r), tint);
    }

    private PixelImage hubImage, noteImage;
    private PixelImage hub() {
        if (hubImage == null) {
            BufferedImage b = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = graphics(b);
            g.setColor(new Color(0xf6f0e2)); g.fill(new java.awt.geom.Ellipse2D.Float(2, 2, 60, 60));
            g.setColor(new Color(0x23202b)); g.fill(new java.awt.geom.Ellipse2D.Float(12, 12, 40, 40));
            g.setColor(new Color(0xf6f0e2)); for (int i = 0; i < 6; i++) { java.awt.geom.AffineTransform o = g.getTransform(); g.rotate(i * Math.PI / 3, 32, 32); g.fillRect(29, 9, 6, 13); g.setTransform(o); }
            g.dispose();
            hubImage = new PixelImage(b);
        }
        return hubImage;
    }
    private PixelImage note() {
        if (noteImage == null) {
            BufferedImage b = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = b.createGraphics();
            g.setColor(Color.WHITE); g.fillRect(18, 6, 6, 30); g.fillRect(24, 6, 12, 6); g.fillRect(36, 12, 6, 12); g.fillRect(6, 30, 18, 12); g.fillRect(12, 24, 6, 6);
            g.dispose();
            noteImage = new PixelImage(b);
        }
        return noteImage;
    }

    private final Map<String, PixelImage[]> friends = new java.util.concurrent.ConcurrentHashMap<String, PixelImage[]>();
    private static final PixelImage[] NOBODY = {};
    private PixelImage[] friend(final String name) {
        PixelImage[] f = friends.get(name);
        if (f != null) return f;
        friends.put(name, NOBODY);
        exec.execute(() -> { try { Gif g = Critters.make(name); PixelImage[] l = new PixelImage[g.frames.size()]; for (int i = 0; i < l.length; i++) l[i] = new PixelImage(g.frames.get(i)); friends.put(name, l); } catch (IOException | RuntimeException e) { Log.warn("This buddy could not be drawn", e); } });
        return NOBODY;
    }

    private PixelImage wedge;
    /** The little tail of a speech bubble. */
    private void tri(float x, float y, float w, float h, int tint) {
        if (wedge == null) { BufferedImage b = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D g = graphics(b); g.setColor(Color.WHITE); java.awt.geom.Path2D q = new java.awt.geom.Path2D.Float(); q.moveTo(0, 0); q.quadTo(6, 34, 48, 46); q.quadTo(18, 40, 0, 26); q.lineTo(0, 0); g.fill(q); g.dispose(); wedge = new PixelImage(b); }
        c.quad(wedge, new float[] {x, y, 0, x, y + h * 1.4f, 0, x + w * 1.4f, y + h * 1.4f, 0, x + w * 1.4f, y, 0}, 0, 0, 1, 1, tint, tint);
    }

    private void boxed(float x, float y, float w, float h, float radius, int tint) { slices("bx" + Math.round(radius), x, y, w, h, radius, tint); }

    private void song(final Track t, int w, float y, float bh, float a) {
        final float s = k;
        final String text = line != null ? line.text : t.title;
        final String sub = line != null || t.artist.isEmpty() ? "" : "  " + t.artist;
        final Item words = item("words", text + sub + s, i -> {
            Font f = Theme.font(Theme.BOLD, 14.5f * s, text), g2 = Theme.font(Theme.REGULAR, 14 * s, sub);
            // Words get a little extra room, so the highlight around one never touches its neighbours.
            float[] at = new float[text.length() + 1];
            int spaces = 0;
            for (int n = 1; n <= text.length(); n++) { if (text.charAt(n - 1) == ' ') spaces++; at[n] = Theme.width(f, text.substring(0, n)) + spaces * 3.5f * s; }
            float tw = at[text.length()], sw = sub.isEmpty() ? 0 : Theme.width(g2, sub);
            BufferedImage b = image(tw + sw + 2 * s, H * s);
            Graphics2D g = graphics(b);
            g.setFont(f);
            g.setColor(new Color(ink()));
            for (int from = 0, to; from < text.length(); from = to + 1) {
                to = text.indexOf(' ', from);
                if (to < 0) to = text.length();
                if (to > from) g.drawString(text.substring(from, to), s + at[from], H * s / 2 + 5.2f * s);
            }
            g.setFont(g2);
            g.setColor(Theme.veil(180));
            if (sw > 0) g.drawString(sub, s + tw, H * s / 2 + 5.2f * s);
            g.dispose();
            i.at = at;
            return b;
        });
        if (words.image == null) return;
        final String time = Ui.time(t == SAMPLE ? sec * 1000 : app.positionMs());
        Item clock = item("time", time + s, i -> label(time, Theme.MEDIUM, 12.5f, Theme.veil(210), s));
        BufferedImage art = app.artwork.get(t);
        Item disc = item("disc", t.key() + (art == null ? "" : System.identityHashCode(art)) + s, i -> disc(art, t.key(), 24 * s));

        float max = Math.min(w * 0.44f, 620 * s), full = words.image.width, vis = ease("textw", Math.min(max, full), 14);
        float cw = clock.image == null ? 30 * s : clock.image.width;
        float pw0 = 38 * s + cw + 12 * s + vis + 40 * s, x;
        place(pw0, bh);
        x = Math.round(X); y = Math.round(Y);
        float pw = this.pw;
        int back = premul(paper(), 0.9f * a);
        pill(x, y, pw, bh, back);
        spin += playing ? dt * 0.9f : 0;
        if (disc.image != null) spinning(disc.image, x + 19 * s, y + bh / 2, 12 * s, spin, a);
        if (clock.image != null) quad(clock.image, x + 38 * s, y + (bh - clock.image.height) / 2, clock.image.width, clock.image.height, 0, 1, white(a));

        float tx = x + 38 * s + cw + 12 * s, scroll = 0;
        float[] at = words.at;
        if (line != null && at != null && at.length == text.length() + 1) {
            int[] span = word(line, ms);
            float from = at[Math.min(span[0], text.length())] + s, to = at[Math.min(span[1], text.length())] + s;
            if (full > vis + 1) scroll = Math.max(0, Math.min(full - vis, (from + to) / 2 - vis / 2));
            if (!line.text.equals(lastLine)) { lastLine = line.text; values.remove("hx"); values.remove("hw"); values.remove("scroll"); }
            scroll = ease("scroll", scroll, 9);
            float hx = ease("hx", from - 5 * s, 22), hw = ease("hw", to - from + 10 * s, 22);
            float x0 = Math.max(0, hx - scroll) - (hx - scroll < 0 ? 5 * s : 0), x1 = Math.min(vis + 5 * s, hx - scroll + hw);
            if (x1 > x0 + 6 * s) box(tx + x0, y + 6 * s, x1 - x0, bh - 12 * s, premul(accent(), 0.62f * a));
        } else lastLine = null;
        float u0 = scroll / full, u1 = Math.min(1, (scroll + vis) / full);
        quad(words.image, tx, y, (u1 - u0) * full, words.image.height, u0, u1, white(a));

        // Small equalizer.
        float ex = x + pw - 28 * s;
        double sec = lastNanos / 1e9 % 10000;
        for (int i = 0; i < 4; i++) {
            float v = playing ? 4 + 13 * Math.min(1, level * 1.7f) * (float) Math.abs(Math.sin(sec * (3.3 + i * 0.83) + i * 1.9)) : 3;
            v = ease("eq" + i, v, 16) * s;
            fill(ex + i * 4.4f * s, y + bh / 2 + 8.5f * s - v, 2.6f * s, v, premul(accent(), 0.95f * a));
        }
        if (!app.settings.topBarStats || preview) return;
        final int fps = app.fps, ping = app.ping;
        if (fps > 0) {
            Item f = item("fps", fps + "f" + s, i -> label(fps + " FPS", Theme.MEDIUM, 13, Theme.TEXT, s));
            if (f.image != null) {
                float fw = f.image.width + 26 * s, fx = x - fw - 8 * s;
                pill(fx, y, fw, bh, back);
                quad(f.image, fx + 13 * s, y + (bh - f.image.height) / 2, f.image.width, f.image.height, 0, 1, white(a));
            }
        }
        if (ping >= 0) {
            Item f = item("ping", ping + "p" + s, i -> label(ping + " ms", Theme.MEDIUM, 13, Theme.TEXT, s));
            if (f.image != null) {
                float fw = f.image.width + 48 * s, fx = x + pw + 8 * s;
                pill(fx, y, fw, bh, back);
                quad(f.image, fx + 13 * s, y + (bh - f.image.height) / 2, f.image.width, f.image.height, 0, 1, white(a));
                int good = ping < 60 ? 4 : ping < 120 ? 3 : ping < 250 ? 2 : 1, col = good >= 3 ? 0x7ee29a : good == 2 ? 0xffd25a : 0xff7a7a;
                for (int i = 0; i < 4; i++) { float v = (4 + i * 3) * s; fill(fx + fw - 28 * s + i * 4.4f * s, y + bh / 2 + 6.5f * s - v, 2.8f * s, v, i < good ? premul(col, a) : premul(Theme.skin.text, 0.22f * a)); }
            }
        }
    }

    private String lastLine;

    /** Characters of the word being sung. Lines without word times are spread out evenly, so there it is an estimate. */
    static int[] word(Lyrics.Line line, double ms) {
        String t = line.text;
        float sung;
        if (!line.words.isEmpty()) sung = Lyrics.sungChars(line, ms);
        else {
            double span = Math.min((line.endMs - line.startMs) * 0.92, t.length() * 105.0);
            sung = (float) (t.length() * Math.max(0, Math.min(0.999, (ms - line.startMs) / Math.max(1, span))));
        }
        int i = Math.max(0, Math.min(t.length() - 1, (int) sung));
        if (t.charAt(i) == ' ' && i + 1 < t.length()) i++;
        int a = i, b = i;
        while (a > 0 && t.charAt(a - 1) != ' ') a--;
        while (b < t.length() && t.charAt(b) != ' ') b++;
        return new int[] {a, b};
    }

    private int accent() { Track t = app.state().track; return app.settings.accentFromCover && t != null ? Theme.accentOf(app.artwork.get(t)) : app.settings.accent; }

    // ---- quads ----

    static int premul(int rgb, float a) {
        a = Math.max(0, Math.min(1, a));
        return Math.round(255 * a) << 24 | Math.round((rgb >> 16 & 255) * a) << 16 | Math.round((rgb >> 8 & 255) * a) << 8 | Math.round((rgb & 255) * a);
    }

    private static int white(float a) { return Math.round(255 * Math.max(0, Math.min(1, a))) * 0x01010101; }

    private void quad(PixelImage i, float x, float y, float w, float h, float u0, float u1, int tint) {
        c.quad(i, new float[] {x, y, 0, x, y + h, 0, x + w, y + h, 0, x + w, y, 0}, u0, 0, u1, 1, tint, tint);
    }

    private final PixelImage dot = new PixelImage(solid());
    private static BufferedImage solid() { BufferedImage b = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB_PRE); for (int i = 0; i < 16; i++) b.setRGB(i % 4, i / 4, -1); return b; }
    private void fill(float x, float y, float w, float h, int tint) { quad(dot, x, y, w, h, 0.25f, 0.75f, tint); }

    private void pill(float x, float y, float w, float h, int tint) { slices("pill", x, y, w, h, Math.max(0.6f, Math.min(1.4f, Theme.skin.round) * 12) * k, tint); }
    private void box(float x, float y, float w, float h, int tint) { slices("box", x, y, w, h, 6 * k, tint); }

    /** Rounded box of any width from one small image: fixed ends, stretched middle. */
    private void slices(String id, float x, float y, float w, float h, final float radius, int tint) {
        final int ih = Math.round(h), iw = Math.round(radius * 2) + 2;
        Item i = item(id, ih + ":" + iw, n -> {
            BufferedImage b = image(iw, ih);
            Graphics2D g = graphics(b);
            g.setColor(Color.WHITE);
            g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, iw, ih, radius * 2, radius * 2));
            g.dispose();
            return b;
        });
        if (i.image == null) return;
        float e = Math.min(w / 2, i.image.width / 2f), u = e / i.image.width;
        quad(i.image, x, y, e, h, 0, u, tint);
        quad(i.image, x + e, y, w - 2 * e, h, 0.5f, 0.5f, tint);
        quad(i.image, x + w - e, y, e, h, 1 - u, 1, tint);
    }

    private void spinning(PixelImage i, float cx, float cy, float r, float angle, float a) {
        float s = (float) Math.sin(angle) * r, co = (float) Math.cos(angle) * r;
        c.quad(i, new float[] {cx - co + s, cy - s - co, 0, cx - co - s, cy - s + co, 0, cx + co - s, cy + s + co, 0, cx + co + s, cy + s - co, 0}, 0, 0, 1, 1, white(a), white(a));
    }

    // ---- painting, off the render thread ----

    private static BufferedImage image(float w, float h) { return new BufferedImage(Math.max(1, (int) Math.ceil(w)), Math.max(1, Math.round(h)), BufferedImage.TYPE_INT_ARGB_PRE); }
    private static Graphics2D graphics(BufferedImage b) { Graphics2D g = b.createGraphics(); Images.quality(g); return g; }

    private static BufferedImage label(String t, Font base, float size, Color col, float s) {
        Font f = Theme.font(base, size * s, t);
        BufferedImage b = image(Theme.width(f, t) + 2, 18 * s);
        Graphics2D g = graphics(b);
        g.setFont(f);
        g.setColor(col);
        g.drawString(t, 1, 9 * s + size * s * 0.36f);
        g.dispose();
        return b;
    }

    /** The cover as a record with a hole. A one-pixel clear margin keeps its edge smooth while it turns. */
    private BufferedImage disc(BufferedImage art, String seed, float size) {
        int n = Math.round(size) * 2;
        BufferedImage b = image(n, n);
        Graphics2D g = graphics(b);
        g.drawImage(images.rounded(art, seed, n - 4, (n - 4) / 2f), 2, 2, null);
        g.setColor(new Color(0x0b0b11));
        float r = n * 0.11f;
        g.fill(new java.awt.geom.Ellipse2D.Float(n / 2f - r, n / 2f - r, 2 * r, 2 * r));
        g.dispose();
        return b;
    }
}
