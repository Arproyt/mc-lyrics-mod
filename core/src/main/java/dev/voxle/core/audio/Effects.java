package dev.voxle.core.audio;

import java.util.Arrays;

/** Immutable sound settings: speed, pitch, reverb and a ten-band equalizer. */
public final class Effects {
    public static final int[] BANDS = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    public static final Effects NONE = new Effects(1, 0, 0, new float[10]);
    public static final float MIN_SPEED = 0.5f, MAX_SPEED = 2f, MAX_PITCH = 12;

    /** Tempo: 0.5 to 2. */
    public final float speed;
    /** Semitones, independent of speed. */
    public final float pitch;
    /** 0 (off) to 1. */
    public final float reverb;
    /** Decibels per band, -12 to 12. */
    private final float[] eq;

    public Effects(float speed, float pitch, float reverb, float[] eq) {
        this.speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed));
        this.pitch = Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch));
        this.reverb = Math.max(0, Math.min(1, reverb));
        this.eq = Arrays.copyOf(eq, 10);
        for (int i = 0; i < 10; i++) this.eq[i] = Math.max(-12, Math.min(12, this.eq[i]));
    }

    public float band(int i) { return eq[i]; }

    /** Pitch change, in semitones, that a record or tape makes when played at this speed. */
    public static float vinylPitch(float speed) { return (float) (12 * Math.log(speed) / Math.log(2)); }
    public static float vinylSpeed(float semitones) { return (float) Math.pow(2, semitones / 12); }
    public double pitchRatio() { return Math.pow(2, pitch / 12.0); }

    public boolean flat() { for (float b : eq) if (Math.abs(b) > 0.05f) return false; return true; }
    public boolean sameEq(Effects o) { return Arrays.equals(eq, o.eq); }
}
