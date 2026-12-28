package dev.voxle.core.sky;

import static org.junit.Assert.*;

import dev.voxle.core.Settings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ExpressionTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    @Test public void heldWordsGainLettersAndShortOnesDoNot() {
        Settings s = new Settings(tmp.getRoot().toPath());
        assertEquals("loooove", hold(s, "love", 1300));
        assertEquals("love", hold(s, "love", 400));
        assertEquals("knooow", hold(s, "know", 900));
        assertEquals("babyyy,", hold(s, "baby,", 1800));
        assertEquals("timmm".length() + 1, hold(s, "time", 900).length());
        assertEquals("hmm", hold(s, "hmm", 3000));
        assertEquals("Ooooh", hold(s, "Ooh", 900).replace("Oooooh", "Ooooh"));
        assertEquals("three syllables share the time", "forever", hold(s, "forever", 1500));
        assertEquals("a guessed time never stretches a word", 0, Expression.of("love", 0, 3000, false, null, s).extra);
        s.skyHold = false;
        assertEquals("love", hold(s, "love", 1300));
    }

    private static String hold(Settings s, String w, double ms) { Expression e = Expression.of(w, 0, ms, true, null, s); return e.held(w, e.extra); }

    @Test public void wordsMeanSomething() {
        assertEquals(Expression.Mood.LOVE, Expression.mood("Loooove,"));
        assertEquals(Expression.Mood.FIRE, Expression.mood("burnin'"));
        assertEquals(Expression.Mood.WATER, Expression.mood("(raining)"));
        assertEquals(Expression.Mood.NONE, Expression.mood("table"));
        for (Expression.Mood m : Expression.Mood.values()) Shapes.of(m);
    }

    @Test public void shoutsAndWhispers() {
        Settings s = new Settings(tmp.getRoot().toPath());
        assertTrue(Expression.of("HEY!", 0, 300, true, null, s).force > 0.5);
        assertTrue(Expression.of("(ooh)", 0, 300, true, null, s).force < 0);
        assertEquals(0, Expression.of("I", 0, 300, true, null, s).force, 0);
    }
}
