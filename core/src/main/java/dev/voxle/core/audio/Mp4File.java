package dev.voxle.core.audio;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Reads the index of an M4A file: where each packet of the first audio track is, and how it is coded. */
public final class Mp4File {
    static final class Box {
        final int type;
        final ByteBuffer body;
        Box(int type, ByteBuffer body) { this.type = type; this.body = body; }
    }

    static int id(String s) { return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3); }

    /** The whole "moov" box, wherever it is in the file. */
    public static ByteBuffer index(RandomAccessFile f) throws IOException {
        long p = 0, len = f.length();
        while (p + 8 <= len) {
            f.seek(p);
            long size = f.readInt() & 0xffffffffL;
            int type = f.readInt(), head = 8;
            if (size == 1) { size = f.readLong(); head = 16; }
            if (size == 0) size = len - p;
            if (size < head) break;
            if (type == id("moov")) {
                if (size > 256 << 20 || p + size > len) break;
                byte[] b = new byte[(int) size - head];
                f.readFully(b);
                return ByteBuffer.wrap(b);
            }
            p += size;
        }
        throw new IOException("Not an M4A file");
    }

    static List<Box> children(ByteBuffer in) {
        ByteBuffer b = in.slice();
        List<Box> r = new ArrayList<Box>();
        while (b.remaining() >= 8) {
            int size = b.getInt(), type = b.getInt();
            if (size == 0) size = b.remaining() + 8;
            if (size < 8 || size - 8 > b.remaining()) break;
            ByteBuffer c = b.slice();
            c.limit(size - 8);
            r.add(new Box(type, c.slice()));
            b.position(b.position() + size - 8);
        }
        return r;
    }

    /** Follows a path such as "mdia/minf"; returns null when a step is missing. */
    public static ByteBuffer find(ByteBuffer b, String path) {
        for (String s : path.split("/")) {
            ByteBuffer next = null;
            for (Box x : children(b)) if (x.type == id(s)) { next = x.body; break; }
            if (next == null) return null;
            b = next;
        }
        return b.slice();
    }

    final PacketDecoder decoder;
    final long[] offset;
    final int[] size;
    /** Start of each packet in the track's own time units, plus the end. */
    final long[] time;
    final int timescale;
    /** Part of the track to play, from the edit list. */
    long start, length;

    Mp4File(RandomAccessFile f) throws IOException {
        ByteBuffer moov = index(f), stbl = null, trak = null;
        for (Box t : children(moov)) {
            if (t.type != id("trak")) continue;
            ByteBuffer h = find(t.body, "mdia/hdlr");
            if (h != null && h.getInt(8) == id("soun")) { trak = t.body; stbl = find(t.body, "mdia/minf/stbl"); break; }
        }
        if (stbl == null) throw new IOException("This file has no sound");
        ByteBuffer d = need(find(trak, "mdia/mdhd"));
        timescale = d.getInt(d.get(0) == 1 ? 20 : 12);
        decoder = decoder(need(find(stbl, "stsd")));

        ByteBuffer sz = need(find(stbl, "stsz"));
        int same = sz.getInt(4), n = sz.getInt(8);
        if (n < 1 || n > 50000000 || timescale < 1) throw new IOException("Damaged M4A file");
        size = new int[n];
        for (int i = 0; i < n; i++) size[i] = same != 0 ? same : sz.getInt(12 + i * 4);

        ByteBuffer tt = need(find(stbl, "stts"));
        time = new long[n + 1];
        for (int e = 0, i = 0; e < tt.getInt(4) && i < n; e++) for (int c = tt.getInt(8 + e * 8), step = tt.getInt(12 + e * 8); c > 0 && i < n; c--, i++) time[i + 1] = time[i] + step;

        ByteBuffer co = find(stbl, "stco"), co64 = co == null ? need(find(stbl, "co64")) : null, sc = need(find(stbl, "stsc"));
        int chunks = (co != null ? co : co64).getInt(4), runs = sc.getInt(4);
        offset = new long[n];
        for (int c = 0, i = 0, r = 0; c < chunks && i < n; c++) {
            while (r + 1 < runs && sc.getInt(8 + (r + 1) * 12) <= c + 1) r++;
            long at = co != null ? co.getInt(8 + c * 4) & 0xffffffffL : co64.getLong(8 + c * 8);
            for (int k = sc.getInt(12 + r * 12); k > 0 && i < n; k--, i++) { offset[i] = at; at += size[i]; }
        }

        length = time[n];
        ByteBuffer el = find(trak, "edts/elst"), mv = find(moov, "mvhd");
        if (el != null && mv != null) {
            boolean wide = el.get(0) == 1;
            int movie = mv.getInt(mv.get(0) == 1 ? 20 : 12), row = wide ? 20 : 12;
            for (int i = 0; i < el.getInt(4); i++) {
                long dur = wide ? el.getLong(8 + i * row) : el.getInt(8 + i * row) & 0xffffffffL, media = wide ? el.getLong(16 + i * row) : el.getInt(12 + i * row);
                if (media < 0) continue; // an empty edit: silence in front
                start = Math.min(media, time[n]);
                length = dur > 0 && movie > 0 ? Math.min(time[n] - start, Math.round(dur * (double) timescale / movie)) : time[n] - start;
                break;
            }
        }
        gapless(moov);
    }

    /** iTunes writes the exact length of songs it encodes in a comment. */
    private void gapless(ByteBuffer moov) {
        ByteBuffer meta = find(moov, "udta/meta");
        if (meta == null || meta.remaining() < 4) return;
        meta.position(4);
        ByteBuffer list = find(meta.slice(), "ilst");
        if (list == null) return;
        for (Box b : children(list)) {
            if (b.type != id("----")) continue;
            byte[] raw = new byte[b.body.remaining()];
            b.body.duplicate().get(raw);
            String s = new String(raw, java.nio.charset.StandardCharsets.ISO_8859_1);
            int at = s.indexOf("iTunSMPB");
            if (at < 0) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(" ([0-9A-Fa-f]{8}) ([0-9A-Fa-f]{8}) ([0-9A-Fa-f]{8}) ([0-9A-Fa-f]{16})").matcher(s.substring(at));
            if (!m.find() || timescale != decoder.sampleRate()) return;
            long delay = Long.parseLong(m.group(2), 16), samples = Long.parseLong(m.group(4), 16);
            if (samples > 0 && delay + samples <= time[size.length]) { start = delay; length = samples; }
            return;
        }
    }

    private static ByteBuffer need(ByteBuffer b) throws IOException { if (b == null) throw new IOException("Damaged M4A file"); return b; }

    private static PacketDecoder decoder(ByteBuffer stsd) throws IOException {
        stsd.position(8);
        Box e = children(stsd.slice()).get(0);
        int version = e.body.getShort(8);
        e.body.position(28 + (version == 1 ? 16 : version == 2 ? 36 : 0));
        ByteBuffer inner = e.body.slice(), wave = find(inner, "wave");
        if (e.type == id("alac")) {
            ByteBuffer a = find(inner, "alac");
            if (a == null && wave != null) a = find(wave, "alac");
            byte[] c = bytes(need(a));
            if (c.length < 28) throw new IOException("Damaged M4A file");
            return new AlacDecoder(c, 4);
        }
        if (e.type == id("mp4a")) {
            ByteBuffer s = find(inner, "esds");
            if (s == null && wave != null) s = find(wave, "esds");
            s = need(s);
            s.position(4);
            while (s.remaining() > 2) {
                int tag = s.get() & 255, len = 0, b;
                do { b = s.get(); len = len << 7 | b & 127; } while ((b & 128) != 0);
                if (tag == 3) { s.getShort(); int flags = s.get(); if ((flags & 128) != 0) s.getShort(); if ((flags & 64) != 0) s.position(s.position() + 1 + (s.get(s.position()) & 255)); if ((flags & 32) != 0) s.getShort(); }
                else if (tag == 4) { int kind = s.get() & 255; if (kind != 0x40 && (kind < 0x66 || kind > 0x68)) throw new IOException("Unsupported sound in this M4A file"); s.position(s.position() + 12); }
                else if (tag == 5) { byte[] c = new byte[Math.min(len, s.remaining())]; s.get(c); return new AacDecoder(c); }
                else s.position(Math.min(s.limit(), s.position() + len));
            }
        }
        if (e.type == id("drms")) throw new IOException("This song is copy-protected by iTunes");
        throw new IOException("Unsupported sound in this M4A file");
    }

    static byte[] bytes(ByteBuffer b) { byte[] r = new byte[b.remaining()]; b.duplicate().get(r); return r; }
}
