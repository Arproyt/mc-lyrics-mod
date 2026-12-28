package dev.voxle.core.audio;

import java.io.IOException;

/** Halves the sample rate of high-resolution files (88.2 kHz and up), which not every sound device accepts. */
final class HalfRate implements PcmSource {
    private static final int HALF = 63;
    /** Taps at odd distances from the centre; all even ones are zero in a half-band filter. */
    private static final float[] TAPS = new float[(HALF + 1) / 2];
    static {
        double sum = 0;
        double[] t = new double[TAPS.length];
        for (int i = 0; i < t.length; i++) {
            int d = 2 * i + 1;
            double x = 0.5 + 0.5 * d / (HALF + 1), w = 0.35875 - 0.48829 * Math.cos(2 * Math.PI * x) + 0.14128 * Math.cos(4 * Math.PI * x) - 0.01168 * Math.cos(6 * Math.PI * x);
            t[i] = Math.sin(Math.PI * d / 2) / (Math.PI * d) * w;
            sum += 2 * t[i];
        }
        for (int i = 0; i < t.length; i++) TAPS[i] = (float) (t[i] * 0.5 / sum);
    }

    private final PcmSource in;
    private final float[] buf = new float[8192 * 2];
    /** Frames in {@link #buf}, and the index of the next output's centre. */
    private int have, centre;
    private boolean ended;

    HalfRate(PcmSource in) { this.in = in; clear(); }

    private void clear() {
        java.util.Arrays.fill(buf, 0, HALF * 2, 0);
        have = HALF; // silence before the first sample
        centre = HALF;
        ended = false;
    }

    @Override public int sampleRate() { return in.sampleRate() / 2; }
    @Override public long durationMs() { return in.durationMs(); }

    @Override public int read(float[] out, int want) throws IOException {
        int n = 0;
        while (n < want) {
            if (centre + HALF >= have + (ended ? HALF : 0)) {
                if (ended) break;
                int keep = centre - HALF;
                System.arraycopy(buf, keep * 2, buf, 0, (have - keep) * 2);
                have -= keep;
                centre = HALF;
                float[] t = new float[Math.min(4096, buf.length / 2 - have - HALF) * 2];
                int r = in.read(t, t.length / 2);
                if (r < 0) { ended = true; java.util.Arrays.fill(buf, have * 2, (have + HALF) * 2, 0); }
                else { System.arraycopy(t, 0, buf, have * 2, r * 2); have += r; }
                if (n > 0) break;
                continue;
            }
            for (int c = 0; c < 2; c++) {
                float s = 0.5f * buf[centre * 2 + c];
                for (int i = 0; i < TAPS.length; i++) s += TAPS[i] * (buf[(centre - 2 * i - 1) * 2 + c] + buf[(centre + 2 * i + 1) * 2 + c]);
                out[n * 2 + c] = s;
            }
            n++;
            centre += 2;
        }
        return n == 0 ? -1 : n;
    }

    @Override public long seek(long ms) throws IOException { long at = in.seek(ms); clear(); return at; }
    @Override public void close() throws IOException { in.close(); }
}
