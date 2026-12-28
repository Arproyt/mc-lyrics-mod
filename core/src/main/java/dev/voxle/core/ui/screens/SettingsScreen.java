package dev.voxle.core.ui.screens;

import dev.voxle.core.Platform;
import dev.voxle.core.Settings;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.provider.MediaSessionProvider;
import dev.voxle.core.provider.SpotifyProvider;
import dev.voxle.core.sky.SkyDome;
import dev.voxle.core.sky.SkyLook;
import dev.voxle.core.sky.SkyPreset;
import dev.voxle.core.sky.SkyPreview;
import dev.voxle.core.ui.Icons;
import dev.voxle.core.ui.PlayerApp;
import dev.voxle.core.ui.Theme;
import dev.voxle.core.ui.Ui;
import java.awt.Color;
import java.util.List;

/** All preferences, grouped into tabs. Every change applies immediately and is saved automatically. */
public final class SettingsScreen extends Options implements PlayerApp.Screen {
    private int tab;
    private float lastHeight = 900;

    private static final String[] TABS = {"General", "On screen", "Sky Lyrics", "Sound", "Services", "Keys", "About"};
    private static final int GENERAL = 0, HUD = 1, SKY = 2, SOUND = 3, SERVICES = 4, KEYS = 5;
    private Object seenArg = this;

    @Override public void draw(PlayerApp p, Ui ui, float x, float y, float w, float h) {
        on(p, ui, x + 28, Math.min(w - 56, tab == SKY ? 1560 : 1100));
        if (p.arg() != seenArg) { seenArg = p.arg(); if ("services".equals(seenArg)) tab = SERVICES; else if ("sky".equals(seenArg)) tab = SKY; else if ("sound".equals(seenArg)) tab = SOUND; else if ("hud".equals(seenArg)) tab = HUD; }
        ui.text("Settings", this.x, y + 50, Theme.DISPLAY, 34, Theme.TEXT, this.w);
        int hit = ui.segmented("settab", this.x, y + 68, TABS, tab);
        if (hit >= 0) { tab = hit; ui.jumpTo("set", 0); }
        String[] modes = {"Simple", "Advanced"};
        if (tab == GENERAL || tab == SKY || tab == SOUND) { int m = ui.segmented("setadv", this.x + this.w - ui.segmentedWidth(modes) - 8, y + 68, modes, s.advanced ? 1 : 0); if (m >= 0) { s.advanced = m == 1; s.changed(); } }
        float top = y + 114;
        if (tab == SKY) top += preview(this.x, top, this.w - 8, Math.min(270, h * 0.34f)) + 8;
        if (tab == HUD) top += game(this.x, top, Math.min(this.w - 8, h * 0.44f * 16 / 9), h * 0.44f) + 10;
        float vh = y + h - top;
        cy = top - ui.beginScroll("set" + tab, x, top, w, vh, lastHeight) + 4;
        float start = cy;
        if (tab == GENERAL) general(); else if (tab == HUD) hud(); else if (tab == SKY) sky(); else if (tab == SOUND) sound(); else if (tab == SERVICES) services(); else if (tab == KEYS) keys(); else about();
        lastHeight = cy - start + 34;
        ui.endScroll();
    }

    // ---- what is on screen while playing ----

    private static final String[] HUDS = {"Bar", "Buddy", "Cloud", "Cassette", "Record", "Handheld", "Ticket", "Just words", "Edge"};
    private static final String[] HUD_HINTS = {"One tidy line at the top", "A little friend bobs to the beat and says every word", "Soft bubbles that breathe with the music", "The tape really winds from one reel to the other", "Slides out of its sleeve while it plays", "A pocket game with a green screen", "A gig ticket whose bar code is the sound", "No box, only the line being sung", "Sound runs along the edge of the screen"};
    private dev.voxle.core.ui.HudPreview screen;
    private float grabX = -1, grabY;

