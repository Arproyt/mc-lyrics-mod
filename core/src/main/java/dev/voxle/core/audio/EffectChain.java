package dev.voxle.core.audio;

import java.io.IOException;

/**
 * Applies {@link Effects} to a source. Pitch comes from resampling and tempo from WSOLA time stretching; when
 * speed and pitch move together, as on a record, stretching is bypassed and the sound is untouched by it.
 * Audio thread only. All state is carried across blocks, so changes while playing don't click.
 */
final class EffectChain {
    private Effects fx = Effects.NONE;
    private int rate = 44100;

    // Input ring for the resampler.
    private final float[] in = new float[4096 * 2];
    private int inLen;
    private double inPos;
    private boolean ended;

    // Stretcher.
    private float[] sbuf = new float[1 << 15];
    private int sLen;
    private float[] tail = new float[0];
    private int seq, overlap, search;
    private double skip;
    private boolean primed;
    private float[] ready = new float[1 << 14];
    private int readyAt, readyLen;
    private final float[] block = new float[1024 * 2];

    private final double[][] eqCoef = new double[10][5];
    private final boolean[] eqOn = new boolean[10];
    private final double[][][] eqState = new double[10][2][4];
    private double preamp = 1, preampNow = 1;
    private final Reverb reverb = new Reverb();
    private float wet;
    private float limiter = 1;

    void open(int sampleRate) {
        if (rate != sampleRate) {
            rate = sampleRate;
            for (double[][] b : eqState) for (double[] c : b) java.util.Arrays.fill(c, 0);
        }
        seq = rate * 60 / 1000;
        overlap = rate * 12 / 1000;
        search = rate * 14 / 1000;
        tail = new float[overlap * 2];
        reverb.setRate(rate);
        eq();
        reset();
    }

    /** Forgets buffered song audio after a seek or a new track. Reverb keeps ringing. */
    void reset() {
        inLen = 0;
        inPos = 0;
        ended = false;
        sLen = 0;
        skip = 0;
        primed = false;
        readyAt = readyLen = 0;
    }

    void set(Effects e) {
        boolean eqChanged = !e.sameEq(fx);
        boolean wasStretching = stretching();
        fx = e;
        if (eqChanged) eq();
        if (wasStretching && !stretching()) { sLen = 0; primed = false; skip = 0; }
    }

    double speed() { return fx.speed; }

    private double tempo() { return fx.speed / fx.pitchRatio(); }
    private boolean stretching() { return Math.abs(tempo() - 1) > 0.002; }

    /** Fills {@code out} with processed frames. Returns the count, or -1 when the source is finished. */
    int read(PcmSource src, float[] out, int frames) throws IOException {
        int n = stretching() || readyLen > readyAt ? stretched(src, out, frames) : resampled(src, out, frames);
        if (n <= 0) return -1;
        colour(out, n);
        return n;
    }

    // ---- pitch ----

    private int resampled(PcmSource src, float[] out, int frames) throws IOException {
        double step = fx.pitchRatio();
        boolean direct = Math.abs(step - 1) < 1e-4;
        int n = 0;
        while (n < frames) {
            int i = (int) inPos;
            if (i + 3 >= inLen) {
                if (!fill(src)) {
                    if (i >= inLen) break;
                } else continue;
            }
            float t = (float) (inPos - i);
            for (int c = 0; c < 2; c++) {
                float b = at(i, c);
                if (direct && t == 0) { out[n * 2 + c] = b; continue; }
                // Four-point Hermite interpolation.
                float a = at(i - 1, c), d = at(i + 1, c), e = at(i + 2, c);
                float c1 = 0.5f * (d - a), c2 = a - 2.5f * b + 2 * d - 0.5f * e, c3 = 0.5f * (e - a) + 1.5f * (b - d);
                out[n * 2 + c] = ((c3 * t + c2) * t + c1) * t + b;
            }
            inPos += direct ? 1 : step;
            n++;
        }
        return n;
    }

    private float at(int i, int c) { return i < 0 || i >= inLen ? 0 : in[i * 2 + c]; }

    private boolean fill(PcmSource src) throws IOException {
        if (ended) return false;
        int drop = Math.max(0, (int) inPos - 1);
        if (drop > 0) {
            drop = Math.min(drop, inLen);
            System.arraycopy(in, drop * 2, in, 0, (inLen - drop) * 2);
            inLen -= drop;
            inPos -= drop;
        }
        int want = Math.min(1024, in.length / 2 - inLen);
        int n = src.read(block, want);
        if (n < 0) { ended = true; return false; }
        System.arraycopy(block, 0, in, inLen * 2, n * 2);
        inLen += n;
        return true;
    }

