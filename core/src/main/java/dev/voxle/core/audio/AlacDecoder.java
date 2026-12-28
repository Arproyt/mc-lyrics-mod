package dev.voxle.core.audio;

import java.io.IOException;

/** Apple Lossless. */
final class AlacDecoder implements PacketDecoder {
    private final int frameLength, depth, tuneMult, tuneHistory, tuneLimit, channels, rate;
    private final BitReader in = new BitReader();
    private final int[][] pcm;
    private final int[] residual, low;
    private final float[] one;
    private final Downmix mix;

    /** {@code c} holds the 24-byte ALACSpecificConfig at {@code o}. */
    AlacDecoder(byte[] c, int o) throws IOException {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(c, o, c.length - o);
        frameLength = b.getInt();
        b.get();
        depth = b.get();
        tuneMult = b.get() & 255;
        tuneHistory = b.get() & 255;
        tuneLimit = b.get() & 255;
        channels = b.get();
        b.getShort();
        b.getInt();
        b.getInt();
        rate = b.getInt();
        if (frameLength < 1 || frameLength > 1 << 16 || channels < 1 || channels > 8 || rate < 1 || depth != 16 && depth != 20 && depth != 24 && depth != 32) throw new IOException("Unsupported Apple Lossless file");
        pcm = new int[channels][frameLength];
        residual = new int[frameLength];
        low = new int[frameLength * 2];
        one = new float[channels];
        mix = new Downmix(channels, Downmix.Order.MPEG);
    }

    @Override public int sampleRate() { return rate; }
    @Override public int maxFrames() { return frameLength; }
    @Override public int preroll() { return 0; }
    @Override public void reset() {}

    @Override public int decode(byte[] packet, int length, float[] out) throws IOException {
        in.reset(packet, 0, length);
        int c = 0, n = 0;
        while (in.pos < length * 8 && c < channels) {
            int id = in.bits(3);
            if (id == 7) break;
            if (id == 6) { int k = in.bits(4); if (k == 15) k += in.bits(8) - 1; in.pos += k * 8; continue; }
            in.bits(4);
            if (id == 4) { boolean a = in.bit() == 1; int k = in.bits(8); if (k == 255) k += in.bits(8); if (a) in.pos = in.pos + 7 & ~7; in.pos += k * 8; continue; }
            if (id != 0 && id != 1 && id != 3 || id == 1 && c + 2 > channels) throw new IOException("Damaged Apple Lossless packet");
            n = element(c, id == 1 ? 2 : 1);
            c += id == 1 ? 2 : 1;
        }
        float s = (float) Math.scalb(1.0, 1 - depth);
        if (channels <= 2) { int[] l = pcm[0], r = pcm[channels - 1]; for (int i = 0; i < n; i++) { out[i * 2] = l[i] * s; out[i * 2 + 1] = r[i] * s; } }
        else for (int i = 0; i < n; i++) { for (int k = 0; k < channels; k++) one[k] = pcm[k][i] * s; mix.mix(one, 0, out, i * 2); }
        return n;
    }

    private final int[][] coef = new int[2][32];

