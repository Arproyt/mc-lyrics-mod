package dev.voxle.core.ui;

import dev.voxle.core.Settings;
import dev.voxle.core.audio.Effects;
import dev.voxle.core.model.Track;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.List;

/** The floating panels above the player bar: speed, pitch and reverb; the equalizer; and the queue. */
final class Panels {
    private static final float[] SPEEDS = {0.8f, 0.9f, 1f, 1.15f, 1.25f, 1.35f};
    private static final String[] EQ_NAMES = {"Flat", "Deep bass", "Punch", "Vocals", "Bright", "Warm", "Night", "Loud", "Phone"};
    private static final float[][] EQ = {
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, {7, 6, 4, 1.5f, 0, 0, 0, 0, 0, 0}, {4, 5, 2, -1, -2, 0, 2, 3, 2, 1},
        {-3, -2, -1, 1, 3, 4, 3.5f, 2, 0, -1}, {-1, -1, 0, 0, 0, 1, 2, 4, 5, 5}, {2, 3, 3, 2, 1, 0, -1, -2, -3, -3},
        {-6, -4, -1, 1, 2, 2, 1, -1, -3, -5}, {5, 4, 1, 0, -1.5f, -1, 1, 3, 4, 4}, {-12, -12, -7, 0, 4, 5, 4, 0, -9, -12}};

    private final PlayerApp p;
    private final Settings s;

    Panels(PlayerApp p) { this.p = p; this.s = p.app.settings; }

    Rectangle2D.Float bounds(Ui ui, PlayerApp.Panel k, boolean fullscreen) {
        float w = k == PlayerApp.Panel.QUEUE ? 380 : k == PlayerApp.Panel.EQUALIZER ? 420 : 360;
        float bottom = p.barTop - PlayerApp.GAP - 8, note = foreign() ? 46 : 0;
        float h = k == PlayerApp.Panel.QUEUE ? Math.min(620, bottom - 70) : k == PlayerApp.Panel.EQUALIZER ? 384 + note : 448 + note;
        h = Math.min(h, bottom - 8);
        float x = fullscreen ? Math.min(ui.w - w - 18, ui.w * 0.27f + 60) : ui.w - w - 18;
        return new Rectangle2D.Float(x, bottom - h, w, h);
    }

    /** True while the song comes from somewhere whose sound Voxle never touches. */
    private boolean foreign() { return p.app.provider() != p.app.local; }

    void draw(Ui ui, PlayerApp.Panel k, Rectangle2D.Float r, float a, boolean closing) {
        if (closing) ui.blocked = true;
        Composite old = ui.g.getComposite();
        if (a < 1) ui.g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
        float y = r.y + (1 - a) * 10;
        ui.shadow(r.x, y, r.width, r.height, 18);
        ui.panel(r.x, y, r.width, r.height, 16, Theme.SURFACE);
        if (k == PlayerApp.Panel.QUEUE) queue(ui, r.x, y, r.width, r.height);
        else if (k == PlayerApp.Panel.EQUALIZER) equalizer(ui, r.x, y, r.width, r.height);
        else effects(ui, r.x, y, r.width, r.height);
        ui.g.setComposite(old);
    }

    private void changed() { p.app.local.applyEffects(); s.changed(); }

    private void note(Ui ui, float x, float y, float w) {
        if (!foreign()) return;
        ui.paragraph("These change songs from your own files. " + p.app.provider().displayName() + " plays its own sound.", x + 20, y, 12.5f, 17, Theme.MUTED, w - 40);
    }

