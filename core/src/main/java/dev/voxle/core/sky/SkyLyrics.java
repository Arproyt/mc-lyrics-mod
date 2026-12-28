package dev.voxle.core.sky;

import dev.voxle.core.Settings;
import dev.voxle.core.Voxle;
import dev.voxle.core.lyrics.Lyrics;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.ui.Canvas;
import dev.voxle.core.ui.PixelImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Sky Lyrics: every word is its own glowing object in the Minecraft world.
 *
 * What is visible is a pure function of the song position, so seeking, pausing and changing speed can never
 * leave the words out of step. Only the place a line was given when it appeared is remembered.
 * Called from the render thread; it does arithmetic only and never waits.
 */
public final class SkyLyrics {
    /** View of the world for this frame. Angles are degrees in Minecraft's convention. */
    public static final class View {
        public double x, y, z;
        public float yaw, pitch;
        /** 0 at night to 1 at noon. */
        public float daylight;
        public boolean night;
        /** Horizontal field of view in degrees, so words are laid out inside what the player can see. */
        public float horizontalFov = 100;
    }

    /** Height of a word's text box in degrees at size 1. */
    private static final float WORD_DEGREES = 5.2f;
    private static final float ROW_STEP = 1.55f;
    /** Words stay at least this far above the horizon, clear of the crosshair in normal play. */
    private static final float MIN_ELEVATION = 7f;

    private static final Lyrics SAMPLE = sample();

    private static final class Word {
        /** What is sung, and the same with every letter added while it is held. */
        String text, full;
        double start;
        Expression say = Expression.PLAIN;
        /** Offsets from the group's centre in degrees, a depth factor, roll in degrees and a size factor. */
        float az, el, depth = 1, roll, size = 1, phase, along;
        /** How far the word is turned away from the player, in degrees. */
        float turn;
        /** Where it was last drawn, relative to the camera. */
        double px, py, pz;
        float shown;
    }

    private static final class Group {
        final List<Word> words = new ArrayList<Word>();
        double end;
        float heading, side, turn;
        double x, y, z;
        /** Seconds since it appeared, in real time; drives orbiting. */
        float age;
    }

    private final Voxle app;
    private final WordImages images = new WordImages();
    private final Map<Integer, Group> groups = new HashMap<Integer, Group>();
    private Lyrics shown;
    private int layoutKey;
    private long lastNanos;
    private float followYaw, followPitch;
    private boolean started;
    private volatile boolean editing;
    private float visible;
    private double sampleClock;
    private final float[] corners = new float[12];

    public SkyLyrics(Voxle app) { this.app = app; }

    /** While editing, sample words are shown even without a song so their position can be adjusted. */
    public void setEditing(boolean on) { editing = on; sampleClock = 0; }
    public boolean editing() { return editing; }

    private static final String DEMO_TEXT = "[00:00.00]<00:00.00>hold <00:00.35>on <00:00.70>to <00:01.00>my <00:01.35>love<00:03.10>\n[00:03.30]<00:03.30>set <00:03.65>the <00:03.90>night <00:04.35>on <00:04.65>fire<00:06.40>\n[00:06.70]<00:06.70>high <00:07.50>above <00:08.10>the <00:08.35>rain<00:10.00>\n[00:10.10]";
    private static final Lyrics DEMO = dev.voxle.core.lyrics.LrcParser.parse(DEMO_TEXT);
    private boolean demo;
    /** Always shows sample lines with the current settings; for the preview in the settings. */
    public void setDemo() { demo = true; }

    private static Lyrics sample() {
        return dev.voxle.core.lyrics.LrcParser.parse("[00:00.00]drag to move these words around your sky\n[00:06.00]scroll to change how large they are\n[00:12.00]");
    }

    /** Nudges the words; used by the positioning screen. */
    public void move(float sideDegrees, float heightDegrees) {
        Settings s = app.settings;
        s.skySide = clamp(s.skySide + sideDegrees, -60, 60);
        s.skyHeight = clamp(s.skyHeight + heightDegrees, 12, 65);
        s.changed();
    }

    public void resize(float factor) {
        app.settings.skySize = clamp(app.settings.skySize * factor, 0.5f, 2);
        app.settings.changed();
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
    private static float wrap(float d) { d %= 360; return d > 180 ? d - 360 : d < -180 ? d + 360 : d; }
    private static float noise(long step, float seed) { long n = step * 374761393L + Float.floatToIntBits(seed) * 668265263L; n = (n ^ n >>> 13) * 1274126177L; return (n >>> 16 & 0xffff) / 65536f; }
    private static float smooth(double t) { float x = clamp((float) t, 0, 1); return x * x * (3 - 2 * x); }

    private boolean allowedNow(View v) {
        if (editing || demo) return true;
        if (app.mode() != DisplayMode.SKY || !app.lyricsVisible()) return false;
        Settings.SkyTime t = app.settings.skyTime;
        return t == Settings.SkyTime.ALWAYS || (t == Settings.SkyTime.NIGHT) == v.night;
    }

    /** Draws the current words around the camera. Returns the number drawn. */
    public int draw(Canvas canvas, View v) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        return draw(canvas, v, dt);
    }