    /** A small picture of the game with the real display on it; it can be dragged. */
    private float game(float px, float py, float pw, float ph) {
        if (screen == null) screen = new dev.voxle.core.ui.HudPreview(p.app);
        ui.banner(p.wallpapers.strip(dev.voxle.core.ui.Scenes.HILLS), "hudprev", px, py, pw, ph, 14);
        float u = ph / 240; // the hotbar, for scale
        ui.g.setColor(new Color(0, 0, 0, 120)); ui.g.fill(new java.awt.geom.Rectangle2D.Float(px + pw / 2 - 91 * u, py + ph - 24 * u, 182 * u, 22 * u));
        for (int i = 0; i < 9; i++) { ui.g.setColor(new Color(255, 255, 255, 40)); ui.g.fill(new java.awt.geom.Rectangle2D.Float(px + pw / 2 + (-89 + i * 20) * u, py + ph - 22 * u, 18 * u, 18 * u)); }
        p.live((c, lx, ly, lw, lh, dt) -> screen.draw(c, lx, ly, lw, lh), px, py, pw, ph);
        float hw = screen.width * pw, hh = screen.height * ph, hx = px + screen.left * pw, hy = py + screen.top * ph;
        if (ui.pressed && ui.mx >= px && ui.my >= py && ui.mx < px + pw && ui.my < py + ph) { boolean on = ui.mx >= hx && ui.my >= hy && ui.mx < hx + hw && ui.my < hy + hh; grabX = on ? ui.mx - hx : hw / 2; grabY = on ? ui.my - hy : hh / 2; }
        if (!ui.down) grabX = -1;
        if (grabX >= 0) {
            s.hudX = snap((ui.mx - grabX - px) / Math.max(1, pw - hw));
            s.hudY = snap((ui.my - grabY - py) / Math.max(1, ph - hh));
            s.changed();
            ui.keepMoving();
        }
        float tx = px + pw + 22;
        if (x + w - tx > 180) {
            ui.text(HUDS[s.hudStyle.ordinal()], tx, py + 34, Theme.DISPLAY, 26, Theme.TEXT, x + w - tx);
            ui.paragraph(HUD_HINTS[s.hudStyle.ordinal()], tx, py + 62, 15, 21, Theme.MUTED, x + w - tx);
            ui.paragraph("Drag it anywhere on the picture. It sticks to the edges and the middle.", tx, py + 128, 14, 20, Theme.FAINT, x + w - tx);
        }
        return ph;
    }

    private static float snap(float v) { v = Math.max(0, Math.min(1, v)); return Math.abs(v - 0.5f) < 0.03f ? 0.5f : v < 0.03f ? 0 : v > 0.97f ? 1 : v; }

    private void hud() {
        s.topBar = toggle("Show the song while I play", null, s.topBar);
        label("Design");
        s.hudStyle = Settings.HudStyle.values()[chips("hud", HUDS, s.hudStyle.ordinal())];
        if (s.hudStyle == Settings.HudStyle.BUDDY) {
            label("Buddy");
            String[] n = PlayerApp.builtStickers();
            int b = Math.max(0, java.util.Arrays.asList(n).indexOf(s.hudBuddy)), c = chips("bud", PlayerApp.builtStickerLabels(), b);
            if (c != b) { s.hudBuddy = n[c]; s.changed(); }
        }
        s.topBarScale = slider("Size", null, s.topBarScale, 0.6f, 1.8f, pct(s.topBarScale));
        s.hudOpacity = slider("Opacity", null, s.hudOpacity, 0.2f, 1, pct(s.hudOpacity));
        s.hudCoverColors = toggle("Colors from the cover", "For the bar and the cloud", s.hudCoverColors);
        s.topBarStats = toggle("Show FPS and ping", null, s.topBarStats);
        s.hudVisualizer = toggle("Audio visualizer", "Real 12-band spectrum in the bottom-left while playing local music", s.hudVisualizer);
        if (s.hudVisualizer) {
            label("Visualizer style");
            String[] vis = {"Bars", "Mirror", "Wave", "Minimal"};
            s.visualizerStyle = Settings.VisualizerStyle.values()[chips("vis", vis, s.visualizerStyle.ordinal())];
        }
        s.hudSleepTimer = toggle("Show sleep timer countdown", "Compact pill in the bottom-left while a timer is running", s.hudSleepTimer);
        if (!p.app.platform.bedWars()) return;
        heading("Bed Wars mode");
        cy = ui.paragraph("One small, still line in a corner. No words in the sky, no pop-ups, no custom sky. Press N in the game, or let it switch by itself.", x, cy + 2, 14.5f, 21, Theme.MUTED, Math.min(w, 760)) + 2;
        s.bedAuto = toggle("Turn on by itself", "When the game's scoreboard says Bed Wars, and off again afterwards", s.bedAuto);
        s.bedCorner = choice("Corner", null, new String[] {"Top left", "Top right", "Bottom left", "Bottom right"}, s.bedCorner);
        s.bedLyrics = toggle("Show the line being sung", "Otherwise only the song's name", s.bedLyrics);
        s.bedOpacity = slider("Opacity", "In Bed Wars mode", s.bedOpacity, 0.15f, 1, pct(s.bedOpacity));
        s.bedHide = toggle("Fade away in a fight", "For five seconds after you take a hit", s.bedHide);
        s.bedDuck = slider("Quieter music in a fight", "So you hear footsteps and bows", s.bedDuck, 0, 1, s.bedDuck < 0.01f ? "Off" : "-" + pct(s.bedDuck));
    }

