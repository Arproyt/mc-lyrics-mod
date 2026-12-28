package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The display that is shown while playing, inside a rectangle of the player, exactly as the game will show it. */
public final class HudPreview {
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "Voxle Display Preview"); t.setDaemon(true); return t; });
    private final Hud hud;
    /** Where the display is, in parts of the rectangle: left, top, width, height. */
    public volatile float left, top, width, height;

    public HudPreview(Voxle app) { hud = new Hud(app, exec); hud.setPreview(); }

    public void draw(Canvas to, float x, float y, float w, float h) {
        if (w < 40 || h < 40) return;
        Canvas c = (i, q, u0, v0, u1, v1, l, r) -> {
            float[] m = q.clone();
            for (int k = 0; k < 12; k += 3) { m[k] += x; m[k + 1] += y; }
            for (int k = 0; k < 12; k += 3) if (m[k] < x - 1 || m[k] > x + w + 1 || m[k + 1] < y - 1 || m[k + 1] > y + h + 1) return; // stay inside the picture of the game
            to.quad(i, m, u0, v0, u1, v1, l, r);
        };
        hud.draw(c, Math.round(w), Math.round(h));
        left = hud.X / w; top = hud.Y / h; width = hud.pw / w; height = hud.ph / h;
    }
}
