package dev.voxle.core;

import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** User preferences. Fields are volatile: the UI thread writes them and the render thread reads them. */
public final class Settings {
    /** How floating words relate to the player. */
    public enum SkyMotion { FIXED, FOLLOW, ORBIT, WIND, LANTERN }
    public enum SkyColors { SOLID, GRADIENT, RAINBOW }
    /** How the words of a line are arranged. SKY: rows above the horizon. WORLD: large words standing around the player. CAPTION: small, by the crosshair. */
    public enum SkyLayout { SKY, WORLD, CAPTION, ARCH, SPIRAL, CAROUSEL, POSTER, WAVE, RUSH, SPOTLIGHT, CREDITS, STAIRS, STARS, HORIZON, SIDES, MELODY, TOWER, RUNWAY }
    /** How a word arrives, what it does while it is there, and how it leaves. */
    public enum SkyEnter { FADE, POP, DROP, RISE, SLAM, SWOOP, SPIN, UNFOLD, BOUNCE }
    public enum SkyIdle { FLOAT, STILL, PULSE, RIPPLE, SWAY, JITTER, BREATHE, TURN, JELLY }
    public enum SkyExit { DRIFT, FADE, FALL, ZOOM, SCATTER, SHRINK, BLOWN }
    public enum SkyFont { ROUND, HEAVY, POSTER, MARKER, HANDWRITTEN, PIXEL, ELEGANT, BLOCKY, SERIF, ARCADE, TECH, TYPE, PEN, DECO, BOLD, SLIM, STORY }
    public enum SkyTime { ALWAYS, NIGHT, DAY }
    /** How much of Minecraft's own HUD stays visible in Sky Lyrics Mode. */
    public enum GameHud { FULL, ESSENTIAL, NONE }

    public volatile float volume = 0.7f;
    public volatile boolean shuffle;
    public volatile int repeat;
    public volatile boolean muteGameMusic = true;

    public volatile DisplayMode defaultMode = DisplayMode.PLAYER;
    public volatile boolean trackToast = true;
    /** Multiplier for every animation; 0 turns motion off. */
    public volatile float animationSpeed = 1f;

