package dev.voxle.core.ui;

import dev.voxle.core.Voxle;
import dev.voxle.core.util.Log;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Paints the player on its own thread and hands finished frames to the render thread. The game only ever
 * uploads a texture; a slow repaint can delay the player's picture but never Minecraft's frame.
 */
public final class PlayerSurface {
    private static final int MAX_PIXELS = 2560 * 1440;

    /** Laid over the game around the window. */
    static final Color DIM = new Color(0, 0, 0, 120);

    private enum Kind { MOVE, DOWN, UP, RIGHT, WHEEL, TYPE, BACKSPACE, ENTER }

    private static final class Input {
        final Kind kind;
        final float x, y;
        final String text;
        Input(Kind kind, float x, float y, String text) { this.kind = kind; this.x = x; this.y = y; this.text = text; }
    }

    public final PlayerApp player;
    private final Voxle app;
    private final Ui ui = new Ui();
    private final Object lock = new Object();
    private final List<Input> inputs = new ArrayList<Input>();
    private final PixelImage image = new PixelImage(), top = new PixelImage();
    private final Thread thread;

    // Guarded by lock.
    private int width, height;
    private boolean visible, closed;
    private Frame next, shown;
    private boolean fresh;

    /** Everything one picture consists of, from back to front. */
    private static final class Frame {
        BufferedImage base, top;
        int[] baseChanged, topChanged;
        ScrollLayer.Shot scroll;
        Backdrop.Scene back;
        float margin, shrink = 1;
        Glide.Zones zones;
    }

    private final Backdrop backdrop = new Backdrop();
    private final List<BufferedImage> pool = new ArrayList<BufferedImage>();
    // Interface thread only: the last pictures handed over, to find out what changed.
    private BufferedImage lastBase, lastTop;
    private ScrollLayer layer;
    private volatile ScrollLayer.Shot current;
    private volatile float pointerX = -1, pointerY = -1;
    private long drawnNanos, steppedNanos;
    private volatile boolean typing;
    private long shownNanos;

    public PlayerSurface(Voxle app) {
        this.app = app;
        this.player = new PlayerApp(app);
        thread = new Thread(new Runnable() { @Override public void run() { loop(); } }, "Voxle Interface");
        thread.setDaemon(true);
        thread.start();
    }

    // ---- render thread ----

    public void show() { synchronized (lock) { visible = true; shownNanos = System.nanoTime(); inputs.clear(); lock.notifyAll(); } }
    public void hide() { synchronized (lock) { visible = false; zones = null; held = false; next = shown = null; fresh = false; lock.notifyAll(); } typing = false; }

    /** True while a text field has focus, when keys must not trigger shortcuts. */
    public boolean isTyping() { return typing; }

    private void push(Input i) { synchronized (lock) { inputs.add(i); lock.notifyAll(); } }

    /** Mouse positions are framebuffer pixels. */
    public void mouseMoved(double x, double y) {
        pointerX = (float) x;
        pointerY = (float) y;
        Glide.Zones z = zones;
        if (z != null && !held && !player.followsPointer()) { // painting again only pays when something is entered or left
            long s = z.signature((float) x * shrink, (float) y * shrink);
            if (s == signature) return;
            signature = s;
        }
        synchronized (lock) {
            if (!inputs.isEmpty() && inputs.get(inputs.size() - 1).kind == Kind.MOVE) inputs.remove(inputs.size() - 1);
            inputs.add(new Input(Kind.MOVE, (float) x, (float) y, null));
            lock.notifyAll();
        }
    }
    private volatile Glide.Zones zones;
    private volatile long signature;
    private volatile boolean held;
    private final Glide glide = new Glide();
    public void mouseDown(double x, double y, int button) { held = true; pointerX = (float) x; pointerY = (float) y; glide.tap((float) x, (float) y); push(new Input(button == 1 ? Kind.RIGHT : Kind.DOWN, (float) x, (float) y, null)); }
    public void mouseUp(double x, double y) { held = false; signature = 0; push(new Input(Kind.UP, (float) x, (float) y, null)); }
    /** The page under the pointer starts moving at once, without waiting for the interface thread. */
    public void wheel(double amount) {
        ScrollLayer.Shot s = current;
        if (s != null && !s.blocked) {
            float x = pointerX * shrink, y = pointerY * shrink;
            boolean over = x >= s.x && y >= s.y && x < s.x + s.w && y < s.y + s.h && (s.covered == null || !s.covered.contains(x, y));
            if (over) { s.scroller.by((float) -amount * 104); synchronized (lock) { lock.notifyAll(); } return; }
        }
        push(new Input(Kind.WHEEL, (float) amount, 0, null));
    }
    private volatile float shrink = 1;
    public void type(String text) {
        StringBuilder b = new StringBuilder();
        for (char c : text.toCharArray()) if (c >= ' ' && c != 127) b.append(c);
        push(new Input(Kind.TYPE, 0, 0, b.toString()));
    }
    public void backspace() { push(new Input(Kind.BACKSPACE, 0, 0, null)); }
    public void enter() { push(new Input(Kind.ENTER, 0, 0, null)); }