    private void about() {
        heading("Voxle 0.6.0 — Minecraft 26.2 (Fabric)");
        cy = ui.paragraph("Voxle is open source. Anyone can read every line of it, build it themselves and check that it does what it says.", x, cy, 15.5f, 23, Theme.TEXT, Math.min(w, 760)) + 6;
        heading("What it connects to");
        String[][] r = {{"lrclib.net", "Lyrics. Sends title, artist, album and length"}, {"api.deezer.com", "Search, charts, covers, artist photos and samples. Sends what you search for, and song and artist names"}, {"Audius", "Free full songs. Sends what you search for"},
            {"musicbrainz.org, wikidata.org, theaudiodb.com", "Finding a song's official YouTube page when you press play on it"}, {"itunes.apple.com", "Only when you paste an Apple Music album link"}, {"YouTube, Spotify, Discord", "Only after you add a link, connect an account or switch them on"}};
        for (String[] k : r) { ui.text(k[0], x, cy + 18, Theme.MEDIUM, 14.5f, Theme.TEXT, w * 0.34f); cy = Math.max(cy + 34, ui.paragraph(k[1], x + w * 0.36f, cy + 18, 14, 19, Theme.MUTED, w * 0.62f) + 2); }
        heading("What it never does");
        cy = ui.paragraph("It has no server of its own, collects nothing, contains no ads and never asks for a password. Spotify's sign-in happens on Spotify's own page. It starts two helpers from Windows, both readable inside the file: one asks Windows which song is playing, the other opens the file window.", x, cy, 14.5f, 22, Theme.MUTED, Math.min(w, 760)) + 6;
        heading("On this computer");
        float mid = row("Settings, playlists and themes", p.app.platform.dataDir().toString()), bw = ui.buttonWidth("Open", Icons.FOLDER);
        if (ui.button("datadir", "Open", Icons.FOLDER, x + w - 8 - bw, mid - 18, false)) p.app.platform.openFolder(p.app.platform.dataDir());
    }

    private SkyPreview words;

    /** The real thing in a window: the chosen sky with sample lines in the current style, always moving. */
    private float preview(float px, float py, float pw, float ph) {
        if (words == null) words = new SkyPreview(p.app);
        final SkyDome.Sky sky = SkyDome.Sky.of(s.customSky);
        ui.banner(sky == null ? p.wallpapers.night() : p.wallpapers.thumb(sky), "skyprev", px, py, pw, ph, 14);
        final float day = sky == null ? 0 : sky.brightness();
        p.live((c, lx, ly, lw, lh, dt) -> words.draw(c, lx, ly, lw, lh, dt, day), px, py, pw, ph);
        String l = "Drag it around in the world";
        if (ui.button("adjust", l, Icons.SKY, px + pw - ui.buttonWidth(l, Icons.SKY) - 12, py + ph - 48, true)) p.positionLyrics();
        return ph;
    }

    // ---- tabs ----

    private static final float[] SCALES = {0.8f, 0.9f, 1, 1.1f, 1.25f, 1.45f};

    private void general() {
        float mid = row("Look and theme", "Themes, backgrounds, GIFs and stickers have their own page"), bw = ui.buttonWidth("Open Style", Icons.BRUSH);
        if (ui.button("tostyle", "Open Style", Icons.BRUSH, x + w - 8 - bw, mid - 18, true)) p.open(PlayerApp.Page.STYLE, null);
        heading("Size and motion");
        String[] sizes = new String[SCALES.length];
        int now = -1;
        for (int i = 0; i < sizes.length; i++) { sizes[i] = Math.round(SCALES[i] * 100) + "%"; if (Math.abs(s.uiScale - SCALES[i]) < 0.02f) now = i; }
        int pick = choice("Interface size", null, sizes, now);
        if (pick >= 0) s.uiScale = SCALES[pick];
        s.animationSpeed = slider("Animation speed", "0% turns motion off", s.animationSpeed, 0, 2, pct(s.animationSpeed));

        heading("While you play");
        float hm = row("What's on screen", "Nine designs, from a buddy that sings along to a cassette"), hb = ui.buttonWidth("Choose", null);
        if (ui.button("tohud", "Choose", null, x + w - 8 - hb, hm - 18, false)) { tab = HUD; ui.jumpTo("set1", 0); }
        s.trackToast = toggle("Show song changes", "A small card in the corner, in Player mode only", s.trackToast);
        s.defaultMode = DisplayMode.values()[choice("Start in", "The mode used when Minecraft opens", p.app.platform.bedWars() ? new String[] {"Player", "Sky Lyrics", "Hidden", "Bed Wars"} : new String[] {"Player", "Sky Lyrics", "Hidden"}, s.defaultMode.ordinal())];
        int[] sleepVals = {0, 15, 30, 45, 60, 90};
        String[] sleepNames = {"Off", "After song", "15 m", "30 m", "45 m", "60 m", "90 m"};
        int curSleep = p.app.stopAfterTrack() ? 1 : 0;
        if (!p.app.stopAfterTrack()) {
            for (int i = 1; i < sleepVals.length; i++) if (sleepVals[i] == p.app.sleepTimerMinutes()) curSleep = i + 1;
        }
        String sleepText = p.app.sleepTimerText();
        label(sleepText != null ? "Sleep timer — " + sleepText : "Sleep timer (fades out and pauses automatically)");
        int pickedSleep = chips("sleep", sleepNames, curSleep);
        if (pickedSleep != curSleep) {
            if (pickedSleep == 1) p.app.toggleStopAfterTrack();
            else p.app.setSleepTimerMinutes(pickedSleep == 0 ? 0 : sleepVals[pickedSleep - 1]);
        }
        heading("Pictures");
        s.onlinePictures = toggle("Artist photos and missing covers", "Sends artist and song names to Deezer to find their pictures", s.onlinePictures);
        heading("Slow computer");
        s.lite = toggle("Low-end mode", "Fewer animation frames, no particles, and nothing extra in the background", s.lite);
        if (s.lite) s.liteFps = Math.round(slider("Animation frames a second", "Only Voxle's own animations. Minecraft keeps its frame rate", s.liteFps, 10, 60, String.valueOf(s.liteFps)));
    }

