package dev.voxle.fabric;

import com.mojang.blaze3d.platform.Window;
import dev.voxle.core.Settings;
import dev.voxle.core.Voxle;
import dev.voxle.core.lyrics.LyricsService;
import dev.voxle.core.model.DisplayMode;
import dev.voxle.core.sky.SkyDome;
import dev.voxle.core.sky.SkyLyrics;
import dev.voxle.core.ui.Canvas;
import dev.voxle.core.ui.HudCards;
import dev.voxle.core.ui.PlayerSurface;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import org.joml.Matrix4f;

/** Connects Fabric 26.2 events and mixins to the Voxle core. */
public final class Client {
    private static Client instance;

    private final Minecraft mc = Minecraft.getInstance();
    final Voxle app = new Voxle(new FabricPlatform());
    final PlayerSurface surface = new PlayerSurface(app);
    final SkyLyrics sky = new SkyLyrics(app);
    private final SkyDome dome = new SkyDome(app);
    private final HudCards cards = new HudCards(app);
    private final GlCanvas canvas = new GlCanvas();
    private final SkyLyrics.View view = new SkyLyrics.View();
    volatile float horizontalFov = 100;
    private int bossBottom;
    boolean playerScreenOpen;

    private Client() {
        ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> app.setHideGameHud(false));
        ClientLifecycleEvents.CLIENT_STOPPING.register(ignored -> close());
        ScreenEvents.BEFORE_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof TitleScreen || screen instanceof PauseScreen) {
                ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
                    if (Keys.matches(Keys.PLAYER, event)) {
                        openPlayer();
                        return false;
                    }
                    return true;
                });
            }
        });
    }

    static void init() {
        if (instance == null) instance = new Client();
    }

    public static Client get() { return instance; }

    private void close() {
        surface.close();
        cards.close();
        sky.close();
        dome.close();
        canvas.close();
        app.close();
    }

    // ---- input ----

    void openPlayer() {
        playerScreenOpen = true;
        mc.setScreenAndShow(new PlayerScreen(this, mc.gui.screen()));
    }

    void openPositioning() {
        if (mc.level == null) app.show("Join a world to position the lyrics");
        else mc.setScreenAndShow(new PositionScreen(this));
    }

    /** Playback shortcuts while the player screen is open. */
    void playbackKey(net.minecraft.client.input.KeyEvent event) {
        if (Keys.matches(Keys.PLAY, event)) app.togglePlay();
        else if (Keys.matches(Keys.NEXT, event)) app.provider().next();
        else if (Keys.matches(Keys.PREVIOUS, event)) app.provider().previous();
        else if (Keys.matches(Keys.LOUDER, event)) app.changeVolume(0.05f);
        else if (Keys.matches(Keys.QUIETER, event)) app.changeVolume(-0.05f);
        else if (Keys.matches(Keys.SEEK_BACK, event)) app.seekBy(-5000);
        else if (Keys.matches(Keys.SEEK_FORWARD, event)) app.seekBy(5000);
        else if (Keys.matches(Keys.FAVORITE, event)) app.toggleFavoriteCurrent();
        else if (Keys.matches(Keys.SLEEP, event)) app.cycleSleepTimer();
    }

    private void tick() {
        app.tick();
        bedWars();
        if (silencesGameMusic()) mc.getMusicManager().stopPlaying();

        while (Keys.PLAY.consumeClick()) app.togglePlay();
        while (Keys.NEXT.consumeClick()) app.provider().next();
        while (Keys.PREVIOUS.consumeClick()) app.provider().previous();
        while (Keys.LOUDER.consumeClick()) app.changeVolume(0.05f);
        while (Keys.QUIETER.consumeClick()) app.changeVolume(-0.05f);
        while (Keys.SEEK_BACK.consumeClick()) app.seekBy(-5000);
        while (Keys.SEEK_FORWARD.consumeClick()) app.seekBy(5000);
        while (Keys.FAVORITE.consumeClick()) app.toggleFavoriteCurrent();
        while (Keys.SLEEP.consumeClick()) app.cycleSleepTimer();
        while (Keys.EARLIER.consumeClick()) app.nudgeLyrics(50);
        while (Keys.LATER.consumeClick()) app.nudgeLyrics(-50);
        while (Keys.HIDDEN.consumeClick()) app.toggleMode(DisplayMode.HIDDEN);
        while (Keys.BEDWARS.consumeClick()) {
            app.toggleMode(DisplayMode.BEDWARS);
            app.show(app.mode() == DisplayMode.BEDWARS ? "Bed Wars mode on" : "Bed Wars mode off");
        }
        while (Keys.HUD.consumeClick()) app.setHideGameHud(!app.hideGameHud());
        while (Keys.LYRICS.consumeClick()) app.toggleLyrics();
        while (Keys.SKY.consumeClick()) toggleSky();
        while (Keys.MOTION.consumeClick()) {
            Settings s = app.settings;
            Settings.SkyMotion[] values = Settings.SkyMotion.values();
            s.skyMotion = values[(s.skyMotion.ordinal() + 1) % values.length];
            s.changed();
            String[] labels = {
                "Fixed in the sky",
                "Follows your view",
                "Slow orbit",
                "Carried by the wind",
                "Rising lanterns"
            };
            app.show(labels[s.skyMotion.ordinal()]);
        }
        if (mc.gui.screen() == null) {
            while (Keys.PLAYER.consumeClick()) openPlayer();
            while (Keys.POSITION.consumeClick()) openPositioning();
        }
    }

    private void bedWars() {
        boolean board = false;
        if (mc.level != null && mc.player != null) {
            Objective side = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
            if (side != null && side.getDisplayName() != null) {
                String clean = side.getDisplayName().getString()
                    .replaceAll("\u00a7.", "")
                    .replaceAll("[^A-Za-z]", "")
                    .toUpperCase(Locale.ROOT);
                board = clean.contains("BEDWARS");
            }
        }
        app.game(board, mc.player != null && mc.player.hurtTime > 0);
    }

    private void toggleSky() {
        app.toggleMode(DisplayMode.SKY);
        LyricsService.Result r = app.lyrics.current();
        if (app.mode() != DisplayMode.SKY) app.show("Sky Lyrics off");
        else if (app.state().track == null) app.show("Sky Lyrics on. Play a song to see them");
        else if (r.state != LyricsService.State.LOADING && !r.lyrics.synced) app.show("This song has no timed lyrics");
        else if (!app.lyricsVisible()) app.toggleLyrics();
    }

    /** True while Minecraft's own music should stay quiet. */
    public boolean silencesGameMusic() {
        return app.settings.muteGameMusic && app.state().playing;
    }

    // ---- HUD ----

    /** True when Minecraft's HUD should be skipped this frame (no MC option is modified). */
    public boolean hidesHud() {
        return app.hideGameHud() || (app.mode() == DisplayMode.SKY && app.settings.gameHud == Settings.GameHud.NONE);
    }

    /** True when decorative HUD layers (such as scoreboards or boss bars) should be skipped. */
    public boolean hidesDecoration() {
        return app.mode() == DisplayMode.SKY && app.settings.gameHud != Settings.GameHud.FULL;
    }

    public void reportBossBottom(int y) {
        bossBottom = Math.max(bossBottom, y);
    }

    public void renderHud() {
        stats();
        if (mc.gui.screen() instanceof PlayerScreen) return;
        Window w = mc.getWindow();
        drawHud(c -> cards.draw(c, w.getWidth(), w.getHeight()));
    }

    private void stats() {
        int ping = -1;
        if (mc.getConnection() != null && mc.player != null && !mc.hasSingleplayerServer()) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (info != null) ping = info.getLatency();
        }
        boolean covered = mc.getDebugOverlay().showDebugScreen()
            || (mc.options.keyPlayerList.isDown() && !mc.hasSingleplayerServer());
        app.stats(mc.getFps(), ping, covered ? -1 : (int) Math.round(bossBottom * mc.getWindow().getGuiScale()));
        bossBottom = 0;
    }

    void drawHud(Consumer<Canvas> drawing) {
        Window w = mc.getWindow();
        Matrix4f ortho = new Matrix4f().setOrtho(0, w.getWidth(), w.getHeight(), 0, -1000, 1000);
        if (!canvas.begin(ortho, false)) return;
        try { drawing.accept(canvas); }
        finally { canvas.end(); }
    }

    // ---- world ----

    /** Draws the procedural custom sky dome behind terrain. */
    public void renderSky(Matrix4f modelView) {
        if (mc.level == null) return;
        Matrix4f rotOnly = new Matrix4f(modelView);
        rotOnly.m30(0).m31(0).m32(0);
        if (!canvas.begin(rotOnly, false)) return;
        try { dome.draw(canvas, mc.level.dimensionType().hasSkyLight()); }
        finally { canvas.end(); }
    }

    /** Draws 3D Sky Lyrics after terrain and before the hand. */
    public void renderWorld(Camera cam, Matrix4f modelView, Matrix4f projection, float partialTick) {
        if (mc.level == null) return;
        if (app.mode() != DisplayMode.SKY && !sky.editing()) {
            sky.draw((i, c, u0, v0, u1, v1, l, r) -> {}, view);
            return;
        }
        view.x = cam.position().x;
        view.y = cam.position().y;
        view.z = cam.position().z;
        view.yaw = cam.yRot();
        view.pitch = cam.xRot();
        horizontalFov = view.horizontalFov = (float) Math.toDegrees(2 * Math.atan(1 / Math.max(0.001f, projection.m00())));
        light(mc.level, partialTick);
        if (!canvas.begin(modelView, !app.settings.skyThroughBlocks)) return;
        try { sky.draw(canvas, view); }
        finally { canvas.end(); }
    }

    /** Tints distant fog to match the active custom sky when above fluids in a sunlit dimension. */
    public boolean tintFog(Camera cam, float[] rgb) {
        if (cam.getFluidInCamera() != FogType.NONE || mc.level == null || !mc.level.dimensionType().hasSkyLight()) {
            return false;
        }
        return dome.tintFog(rgb);
    }

    private void light(ClientLevel level, float partial) {
        if (!level.dimensionType().hasSkyLight()) {
            view.daylight = 0.1f;
            view.night = true;
            return;
        }
        double sun = Math.cos((level.getDefaultClockTime() + partial) / 24000.0 * Math.PI * 2);
        view.daylight = (float) Math.max(0, Math.min(1, sun * 2 + 0.5));
        long t = Math.floorMod(level.getDefaultClockTime(), 24000L);
        view.night = t >= 13000 && t < 23000;
    }
}
