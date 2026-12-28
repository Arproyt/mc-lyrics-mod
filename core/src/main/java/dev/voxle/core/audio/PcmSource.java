package dev.voxle.core.audio;

import java.io.Closeable;
import java.io.IOException;

/** A seekable stream of interleaved stereo float samples. Used from the audio thread only. */
public interface PcmSource extends Closeable {
    int sampleRate();

    /** Total length in milliseconds, or 0 when unknown. */
    long durationMs();

    /** Reads up to {@code frames} stereo frames. Returns the number read, or -1 at the end. */
    int read(float[] out, int frames) throws IOException;

    /** Moves to the given position and returns the position actually reached. */
    long seek(long ms) throws IOException;
}
