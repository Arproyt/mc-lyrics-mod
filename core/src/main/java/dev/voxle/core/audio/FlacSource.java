package dev.voxle.core.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** FLAC: every bit depth up to 32, any sample rate and channel count, with exact seeking. */
public final class FlacSource implements PcmSource {
    private static final int BUFFER = 1 << 16;
    private static final byte[] CRC8 = new byte[256];
    static {
        for (int i = 0; i < 256; i++) {
            int c = i;
            for (int k = 0; k < 8; k++) c = (c & 0x80) != 0 ? c << 1 ^ 7 : c << 1;
            CRC8[i] = (byte) c;
        }
    }

    private final RandomAccessFile file;
    private int rate, channels, bits, maxBlock;
    private long total, audioStart;
    private long[] seekSample = new long[0], seekOffset = new long[0];

    // Buffered bit input.
    private final byte[] buf = new byte[BUFFER];
    private int at, end;
    private long bufStart;
    private long cache;
    private int cached;

    private int[][] pcm;
    private Downmix mix;
    private float[] frame;
    private float scale;
    private int have, used;
    /** Sample number of the first sample in {@link #pcm}. */
    private long blockStart;
    private long skipTo;

    public FlacSource(File f) throws IOException {
        file = new RandomAccessFile(f, "r");
        try { open(); }
        catch (IOException | RuntimeException e) { file.close(); throw e; }
    }

    private void open() throws IOException {
        long p = 0;
        byte[] h = new byte[10];
        file.readFully(h);
        if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') p = 10 + ((h[6] & 0x7f) << 21 | (h[7] & 0x7f) << 14 | (h[8] & 0x7f) << 7 | h[9] & 0x7f);
        file.seek(p);
        if (file.readInt() != 0x664c6143) throw new IOException("Not a FLAC file");
        boolean last = false;
        while (!last) {
            int b = file.readInt(), type = b >>> 24 & 127, size = b & 0xffffff;
            last = b < 0;
            long next = file.getFilePointer() + size;
            if (type == 0) {
                file.readUnsignedShort();
                maxBlock = file.readUnsignedShort();
                file.skipBytes(6);
                long v = file.readLong();
                rate = (int) (v >>> 44);
                channels = (int) (v >>> 41 & 7) + 1;
                bits = (int) (v >>> 36 & 31) + 1;
                total = v & 0xfffffffffL;
            } else if (type == 3 && size < 4000000) {
                byte[] d = new byte[size];
                file.readFully(d);
                java.nio.ByteBuffer t = java.nio.ByteBuffer.wrap(d);
                int n = size / 18, k = 0;
                long[] s = new long[n], o = new long[n];
                for (int i = 0; i < n; i++) {
                    long a = t.getLong(), q = t.getLong();
                    t.getShort();
                    if (a >= 0 && (k == 0 || a > s[k - 1])) { s[k] = a; o[k++] = q; }
                }
                seekSample = java.util.Arrays.copyOf(s, k);
                seekOffset = java.util.Arrays.copyOf(o, k);
            }
            file.seek(next);
        }
        if (rate < 1 || maxBlock < 16) throw new IOException("Damaged FLAC header");
        audioStart = file.getFilePointer();
        pcm = new int[channels][Math.max(maxBlock, 4608)];
        mix = new Downmix(channels, Downmix.Order.WAVE);
        frame = new float[channels];
        moveTo(audioStart);
    }

    // ---- input ----

    private void moveTo(long offset) throws IOException {
        file.seek(offset);
        bufStart = offset;
        at = end = 0;
        cached = 0;
        cache = 0;
    }

    private int nextByte() throws IOException {
        if (at == end) {
            bufStart += end;
            at = 0;
            end = Math.max(0, file.read(buf, 0, BUFFER));
            if (end == 0) throw new java.io.EOFException();
        }
        return buf[at++] & 255;
    }

    private int read(int n) throws IOException {
        if (n == 0) return 0;
        while (cached < n) { cache = cache << 8 | nextByte(); cached += 8; }
        cached -= n;
        return (int) (cache >>> cached & (1L << n) - 1);
    }

    private int signed(int n) throws IOException { return n == 0 ? 0 : read(n) << 32 - n >> 32 - n; }

    private int unary() throws IOException {
        int n = 0;
        while (true) {
            if (cached == 0) { cache = nextByte(); cached = 8; }
            long left = cache & (1L << cached) - 1;
            if (left == 0) { n += cached; cached = 0; continue; }
            int zeros = cached - (64 - Long.numberOfLeadingZeros(left));
            cached -= zeros + 1;
            return n + zeros;
        }
    }

    // ---- frames ----

    private static final int[] SIZES = {0, 192, 576, 1152, 2304, 4608, 0, 0, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768};
    private static final int[] DEPTHS = {0, 8, 12, 0, 16, 20, 24, 32};

    /** Header fields of a frame found by {@link #header}. */
    private int fSize, fMode, fBits, fLength;
    private long fSample;

