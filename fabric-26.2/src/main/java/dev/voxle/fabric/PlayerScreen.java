package dev.voxle.fabric;

import com.mojang.blaze3d.platform.Window;
import dev.voxle.core.ui.PlayerSurface;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Hosts the Voxle player interface on Minecraft 26.2. */
final class PlayerScreen extends Screen {
    private final Client client;
    private final Screen parent;
    private final PlayerSurface surface;

    PlayerScreen(Client client, Screen parent) {
        super(Component.literal("Voxle"));
        this.client = client;
        this.parent = parent;
        this.surface = client.surface;
        surface.show();
    }

    private double px(double x) {
        Window w = minecraft.getWindow();
        return x * w.getWidth() / w.getGuiScaledWidth();
    }

    private double py(double y) {
        Window w = minecraft.getWindow();
        return y * w.getHeight() / w.getGuiScaledHeight();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        client.drawHud(canvas -> surface.draw(canvas, minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight()));
    }

    @Override
    public void tick() {
        if (surface.player.pollPosition()) client.openPositioning();
        else if (surface.player.pollClose()) onClose();
    }

    @Override
    public void mouseMoved(double x, double y) {
        surface.mouseMoved(px(x), py(y));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() <= 1) surface.mouseDown(px(event.x()), py(event.y()), event.button());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0) surface.mouseUp(px(event.x()), py(event.y()));
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        surface.wheel(dy);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (Keys.listening != null) {
            Keys.bind(event);
            return true;
        }
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (!surface.player.escape()) onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            surface.backspace();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            surface.enter();
            return true;
        }
        if (event.isPaste()) {
            surface.type(client.app.platform.clipboard());
            return true;
        }
        if (surface.isTyping()) return true;
        if (Keys.matches(Keys.PLAYER, event)) onClose();
        else if (key == GLFW.GLFW_KEY_SPACE) client.app.togglePlay();
        else client.playbackKey(event);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (surface.isTyping()) surface.type(event.codepointAsString());
        return true;
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        for (Path p : files) {
            client.app.dropFile(p.toFile());
        }
    }

    @Override
    public void onClose() {
        client.playerScreenOpen = false;
        if (parent != null) minecraft.setScreenAndShow(parent);
        else minecraft.setScreenAndShow(null);
    }

    @Override
    public void removed() {
        client.playerScreenOpen = false;
        Keys.listening = null;
        surface.hide();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
