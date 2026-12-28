package dev.voxle.fabric;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Lets the player drag and resize sample Sky Lyrics words directly in the live world. */
final class PositionScreen extends Screen {
    private final Client client;

    PositionScreen(Client client) {
        super(Component.literal("Voxle"));
        this.client = client;
        client.sky.setEditing(true);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        int y = height - 46;
        extractor.centeredText(font, Component.translatable("voxle.position.hint"), width / 2, y, 0xFFFFFFFF);
        extractor.centeredText(font, Component.translatable("voxle.position.done"), width / 2, y + 14, 0xFFB8BEB9);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float perUnit = client.horizontalFov / Math.max(1, width);
        client.sky.move((float) dx * perUnit, (float) -dy * perUnit);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        client.sky.resize((float) Math.pow(1.08, dy));
        return true;
    }

    @Override
    public void removed() {
        client.sky.setEditing(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
