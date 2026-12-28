package dev.voxle.core.audio;

import dev.voxle.core.util.Files2;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Chooses a decoder. Video containers (MP4, MOV, WebM, MKV) are left out on purpose. */
public final class Decoders {
    /** Thrown by a reader that recognises a file but not the way its sound is coded. */
    static final class Foreign extends IOException { Foreign() { super("Unusual encoding"); } }

    private static final Set<String> OWN = new HashSet<String>(Arrays.asList("mp3", "flac", "m4a", "m4b", "m4r", "aac", "adts", "alac", "ogg", "oga", "wav", "wave", "aif", "aiff", "aifc", "au", "snd"));
    private static final Set<String> CONVERTED = new HashSet<String>(Arrays.asList("opus", "spx", "wma", "ape", "wv", "tta", "tak", "mpc", "mp+", "mpp", "mp1", "mp2", "mpa", "ac3", "eac3", "dts", "dsf", "dff", "mka", "weba", "caf", "w64", "rf64", "ra", "amr", "ofr", "shn", "voc", "8svx"));
    private static final Set<String> LOSSLESS = new HashSet<String>(Arrays.asList("flac", "alac", "wav", "wave", "aif", "aiff", "aifc", "ape", "wv", "tta", "tak", "dsf", "dff", "w64", "shn", "ofr"));

    private Decoders() {}

    public static boolean supports(String fileName) {
        String e = Files2.extension(fileName);
        return OWN.contains(e) || CONVERTED.contains(e);
    }

    /** Short format name for display, such as "FLAC". */
    public static String label(String fileName) {
        String e = Files2.extension(fileName);
        return e.equals("wave") ? "WAV" : e.startsWith("aif") ? "AIFF" : e.toUpperCase(java.util.Locale.ROOT);
    }

    public static boolean lossless(String fileName) { return LOSSLESS.contains(Files2.extension(fileName)); }

    /** True when finding out about the file would mean converting all of it. */
    public static boolean slow(String fileName) { return CONVERTED.contains(Files2.extension(fileName)); }

    public static PcmSource open(File f) throws IOException {
        if (!f.isFile()) throw new IOException("File not found: " + f.getName());
        if (!supports(f.getName())) throw new IOException("Unsupported format: " + Files2.extension(f.getName()));
        PcmSource s;
        try { s = own(f); }
        catch (Foreign e) { s = Converter.open(f); }
        while (s.sampleRate() > 50000) s = new HalfRate(s);
        return s;
    }

    /** Looks at the content first: downloaded files often carry the wrong extension. */
    private static PcmSource own(File f) throws IOException {
        byte[] h = new byte[64];
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.read(h);
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') { // a tag in front of the sound
                r.seek(10 + ((h[6] & 127) << 21 | (h[7] & 127) << 14 | (h[8] & 127) << 7 | h[9] & 127));
                Arrays.fill(h, (byte) 0);
                r.read(h);
            }
        }
        String e = Files2.extension(f.getName()), magic = new String(h, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (magic.startsWith("fLaC")) return new FlacSource(f);
        if (magic.startsWith("RIFF") || magic.startsWith("FORM") && !e.equals("8svx") || magic.startsWith(".snd")) return new WavSource(f);
        if (magic.startsWith("ftyp", 4)) {
            try { return PacketSource.m4a(f); }
            catch (IOException x) { if (String.valueOf(x.getMessage()).contains("copy-protected")) throw x; throw new Foreign(); }
        }
        if (magic.startsWith("OggS")) {
            if (magic.indexOf("\u0001vorbis") < 0) throw new Foreign();
            try { return new OggSource(f); }
            catch (LinkageError missing) { throw new Foreign(); }
        }
        if (CONVERTED.contains(e)) throw new Foreign();
        if ((h[0] & 0xff) == 0xff && (h[1] & 0xf6) == 0xf0) {
            try { return PacketSource.adts(f); } catch (IOException x) { throw new Foreign(); }
        }
        if (e.equals("mp3")) return new Mp3Source(f);
        throw new Foreign();
    }
}
