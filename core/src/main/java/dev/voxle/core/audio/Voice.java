package dev.voxle.core.audio;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/**
 * What a song sounds like where voices usually are: how loud, and how high the strongest melody is, fifty times a second.
 * Worked out once per song in the background from the file being played. It is an estimate: instruments share the range.
 */
public final class Voice {
    private static final double STEP_MS = 20;
    private final float[] power, semis;
    private final float quiet, loud, low, high;

    private Voice(float[] power, float[] semis) {
        this.power = power;
        this.semis = semis;
        float[] p = power.clone();
        Arrays.sort(p);
        quiet = p.length == 0 ? 0 : p[(int) (p.length * 0.25)];
        loud = p.length == 0 ? 1 : Math.max(quiet + 1e-5f, p[(int) (p.length * 0.95)]);
        int n = 0;
        float[] s = new float[semis.length];
        for (float v : semis) if (v > 0) s[n++] = v;
        Arrays.sort(s, 0, n);
        low = n < 50 ? 0 : s[(int) (n * 0.12)];
        high = n < 50 ? 0 : s[(int) (n * 0.92)];
    }

    /** Set by the caller to stop early, for example when the song changes. */
    public interface Stop { boolean now(); }

    /** Reads the whole song. Returns null when stopped or when it is longer than twenty minutes. */
    public static Voice listen(File f, Stop stop) throws IOException {
        try (PcmSource in = Decoders.open(f)) {
            int rate = in.sampleRate(), skip = Math.max(1, Math.round(rate / 11025f));
            if (in.durationMs() > 1200000) return null;
            double low = rate / (double) skip;
            int hop = (int) Math.round(low * STEP_MS / 1000), win = 512;
            float[] buf = new float[4096], line = new float[1 << 16], pw = new float[4096], st = new float[4096];
            int have = 0, frames = 0, phase = 0;
            double sum = 0, hp = 0, last = 0, lp = 0, keep = Math.exp(-2 * Math.PI * 140 / low), soft = 1 - Math.exp(-2 * Math.PI * 3200 / rate);
            for (int n; (n = in.read(buf, 2048)) >= 0;) {
                if (stop.now()) return null;
                for (int i = 0; i < n; i++) { // the middle of the stereo picture, without its lowest notes
                    lp += ((buf[i * 2] + buf[i * 2 + 1]) * 0.5 - lp) * soft;
                    sum += lp;
                    if (++phase < skip) continue;
                    double x = sum / skip;
                    phase = 0;
                    sum = 0;
                    hp = keep * (hp + x - last);
                    last = x;
                    line[have++] = (float) hp;
                    if (have == line.length) {
                        int at = 0;
                        for (; at + win + 130 <= have; at += hop) { if (frames == pw.length) { pw = Arrays.copyOf(pw, frames * 2); st = Arrays.copyOf(st, frames * 2); } st[frames] = pitch(line, at, win, low); pw[frames++] = rms(line, at, win); }
                        System.arraycopy(line, at, line, 0, have - at);
                        have -= at;
                    }
                }
            }
            for (int at = 0; at + win + 130 <= have; at += hop) { if (frames == pw.length) { pw = Arrays.copyOf(pw, frames * 2); st = Arrays.copyOf(st, frames * 2); } st[frames] = pitch(line, at, win, low); pw[frames++] = rms(line, at, win); }
            return new Voice(Arrays.copyOf(pw, frames), Arrays.copyOf(st, frames));
        }
    }

    private static float rms(float[] x, int at, int n) { double s = 0; for (int i = at; i < at + n; i++) s += x[i] * x[i]; return (float) Math.sqrt(s / n); }

    /** Height of the clearest tone between 100 and 900 Hz in semitones above 100 Hz, plus one; 0 when nothing is clear. */
    static float pitch(float[] x, int at, int n, double rate) {
        int min = (int) (rate / 900), max = Math.min(128, (int) (rate / 100));
        double e0 = 1e-9;
        for (int i = at; i < at + n; i++) e0 += x[i] * x[i];
        if (e0 / n < 1e-6) return 0;
        double[] c = new double[max + 2];
        double e1 = e0, best = 0;
        for (int lag = 1; lag <= max + 1; lag++) {
            e1 += x[at + n + lag - 1] * x[at + n + lag - 1] - x[at + lag - 1] * x[at + lag - 1];
            if (lag < min - 1) continue;
            double s = 0;
            for (int i = 0; i < n; i++) s += x[at + i] * x[at + i + lag];
            c[lag] = s / Math.sqrt(e0 * Math.max(1e-9, e1));
            if (lag >= min && lag <= max) best = Math.max(best, c[lag]);
        }
        if (best < 0.55) return 0;
        for (int lag = min; lag <= max; lag++) if (c[lag] > best * 0.9 && c[lag] >= c[lag - 1] && c[lag] >= c[lag + 1]) { // the shortest good match is the note itself, not an octave below
            double d = c[lag - 1] - 2 * c[lag] + c[lag + 1], fine = Math.abs(d) < 1e-9 ? lag : lag + 0.5 * (c[lag - 1] - c[lag + 1]) / d;
            return (float) Math.max(0.01, 1 + 12 * Math.log(rate / fine / 100) / Math.log(2));
        }
        return 0;
    }

    private int index(double ms) { return Math.max(0, Math.min(power.length, (int) (ms / STEP_MS))); }

    /** From -1 for this song's low notes to 1 for its high ones; 0 when unclear. */
    public float height(double from, double to) {
        int a = index(from), b = index(to), n = 0;
        if (high - low < 3 || b - a < 3) return 0;
        float[] s = new float[b - a];
        for (int i = a; i < b; i++) if (semis[i] > 0) s[n++] = semis[i];
        if (n < 3 || n < (b - a) * 0.35) return 0;
        Arrays.sort(s, 0, n);
        return Math.max(-1, Math.min(1, ((s[n / 2] - low) / (high - low)) * 2 - 1));
    }

    /** From 0 for this song's quiet parts to 1 for its loudest. */
    public float strength(double from, double to) {
        int a = index(from), b = index(to);
        if (b <= a) return 0.5f;
        float s = 0;
        for (int i = a; i < b; i++) s += power[i];
        return Math.max(0, Math.min(1, (s / (b - a) - quiet) / (loud - quiet)));
    }

    /** The moment at which a given part of the singing between two times has passed. */
    public double sungPoint(double from, double to, double part) {
        int a = index(from), b = index(to);
        if (b - a < 5) return from + (to - from) * part;
        double total = 0;
        for (int i = a; i < b; i++) total += weight(i);
        double want = total * part, sum = 0;
        for (int i = a; i < b; i++) { double w = weight(i); if (sum + w >= want) return (i + (want - sum) / w) * STEP_MS; sum += w; }
        return to;
    }

    private double weight(int i) { return 0.06 + Math.max(0, Math.min(1, (power[i] - quiet) / (loud - quiet) * 2)); }
}
