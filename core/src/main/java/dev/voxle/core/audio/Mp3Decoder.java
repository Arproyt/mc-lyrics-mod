package dev.voxle.core.audio;

import java.util.Arrays;

/**
 * MPEG-1/2/2.5 Layer III frame decoder, written from the ISO specification.
 * Feed whole frames in order; output is interleaved stereo.
 */
final class Mp3Decoder {
    private static final float[] CS = new float[8];
    private static final float[] CA = new float[8];
    private static final float[][] COS36 = new float[36][18];
    private static final float[][] COS12 = new float[12][6];
    private static final float[][] IMDCT_WINDOW = new float[4][36];
    private static final float[][] SYNTH_COS = new float[64][32];

    static {
        double[] c = {-0.6, -0.535, -0.33, -0.185, -0.095, -0.041, -0.0142, -0.0037};
        for (int i = 0; i < 8; i++) {
            double s = Math.sqrt(1 + c[i] * c[i]);
            CS[i] = (float) (1 / s);
            CA[i] = (float) (c[i] / s);
        }
        for (int i = 0; i < 36; i++) for (int k = 0; k < 18; k++) COS36[i][k] = (float) Math.cos(Math.PI / 72 * (2 * i + 19) * (2 * k + 1));
        for (int i = 0; i < 12; i++) for (int k = 0; k < 6; k++) COS12[i][k] = (float) Math.cos(Math.PI / 24 * (2 * i + 7) * (2 * k + 1));
        for (int i = 0; i < 36; i++) {
            float longSine = (float) Math.sin(Math.PI / 36 * (i + 0.5));
            IMDCT_WINDOW[0][i] = longSine;
            float start = i < 18 ? longSine : i < 24 ? 1 : i < 30 ? (float) Math.sin(Math.PI / 12 * (i - 18 + 0.5)) : 0;
            IMDCT_WINDOW[1][i] = start;
            IMDCT_WINDOW[3][35 - i] = start;
            if (i < 12) IMDCT_WINDOW[2][i] = (float) Math.sin(Math.PI / 12 * (i + 0.5));
        }
        for (int i = 0; i < 64; i++) for (int k = 0; k < 32; k++) SYNTH_COS[i][k] = (float) Math.cos(Math.PI / 64 * (16 + i) * (2 * k + 1));
    }

    private static final class Granule {
        int bits, bigValues, globalGain, scalefacCompress, blockType, region0, region1;
        boolean mixed, preflag, scale1, count1B;
        final int[] table = new int[3];
        final int[] subblockGain = new int[3];
        final int[] sfLong = new int[23];
        final int[][] sfShort = new int[13][3];
        /** One past the last non-zero coefficient. */
        int nonZero;

        void copyLong(Granule from, int a, int b) { System.arraycopy(from.sfLong, a, sfLong, a, b - a); }
    }

    private final Granule[][] gr = {{new Granule(), new Granule()}, {new Granule(), new Granule()}};
    private final BitReader side = new BitReader();
    private final BitReader main = new BitReader();
    private final byte[] reservoir = new byte[8192];
    private int reservoirLen;
    private final float[][] xr = new float[2][576];
    private final float[] tmp = new float[576];
    private final float[][][] overlap = new float[2][32][18];
    private final float[][] synthV = new float[2][1024];
    private final int[] synthPos = new int[2];
    private final float[] raw = new float[36];
    private final float[] sub = new float[32];

    void reset() {
        reservoirLen = 0;
        for (int c = 0; c < 2; c++) {
            for (float[] o : overlap[c]) Arrays.fill(o, 0);
            Arrays.fill(synthV[c], 0);
            synthPos[c] = 0;
        }
    }