    // ---- tempo ----

    private int stretched(PcmSource src, float[] out, int frames) throws IOException {
        int n = 0;
        while (n < frames) {
            if (readyAt == readyLen && !stretch(src)) break;
            int k = Math.min(frames - n, readyLen - readyAt);
            System.arraycopy(ready, readyAt * 2, out, n * 2, k * 2);
            readyAt += k;
            n += k;
        }
        return n;
    }

    /** Produces one stretched sequence by finding the best-matching place to splice. */
    private boolean stretch(PcmSource src) throws IOException {
        readyAt = readyLen = 0;
        double tempo = tempo();
        int need = search + seq + overlap;
        while (sLen < need) {
            if (sbuf.length < (sLen + 1024) * 2) sbuf = java.util.Arrays.copyOf(sbuf, sbuf.length * 2);
            float[] tmp = pull;
            int n = resampled(src, tmp, 1024);
            if (n <= 0) break;
            System.arraycopy(tmp, 0, sbuf, sLen * 2, n * 2);
            sLen += n;
        }
        if (sLen < need) { // the end: play out what is left
            if (sLen == 0) return false;
            int n = sLen;
            room(n);
            if (primed && n > overlap) blend(0, 0);
            System.arraycopy(sbuf, (primed && n > overlap ? overlap : 0) * 2, ready, (primed && n > overlap ? overlap : 0) * 2, (n - (primed && n > overlap ? overlap : 0)) * 2);
            readyLen = n;
            sLen = 0;
            primed = false;
            return true;
        }
        int best = primed ? match() : 0;
        int body = seq - overlap;
        room(seq);
        if (primed) blend(best, 0); else System.arraycopy(sbuf, 0, ready, 0, overlap * 2);
        System.arraycopy(sbuf, (best + overlap) * 2, ready, overlap * 2, (body - overlap) * 2);
        readyLen = body;
        System.arraycopy(sbuf, (best + body) * 2, tail, 0, overlap * 2);
        primed = true;
        skip += body * tempo;
        int drop = Math.min(sLen, (int) skip);
        skip -= drop;
        System.arraycopy(sbuf, drop * 2, sbuf, 0, (sLen - drop) * 2);
        sLen -= drop;
        return true;
    }

    private final float[] pull = new float[1024 * 2];

    private void room(int frames) { if (ready.length < frames * 2) ready = new float[frames * 2]; }

    private void blend(int from, int to) {
        for (int i = 0; i < overlap; i++) {
            float t = (i + 0.5f) / overlap;
            for (int c = 0; c < 2; c++) ready[(to + i) * 2 + c] = tail[i * 2 + c] * (1 - t) + sbuf[(from + i) * 2 + c] * t;
        }
    }

    private int match() {
        int best = coarse(0, search, 8, 4);
        return coarse(Math.max(0, best - 8), Math.min(search, best + 8), 1, 2);
    }

    private int coarse(int from, int to, int step, int stride) {
        double top = -1e30;
        int best = from;
        for (int o = from; o <= to; o += step) {
            double dot = 0, power = 1e-9;
            for (int i = 0; i < overlap; i += stride) {
                float m = sbuf[(o + i) * 2] + sbuf[(o + i) * 2 + 1];
                dot += m * (tail[i * 2] + tail[i * 2 + 1]);
                power += m * m;
            }
            double score = dot / Math.sqrt(power);
            if (score > top) { top = score; best = o; }
        }
        return best;
    }

    // ---- tone ----

    /** Peaking filters from the RBJ cookbook, one octave wide. */
    private void eq() {
        double boost = 0;
        for (int i = 0; i < 10; i++) {
            double db = fx.band(i), f = Effects.BANDS[i];
            boost = Math.max(boost, db);
            boolean on = Math.abs(db) > 0.05 && f < rate * 0.45;
            if (!on) for (double[] c : eqState[i]) java.util.Arrays.fill(c, 0);
            eqOn[i] = on;
            double a = Math.pow(10, db / 40), w = 2 * Math.PI * Math.min(f, rate * 0.45) / rate, al = Math.sin(w) / (2 * 1.41), a0 = 1 + al / a;
            eqCoef[i] = new double[] {(1 + al * a) / a0, -2 * Math.cos(w) / a0, (1 - al * a) / a0, -2 * Math.cos(w) / a0, (1 - al / a) / a0};
        }
        preamp = Math.pow(10, -boost * 0.6 / 20); // make room for the boost; the limiter catches the rest
    }

