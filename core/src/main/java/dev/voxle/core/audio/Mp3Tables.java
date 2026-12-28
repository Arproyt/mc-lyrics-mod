package dev.voxle.core.audio;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/** Constant tables from ISO/IEC 11172-3 and 13818-3, loaded from {@code mp3tables.bin}. */
final class Mp3Tables {
    static final int[] KBPS_V1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    static final int[] KBPS_V2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
    static final int[] RATES = {44100, 48000, 32000};

    /** Scale factor band widths, indexed by 44.1, 48, 32, 22.05, 24, 16, 11.025, 12, 8 kHz. */
    private static final int[][] LONG_W = {
        {4, 4, 4, 4, 4, 4, 6, 6, 8, 8, 10, 12, 16, 20, 24, 28, 34, 42, 50, 54, 76, 158},
        {4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 10, 12, 16, 18, 22, 28, 34, 40, 46, 54, 54, 192},
        {4, 4, 4, 4, 4, 4, 6, 6, 8, 10, 12, 16, 20, 24, 30, 38, 46, 56, 68, 84, 102, 26},
        {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54},
        {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 18, 22, 26, 32, 38, 46, 54, 62, 70, 76, 36},
        {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54},
        {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54},
        {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54},
        {12, 12, 12, 12, 12, 12, 16, 20, 24, 28, 32, 40, 48, 56, 64, 76, 90, 2, 2, 2, 2, 2}};
    private static final int[][] SHORT_W = {
        {4, 4, 4, 4, 6, 8, 10, 12, 14, 18, 22, 30, 56},
        {4, 4, 4, 4, 6, 6, 10, 12, 14, 16, 20, 26, 66},
        {4, 4, 4, 4, 6, 8, 12, 16, 20, 26, 34, 42, 12},
        {4, 4, 4, 6, 6, 8, 10, 14, 18, 26, 32, 42, 18},
        {4, 4, 4, 6, 8, 10, 12, 14, 18, 24, 32, 44, 12},
        {4, 4, 4, 6, 8, 10, 12, 14, 18, 24, 30, 40, 18},
        {4, 4, 4, 6, 8, 10, 12, 14, 18, 24, 30, 40, 18},
        {4, 4, 4, 6, 8, 10, 12, 14, 18, 24, 30, 40, 18},
        {8, 8, 8, 12, 16, 20, 24, 28, 36, 2, 2, 2, 26}};
    static final int[][] LONG = cumulative(LONG_W, 576);
    static final int[][] SHORT = cumulative(SHORT_W, 192);

    static final int[] SLEN1 = {0, 0, 0, 0, 3, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4};
    static final int[] SLEN2 = {0, 1, 2, 3, 0, 1, 2, 3, 1, 2, 3, 1, 2, 3, 2, 3};
    static final int[] PRETAB = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 3, 2, 0};
    /** MPEG-2 scale factor partitioning: [scheme][long, short, mixed][group]. */
    static final int[][][] LSF_BANDS = {
        {{6, 5, 5, 5}, {9, 9, 9, 9}, {6, 9, 9, 9}},
        {{6, 5, 7, 3}, {9, 9, 12, 6}, {6, 9, 12, 6}},
        {{11, 10, 0, 0}, {18, 18, 0, 0}, {15, 18, 0, 0}},
        {{7, 7, 7, 0}, {12, 12, 12, 0}, {6, 15, 12, 0}},
        {{6, 6, 6, 3}, {12, 9, 9, 6}, {6, 12, 9, 6}},
        {{8, 8, 5, 0}, {15, 12, 9, 0}, {6, 18, 9, 0}}};
    static final int[] LINBITS = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 6, 8, 10, 13, 4, 5, 6, 7, 8, 9, 11, 13};

    /** Binary trees: node*2+bit gives the next node, or ~symbol for a leaf. */
    static final int[][] TREES = new int[34][];
    static final float[] WINDOW = new float[512];
    static final float[] POW43 = new float[8207];

    static {
        try (InputStream raw = Mp3Tables.class.getResourceAsStream("/voxle/mp3tables.bin")) {
            if (raw == null) throw new IOException("mp3tables.bin is missing");
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw));
            for (int i = 0; i <= 256; i++) {
                float v = in.readInt() / 65536f;
                WINDOW[i] = v;
                if (i > 0) WINDOW[512 - i] = (i & 63) != 0 ? -v : v;
            }
            int count = in.readUnsignedByte();
            for (int t = 0; t < count; t++) {
                int id = in.readUnsignedByte();
                int n = in.readUnsignedShort();
                int side = (int) Math.sqrt(n);
                int[] tree = new int[2 * n + 2];
                int used = 1;
                for (int k = 0; k < n; k++) {
                    int len = in.readUnsignedByte();
                    int code = in.readUnsignedShort();
                    int symbol = id >= 32 ? k : ((k / side) << 4) | (k % side);
                    int node = 0;
                    for (int b = len - 1; b > 0; b--) {
                        int slot = node * 2 + ((code >> b) & 1);
                        if (tree[slot] == 0) tree[slot] = used++;
                        node = tree[slot];
                    }
                    tree[node * 2 + (code & 1)] = ~symbol;
                }
                TREES[id] = tree;
            }
            for (int i = 17; i < 24; i++) TREES[i] = TREES[16];
            for (int i = 25; i < 32; i++) TREES[i] = TREES[24];
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        for (int i = 0; i < POW43.length; i++) POW43[i] = (float) Math.pow(i, 4.0 / 3.0);
    }

    private Mp3Tables() {}

    private static int[][] cumulative(int[][] widths, int total) {
        int[][] r = new int[widths.length][];
        for (int i = 0; i < r.length; i++) {
            r[i] = new int[widths[i].length + 1];
            for (int j = 0; j < widths[i].length; j++) r[i][j + 1] = r[i][j] + widths[i][j];
            if (r[i][widths[i].length] != total) throw new IllegalStateException("Bad band table " + i + Arrays.toString(r[i]));
        }
        return r;
    }
}