    /** Decodes one frame into {@code out} (stereo, {@code h.samples()} frames). Missing reservoir data yields silence. */
    void decode(Mp3Header h, byte[] frame, float[] out) {
        int off = 4 + (h.crc ? 2 : 0);
        side.reset(frame, off, h.frameBytes);
        int granules = h.mpeg1 ? 2 : 1;
        int mainBegin = side.bits(h.mpeg1 ? 9 : 8);
        side.bits(h.mpeg1 ? (h.channels == 1 ? 5 : 3) : (h.channels == 1 ? 1 : 2));
        int[] scfsi = new int[2];
        if (h.mpeg1) for (int c = 0; c < h.channels; c++) scfsi[c] = side.bits(4);
        for (int g = 0; g < granules; g++) for (int c = 0; c < h.channels; c++) readSide(h, gr[g][c]);

        int dataStart = off + h.sideInfoBytes();
        int len = Math.max(0, h.frameBytes - dataStart);
        boolean usable = mainBegin <= reservoirLen;
        int keep = usable ? mainBegin : Math.min(reservoirLen, 511);
        System.arraycopy(reservoir, reservoirLen - keep, reservoir, 0, keep);
        System.arraycopy(frame, dataStart, reservoir, keep, len);
        reservoirLen = keep + len;
        Arrays.fill(out, 0, h.samples() * 2, 0);
        if (!usable) return;

        main.reset(reservoir, 0, reservoirLen);
        for (int g = 0; g < granules; g++) {
            for (int c = 0; c < h.channels; c++) {
                Granule q = gr[g][c];
                int start = main.pos;
                if (h.mpeg1) scalefactors1(q, g == 1 ? gr[0][c] : null, scfsi[c]);
                else scalefactors2(q, h.intensity && c == 1);
                huffman(h, q, xr[c], start + q.bits);
                main.pos = start + q.bits;
                dequantize(h, q, xr[c]);
            }
            if (h.channels == 2 && (h.midSide || h.intensity)) stereo(h, gr[g][1]);
            for (int c = 0; c < h.channels; c++) {
                Granule q = gr[g][c];
                if (q.blockType == 2) reorder(h, q, xr[c]);
                antialias(q, xr[c]);
                hybridAndSynth(q, c, out, g * 576 * 2 + c);
            }
            if (h.channels == 1) for (int i = g * 1152; i < (g + 1) * 1152; i += 2) out[i + 1] = out[i];
        }
    }

    private void readSide(Mp3Header h, Granule q) {
        q.bits = side.bits(12);
        q.bigValues = Math.min(288, side.bits(9));
        q.globalGain = side.bits(8);
        q.scalefacCompress = side.bits(h.mpeg1 ? 4 : 9);
        q.mixed = false;
        q.blockType = 0;
        int[] bands = Mp3Tables.LONG[h.rateIndex];
        if (side.bit() == 1) {
            q.blockType = side.bits(2);
            q.mixed = side.bit() == 1;
            q.table[0] = side.bits(5);
            q.table[1] = side.bits(5);
            q.table[2] = 0;
            for (int i = 0; i < 3; i++) q.subblockGain[i] = side.bits(3);
            // Region 0 covers three short bands or eight long bands; region 1 takes the rest.
            q.region0 = q.blockType == 2 && !q.mixed ? 3 * Mp3Tables.SHORT[h.rateIndex][3] : bands[8];
            q.region1 = 576;
        } else {
            for (int i = 0; i < 3; i++) q.table[i] = side.bits(5);
            int r0 = side.bits(4) + 1;
            int r1 = r0 + side.bits(3) + 1;
            q.region0 = bands[Math.min(22, r0)];
            q.region1 = bands[Math.min(22, r1)];
            Arrays.fill(q.subblockGain, 0);
        }
        q.preflag = h.mpeg1 && side.bit() == 1;
        q.scale1 = side.bit() == 1;
        q.count1B = side.bit() == 1;
    }