    /** Draws the newest finished frame over a dimmed game. Never waits for painting. */
    public void draw(Canvas canvas, int w, int h) {
        long now = System.nanoTime();
        float dt = drawnNanos == 0 ? 0 : Math.min(0.1f, (now - drawnNanos) / 1e9f);
        drawnNanos = now;
        Frame f;
        synchronized (lock) {
            if (w != width || h != height) { width = w; height = h; lock.notifyAll(); }
            if (fresh && next != null) {
                Frame n = next;
                if (shown == null || shown.base != n.base) image.set(n.base, n.baseChanged);
                if (n.top != null && (shown == null || shown.top != n.top)) top.set(n.top, n.topChanged);
                shown = n;
                fresh = false;
            }
            f = shown;
            if (f != null && f.scroll != null) for (ScrollLayer.Band b : f.scroll.bands) if (b.pending != null) { b.tex.set(b.pending, b.changed); b.shown = b.pending; b.pending = null; }
        }
        if (f == null) return;
        float t = app.settings.animationSpeed <= 0 ? 1 : Math.min(1, (now - shownNanos) / 1.6e8f);
        float a = 1 - (1 - t) * (1 - t);
        float rise = (1 - t) * (1 - t) * h * 0.02f, k = 1 / f.shrink;
        Canvas c = canvas;
        if (t < 1) { final float fr = rise, fa = a; final Canvas to = canvas; c = (i, q, u0, v0, u1, v1, l, r) -> { float[] m = q.clone(); for (int n = 1; n < 12; n += 3) m[n] += fr; to.quad(i, m, u0, v0, u1, v1, fade(l, fa), fade(r, fa)); }; }
        backdrop.behind(c, f.back, w, h, f.margin * k, dt, app);
        int full = 0xffffffff;
        ScrollLayer.rect(c, image, 0, 0, w, h, 0, 1, full);
        if (f.scroll != null) {
            f.scroll.scroller.step(dt, app.settings.animationSpeed);
            ScrollLayer.draw(c, f.scroll, k);
        }
        backdrop.between(c, f.back, w, h, f.margin * k, app);
        if (f.top != null) ScrollLayer.rect(c, top, 0, 0, w, h, 0, 1, full);
        if (f.top != null || f.zones != null) if (!app.settings.lite && app.settings.animationSpeed > 0) glide.draw(c, f.zones, pointerX, pointerY, k, w * h * f.shrink * f.shrink * 0.1f, dt, Theme.skin.light(), Theme.skin.shape == Skin.Shape.GUMMY || Theme.skin.shape == Skin.Shape.GLOSS, h / 1000f);
        backdrop.above(c, f.back, w, h, f.margin * k, app);
    }

    static int fade(int argb, float a) { int r = 0; for (int s = 0; s < 32; s += 8) r |= Math.round((argb >>> s & 255) * a) << s; return r; }

    public void close() { synchronized (lock) { closed = true; lock.notifyAll(); } }

    // ---- interface thread ----

