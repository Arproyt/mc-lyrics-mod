package dev.voxle.core.audio;

/** MSB-first bit reader over a byte array. Reads past the end return zeros. */
final class BitReader {
    byte[] data;
    int pos;
    int limitBytes;

    void reset(byte[] d, int byteOffset, int endByte) {
        data = d;
        pos = byteOffset * 8;
        limitBytes = endByte;
    }

    int bit() {
        int b = pos >> 3;
        int v = b < limitBytes ? (data[b] >> (7 - (pos & 7))) & 1 : 0;
        pos++;
        return v;
    }

    int bits(int n) {
        int v = 0;
        while (n > 0) {
            int b = pos >> 3;
            int avail = 8 - (pos & 7);
            int take = Math.min(avail, n);
            int cur = b < limitBytes ? data[b] & 0xff : 0;
            v = (v << take) | ((cur >> (avail - take)) & ((1 << take) - 1));
            pos += take;
            n -= take;
        }
        return v;
    }
}
