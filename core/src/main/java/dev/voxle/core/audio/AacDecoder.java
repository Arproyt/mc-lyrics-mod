package dev.voxle.core.audio;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/** AAC Low Complexity, the kind used by M4A files, iTunes and nearly every streaming service. */
final class AacDecoder implements PacketDecoder {
    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
    private static final int[] TNS_LONG = {31, 31, 34, 40, 42, 51, 46, 46, 42, 42, 42, 39, 39}, TNS_SHORT = {9, 9, 10, 14, 14, 14, 14, 14, 14, 14, 14, 14, 14};
    /** Book 0 holds the scale factors, 1 to 11 the spectrum. */
    private static final int[][] FAST = new int[12][], TREE = new int[12][];
    private static final int[][] LONG = new int[13][], SHORT = new int[13][];
    private static final float[] POW43 = new float[8208], GAIN = new float[512];
    private static final float[][] WINDOW_LONG = new float[2][1024], WINDOW_SHORT = new float[2][128];
    private static IOException broken;

    static {
        try (InputStream s = AacDecoder.class.getResourceAsStream("/voxle/aactables.bin"); DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(s))) {
            for (int b = 0; b < 12; b++) {
                int n = b == 0 ? in.readUnsignedByte() : in.readUnsignedShort();
                byte[] len = new byte[n];
                in.readFully(len);
                int[] code = new int[n];
                for (int i = 0; i < n; i++) code[i] = b == 0 ? in.readInt() : in.readUnsignedShort();
                build(b, code, len);
            }
            int[][] t = new int[12][];
            for (int i = 0; i < 12; i++) { t[i] = new int[in.readUnsignedByte()]; for (int k = 0; k < t[i].length; k++) t[i][k] = in.readUnsignedShort(); }
            int[] l = {0, 0, 1, 2, 2, 3, 4, 4, 5, 5, 5, 6, 6}, h = {7, 7, 7, 8, 8, 8, 9, 9, 10, 10, 10, 11, 11};
            for (int i = 0; i < 13; i++) { LONG[i] = t[l[i]]; SHORT[i] = t[h[i]]; }
        } catch (IOException e) { broken = e; }
        for (int i = 0; i < POW43.length; i++) POW43[i] = (float) Math.pow(i, 4 / 3.0);
        for (int i = 0; i < GAIN.length; i++) GAIN[i] = (float) Math.pow(2, (i - 200) / 4.0);
        for (int i = 0; i < 1024; i++) WINDOW_LONG[0][i] = (float) Math.sin(Math.PI / 2048 * (i + 0.5));
        for (int i = 0; i < 128; i++) WINDOW_SHORT[0][i] = (float) Math.sin(Math.PI / 256 * (i + 0.5));
        kaiser(WINDOW_LONG[1], 4);
        kaiser(WINDOW_SHORT[1], 6);
    }

    private static void kaiser(float[] w, double alpha) {
        int n = w.length;
        double[] sum = new double[n + 1];
        double all = 0;
        for (int i = 0; i <= n; i++) {
            double r = 2.0 * i / n - 1, x = Math.PI * alpha * Math.sqrt(1 - r * r) / 2, term = 1, b = 1;
            for (int k = 1; k < 60; k++) { term *= x / k; b += term * term; }
            sum[i] = all += b;
        }
        for (int i = 0; i < n; i++) w[i] = (float) Math.sqrt(sum[i] / all);
    }

    private static void build(int book, int[] code, byte[] len) {
        int[] fast = new int[512], tree = new int[code.length * 2 + 2]; // node pairs: child index, or ~symbol
        int nodes = 1;
        for (int s = 0; s < code.length; s++) {
            int n = 0;
            for (int b = len[s] - 1; b >= 0; b--) {
                int slot = n * 2 + (code[s] >> b & 1);
                if (b == 0) tree[slot] = ~s;
                else { if (tree[slot] == 0) tree[slot] = nodes++; n = tree[slot]; }
            }
            if (len[s] <= 9) for (int i = 0; i < 1 << 9 - len[s]; i++) fast[code[s] << 9 - len[s] | i] = s << 5 | len[s];
        }
        FAST[book] = fast;
        TREE[book] = tree;
    }

    // ---- one channel of one frame ----

    private static final class Channel {
        int globalGain, sequence, shape, maxSfb, windows, groups, bandsPerWindow;
        final int[] groupLength = new int[8];
        int[] offsets;
        final int[] book = new int[128], factor = new int[128];
        final float[] spec = new float[1024], overlap = new float[1024], time = new float[1024];
        int lastShape;
        boolean pulse, tns;
        int pulses, pulseStart;
        final int[] pulseOffset = new int[4], pulseAmp = new int[4];
        final int[] filters = new int[8];
        final int[][] tnsLength = new int[8][4], tnsOrder = new int[8][4];
        final boolean[][] tnsDown = new boolean[8][4];
        final float[][][] tnsCoef = new float[8][4][32];

        void window(Channel o) {
            sequence = o.sequence; shape = o.shape; maxSfb = o.maxSfb; windows = o.windows; groups = o.groups; bandsPerWindow = o.bandsPerWindow; offsets = o.offsets;
            System.arraycopy(o.groupLength, 0, groupLength, 0, 8);
        }
    }

    private final int rateIndex, rate;
    private int channels;
    private Channel[] ch = new Channel[0];
    private Downmix mix;
    private final BitReader in = new BitReader();
    private final Imdct longImdct = new Imdct(2048), shortImdct = new Imdct(256);
    private final float[] block = new float[2048], shortBlock = new float[256], build = new float[2048];
    private final int[] quant = new int[1024];
    private final boolean[] msUsed = new boolean[128];
    private float[] one = new float[8];
    private int random = 1;

    /** {@code config} is the AudioSpecificConfig from the container. */
    AacDecoder(byte[] config) throws IOException {
        BitReader b = new BitReader();
        b.reset(config, 0, config.length);
        int type = object(b), index = b.bits(4), hz = index == 15 ? b.bits(24) : RATES[Math.min(12, index)];
        int layout = b.bits(4);
        if (type == 5 || type == 29) { // high efficiency: the base layer follows
            if (b.bits(4) == 15) b.bits(24);
            type = object(b);
            highEfficiency = true;
        }
        if (type != 2) throw new IOException("This kind of AAC (type " + type + ") isn't supported");
        if (b.bit() == 1) throw new IOException("AAC with 960-sample frames isn't supported");
        if (index == 15) { index = 0; while (index < 11 && hz < (RATES[index] + RATES[index + 1]) / 2) index++; }
        rateIndex = Math.min(12, index);
        rate = hz;
        channels = layout == 7 ? 8 : layout;
        check();
    }

    AacDecoder(int rateIndex, int layout) throws IOException {
        this.rateIndex = Math.min(12, rateIndex);
        rate = RATES[this.rateIndex];
        channels = layout == 7 ? 8 : layout;
        check();
    }

    /** True for HE-AAC, whose upper half of the spectrum this decoder leaves out. */
    boolean highEfficiency;

    private static void check() throws IOException { if (broken != null) throw new IOException("The AAC tables are missing", broken); }
    private static int object(BitReader b) { int t = b.bits(5); return t == 31 ? 32 + b.bits(6) : t; }

    @Override public int sampleRate() { return rate; }
    @Override public int maxFrames() { return 1024; }
    @Override public int preroll() { return 2; }
    @Override public void reset() { for (Channel c : ch) { java.util.Arrays.fill(c.overlap, 0); c.lastShape = 0; } }

    @Override public int decode(byte[] packet, int length, float[] out) throws IOException {
        in.reset(packet, 0, length);
        int n = 0;
        while (true) {
            if (in.pos >= length * 8) break;
            int id = in.bits(3);
            if (id == 7) break;
            if (id == 6) { int c = in.bits(4); if (c == 15) c += in.bits(8) - 1; in.pos += c * 8; continue; }
            int tag = in.bits(4);
            if (id == 0 || id == 3) {
                Channel c = channel(n);
                stream(c, false);
                filter(c);
                synth(c);
                n++;
            } else if (id == 1) {
                Channel l = channel(n), r = channel(n + 1);
                pair(l, r);
                filter(l); filter(r);
                synth(l); synth(r);
                n += 2;
            } else if (id == 4) {
                boolean align = in.bit() == 1;
                int c = in.bits(8);
                if (c == 255) c += in.bits(8);
                if (align) in.pos = in.pos + 7 & ~7;
                in.pos += c * 8;
            } else if (id == 5) program();
            else throw new IOException("Unsupported AAC element");
        }
        if (n == 0) return 0;
        if (mix == null || mix.channels() != n) { mix = new Downmix(n, Downmix.Order.MPEG); one = new float[n]; }
        if (n <= 2) {
            float[] l = ch[0].time, r = ch[n - 1].time;
            for (int i = 0; i < 1024; i++) { out[i * 2] = l[i] / 32768f; out[i * 2 + 1] = r[i] / 32768f; }
        } else for (int i = 0; i < 1024; i++) {
            for (int c = 0; c < n; c++) one[c] = ch[c].time[i] / 32768f;
            mix.mix(one, 0, out, i * 2);
        }
        return 1024;
    }

    private Channel channel(int i) throws IOException {
        if (i >= 16) throw new IOException("Damaged AAC frame");
        if (i >= ch.length) { ch = java.util.Arrays.copyOf(ch, i + 1); for (int k = 0; k <= i; k++) if (ch[k] == null) ch[k] = new Channel(); }
        return ch[i];
    }

    private void program() {
        in.pos += 6;
        int front = in.bits(4), side = in.bits(4), rear = in.bits(4), lfe = in.bits(2), data = in.bits(3), cc = in.bits(4);
        if (in.bit() == 1) in.pos += 4;
        if (in.bit() == 1) in.pos += 4;
        if (in.bit() == 1) in.pos += 3;
        in.pos += 5 * (front + side + rear) + 4 * lfe + 4 * data + 5 * cc;
        in.pos = in.pos + 7 & ~7;
        int c = in.bits(8);
        in.pos += c * 8;
    }

    // ---- parsing ----

    private void pair(Channel l, Channel r) throws IOException {
        boolean common = in.bit() == 1;
        int ms = 0;
        if (common) {
            info(l);
            r.window(l);
            ms = in.bits(2);
            for (int g = 0; g < l.groups; g++) for (int s = 0; s < l.maxSfb; s++) msUsed[g * 16 * (l.windows == 8 ? 1 : 0) + s] = ms == 2 || ms == 1 && in.bit() == 1;
        }
        stream(l, common);
        stream(r, common);
        int w = 0;
        for (int g = 0; g < r.groups; g++) {
            for (int s = 0; s < r.maxSfb; s++) {
                int i = index(r, g, s), rb = r.book[i], lb = i < 128 ? l.book[i] : 0;
                boolean used = common && ms != 0 && msUsed[i];
                float k = 0;
                if (rb >= 14) k = (rb == 15 ? 1 : -1) * (used ? -1 : 1) * (float) Math.pow(0.5, r.factor[i] / 4.0);
                else if (!used || lb >= 13 || rb >= 13) continue;
                for (int x = 0; x < r.groupLength[g]; x++) {
                    int base = (w + x) * 128, a = base + r.offsets[s], b = base + r.offsets[s + 1];
                    if (rb >= 14) for (int q = a; q < b; q++) r.spec[q] = l.spec[q] * k;
                    else for (int q = a; q < b; q++) { float m = l.spec[q], d = r.spec[q]; l.spec[q] = m + d; r.spec[q] = m - d; }
                }
            }
            w += r.groupLength[g];
        }
    }

    private static int index(Channel c, int g, int s) { return c.windows == 8 ? g * 16 + s : s; }

    private void info(Channel c) throws IOException {
        in.bit();
        c.sequence = in.bits(2);
        c.shape = in.bit();
        c.groups = 1;
        c.groupLength[0] = 1;
        if (c.sequence == 2) {
            c.maxSfb = in.bits(4);
            int g = in.bits(7);
            c.windows = 8;
            for (int i = 6; i >= 0; i--) if ((g >> i & 1) != 0) c.groupLength[c.groups - 1]++; else c.groupLength[c.groups++] = 1;
            c.offsets = SHORT[rateIndex];
        } else {
            c.maxSfb = in.bits(6);
            c.windows = 1;
            c.offsets = LONG[rateIndex];
            if (in.bit() == 1) throw new IOException("AAC prediction isn't supported");
        }
        c.bandsPerWindow = c.offsets.length - 1;
        if (c.maxSfb > c.bandsPerWindow) throw new IOException("Damaged AAC frame");
    }

    private int code(int book) throws IOException {
        int peek = in.bits(9), f = FAST[book][peek];
        if (f != 0) { in.pos -= 9 - (f & 31); return f >> 5; }
        in.pos -= 9;
        int[] t = TREE[book];
        int n = 0;
        for (int i = 0; i < 20; i++) {
            n = t[n * 2 + in.bit()];
            if (n < 0) return ~n;
            if (n == 0) break;
        }
        throw new IOException("Damaged AAC frame");
    }

    private void stream(Channel c, boolean common) throws IOException {
        c.globalGain = in.bits(8);
        if (!common) info(c);
        boolean isShort = c.windows == 8;
        int width = isShort ? 3 : 5, escape = (1 << width) - 1;
        for (int g = 0; g < c.groups; g++) for (int s = 0; s < c.maxSfb;) {
            int b = in.bits(4), n = 0, v;
            do { v = in.bits(width); n += v; } while (v == escape && n <= c.maxSfb);
            if (b == 12 || n == 0 || s + n > c.maxSfb) throw new IOException("Damaged AAC frame");
            while (n-- > 0) c.book[index(c, g, s++)] = b;
        }
        int sf = c.globalGain, position = 0, noise = c.globalGain - 90;
        boolean firstNoise = true;
        for (int g = 0; g < c.groups; g++) for (int s = 0; s < c.maxSfb; s++) {
            int i = index(c, g, s), b = c.book[i];
            if (b == 0) c.factor[i] = 0;
            else if (b >= 14) c.factor[i] = position += code(0) - 60;
            else if (b == 13) {
                noise += firstNoise ? in.bits(9) - 256 : code(0) - 60;
                firstNoise = false;
                c.factor[i] = noise;
            } else {
                sf += code(0) - 60;
                if (sf < 0 || sf > 255) throw new IOException("Damaged AAC frame");
                c.factor[i] = sf;
            }
        }
        if (c.pulse = in.bit() == 1) {
            if (isShort) throw new IOException("Damaged AAC frame");
            c.pulses = in.bits(2) + 1;
            c.pulseStart = in.bits(6);
            for (int i = 0; i < c.pulses; i++) { c.pulseOffset[i] = in.bits(5); c.pulseAmp[i] = in.bits(4); }
        }
        if (c.tns = in.bit() == 1) for (int w = 0; w < c.windows; w++) {
            int n = c.filters[w] = in.bits(isShort ? 1 : 2), res = n > 0 ? in.bit() + 3 : 0;
            for (int f = 0; f < n; f++) {
                c.tnsLength[w][f] = in.bits(isShort ? 4 : 6);
                int order = c.tnsOrder[w][f] = in.bits(isShort ? 3 : 5);
                if (order > 20) throw new IOException("Damaged AAC frame");
                if (order == 0) continue;
                c.tnsDown[w][f] = in.bit() == 1;
                int bits = res - in.bit();
                for (int i = 0; i < order; i++) {
                    int q = in.bits(bits);
                    if (q >= 1 << bits - 1) q -= 1 << bits;
                    c.tnsCoef[w][f][i] = (float) Math.sin(q / (((1 << res - 1) + (q >= 0 ? -0.5 : 0.5)) / (Math.PI / 2)));
                }
            }
        }
        if (in.bit() == 1) throw new IOException("AAC gain control isn't supported");
        spectrum(c);
    }

    private void spectrum(Channel c) throws IOException {
        java.util.Arrays.fill(c.spec, 0);
        int first = 0;
        for (int g = 0; g < c.groups; g++) {
            for (int s = 0; s < c.maxSfb; s++) {
                int i = index(c, g, s), b = c.book[i];
                if (b == 0 || b >= 14) continue;
                int lo = c.offsets[s], hi = c.offsets[s + 1];
                for (int x = 0; x < c.groupLength[g]; x++) {
                    int base = (first + x) * 128;
                    if (b == 13) { noise(c.spec, base + lo, base + hi, c.factor[i]); continue; }
                    for (int k = lo; k < hi; k += b < 5 ? 4 : 2) values(b, base + k);
                    if (c.pulse) pulse(c, lo, hi);
                    float gain = GAIN[c.factor[i] + 100];
                    for (int k = base + lo; k < base + hi; k++) { int q = quant[k]; if (q != 0) c.spec[k] = q > 0 ? POW43[q] * gain : -POW43[-q] * gain; }
                }
            }
            first += c.groupLength[g];
        }
    }

    /** Adds the pulses that fall into one band. */
    private void pulse(Channel c, int lo, int hi) throws IOException {
        if (c.pulseStart >= c.bandsPerWindow) throw new IOException("Damaged AAC frame");
        int k = c.offsets[c.pulseStart];
        for (int i = 0; i < c.pulses; i++) {
            k += c.pulseOffset[i];
            if (k >= lo && k < hi) quant[k] += quant[k] > 0 ? c.pulseAmp[i] : -c.pulseAmp[i];
        }
    }

    private void values(int b, int at) throws IOException {
        int s = code(b);
        if (b < 5) {
            int d = b < 3 ? 1 : 0;
            quant[at] = s / 27 - d;
            quant[at + 1] = s / 9 % 3 - d;
            quant[at + 2] = s / 3 % 3 - d;
            quant[at + 3] = s % 3 - d;
            if (b > 2) for (int i = 0; i < 4; i++) if (quant[at + i] != 0 && in.bit() == 1) quant[at + i] = -quant[at + i];
            return;
        }
        int m = b < 7 ? 9 : b < 9 ? 8 : b < 11 ? 13 : 17, y = s / m, z = s % m;
        if (b < 7) { quant[at] = y - 4; quant[at + 1] = z - 4; return; }
        boolean ny = y != 0 && in.bit() == 1, nz = z != 0 && in.bit() == 1;
        if (b == 11) { if (y == 16) y = escape(); if (z == 16) z = escape(); }
        quant[at] = ny ? -y : y;
        quant[at + 1] = nz ? -z : z;
    }

    private int escape() throws IOException {
        int n = 4;
        while (in.bit() == 1) if (++n > 12) throw new IOException("Damaged AAC frame");
        return in.bits(n) + (1 << n);
    }

    private void noise(float[] spec, int lo, int hi, int factor) {
        float energy = 0;
        for (int k = lo; k < hi; k++) {
            random = random * 1664525 + 1013904223;
            spec[k] = random;
            energy += spec[k] * spec[k];
        }
        float g = (float) (Math.pow(2, factor / 4.0) / Math.sqrt(energy));
        for (int k = lo; k < hi; k++) spec[k] *= g;
    }

    // ---- synthesis ----

    private final float[] lpc = new float[33], tmp = new float[33];

    /** Temporal noise shaping: an all-pole filter across frequency. */
    private void filter(Channel c) {
        if (!c.tns) return;
        int max = Math.min(c.maxSfb, (c.windows == 8 ? TNS_SHORT : TNS_LONG)[rateIndex]);
        for (int w = 0; w < c.windows; w++) {
            int bottom = c.bandsPerWindow;
            for (int f = 0; f < c.filters[w]; f++) {
                int top = bottom, order = c.tnsOrder[w][f];
                bottom = Math.max(0, top - c.tnsLength[w][f]);
                if (order == 0) continue;
                lpc[0] = 1;
                for (int m = 1; m <= order; m++) {
                    float k = c.tnsCoef[w][f][m - 1];
                    for (int i = 1; i < m; i++) tmp[i] = lpc[i] + k * lpc[m - i];
                    System.arraycopy(tmp, 1, lpc, 1, m - 1);
                    lpc[m] = k;
                }
                int start = c.offsets[Math.min(bottom, max)], end = c.offsets[Math.min(top, max)], size = end - start;
                int step = c.tnsDown[w][f] ? -1 : 1, at = w * 128 + (step < 0 ? end - 1 : start);
                for (int m = 0; m < size; m++, at += step) {
                    float v = c.spec[at];
                    for (int i = 1; i <= Math.min(m, order); i++) v -= c.spec[at - i * step] * lpc[i];
                    c.spec[at] = v;
                }
            }
        }
    }

    private void synth(Channel c) {
        float[] prevLong = WINDOW_LONG[c.lastShape], prevShort = WINDOW_SHORT[c.lastShape], nowLong = WINDOW_LONG[c.shape], nowShort = WINDOW_SHORT[c.shape];
        float[] b = block;
        if (c.sequence == 2) {
            java.util.Arrays.fill(build, 0);
            for (int w = 0; w < 8; w++) {
                shortImdct.transform(c.spec, w * 128, shortBlock);
                float[] rise = w == 0 ? prevShort : nowShort;
                int at = 448 + w * 128;
                for (int i = 0; i < 128; i++) { build[at + i] += shortBlock[i] * rise[i]; build[at + 128 + i] += shortBlock[128 + i] * nowShort[127 - i]; }
            }
            b = build;
        } else {
            longImdct.transform(c.spec, 0, b);
            if (c.sequence == 3) {
                for (int i = 0; i < 448; i++) b[i] = 0;
                for (int i = 0; i < 128; i++) b[448 + i] *= prevShort[i];
            } else for (int i = 0; i < 1024; i++) b[i] *= prevLong[i];
            if (c.sequence == 1) {
                for (int i = 0; i < 128; i++) b[1472 + i] *= nowShort[127 - i];
                for (int i = 1600; i < 2048; i++) b[i] = 0;
            } else for (int i = 0; i < 1024; i++) b[1024 + i] *= nowLong[1023 - i];
        }
        for (int i = 0; i < 1024; i++) { c.time[i] = b[i] + c.overlap[i]; c.overlap[i] = b[1024 + i]; }
        c.lastShape = c.shape;
    }
}
