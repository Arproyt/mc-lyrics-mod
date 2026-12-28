package dev.voxle.core.lyrics;

import static org.junit.Assert.*;

import dev.voxle.core.model.Track;
import org.junit.Test;

public class SongNamesTest {
    private static Track t(String artist, String title) { return new Track("local", "x", title, artist, "", 200000, null); }

    private static void first(String artist, String title, String wantArtist, String wantTitle) {
        String[] g = SongNames.guesses(t(artist, title)).get(0);
        assertEquals(title, wantArtist + " / " + wantTitle, g[0] + " / " + g[1]);
    }

    @Test public void findsTheRealSong() {
        first("Kryd", "Katy Perry - Dark Horse (Kryd Hoodtrap Mylancore Remix) SLOWED", "Katy Perry", "Dark Horse");
        first("simpely", "flight facilities - crave you (sped up to perfection + intro looped)", "flight facilities", "crave you");
        first("Miguel", "Miguel - Sky Walker (Official Video) ft. Travis Scott", "Miguel", "Sky Walker");
        first("numbwrlld", "Justin Bieber - Ghost (slowed down)", "Justin Bieber", "Ghost");
        first("noamiri", "haiti babii- distractions ( s l o w e d + r e v e r b )", "haiti babii", "distractions");
        first("Kryd", "Justin Bieber - Beauty and a Beat (Kryd Hoodtrap With NO Mylancore)", "Justin Bieber", "Beauty and a Beat");
        first("panba", "drake - doing it wrong\ufe5dslowed + reverb\ufe5e", "drake", "doing it wrong");
        first("Some Artist", "Breaking Down", "Some Artist", "Breaking Down");
    }

    @Test public void knowsAlteredVersions() {
        assertEquals(SongNames.Speed.SLOWED, SongNames.speed(t("a", "b ( s l o w e d + r e v e r b )")));
        assertEquals(SongNames.Speed.FASTER, SongNames.speed(t("a", "b (Sped-Up)")));
        assertEquals(SongNames.Speed.NORMAL, SongNames.speed(t("a", "b")));
        assertTrue(SongNames.voiceless(t("a", "nuts instrumental (slowed)")));
        assertFalse(SongNames.voiceless(t("a", "Beauty and a Beat")));
    }

    @Test public void stretchKeepsTheText() {
        Lyrics l = LrcParser.parse(LrcParser.stretch("[00:10.00]<00:10.00>one <00:11.50>two\n[01:00.00]three", 1.25));
        assertEquals(12500, l.lines.get(0).startMs, 1);
        assertEquals(14375, l.lines.get(0).words.get(1).startMs, 1);
        assertEquals(75000, l.lines.get(1).startMs, 1);
        assertEquals("three", l.lines.get(1).text);
    }
}