    private void effects(Ui ui, float x, float y, float w, float h) {
        float pad = 20, cw = w - 2 * pad;
        ui.text("Effects", x + pad, y + 34, Theme.BOLD, 18, Theme.TEXT, cw);
        boolean plain = s.speed == 1 && !s.reverbOn && (s.linkPitch || s.pitch == 0);
        if (!plain && ui.chip("fxreset", "Reset", x + w - pad - ui.chipWidth("Reset"), y + 15, ui.chipWidth("Reset"), false)) { s.speed = 1; s.pitch = 0; s.reverbOn = false; changed(); }
        String[] names = {"Normal", "Slowed + reverb", "Sped up", "Nightcore"};
        float[] sp = {1, 0.85f, 1.15f, 1.3f};
        float px = x + pad;
        for (int i = 0; i < 4; i++) {
            boolean rv = i == 1, on = Math.abs(s.speed - sp[i]) < 0.004f && s.reverbOn == rv && s.linkPitch;
            float w1 = ui.chipWidth(names[i]) - 8;
            if (ui.chip("fxp" + i, names[i], px, y + 54, w1, on)) { s.linkPitch = true; s.pitch = 0; s.speed = sp[i]; s.reverbOn = rv; if (rv) s.reverb = 0.45f; changed(); }
            px += w1 + 6;
        }
        px = x + pad;
        String[] extraNames = {"Bass boost", "Studio", "Dreamy", "Lo-fi"};
        for (int i = 0; i < 4; i++) {
            float w1 = ui.chipWidth(extraNames[i]) - 4;
            if (ui.chip("fxe" + i, extraNames[i], px, y + 88, w1, false)) {
                if (i == 0) { s.eq = EQ[1].clone(); s.eqOn = true; }
                else if (i == 1) { s.eq = new float[] {-1, -1, 0, 0, 1, 2, 2.5f, 3, 2.5f, 2}; s.eqOn = true; }
                else if (i == 2) { s.linkPitch = true; s.pitch = 0; s.speed = 0.92f; s.reverbOn = true; s.reverb = 0.62f; }
                else { s.linkPitch = true; s.pitch = 0; s.speed = 0.96f; s.reverbOn = true; s.reverb = 0.35f; s.eq = new float[] {-6, -3, 0, 2, 3, 2, 0, -3, -7, -10}; s.eqOn = true; }
                changed();
            }
            px += w1 + 6;
        }
        float cy = y + 128, gap = 6, chip = (cw - 5 * gap) / 6;
        for (int i = 0; i < SPEEDS.length; i++) {
            float v = SPEEDS[i];
            String l = v == 1 ? "1.0×" : (v * 100 % 10 == 0 ? String.format(java.util.Locale.ROOT, "%.1f×", v) : String.format(java.util.Locale.ROOT, "%.2f×", v));
            if (ui.chip("sp" + i, l, x + pad + i * (chip + gap), cy, chip, Math.abs(s.speed - v) < 0.004f)) { s.speed = v; changed(); }
        }
        cy += 60;
        float v = tune(ui, "Speed", x + pad, cy, cw, s.speed, Effects.MIN_SPEED, Effects.MAX_SPEED, 0.01f, 0.05f, String.format(java.util.Locale.ROOT, "%.2f×", s.speed));
        if (v != s.speed) { s.speed = v; changed(); }
        cy += 52;
        float shown = s.linkPitch ? Effects.vinylPitch(s.speed) : s.pitch;
        String st = (shown > 0.05f ? "+" : "") + String.format(java.util.Locale.ROOT, "%.1f", Math.abs(shown) < 0.05f ? 0 : shown);
        float n = tune(ui, "Pitch", x + pad, cy, cw, shown, -12, 12, 0.5f, 1, st);
        if (Math.abs(n - shown) > 0.0001f) {
            if (s.linkPitch) s.speed = Math.max(Effects.MIN_SPEED, Math.min(Effects.MAX_SPEED, Effects.vinylSpeed(n))); else s.pitch = n; // linked like a record: turning either turns both
            changed();
        }
        cy += 44;
        if (line(ui, "Link speed to pitch", x + pad, cy, cw, s.linkPitch)) { if (s.linkPitch) s.pitch = Math.round(Effects.vinylPitch(s.speed) * 2) / 2f; s.linkPitch = !s.linkPitch; changed(); }
        cy += 38;
        if (line(ui, "Keep across tracks", x + pad, cy, cw, s.keepEffects)) { s.keepEffects = !s.keepEffects; s.changed(); }
        cy += 38;
        if (line(ui, "Reverb", x + pad, cy, cw, s.reverbOn)) { s.reverbOn = !s.reverbOn; changed(); }
        cy += 44;
        Composite old = ui.g.getComposite();
        float on = ui.anim("rvon", s.reverbOn ? 1 : 0.38f, 14);
        ui.g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, on * (old instanceof AlphaComposite ? ((AlphaComposite) old).getAlpha() : 1)));
        float rv = tune(ui, "Amount", x + pad, cy, cw, s.reverb, 0, 1, 0.02f, 0.05f, Math.round(s.reverb * 100) + "%");
        ui.g.setComposite(old);
        if (rv != s.reverb) { s.reverb = rv; s.reverbOn = true; changed(); }
        note(ui, x, y + h - 34, w);
    }

    private boolean line(Ui ui, String label, float x, float cy, float w, boolean on) {
        ui.text(label, x, cy + 5, Theme.MEDIUM, 14, Theme.TEXT, w - 60);
        return ui.toggle("p" + label, x + w - 40, cy, on);
    }

    private float tune(Ui ui, String label, float x, float cy, float w, float v, float lo, float hi, float tick, float step, String shown) {
        ui.text(label, x, cy + 5, Theme.MEDIUM, 14, Theme.TEXT, 70);
        float end = x + w;
        ui.text(shown, end - ui.width(shown, Theme.MEDIUM, 13), cy + 4.6f, Theme.MEDIUM, 13, Theme.TEXT, 60);
        float n = v;
        if (small(ui, label + "m", Icons.MINUS, x + 82, cy)) n = Math.max(lo, snap(v - step, step));
        if (small(ui, label + "p", Icons.PLUS, end - 66, cy)) n = Math.min(hi, snap(v + step, step));
        float d = ui.dial(label, x + 98, cy, end - 82 - x - 98, n, lo, hi, tick);
        if (d != n) n = Math.max(lo, Math.min(hi, snap(d, tick)));
        return n;
    }

    private static float snap(float v, float step) { return (float) (Math.round(v / step) * (double) step); }

    private boolean small(Ui ui, String id, Icons i, float cx, float cy) {
        ui.round(cx - 12, cy - 12, 24, 24, 8, Theme.RAISED);
        return ui.iconButton("tn" + id, i, cx, cy, 13, Theme.MUTED);
    }

    private void equalizer(Ui ui, float x, float y, float w, float h) {
        float pad = 20, cw = w - 2 * pad;
        ui.text("Equalizer", x + pad, y + 34, Theme.BOLD, 18, Theme.TEXT, cw);
        if (ui.toggle("eqon", x + w - pad - 40, y + 28, s.eqOn)) { s.eqOn = !s.eqOn; changed(); }
        float cx = x + pad, cy = y + 54;
        for (int i = 0; i < EQ.length; i++) {
            float bw = ui.chipWidth(EQ_NAMES[i]);
            if (cx + bw > x + w - pad) { cx = x + pad; cy += 34; }
            if (ui.chip("eq" + i, EQ_NAMES[i], cx, cy, bw, s.eqOn && same(EQ[i], s.eq))) { s.eq = EQ[i].clone(); s.eqOn = true; changed(); }
            cx += bw + 6;
        }
        float top = y + 146, fh = 176, step = (cw - 34) / 10;
        for (int d = -12; d <= 12; d += 6) {
            float ly = top + fh / 2 - d / 12f * fh / 2;
            ui.round(x + pad, ly - 0.5f, cw - 34, 1, 0.5f, Theme.veil(d == 0 ? 34 : 13));
            String l = (d > 0 ? "+" : "") + d;
            ui.text(l, x + w - pad - ui.width(l, Theme.REGULAR, 11), ly + 4, Theme.REGULAR, 11, Theme.FAINT, 30);
        }
        float[] now = s.eq;
        // The curve behind the faders shows the shape at a glance.
        java.awt.geom.Path2D.Float curve = new java.awt.geom.Path2D.Float();
        for (int i = 0; i < 10; i++) {
            float fx = x + pad + step * (i + 0.5f), fy = top + fh / 2 - ui.anim("cv" + i, now[i], 16) / 12 * fh / 2;
            if (i == 0) curve.moveTo(fx, fy); else { float px = x + pad + step * (i - 0.5f), py = (float) curve.getCurrentPoint().getY(); curve.curveTo(px + step / 2, py, fx - step / 2, fy, fx, fy); }
        }
        java.awt.Stroke stroke = ui.g.getStroke();
        ui.g.setStroke(new java.awt.BasicStroke(2));
        ui.g.setColor(Theme.alpha(s.eqOn ? ui.accent : Theme.FAINT, 0.45f));
        ui.g.draw(curve);
        ui.g.setStroke(stroke);
        for (int i = 0; i < 10; i++) {
            float fx = x + pad + step * (i + 0.5f);
            float v = ui.fader("b" + i, fx, top, fh, now[i], 12, s.eqOn);
            int hz = Effects.BANDS[i];
            ui.centered(hz >= 1000 ? hz / 1000 + "k" : String.valueOf(hz), fx, top + fh + 26, Theme.REGULAR, 11.5f, Theme.MUTED, step);
            if (v != now[i]) { float[] e = now.clone(); e[i] = v; s.eq = e; s.eqOn = true; now = e; changed(); }
        }
        note(ui, x, y + h - 34, w);
    }

    private static boolean same(float[] a, float[] b) { for (int i = 0; i < 10; i++) if (Math.abs(a[i] - b[i]) > 0.05f) return false; return true; }

    private double queueSeen = -1;

    private void queue(Ui ui, float x, float y, float w, float h) {
        ui.text("Queue", x + 20, y + 34, Theme.BOLD, 18, Theme.TEXT, w);
        List<Track> q = p.app.local.queue();
        int cur = p.app.local.queueIndex();
        if (foreign()) { ui.paragraph("The queue for this song lives in " + p.app.provider().displayName() + ". Skip and go back still work from here.", x + 20, y + 74, 14, 21, Theme.MUTED, w - 40); return; }
        if (q.isEmpty()) { ui.paragraph("Nothing is queued. Play a song, an album or a mix and the songs after it show up here.", x + 20, y + 74, 14, 21, Theme.MUTED, w - 40); return; }
        long totalMs = p.app.local.remainingQueueDurationMs();
        int left = Math.max(0, q.size() - Math.max(0, cur));
        String meta = left + (left == 1 ? " song" : " songs") + (totalMs > 0 ? " · " + ((totalMs + 59999L) / 60000L) + " min" : "");
        ui.text(meta, x + 82, y + 32, Theme.REGULAR, 12.5f, Theme.MUTED, 140);
        if (cur < q.size() - 1 && ui.chip("qclear", "Clear next", x + w - 20 - ui.chipWidth("Clear next"), y + 15, ui.chipWidth("Clear next"), false)) { p.app.local.clearUpcoming(); return; }
        float top = y + 54, vh = h - 106;
        Shape clip = ui.clip(x, top, w, vh);
        if (ui.time - queueSeen > 0.4) { ui.jumpTo("queue", Math.max(0, cur * 52 - 52)); } // just opened: start at the current song
        queueSeen = ui.time;
        float off = ui.scroll("queue", x, top, w - 2, vh, q.size() * 52);
        for (int i = Math.max(0, (int) (off / 52)); i < q.size() && top + i * 52 - off < top + vh; i++) {
            Track t = q.get(i);
            float ry = top + i * 52 - off, cy = ry + 26, rx = x + 10, rw = w - 22;
            boolean over = ui.hover(rx, ry, rw, 52);
            float a = ui.anim("q" + i, over ? 1 : 0, 20);
            if (i == cur || a > 0.01f) ui.round(rx, ry + 1, rw, 50, 10, Theme.veil(i == cur ? 26 : Math.round(18 * a)));
            ui.cover(p.app.artwork.get(t), t.key(), rx + 8, cy - 19, 38, 8);
            float dim = i < cur ? 0.45f : 1;
            ui.text(t.title, rx + 58, cy - 2, Theme.MEDIUM, 14, i == cur ? ui.accent : Theme.alpha(Theme.TEXT, dim), rw - 110);
            ui.text(t.artist, rx + 58, cy + 15, Theme.REGULAR, 12.5f, Theme.alpha(Theme.MUTED, dim), rw - 110);
            if (i == cur) TrackList.bars(ui, rx + rw - 22, cy, p.app.state().playing);
            else if (over && ui.iconButton("qx" + i, Icons.CLOSE, rx + rw - 22, cy, 13, Theme.MUTED)) { p.app.local.removeAt(i); break; }
            else if (ui.click(rx, ry, rw, 52)) p.app.local.jumpTo(i);
        }
        ui.unclip(clip);
        float fy = y + h - 42;
        String stopLbl = p.app.stopAfterTrack() ? "Stopping after song" : "Stop after song";
        float sw = ui.chipWidth(stopLbl);
        if (ui.chip("qstop", stopLbl, x + 16, fy, sw, p.app.stopAfterTrack())) p.app.toggleStopAfterTrack();
        String sleepLbl = p.app.sleepTimerMinutes() > 0 ? "Sleep: " + p.app.sleepTimerText() : "Sleep timer";
        float slw = ui.chipWidth(sleepLbl);
        if (ui.chip("qsleep", sleepLbl, x + w - 16 - slw, fy, slw, p.app.sleepTimerMinutes() > 0)) p.app.cycleSleepTimer();
    }
}
