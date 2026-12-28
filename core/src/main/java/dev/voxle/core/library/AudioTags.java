package dev.voxle.core.library;

import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;

/** Reads title, artist, artwork and embedded lyrics from every common kind of tag. */
public final class AudioTags {
    private static final int MAX_TAG = 32 * 1024 * 1024;

    public String title, artist, album, lyrics;
    public byte[] art;
    /** Embedded synchronized lyrics converted to LRC text. */
    public String syncedLyrics;

    public static AudioTags read(File f, boolean withArt) {
        AudioTags t = new AudioTags();
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] h = new byte[12];
            if (r.length() > 12) r.readFully(h);
            r.seek(0);
            String magic = new String(h, StandardCharsets.ISO_8859_1);
            if (magic.startsWith("fLaC")) t.flac(r, withArt);
            else if (magic.startsWith("OggS")) t.vorbis(r, withArt);
            else if (magic.startsWith("ftyp", 4)) t.mp4(r, withArt);
            else if (magic.startsWith("RIFF") || magic.startsWith("FORM")) t.chunks(r, withArt, magic.startsWith("RIFF"));
            else {
                t.id3v2(r, withArt);
                if (magic.startsWith("ID3")) { // FLAC with a tag in front
                    long at = 10 + syncsafe(h, 6);
                    r.seek(Math.min(at, r.length() - 4));
                    if (r.readInt() == 0x664c6143) { r.seek(at); t.flac(r, withArt); }
                }
                if (t.title == null) t.id3v1(r);
                if (t.title == null) t.ape(r);
            }
        } catch (IOException | RuntimeException e) {
            Log.warn("Could not read tags of " + f.getName(), e);
        }
        if (blank(t.title)) t.fromFileName(f.getName());
        return t;
    }

    /** Length of an Opus file, read from its last page; 0 when the file is something else. */
    static long oggLength(File f) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] b = new byte[(int) Math.min(65536, r.length())];
            r.readFully(b);
            int head = new String(b, 0, Math.min(b.length, 100), StandardCharsets.ISO_8859_1).indexOf("OpusHead");
            if (b.length < 64 || b[0] != 'O' || head < 0) return 0;
            int skip = (b[head + 10] & 255) | (b[head + 11] & 255) << 8;
            r.seek(r.length() - b.length);
            r.readFully(b);
            for (int i = b.length - 27; i >= 0; i--) if (b[i] == 'O' && b[i + 1] == 'g' && b[i + 2] == 'g' && b[i + 3] == 'S') {
                long g = 0;
                for (int k = 7; k >= 0; k--) g = g << 8 | b[i + 6 + k] & 255;
                if (g > 0) return Math.max(0, g - skip) / 48;
            }
        } catch (IOException | RuntimeException e) { Log.info("Could not read the length of " + f.getName()); }
        return 0;
    }

    private static boolean blank(String s) { return s == null || s.trim().isEmpty(); }

    private void fromFileName(String name) {
        String n = name.substring(0, Math.max(1, name.lastIndexOf('.'))).replace('_', ' ').trim();
        n = n.replaceFirst("^\\d{1,3}[ .-]+(?=\\S)", "");
        int d = n.indexOf(" - ");
        if (d > 0 && blank(artist)) { artist = n.substring(0, d).trim(); title = n.substring(d + 3).trim(); }
        else title = n;
    }

    private static int syncsafe(byte[] b, int o) { return (b[o] & 0x7f) << 21 | (b[o + 1] & 0x7f) << 14 | (b[o + 2] & 0x7f) << 7 | (b[o + 3] & 0x7f); }
    private static int be32(byte[] b, int o) { return (b[o] & 0xff) << 24 | (b[o + 1] & 0xff) << 16 | (b[o + 2] & 0xff) << 8 | (b[o + 3] & 0xff); }
    private static int le32(byte[] b, int o) { return Integer.reverseBytes(be32(b, o)); }

    private void id3v2(RandomAccessFile r, boolean withArt) throws IOException {
        byte[] h = new byte[10];
        if (r.length() < 20) return;
        if (r.length() - r.getFilePointer() < 20) return;
        r.readFully(h);
        if (h[0] != 'I' || h[1] != 'D' || h[2] != '3') return;
        int version = h[3];
        int size = (int) Math.min(syncsafe(h, 6), r.length() - 10);
        if (size <= 0 || size > MAX_TAG) return;
        byte[] d = new byte[size];
        r.readFully(d);
        if ((h[5] & 0x80) != 0 && version < 4) d = unsync(d, 0, d.length);
        int p = 0;
        if ((h[5] & 0x40) != 0 && version >= 3) p = version == 4 ? syncsafe(d, 0) : be32(d, 0) + 4;
        int idLen = version == 2 ? 3 : 4;
        int headLen = version == 2 ? 6 : 10;
        while (p >= 0 && p + headLen < d.length && d[p] != 0) {
            String id = new String(d, p, idLen, StandardCharsets.ISO_8859_1);
            int len = version == 2 ? (d[p + 3] & 0xff) << 16 | (d[p + 4] & 0xff) << 8 | (d[p + 5] & 0xff) : version == 4 ? syncsafe(d, p + 4) : be32(d, p + 4);
            int flags = version == 2 ? 0 : d[p + 9] & 0xff;
            int s = p + headLen;
            if (len <= 0 || s + len > d.length) break;
            byte[] b = d;
            int bs = s, bl = len;
            if (version == 4) {
                if ((flags & 1) != 0) { bs += 4; bl -= 4; }
                if ((flags & 2) != 0 && bl > 0) { b = unsync(d, bs, bl); bs = 0; bl = b.length; }
            }
            boolean opaque = version == 4 ? (flags & 0x0c) != 0 : version == 3 && (flags & 0xc0) != 0;
            if (!opaque && bl > 1) frame(id, b, bs, bl, withArt);
            p = s + len;
        }
    }

    private static byte[] unsync(byte[] d, int o, int n) {
        byte[] r = new byte[n];
        int k = 0;
        for (int i = o; i < o + n; i++) {
            r[k++] = d[i];
            if (d[i] == (byte) 0xff && i + 1 < o + n && d[i + 1] == 0) i++;
        }
        return Arrays.copyOf(r, k);
    }

    private static Charset charset(int enc) { return enc == 1 ? StandardCharsets.UTF_16 : enc == 2 ? StandardCharsets.UTF_16BE : enc == 3 ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1; }

    /** Index just past the terminator of the string starting at {@code o}. */
    private static int skipString(byte[] b, int o, int end, int enc) {
        int w = enc == 1 || enc == 2 ? 2 : 1;
        for (int i = o; i + w <= end; i += w) if (b[i] == 0 && (w == 1 || b[i + 1] == 0)) return i + w;
        return end;
    }

    private static String text(byte[] b, int o, int end, int enc) {
        int stop = skipString(b, o, end, enc);
        int w = enc == 1 || enc == 2 ? 2 : 1;
        boolean terminated = stop - w >= o && b[stop - w] == 0 && (w == 1 || b[stop - 1] == 0);
        return new String(b, o, (terminated ? stop - w : end) - o, charset(enc)).trim();
    }

    private void frame(String id, byte[] b, int o, int len, boolean withArt) {
        int end = o + len;
        int enc = b[o];
        if (id.equals("TIT2") || id.equals("TT2")) title = text(b, o + 1, end, enc);
        else if (id.equals("TPE1") || id.equals("TP1")) artist = text(b, o + 1, end, enc);
        else if (id.equals("TALB") || id.equals("TAL")) album = text(b, o + 1, end, enc);
        else if ((id.equals("USLT") || id.equals("ULT")) && len > 5) lyrics = text(b, skipString(b, o + 4, end, enc), end, enc);
        else if (id.equals("SYLT") && len > 7 && b[o + 4] == 2) sylt(b, o, end, enc);
        else if (withArt && art == null && (id.equals("APIC") || id.equals("PIC"))) {
            int p = id.equals("PIC") ? o + 4 : skipString(b, o + 1, end, 0);
            p = skipString(b, p + 1, end, enc);
            if (p < end) art = Arrays.copyOfRange(b, p, end);
        }
    }

    /** SYLT entries are usually lines, but may be syllables; a newline prefix marks a new line. */
    private void sylt(byte[] b, int o, int end, int enc) {
        int p = skipString(b, o + 6, end, enc);
        StringBuilder out = new StringBuilder();
        boolean words = false;
        java.util.List<String> parts = new java.util.ArrayList<String>();
        java.util.List<Integer> times = new java.util.ArrayList<Integer>();
        while (p < end) {
            int q = skipString(b, p, end, enc);
            if (q + 4 > end) break;
            String s = new String(b, p, Math.max(0, q - p - (enc == 1 || enc == 2 ? 2 : 1)), charset(enc));
            parts.add(s);
            times.add(be32(b, q));
            if (s.startsWith("\n")) words = true;
            p = q + 4;
        }
        for (int i = 0; i < parts.size(); i++) {
            String s = parts.get(i);
            String stamp = stamp(times.get(i));
            if (!words) out.append('[').append(stamp).append(']').append(s.trim()).append('\n');
            else {
                if (i == 0 || s.startsWith("\n")) out.append("\n[").append(stamp).append(']');
                out.append('<').append(stamp).append('>').append(s.replace("\n", ""));
            }
        }
        if (!parts.isEmpty()) syncedLyrics = out.toString();
    }

    private static String stamp(int ms) { return String.format(Locale.ROOT, "%02d:%02d.%03d", ms / 60000, ms / 1000 % 60, ms % 1000); }

    private void id3v1(RandomAccessFile r) throws IOException {
        if (r.length() < 128) return;
        byte[] b = new byte[128];
        r.seek(r.length() - 128);
        r.readFully(b);
        if (b[0] != 'T' || b[1] != 'A' || b[2] != 'G') return;
        title = text(b, 3, 33, 0);
        if (blank(artist)) artist = text(b, 33, 63, 0);
        if (blank(album)) album = text(b, 63, 93, 0);
    }

    /** Reassembles the second Ogg packet, which holds the Vorbis comments. */
    private void vorbis(RandomAccessFile r, boolean withArt) throws IOException {
        java.io.ByteArrayOutputStream packet = new java.io.ByteArrayOutputStream();
        int index = 0;
        byte[] h = new byte[27];
        while (index < 2 && packet.size() < MAX_TAG) {
            r.readFully(h);
            if (h[0] != 'O' || h[1] != 'g') return;
            byte[] seg = new byte[h[26] & 0xff];
            r.readFully(seg);
            for (byte s : seg) {
                int n = s & 0xff;
                byte[] d = new byte[n];
                r.readFully(d);
                if (index == 1) packet.write(d, 0, n);
                if (n < 255 && ++index == 2) break;
            }
        }
        byte[] b = packet.toByteArray();
        if (b.length > 11 && b[0] == 3) comments(b, 7, withArt);
        else if (b.length > 12 && b[0] == 'O' && b[4] == 'T') comments(b, 8, withArt); // OpusTags
    }

    private static final Charset UTF8 = StandardCharsets.UTF_8;

    /** Vorbis comments, used by OGG, Opus and FLAC. */
    private void comments(byte[] b, int p, boolean withArt) {
        p += 4 + le32(b, p);
        int count = le32(b, p);
        p += 4;
        for (int i = 0; i < count && p + 4 <= b.length; i++) {
            int len = le32(b, p);
            p += 4;
            if (len < 0 || p + len > b.length) return;
            String c = new String(b, p, len, StandardCharsets.UTF_8);
            p += len;
            int e = c.indexOf('=');
            if (e < 0) continue;
            String k = c.substring(0, e).toUpperCase(Locale.ROOT);
            String v = c.substring(e + 1);
            if (k.equals("TITLE")) title = v;
            else if (k.equals("ARTIST")) artist = blank(artist) ? v : artist + ", " + v;
            else if (k.equals("ALBUM")) album = v;
            else if (k.equals("LYRICS") || k.equals("UNSYNCEDLYRICS")) lyrics = v;
            else if (k.equals("SYNCEDLYRICS")) syncedLyrics = v;
            else if (withArt && art == null && k.equals("METADATA_BLOCK_PICTURE")) {
                picture(Base64.getMimeDecoder().decode(v));
            }
        }
    }

    private void picture(byte[] pic) {
        int q = 8 + be32(pic, 4);
        q += 4 + be32(pic, q) + 16;
        art = Arrays.copyOfRange(pic, q + 4, q + 4 + be32(pic, q));
    }

    private void flac(RandomAccessFile r, boolean withArt) throws IOException {
        r.readInt();
        for (boolean last = false; !last;) {
            int h = r.readInt(), type = h >>> 24 & 127, size = h & 0xffffff;
            last = h < 0;
            long next = r.getFilePointer() + size;
            if (type == 4 || type == 6 && withArt && art == null) {
                byte[] b = new byte[size];
                r.readFully(b);
                if (type == 4) comments(b, 0, withArt); else picture(b);
            }
            r.seek(next);
        }
    }

    /** iTunes-style tags. */
    private void mp4(RandomAccessFile r, boolean withArt) throws IOException {
        java.nio.ByteBuffer meta = dev.voxle.core.audio.Mp4File.find(dev.voxle.core.audio.Mp4File.index(r), "udta/meta");
        if (meta == null || meta.remaining() < 8) return;
        meta.position(4);
        java.nio.ByteBuffer list = dev.voxle.core.audio.Mp4File.find(meta.slice(), "ilst");
        if (list == null) return;
        title = item(list, "\u00a9nam");
        artist = item(list, "\u00a9ART");
        if (blank(artist)) artist = item(list, "aART");
        album = item(list, "\u00a9alb");
        lyrics = item(list, "\u00a9lyr");
        java.nio.ByteBuffer cover = withArt ? dev.voxle.core.audio.Mp4File.find(list, "covr/data") : null;
        if (cover != null && cover.remaining() > 8) { cover.position(8); art = new byte[cover.remaining()]; cover.get(art); }
    }

    private static String item(java.nio.ByteBuffer list, String key) {
        java.nio.ByteBuffer d = dev.voxle.core.audio.Mp4File.find(list, key + "/data");
        if (d == null || d.remaining() <= 8) return null;
        d.position(8);
        return UTF8.decode(d).toString();
    }

    /** WAV and AIFF: an ID3 tag in its own chunk, or WAV's plain INFO list. */
    private void chunks(RandomAccessFile r, boolean withArt, boolean little) throws IOException {
        long at = 12, len = r.length();
        while (at + 8 <= len) {
            r.seek(at);
            int id = r.readInt(), raw = r.readInt();
            long size = (little ? Integer.reverseBytes(raw) : raw) & 0xffffffffL;
            if (id == 0x69643320 || id == 0x49443320) id3v2(r, withArt); // "id3 " or "ID3 "
            else if (id == 0x4c495354 && size > 12 && size < 1 << 20 && size <= len - at - 8) { // "LIST"
                byte[] b = new byte[(int) size];
                r.readFully(b);
                for (int p = 4; p + 8 <= b.length;) {
                    String k = new String(b, p, 4, StandardCharsets.ISO_8859_1);
                    int n = le32(b, p + 4);
                    if (n < 0 || p + 8 + n > b.length) break;
                    String v = new String(b, p + 8, n, UTF8).replace("\0", "").trim();
                    if (k.equals("INAM") && blank(title)) title = v;
                    else if (k.equals("IART") && blank(artist)) artist = v;
                    else if (k.equals("IPRD") && blank(album)) album = v;
                    p += 8 + n + (n & 1);
                }
            }
            at += 8 + size + (size & 1);
        }
    }

    /** APEv2 at the end of the file: Monkey's Audio, WavPack, Musepack. */
    private void ape(RandomAccessFile r) throws IOException {
        byte[] f = new byte[32];
        if (r.length() < 64) return;
        r.seek(r.length() - 32);
        r.readFully(f);
        if (!new String(f, 0, 8, StandardCharsets.ISO_8859_1).equals("APETAGEX")) return;
        int size = le32(f, 12), count = le32(f, 16);
        if (size < 32 || size > MAX_TAG || size > r.length()) return;
        byte[] b = new byte[size - 32];
        r.seek(r.length() - size);
        r.readFully(b);
        for (int p = 0, i = 0; i < count && p + 8 < b.length; i++) {
            int n = le32(b, p), q = p + 8;
            while (q < b.length && b[q] != 0) q++;
            if (n < 0 || q + 1 + n > b.length) return;
            String k = new String(b, p + 8, q - p - 8, StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT);
            String v = n < 100000 ? new String(b, q + 1, n, UTF8).replace("\0", ", ") : "";
            if (k.equals("TITLE")) title = v; else if (k.equals("ARTIST")) artist = v; else if (k.equals("ALBUM")) album = v; else if (k.equals("LYRICS")) lyrics = v;
            p = q + 1 + n;
        }
    }
}
