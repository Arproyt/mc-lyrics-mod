package dev.voxle.core.audio;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Ogg Vorbis file decoded with JOrbis, which Minecraft 1.20.5+ already ships. */
public final class OggSource implements PcmSource {
    private final RandomAccessFile file;
    private SyncState sync = new SyncState();
    private final StreamState stream = new StreamState();
    private final Page page = new Page();
    private final Packet packet = new Packet();
    private final Info info = new Info();
    private final Comment comment = new Comment();
    private DspState dsp;
    private Block blk;
    private final float[][][] pcm = new float[1][][];
    private int[] index;
    private int serial;
    private long total;
    private long position;
    /** Sample position after the packets decoded so far, or -1 until a page tells us. */
    private long granule = -1;
    private long discardTo;
    private boolean eof;

    public OggSource(File f) throws IOException {
        file = new RandomAccessFile(f, "r");
        try { open(); }
        catch (IOException | RuntimeException e) { file.close(); throw e; }
    }

    private void open() throws IOException {
        sync.init();
        info.init();
        comment.init();
        if (!nextPage()) throw new IOException("Not an Ogg file");
        serial = page.serialno();
        stream.init(serial);
        stream.reset();
        stream.pagein(page);
        int headers = 0;
        while (headers < 3) {
            int r = stream.packetout(packet);
            if (r == 1) {
                if (info.synthesis_headerin(comment, packet) < 0) throw new IOException("Not a Vorbis stream");
                headers++;
            } else if (!nextPage()) throw new IOException("Truncated Vorbis headers");
            else if (page.serialno() == serial) stream.pagein(page);
        }
        index = new int[info.channels];
        total = lastGranule();
        seek(0);
    }

    private boolean nextPage() throws IOException {
        while (true) {
            int r = sync.pageout(page);
            if (r == 1) return true;
            if (r < 0) continue; // lost sync: keep scanning
            int at = sync.buffer(8192);
            int n = file.read(sync.data, at, 8192);
            if (n <= 0) return false;
            sync.wrote(n);
        }
    }

    private void restartAt(long offset) throws IOException {
        file.seek(offset);
        sync = new SyncState();
        sync.init();
    }

    private long lastGranule() throws IOException {
        long found = 0;
        for (long back = 65536; found <= 0; back *= 4) {
            long at = Math.max(0, file.length() - back);
            restartAt(at);
            while (nextPage()) if (page.serialno() == serial && page.granulepos() > 0) found = page.granulepos();
            if (at == 0) break;
        }
        return found;
    }

    /** Finds a file offset whose next page ends before {@code sample}, by bisection. */
    private long offsetBefore(long sample) throws IOException {
        long lo = 0, hi = file.length();
        while (hi - lo > 16384) {
            long mid = (lo + hi) >>> 1;
            restartAt(mid);
            long g = -1;
            while (g < 0 && nextPage()) if (page.serialno() == serial) g = page.granulepos();
            if (g >= 0 && g < sample) lo = mid; else hi = mid;
        }
        return lo;
    }

    @Override public int sampleRate() { return info.rate; }
    @Override public long durationMs() { return total * 1000 / info.rate; }

    @Override public long seek(long ms) throws IOException {
        long target = Math.max(0, Math.min(total, ms * info.rate / 1000));
        // Leave half a second of run-up so the overlap is correct at the target.
        long offset = target < info.rate ? 0 : offsetBefore(target - info.rate / 2);
        restartAt(offset);
        stream.reset();
        dsp = new DspState();
        dsp.synthesis_init(info);
        blk = new Block(dsp);
        granule = offset == 0 ? 0 : -1;
        headerSkip = offset == 0 ? 3 : 0;
        discardTo = target;
        position = target;
        eof = false;
        return target * 1000 / info.rate;
    }

    private int headerSkip;

    @Override public int read(float[] out, int want) throws IOException {
        while (true) {
            int avail = dsp.synthesis_pcmout(pcm, index);
            if (avail > 0) {
                if (granule < 0) { // position still unknown: drop until a page supplies it
                    dsp.synthesis_read(avail);
                    continue;
                }
                long at = granule - avail;
                if (at < discardTo) {
                    dsp.synthesis_read((int) Math.min(avail, discardTo - at));
                    continue;
                }
                int n = (int) Math.min(Math.min(avail, want), total > 0 ? total - position : want);
                if (n <= 0) return -1;
                float[] l = pcm[0][0];
                float[] r = pcm[0][info.channels > 1 ? 1 : 0];
                int lo = index[0], ro = index[info.channels > 1 ? 1 : 0];
                for (int i = 0; i < n; i++) { out[i * 2] = l[lo + i]; out[i * 2 + 1] = r[ro + i]; }
                dsp.synthesis_read(n);
                position += n;
                return n;
            }
            if (eof) return -1;
            if (!decodePacket()) eof = true;
        }
    }

    private boolean decodePacket() throws IOException {
        while (true) {
            int r = stream.packetout(packet);
            if (r == 1) {
                if (headerSkip > 0) { headerSkip--; continue; }
                int before = dsp.synthesis_pcmout(pcm, index);
                if (blk.synthesis(packet) == 0) dsp.synthesis_blockin(blk);
                int added = dsp.synthesis_pcmout(pcm, index) - before;
                if (granule >= 0) granule += added;
                else if (packet.granulepos >= 0) granule = packet.granulepos;
                return true;
            }
            if (r < 0) continue; // gap after a seek
            do { if (!nextPage()) return false; } while (page.serialno() != serial);
            stream.pagein(page);
        }
    }

    @Override public void close() throws IOException { file.close(); }
}