    private void loop() {
        long last = System.nanoTime();
        long wait = 0;
        int errors = 0;
        while (true) {
            int w, h;
            List<Input> batch;
            synchronized (lock) {
                try {
                    if (wait > 0 && inputs.isEmpty() && !closed) lock.wait(wait);
                    while (!closed && (!visible || width < 16 || height < 16)) {
                        if (!visible) release();
                        lock.wait();
                        last = System.nanoTime();
                    }
                } catch (InterruptedException e) { return; }
                if (closed) return;
                w = width;
                h = height;
                // Take events up to and including the first button change, so a fast click spans two frames.
                int n = 0;
                while (n < inputs.size()) { Kind k = inputs.get(n++).kind; if (k == Kind.DOWN || k == Kind.UP || k == Kind.RIGHT) break; }
                batch = new ArrayList<Input>(inputs.subList(0, n));
                inputs.subList(0, n).clear();
            }
            long now = System.nanoTime();
            float dt = Math.min(0.05f, (now - last) / 1e9f);
            // While a page glides, its strips are already on the graphics card: painting again would only cost time.
            ScrollLayer.Shot sc = current;
            boolean gliding = sc != null && sc.scroller.moving();
            if (gliding && batch.isEmpty() && !busy && layer != null && covered(sc)) { wait = 6; settle = true; continue; }
            last = now;
            try {
                boolean moving = busy = paint(w, h, dt, batch);
                if (gliding || settle) { settle = gliding; moving = true; }
                errors = 0;
                paints++;
                paintNanos += System.nanoTime() - now;
                boolean more;
                synchronized (lock) { more = !inputs.isEmpty(); }
                long spent = (System.nanoTime() - now) / 1000000;
                wait = more && !app.settings.lite ? 0 : Math.max(1, (app.settings.lite ? 1000 / Math.max(5, app.settings.liteFps) : moving ? 7 : ui.isAmbient() ? 33 : app.state().playing || typing ? 100 : 250) - spent);
            } catch (RuntimeException e) {
                if (errors++ < 3) Log.warn("The player could not be drawn", e);
                wait = 500;
            }
        }
    }

    /** For measuring: pages painted and the time they took. */
    volatile long paints, paintNanos;

    private boolean busy, settle;

    /** True when the strips just outside the window are ready in the direction of travel. */
    private boolean covered(ScrollLayer.Shot s) {
        float pos = s.scroller.pos * s.scale, goal = s.scroller.target * s.scale, ahead = s.h * 0.5f;
        if (layer.moves != s.scroller.moves) { layer.moves = s.scroller.moves; if (Math.abs(goal - pos) > 4) layer.stamp++; }
        return layer.covers(pos - (goal < pos ? ahead : 0), pos + s.h + (goal > pos ? ahead : 0), s.scroller.max * s.scale + s.h);
    }

    /** Lets go of everything large while the player is closed. Called with the lock held. */
    private void release() {
        pool.clear();
        lastBase = lastTop = null;
        restless = null;
        active.clear(); until.clear(); under.clear();
        current = null;
        if (layer != null) layer.dispose();
        layer = null;
    }

    private BufferedImage target(int w, int h) {
        BufferedImage busy1, busy2, busy3, busy4;
        synchronized (lock) { busy1 = next == null ? null : next.base; busy2 = shown == null ? null : shown.base; busy3 = next == null ? null : next.top; busy4 = shown == null ? null : shown.top; }
        for (java.util.Iterator<BufferedImage> i = pool.iterator(); i.hasNext();) {
            BufferedImage b = i.next();
            if (b.getWidth() != w || b.getHeight() != h) i.remove();
            else if (b != busy1 && b != busy2 && b != busy3 && b != busy4 && b != lastBase && b != lastTop && b != painting) return b;
        }
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        pool.add(b);
        return b;
    }

    /** Logical units per framebuffer pixel: the window grows with the screen but stays readable when small. */
    static float scaleFor(int w, int h, float user) { return Math.max(0.6f, Math.min(4, Math.max(0.78f, Math.min(w / 1900f, h / 1070f)) * user)); }

    private BufferedImage painting, topPainting;
    private Graphics2D baseG;
    private float margin, scale;
    private ScrollLayer.Shot shot;

    // ---- painting only what changed ----