    private void scalefactors1(Granule q, Granule prev, int scfsi) {
        int s1 = Mp3Tables.SLEN1[q.scalefacCompress];
        int s2 = Mp3Tables.SLEN2[q.scalefacCompress];
        if (q.blockType == 2) {
            int first = 0;
            if (q.mixed) {
                for (int i = 0; i < 8; i++) q.sfLong[i] = main.bits(s1);
                first = 3;
            }
            for (int i = first; i < 12; i++) for (int w = 0; w < 3; w++) q.sfShort[i][w] = main.bits(i < 6 ? s1 : s2);
            Arrays.fill(q.sfShort[12], 0);
            return;
        }
        int[] edge = {0, 6, 11, 16, 21};
        for (int b = 0; b < 4; b++) {
            if (prev != null && (scfsi & (8 >> b)) != 0) { q.copyLong(prev, edge[b], edge[b + 1]); continue; }
            for (int i = edge[b]; i < edge[b + 1]; i++) q.sfLong[i] = main.bits(b < 2 ? s1 : s2);
        }
        q.sfLong[21] = q.sfLong[22] = 0;
    }

    private void scalefactors2(Granule q, boolean intensityRight) {
        int s = q.scalefacCompress;
        int[] slen;
        int scheme;
        if (!intensityRight) {
            if (s < 400) { slen = new int[] {(s >> 4) / 5, (s >> 4) % 5, (s & 15) >> 2, s & 3}; scheme = 0; }
            else if (s < 500) { s -= 400; slen = new int[] {(s >> 2) / 5, (s >> 2) % 5, s & 3, 0}; scheme = 1; }
            else { s -= 500; slen = new int[] {s / 3, s % 3, 0, 0}; scheme = 2; q.preflag = true; }
        } else {
            s >>= 1;
            if (s < 180) { slen = new int[] {s / 36, (s % 36) / 6, s % 6, 0}; scheme = 3; }
            else if (s < 244) { s -= 180; slen = new int[] {(s & 63) >> 4, (s & 15) >> 2, s & 3, 0}; scheme = 4; }
            else { s -= 244; slen = new int[] {s / 3, s % 3, 0, 0}; scheme = 5; }
        }
        boolean isShort = q.blockType == 2;
        int[] counts = Mp3Tables.LSF_BANDS[scheme][isShort ? (q.mixed ? 2 : 1) : 0];
        int longCount = isShort ? (q.mixed ? 6 : 0) : 21;
        int n = 0;
        Arrays.fill(q.sfLong, 0);
        for (int[] row : q.sfShort) Arrays.fill(row, 0);
        for (int g = 0; g < 4; g++) {
            // An intensity position equal to the maximum value means "not intensity coded".
            for (int i = 0; i < counts[g]; i++, n++) {
                int v = main.bits(slen[g]);
                if (intensityRight && v == (1 << slen[g]) - 1) v = -1;
                if (n < longCount) q.sfLong[n] = v;
                else {
                    int k = n - longCount + (q.mixed ? 9 : 0);
                    if (k < 36) q.sfShort[k / 3][k % 3] = v;
                }
            }
        }
    }

    private int symbol(int[] tree) {
        int node = 0;
        for (int guard = 0; guard < 32; guard++) {
            node = tree[node * 2 + main.bit()];
            if (node < 0) return ~node;
        }
        return 0;
    }

    private void huffman(Mp3Header h, Granule q, float[] x, int end) {
        int i = 0;
        int big = q.bigValues * 2;
        while (i < big && main.pos < end) {
            int t = q.table[i < q.region0 ? 0 : i < q.region1 ? 1 : 2];
            int[] tree = Mp3Tables.TREES[t];
            if (tree == null) { x[i++] = 0; x[i++] = 0; continue; }
            int sym = symbol(tree);
            x[i++] = value(sym >> 4, Mp3Tables.LINBITS[t]);
            x[i++] = value(sym & 15, Mp3Tables.LINBITS[t]);
        }
        int[] quad = Mp3Tables.TREES[q.count1B ? 33 : 32];
        while (i <= 572 && main.pos < end) {
            int sym = symbol(quad);
            float a = sign((sym >> 3) & 1), b = sign((sym >> 2) & 1), c = sign((sym >> 1) & 1), d = sign(sym & 1);
            if (main.pos > end) break; // ran into the next granule: discard
            x[i++] = a; x[i++] = b; x[i++] = c; x[i++] = d;
        }
        Arrays.fill(x, i, 576, 0);
        while (i > 0 && x[i - 1] == 0) i--;
        q.nonZero = i;
    }

