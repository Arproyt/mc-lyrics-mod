package dev.voxle.core.audio;

/**
 * Lightweight, zero-allocation 12-band logarithmic spectrum analyzer using Goertzel resonators.
 * Audio thread pushes interleaved stereo float blocks via {@link #analyze}; UI/render threads
 * read a lock-free snapshot via {@link #copy} or {@link #bass}.
 */
public final class Spectrum {
    public static final int BANDS = 12;
    private static final float[] FREQS = {
        55f, 95f, 155f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6500f, 10500f
    };

    // Audio thread state.
    private int rate;
    private final float[] coeff = new float[BANDS];
    private final float[] q1 = new float[BANDS];
    private final float[] q2 = new float[BANDS];
    private final float[] smooth = new float[BANDS];
    private final float[] gain = new float[BANDS];
    private int count;
    private int window = 512;

    // Published snapshot (replaced or updated atomically enough for visuals).
    private volatile float[] out = new float[BANDS];
    private volatile float bass;

    public Spectrum() {
        for (int i = 0; i < BANDS; i++) {
            // Mild treble lift to match perceived loudness on typical music mixes.
            gain[i] = 1.6f + i * 0.28f;
        }
        setSampleRate(44100);
    }

    public void setSampleRate(int sampleRate) {
        int r = Math.max(8000, sampleRate);
        if (r == rate) return;
        rate = r;
        window = Math.max(256, Math.min(1024, r / 60));
        for (int i = 0; i < BANDS; i++) {
            float f = Math.min(FREQS[i], r * 0.45f);
            float omega = (float) (2.0 * Math.PI * f / r);
            coeff[i] = (float) (2.0 * Math.cos(omega));
            q1[i] = 0f;
            q2[i] = 0f;
        }
        count = 0;
    }

    public void reset() {
        for (int i = 0; i < BANDS; i++) {
            q1[i] = 0f;
            q2[i] = 0f;
            smooth[i] = 0f;
        }
        count = 0;
        bass = 0f;
        out = new float[BANDS];
    }

    /** Processes {@code frames} interleaved stereo samples without allocating on the steady path. */
    public void analyze(float[] stereo, int frames) {
        if (frames <= 0 || stereo == null) return;
        int limit = Math.min(frames, stereo.length / 2);
        for (int i = 0; i < limit; i++) {
            float s = 0.5f * (stereo[i * 2] + stereo[i * 2 + 1]);
            // Hann-like edge taper reduces spectral leakage cheaply.
            float w = 0.5f - 0.5f * (float) Math.cos(2.0 * Math.PI * count / window);
            float x = s * w;
            for (int b = 0; b < BANDS; b++) {
                float q0 = coeff[b] * q1[b] - q2[b] + x;
                q2[b] = q1[b];
                q1[b] = q0;
            }
            if (++count >= window) {
                flush();
            }
        }
    }

    private void flush() {
        float inv = 2.0f / window;
        float[] snap = new float[BANDS];
        for (int b = 0; b < BANDS; b++) {
            float a1 = q1[b], a2 = q2[b];
            float magSq = a1 * a1 + a2 * a2 - coeff[b] * a1 * a2;
            if (magSq < 0f || Float.isNaN(magSq)) magSq = 0f;
            float mag = (float) Math.sqrt(magSq) * inv * gain[b];
            // Soft compression so loud tracks stay expressive instead of pegging at 1.0.
            float target = (float) Math.min(1.0, Math.sqrt(mag) * 0.95);
            float prev = smooth[b];
            float s = target > prev ? prev + (target - prev) * 0.65f : prev + (target - prev) * 0.25f;
            smooth[b] = s;
            snap[b] = s;
            q1[b] = 0f;
            q2[b] = 0f;
        }
        count = 0;
        bass = Math.max(snap[0], Math.max(snap[1], snap[2]));
        out = snap;
    }

    /** Copies the latest band magnitudes (0..1) into {@code dest}. */
    public void copy(float[] dest) {
        float[] s = out;
        int n = Math.min(dest.length, s.length);
        System.arraycopy(s, 0, dest, 0, n);
    }

    /** Latest sub-bass / kick energy (0..1). */
    public float bass() { return bass; }
}