    /** Areas a pointer entered or left a moment ago: x, y, width, height, whether it scrolls, and until when they may still move. */
    private final List<float[]> active = new ArrayList<float[]>();
    private final List<Long> until = new ArrayList<Long>();
    private List<float[]> under = new ArrayList<float[]>();
    private Glide.Zones restless;
    private String state = "";
    private long fullUntil, lastFull;
    private boolean owed;
    /** The parts to paint this time, of the window and of its scrolling content; null when everything is. */
    private java.awt.Rectangle part, inner;
    long partial;

    private static boolean equal(float[] a, float[] b) { for (int i = 0; i < 5; i++) if (Math.abs(a[i] - b[i]) > 0.5f) return false; return true; }

    private java.awt.Rectangle around(boolean scrolls, int w, int h) {
        java.awt.geom.Rectangle2D.Float r = null;
        float m = 16 * scale;
        for (int i = 0; i < active.size() + (restless == null ? 0 : restless.n); i++) {
            float[] a = i < active.size() ? active.get(i) : restless.rect(i - active.size());
            if (a[4] != 0 != scrolls) continue;
            java.awt.geom.Rectangle2D.Float q = new java.awt.geom.Rectangle2D.Float(a[0] - m, a[1] - m, a[2] + 2 * m, a[3] + 2 * m);
            if (r == null) r = q; else java.awt.geom.Rectangle2D.union(r, q, r);
        }
        java.awt.Rectangle o = r == null ? new java.awt.Rectangle() : r.getBounds().intersection(new java.awt.Rectangle(0, 0, w, h));
        return o.width <= 0 || o.height <= 0 ? new java.awt.Rectangle() : o;
    }

    /**
     * Decides whether painting a few areas is enough. That is so while the pointer alone changes things: what it enters or
     * leaves is painted for a moment, and once everything rests the whole page is painted again, which also catches
     * anything this missed.
     */
    private void plan(int w, int h, List<Input> batch, long now) {
        part = inner = null;
        Glide.Zones z = zones;
        String s = player.state();
        boolean moves = true;
        for (Input i : batch) moves &= i.kind == Kind.MOVE;
        if (!moves || held) fullUntil = now + 700000000L;
        if (!s.equals(state)) { state = s; fullUntil = now + 900000000L; }
        if (z != null) {
            List<float[]> in = z.list(pointerX * shrink, pointerY * shrink);
            for (List<float[]> l : java.util.Arrays.asList(under, in)) for (float[] a : l) {
                boolean both = false;
                for (float[] b : l == in ? under : in) both |= equal(a, b);
                if (!both) { active.add(a); until.add(now + 480000000L); }
            }
            under = in;
        }
        for (int i = active.size() - 1; i >= 0; i--) if (until.get(i) < now) { active.remove(i); until.remove(i); }
        ScrollLayer.Shot c = current;
        boolean ok = now > fullUntil && z != null && lastBase != null && lastBase.getWidth() == w && lastBase.getHeight() == h && lastTop != null && lastTop.getWidth() == w && lastTop.getHeight() == h && c != null && layer != null && !c.scroller.moving() && !settle
            && player.plain() && ui.focus == null && now - lastFull < 1500000000L && !(owed && active.isEmpty()) && (!active.isEmpty() || restless != null && restless.n > 0);
        if (ok) {
            java.awt.Rectangle a = around(false, w, h), b = around(true, w, 1 << 24);
            if ((a.width * (long) a.height) + b.width * (long) Math.min(b.height, h) < w * (long) h * 6 / 10) { part = a; inner = b; partial++; owed |= !active.isEmpty(); return; }
        }
        lastFull = now;
        owed = false;
    }