    private float value(int v, int linbits) {
        if (v == 15 && linbits > 0) v += main.bits(linbits);
        if (v == 0) return 0;
        return main.bit() == 1 ? -Mp3Tables.POW43[v] : Mp3Tables.POW43[v];
    }

    private float sign(int v) { return v == 0 ? 0 : main.bit() == 1 ? -1 : 1; }

    private static float pow2(double e) { return (float) Math.pow(2, e); }

    private void dequantize(Mp3Header h, Granule q, float[] x) {
        double base = (q.globalGain - 210) / 4.0;
        double mult = q.scale1 ? 1 : 0.5;
        int[] lb = Mp3Tables.LONG[h.rateIndex];
        int longEnd = q.blockType == 2 ? (q.mixed ? 36 : 0) : 576;
        for (int b = 0; b < 22 && lb[b] < longEnd && lb[b] < q.nonZero; b++) {
            int sf = Math.max(0, q.sfLong[b]) + (q.preflag ? Mp3Tables.PRETAB[b] : 0);
            float gain = pow2(base - mult * sf);
            for (int i = lb[b]; i < Math.min(lb[b + 1], longEnd); i++) x[i] *= gain;
        }
        if (q.blockType != 2) return;
        int[] sb = Mp3Tables.SHORT[h.rateIndex];
        for (int b = q.mixed ? 3 : 0; b < 13; b++) {
            int width = sb[b + 1] - sb[b];
            for (int w = 0; w < 3; w++) {
                float gain = pow2(base - 2 * q.subblockGain[w] - mult * Math.max(0, q.sfShort[b][w]));
                int s = sb[b] * 3 + w * width;
                for (int i = s; i < s + width; i++) x[i] *= gain;
            }
        }
    }

    private void stereo(Mp3Header h, Granule right) {
        float[] l = xr[0], r = xr[1];
        int bound = 576;
        if (h.intensity) bound = intensityStereo(h, right, l, r);
        if (!h.midSide) return;
        float k = (float) Math.sqrt(0.5);
        for (int i = 0; i < 576; i++) {
            if (i >= bound && done[i]) continue;
            float m = l[i], s = r[i];
            l[i] = (m + s) * k;
            r[i] = (m - s) * k;
        }
    }

    private final boolean[] done = new boolean[576];

    /** Applies intensity stereo above the right channel's last non-zero band; marks handled lines in {@link #done}. */
    private int intensityStereo(Mp3Header h, Granule q, float[] l, float[] r) {
        Arrays.fill(done, false);
        int first = 576;
        if (q.blockType != 2) {
            int[] lb = Mp3Tables.LONG[h.rateIndex];
            for (int b = 0; b < 22; b++) {
                if (lb[b] < q.nonZero) continue;
                int pos = q.sfLong[b == 21 ? 20 : b];
                if (applyIntensity(h, q, pos, lb[b], lb[b + 1], l, r)) first = Math.min(first, lb[b]);
            }
            return first;
        }
        int[] sb = Mp3Tables.SHORT[h.rateIndex];
        for (int w = 0; w < 3; w++) {
            for (int b = 12; b >= (q.mixed ? 3 : 0); b--) {
                int width = sb[b + 1] - sb[b];
                int s = sb[b] * 3 + w * width;
                boolean zero = true;
                for (int i = s; i < s + width && zero; i++) zero = r[i] == 0;
                if (!zero) break;
                if (applyIntensity(h, q, q.sfShort[b == 12 ? 11 : b][w], s, s + width, l, r)) first = Math.min(first, s);
            }
        }
        return first;
    }

