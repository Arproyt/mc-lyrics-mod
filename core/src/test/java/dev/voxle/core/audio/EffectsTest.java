package dev.voxle.core.audio;

import static org.junit.Assert.*;

import org.junit.Test;

public class EffectsTest {
    private static final int RATE = 44100;

    /** A finite tone, or noise when hz is 0. */
    private static PcmSource tone(final double hz, final int frames) {
        return new PcmSource() {
            int at;
            final java.util.Random r = new java.util.Random(1);
            @Override public int sampleRate() { return RATE; }
            @Override public long durationMs() { return frames * 1000L / RATE; }
            @Override public int read(float[] o, int n) {
                n = Math.min(n, frames - at);
                if (n <= 0) return -1;
                for (int i = 0; i < n; i++, at++) o[i * 2] = o[i * 2 + 1] = hz == 0 ? (r.nextFloat() - 0.5f) * 0.4f : (float) (0.4 * Math.sin(2 * Math.PI * hz * at / RATE));
                return n;
            }
            @Override public long seek(long ms) { return ms; }
            @Override public void close() {}
        };
    }

    private static float[] run(PcmSource s, Effects e) throws Exception {
        EffectChain c = new EffectChain();
        c.open(RATE);
        c.set(e);
        java.util.List<float[]> parts = new java.util.ArrayList<>();
        int total = 0, n;
        float[] b = new float[2048];
        while ((n = c.read(s, b, 1024)) > 0) { parts.add(java.util.Arrays.copyOf(b, n * 2)); total += n; }
        float[] all = new float[total];
        int k = 0;
        for (float[] p : parts) for (int i = 0; i < p.length; i += 2) all[k++] = p[i];
        return all;
    }

    /** Average frequency from zero crossings in the middle of the signal. */
    private static double hz(float[] a) {
        int from = a.length / 5, to = a.length * 4 / 5, first = -1, last = 0, n = 0;
        for (int i = from; i < to; i++) if (a[i - 1] < 0 && a[i] >= 0) { if (first < 0) first = i; else n++; last = i; }
        return n * (double) RATE / (last - first);
    }

    private static double level(float[] a, double f) {
        double s = 0, c = 0;
        int from = a.length / 4, n = a.length / 2;
        for (int i = from; i < from + n; i++) { s += a[i] * Math.sin(2 * Math.PI * f * i / RATE); c += a[i] * Math.cos(2 * Math.PI * f * i / RATE); }
        return 2 * Math.sqrt(s * s + c * c) / n;
    }

    @Test public void untouchedWhenOff() throws Exception {
        float[] a = run(tone(440, 50000), Effects.NONE);
        assertEquals(50000, a.length);
        for (int i = 0; i < a.length; i++) assertEquals(0.4 * Math.sin(2 * Math.PI * 440 * i / RATE), a[i], 1e-6);
    }

    @Test public void vinylSpeedChangesLengthAndPitchTogether() throws Exception {
        for (float v : new float[] {0.8f, 1.25f}) {
            float[] a = run(tone(440, 200000), new Effects(v, Effects.vinylPitch(v), 0, new float[10]));
            assertEquals(200000 / v, a.length, 200000 * 0.01);
            assertEquals(440 * v, hz(a), 1);
        }
        assertEquals("matches the reference: x0.80 is -3.9 semitones", -3.9, Effects.vinylPitch(0.8f), 0.05);
    }

    @Test public void tempoKeepsPitchAndPitchKeepsTempo() throws Exception {
        for (float v : new float[] {0.6f, 0.8f, 1.35f, 1.9f}) {
            float[] a = run(tone(440, 300000), new Effects(v, 0, 0, new float[10]));
            assertEquals("length at " + v, 300000 / v, a.length, 300000 / v * 0.02);
            assertEquals("pitch at " + v, 440, hz(a), 3);
            assertTrue("clean at " + v + ": " + level(a, hz(a)), level(a, hz(a)) > 0.3);
        }
        for (float p : new float[] {-7, 5}) {
            float[] a = run(tone(440, 300000), new Effects(1, p, 0, new float[10]));
            assertEquals(300000, a.length, 6000);
            assertEquals(440 * Math.pow(2, p / 12), hz(a), 4);
        }
    }

    @Test public void equalizerBoostsOnlyItsBand() throws Exception {
        float[] g = new float[10];
        g[5] = -12; // 1 kHz
        assertEquals("cut", 0.4 * Math.pow(10, -12 / 20.0), level(run(tone(1000, 100000), new Effects(1, 0, 0, g)), 1000), 0.004);
        assertEquals("far away", 0.4, level(run(tone(64, 100000), new Effects(1, 0, 0, g)), 64), 0.01);
        g[5] = 9;
        double near = level(run(tone(1000, 100000), new Effects(1, 0, 0, g)), 1000), far = level(run(tone(64, 100000), new Effects(1, 0, 0, g)), 64);
        assertEquals("nine decibels apart", 9, 20 * Math.log10(near / far), 0.4);
    }

    @Test public void reverbRingsAndNothingEverClips() throws Exception {
        float[] g = new float[10];
        java.util.Arrays.fill(g, 12);
        for (float v : run(tone(0, 200000), new Effects(0.8f, 3, 1, g))) assertTrue(Math.abs(v) <= 1.0f && !Float.isNaN(v));
        EffectChain c = new EffectChain();
        c.open(RATE);
        c.set(new Effects(1, 0, 0.5f, new float[10]));
        PcmSource s = new PcmSource() { // noise for a second, then silence
            final PcmSource t = tone(0, RATE); int left = RATE * 2;
            @Override public int sampleRate() { return RATE; }
            @Override public long durationMs() { return 0; }
            @Override public int read(float[] o, int n) throws java.io.IOException { int k = t.read(o, n); if (k > 0) return k; if (left <= 0) return -1; java.util.Arrays.fill(o, 0, n * 2, 0); left -= n; return n; }
            @Override public long seek(long ms) { return 0; }
            @Override public void close() {}
        };
        float[] b = new float[2048];
        double early = 0, late = 0;
        for (int at = 0, n; (n = c.read(s, b, 1024)) > 0; at += n) for (int i = 0; i < n; i++) {
            if (at > RATE * 1.1 && at < RATE * 1.3) early += b[i * 2] * b[i * 2];
            if (at > RATE * 2.4 && at < RATE * 2.6) late += b[i * 2] * b[i * 2];
        }
        assertTrue("tail is audible " + early, early > 0.5);
        assertTrue("and dies away " + late / early, late < early * 0.05);
    }
}
