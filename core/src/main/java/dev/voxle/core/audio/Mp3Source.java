package dev.voxle.core.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/** Seekable MP3 file. Indexes frame offsets on open, so duration and seeking are exact even for VBR files. */
public final class Mp3Source implements PcmSource {
    private final RandomAccessFile file;
    private final Mp3Decoder decoder = new Mp3Decoder();
    private final Mp3Header header = new Mp3Header();
    private int[] frames = new int[4096];
    private int frameCount;
    private int firstHeader;
    private int rate;
    private int samplesPerFrame;
    private int skipStart;
    private long totalSamples;

    private int nextFrame;
    private long position;
    private final float[] pcm = new float[2304];
    private int pcmAt, pcmEnd;
    private final byte[] frameBuf = new byte[2048];

    private final byte[] window = new byte[65536];
    private long windowPos = -1;
    private int windowLen;

    public Mp3Source(File f) throws IOException {
        file = new RandomAccessFile(f, "r");
        try { index(); }
        catch (IOException | RuntimeException e) { file.close(); throw e; }
    }

    private int byteAt(long p) throws IOException {
        if (windowPos < 0 || p < windowPos || p >= windowPos + windowLen) {
            file.seek(p);
            windowPos = p;
            windowLen = Math.max(0, file.read(window));
            if (windowLen == 0) return -1;
        }
        return window[(int) (p - windowPos)] & 0xff;
    }

    private int intAt(long p) throws IOException {
        int a = byteAt(p), b = byteAt(p + 1), c = byteAt(p + 2), d = byteAt(p + 3);
        return (a | b | c | d) < 0 ? 0 : a << 24 | b << 16 | c << 8 | d;
    }

    private void index() throws IOException {
        long len = file.length();
        long p = 0;
        if (intAt(0) >>> 8 == 0x494433) { // "ID3"
            p = 10 + ((long) byteAt(6) << 21 | byteAt(7) << 14 | byteAt(8) << 7 | byteAt(9));
        }
        Mp3Header h = new Mp3Header();
        int skipEnd = 0;
        while (p + 4 <= len) {
            int v = intAt(p);
            boolean ok = h.parse(v) && (firstHeader == 0 || Mp3Header.sameStream(firstHeader, v));
            if (ok && firstHeader == 0) {
                // Require a second matching header before trusting the first sync word.
                int n = intAt(p + h.frameBytes);
                ok = p + h.frameBytes + 4 > len || Mp3Header.sameStream(v, n) && new Mp3Header().parse(n);
            }
            if (!ok) { p++; continue; }
            if (firstHeader == 0) {
                firstHeader = v;
                rate = h.sampleRate;
                samplesPerFrame = h.samples();
                long x = p + 4 + (h.crc ? 2 : 0) + h.sideInfoBytes();
                int tag = intAt(x);
                if (tag == 0x58696e67 || tag == 0x496e666f) { // "Xing" / "Info": metadata frame, not audio
                    int flags = intAt(x + 4);
                    long lame = x + 8 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 2) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 100 : 0) + ((flags & 8) != 0 ? 4 : 0);
                    int delays = intAt(lame + 21) >>> 8;
                    if (byteAt(lame) > 0 && delays != 0) {
                        skipStart = (delays >> 12) + 529;
                        skipEnd = Math.max(0, (delays & 0xfff) - 529);
                    }
                    p += h.frameBytes;
                    continue;
                }
            }
            if (p + h.frameBytes > len) break;
            if (frameCount == frames.length) frames = Arrays.copyOf(frames, frameCount * 2);
            frames[frameCount++] = (int) p;
            p += h.frameBytes;
        }
        if (frameCount == 0) throw new IOException("No MP3 audio found");
        totalSamples = Math.max(0, (long) frameCount * samplesPerFrame - skipStart - skipEnd);
        jump(0);
    }

    @Override public int sampleRate() { return rate; }
    @Override public long durationMs() { return totalSamples * 1000 / rate; }

    private void jump(long sample) throws IOException {
        long s = sample + skipStart;
        int target = (int) (s / samplesPerFrame);
        // Start a few frames early to refill the bit reservoir and filter overlap.
        int from = Math.max(0, target - 10);
        decoder.reset();
        nextFrame = from;
        while (nextFrame < target && decodeNext()) { /* warm up */ }
        pcmEnd = 0;
        pcmAt = 0;
        if (decodeNext()) pcmAt = Math.min(pcmEnd, (int) (s - (long) target * samplesPerFrame));
        position = sample;
    }

    private boolean decodeNext() throws IOException {
        if (nextFrame >= frameCount) return false;
        long p = frames[nextFrame++];
        header.parse(intAt(p));
        for (int i = 0; i < header.frameBytes; i++) frameBuf[i] = (byte) byteAt(p + i);
        decoder.decode(header, frameBuf, pcm);
        pcmAt = 0;
        pcmEnd = header.samples();
        return true;
    }

    @Override public int read(float[] out, int want) throws IOException {
        want = (int) Math.min(want, totalSamples - position);
        if (want <= 0) return -1;
        int done = 0;
        while (done < want) {
            if (pcmAt == pcmEnd && !decodeNext()) break;
            int n = Math.min(want - done, pcmEnd - pcmAt);
            System.arraycopy(pcm, pcmAt * 2, out, done * 2, n * 2);
            pcmAt += n;
            done += n;
        }
        position += done;
        return done == 0 ? -1 : done;
    }

    @Override public long seek(long ms) throws IOException {
        long s = Math.max(0, Math.min(totalSamples, ms * rate / 1000));
        jump(s);
        return s * 1000 / rate;
    }

    @Override public void close() throws IOException { file.close(); }
}