    private boolean applyIntensity(Mp3Header h, Granule q, int pos, int from, int to, float[] l, float[] r) {
        float kl, kr;
        if (h.mpeg1) {
            if (pos < 0 || pos >= 7) return false;
            double t = Math.tan(pos * Math.PI / 12);
            kl = pos == 6 ? 1 : (float) (t / (1 + t));
            kr = pos == 6 ? 0 : (float) (1 / (1 + t));
        } else {
            if (pos < 0) return false;
            double io = (q.scalefacCompress & 1) == 1 ? Math.sqrt(0.5) : Math.pow(2, -0.25);
            float f = (float) Math.pow(io, (pos + 1) / 2);
            kl = (pos & 1) == 1 ? f : 1;
            kr = pos == 0 || (pos & 1) == 1 ? 1 : f;
        }
        for (int i = from; i < to; i++) {
            float v = l[i];
            l[i] = v * kl;
            r[i] = v * kr;
            done[i] = true;
        }
        return true;
    }

    private void reorder(Mp3Header h, Granule q, float[] x) {
        int[] sb = Mp3Tables.SHORT[h.rateIndex];
        for (int b = q.mixed ? 3 : 0; b < 13; b++) {
            int start = sb[b] * 3;
            int width = sb[b + 1] - sb[b];
            for (int w = 0; w < 3; w++) for (int i = 0; i < width; i++) tmp[start + i * 3 + w] = x[start + w * width + i];
            System.arraycopy(tmp, start, x, start, width * 3);
        }
    }

    private static void antialias(Granule q, float[] x) {
        int bounds = q.blockType == 2 ? (q.mixed ? 1 : 0) : 31;
        for (int sb = 1; sb <= bounds; sb++) {
            for (int i = 0; i < 8; i++) {
                int u = sb * 18 - 1 - i, d = sb * 18 + i;
                float a = x[u], b = x[d];
                x[u] = a * CS[i] - b * CA[i];
                x[d] = b * CS[i] + a * CA[i];
            }
        }
    }

    private void hybridAndSynth(Granule q, int ch, float[] out, int o) {
        float[] x = xr[ch];
        for (int sb = 0; sb < 32; sb++) {
            int type = q.mixed && sb < 2 ? 0 : q.blockType;
            int s = sb * 18;
            float[] ov = overlap[ch][sb];
            boolean silent = true;
            for (int i = s; i < s + 18 && silent; i++) silent = x[i] == 0;
            if (silent) Arrays.fill(raw, 0);
            else if (type == 2) {
                Arrays.fill(raw, 0);
                for (int w = 0; w < 3; w++) for (int i = 0; i < 12; i++) {
                    float v = 0;
                    for (int k = 0; k < 6; k++) v += x[s + k * 3 + w] * COS12[i][k];
                    raw[6 + w * 6 + i] += v * IMDCT_WINDOW[2][i];
                }
            } else {
                float[] win = IMDCT_WINDOW[type];
                for (int i = 0; i < 36; i++) {
                    float v = 0;
                    float[] c = COS36[i];
                    for (int k = 0; k < 18; k++) v += x[s + k] * c[k];
                    raw[i] = v * win[i];
                }
            }
            for (int i = 0; i < 18; i++) {
                float v = raw[i] + ov[i];
                ov[i] = raw[i + 18];
                x[s + i] = (sb & i & 1) == 1 ? -v : v;
            }
        }
        float[] v = synthV[ch];
        for (int t = 0; t < 18; t++) {
            for (int sb = 0; sb < 32; sb++) sub[sb] = x[sb * 18 + t];
            int p = synthPos[ch] = (synthPos[ch] - 64) & 1023;
            for (int i = 0; i < 64; i++) {
                float a = 0;
                float[] c = SYNTH_COS[i];
                for (int k = 0; k < 32; k++) a += c[k] * sub[k];
                v[p + i] = a;
            }
            for (int j = 0; j < 32; j++) {
                float a = 0;
                for (int i = 0; i < 8; i++) {
                    a += v[(p + i * 128 + j) & 1023] * Mp3Tables.WINDOW[i * 64 + j];
                    a += v[(p + i * 128 + 96 + j) & 1023] * Mp3Tables.WINDOW[i * 64 + 32 + j];
                }
                out[o + (t * 32 + j) * 2] = a;
            }
        }
    }
}
