package dev.voxle.core.sky;

import dev.voxle.core.Settings;
import dev.voxle.core.Settings.SkyEnter;
import dev.voxle.core.Settings.SkyExit;
import dev.voxle.core.Settings.SkyFont;
import dev.voxle.core.Settings.SkyIdle;
import dev.voxle.core.Settings.SkyLayout;
import dev.voxle.core.Settings.SkyMotion;

/** Complete Sky Lyrics styles: sky, arrangement, font, colours and movement in one click. */
public enum SkyLook {
    NEON("Neon pixels", "none", SkyLayout.SKY, SkyFont.PIXEL, SkyPreset.PINK_NEON, SkyMotion.FIXED, SkyEnter.POP, SkyIdle.FLOAT, SkyExit.DRIFT),
    ARENA("Slanted giants", "GALAXY", SkyLayout.WORLD, SkyFont.HEAVY, SkyPreset.LAVENDER, SkyMotion.FIXED, SkyEnter.SLAM, SkyIdle.FLOAT, SkyExit.FALL),
    BILLBOARD("Billboard", "TWILIGHT", SkyLayout.POSTER, SkyFont.SLIM, SkyPreset.CREAM, SkyMotion.FIXED, SkyEnter.UNFOLD, SkyIdle.STILL, SkyExit.SHRINK),
    RAINBOW("Over the rainbow", "COTTON", SkyLayout.ARCH, SkyFont.ROUND, SkyPreset.RAINBOW, SkyMotion.FIXED, SkyEnter.POP, SkyIdle.RIPPLE, SkyExit.FADE),
    CONSTELLATION("Constellation", "MIDNIGHT", SkyLayout.STARS, SkyFont.ELEGANT, SkyPreset.ICE, SkyMotion.FIXED, SkyEnter.FADE, SkyIdle.BREATHE, SkyExit.FADE),
    HYPER("Hyperspace", "INK", SkyLayout.RUSH, SkyFont.TECH, SkyPreset.CYBER, SkyMotion.FOLLOW, SkyEnter.FADE, SkyIdle.STILL, SkyExit.FADE),
    LANTERNS("Lantern night", "EMBER", SkyLayout.SKY, SkyFont.PEN, SkyPreset.GOLD, SkyMotion.LANTERN, SkyEnter.RISE, SkyIdle.SWAY, SkyExit.DRIFT),
    HOLLYWOOD("On the hills", "GOLDEN", SkyLayout.HORIZON, SkyFont.SLIM, SkyPreset.WHITE, SkyMotion.FIXED, SkyEnter.RISE, SkyIdle.STILL, SkyExit.FALL),
    KARAOKE("Karaoke ring", "VAPOR", SkyLayout.CAROUSEL, SkyFont.ARCADE, SkyPreset.CYBER, SkyMotion.FOLLOW, SkyEnter.FADE, SkyIdle.PULSE, SkyExit.FADE),
    CREDITS("Rolling credits", "INK", SkyLayout.CREDITS, SkyFont.SERIF, SkyPreset.GOLD, SkyMotion.FIXED, SkyEnter.FADE, SkyIdle.STILL, SkyExit.FADE),
    SPOTLIGHT("One word at a time", "BLOOD", SkyLayout.SPOTLIGHT, SkyFont.POSTER, SkyPreset.WHITE, SkyMotion.FOLLOW, SkyEnter.SLAM, SkyIdle.PULSE, SkyExit.ZOOM),
    PETALS("Petals", "BLOSSOM", SkyLayout.WAVE, SkyFont.PEN, SkyPreset.CHERRY, SkyMotion.WIND, SkyEnter.SWOOP, SkyIdle.SWAY, SkyExit.BLOWN),
    QUEST("Quest log", "none", SkyLayout.CAPTION, SkyFont.STORY, SkyPreset.WHITE, SkyMotion.FOLLOW, SkyEnter.FADE, SkyIdle.STILL, SkyExit.FADE),
    SUNSET("Sunset letters", "SUNSET", SkyLayout.CAPTION, SkyFont.HANDWRITTEN, SkyPreset.WHITE, SkyMotion.FOLLOW, SkyEnter.FADE, SkyIdle.STILL, SkyExit.FADE),
    VORTEX("Vortex", "NEBULA", SkyLayout.SPIRAL, SkyFont.HEAVY, SkyPreset.PURPLE_GALAXY, SkyMotion.ORBIT, SkyEnter.SPIN, SkyIdle.TURN, SkyExit.SCATTER),
    AURORA("Aurora drift", "AURORA", SkyLayout.WAVE, SkyFont.DECO, SkyPreset.MINT, SkyMotion.ORBIT, SkyEnter.RISE, SkyIdle.RIPPLE, SkyExit.DRIFT),
    TERMINAL("Terminal", "TOXIC", SkyLayout.STAIRS, SkyFont.TYPE, SkyPreset.LIME, SkyMotion.FIXED, SkyEnter.DROP, SkyIdle.JITTER, SkyExit.FALL),
    CLEAR("Clear view", "none", SkyLayout.SIDES, SkyFont.ROUND, SkyPreset.WHITE, SkyMotion.FOLLOW, SkyEnter.SWOOP, SkyIdle.STILL, SkyExit.FADE),
    BUBBLY("Bubble bath", "COTTON", SkyLayout.SKY, SkyFont.ROUND, SkyPreset.BUBBLEGUM, SkyMotion.FIXED, SkyEnter.BOUNCE, SkyIdle.JELLY, SkyExit.SHRINK),
    MELODY("Follow the tune", "MIDNIGHT", SkyLayout.MELODY, SkyFont.ROUND, SkyPreset.OCEAN, SkyMotion.FIXED, SkyEnter.BOUNCE, SkyIdle.STILL, SkyExit.FADE),
    TOWER("Block tower", "GOLDEN", SkyLayout.TOWER, SkyFont.BLOCKY, SkyPreset.BUTTER, SkyMotion.FIXED, SkyEnter.DROP, SkyIdle.STILL, SkyExit.FALL),
    RUNWAY("Runway", "EMBER", SkyLayout.RUNWAY, SkyFont.SERIF, SkyPreset.CREAM, SkyMotion.FIXED, SkyEnter.SWOOP, SkyIdle.BREATHE, SkyExit.BLOWN),
    COMIC("Comic page", "SUNSET", SkyLayout.WORLD, SkyFont.MARKER, SkyPreset.BUTTER, SkyMotion.FIXED, SkyEnter.SLAM, SkyIdle.PULSE, SkyExit.SCATTER),
    GRAPE("Grape soda", "GALAXY", SkyLayout.WAVE, SkyFont.ROUND, SkyPreset.GRAPE, SkyMotion.ORBIT, SkyEnter.BOUNCE, SkyIdle.JELLY, SkyExit.ZOOM),
    PEACH("Peach sky", "BLOSSOM", SkyLayout.ARCH, SkyFont.ELEGANT, SkyPreset.PEACH, SkyMotion.FIXED, SkyEnter.UNFOLD, SkyIdle.SWAY, SkyExit.DRIFT),
    CLUB("Strobe", "INK", SkyLayout.SPOTLIGHT, SkyFont.BOLD, SkyPreset.CYBER, SkyMotion.FOLLOW, SkyEnter.SLAM, SkyIdle.JITTER, SkyExit.SHRINK),
    EMERALD("Emerald city", "AURORA", SkyLayout.HORIZON, SkyFont.DECO, SkyPreset.EMERALD, SkyMotion.FIXED, SkyEnter.RISE, SkyIdle.RIPPLE, SkyExit.FADE),
    ARCADE("Insert coin", "VAPOR", SkyLayout.STAIRS, SkyFont.PIXEL, SkyPreset.LIME, SkyMotion.FIXED, SkyEnter.BOUNCE, SkyIdle.PULSE, SkyExit.SCATTER),
    DIARY("Diary page", "TWILIGHT", SkyLayout.CREDITS, SkyFont.PEN, SkyPreset.PEACH, SkyMotion.FIXED, SkyEnter.FADE, SkyIdle.STILL, SkyExit.FADE),
    COMET("Comets", "NEBULA", SkyLayout.RUSH, SkyFont.SLIM, SkyPreset.ICE, SkyMotion.FOLLOW, SkyEnter.SWOOP, SkyIdle.STILL, SkyExit.ZOOM);

