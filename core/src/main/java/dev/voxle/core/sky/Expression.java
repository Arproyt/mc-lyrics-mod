package dev.voxle.core.sky;

import dev.voxle.core.Settings;
import dev.voxle.core.audio.Voice;
import dev.voxle.core.lyrics.Timing;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** How one word is performed: held, high or low, loud or soft, and what it means. */
final class Expression {
    /** Small shapes a word can give off, and the movement and colour that go with them. */
    enum Mood {
        NONE(-1), LOVE(0xff5c8a), FIRE(0xff7a2e), COLD(0x9fe6ff), WATER(0x5aa8ff), STAR(0xffe27a), GOLD(0xffcf4a), MUSIC(-1), SMOKE(0xb9b4c8), FLOWER(0xffa8cf),
        UP(-1), DOWN(-1), SPIN(-1), SHAKE(-1), BREAK(-1), FADE(-1), GROW(-1), SMALL(-1), RED(0xff4a4a), BLUE(0x4f8dff), GREEN(0x5fe07a), PURPLE(0xb06bff), BLACK(0x6a6480), WHITE(0xffffff);
        final int tint;
        Mood(int tint) { this.tint = tint; }
    }

    static final Expression PLAIN = new Expression();

    Mood mood = Mood.NONE;
    /** From -1 for low notes to 1 for high ones. */
    float height;
    /** From -1 for whispered to 1 for shouted. */
    float force;
    /** How long the word is sung, in milliseconds, and the letters added while it is held. */
    double length;
    int extra;
    int vowel = -1;

    private static final Map<String, Mood> WORDS = new HashMap<String, Mood>();
    private static void add(Mood m, String words) { for (String w : words.split(" ")) WORDS.put(w, m); }
    static {
        add(Mood.LOVE, "love loves loved lover lovers loving lovin heart hearts kiss kisses kissing baby darling honey adore valentine sweetheart romance beloved");
        add(Mood.FIRE, "fire fires burn burns burning burnin burned flame flames hot heat blaze lit ignite hell devil inferno ashes smoulder");
        add(Mood.COLD, "cold ice icy freeze freezing frozen snow winter chill frost snowflake december christmas");
        add(Mood.WATER, "rain rains raining cry cries crying cryin cried tear tears ocean sea river water wave waves swim drown drowning flood storm pour wet");
        add(Mood.STAR, "star stars shine shines shining shinin sparkle glow glowing light lights bright brighter diamond diamonds magic wish moon moonlight sun sunshine sunlight dream dreams dreaming heaven angel angels galaxy");
        add(Mood.GOLD, "money gold golden cash rich dollar dollars crown king queen treasure bands");
        add(Mood.MUSIC, "sing sings singing singin song songs music melody radio dance dances dancing dancin beat bass drum drums guitar party");
        add(Mood.SMOKE, "smoke smoking ghost ghosts cloud clouds fog dust haze hazy fade fades fading lost shadow shadows haunted");
        add(Mood.FLOWER, "flower flowers rose roses bloom blooming spring garden petals beautiful pretty");
        add(Mood.UP, "up fly flies flying flyin high higher rise rising sky skies jump jumping climb float floating above wings lift away");
        add(Mood.DOWN, "down fall falls falling fallin fell low lower drop drops dropping sink sinking under below ground deep deeper lonely sad");
        add(Mood.SPIN, "around round turn turns turning spin spinning circle circles dizzy crazy roll rolling rollin tornado");
        add(Mood.SHAKE, "shake shaking scream screaming loud louder shout yell mad angry thunder earthquake scared fear fight war boom bang alarm noise");
        add(Mood.BREAK, "break breaks breaking broke broken shatter crash crashing cut cuts pieces apart ruin destroy hurt hurts pain");
        add(Mood.FADE, "gone leave leaves leaving left goodbye bye alone empty nothing disappear forget forgotten quiet silence whisper sleep sleeping");
        add(Mood.GROW, "big bigger giant huge world everything everybody everyone forever always strong stronger power greatest");
        add(Mood.SMALL, "small little tiny less");
        add(Mood.RED, "red blood bloody cherry");
        add(Mood.BLUE, "blue blues");
        add(Mood.GREEN, "green grass forest trees");
        add(Mood.PURPLE, "purple violet lavender");
        add(Mood.BLACK, "black dark darkness midnight night nights shade");
        add(Mood.WHITE, "white pure clean silver");
    }

    static Mood mood(String text) {
        for (String w : text.toLowerCase(Locale.ROOT).replace("'", "").replace("\u2019", "").split("[^\\p{L}]+")) {
            Mood m = WORDS.get(w);
            if (m == null) m = WORDS.get(w.replaceAll("(\\p{L})\\1{2,}", "$1")); // "loooove" is still love
            if (m != null) return m;
        }
        return Mood.NONE;
    }

    /** Works out one word. {@code end} is when the next one starts; {@code real} is false when both times are guesses. */
    static Expression of(String text, double start, double end, boolean real, Voice voice, Settings s) {
        Expression e = new Expression();
        e.length = Math.max(0, end - start);
        if (s.skyMeaning) e.mood = mood(text);
        String letters = text.replaceAll("[^\\p{L}]", "");
        if (s.skyMelody) {
            if (voice != null) {
                e.height = voice.height(start, end);
                e.force = Math.max(-1, Math.min(1, voice.strength(start, end) * 2 - 1)) * 0.8f;
            }
            if (text.indexOf('!') >= 0 || letters.length() > 2 && letters.equals(letters.toUpperCase(Locale.ROOT)) && !letters.equals(letters.toLowerCase(Locale.ROOT))) e.force = Math.max(e.force, 0.8f);
            if (text.startsWith("(")) e.force = Math.min(e.force, -0.6f); // backing vocals
        }
        if (s.skyHold && real && text.indexOf(' ') < 0) {
            double each = e.length / Timing.syllables(text);
            e.vowel = vowel(text);
            if (each > 620 && e.vowel >= 0) e.extra = (int) Math.max(1, Math.min(6, (each - 380) / 240));
        }
        return e;
    }

    /** The letter a singer would hold: the last vowel that is sounded. */
    static int vowel(String t) {
        String w = t.toLowerCase(Locale.ROOT);
        int end = w.length();
        while (end > 0 && !Character.isLetter(w.charAt(end - 1))) end--;
        int found = -1, before = -1;
        for (int i = 0; i < end; i++) if ("aeiouáéíóúàèìòùâêîôûäëïöüãõå".indexOf(w.charAt(i)) >= 0 || w.charAt(i) == 'y' && i > 0) { before = found; found = i; }
        if (found == end - 1 && found > 0 && w.charAt(found) == 'e' && before >= 0 && before < found - 1) found = before; // the silent e of "love"
        return found;
    }

    /** The word with {@code n} extra letters. */
    String held(String text, int n) {
        if (n <= 0 || vowel < 0) return text;
        StringBuilder b = new StringBuilder(text);
        char c = text.charAt(vowel);
        for (int i = 0; i < n; i++) b.insert(vowel + 1, Character.isUpperCase(c) && text.length() > 1 && !Character.isUpperCase(text.charAt(Math.min(text.length() - 1, vowel + 1))) ? Character.toLowerCase(c) : c);
        return b.toString();
    }
}