    public volatile GameHud gameHud = GameHud.ESSENTIAL;
    public volatile SkyMotion skyMotion = SkyMotion.FIXED;
    public volatile SkyLayout skyLayout = SkyLayout.SKY;
    public volatile SkyFont skyFont = SkyFont.PIXEL;
    public volatile SkyEnter skyEnter = SkyEnter.POP;
    public volatile SkyIdle skyIdle = SkyIdle.FLOAT;
    public volatile SkyExit skyExit = SkyExit.DRIFT;
    /** Strength of the idle movement. */
    public volatile float skyIdleAmount = 1f;
    /** How much words swell with the music; 0 turns it off. */
    public volatile float skyBeat = 0.4f;
    /** Turns the custom sky; 1 is one turn in 50 minutes. */
    public volatile float skySpin = 1f;
    /** Name of a custom sky, or "none" for Minecraft's own. */
    public volatile String customSky = "none";
    /** Bar at the top of the screen with the frame rate, song, lyric and ping. */
    public volatile boolean topBar = true;
    public volatile boolean topBarStats = true;
    /** Subtle audio-reactive visualizer bars along the bottom edge while music plays locally. */
    public volatile boolean hudVisualizer = true;
    public enum VisualizerStyle { BARS, MIRROR, WAVE, MINIMAL }
    public volatile VisualizerStyle visualizerStyle = VisualizerStyle.BARS;
    /** Show a compact countdown pill when the sleep timer is active. */
    public volatile boolean hudSleepTimer = true;
    /** The design of what is shown while playing, and where: 0 is left or top, 1 right or bottom. */
    public enum HudStyle { BAR, BUDDY, CLOUD, TAPE, RECORD, HANDHELD, TICKET, WORDS, EDGE }
    public volatile HudStyle hudStyle = HudStyle.BUDDY;
    public volatile float hudX = 0.5f, hudY = 0, hudOpacity = 1;
    public volatile boolean hudCoverColors;
    public volatile String hudBuddy = "cube";
    /** Bed Wars mode: switched on by itself, quieter music after a hit, and how little is shown. */
    public volatile boolean bedAuto = true, bedHide = true, bedLyrics;
    public volatile float bedDuck = 0.6f, bedOpacity = 0.6f;
    /** Upper left, upper right, lower left, lower right. */
    public volatile int bedCorner = 0;
    public volatile float topBarScale = 1f;
    public volatile SkyTime skyTime = SkyTime.ALWAYS;
    public volatile SkyColors skyColors = SkyColors.GRADIENT;
    public volatile int skyColorA = 0xff4fb4;
    public volatile int skyColorB = 0xffa05f;
    public volatile float skyGlow = 1.15f;
    public volatile float skySize = 1f;
    public volatile float skyOpacity = 1f;
    /** Gap between words; 1 is the default. */
    public volatile float skySpacing = 1.15f;
    /** How far words stray from tidy rows, 0 to 1. */
    public volatile float skyScatter = 0.85f;
    /** Tilt of individual words, 0 to 1. */
    public volatile float skyRotation = 0.5f;
    public volatile float skyMoveSpeed = 1f;
    /** Length of fades and follow lag; 1 is the default. */
    public volatile float skySmoothness = 1f;
    /** Blocks from the player. */
    public volatile float skyDistance = 28f;
    /** Degrees above the horizon. */
    public volatile float skyHeight = 27f;
    /** Degrees right of where the player is facing. */
    public volatile float skySide = 0f;
    public volatile int skyMaxWords = 12;
    public volatile boolean skyPreview;
    public volatile boolean skyThroughBlocks;
    /** Soft dark halo that keeps words readable against a bright sky. */
    public volatile boolean skyShade = true;
    /** Positive values show lyrics earlier; useful with Bluetooth headphones. */
    public volatile int lyricOffsetMs;
    /** How strongly words act out the way they are sung, 0 to 1.5, and which parts of that are wanted. */
    public volatile float skyExpress = 1f;
    public volatile boolean skyHold = true, skyMelody = true, skyMeaning = true, skyParticles = true;
    /** For weak computers: fewer frames for everything decorative, and none of the background work. */
    public volatile boolean lite;
    /** Most frames a second for the parts Voxle animates itself while {@link #lite} is on. */
    public volatile int liteFps = 30;
    public volatile boolean onlineLyrics = true;

    public volatile String provider = "local";
    public volatile String spotifyClientId = "";
    public volatile boolean mediaSessionEnabled;
    public volatile String mediaSessionApp = "";

    // Sound effects. They apply to songs Voxle decodes itself.
    public volatile float speed = 1f;
    public volatile float pitch = 0f;
    public volatile boolean linkPitch = true;
    /** Shorter clips are treated as sound effects and left out of the library; 0 keeps everything. */
    public volatile int minSeconds = 30;
    public volatile boolean skipEffectFolders = true;
    public volatile boolean keepEffects = true;
    public volatile boolean reverbOn;
    public volatile float reverb = 0.5f;
    public volatile boolean eqOn;
    /** Replaced as a whole, never edited in place. */
    public volatile float[] eq = new float[10];

    // Look.
    /** When true the accent follows the cover; otherwise {@link #accent} is used. */
    public volatile boolean accentFromCover;
    public volatile int accent = 0xffcf4f;
    /** "none", the name of a built-in wallpaper, or "file". */
    public volatile String wallpaper = "skyline";
    public volatile String wallpaperPath = "";
    public volatile float wallpaperDim = 0f;
    public volatile float wallpaperBlur = 0.15f;
    public volatile float uiScale = 1f;

    /** Id of the chosen theme, and the player's own changes to it as JSON. */
    public volatile String theme = "skyline";
    public volatile String themeEdits = "";
    /** Pictures placed on the player, as a JSON list. */
    public volatile String stickers = "[]";
    /** Shows every option instead of the everyday ones. */
    public volatile boolean advanced;