    public final String label;
    public final String sky;
    public final SkyFont font;
    public final SkyPreset colors;
    private final SkyLayout layout;
    private final SkyMotion motion;
    private final SkyEnter enter;
    private final SkyIdle idle;
    private final SkyExit exit;

    SkyLook(String label, String sky, SkyLayout layout, SkyFont font, SkyPreset colors, SkyMotion motion, SkyEnter enter, SkyIdle idle, SkyExit exit) {
        this.label = label; this.sky = sky; this.layout = layout; this.font = font; this.colors = colors; this.motion = motion; this.enter = enter; this.idle = idle; this.exit = exit;
    }

    public void apply(Settings s) {
        colors.apply(s);
        s.customSky = sky;
        s.skyLayout = layout;
        s.skyFont = font;
        s.skyMotion = motion;
        s.skyEnter = enter;
        s.skyIdle = idle;
        s.skyExit = exit;
        s.skyIdleAmount = 1;
        s.skyScatter = this == BUBBLY ? 0.45f : layout == SkyLayout.SKY ? 0.8f : 0.7f;
        s.skySpacing = 1;
        s.skyRotation = layout == SkyLayout.WORLD ? 0.6f : layout == SkyLayout.SKY ? 0.45f : 0;
        s.skyShade = colors != SkyPreset.INK;
        s.changed();
    }

    public boolean matches(Settings s) { return s.customSky.equals(sky) && s.skyLayout == layout && s.skyFont == font && s.skyEnter == enter && s.skyIdle == idle && s.skyMotion == motion && colors.matches(s); }
}