    private static final String[] FONTS = {"Round", "Heavy", "Poster", "Marker", "Script", "Pixel", "Elegant", "Blocky", "Serif", "Arcade", "Tech", "Typewriter", "Pen", "Deco", "Bold", "Slim", "Story"};
    private static final String[] LAYOUTS = {"Loose rows", "Around you", "Caption", "Arch", "Spiral", "Carousel", "Poster", "Wave", "Hyperspace", "One word", "Credits", "Steps", "Constellation", "Horizon", "Both sides", "Melody", "Tower", "Runway"};
    private static final String[] LAYOUT_HINTS = {"Spread across the sky", "Big slanted words standing around you", "One or two small lines above your crosshair", "Bent like a rainbow", "Winding outwards, growing as it goes", "A ring that turns so the sung word is in front", "Rows of equal width, like type on a wall",
        "One long line that rises and falls", "Words fly at you out of the distance", "One huge word at a time", "Rolling upwards, like the end of a film", "Climbing word by word", "Words joined by thin lines, like stars", "Giant letters standing far off on the hills", "Down the left and right, leaving the middle free", "Like notes on a sheet: higher when sung higher", "Stacked up like blocks", "Starts far away and walks up to you, growing with every word"};
    private static final String[] MOTIONS = {"Stay in place", "Follow my view", "Slow orbit", "Carried by wind", "Rise like lanterns"}, ENTERS = {"Fade in", "Pop", "Drop from above", "Rise", "Slam", "Swoop in", "Spin in", "Unfold", "Bounce"},
        IDLES = {"Float", "Hold still", "Pulse", "Ripple", "Sway", "Jitter", "Breathe", "Turn", "Jelly"}, EXITS = {"Drift off", "Fade out", "Fall", "Zoom past", "Scatter", "Shrink", "Blow away"};

