package dev.voxle.core.audio;

/** Parsed MPEG audio Layer III frame header. */
final class Mp3Header {
    boolean mpeg1;
    boolean crc;
    int sampleRate;
    int rateIndex;
    int kbps;
    int frameBytes;
    int channels;
    boolean midSide;
    boolean intensity;

    int samples() { return mpeg1 ? 1152 : 576; }
    int sideInfoBytes() { return mpeg1 ? (channels == 1 ? 17 : 32) : (channels == 1 ? 9 : 17); }

    /** Returns false when the four bytes are not a supported Layer III header. */
    boolean parse(int h) {
        if ((h >>> 21) != 0x7ff) return false;
        int version = (h >> 19) & 3;
        if (version == 1 || ((h >> 17) & 3) != 1) return false;
        int br = (h >> 12) & 15;
        int sr = (h >> 10) & 3;
        if (br == 0 || br == 15 || sr == 3 || (h & 3) == 2) return false;
        mpeg1 = version == 3;
        crc = ((h >> 16) & 1) == 0;
        sampleRate = Mp3Tables.RATES[sr] >> (version == 3 ? 0 : version == 2 ? 1 : 2);
        rateIndex = sr + (version == 3 ? 0 : version == 2 ? 3 : 6);
        kbps = (mpeg1 ? Mp3Tables.KBPS_V1 : Mp3Tables.KBPS_V2)[br];
        frameBytes = (mpeg1 ? 144000 : 72000) * kbps / sampleRate + ((h >> 9) & 1);
        int mode = (h >> 6) & 3;
        int ext = (h >> 4) & 3;
        channels = mode == 3 ? 1 : 2;
        midSide = mode == 1 && (ext & 2) != 0;
        intensity = mode == 1 && (ext & 1) != 0;
        return true;
    }

    /** True when two headers belong to the same stream (version, layer and sample rate agree). */
    static boolean sameStream(int a, int b) { return ((a ^ b) & 0xfffe0c00) == 0; }
}
