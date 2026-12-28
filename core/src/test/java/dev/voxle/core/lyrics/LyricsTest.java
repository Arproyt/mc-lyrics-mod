package dev.voxle.core.lyrics;

import static org.junit.Assert.*;

import org.junit.Test;

public class LyricsTest {
    @Test public void linesRepeatsOffsetsAndGaps() {
        Lyrics l = LrcParser.parse("\ufeff[ar:Someone]\r\n[offset:+500]\r\n[00:10.50][01:00.00] hello  there \r\n[00:12.5]\r\n[00:20.123]next");
        assertTrue(l.synced);
        assertEquals(3, l.lines.size());
        assertEquals(10000, l.lines.get(0).startMs);
        assertEquals("the empty stamp ends the line", 12000, l.lines.get(0).endMs);
        assertEquals("hello there", l.lines.get(0).text);
        assertEquals(19623, l.lines.get(1).startMs);
        assertEquals(59500, l.lines.get(2).startMs);
        assertEquals(-1, l.indexAt(9999));
        assertEquals(0, l.indexAt(10000));
        assertEquals(1, l.indexAt(59499));
    }

    @Test public void wordTimestamps() {
        Lyrics l = LrcParser.parse("[00:01.00]<00:01.00>float <00:02.00>on <00:03.00>\n[00:05.00]plain line");
        Lyrics.Line a = l.lines.get(0);
        assertEquals("float on", a.text);
        assertEquals(2, a.words.size());
        assertEquals(3000, a.words.get(1).endMs);
        assertEquals(3, Lyrics.sungChars(a, 1500), 0.01);
        assertEquals(0, Lyrics.sungChars(a, 900), 0.01);
        assertTrue("falls back to line timing", l.lines.get(1).words.isEmpty());
    }

    @Test public void plainTextIsNotSynced() {
        Lyrics l = LrcParser.parse("one\n\ntwo");
        assertFalse(l.synced);
        assertEquals(2, l.lines.size());
        assertTrue(LrcParser.parse("").isEmpty());
    }
}
