package dev.voxle.core.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Uncompressed sound: WAV, AIFF and AU, with integer, floating point, A-law and mu-law samples. */
public final class WavSource implements PcmSource {
    private final RandomAccessFile file;
    private int rate, channels, bits, block;
    private boolean isFloat, big, signed8;
    /** 0 for plain samples, 1 for A-law, 2 for mu-law. */
    private int law;
    private long dataStart, frames, position;
    private byte[] buf = new byte[0];
    private float[] one;
    private Downmix mix;

    public WavSource(File f) throws IOException {
        file = new RandomAccessFile(f, "r");
        try {
            int magic = file.readInt();
            if (magic == 0x52494646 || magic == 0x52463634) wav();
            else if (magic == 0x464f524d) aiff();
            else if (magic == 0x2e736e64) au();
            else throw new IOException("Not a sound file");
            if (rate < 1 || channels < 1 || channels > 32 || frames < 0) throw new IOException("Damaged sound file");
            one = new float[channels];
            mix = new Downmix(channels, Downmix.Order.WAVE);
        } catch (IOException | RuntimeException e) { file.close(); throw e; }
    }

    private int le32() throws IOException { return Integer.reverseBytes(file.readInt()); }
    private int le16() throws IOException { return Short.reverseBytes(file.readShort()) & 0xffff; }

    private void wav() throws IOException {
        le32();
        if (file.readInt() != 0x57415645) throw new IOException("Not a WAV file");
        long len = file.length();
        while (file.getFilePointer() + 8 <= len) {
            int id = file.readInt();
            long size = le32() & 0xffffffffL;
            long body = file.getFilePointer();
            if (id == 0x666d7420) { // "fmt "
                int format = le16();
                channels = le16();
                rate = le32();
                le32();
                block = le16();
                bits = le16();
                if (format == 0xfffe && size >= 26) { le16(); le16(); le32(); format = le16(); }
                law = format == 6 ? 1 : format == 7 ? 2 : 0;
                isFloat = format == 3;
                if (law == 0 && format != 1 && !isFloat) throw new Decoders.Foreign();
                check();
            } else if (id == 0x64617461) { // "data"
                if (block == 0) throw new IOException("WAV has no format chunk");
                data(body, size == 0 || size == 0xffffffffL ? len - body : size);
                return;
            }
            file.seek(body + size + (size & 1));
        }
        throw new IOException("WAV has no audio data");
    }

    private void check() throws IOException {
        boolean ok = law != 0 ? bits == 8 : isFloat ? bits == 32 || bits == 64 : bits == 8 || bits == 16 || bits == 24 || bits == 32;
        if (!ok || block != channels * bits / 8) throw new Decoders.Foreign();
    }

    private void data(long start, long size) throws IOException {
        dataStart = start;
        frames = Math.min(size, file.length() - start) / block;
        file.seek(start);
    }

    private void aiff() throws IOException {
        file.readInt();
        int kind = file.readInt();
        if (kind != 0x41494646 && kind != 0x41494643) throw new IOException("Not an AIFF file");
        big = signed8 = true;
        long len = file.length(), sound = -1, soundSize = 0;
        while (file.getFilePointer() + 8 <= len) {
            int id = file.readInt();
            long size = file.readInt() & 0xffffffffL, body = file.getFilePointer();
            if (id == 0x434f4d4d) { // "COMM"
                channels = file.readUnsignedShort();
                file.readInt();
                bits = file.readUnsignedShort() + 7 & ~7;
                int exponent = file.readUnsignedShort() & 0x7fff;
                rate = (int) Math.round(Math.scalb((double) (file.readLong() >>> 1), exponent - 16383 - 62));
                String code = "NONE";
                if (kind == 0x41494643 && size >= 22) { byte[] c = new byte[4]; file.readFully(c); code = new String(c, java.nio.charset.StandardCharsets.ISO_8859_1); }
                if (code.equals("sowt")) big = false;
                else if (code.equalsIgnoreCase("fl32") || code.equalsIgnoreCase("fl64")) { isFloat = true; bits = code.endsWith("32") ? 32 : 64; }
                else if (code.equalsIgnoreCase("alaw") || code.equalsIgnoreCase("ulaw")) { law = code.equalsIgnoreCase("alaw") ? 1 : 2; bits = 8; }
                else if (!code.equals("NONE") && !code.equals("twos") && !code.equals("in24") && !code.equals("in32")) throw new Decoders.Foreign();
                block = channels * bits / 8;
                check();
            } else if (id == 0x53534e44) { // "SSND"
                long skip = file.readInt() & 0xffffffffL;
                sound = body + 8 + skip;
                soundSize = size - 8 - skip;
            }
            file.seek(body + size + (size & 1));
        }
        if (sound < 0 || block == 0) throw new IOException("AIFF has no audio data");
        data(sound, soundSize);
    }

    private void au() throws IOException {
        big = signed8 = true;
        long at = file.readInt() & 0xffffffffL, size = file.readInt() & 0xffffffffL;
        int code = file.readInt();
        rate = file.readInt();
        channels = file.readInt();
        law = code == 1 ? 2 : code == 27 ? 1 : 0;
        isFloat = code == 6 || code == 7;
        bits = law != 0 ? 8 : code >= 2 && code <= 5 ? (code - 1) * 8 : code == 6 ? 32 : code == 7 ? 64 : 0;
        block = channels * bits / 8;
        check();
        data(at, size == 0xffffffffL ? file.length() - at : size);
    }

    @Override public int sampleRate() { return rate; }
    @Override public long durationMs() { return frames * 1000 / rate; }

    @Override public int read(float[] out, int want) throws IOException {
        want = (int) Math.min(want, frames - position);
        if (want <= 0) return -1;
        if (buf.length < want * block) buf = new byte[want * block];
        file.readFully(buf, 0, want * block);
        int step = bits / 8;
        for (int i = 0; i < want; i++) {
            if (channels <= 2) {
                float l = sample(i * block);
                out[i * 2] = l;
                out[i * 2 + 1] = channels == 1 ? l : sample(i * block + step);
            } else {
                for (int c = 0; c < channels; c++) one[c] = sample(i * block + c * step);
                mix.mix(one, 0, out, i * 2);
            }
        }
        position += want;
        return want;
    }

    private float sample(int o) {
        if (law == 1) {
            int a = buf[o] ^ 0x55, e = a >> 4 & 7, m = (a & 15) << 4 | 8;
            int v = e == 0 ? m : m + 256 << e - 1;
            return ((a & 128) != 0 ? v : -v) / 32768f;
        }
        if (law == 2) {
            int a = ~buf[o], v = ((a & 15) << 3 | 0x84) << (a >> 4 & 7);
            return ((a & 128) != 0 ? 0x84 - v : v - 0x84) / 32768f;
        }
        int n = bits / 8;
        if (n == 1) return signed8 ? buf[o] / 128f : ((buf[o] & 0xff) - 128) / 128f;
        long v = 0;
        for (int i = 0; i < n; i++) v = v << 8 | buf[big ? o + i : o + n - 1 - i] & 0xff;
        if (isFloat) return n == 4 ? Float.intBitsToFloat((int) v) : (float) Double.longBitsToDouble(v);
        return ((int) (v << 32 - bits)) / 2147483648f;
    }

    @Override public long seek(long ms) throws IOException {
        position = Math.max(0, Math.min(frames, ms * rate / 1000));
        file.seek(dataStart + position * block);
        return position * 1000 / rate;
    }

    @Override public void close() throws IOException { file.close(); }
}