    /** Looks up artist photos and missing covers by name. */
    public volatile boolean onlinePictures = true;
    /** Where whole songs from the public search play: AUTO, SPOTIFY, YOUTUBE or SAMPLE. */
    public volatile String fullSongs = "AUTO";
    public volatile String spotifyPlaylists = "";

    public volatile String youtubeKey = "";
    /** Only identifiers are stored; titles and songs are fetched again each time. */
    public volatile String youtubePlaylists = "";
    public volatile boolean discordEnabled;
    public volatile String discordAppId = "";

    /** The sound settings as the audio engine wants them. */
    public dev.voxle.core.audio.Effects effects() {
        return new dev.voxle.core.audio.Effects(speed, linkPitch ? dev.voxle.core.audio.Effects.vinylPitch(speed) : pitch, reverbOn ? reverb : 0, eqOn ? eq : new float[10]);
    }

    private final Path file;
    private volatile boolean dirty;

    public Settings(Path dataDir) {
        file = dataDir.resolve("settings.json");
        load();
    }

    private static float clamp(double v, float lo, float hi) { return (float) Math.max(lo, Math.min(hi, v)); }

    private static String text(Object m, String key, String def) { String s = Json.str(m, key); return s == null ? def : s; }

    private static <E extends Enum<E>> E pick(Class<E> type, String name, E def) {
        if (name != null) for (E e : type.getEnumConstants()) if (e.name().equals(name)) return e;
        return def;
    }

    private void jelly() { theme = "jelly"; if (!wallpaper.equals("file")) wallpaper = "candy"; accent = 0xffe066; accentFromCover = false; }