    private void colour(float[] b, int n) {
        boolean eq = false;
        for (boolean on : eqOn) eq |= on;
        if (eq || Math.abs(preampNow - preamp) > 1e-4) {
            for (int i = 0; i < n; i++) {
                preampNow += (preamp - preampNow) * 0.001;
                b[i * 2] *= preampNow;
                b[i * 2 + 1] *= preampNow;
            }
            for (int k = 0; k < 10; k++) if (eqOn[k]) for (int c = 0; c < 2; c++) {
                double[] q = eqCoef[k], s = eqState[k][c];
                double x1 = s[0], x2 = s[1], y1 = s[2], y2 = s[3];
                for (int i = c; i < n * 2; i += 2) {
                    double x = b[i], y = q[0] * x + q[1] * x1 + q[2] * x2 - q[3] * y1 - q[4] * y2;
                    x2 = x1; x1 = x; y2 = y1; y1 = y;
                    b[i] = (float) y;
                }
                s[0] = x1; s[1] = x2; s[2] = Math.abs(y1) < 1e-15 ? 0 : y1; s[3] = Math.abs(y2) < 1e-15 ? 0 : y2;
            }
        }
        if (fx.reverb > 0 || wet > 0.0005f) wet = reverb.process(b, n, wet, fx.reverb);
        else if (wet != 0) { wet = 0; reverb.clear(); }
        // Transparent below full scale; only turns peaks down that would otherwise distort.
        for (int i = 0; i < n; i++) {
            float peak = Math.max(Math.abs(b[i * 2]), Math.abs(b[i * 2 + 1]));
            if (peak * limiter > 0.999f) limiter = 0.999f / peak;
            else limiter += (1 - limiter) * 0.00008f;
            b[i * 2] *= limiter;
            b[i * 2 + 1] *= limiter;
        }
    }

    /** Eight damped combs into four allpasses per side (the classic Schroeder-Moorer design). */
    private static final class Reverb {
        private static final int[] COMB = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617}, PASS = {556, 441, 341, 225};
        private final float[][][] comb = new float[2][8][], pass = new float[2][4][];
        private final int[][] ci = new int[2][8], pi = new int[2][4];
        private final float[][] low = new float[2][8];
        private float[] pre = new float[1];
        private int prePos, rate;

        void setRate(int r) {
            if (r == rate) return;
            rate = r;
            for (int c = 0; c < 2; c++) {
                for (int i = 0; i < 8; i++) { comb[c][i] = new float[Math.max(8, (int) ((COMB[i] + c * 23) * (long) r / 44100))]; ci[c][i] = 0; low[c][i] = 0; }
                for (int i = 0; i < 4; i++) { pass[c][i] = new float[Math.max(4, (int) ((PASS[i] + c * 23) * (long) r / 44100))]; pi[c][i] = 0; }
            }
            pre = new float[r * 18 / 1000 + 1];
            prePos = 0;
        }

        void clear() {
            for (float[][] c : comb) for (float[] b : c) java.util.Arrays.fill(b, 0);
            for (float[][] c : pass) for (float[] b : c) java.util.Arrays.fill(b, 0);
            java.util.Arrays.fill(pre, 0);
        }

        float process(float[] b, int n, float wet, float target) {
            float feed = 0.80f + 0.15f * target, damp = 0.28f;
            for (int i = 0; i < n; i++) {
                wet += (target - wet) * 0.0006f;
                float in = pre[prePos];
                pre[prePos] = (b[i * 2] + b[i * 2 + 1]) * 0.015f + 1e-20f;
                prePos = prePos + 1 == pre.length ? 0 : prePos + 1;
                for (int c = 0; c < 2; c++) {
                    float sum = 0;
                    for (int k = 0; k < 8; k++) {
                        float[] d = comb[c][k];
                        int p = ci[c][k];
                        float y = d[p];
                        sum += y;
                        low[c][k] = y * (1 - damp) + low[c][k] * damp;
                        d[p] = in + low[c][k] * feed;
                        ci[c][k] = p + 1 == d.length ? 0 : p + 1;
                    }
                    for (int k = 0; k < 4; k++) {
                        float[] d = pass[c][k];
                        int p = pi[c][k];
                        float y = d[p];
                        d[p] = sum + y * 0.5f;
                        sum = y - sum;
                        pi[c][k] = p + 1 == d.length ? 0 : p + 1;
                    }
                    b[i * 2 + c] = b[i * 2 + c] * (1 - 0.38f * wet) + sum * 2.6f * wet;
                }
            }
            return wet;
        }
    }
}
