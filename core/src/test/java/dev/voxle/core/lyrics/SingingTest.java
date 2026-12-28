package dev.voxle.core.lyrics;

import static org.junit.Assert.*;

import dev.voxle.core.audio.Voice;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.List;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Word timing from LRCLIB's word files, guessed timing, and what is heard in the song itself. */
public class SingingTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    // The layout LRCLIB returns, with words of our own.
    static final String FILE = "version: '1.0'\nmetadata:\n  title: Lantern\n  duration_ms: 20000\nlines:\n- text: It's (oh) loooud\n  start_ms: 1070\n  end_ms: 2723\n  words:\n  - text: 'It''s '\n    start_ms: 1070\n  - text: '(oh) '\n    start_ms: 1448\n"
        + "  - text: \"lou\\u0064\"\n    start_ms: 1887\n- text: hold on\n  start_ms: 4000\n  end_ms: 8000\n  words:\n  - text: 'hold '\n    start_ms: 4000\n  - text: on\n    start_ms: 4500\nplain: |\n  - text: not a line\n";

    @Test public void readsWordTimes() {
        Lyrics l = LrcParser.parse(WordSync.toLrc(FILE));
        assertEquals(2, l.lines.size());
        assertEquals("It's (oh) loud", l.lines.get(0).text);
        List<Lyrics.Word> w = l.lines.get(0).words;
        assertEquals(3, w.size());
        assertEquals(1448, w.get(1).startMs);
        assertEquals(1887, w.get(2).startMs);
        assertEquals("the last word ends with its line", 2723, w.get(2).endMs);
        assertEquals("the line leaves when it is over, not when the next begins", 2723, l.lines.get(0).endMs);
        assertEquals(8000, l.lines.get(1).words.get(1).endMs);
        assertNull(WordSync.toLrc("version: '1.0'\nlines:\n- text: no words\n  start_ms: 5\n"));
        assertNull(WordSync.toLrc(null));
    }

    @Test public void guessesStayInsideTheLineAndInOrder() {
        Lyrics l = Timing.fill(LrcParser.parse("[00:01.00]beautiful day, I run\n[00:03.00]na na\n[00:20.00]"), null);
        assertTrue(l.estimated);
        for (Lyrics.Line x : l.lines) { long last = x.startMs; for (Lyrics.Word w : x.words) { assertTrue(w.startMs >= last && w.endMs >= w.startMs && w.endMs <= x.endMs); last = w.startMs; } }
        assertTrue("words aren't dragged out over a pause", l.lines.get(1).words.get(1).startMs < 3700);
        assertTrue("longer words take longer", l.lines.get(0).words.get(0).endMs - l.lines.get(0).words.get(0).startMs > 2 * (l.lines.get(0).words.get(3).endMs - l.lines.get(0).words.get(3).startMs));
        assertEquals(3, Timing.syllables("beautiful"));
        assertEquals(1, Timing.syllables("love,"));
        assertEquals(2, Timing.syllables("little"));
    }

    /** A voice-like tone (many overtones, vibrato) over a bass and a kick drum. */
    private File song(double[][] notes, double seconds) throws Exception {
        int rate = 44100, n = (int) (seconds * rate);
        byte[] b = new byte[n * 4];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate, v = 0;
            for (double[] k : notes) if (t >= k[0] && t < k[1]) {
                ph += k[2] * (1 + 0.01 * Math.sin(t * 34)) / rate;
                for (int h = 1; h <= 8; h++) v += Math.sin(2 * Math.PI * h * ph) / h;
                v *= k[3] * Math.min(1, Math.min(t - k[0], k[1] - t) * 40);
            }
            double beat = t % 0.5, side = 0.05 * Math.sin(2 * Math.PI * 55 * t) + 0.25 * Math.sin(2 * Math.PI * 60 * beat) * Math.exp(-beat * 25);
            int s = (int) (12000 * (v + side));
            for (int c = 0; c < 2; c++) { b[i * 4 + c * 2] = (byte) s; b[i * 4 + c * 2 + 1] = (byte) (s >> 8); }
        }
        File f = tmp.newFile();
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(b), new AudioFormat(rate, 16, 2, true, false), n), AudioFileFormat.Type.WAVE, f);
        File w = new File(f.getPath() + ".wav");
        assertTrue(f.renameTo(w));
        return w;
    }

    @Test public void hearsHighLowLoudAndPauses() throws Exception {
        Voice v = Voice.listen(song(new double[][] {{1, 2, 220, 0.4}, {2, 3, 440, 0.4}, {3, 4, 130, 0.4}, {6, 7, 330, 0.1}, {7, 8, 660, 0.5}}, 9), () -> false);
        assertTrue("high note " + v.height(7100, 7900), v.height(7100, 7900) > 0.7);
        assertTrue("low note " + v.height(3100, 3900), v.height(3100, 3900) < -0.6);
        assertTrue(v.height(2100, 2900) > v.height(1100, 1900));
        assertEquals("nothing is sung here", 0, v.height(4200, 5800), 0.001);
        assertTrue(v.strength(7100, 7900) > v.strength(6100, 6900) + 0.2);
        double half = v.sungPoint(3000, 7000, 0.5);
        assertTrue("half of the singing is over after the pause begins, not in the middle of it: " + half, half > 3700 && half < 6500);
        assertNull(Voice.listen(song(new double[][] {{0, 1, 220, 0.4}}, 2), () -> true));
    }
}