    /** Called by the first scrolling area of a frame: its content goes onto strips, and what follows on top of them. */
    private final Ui.Stage stage = new Ui.Stage() {
        @Override public boolean begin(String id, Scroller s, float x, float y, float w, float h) {
            if (shot != null) return false;
            int rx = Math.round(margin + x * scale), ry = Math.round(margin + y * scale), rw = Math.round(w * scale), rh = Math.round(h * scale);
            if (rw < 8 || rh < 8) return false;
            if (layer == null || !layer.id.equals(id) || layer.w != rw) { synchronized (lock) { if (layer != null) layer.dispose(); layer = new ScrollLayer(id, rw); } }
            float pos = Math.round(s.pos * scale), goal = Math.round(Math.max(0, Math.min(s.max, s.target)) * scale), content = s.max * scale + rh;
            boolean far = s.moving() || idle > 2;
            float up = far ? rh * (goal < pos ? 1.1f : 0.4f) : 0, down = far ? rh * (goal > pos ? 1.1f : 0.6f) : 0;
            int from = Math.max(0, (int) Math.floor((pos - up) / ScrollLayer.BAND)), to = Math.max(from + 1, (int) Math.ceil(Math.min(content, pos + rh + down) / ScrollLayer.BAND));
            if (inner != null) {
                from = Math.max(from, inner.y / ScrollLayer.BAND);
                to = inner.isEmpty() ? from : Math.min(to, (inner.y + inner.height + ScrollLayer.BAND - 1) / ScrollLayer.BAND);
                if (to < from) to = from;
            }
            Graphics2D g = layer.begin(from, Math.max(to, from + 1));
            layer.to = to;
            Images.quality(g);
            float a = from * ScrollLayer.BAND;
            if (inner != null) {
                java.awt.Rectangle q = new java.awt.Rectangle(inner.x, inner.y - (int) a, inner.width, inner.height).intersection(new java.awt.Rectangle(0, 0, layer.w, (to - from) * ScrollLayer.BAND));
                if (to == from) g.setClip(0, 0, 0, 0);
                else if (layer.reload()) { Fast.clear(layer.scratch, q); g.setClip(q); }
            }
            g.translate(margin - rx, margin - ry + pos - a);
            g.scale(scale, scale);
            baseG = ui.g;
            ui.page = null;
            shot = new ScrollLayer.Shot();
            shot.scroller = s;
            shot.x = rx; shot.y = ry; shot.w = rw; shot.h = rh; shot.scale = scale;
            shot.dy = (float) (baseG.getTransform().getTranslateY() - margin);
            shot.alpha = baseG.getComposite() instanceof AlphaComposite ? ((AlphaComposite) baseG.getComposite()).getAlpha() : 1;
            shot.blocked = ui.blocked;
            ui.scrollX = margin - rx;
            ui.scrollY = margin - ry + pos;
            if (ui.covered != null) shot.covered = new java.awt.geom.Rectangle2D.Float(margin + ui.covered.x * scale, margin + ui.covered.y * scale, ui.covered.width * scale, ui.covered.height * scale);
            ui.g = g;
            ui.offset = pos / scale;
            ui.top = y - (pos - a) / scale;
            ui.bottom = ui.top + (to - from) * ScrollLayer.BAND / scale;
            return true;
        }

        @Override public void end() {
            ui.g.dispose();
            topPainting = target(painting.getWidth(), painting.getHeight());
            if (part != null) { Fast.copy(lastTop, topPainting, 0, 0); Fast.clear(topPainting, part); }
            else Fast.clear(Fast.pixels(topPainting), topPainting.getWidth() * topPainting.getHeight());
            Graphics2D g = topPainting.createGraphics();
            Images.quality(g);
            g.setTransform(baseG.getTransform());
            g.setClip(baseG.getClip());
            g.setComposite(baseG.getComposite());
            ui.g = g;
        }
    };
    private int idle;