    private void load() {
        if (!Files.exists(file)) { jelly(); return; }
        try {
            Map<String, Object> m = Json.parseObject(Files2.read(file));
            volume = clamp(Json.num(m, volume, "volume"), 0, 1);
            shuffle = Json.bool(m, shuffle, "shuffle");
            repeat = (int) clamp(Json.num(m, repeat, "repeat"), 0, 2);
            muteGameMusic = Json.bool(m, muteGameMusic, "muteGameMusic");
            defaultMode = pick(DisplayMode.class, Json.str(m, "defaultMode"), defaultMode);
            trackToast = Json.bool(m, trackToast, "trackToast");
            animationSpeed = clamp(Json.num(m, animationSpeed, "animationSpeed"), 0, 2);
            gameHud = pick(GameHud.class, Json.str(m, "gameHud"), gameHud);
            skyMotion = pick(SkyMotion.class, Json.str(m, "skyMotion"), skyMotion);
            minSeconds = (int) clamp(Json.num(m, minSeconds, "minSeconds"), 0, 120);
            skipEffectFolders = Json.bool(m, skipEffectFolders, "skipEffectFolders");
            skyEnter = pick(SkyEnter.class, Json.str(m, "skyEnter"), skyEnter);
            skyIdle = pick(SkyIdle.class, Json.str(m, "skyIdle"), skyIdle);
            skyExit = pick(SkyExit.class, Json.str(m, "skyExit"), skyExit);
            skyIdleAmount = clamp(Json.num(m, skyIdleAmount, "skyIdleAmount"), 0, 2);
            skyBeat = clamp(Json.num(m, skyBeat, "skyBeat"), 0, 1);
            skySpin = clamp(Json.num(m, skySpin, "skySpin"), 0, 40);
            skyLayout = pick(SkyLayout.class, Json.str(m, "skyLayout"), skyLayout);
            skyFont = pick(SkyFont.class, Json.str(m, "skyFont"), skyFont);
            customSky = text(m, "customSky", customSky);
            topBar = Json.bool(m, topBar, "topBar");
            topBarStats = Json.bool(m, topBarStats, "topBarStats");
            hudVisualizer = Json.bool(m, hudVisualizer, "hudVisualizer");
            visualizerStyle = pick(VisualizerStyle.class, Json.str(m, "visualizerStyle"), visualizerStyle);
            hudSleepTimer = Json.bool(m, hudSleepTimer, "hudSleepTimer");
            topBarScale = clamp(Json.num(m, topBarScale, "topBarScale"), 0.6f, 1.8f);
            skyTime = pick(SkyTime.class, Json.str(m, "skyTime"), skyTime);
            skyColors = pick(SkyColors.class, Json.str(m, "skyColors"), skyColors);
            skyColorA = (int) Json.num(m, skyColorA, "skyColorA") & 0xffffff;
            skyColorB = (int) Json.num(m, skyColorB, "skyColorB") & 0xffffff;
            skyGlow = clamp(Json.num(m, skyGlow, "skyGlow"), 0, 2);
            skySize = clamp(Json.num(m, skySize, "skySize"), 0.5f, 2);
            skyOpacity = clamp(Json.num(m, skyOpacity, "skyOpacity"), 0.1f, 1);
            skySpacing = clamp(Json.num(m, skySpacing, "skySpacing"), 0.5f, 2);
            skyScatter = clamp(Json.num(m, skyScatter, "skyScatter"), 0, 1);
            skyRotation = clamp(Json.num(m, skyRotation, "skyRotation"), 0, 1);
            skyMoveSpeed = clamp(Json.num(m, skyMoveSpeed, "skyMoveSpeed"), 0, 2);
            skySmoothness = clamp(Json.num(m, skySmoothness, "skySmoothness"), 0.2f, 2);
            skyDistance = clamp(Json.num(m, skyDistance, "skyDistance"), 8, 96);
            skyHeight = clamp(Json.num(m, skyHeight, "skyHeight"), 12, 65);
            skySide = clamp(Json.num(m, skySide, "skySide"), -60, 60);
            skyMaxWords = (int) clamp(Json.num(m, skyMaxWords, "skyMaxWords"), 3, 30);
            skyPreview = Json.bool(m, skyPreview, "skyPreview");
            skyThroughBlocks = Json.bool(m, skyThroughBlocks, "skyThroughBlocks");
            skyShade = Json.bool(m, skyShade, "skyShade");
            lyricOffsetMs = (int) clamp(Json.num(m, lyricOffsetMs, "lyricOffsetMs"), -2000, 2000);
            hudStyle = pick(HudStyle.class, Json.str(m, "hudStyle"), hudStyle);
            hudX = clamp(Json.num(m, hudX, "hudX"), 0, 1);
            hudY = clamp(Json.num(m, hudY, "hudY"), 0, 1);
            hudOpacity = clamp(Json.num(m, hudOpacity, "hudOpacity"), 0.2f, 1);
            hudCoverColors = Json.bool(m, hudCoverColors, "hudCoverColors");
            hudBuddy = text(m, "hudBuddy", hudBuddy);
            bedAuto = Json.bool(m, bedAuto, "bedAuto");
            bedHide = Json.bool(m, bedHide, "bedHide");
            bedLyrics = Json.bool(m, bedLyrics, "bedLyrics");
            bedDuck = clamp(Json.num(m, bedDuck, "bedDuck"), 0, 1);
            bedOpacity = clamp(Json.num(m, bedOpacity, "bedOpacity"), 0.15f, 1);
            bedCorner = (int) clamp(Json.num(m, bedCorner, "bedCorner"), 0, 3);
            skyExpress = clamp(Json.num(m, skyExpress, "skyExpress"), 0, 1.5f);
            skyHold = Json.bool(m, skyHold, "skyHold");
            skyMelody = Json.bool(m, skyMelody, "skyMelody");
            skyMeaning = Json.bool(m, skyMeaning, "skyMeaning");
            skyParticles = Json.bool(m, skyParticles, "skyParticles");
            lite = Json.bool(m, lite, "lite");
            liteFps = (int) clamp(Json.num(m, liteFps, "liteFps"), 10, 60);
            onlineLyrics = Json.bool(m, onlineLyrics, "onlineLyrics");
            provider = Json.str(m, "provider") == null ? provider : Json.str(m, "provider");
            spotifyClientId = Json.str(m, "spotifyClientId") == null ? "" : Json.str(m, "spotifyClientId");
            mediaSessionEnabled = Json.bool(m, mediaSessionEnabled, "mediaSessionEnabled");
            speed = clamp(Json.num(m, speed, "speed"), 0.5f, 2);
            pitch = clamp(Json.num(m, pitch, "pitch"), -12, 12);
            linkPitch = Json.bool(m, linkPitch, "linkPitch");
            keepEffects = Json.bool(m, keepEffects, "keepEffects");
            reverbOn = Json.bool(m, reverbOn, "reverbOn");
            reverb = clamp(Json.num(m, reverb, "reverb"), 0, 1);
            eqOn = Json.bool(m, eqOn, "eqOn");
            float[] bands = new float[10];
            java.util.List<?> saved = Json.list(m, "eq");
            for (int i = 0; i < Math.min(10, saved.size()); i++) if (saved.get(i) instanceof Number) bands[i] = clamp(((Number) saved.get(i)).doubleValue(), -12, 12);
            eq = bands;
            accentFromCover = Json.bool(m, accentFromCover, "accentFromCover");
            accent = (int) Json.num(m, accent, "accent") & 0xffffff;
            wallpaper = text(m, "wallpaper", wallpaper);
            if (m.get("minSeconds") == null && wallpaper.equals("aurora")) wallpaper = "cover"; // the old default
            wallpaperPath = text(m, "wallpaperPath", "");
            wallpaperDim = clamp(Json.num(m, wallpaperDim, "wallpaperDim"), 0, 0.9f);
            wallpaperBlur = clamp(Json.num(m, wallpaperBlur, "wallpaperBlur"), 0, 1);
            uiScale = clamp(Json.num(m, uiScale, "uiScale"), 0.7f, 1.6f);
            theme = text(m, "theme", "");
            if (theme.isEmpty()) { theme = "skyline"; if (!wallpaper.equals("file")) wallpaper = "skyline"; accent = 0xffcf4f; accentFromCover = false; wallpaperDim = 0; } // first start with themes
            themeEdits = text(m, "themeEdits", "");
            if (m.get("hudStyle") == null && theme.equals("skyline") && themeEdits.isEmpty()) jelly(); // the first start with version 0.5: whoever kept the standard look gets the new one
            stickers = text(m, "stickers", "[]");
            advanced = Json.bool(m, advanced, "advanced");
            onlinePictures = Json.bool(m, onlinePictures, "onlinePictures");
            fullSongs = text(m, "fullSongs", fullSongs);
            spotifyPlaylists = text(m, "spotifyPlaylists", "");
            youtubeKey = text(m, "youtubeKey", "");
            youtubePlaylists = text(m, "youtubePlaylists", "");
            discordEnabled = Json.bool(m, discordEnabled, "discordEnabled");
            discordAppId = text(m, "discordAppId", "");
            mediaSessionApp = Json.str(m, "mediaSessionApp") == null ? "" : Json.str(m, "mediaSessionApp");
        } catch (IOException | RuntimeException e) {
            Log.warn("settings.json is unreadable; using defaults", e);
        }
    }