    private void sky() {
        heading("Styles");
        final SkyLook[] looks = SkyLook.values();
        grid(looks.length, 220, 14, 0.42f, 0, (i, tx, ty, tw) -> {
            SkyLook k = looks[i];
            SkyDome.Sky sky = SkyDome.Sky.of(k.sky);
            float th = tw * 0.42f;
            boolean hit = pick("look" + i, k.matches(s), tx, ty, tw, th);
            ui.banner(sky == null ? p.wallpapers.night() : p.wallpapers.thumb(sky), "look" + k, tx, ty, tw, th, 12);
            if (sky != null && sky.brightness() > 0.2f) ui.round(tx, ty, tw, th, 12, new Color(0, 0, 0, Math.round(90 * sky.brightness())));
            sample(k.label, k.font, k.colors.colors, k.colors.a, k.colors.b, tx + tw / 2, ty + th / 2 + 9, 25, tw - 34);
            if (hit) k.apply(s);
        });
        heading("Arrangement");
        s.skyLayout = Settings.SkyLayout.values()[chips("lay", LAYOUTS, s.skyLayout.ordinal())];
        ui.text(LAYOUT_HINTS[s.skyLayout.ordinal()], x, cy, Theme.REGULAR, 13.5f, Theme.MUTED, w);
        cy += 14;

        heading("Movement");
        label("The whole line");
        s.skyMotion = Settings.SkyMotion.values()[chips("mot", MOTIONS, s.skyMotion.ordinal())];
        label("How words arrive");
        s.skyEnter = Settings.SkyEnter.values()[chips("ent", ENTERS, s.skyEnter.ordinal())];
        label("While they're up");
        s.skyIdle = Settings.SkyIdle.values()[chips("idl", IDLES, s.skyIdle.ordinal())];
        label("How they leave");
        s.skyExit = Settings.SkyExit.values()[chips("exi", EXITS, s.skyExit.ordinal())];
        s.skyBeat = slider("Move with the beat", "Words swell and glow with the music", s.skyBeat, 0, 1, pct(s.skyBeat));
        s.skyIdleAmount = slider("Movement strength", null, s.skyIdleAmount, 0, 2, pct(s.skyIdleAmount));
        s.skyMoveSpeed = slider("Movement speed", null, s.skyMoveSpeed, 0, 2, pct(s.skyMoveSpeed));
        if (s.advanced) s.skySmoothness = slider("Smoothness", "Longer fades and softer following", s.skySmoothness, 0.2f, 2, pct(s.skySmoothness));

        heading("Acting out the song");
        s.skyExpress = slider("Expression", "How strongly words follow the way they are sung", s.skyExpress, 0, 1.5f, s.skyExpress < 0.01f ? "Off" : pct(s.skyExpress));
        s.skyHold = toggle("Stretch long notes", "“love” becomes “loooove” for as long as it is held. Needs lyrics timed by word", s.skyHold);
        s.skyMelody = toggle("Follow the voice", "High notes rise, low notes sink, loud words grow. Works for songs that play inside Minecraft", s.skyMelody);
        s.skyMeaning = toggle("Follow the meaning", "Fire glows, rain falls, “around” turns, “break” breaks", s.skyMeaning);
        if (s.skyMeaning) s.skyParticles = toggle("Hearts, flames, drops and stars", null, s.skyParticles);

        heading("Sky");
        final SkyDome.Sky[] skies = SkyDome.Sky.values();
        grid(skies.length + 1, 118, 12, 0.72f, 24, (i, tx, ty, tw) -> {
            String name = i == 0 ? "none" : skies[i - 1].name();
            boolean on = s.customSky.equals(name);
            float th = tw * 0.72f;
            boolean hit = pick("sky" + i, on, tx, ty, tw, th);
            ui.banner(i == 0 ? p.wallpapers.night() : p.wallpapers.thumb(skies[i - 1]), "st" + name, tx, ty, tw, th, 11);
            ui.centered(i == 0 ? "Minecraft's own" : skies[i - 1].label, tx + tw / 2, ty + th + 19, Theme.REGULAR, 12.5f, on ? Theme.TEXT : Theme.MUTED, tw + 8);
            if (hit) { s.customSky = name; s.changed(); }
        });
        if (s.advanced) s.skySpin = squared(slider("Sky turns", "How fast the sky moves overhead", (float) Math.sqrt(s.skySpin / 40), 0, 1, s.skySpin < 0.05f ? "Off" : String.format(java.util.Locale.ROOT, "%.1f×", s.skySpin)));
        ui.text("A sky stays on in Player and Sky Lyrics mode, with or without music. Hidden mode turns it off.", x, cy + 14, Theme.REGULAR, 13.5f, Theme.MUTED, w);
        cy += 24;

        heading("Letters");
        grid(FONTS.length, 122, 12, 0.6f, 0, (i, tx, ty, tw) -> {
            Settings.SkyFont f = Settings.SkyFont.values()[i];
            float th = tw * 0.6f;
            boolean hit = pick("font" + i, s.skyFont == f, tx, ty, tw, th);
            ui.round(tx, ty, tw, th, 11, new Color(0x10131f));
            sample("Sky", f, s.skyColors, s.skyColorA, s.skyColorB, tx + tw / 2, ty + th * 0.52f, 24, tw - 22);
            ui.centered(FONTS[i], tx + tw / 2, ty + th - 9, Theme.REGULAR, 12, new Color(0xb9bfd6), tw);
            if (hit) { s.skyFont = f; s.changed(); }
        });
        s.skySize = slider("Text size", null, s.skySize, 0.5f, 2, pct(s.skySize));

        heading("Colors");
        final SkyPreset[] ps = SkyPreset.values();
        grid(ps.length, 122, 10, 0, 36, (i, tx, ty, tw) -> {
            boolean hit = pick("pre" + i, ps[i].matches(s), tx, ty, tw, 36);
            Color[] c = ps[i] == SkyPreset.RAINBOW ? new Color[] {new Color(0xff6b7d), new Color(0xffd25a), new Color(0x6fe07a), new Color(0x5aa9ff), new Color(0xc07bff)} : new Color[] {new Color(ps[i].a), new Color(ps[i].b == ps[i].a ? ps[i].a ^ 0x010101 : ps[i].b)};
            float[] at = new float[c.length];
            for (int k = 0; k < at.length; k++) at[k] = k / (float) (at.length - 1);
            ui.g.setPaint(new java.awt.LinearGradientPaint(tx, 0, tx + tw, 0, at, c));
            float q = p.themes.now().round == 0 ? 0 : 18;
            ui.g.fill(new java.awt.geom.RoundRectangle2D.Float(tx, ty, tw, 36, q, q));
            ui.centered(ps[i].label, tx + tw / 2, ty + 22.5f, Theme.MEDIUM, 12.5f, ps[i] == SkyPreset.INK || ps[i] == SkyPreset.BLOOD ? Color.WHITE : new Color(0x14141c), tw - 8);
            if (hit) ps[i].apply(s);
        });
        s.skyGlow = slider("Glow", null, s.skyGlow, 0, 2, pct(s.skyGlow));
        if (s.advanced) {
            s.skyColors = Settings.SkyColors.values()[choice("Color style", null, new String[] {"Solid", "Gradient", "Rainbow"}, s.skyColors.ordinal())];
            if (s.skyColors != Settings.SkyColors.RAINBOW) s.skyColorA = colorRow(s.skyColors == Settings.SkyColors.SOLID ? "Color" : "First color", s.skyColorA);
            if (s.skyColors == Settings.SkyColors.GRADIENT) s.skyColorB = colorRow("Second color", s.skyColorB);
            s.skyOpacity = slider("Opacity", null, s.skyOpacity, 0.1f, 1, pct(s.skyOpacity));
            s.skyShade = toggle("Shade behind words", "Keeps them readable against a bright sky", s.skyShade);

            heading("Placement");
            s.skyHeight = slider("Height", null, s.skyHeight, 12, 65, Math.round(s.skyHeight) + "°");
            s.skySide = slider("Left or right", null, s.skySide, -60, 60, Math.round(s.skySide) + "°");
            s.skyDistance = slider("Distance", null, s.skyDistance, 8, 96, Math.round(s.skyDistance) + " m");
            s.skySpacing = slider("Word spacing", null, s.skySpacing, 0.5f, 2, pct(s.skySpacing));
            if (s.skyLayout.ordinal() < 2) s.skyScatter = slider("Scatter", "From tidy rows to spread across the sky", s.skyScatter, 0, 1, pct(s.skyScatter));
            s.skyRotation = slider("Word tilt", null, s.skyRotation, 0, 1, pct(s.skyRotation));
            s.skyMaxWords = Math.round(slider("Most words at once", null, s.skyMaxWords, 3, 30, String.valueOf(s.skyMaxWords)));
        }

        heading("When and what");
        s.skyTime = Settings.SkyTime.values()[choice("Show", null, new String[] {"Always", "Night only", "Day only"}, s.skyTime.ordinal())];
        if (s.advanced) {
            s.skyPreview = toggle("Hint at upcoming words", "Shows the next line faintly just before it starts", s.skyPreview);
            s.skyThroughBlocks = toggle("Show through blocks", "Otherwise hills and roofs hide the words behind them", s.skyThroughBlocks);
        }
        s.gameHud = Settings.GameHud.values()[choice("Minecraft HUD in Sky Lyrics", null, new String[] {"All", "Essentials", "None"}, s.gameHud.ordinal())];
    }

