package dev.voxle.core.audio;

import static org.junit.Assert.*;

import java.io.File;
import org.junit.Test;

/** Decodes 8 seconds of a 440 Hz tone and compares it with the original sine, before and after seeking. */
public class DecoderTest {
    @Test public void mp3() throws Exception { check("tone.mp3"); }
    @Test public void ogg() throws Exception { check("tone.ogg"); }
    @Test public void flac() throws Exception { check("tone.flac"); }
    @Test public void aac() throws Exception { check("tone.m4a"); }
    @Test public void alac() throws Exception { check("lossless.m4a"); }

    private static void check(String name) throws Exception {
        try (PcmSource s = Decoders.open(new File(DecoderTest.class.getResource("/" + name).toURI()))) {
            assertEquals(44100, s.sampleRate());
            assertEquals("gapless length", 8000, s.durationMs(), 1);
            for (long at : new long[] {0, 5000, 1234, 7000}) {
                assertEquals(at, s.seek(at), 1);
                float[] b = new float[2048];
                double sin = 0, cos = 0, all = 0;
                int n = 0;
                long first = at * 44100 / 1000;
                while (n < 20000) {
                    int r = s.read(b, 1024);
                    assertTrue(r > 0);
                    for (int i = 0; i < r; i++, n++) {
                        double w = 2 * Math.PI * 440 * (first + n) / 44100;
                        sin += b[i * 2] * Math.sin(w); cos += b[i * 2] * Math.cos(w); all += b[i * 2] * b[i * 2];
                    }
                }
                double tone = 2 * (sin * sin + cos * cos) / n;
                assertTrue(name + " is a clean tone: " + tone / all, tone / all > 0.995);
                assertTrue(name + " is in phase after seeking to " + at, sin > 0 && Math.abs(cos) < sin * 0.05);
            }
        }
    }
}
