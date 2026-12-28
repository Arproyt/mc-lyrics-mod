package dev.voxle.core.audio;

import java.io.IOException;

/** Audio output device. The default implementation uses Java Sound; tests use a fake. */
public interface PcmSink {
    void open(int sampleRate) throws IOException;

    /** Writes 16-bit little-endian stereo. Blocks while the device buffer is full. */
    void write(byte[] data, int length);

    /** Frames written but not yet heard. */
    long queuedFrames();

    void flush();

    void close();
}
