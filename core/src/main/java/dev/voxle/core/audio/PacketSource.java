package dev.voxle.core.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Plays a list of packets: M4A files, and raw AAC streams. */
public final class PacketSource implements PcmSource {
    private final RandomAccessFile file;
    private PacketDecoder decoder;
    private long[] offset;
    private int[] size;
    /** Start of each packet in samples, plus the end. */
    private long[] time;
    private long start, length;
    private byte[] packet = new byte[4096];
    private float[] pcm;
    private int next, have, used;
    /** Samples from the start of the track to the next one to return, and how many to drop before it. */
    private long position, drop;

    private PacketSource(File f) throws IOException { file = new RandomAccessFile(f, "r"); }

    public static PcmSource m4a(File f) throws IOException {
        PacketSource s = new PacketSource(f);
        try {
            Mp4File m = new Mp4File(s.file);
            s.decoder = m.decoder;
            s.offset = m.offset;
            s.size = m.size;
            double k = m.decoder.sampleRate() / (double) m.timescale;
            s.time = m.time;
            if (k != 1) for (int i = 0; i < s.time.length; i++) s.time[i] = Math.round(s.time[i] * k);
            s.start = Math.round(m.start * k);
            s.length = Math.round(m.length * k);
            s.ready();
            return s;
        } catch (IOException | RuntimeException e) { s.file.close(); if (e instanceof IOException) throw (IOException) e; throw new IOException("Damaged M4A file", e); }
    }

    public static PcmSource adts(File f) throws IOException {
        PacketSource s = new PacketSource(f);
        try { s.scan(); s.ready(); return s; }
        catch (IOException | RuntimeException e) { s.file.close(); throw e; }
    }

    private void ready() throws IOException {
        pcm = new float[decoder.maxFrames() * 2];
        seek(0);
    }

    /** Lists the frames of a raw AAC stream, which has no index of its own. */
    private void scan() throws IOException {
        long len = file.length(), p = 0;
        byte[] b = new byte[1 << 16];
        file.readFully(b, 0, (int) Math.min(10, len));
        if (b[0] == 'I' && b[1] == 'D' && b[2] == '3') p = 10 + ((b[6] & 127) << 21 | (b[7] & 127) << 14 | (b[8] & 127) << 7 | b[9] & 127);
        long base = 0;
        int have = 0, count = 0;
        offset = new long[4096];
        size = new int[4096];
        while (p + 7 <= len) {
            if (p < base || p + 9 > base + have) {
                base = p;
                file.seek(p);
                have = 0;
                while (have < b.length) { int r = file.read(b, have, b.length - have); if (r <= 0) break; have += r; }
                if (have < 7) break;
            }
            int i = (int) (p - base);
            int frame = (b[i + 3] & 3) << 11 | (b[i + 4] & 255) << 3 | (b[i + 5] & 255) >> 5, head = (b[i + 1] & 1) != 0 ? 7 : 9;
            if ((b[i] & 255) != 0xff || (b[i + 1] & 0xf6) != 0xf0 || frame <= head || p + frame > len) { p++; continue; }
            int profile = (b[i + 2] >> 6 & 3) + 1, rate = b[i + 2] >> 2 & 15, layout = (b[i + 2] & 1) << 2 | b[i + 3] >> 6 & 3;
            if (decoder == null) {
                if (profile != 2 || rate > 12) throw new IOException("This kind of AAC isn't supported");
                decoder = new AacDecoder(rate, layout);
            }
            if (count == size.length) { offset = java.util.Arrays.copyOf(offset, count * 2); size = java.util.Arrays.copyOf(size, count * 2); }
            offset[count] = p + head;
            size[count++] = frame - head;
            p += frame;
        }
        if (count == 0) throw new IOException("Not an AAC file");
        offset = java.util.Arrays.copyOf(offset, count);
        size = java.util.Arrays.copyOf(size, count);
        time = new long[count + 1];
        for (int i = 0; i <= count; i++) time[i] = i * 1024L;
        length = time[count];
    }

    @Override public int sampleRate() { return decoder.sampleRate(); }
    @Override public long durationMs() { return length * 1000 / decoder.sampleRate(); }

    @Override public int read(float[] out, int want) throws IOException {
        want = (int) Math.min(want, length - position);
        if (want <= 0) return -1;
        while (true) {
            if (used < have && drop > 0) { int n = (int) Math.min(drop, have - used); used += n; drop -= n; }
            if (used < have) break;
            if (next >= size.length) return -1;
            if (packet.length < size[next]) packet = new byte[size[next]];
            file.seek(offset[next]);
            int n = 0, frames = (int) Math.min(decoder.maxFrames(), time[next + 1] - time[next]);
            while (n < size[next]) { int r = file.read(packet, n, size[next] - n); if (r <= 0) return -1; n += r; }
            next++;
            try { have = Math.min(decoder.decode(packet, n, pcm), frames); }
            catch (IOException | RuntimeException damaged) { have = 0; }
            if (have < frames) java.util.Arrays.fill(pcm, have * 2, frames * 2, 0); // a damaged packet becomes a short silence
            have = frames;
            used = 0;
        }
        int n = Math.min(want, have - used);
        System.arraycopy(pcm, used * 2, out, 0, n * 2);
        used += n;
        position += n;
        return n;
    }

    @Override public long seek(long ms) {
        long target = Math.max(0, Math.min(length, ms * decoder.sampleRate() / 1000)), at = start + target;
        int i = java.util.Arrays.binarySearch(time, 0, size.length, at);
        if (i < 0) i = Math.max(0, -i - 2);
        next = Math.max(0, i - decoder.preroll());
        decoder.reset();
        have = used = 0;
        drop = at - time[next];
        position = target;
        return target * 1000 / decoder.sampleRate();
    }

    @Override public void close() throws IOException { file.close(); }
}