    boolean paint(int fw, int fh, float dt, List<Input> batch) {
        float shrink = this.shrink = Math.min(1, (float) Math.sqrt(MAX_PIXELS / (double) (fw * (long) fh)));
        int w = Math.round(fw * shrink), h = Math.round(fh * shrink);
        scale = scaleFor(w, h, app.settings.uiScale);
        margin = fw < 1000 || fh < 560 ? 0 : Math.round(Math.min(fw, fh) * 0.03f) * shrink;
        for (Input i : batch) {
            if (i.kind != Kind.WHEEL && i.kind != Kind.TYPE && i.kind != Kind.BACKSPACE && i.kind != Kind.ENTER) { ui.mx = (i.x * shrink - margin) / scale; ui.my = (i.y * shrink - margin) / scale; }
            switch (i.kind) {
                case DOWN: ui.down = true; ui.pressed = true; break;
                case UP: ui.down = false; ui.released = true; break;
                case RIGHT: ui.rightPressed = true; break;
                case WHEEL: ui.wheel += i.x; break;
                case TYPE: ui.typed += i.text; break;
                case BACKSPACE: ui.backspace = true; break;
                case ENTER: ui.enter = true; break;
                default: break;
            }
        }
        ScrollLayer.Shot was = current;
        long now = System.nanoTime();
        if (was != null && now - drawnNanos > 200000000L) was.scroller.step(dt, app.settings.animationSpeed); // nobody is drawing: keep moving anyway
        idle = batch.isEmpty() && !busy ? idle + 1 : 0;
        BufferedImage img = painting = target(w, h);
        topPainting = null;
        shot = null;
        Graphics2D g = img.createGraphics();
        plan(w, h, batch, now);
        if (part != null) { Fast.copy(lastBase, img, 0, 0); Fast.clear(img, part); g.setClip(part); } else Fast.clear(Fast.pixels(img), w * h);
        ui.page = img;
        ui.pagePart = part;
        g.translate(margin, margin);
        g.scale(scale, scale);
        ui.stage = stage;
        ui.begin(g, scale, (w - 2 * margin) / scale, (h - 2 * margin) / scale, dt, app.settings.animationSpeed);
        ui.zoneX = ui.zoneY = margin;
        player.draw(ui);
        ui.g.dispose();
        g.dispose();
        ui.page = null;
        painting = null;
        typing = ui.focus != null;
        boolean moving = ui.end();
        Frame f = new Frame();
        f.base = img;
        f.top = topPainting;
        f.margin = margin;
        f.shrink = shrink;
        restless = ui.restless;
        f.zones = part != null ? zones : ui.zones; // rows that weren't painted didn't report themselves
        f.zones.shot = shot;
        Rectangle2D.Float over = player.covering();
        if (over != null) f.zones.covered = new Rectangle2D.Float(margin + over.x * scale, margin + over.y * scale, over.width * scale, over.height * scale);
        zones = f.zones;
        float ux = margin + ui.mx * scale, uy = margin + ui.my * scale;
        signature = f.zones.signature(ux, uy);
        if (!held && f.zones.signature(pointerX * shrink, pointerY * shrink) != signature) push(new Input(Kind.MOVE, pointerX, pointerY, null)); // the pointer went on while this was painted
        f.back = player.scene();
        if (f.back != null) f.back.scale = 1 / shrink;
        f.baseChanged = same(lastBase, img) ? part != null ? PixelImage.diff(lastBase, img, part.y, part.y + part.height) : PixelImage.diff(lastBase, img) : null;
        f.topChanged = f.top != null && same(lastTop, f.top) ? part != null ? PixelImage.diff(lastTop, f.top, part.y, part.y + part.height) : PixelImage.diff(lastTop, f.top) : null;
        if (shot != null) {
            float pos = shot.scroller.pos * scale;
            layer.finish(Math.min(layer.from, (int) ((pos - 1.6f * shot.h) / ScrollLayer.BAND)), Math.max(layer.to, (int) ((pos + 2.6f * shot.h) / ScrollLayer.BAND)));
        }
        synchronized (lock) {
            if (visible) {
                if (shot != null) { layer.hand(shot); f.scroll = shot; }
                current = shot;
                if (fresh && next != null) { // the previous frame was never shown, so its changes still have to travel
                    f.baseChanged = join(next.baseChanged, f.baseChanged);
                    f.topChanged = next.top == null ? f.topChanged : join(next.topChanged, f.topChanged);
                }
                lastBase = img;
                if (f.top != null) lastTop = f.top;
                next = f;
                fresh = true;
            }
        }
        return moving || owed;
    }

    private static boolean same(BufferedImage a, BufferedImage b) { return a != null && a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight(); }

    private static int[] join(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length) return null;
        int[] r = b.clone();
        for (int k = 0; k < r.length; k += 2) if (a[k + 1] >= a[k]) {
            if (r[k + 1] < r[k]) { r[k] = a[k]; r[k + 1] = a[k + 1]; } else { r[k] = Math.min(r[k], a[k]); r[k + 1] = Math.max(r[k + 1], a[k + 1]); }
        }
        return r;
    }
}
