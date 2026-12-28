package dev.voxle.core.audio;

import java.io.IOException;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

/** Plays through the system's default output, separate from Minecraft's OpenAL device. */
public final class JavaSoundSink implements PcmSink {
    private SourceDataLine line;
    private long written;

    @Override public void open(int sampleRate) throws IOException {
        close();
        AudioFormat f = new AudioFormat(sampleRate, 16, 2, true, false);
        try {
            line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, f));
            line.open(f, sampleRate / 8 * 4);
            line.start();
            written = 0;
        } catch (Exception e) { // LineUnavailable, IllegalArgument (no device), Security
            close();
            throw new IOException("No audio output supports " + sampleRate + " Hz stereo 16-bit", e);
        }
    }

    @Override public void write(byte[] data, int length) {
        if (line == null || !line.isOpen()) return;
        int off = 0;
        while (off < length) {
            int n = line.write(data, off, length - off);
            if (n <= 0) return;
            off += n;
        }
        written += length / 4;
    }

    @Override public long queuedFrames() {
        if (line == null || !line.isOpen()) return 0;
        long q = written - line.getLongFramePosition();
        return Math.max(0, Math.min(line.getBufferSize() / 4, q));
    }

    @Override public void flush() {
        if (line == null) return;
        line.flush();
        written = line.getLongFramePosition();
    }

    @Override public void close() {
        if (line == null) return;
        line.flush();
        line.close();
        line = null;
    }
}