    int draw(Canvas canvas, View v, float dt) {
        Settings s = app.settings;
        // Hiding is instant when the player asks for it; only the day/night switch fades.
        if (!editing && !demo && (app.mode() != DisplayMode.SKY || !app.lyricsVisible())) { groups.clear(); visible = 0; started = false; return 0; }
        float goal = allowedNow(v) ? 1 : 0;
        visible += clamp(goal - visible, -dt / 1.5f, dt / 1.5f);
        if (dt == 0) visible = goal;
        if (visible <= 0 && goal == 0) { groups.clear(); return 0; }

        LyricsService.Result res = app.lyrics.current();
        Lyrics lyrics = res.state == LyricsService.State.READY && res.lyrics.synced ? res.lyrics : Lyrics.NONE;
        double ms = app.lyricMs();
        if (demo) {
            sampleClock = (sampleClock + dt * 1000) % 10600;
            lyrics = DEMO;
            ms = sampleClock;
        } else if (editing) {
            sampleClock = (sampleClock + dt * 1000) % 12000;
            lyrics = SAMPLE;
            ms = sampleClock;
        }
        realTimes = lyrics != Lyrics.NONE && !lyrics.estimated && lyrics.hasWords();
        voice = demo || editing ? null : res.voice;
        int key = java.util.Arrays.hashCode(new Object[] {s.skyHold, s.skyMelody, s.skyMeaning, voice, s.skySize, s.skySpacing, s.skyScatter, s.skyRotation, s.skyMaxWords, s.skyLayout, s.skyFont, s.skyMoveSpeed > 0, Math.round(v.horizontalFov / 8)});
        if (lyrics != shown) { groups.clear(); shown = lyrics; prepared = -1; }
        else if (key != layoutKey) for (Map.Entry<Integer, Group> e : groups.entrySet()) layout(e.getValue(), lyrics.lines.get(e.getKey()), e.getKey(), v);
        layoutKey = key;
        if (lyrics.isEmpty()) return 0;

        if (!started) { followYaw = v.yaw; followPitch = v.pitch; started = true; }
        float lag = 1 - (float) Math.exp(-dt * 5.5f / s.skySmoothness);
        followYaw += wrap(v.yaw - followYaw) * lag;
        followPitch += (v.pitch - followPitch) * lag;
        float hit = s.skyBeat <= 0 ? 0 : demo || app.provider() != app.local ? (float) Math.pow(0.5 + 0.5 * Math.sin(lastNanos / 1e9 % 1000 * 12.2), 6) * 0.7f : app.state().playing ? Math.min(1, app.local.level() * 1.6f) : 0;
        beat += (hit - beat) * (1 - (float) Math.exp(-dt * (hit > beat ? 26 : 7)));

        // Words begin to appear a moment early, so each is there when it is sung rather than after it.
        double fadeIn = 250 * s.skySmoothness, early = fadeIn * 0.62, fadeOut = 700 * s.skySmoothness, lead = s.skyPreview ? 1600 : early;
        int cur = lyrics.indexAt(ms);
        for (Iterator<Map.Entry<Integer, Group>> i = groups.entrySet().iterator(); i.hasNext();) {
            Map.Entry<Integer, Group> e = i.next();
            Lyrics.Line l = lyrics.lines.get(e.getKey());
            if (ms < l.startMs - lead - 50 || ms > l.endMs + fadeOut) i.remove();
        }
        for (int i = Math.max(0, cur - 2); i <= Math.min(lyrics.lines.size() - 1, cur + 1); i++) {
            Lyrics.Line l = lyrics.lines.get(i);
            if (groups.containsKey(i) || ms < l.startMs - lead || ms > l.endMs + fadeOut) continue;
            Group n = new Group();
            // Neighbouring lines lean to alternating sides, so a fading line and a new one don't pile up.
            n.side = (i % 2 == 0 ? -1 : 1) * 6f * s.skyScatter;
            n.heading = v.yaw;
            n.x = v.x; n.y = v.y; n.z = v.z;
            layout(n, l, i, v);
            groups.put(i, n);
        }
        // Prepare the next lines' textures ahead of time.
        if (prepared != cur * 31 + layoutKey) {
            prepared = cur * 31 + layoutKey;
            for (int i = cur + 1; i <= Math.min(lyrics.lines.size() - 1, cur + 2); i++) for (SkyWords.Piece p : SkyWords.split(lyrics.lines.get(i), s.skyMaxWords, 0)) perform(new Word(), p);
        }

        // The word limit counts everything on screen; the oldest words give way first.
        int current = 0;
        Group g = groups.get(cur);
        if (g != null) for (Word w : g.words) if (ms >= w.start) current++;
        int spare = s.skyMaxWords - current;

        int drawn = 0;
        for (int i = Math.max(0, cur - 2); i <= cur + 1; i++) {
            Group q = groups.get(i);
            if (q == null) continue;
            q.age += dt;
            if (s.skyLayout == Settings.SkyLayout.CAROUSEL) q.turn = carousel(q, ms);
            // Start leaving slightly early so the sky is mostly clear when the next line arrives.
            double leaveAt = q.end - Math.min(260, (q.end - lyrics.lines.get(i).startMs) * 0.12);
            for (int k = 0; k < q.words.size(); k++) {
                Word w = q.words.get(k);
                double in = (ms - w.start + early) / fadeIn;
                float alpha = smooth(in);
                boolean caption = s.skyLayout == Settings.SkyLayout.CAPTION;
                w.shown = 0;
                if (s.skyLayout == Settings.SkyLayout.SPOTLIGHT && k + 1 < q.words.size()) alpha *= 1 - smooth((ms - q.words.get(k + 1).start + 60) / 170); // one word at a time
                if (caption || s.skyLayout == Settings.SkyLayout.CAROUSEL) alpha = Math.max(alpha, 0.34f * smooth((ms - lyrics.lines.get(i).startMs + 60) / 260)); // the whole line is visible; sung words light up
                if (ms < w.start - early && s.skyPreview) alpha = 0.16f * smooth((ms - (lyrics.lines.get(i).startMs - lead)) / 700);
                else if (s.skyPreview) alpha = Math.max(alpha, 0.16f);
                double leaving = (ms - leaveAt) / fadeOut;
                if (i < cur && q.words.size() - k > Math.max(0, spare)) leaving = Math.max(leaving, (ms - leaveAt) / (fadeOut * 0.45));
                alpha *= 1 - smooth(leaving);
                if (alpha <= 0.004f) continue;
                float fresh = ms < w.start ? 0 : (float) Math.exp(-(ms - w.start) / 520);
                if (word(canvas, v, s, q, w, alpha * visible * s.skyOpacity, smooth(in), smooth(leaving), fresh, ms)) { drawn++; w.shown = alpha * visible * s.skyOpacity; }
            }
            if (s.skyLayout == Settings.SkyLayout.STARS) threads(canvas, s, q, (float) (ms / 1000));
        }
        return drawn;
    }

    private boolean realTimes;
    private int prepared;
    private dev.voxle.core.audio.Voice voice;

    private void perform(Word w, SkyWords.Piece p) {
        w.text = p.text;
        w.start = p.startMs;
        w.say = Expression.of(p.text, p.startMs, p.endMs, realTimes && p.timed, voice, app.settings);
        w.full = w.say.held(p.text, w.say.extra);
        for (int i = 0; i <= w.say.extra; i++) images.get(w.say.held(p.text, i), app.settings.skyFont); // drawn before they are needed
    }

    /** Places a line's words in loose rows that still read left to right, top to bottom. */
    private void layout(Group g, Lyrics.Line line, int index, View v) {
        Settings.SkyLayout l = app.settings.skyLayout;
        if (l == Settings.SkyLayout.WORLD) { scatter(g, line, index, v); return; }
        if (l.ordinal() > Settings.SkyLayout.CAPTION.ordinal()) { arrange(g, line, index, v, l); return; }
        float fit = 1;
        // Long lines shrink a little rather than filling the view from top to bottom.
        for (int tries = 0; place(g, line, index, v, fit) > 2 && tries < 3; tries++) fit *= 0.86f;
    }