    /** The slider for the sky's turning works on a curve, so slow speeds are easy to set. */
    private static float squared(float v) { return v * v * 40; }


    private void sound() {
        heading("Playback");
        float v = slider("Music volume", "Separate from Minecraft's own volume", s.volume, 0, 1, pct(s.volume));
        if (v != s.volume) p.app.local.setVolume(v);
        s.muteGameMusic = toggle("Pause Minecraft's music", "While a song is playing", s.muteGameMusic);
        s.keepEffects = toggle("Keep speed, pitch and reverb across tracks", "Off returns to normal with every new song", s.keepEffects);
        float m2 = row("Effects and equalizer", "Also in the player bar, bottom right"), b2 = ui.buttonWidth("Equalizer", Icons.SLIDERS), b1 = ui.buttonWidth("Effects", Icons.EFFECTS);
        if (ui.button("oeq", "Equalizer", Icons.SLIDERS, x + w - 8 - b2, m2 - 18, false)) p.togglePanel(PlayerApp.Panel.EQUALIZER);
        if (ui.button("ofx", "Effects", Icons.EFFECTS, x + w - 18 - b2 - b1, m2 - 18, false)) p.togglePanel(PlayerApp.Panel.EFFECTS);
        heading("Lyrics");
        s.onlineLyrics = toggle("Find lyrics online", "Sends title, artist, album and length to lrclib.net", s.onlineLyrics);
        float mid = row("Your lyrics folder", "Add files named “Artist - Title.lrc”");
        float bw = ui.buttonWidth("Open", Icons.FOLDER);
        if (ui.button("lyrdir", "Open", Icons.FOLDER, x + w - 8 - bw, mid - 18, false)) p.app.platform.openFolder(p.app.lyrics.userDir());
        s.lyricOffsetMs = Math.round(slider("Lyric timing", "Raise this if lyrics arrive late", s.lyricOffsetMs, -2000, 2000, s.lyricOffsetMs + " ms") / 50) * 50;
        heading("What counts as music");
        s.minSeconds = Math.round(slider("Skip short clips", "Leaves sound effects and voice clips out", s.minSeconds, 0, 120, s.minSeconds == 0 ? "Off" : "Under " + s.minSeconds + " s") / 5) * 5;
        s.skipEffectFolders = toggle("Skip sound effect folders", "Folders called SFX, Sound Effects and similar", s.skipEffectFolders);
        p.app.library.filter(s.minSeconds, s.skipEffectFolders);
        int left = p.app.library.skipped(), hid = p.app.library.hidden().size();
        mid = row("Left out right now", left + (left == 1 ? " file" : " files") + (hid > 0 ? ", " + hid + " of these choices made by you" : ""));
        if (hid > 0 && ui.button("unhide", "Show hidden again", null, x + w - 8 - ui.buttonWidth("Show hidden again", null), mid - 18, false)) p.app.library.unhideAll();
        cy = ui.paragraph("Plays FLAC, MP3, M4A (AAC and Apple Lossless), OGG, WAV, AIFF, AU, and through Windows or ffmpeg also Opus, WMA, WavPack, Monkey's Audio, DSD, AC3 and more. MP4 and other video files are never added.", x, cy + 14, 13.5f, 20, Theme.MUTED, Math.min(w, 760)) + 4;

        heading("Music folders");
        mid = row("Default folder", p.app.library.defaultFolder().toString());
        if (ui.button("mdir", "Open", Icons.FOLDER, x + w - 8 - bw, mid - 18, false)) p.app.platform.openFolder(p.app.library.defaultFolder());
        List<String> folders = p.app.library.folders();
        for (int i = 0; i < folders.size(); i++) {
            mid = row(new java.io.File(folders.get(i)).getName(), folders.get(i));
            if (ui.iconButton("rmf" + i, Icons.CLOSE, x + w - 24, mid, 16, Theme.MUTED)) p.app.library.removeFolder(folders.get(i));
        }
        if (ui.button("addf", "Add folder", Icons.PLUS, x, cy, false)) p.askFolder(ui);
        if (p.app.platform.canDropFiles()) ui.text("or drop one onto the Minecraft window", x + ui.buttonWidth("Add folder", Icons.PLUS) + 14, cy + 23, Theme.REGULAR, 13.5f, Theme.MUTED, w);
        float rb = ui.buttonWidth("Rescan", Icons.REPEAT);
        if (ui.button("rescan", p.app.library.isScanning() ? "Scanning" : "Rescan", Icons.REPEAT, x + w - 8 - rb, cy, false)) p.app.library.rescan();
        cy += 48;
    }