    /** Marks the settings as changed; they are written on the next {@link #flush}. */
    public void changed() { dirty = true; }

    public void flush() {
        if (!dirty) return;
        dirty = false;
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("volume", volume);
        m.put("shuffle", shuffle);
        m.put("repeat", repeat);
        m.put("muteGameMusic", muteGameMusic);
        m.put("defaultMode", defaultMode.name());
        m.put("trackToast", trackToast);
        m.put("animationSpeed", animationSpeed);
        m.put("gameHud", gameHud.name());
        m.put("skyMotion", skyMotion.name());
        m.put("minSeconds", minSeconds);
        m.put("skipEffectFolders", skipEffectFolders);
        m.put("skyLayout", skyLayout.name());
        m.put("skyEnter", skyEnter.name());
        m.put("skyIdle", skyIdle.name());
        m.put("skyExit", skyExit.name());
        m.put("skyIdleAmount", skyIdleAmount);
        m.put("skyBeat", skyBeat);
        m.put("skySpin", skySpin);
        m.put("skyFont", skyFont.name());
        m.put("customSky", customSky);
        m.put("topBar", topBar);
        m.put("topBarStats", topBarStats);
        m.put("hudVisualizer", hudVisualizer);
        m.put("visualizerStyle", visualizerStyle.name());
        m.put("hudSleepTimer", hudSleepTimer);
        m.put("topBarScale", topBarScale);
        m.put("skyTime", skyTime.name());
        m.put("skyColors", skyColors.name());
        m.put("skyColorA", skyColorA);
        m.put("skyColorB", skyColorB);
        m.put("skyGlow", skyGlow);
        m.put("skySize", skySize);
        m.put("skyOpacity", skyOpacity);
        m.put("skySpacing", skySpacing);
        m.put("skyScatter", skyScatter);
        m.put("skyRotation", skyRotation);
        m.put("theme", theme);
        m.put("themeEdits", themeEdits);
        m.put("stickers", stickers);
        m.put("advanced", advanced);
        m.put("onlinePictures", onlinePictures);
        m.put("fullSongs", fullSongs);
        m.put("spotifyPlaylists", spotifyPlaylists);
        m.put("skyMoveSpeed", skyMoveSpeed);
        m.put("skySmoothness", skySmoothness);
        m.put("skyDistance", skyDistance);
        m.put("skyHeight", skyHeight);
        m.put("skySide", skySide);
        m.put("skyMaxWords", skyMaxWords);
        m.put("skyPreview", skyPreview);
        m.put("skyThroughBlocks", skyThroughBlocks);
        m.put("skyShade", skyShade);
        m.put("lyricOffsetMs", lyricOffsetMs);
        m.put("hudStyle", hudStyle.name());
        m.put("hudX", hudX);
        m.put("hudY", hudY);
        m.put("hudOpacity", hudOpacity);
        m.put("hudCoverColors", hudCoverColors);
        m.put("hudBuddy", hudBuddy);
        m.put("bedAuto", bedAuto);
        m.put("bedHide", bedHide);
        m.put("bedLyrics", bedLyrics);
        m.put("bedDuck", bedDuck);
        m.put("bedOpacity", bedOpacity);
        m.put("bedCorner", bedCorner);
        m.put("skyExpress", skyExpress);
        m.put("skyHold", skyHold);
        m.put("skyMelody", skyMelody);
        m.put("skyMeaning", skyMeaning);
        m.put("skyParticles", skyParticles);
        m.put("lite", lite);
        m.put("liteFps", liteFps);
        m.put("onlineLyrics", onlineLyrics);
        m.put("provider", provider);
        m.put("spotifyClientId", spotifyClientId);
        m.put("mediaSessionEnabled", mediaSessionEnabled);
        m.put("mediaSessionApp", mediaSessionApp);
        m.put("speed", speed);
        m.put("pitch", pitch);
        m.put("linkPitch", linkPitch);
        m.put("keepEffects", keepEffects);
        m.put("reverbOn", reverbOn);
        m.put("reverb", reverb);
        m.put("eqOn", eqOn);
        java.util.List<Object> bands = new java.util.ArrayList<Object>();
        for (float b : eq) bands.add(b);
        m.put("eq", bands);
        m.put("accentFromCover", accentFromCover);
        m.put("accent", accent);
        m.put("wallpaper", wallpaper);
        m.put("wallpaperPath", wallpaperPath);
        m.put("wallpaperDim", wallpaperDim);
        m.put("wallpaperBlur", wallpaperBlur);
        m.put("uiScale", uiScale);
        m.put("youtubeKey", youtubeKey);
        m.put("youtubePlaylists", youtubePlaylists);
        m.put("discordEnabled", discordEnabled);
        m.put("discordAppId", discordAppId);
        try { Files2.writeAtomic(file, Json.write(m)); }
        catch (IOException e) { Log.warn("Could not save settings", e); }
    }
}