    /** Stands words around the player at different distances, each turned its own way, without overlaps. */
    private void scatter(Group g, Lyrics.Line line, int index, View v) {
        Settings s = app.settings;
        g.words.clear();
        g.end = line.endMs;
        double cascade = Math.min(95, (line.endMs - line.startMs) * 0.3 / Math.max(1, line.text.split(" ").length));
        List<SkyWords.Piece> pieces = SkyWords.split(line, s.skyMaxWords, cascade);
        Random r = new Random(index * 7919L + line.text.hashCode());
        float unit = WORD_DEGREES * s.skySize, half = clamp(v.horizontalFov * 0.5f, 30, 60) * (0.75f + 0.25f * s.skySpacing);
        List<float[]> taken = new ArrayList<float[]>();
        for (int i = 0; i < pieces.size(); i++) {
            Word w = new Word();
            perform(w, pieces.get(i));
            w.along = pieces.size() < 2 ? 0.5f : i / (float) (pieces.size() - 1);
            w.phase = r.nextFloat() * 6.283f;
            w.roll = (r.nextFloat() - 0.5f) * 26 * s.skyRotation;
            w.turn = (r.nextFloat() - 0.5f) * 90 * s.skyRotation;
            float bestGap = -1e9f;
            for (int tries = 0; tries < 24; tries++) {
                float depth = 0.34f + 0.76f * (float) Math.pow(r.nextFloat(), 0.8) * (0.4f + 0.6f * s.skyScatter) + 0.3f * (1 - s.skyScatter);
                // Phrases run left to right in groups of four, so nearby words still read in order.
                float az = ((i % 4 + 0.5f) / Math.min(4, pieces.size()) - 0.5f) * 1.6f * half + (r.nextFloat() - 0.5f) * half * 0.8f * s.skyScatter;
                float el = 2 + r.nextFloat() * 24 * (0.5f + 0.5f * s.skyScatter);
                float hw = WordImages.measure(w.full, s.skyFont) / WordImages.FONT_PX * unit / depth / 2 * 0.8f, hh = unit / depth / 2;
                if (hw > half * 0.8f) { depth *= hw / (half * 0.8f); hh *= half * 0.8f / hw; hw = half * 0.8f; }
                el = Math.max(el, hh * 0.7f);
                float gap = 1e9f;
                for (float[] o : taken) gap = Math.min(gap, Math.max(Math.abs(az - o[0]) - hw - o[2], Math.abs(el - o[1]) - hh - o[3]));
                if (gap > bestGap) {
                    bestGap = gap;
                    w.az = az; w.el = el; w.depth = depth;
                    if (gap > 1.5f) break;
                }
            }
            float hw = WordImages.measure(w.full, s.skyFont) / WordImages.FONT_PX * unit / w.depth / 2 * 0.8f;
            taken.add(new float[] {w.az, w.el, hw, unit / w.depth / 2});
            w.el += s.skyHeight - 27; // the height setting shifts the whole scene
            g.words.add(w);
        }
    }

    /** Fresh words for a line, with their widths in degrees at size 1. */
    private float[] words(Group g, Lyrics.Line line, int index, Random r) {
        Settings s = app.settings;
        g.words.clear();
        g.end = line.endMs;
        double cascade = Math.min(95, (line.endMs - line.startMs) * 0.3 / Math.max(1, line.text.split(" ").length));
        // Shapes that hand the stage from word to word need the words spread over the line's time.
        if (s.skyLayout == Settings.SkyLayout.SPOTLIGHT || s.skyLayout == Settings.SkyLayout.RUSH || s.skyLayout == Settings.SkyLayout.CAROUSEL) cascade = (line.endMs - line.startMs) * 0.8 / Math.max(1, line.text.split("\\s+").length);
        List<SkyWords.Piece> pieces = SkyWords.split(line, s.skyMaxWords, cascade);
        float[] wide = new float[pieces.size()];
        for (int i = 0; i < pieces.size(); i++) {
            Word w = new Word();
            perform(w, pieces.get(i));
            w.along = pieces.size() < 2 ? 0.5f : i / (float) (pieces.size() - 1);
            w.phase = r.nextFloat() * 6.283f;
            wide[i] = WordImages.measure(w.full, s.skyFont) / WordImages.FONT_PX * WORD_DEGREES * s.skySize;
            g.words.add(w);
        }
        return wide;
    }