    private void services() {
        final SpotifyProvider sp = p.app.spotify;
        heading("Play from");
        boolean session = s.mediaSessionEnabled;
        int now = p.app.provider() == p.app.local ? 0 : p.app.provider() == sp ? 1 : 2;
        int pick = choice("Active service", "What the player controls", session ? new String[] {"Local files", "Spotify", "Desktop player"} : new String[] {"Local files", "Spotify"}, now);
        if (pick != now) p.app.use(pick == 0 ? p.app.local : pick == 1 ? sp : p.app.session);

        String[] keys = {"AUTO", "SPOTIFY", "YOUTUBE", "SAMPLE"};
        int full = java.util.Arrays.asList(keys).indexOf(s.fullSongs);
        s.fullSongs = keys[Math.max(0, choice("Songs from the public search", p.app.wholeSongs() == null ? "Only 30-second samples, inside Minecraft" : p.app.wholeSongs().equals("SPOTIFY") ? "Whole, in your Spotify app" : "Whole, through YouTube Music in your browser", new String[] {"Whole songs", "Spotify", "YouTube", "Samples"}, full))];

        heading("Spotify");
        SpotifyProvider.Connection c = sp.connection();
        float mid = row("Your account", sp.device().isEmpty() ? sp.status() : "Playing on " + sp.device());
        String act = c == SpotifyProvider.Connection.CONNECTED ? "Disconnect" : c == SpotifyProvider.Connection.CONNECTING ? "Cancel" : "Connect";
        if (ui.button("spc", act, null, x + w - 8 - ui.buttonWidth(act, null), mid - 18, c == SpotifyProvider.Connection.DISCONNECTED)) {
            if (c == SpotifyProvider.Connection.CONNECTED) { if (p.app.provider() == sp) p.app.use(p.app.local); sp.disconnect(); }
            else if (c == SpotifyProvider.Connection.CONNECTING) sp.cancelConnect();
            else sp.connect();
        }
        String id = ui.field("cid", s.spotifyClientId, "Spotify Client ID", x, cy + 4, Math.min(430, w - 180), 42, null);
        if (!id.equals(s.spotifyClientId)) { s.spotifyClientId = id.trim(); s.changed(); }
        String dash = "Get a Client ID";
        if (ui.button("dash", dash, null, x + w - 8 - ui.buttonWidth(dash, null), cy + 7, false)) p.app.platform.openUrl("https://developer.spotify.com/dashboard");
        cy += 58;
        if (c == SpotifyProvider.Connection.DISCONNECTED) {
            String[] steps = {"Press Get a Client ID, sign in and choose Create app. Any name works.", "Paste this as the redirect URI, tick Web API and save:  " + sp.redirectUri(), "Open the app's settings, copy its Client ID, paste it above and press Connect."};
            for (int i = 0; i < 3; i++) { ui.round(x, cy, 24, 24, 12, Theme.RAISED); ui.centered(String.valueOf(i + 1), x + 12, cy + 17, Theme.MEDIUM, 13, Theme.TEXT, 20); ui.text(steps[i], x + 36, cy + 17, Theme.REGULAR, 14.5f, Theme.TEXT, w - 170); if (i == 1 && ui.chip("spcopy", "Copy address", x + w - 8 - ui.chipWidth("Copy address"), cy - 2, ui.chipWidth("Copy address"), false)) { p.app.platform.copy(sp.redirectUri()); p.app.show("Copied"); } cy += 36; }
        }
        cy = ui.paragraph("Spotify requires Premium for this. Music plays in your Spotify app; Voxle controls it. Spotify doesn't allow lyrics from other services next to its songs, so Sky Lyrics needs your own LRC file for them.", x, cy + 14, 13.5f, 20, Theme.MUTED, Math.min(w, 760)) + 4;

        heading("YouTube");
        ui.text("Your API key", x, cy + 27, Theme.MEDIUM, 14.5f, Theme.TEXT, 200);
        String key = ui.secret("ytk", s.youtubeKey, "Paste your YouTube Data API key", x + w * 0.36f, cy + 1, w * 0.64f - 26 - ui.buttonWidth("Get a key", null), 42);
        if (!key.equals(s.youtubeKey)) { s.youtubeKey = key.trim(); s.changed(); p.app.youtube.retry(); }
        if (ui.button("ytget", "Get a key", null, x + w - 8 - ui.buttonWidth("Get a key", null), cy + 4, false)) p.app.platform.openUrl("https://console.cloud.google.com/apis/library/youtube.googleapis.com");
        cy += 52;
        mid = row("Playlists", p.app.youtube.linked().isEmpty() ? "Paste any public or unlisted playlist link. No key needed" : p.app.youtube.linked().size() + " added");
        if (ui.button("ytadd", "Add playlist", Icons.PLUS, x + w - 8 - ui.buttonWidth("Add playlist", Icons.PLUS), mid - 18, false)) p.askImport(ui);
        cy = ui.paragraph("The key is free: open the page, choose Enable, then Credentials, Create credentials, API key. It lets you search and see playlists inside Minecraft. YouTube doesn't let apps take only the sound out of a video, so songs play in your browser and Voxle controls them.", x, cy + 14, 13.5f, 20, Theme.MUTED, Math.min(w, 760)) + 4;

        heading("Apple Music");
        mid = row("Bring over a playlist", "In Apple Music or iTunes: File, Library, Export Playlist");
        if (ui.button("amimp", "Import file", Icons.IMPORT, x + w - 8 - ui.buttonWidth("Import file", Icons.IMPORT), mid - 18, false)) p.askImport(ui);
        cy = ui.paragraph("Apple only lets paid developers connect directly, so Voxle reads the exported file instead. Songs you have as files play here; the rest open in YouTube Music.", x, cy + 14, 13.5f, 20, Theme.MUTED, Math.min(w, 760)) + 4;

        heading("Discord");
        s.discordEnabled = toggle("Show my song on Discord", s.discordEnabled ? p.app.discord.status() : "Your status shows the song, artist and time left", s.discordEnabled);
        if (s.discordEnabled) {
            ui.text("Application ID", x, cy + 27, Theme.MEDIUM, 14.5f, Theme.TEXT, 200);
            String app = ui.field("dcid", s.discordAppId, "17 to 20 digits", x + w * 0.36f, cy + 1, w * 0.64f - 26 - ui.buttonWidth("Create one", null), 42, null);
            if (!app.equals(s.discordAppId)) { s.discordAppId = app.trim(); s.changed(); }
            if (ui.button("dcget", "Create one", null, x + w - 8 - ui.buttonWidth("Create one", null), cy + 4, false)) p.app.platform.openUrl("https://discord.com/developers/applications");
            cy += 52;
            cy = ui.paragraph("Choose New Application, name it what friends should see (Voxle, for example), and copy the Application ID here. No password or token is needed. Spotify and Liner songs are left out because those apps already show them.", x, cy + 14, 13.5f, 20, Theme.MUTED, Math.min(w, 760)) + 4;
        }

        heading("Liner and other desktop players");
        boolean on = toggle("Follow the desktop player", MediaSessionProvider.supported() ? "Uses Windows' own media controls" : "Only available on Windows", s.mediaSessionEnabled);
        if (on != s.mediaSessionEnabled) { p.app.setMediaSessionEnabled(on); if (on) p.app.use(p.app.session); }
        if (s.mediaSessionEnabled) {
            row("Status", p.app.session.status());
            for (final String a : p.app.session.apps()) {
                mid = row(MediaSessionProvider.prettyApp(a), a);
                boolean sel = a.equals(s.mediaSessionApp);
                String l = sel ? "Following" : "Follow";
                if (ui.button("app" + a, l, null, x + w - 8 - ui.buttonWidth(l, null), mid - 18, sel)) p.app.session.follow(sel ? "" : a);
            }
        }
        cy = ui.paragraph("Liner has no public API, so Voxle can't open your Liner library or playlists. It can show the song, cover and timed lyrics of whatever Liner is playing, and play, pause, skip or seek, as long as Liner appears in Windows' media controls.", x, cy + 14, 13.5f, 20, Theme.MUTED, Math.min(w, 760));
    }

    private void keys() {
        heading("Keys");
        int i = 0;
        for (Platform.KeyBind k : p.app.platform.keyBinds()) {
            float mid = row(k.label(), null);
            String t = k.isListening() ? "Press a key" : k.boundKey();
            if (ui.button("key" + i++, t, null, x + w - 8 - ui.buttonWidth(t, null), mid - 18, k.isListening())) k.rebind();
        }
        ui.text("Escape clears a key. These also appear in Minecraft's own Controls screen.", x, cy + 22, Theme.REGULAR, 13.5f, Theme.MUTED, w);
        cy += 40;
    }
}