    /** Checks for a frame header in {@code b} at {@code p}, including its checksum. */
    private boolean header(byte[] b, int p, int limit) {
        if (p + 16 > limit || (b[p] & 255) != 0xff || (b[p + 1] & 0xfe) != 0xf8) return false;
        boolean variable = (b[p + 1] & 1) != 0;
        int sizeCode = b[p + 2] >> 4 & 15, rateCode = b[p + 2] & 15, mode = b[p + 3] >> 4 & 15, depth = b[p + 3] >> 1 & 7;
        if (sizeCode == 0 || rateCode == 15 || mode > 10 || depth == 3 || (b[p + 3] & 1) != 0) return false;
        int q = p + 4, first = b[q++] & 255;
        long num;
        if (first < 0x80) num = first;
        else {
            int extra = Integer.numberOfLeadingZeros(~(first << 24)) - 1;
            if (extra < 1 || extra > 6) return false;
            num = first & (1 << 6 - extra) - 1;
            for (int i = 0; i < extra; i++) { int c = b[q++] & 255; if ((c & 0xc0) != 0x80) return false; num = num << 6 | c & 63; }
        }
        int size = SIZES[sizeCode];
        if (sizeCode == 6) size = (b[q++] & 255) + 1;
        else if (sizeCode == 7) { size = ((b[q] & 255) << 8 | b[q + 1] & 255) + 1; q += 2; }
        q += rateCode == 12 ? 1 : rateCode == 13 || rateCode == 14 ? 2 : 0;
        if (q >= limit) return false;
        int crc = 0;
        for (int i = p; i < q; i++) crc = CRC8[(crc ^ b[i]) & 255] & 255;
        if (crc != (b[q] & 255)) return false;
        int ch = mode < 8 ? mode + 1 : 2;
        if (ch != channels) return false;
        fSize = size;
        fMode = mode;
        fBits = depth == 0 ? bits : DEPTHS[depth];
        fSample = variable ? num : num * maxBlock;
        fLength = q + 1 - p;
        return true;
    }

    /** Decodes the next frame. False at the end of the file. Damaged data is skipped until the next good frame. */
    private boolean decode() throws IOException {
        while (true) {
            // Frames start on a byte boundary, where the bit cache is empty.
            long pos = bufStart + at - cached / 8;
            if (cached >= 8 || end - at < 32) moveTo(pos);
            cached = 0;
            if (end - at < 32) {
                at = 0;
                int n = 0;
                while (n < BUFFER) { int r = file.read(buf, n, BUFFER - n); if (r <= 0) break; n += r; }
                end = n;
                if (n < 16) return false;
            }
            int p = at;
            while (p + 16 <= end && !header(buf, p, end)) p++;
            if (p + 16 > end) {
                if (end < BUFFER) return false;
                moveTo(bufStart + p);
                continue;
            }
            at = p + fLength;
            if (total > 0 && fSample >= total) return false;
            int size = fSize, mode = fMode, depth = fBits;
            long sample = fSample, resume = bufStart + p + 2;
            if (pcm[0].length < size) pcm = new int[channels][size];
            try {
                for (int c = 0; c < channels; c++) subframe(pcm[c], size, depth + (mode == 8 && c == 1 || mode == 9 && c == 0 || mode == 10 && c == 1 ? 1 : 0));
            } catch (java.io.EOFException e) { return false; }
            catch (IOException e) { moveTo(resume); continue; }
            int[] a = pcm[0], b = channels > 1 ? pcm[1] : a;
            if (mode == 8) for (int i = 0; i < size; i++) b[i] = a[i] - b[i];
            else if (mode == 9) for (int i = 0; i < size; i++) a[i] += b[i];
            else if (mode == 10) for (int i = 0; i < size; i++) { int s = b[i], m = a[i] << 1 | s & 1; a[i] = m + s >> 1; b[i] = m - s >> 1; }
            cached &= ~7; // padding up to the byte boundary
            for (int skip = 2; skip > 0; skip--) if (cached >= 8) cached -= 8; else if (at < end) at++; else { bufStart += end; at = 0; end = Math.max(0, file.read(buf, 0, BUFFER)); if (end > 0) at++; }
            scale = (float) Math.scalb(1.0, 1 - depth);
            blockStart = sample;
            have = size;
            used = 0;
            return true;
        }
    }

    private void subframe(int[] o, int n, int depth) throws IOException {
        if (read(1) != 0) throw new IOException("Damaged FLAC frame");
        int type = read(6), wasted = 0;
        if (read(1) == 1) { wasted = unary() + 1; depth -= wasted; }
        if (depth < 1 || depth > 33) throw new IOException("Damaged FLAC frame");
        if (type == 0) { int v = wide(depth); for (int i = 0; i < n; i++) o[i] = v; }
        else if (type == 1) for (int i = 0; i < n; i++) o[i] = wide(depth);
        else if (type >= 8 && type <= 12) fixed(o, n, type - 8, depth);
        else if (type >= 32) lpc(o, n, type - 31, depth);
        else throw new IOException("Damaged FLAC frame");
        if (wasted > 0) for (int i = 0; i < n; i++) o[i] <<= wasted;
    }