    /** Places a line's words along a figure: an arch, a spiral, steps and so on. */
    private void arrange(Group g, Lyrics.Line line, int index, View v, Settings.SkyLayout kind) {
        Settings s = app.settings;
        Random r = new Random(index * 7919L + line.text.hashCode());
        float[] wide = words(g, line, index, r);
        int n = wide.length;
        if (n == 0) return;
        float unit = WORD_DEGREES * s.skySize, gap = unit * 0.72f * s.skySpacing, half = clamp(v.horizontalFov * 0.42f, 24, 52), total = -gap;
        for (float w : wide) total += w + gap;
        List<Word> ws = g.words;
        switch (kind) {
            case ARCH: case WAVE: {
                float span = kind == Settings.SkyLayout.ARCH ? half * 2.3f : half * 2, k = Math.min(kind == Settings.SkyLayout.ARCH ? 1.35f : 1.2f, span / total), at = -total * k / 2;
                for (int i = 0; i < n; i++) {
                    Word w = ws.get(i);
                    float mid = at + wide[i] * k / 2;
                    at += (wide[i] + gap) * k;
                    w.size = k;
                    if (kind == Settings.SkyLayout.ARCH) { // along a circle, each word leaning with it
                        double rad = Math.max(half * 0.72, total * k / 2.5), a = mid / rad;
                        w.az = (float) (Math.sin(a) * rad);
                        w.el = (float) ((Math.cos(a) - 0.72) * rad) * 0.9f;
                        w.roll = (float) -Math.toDegrees(a) * 0.9f;
                    } else {
                        w.az = mid;
                        w.el = (float) Math.sin(mid / half * 3.4) * unit * 1.25f;
                        w.roll = (float) Math.toDegrees(Math.atan(Math.cos(mid / half * 3.4) * unit * 1.25 * 3.4 / half)) * 0.8f;
                    }
                }
                break;
            }
            case SPIRAL: {
                double a = 0.3, rad = unit * 0.2;
                for (int i = 0; i < n; i++) { // winds outwards, growing as it goes
                    Word w = ws.get(i);
                    w.size = 0.72f + 0.6f * i / Math.max(1, n - 1);
                    if (i > 0) { double step = (wide[i - 1] * ws.get(i - 1).size + wide[i] * w.size) / 2 + gap; a += Math.min(1.5, step / Math.max(unit * 1.5, rad)); rad = unit * (0.5 + 0.62 * a) * (0.7 + 0.3 * s.skySpacing); }
                    w.az = (float) (Math.sin(a) * rad * 1.5);
                    w.el = (float) (Math.cos(a) * rad * 0.8);
                    w.roll = (float) (Math.sin(a) * -9);
                    w.depth = 1.15f - 0.35f * i / Math.max(1, n - 1);
                }
                break;
            }
            case CAROUSEL: {
                float at = 0;
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = 1.45f; w.az = at + wide[i] * w.size / 2; at += wide[i] * w.size + gap * 2.4f; w.depth = 0.85f; w.el = 0; }
                break;
            }
            case POSTER: { // rows of equal width, like type set on a wall
                int rows = Math.max(1, Math.min(4, Math.round((float) Math.sqrt(total / unit / 2.4f)))), i = 0;
                float box = half * 1.05f, high = 0;
                List<int[]> cut = new ArrayList<int[]>();
                for (int k = 0; k < rows && i < n; k++) { float want = total / rows, have = 0; int from = i; while (i < n && (i == from || have + wide[i] / 2 < want) && n - i > rows - k - 1) { have += wide[i] + gap; i++; } if (k == rows - 1) i = n; cut.add(new int[] {from, i}); }
                float[] zs = new float[cut.size()];
                for (int k = 0; k < zs.length; k++) { float have = -gap * 0.75f; for (int j = cut.get(k)[0]; j < cut.get(k)[1]; j++) have += wide[j] + gap * 0.75f; zs[k] = Math.min(2.6f, box / have); high += zs[k] * unit * 1.24f; }
                float shrink = Math.min(1, 34 / high), y = high * shrink / 2;
                for (int k = 0; k < zs.length; k++) {
                    float z = zs[k] * shrink, at = -box * shrink / 2;
                    if (zs[k] >= 2.6f) { float have = -gap * 0.75f; for (int j = cut.get(k)[0]; j < cut.get(k)[1]; j++) have += wide[j] + gap * 0.75f; at = -have * z / 2; }
                    y -= z * unit * 0.62f;
                    for (int j = cut.get(k)[0]; j < cut.get(k)[1]; j++) { Word w = ws.get(j); w.size = z; w.az = at + wide[j] * z / 2; at += (wide[j] + gap * 0.75f) * z; w.el = y; }
                    y -= z * unit * 0.62f;
                }
                break;
            }
            case RUSH: // each comes from far away and flies past, left and right in turn
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = 1.15f; w.az = (i % 2 == 0 ? -1 : 1) * (half * 0.16f + half * 0.3f * r.nextFloat()); w.el = (r.nextFloat() - 0.3f) * 11; }
                break;
            case SPOTLIGHT:
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = Math.min(2.9f, half * 1.5f / wide[i]); w.az = 0; w.el = 0; }
                break;
            case CREDITS: {
                float width = half * 1.15f, at = 0;
                int row = 0;
                List<Float> ends = new ArrayList<Float>();
                int[] rowOf = new int[n];
                for (int i = 0; i < n; i++) { if (at > 0 && at + wide[i] > width) { ends.add(at - gap); at = 0; row++; } rowOf[i] = row; ws.get(i).az = at + wide[i] / 2; at += wide[i] + gap; }
                ends.add(at - gap);
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.az -= ends.get(rowOf[i]) / 2; w.el = -rowOf[i] * unit * 1.35f; w.depth = 1; }
                break;
            }
            case STAIRS: {
                float k = Math.min(1.15f, half * 1.7f / total), at = -total * k / 2, dir = index % 2 == 0 ? 1 : -1;
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = k; w.az = at + wide[i] * k / 2; at += (wide[i] + gap) * k; w.el = dir * (i - (n - 1) / 2f) * Math.min(unit * 1.1f, 20f / n); w.depth = 1.1f - 0.25f * i / Math.max(1, n); }
                break;
            }
            case STARS: { // a constellation: words are the stars, thin lines join them in order
                float at = 0, k = Math.min(0.9f, half * 2.1f / total);
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = Math.max(0.55f, k); w.az = -half + (i + 0.5f) * 2 * half / n + (r.nextFloat() - 0.5f) * half / n; w.el = (i % 2 == 0 ? 1 : -1) * (3.5f + r.nextFloat() * 6); w.depth = 1; }
                break;
            }
            case HORIZON: { // giant and far off, standing on the hills
                float k = Math.min(2.8f, half * 1.75f / total), at = -total * k / 2;
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = k; w.az = at + wide[i] * k / 2; at += (wide[i] + gap) * k; w.el = 2.5f + unit * k * 0.55f; w.depth = 1.7f; }
                break;
            }
            case MELODY: { // like notes on a sheet: higher when sung higher
                float k = Math.min(1.1f, half * 2.1f / total), at = -total * k / 2, last = 0;
                boolean heard = false;
                for (Word w : ws) heard |= w.say.height != 0;
                for (int i = 0; i < n; i++) {
                    Word w = ws.get(i);
                    w.size = k;
                    w.az = at + wide[i] * k / 2;
                    at += (wide[i] + gap) * k;
                    float to = heard ? w.say.height == 0 ? last * 0.6f : w.say.height : (float) Math.sin(i * 1.9 + index * 1.3) * 0.7f;
                    w.el = to * 8.5f;
                    w.roll = (to - last) * 5;
                    last = to;
                }
                break;
            }
            case TOWER: { // stacked like blocks, the first word at the bottom
                float rows = Math.min(n, 9), step = Math.min(unit * 1.12f, 34 / rows), y = -step * (n - 1) / 2;
                for (int i = 0; i < n; i++) { Word w = ws.get(i); w.size = Math.min(step / unit * 1.12f, half * 1.3f / wide[i]); w.az = (r.nextFloat() - 0.5f) * unit * 1.1f; w.el = y + i * step * (n > 9 ? 9f / n : 1); w.roll = (r.nextFloat() - 0.5f) * 5; }
                break;
            }
            case RUNWAY: { // out of the distance and up to the player, larger with every word
                float sum = -gap;
                for (int i = 0; i < n; i++) { ws.get(i).size = 0.5f + 1.5f * (n < 2 ? 0.5f : i / (n - 1f)); sum += (wide[i] + gap) * ws.get(i).size; }
                float k = Math.min(1.25f, half * 2 / sum), at = -sum * k / 2;
                for (int i = 0; i < n; i++) {
                    Word w = ws.get(i);
                    float near0 = n < 2 ? 0.5f : i / (n - 1f);
                    w.size *= k;
                    w.az = at + wide[i] * w.size / 2;
                    at += (wide[i] + gap) * w.size;
                    w.el = -4 + near0 * 8;
                    w.depth = 1.7f - near0;
                    w.turn = -14;
                }
                break;
            }
            default: { // SIDES: two columns that leave the middle of the view free
                int left = (n + 1) / 2;
                for (int i = 0; i < n; i++) {
                    boolean l = i < left;
                    int row = l ? i : i - left, rows = l ? left : n - left;
                    float step = Math.min(unit * 1.5f, 30f / rows), k = Math.min(1.1f, half * 0.62f / wide[i]);
                    Word w = ws.get(i);
                    w.size = k;
                    w.az = (l ? -1 : 1) * (half * 0.92f - wide[i] * k * 0.12f);
                    w.el = ((rows - 1) / 2f - row) * step;
                    w.turn = l ? 24 : -24;
                }
            }
        }
        if (kind != Settings.SkyLayout.POSTER && kind != Settings.SkyLayout.SPOTLIGHT) for (Word w : ws) w.roll += (r.nextFloat() - 0.5f) * 10 * s.skyRotation;
    }

    private float beat;

    /** Turns the ring of words so the one being sung is always in front. */
    private static float carousel(Group g, double ms) {
        float at = g.words.isEmpty() ? 0 : g.words.get(0).az;
        for (int i = 1; i < g.words.size(); i++) { Word w = g.words.get(i); at += (w.az - g.words.get(i - 1).az) * smooth((ms - w.start + 130) / 380); }
        return at;
    }

    private static final PixelImage DOT = line();
    private static PixelImage line() {
        java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(8, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
        for (int y = 0; y < 16; y++) { int a = (int) (255 * Math.exp(-Math.pow((y - 7.5) / 2.6, 2))); for (int x = 0; x < 8; x++) i.setRGB(x, y, a << 24 | 0xffffff); }
        return new PixelImage(i);
    }

    /** Thin lines between neighbouring words that are both visible. */
    private void threads(Canvas canvas, Settings s, Group g, float t) {
        for (int i = 1; i < g.words.size(); i++) {
            Word a = g.words.get(i - 1), b = g.words.get(i);
            float al = Math.min(a.shown, b.shown) * 0.7f;
            if (al <= 0.02f) continue;
            double dx = b.px - a.px, dy = b.py - a.py, dz = b.pz - a.pz, len = Math.sqrt(dx * dx + dy * dy + dz * dz), cut = 0.16;
            if (len < 0.1) continue;
            double mx = (a.px + b.px) / 2, my = (a.py + b.py) / 2, mz = (a.pz + b.pz) / 2, ml = Math.sqrt(mx * mx + my * my + mz * mz);
            double ux = (dy * mz - dz * my) / len / ml, uy = (dz * mx - dx * mz) / len / ml, uz = (dx * my - dy * mx) / len / ml; // across the line, facing the camera
            quad(canvas, DOT, mx, my, mz, dx / len, dy / len, dz / len, -ux, -uy, -uz, (float) (len * (1 - 2 * cut)), (float) (ml * 0.012), tint(color(s, a.along, t), al, 0.3f), tint(color(s, b.along, t), al, 0.3f));
        }
    }

    private int place(Group g, Lyrics.Line line, int index, View v, float fit) {
        Settings s = app.settings;
        g.words.clear();
        g.end = line.endMs;
        double cascade = Math.min(95, (line.endMs - line.startMs) * 0.3 / Math.max(1, line.text.split(" ").length));
        List<SkyWords.Piece> pieces = SkyWords.split(line, s.skyMaxWords, cascade);
        boolean caption = s.skyLayout == Settings.SkyLayout.CAPTION;
        float unit = WORD_DEGREES * s.skySize * fit * (caption ? 0.62f : 1), loose = caption ? 0 : s.skyScatter;
        float usable = clamp(v.horizontalFov * (caption ? 0.42f : 0.8f), caption ? 26 : 40, 104);
        Random r = new Random(index * 7919L + line.text.hashCode());
        List<List<Word>> rows = new ArrayList<List<Word>>();
        List<Word> row = new ArrayList<Word>();
        List<Float> widths = new ArrayList<Float>();
        float at = 0;
        float gap = unit * (caption ? 0.5f : 0.7f + 1.5f * loose) * s.skySpacing;
        for (int i = 0; i < pieces.size(); i++) {
            SkyWords.Piece p = pieces.get(i);
            Word w = new Word();
            perform(w, p);
            w.along = pieces.size() < 2 ? 0.5f : i / (float) (pieces.size() - 1);
            w.phase = r.nextFloat() * 6.283f;
            w.size = 1 + (r.nextFloat() - 0.4f) * 0.5f * loose;
            w.roll = caption ? 0 : (r.nextFloat() - 0.5f) * 30 * s.skyRotation;
            w.depth = 1 + (r.nextFloat() - 0.5f) * 0.44f * loose;
            float wide = WordImages.measure(w.full, s.skyFont) / WordImages.FONT_PX * unit * w.size;
            if (wide > usable) { w.size *= usable / wide; wide = usable; }
            w.size *= fit * (caption ? 0.62f : 1);
            if (at > 0 && at + wide > usable) {
                rows.add(row); widths.add(at - gap);
                row = new ArrayList<Word>();
                at = 0;
            }
            w.az = at + wide / 2;
            at += wide + gap;
            row.add(w);
            g.words.add(w);
        }
        rows.add(row);
        widths.add(at - gap);
        float step = unit * ROW_STEP * (0.7f + 0.3f * s.skySpacing) * (1 + 0.5f * loose) * (caption ? 0.9f : 1);
        for (int k = 0; k < rows.size(); k++) {
            float slack = Math.max(0, usable - widths.get(k));
            float shift = -widths.get(k) / 2 + (r.nextFloat() - 0.5f) * slack * loose;
            for (Word w : rows.get(k)) {
                w.az += shift;
                w.el = ((rows.size() - 1) / 2f - k) * step + (r.nextFloat() - 0.5f) * unit * 1.5f * loose;
            }
        }
        return rows.size();
    }

    private boolean word(Canvas canvas, View v, Settings s, Group g, Word w, float alpha, float in, float out, float fresh, double ms) {
        Expression say = w.say;
        // While a note is held the word grows letter by letter: each picture is widened until the next one fits it exactly.
        float hold = say.extra == 0 ? 0 : clamp((float) ((ms - w.start - 260) / Math.max(1, say.length - 420)), 0, 1) * say.extra;
        WordImages.Word img = images.get(say.held(w.text, (int) hold), s.skyFont);
        if (img == null) { img = images.get(w.text, s.skyFont); hold = 0; }
        if (img == null) return false;
        float t = (float) (ms / 1000) * s.skyMoveSpeed;
        Settings.SkyLayout kind = s.skyLayout;
        boolean standing = kind == Settings.SkyLayout.WORLD || kind == Settings.SkyLayout.HORIZON, caption = s.skyLayout == Settings.SkyLayout.CAPTION;
        boolean centred = kind.ordinal() > Settings.SkyLayout.CAPTION.ordinal() && kind != Settings.SkyLayout.STARS;
        float az = w.az - g.turn + (caption || centred ? 0 : g.side) + s.skySide, el = w.el + (standing ? 0 : kind == Settings.SkyLayout.SIDES ? s.skyHeight * 0.55f : caption ? 9 + (s.skyHeight - 27) * 0.6f : s.skyHeight);
        double ox = 0, oy = 0, oz = 0;
        float heading, sway = 1;
        switch (caption ? Settings.SkyMotion.FOLLOW : s.skyMotion) {
            case FIXED: // stays where it appeared, in block coordinates
                heading = g.heading;
                ox = g.x - v.x; oy = g.y - v.y; oz = g.z - v.z;
                sway = 0.5f;
                break;
            case FOLLOW:
                heading = followYaw;
                el -= followPitch * (caption ? 1 : 0.5f);
                if (caption) sway = 0.12f;
                break;
            case WIND: // all of it is carried sideways, out of the wind
                heading = g.heading + g.age * 3.4f * s.skyMoveSpeed - 5;
                el += (float) Math.sin(g.age * 1.3f + w.along * 5) * 1.3f;
                break;
            case LANTERN: // let go like paper lanterns
                heading = g.heading + (float) Math.sin(g.age * 0.5f + w.phase) * 2.5f;
                el += (float) Math.pow(g.age, 1.2) * 1.9f * s.skyMoveSpeed * (0.7f + 0.3f * (float) Math.sin(w.phase * 3));
                break;
            default:
                // Each line starts centred just before the player's heading and drifts across it.
                heading = g.heading + (g.age * 7 - 9) * s.skyMoveSpeed;
                el += (float) Math.sin(g.age * 0.7f * s.skyMoveSpeed + w.phase) * 1.6f;
        }
        float amount = s.skyIdleAmount * (caption ? 0.3f : 1), grow = 1, spinning = 0, lean = 0, wideK = 1, tallK = 1;
        double sec = lastNanos / 1e9 % 10000 * Math.max(0.2f, s.skyMoveSpeed);
        boolean floats = s.skyIdle == Settings.SkyIdle.FLOAT;
        if (floats) az += (float) Math.sin(t * 0.55f + w.phase) * 0.7f * sway * amount;
        switch (s.skyIdle) {
            case PULSE: grow += 0.09f * amount * (float) Math.pow(0.5 + 0.5 * Math.sin(sec * 5.2 - w.along * 1.2), 3); break;
            case RIPPLE: el += (float) Math.sin(sec * 2.6 - w.along * 6.5) * 1.5f * amount; break;
            case SWAY: lean = (float) Math.sin(sec * 1.5 + w.phase * 0.3) * 7 * amount; az += (float) Math.sin(sec * 1.5 + w.phase * 0.3) * 0.8f * amount; break;
            case JITTER: { long step = (long) (sec * 14); az += (noise(step, w.phase) - 0.5f) * 0.7f * amount; el += (noise(step + 71, w.phase) - 0.5f) * 0.7f * amount; lean = (noise(step + 13, w.phase) - 0.5f) * 5 * amount; break; }
            case BREATHE: grow += 0.055f * amount * (float) Math.sin(sec * 1.2 + w.phase); break;
            case JELLY: { float q = (float) Math.sin(sec * 3.4 - w.along * 4) * 0.07f * amount; wideK *= 1 + q; tallK *= 1 - q; el += q * 6; break; }
            case TURN: spinning = (float) Math.sin(sec * 0.8 + w.phase) * 34 * amount; break;
            default: break;
        }
        grow += beat * s.skyBeat * 0.3f;
        float act = caption ? s.skyExpress * 0.35f : s.skyExpress, sung = clamp((float) ((ms - w.start) / 240), 0, 1), since = (float) Math.max(0, (ms - w.start) / 1000);
        if (act > 0) {
            if (kind != Settings.SkyLayout.MELODY) el += say.height * 3.4f * act * smooth(sung);              // high notes sit higher
            tallK *= 1 + Math.max(0, say.height) * 0.16f * act;        // and are drawn slimmer; low ones wider
            wideK *= 1 + Math.max(0, -say.height) * 0.14f * act;
            grow *= 1 + say.force * 0.2f * act;                        // loud is large, soft is small
            if (say.extra > 0 && hold > 0 && ms < w.start + say.length) { float shake = (float) Math.sin(sec * 34); el += shake * 0.22f * act; grow *= 1 + 0.02f * shake * act; } // a singer's vibrato
            switch (say.mood) {
                case UP: el += Math.min(6, since * 3.2f) * act; break;
                case DOWN: el -= Math.min(5, since * since * 5) * act; lean += Math.min(9, since * 14) * act; break;
                case SPIN: spinning += (float) (360 * smooth(since / 1.1)) * Math.min(1, act); break;
                case SHAKE: { long step = (long) (since * 24); float q = (float) Math.exp(-since * 1.3) * act; az += (noise(step, w.phase) - 0.5f) * 1.5f * q; el += (noise(step + 31, w.phase) - 0.5f) * 1.5f * q; lean += (noise(step + 7, w.phase) - 0.5f) * 12 * q; break; }
                case BREAK: lean += (since > 0.25f ? 11 * (float) Math.sin(Math.min(1, (since - 0.25f) * 5) * 1.57) : 0) * act; tallK *= 1 - 0.1f * act; break;
                case FADE: alpha *= 1 - 0.6f * Math.min(1, act) * smooth((since - 0.35) / 1.1); az += since * 1.4f * act; break;
                case GROW: grow *= 1 + 0.34f * act * smooth(since / 0.7); break;
                case SMALL: grow *= 1 - 0.3f * act * smooth(since / 0.4); break;
                case LOVE: grow *= 1 + 0.09f * act * (float) Math.pow(Math.abs(Math.sin(since * 5.2)), 6); break;
                case FIRE: el += (float) Math.sin(sec * 17 + w.phase) * 0.16f * act; break;
                case MUSIC: el += (float) Math.abs(Math.sin(since * 6.6)) * 0.9f * act; break;
                default: break;
            }
        }
        double bend = 0;
        if (caption) { // a straight line on screen is a great circle, not a line of equal height
            double side = Math.toRadians(w.az), up = Math.toRadians(el);
            bend = Math.toDegrees(Math.atan(Math.tan(up) * Math.sin(side) * Math.cos(up)));
            el = (float) Math.toDegrees(Math.atan(Math.tan(up) * Math.cos(side)));
        }
        if (floats) el += (float) Math.sin(t * 0.8f + w.phase * 1.7f) * 0.55f * sway * amount;
        float away = 1, late = 1 - in;
        if (!caption) switch (s.skyEnter) {
            case POP: grow *= 0.72f + 0.28f * in + 0.07f * fresh * in; el -= late * 2.2f; break;
            case DROP: el += late * late * 16; tallK = 1 + late * 0.5f; break;
            case RISE: el -= late * late * 14; break;
            case SLAM: grow *= 1 + late * late * 2.2f; break;
            case SWOOP: az += (w.phase > 3.14f ? 1 : -1) * late * late * 34; lean += (w.phase > 3.14f ? -1 : 1) * late * 22; break;
            case SPIN: spinning += late * 200; grow *= 0.5f + 0.5f * in; break;
            case UNFOLD: wideK = Math.max(0.02f, in); break;
            case BOUNCE: { // a soft ball landing: overshoots, squashes, settles
                float q = (float) Math.max(0, (ms - w.start + 150) / 1000), wob = (float) (Math.exp(-q * 6.5) * Math.cos(q * 19));
                grow *= Math.max(0.05f, 1 - wob * 0.55f * Math.min(1, 1.6f - in * 0.6f));
                wideK *= 1 + wob * 0.16f * in; tallK *= 1 - wob * 0.16f * in;
                el -= late * 3;
                break;
            }
            default: break;
        }
        if (caption) { el += out * 1.5f; grow *= 0.94f + 0.06f * in; }
        else switch (s.skyExit) {
            case DRIFT: el += out * 7; away = 1 + 0.45f * out; break;
            case FALL: el -= out * out * 20; lean += out * (w.phase - 3.14f) * 11; break;
            case ZOOM: grow *= 1 + out * 1.6f; break;
            case SCATTER: az += (float) Math.cos(w.phase) * out * 20; el += (float) Math.sin(w.phase) * out * 12; lean += out * (w.phase - 3.14f) * 24; break;
            case SHRINK: grow *= Math.max(0.03f, 1 - out); break;
            case BLOWN: az += out * out * 38; el += (float) Math.sin(out * 5 + w.phase) * out * 4; lean += out * 26; break;
            default: break;
        }
        float near = 1;
        if (kind == Settings.SkyLayout.RUSH) { float run = clamp((float) ((ms - w.start) / Math.max(900, 2100 / Math.max(0.3f, s.skyMoveSpeed))), 0, 1.4f); near = 2.6f - 2.15f * Math.min(1.1f, run); float open = 1 / Math.max(0.35f, near); az *= 0.45f + 0.7f * open; el = s.skyHeight * 0.75f + w.el * (0.4f + 0.8f * open); if (run > 0.86f) alpha *= clamp((1.12f - run) / 0.26f, 0, 1); }
        if (kind == Settings.SkyLayout.CREDITS) el += g.age * 3.1f * Math.max(0.3f, s.skyMoveSpeed) - 6;
        if (kind == Settings.SkyLayout.CAROUSEL) { double off = Math.abs(az); alpha *= clamp((float) (1.25 - off / 95), 0, 1); grow *= 0.72f + 0.28f * (float) Math.exp(-off * off / 160); }
        if (!caption) el = Math.max(standing ? 1 : MIN_ELEVATION, el);
        float dist = s.skyDistance * w.depth * away * near;

        double yawR = Math.toRadians(heading + az), elR = Math.toRadians(el);
        // Minecraft: yaw 0 looks along +z and increases towards -x.
        double dx = -Math.sin(yawR) * Math.cos(elR), dy = Math.sin(elR), dz = Math.cos(yawR) * Math.cos(elR);
        double px = ox + dx * dist, py = oy + dy * dist, pz = oz + dz * dist;
        double len = Math.sqrt(px * px + py * py + pz * pz);
        if (len < 2.5) return false; // the player walked into it

        // Fixed words keep the orientation they were given; the others turn to face the camera.
        double nx, ny, nz;
        if (s.skyMotion == Settings.SkyMotion.FIXED && !caption) { nx = dx; ny = dy; nz = dz; } else { nx = px / len; ny = py / len; nz = pz / len; }
        if (w.turn + spinning != 0) { // turn about the vertical axis
            double a = Math.toRadians(w.turn + spinning), c0 = Math.cos(a), s0 = Math.sin(a), tx = nx * c0 - nz * s0;
            nz = nx * s0 + nz * c0;
            nx = tx;
        }
        double facing = (px * nx + py * ny + pz * nz) / len;
        if (facing < 0) { nx = -nx; ny = -ny; nz = -nz; facing = -facing; } // seen from behind: flip so it still reads correctly
        double hl = Math.max(1e-6, Math.sqrt(nx * nx + nz * nz));
        double rx = -nz / hl, rz = nx / hl;           // viewer's right
        double ux = -ny * nx / hl, uy = hl, uz = -ny * nz / hl; // viewer's up
        double roll = Math.toRadians(w.roll + lean - bend + (floats ? Math.sin(t * 0.5 + w.phase) * 3 * s.skyRotation : 0));
        double c = Math.cos(roll), q = Math.sin(roll);
        double ax = rx * c + ux * q, ay = uy * q, azx = rz * c + uz * q;
        double bx = ux * c - rx * q, by = uy * c, bz = uz * c - rz * q;

        w.px = px; w.py = py; w.pz = pz;
        ax *= wideK; ay *= wideK; azx *= wideK;
        bx *= tallK; by *= tallK; bz *= tallK;
        float perPx = (float) (s.skyDistance * (kind == Settings.SkyLayout.WORLD ? 1 : w.depth) * Math.toRadians(WORD_DEGREES)) * s.skySize * w.size * grow / WordImages.FONT_PX;

        if (hold > 0) { // the picture stretched towards the width of the next one, and kept at the word's left edge
            int k = (int) hold;
            float now0 = WordImages.measure(say.held(w.text, k), s.skyFont), then = k >= say.extra ? now0 : WordImages.measure(say.held(w.text, k + 1), s.skyFont), k1 = 1 + (then / now0 - 1) * (hold - k);
            ax *= k1; ay *= k1; azx *= k1;
        }
        if (say.extra > 0 && !centredText(kind)) {
            double back = (WordImages.measure(w.full, s.skyFont) - img.width * Math.sqrt(ax * ax + ay * ay + azx * azx) / Math.max(1e-3, wideK)) / 2 * perPx;
            px -= ax * back; py -= ay * back; pz -= azx * back;
        }

        alpha *= clamp((float) (facing * 4), 0, 1);
        if (!caption) alpha *= crosshair(v, px / len, py / len, pz / len, Math.toDegrees(img.width * perPx / len) / 2, Math.toDegrees(img.height * perPx / len) / 2);
        if (alpha <= 0.004f) return false;

        float hue = w.along;
        int left = color(s, hue - 0.12f, t), right = color(s, hue + 0.12f, t);
        if (act > 0 && say.mood.tint >= 0) { float k = Math.min(0.85f, 0.7f * act) * smooth(sung * 1.2); left = mix(left, say.mood.tint, k); right = mix(right, lighten(say.mood.tint, 0.25f), k); }
        float day = v.daylight, glow = s.skyGlow * (1 + 0.6f * beat * s.skyBeat) * (1 + (0.35f * Math.max(0, say.height) + 0.3f * say.force) * act);
        // Dark halo first: on a bright sky, contrast has to come from shade because light can't show.
        if (s.skyShade && day > 0.05f) {
            float a = alpha * 0.7f * day;
            quad(canvas, img.glow, px, py, pz, ax, ay, azx, bx, by, bz, img.glyphs.width * perPx, img.glyphs.height * perPx, tint(shade(left), a, 1), tint(shade(right), a, 1));
        }
        if (glow > 0) {
            float cover = 0.12f + 0.83f * day; // night: mostly added light. day: mostly solid colour
            int gl = mix(left, shade(left), 0.24f * day), gr = mix(right, shade(right), 0.24f * day);
            float a = alpha * Math.min(1, glow * (0.72f + 0.45f * fresh));
            quad(canvas, img.glow, px, py, pz, ax, ay, azx, bx, by, bz, img.glyphs.width * perPx, img.glyphs.height * perPx, tint(gl, a, cover), tint(gr, a, cover));
            if (glow > 0.5f) { // atmosphere: the same bloom again, larger and fainter
                float b = alpha * Math.min(0.5f, (glow - 0.5f) * 0.42f) * (1 - 0.5f * day);
                quad(canvas, img.glow, px, py, pz, ax, ay, azx, bx, by, bz, (img.glyphs.width + 70) * perPx, (img.glyphs.height + 90) * perPx, tint(left, b, 0), tint(right, b, 0));
            }
        }
        float white = clamp(0.62f + 0.22f * day + 0.3f * fresh, 0, 1);
        quad(canvas, img.glyphs, px, py, pz, ax, ay, azx, bx, by, bz, img.glyphs.width * perPx, img.glyphs.height * perPx, tint(lighten(left, white), alpha, 1), tint(lighten(right, white), alpha, 1));
        if (act > 0.05f && s.skyParticles && !app.settings.lite) sparks(canvas, say, w, since, alpha * Math.min(1, act), px, py, pz, ax, ay, azx, bx, by, bz, img.width * perPx, img.height * perPx);
        return true;
    }

    private static boolean centredText(Settings.SkyLayout k) { return k == Settings.SkyLayout.SPOTLIGHT || k == Settings.SkyLayout.CAROUSEL || k == Settings.SkyLayout.RUSH; }

    /** Hearts, flames, drops and so on around a word that means them. Where each one is depends only on the time since the word was sung. */
    private void sparks(Canvas canvas, Expression say, Word w, float since, float alpha, double px, double py, double pz, double ax, double ay, double az, double bx, double by, double bz, float width, float height) {
        PixelImage im = Shapes.of(say.mood);
        if (im == null || since <= 0) return;
        int n = Math.min(9, 4 + (int) (width / height));
        for (int i = 0; i < n; i++) {
            float a = noise(i * 7 + 1, w.phase), b = noise(i * 7 + 2, w.phase), c = noise(i * 7 + 3, w.phase), life = 0.9f + 0.7f * c, age = since - a * 0.9f;
            if (age < 0) continue;
            age = age % (life + 0.25f) / life;
            if (age > 1) continue;
            float x = (b - 0.5f) * 1.05f, y, turn = 0, size = height * (0.32f + 0.26f * c), show = Math.min(1, age * 6) * Math.min(1, (1 - age) * 2.5f);
            switch (say.mood) {
                case WATER: y = 0.35f - age * age * 1.3f; break;
                case COLD: case FLOWER: y = 0.6f - age * 1.2f; x += (float) Math.sin(age * 5 + c * 6) * 0.05f; turn = age * 2 + c * 6; break;
                case STAR: y = (c - 0.5f) * 1.3f; show = (float) Math.pow(Math.sin(age * Math.PI), 2); turn = c; size *= 0.6f + show * 0.6f; break;
                case FIRE: case SMOKE: y = -0.1f + age * 1.1f; size *= say.mood == Expression.Mood.FIRE ? 1.1f - age * 0.7f : 0.7f + age * 1.3f; if (say.mood == Expression.Mood.SMOKE) show *= 0.45f; break;
                case GOLD: y = 0.2f + (float) Math.sin(age * 3.1) * 0.7f - age * 0.6f; turn = 0; break;
                default: y = 0.1f + age * 1.05f; x += (float) Math.sin(age * 4 + c * 6) * 0.04f; turn = (float) Math.sin(age * 4 + c * 5) * 0.3f; // hearts and notes float up
            }
            double ox = x * width, oy = y * height, co = Math.cos(turn), si = Math.sin(turn);
            quad(canvas, im, px + ax * ox + bx * oy, py + ay * ox + by * oy, pz + az * ox + bz * oy, ax * co + bx * si, ay * co + by * si, az * co + bz * si, bx * co - ax * si, by * co - ay * si, bz * co - az * si, size, size, tint(0xffffff, alpha * show, 1), tint(0xffffff, alpha * show, 1));
        }
    }

    /** Fades a word that would sit under the crosshair. Angles are half extents in degrees. */
    private static float crosshair(View v, double x, double y, double z, double halfW, double halfH) {
        double yaw = Math.toDegrees(Math.atan2(-x, z)), el = Math.toDegrees(Math.asin(y));
        double cos = Math.max(0.2, Math.cos(Math.toRadians(el)));
        double dx = Math.max(0, Math.abs(wrap((float) (yaw - v.yaw))) * cos - halfW), dy = Math.max(0, Math.abs(el + v.pitch) - halfH);
        return 0.25f + 0.75f * smooth(Math.sqrt(dx * dx + dy * dy) / 3.5);
    }

    private void quad(Canvas canvas, PixelImage i, double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz, float w, float h, int left, int right) {
        float hw = w / 2, hh = h / 2;
        for (int k = 0; k < 4; k++) {
            float sx = k < 2 ? -hw : hw, sy = k == 0 || k == 3 ? hh : -hh;
            corners[k * 3] = (float) (x + ax * sx + bx * sy);
            corners[k * 3 + 1] = (float) (y + ay * sx + by * sy);
            corners[k * 3 + 2] = (float) (z + az * sx + bz * sy);
        }
        canvas.quad(i, corners, 0, 0, 1, 1, left, right);
    }

    private static int color(Settings s, float along, float t) {
        switch (s.skyColors) {
            case SOLID: return s.skyColorA;
            case RAINBOW: return java.awt.Color.HSBtoRGB(along * 0.75f + t * 0.06f, 0.62f, 1) & 0xffffff;
            default: return mix(s.skyColorA, s.skyColorB, 0.5f - 0.5f * (float) Math.cos((along + t * 0.05f) * Math.PI));
        }
    }

    private static int mix(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh < 24; sh += 8) { int p = a >> sh & 255, q = b >> sh & 255; r |= Math.round(p + (q - p) * t) << sh; }
        return r;
    }

    private static int lighten(int c, float t) { return mix(c, 0xffffff, t); }
    private static int shade(int c) { return mix(c, 0x080512, 0.86f); }

    /** Premultiplied ARGB; {@code cover} below 1 turns the remainder into added light. */
    private static int tint(int rgb, float a, float cover) {
        int o = Math.round(clamp(a * cover, 0, 1) * 255) << 24;
        for (int sh = 0; sh < 24; sh += 8) o |= Math.round((rgb >> sh & 255) * clamp(a, 0, 1)) << sh;
        return o;
    }

    public void close() { images.close(); }
}
