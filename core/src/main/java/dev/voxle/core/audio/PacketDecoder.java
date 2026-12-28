package dev.voxle.core.audio;

import java.io.IOException;

/** Turns one compressed packet into stereo samples. */
interface PacketDecoder {
    int sampleRate();
    /** Most frames one packet can hold. */
    int maxFrames();
    /** Returns the number of stereo frames written to {@code out}. */
    int decode(byte[] packet, int length, float[] out) throws IOException;
    /** Forgets the past, before continuing somewhere else. */
    void reset();
    /** Packets to decode and drop after a jump, until the output is right again. */
    int preroll();
}
