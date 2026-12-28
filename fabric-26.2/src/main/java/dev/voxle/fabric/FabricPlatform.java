package dev.voxle.fabric;

import dev.voxle.core.Platform;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;

/** Fabric 26.2 implementation of {@link Platform}. */
final class FabricPlatform implements Platform {
    private final List<KeyBind> keys = Keys.describe();

    @Override public Path dataDir() { return FabricLoader.getInstance().getGameDir().resolve("voxle"); }

    @Override public void openUrl(String url) {
        Minecraft.getInstance().execute(() -> Util.getPlatform().openUri(URI.create(url)));
    }

    @Override public void openFolder(Path folder) {
        Minecraft.getInstance().execute(() -> Util.getPlatform().openPath(folder));
    }

    @Override public String clipboard() { return Minecraft.getInstance().keyboardHandler.getClipboard(); }

    @Override public void copy(String text) {
        Minecraft.getInstance().execute(() -> Minecraft.getInstance().keyboardHandler.setClipboard(text));
    }

    @Override public List<? extends KeyBind> keyBinds() { return keys; }

    @Override public boolean canDropFiles() { return true; }

    @Override public boolean bedWars() { return true; }
}