    private int element(int first, int count) throws IOException {
        in.bits(12);
        boolean partial = in.bit() == 1;
        int extra = in.bits(2) * 8;
        boolean raw = in.bit() == 1;
        int n = partial ? in.bits(32) : frameLength;
        if (n < 0 || n > frameLength) throw new IOException("Damaged Apple Lossless packet");
        if (raw) {
            for (int i = 0; i < n; i++) for (int c = 0; c < count; c++) pcm[first + c][i] = in.bits(depth) << 32 - depth >> 32 - depth;
            return n;
        }
        int bits = depth - extra + count - 1, mixShift = in.bits(8), mixWeight = (byte) in.bits(8);
        int[] mode = new int[2], shift = new int[2], factor = new int[2], order = new int[2];
        for (int c = 0; c < count; c++) {
            mode[c] = in.bits(4);
            shift[c] = in.bits(4);
            factor[c] = in.bits(3);
            order[c] = in.bits(5);
            for (int i = 0; i < order[c]; i++) coef[c][i] = (short) in.bits(16);
        }
        if (extra > 0) for (int i = 0; i < n * count; i++) low[i] = in.bits(extra);
        for (int c = 0; c < count; c++) {
            entropy(n, bits, tuneMult * factor[c] / 4);
            if (mode[c] != 0) predict(residual, residual, n, null, 31, bits, 0);
            predict(residual, pcm[first + c], n, coef[c], order[c], bits, shift[c]);
        }
        if (count == 2 && mixWeight != 0) {
            int[] a = pcm[first], b = pcm[first + 1];
            for (int i = 0; i < n; i++) { int l = a[i] + b[i] - (mixWeight * b[i] >> mixShift); b[i] = l - b[i]; a[i] = l; }
        }
        if (extra > 0) for (int c = 0; c < count; c++) { int[] p = pcm[first + c]; for (int i = 0; i < n; i++) p[i] = p[i] << extra | low[i * count + c]; }
        return n;
    }

    private int number(int k, int m, int width) {
        int ones = 0;
        while (ones < 9 && in.bit() == 1) ones++;
        if (ones == 9) return in.bits(width);
        int v = in.bits(k);
        if (v < 2) { in.pos--; return ones * m; }
        return ones * m + v - 1;
    }

    /** Adaptive Golomb coding. */
    private void entropy(int n, int width, int mult) throws IOException {
        int mean = tuneHistory, zero = 0, limit = (1 << tuneLimit) - 1;
        for (int c = 0; c < n;) {
            int k = Math.min(31 - Integer.numberOfLeadingZeros((mean >> 9) + 3), tuneLimit);
            int v = number(k, (1 << k) - 1, width), code = v + zero;
            residual[c++] = (code + 1 >>> 1) * ((code & 1) != 0 ? -1 : 1);
            mean = mult * code + mean - (mult * mean >> 9);
            if (Integer.compareUnsigned(v, 65535) > 0) mean = 65535;
            zero = 0;
            if (mean << 2 < 512 && c < n) {
                zero = 1;
                k = Integer.numberOfLeadingZeros(mean) - 24 + (mean + 16 >> 6);
                int run = number(k, (1 << k) - 1 & limit, 16);
                if (c + run > n) throw new IOException("Damaged Apple Lossless packet");
                java.util.Arrays.fill(residual, c, c + run, 0);
                c += run;
                if (run >= 65535) zero = 0;
                mean = 0;
            }
        }
    }

    private static void predict(int[] in, int[] out, int n, int[] coef, int order, int bits, int shift) {
        int s = 32 - bits;
        if (n == 0) return;
        out[0] = in[0];
        if (order == 0) { if (in != out) System.arraycopy(in, 0, out, 0, n); return; }
        if (order == 31) { for (int i = 1; i < n; i++) out[i] = in[i] + out[i - 1] << s >> s; return; }
        for (int i = 1; i <= order && i < n; i++) out[i] = in[i] + out[i - 1] << s >> s;
        int half = shift > 0 ? 1 << shift - 1 : 0;
        for (int j = order + 1; j < n; j++) {
            int top = out[j - order - 1], sum = 0, e = in[j];
            for (int k = 0; k < order; k++) sum += coef[k] * (out[j - 1 - k] - top);
            out[j] = e + top + (sum + half >> shift) << s >> s;
            if (e > 0) for (int k = order - 1; k >= 0 && e > 0; k--) {
                int d = top - out[j - 1 - k], g = Integer.signum(d);
                coef[k] = (short) (coef[k] - g);
                e -= (order - k) * (g * d >> shift);
            } else if (e < 0) for (int k = order - 1; k >= 0 && e < 0; k--) {
                int d = top - out[j - 1 - k], g = -Integer.signum(d);
                coef[k] = (short) (coef[k] - g);
                e -= (order - k) * (g * d >> shift);
            }
        }
    }
}