    /** A warm-up sample. The side channel of 32-bit audio has 33 bits; its top bit is lost, which no player can hear. */
    private int wide(int depth) throws IOException { if (depth <= 32) return signed(depth); read(1); return read(32); }

    private void fixed(int[] o, int n, int order, int depth) throws IOException {
        if (order > n) throw new IOException("Damaged FLAC frame");
        for (int i = 0; i < order; i++) o[i] = wide(depth);
        residual(o, n, order);
        switch (order) {
            case 1: for (int i = 1; i < n; i++) o[i] += o[i - 1]; break;
            case 2: for (int i = 2; i < n; i++) o[i] += 2 * o[i - 1] - o[i - 2]; break;
            case 3: for (int i = 3; i < n; i++) o[i] += 3 * (o[i - 1] - o[i - 2]) + o[i - 3]; break;
            case 4: for (int i = 4; i < n; i++) o[i] += 4 * (o[i - 1] + o[i - 3]) - 6 * o[i - 2] - o[i - 4]; break;
            default:
        }
    }

    private final int[] coef = new int[32];

    private void lpc(int[] o, int n, int order, int depth) throws IOException {
        if (order > n) throw new IOException("Damaged FLAC frame");
        for (int i = 0; i < order; i++) o[i] = wide(depth);
        int precision = read(4) + 1, shift = signed(5);
        if (precision == 16 || shift < 0) throw new IOException("Damaged FLAC frame");
        for (int i = 0; i < order; i++) coef[i] = signed(precision);
        residual(o, n, order);
        if (depth + precision + 32 - Integer.numberOfLeadingZeros(order) <= 32) {
            for (int i = order; i < n; i++) {
                int s = 0;
                for (int k = 0, j = i - 1; k < order; k++, j--) s += coef[k] * o[j];
                o[i] += s >> shift;
            }
        } else for (int i = order; i < n; i++) {
            long s = 0;
            for (int k = 0, j = i - 1; k < order; k++, j--) s += (long) coef[k] * o[j];
            o[i] += (int) (s >> shift);
        }
    }

    private void residual(int[] o, int n, int order) throws IOException {
        int method = read(2);
        if (method > 1) throw new IOException("Damaged FLAC frame");
        int width = method == 0 ? 4 : 5, escape = (1 << width) - 1, parts = 1 << read(4);
        int per = n / parts, i = order;
        if (per * parts != n || per < order) throw new IOException("Damaged FLAC frame");
        for (int p = 1; p <= parts; p++) {
            int stop = p * per, k = read(width);
            if (k == escape) { int raw = read(5); while (i < stop) o[i++] = signed(raw); }
            else while (i < stop) {
                int v = unary() << k | read(k);
                o[i++] = v >>> 1 ^ -(v & 1);
            }
        }
    }

    // ---- PcmSource ----

    @Override public int sampleRate() { return rate; }
    @Override public long durationMs() { return total * 1000 / rate; }

    @Override public int read(float[] out, int want) throws IOException {
        while (true) {
            if (used < have && blockStart + used < skipTo) used = (int) Math.min(have, skipTo - blockStart);
            if (used < have) break;
            if (!decode()) return -1;
        }
        int n = Math.min(want, have - used);
        if (channels <= 2) {
            int[] l = pcm[0], r = pcm[channels - 1];
            for (int i = 0; i < n; i++) { out[i * 2] = l[used + i] * scale; out[i * 2 + 1] = r[used + i] * scale; }
        } else for (int i = 0; i < n; i++) {
            for (int c = 0; c < channels; c++) frame[c] = pcm[c][used + i] * scale;
            mix.mix(frame, 0, out, i * 2);
        }
        used += n;
        return n;
    }

    @Override public long seek(long ms) throws IOException {
        long target = Math.max(0, ms * rate / 1000);
        if (total > 0) target = Math.min(target, total);
        long lo = audioStart, hi = file.length();
        for (int i = 0; i < seekSample.length; i++) {
            long o = audioStart + seekOffset[i];
            if (o >= file.length()) break;
            if (seekSample[i] <= target) lo = o; else { hi = Math.min(hi, o); break; }
        }
        // Narrow down by looking for frame headers around the middle.
        byte[] b = new byte[1 << 15];
        while (hi - lo > b.length) {
            long mid = lo + (hi - lo) / 2;
            file.seek(mid);
            int n = 0;
            while (n < b.length) { int r = file.read(b, n, b.length - n); if (r <= 0) break; n += r; }
            int p = 0;
            while (p + 16 <= n && !header(b, p, n)) p++;
            if (p + 16 > n || fSample > target) hi = mid; else lo = mid + p;
        }
        moveTo(lo);
        have = used = 0;
        skipTo = target;
        return target * 1000 / rate;
    }

    @Override public void close() throws IOException { file.close(); }
}
