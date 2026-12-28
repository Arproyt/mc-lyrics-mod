package dev.voxle.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.voxle.core.Platform;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Key bindings registered with Fabric API. Visible in both Minecraft Controls and Voxle Settings. */
final class Keys {
    static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(VoxleFabric.ID, "general"));

    static final KeyMapping PLAYER = key("player", GLFW.GLFW_KEY_M);
    static final KeyMapping SKY = key("sky", GLFW.GLFW_KEY_K);
    static final KeyMapping LYRICS = key("lyrics", GLFW.GLFW_KEY_J);
    static final KeyMapping POSITION = key("position", GLFW.GLFW_KEY_O);
    static final KeyMapping MOTION = key("motion", GLFW.GLFW_KEY_I);
    static final KeyMapping HIDDEN = key("hidden", GLFW.GLFW_KEY_H);
    static final KeyMapping HUD = key("hud", GLFW.GLFW_KEY_U);
    static final KeyMapping BEDWARS = key("bedwars", GLFW.GLFW_KEY_N);
    static final KeyMapping PLAY = key("play", GLFW.GLFW_KEY_KP_5);
    static final KeyMapping NEXT = key("next", GLFW.GLFW_KEY_KP_6);
    static final KeyMapping PREVIOUS = key("previous", GLFW.GLFW_KEY_KP_4);
    static final KeyMapping LOUDER = key("louder", GLFW.GLFW_KEY_KP_8);
    static final KeyMapping QUIETER = key("quieter", GLFW.GLFW_KEY_KP_2);
    static final KeyMapping SEEK_BACK = key("seek_back", GLFW.GLFW_KEY_KP_7);
    static final KeyMapping SEEK_FORWARD = key("seek_forward", GLFW.GLFW_KEY_KP_9);
    static final KeyMapping FAVORITE = key("favorite", GLFW.GLFW_KEY_KP_DECIMAL);
    static final KeyMapping SLEEP = key("sleep", GLFW.GLFW_KEY_KP_0);
    static final KeyMapping EARLIER = key("earlier", GLFW.GLFW_KEY_LEFT_BRACKET);
    static final KeyMapping LATER = key("later", GLFW.GLFW_KEY_RIGHT_BRACKET);

    static final List<KeyMapping> ALL = List.of(
        PLAYER, SKY, LYRICS, POSITION, MOTION, HIDDEN, HUD, BEDWARS,
        PLAY, NEXT, PREVIOUS, LOUDER, QUIETER, SEEK_BACK, SEEK_FORWARD,
        FAVORITE, SLEEP, EARLIER, LATER
    );

    /** The binding waiting for a key press during rebinding, if any. */
    static volatile KeyMapping listening;

    private Keys() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.voxle." + name, InputConstants.Type.KEYSYM, code, CATEGORY);
    }

    static void register() {
        for (KeyMapping mapping : ALL) {
            KeyMappingHelper.registerKeyMapping(mapping);
        }
    }

    static boolean matches(KeyMapping k, KeyEvent event) {
        return k.matches(event);
    }

    /** Completes a rebind. Escape clears the binding. */
    static void bind(KeyEvent event) {
        KeyMapping k = listening;
        listening = null;
        if (k == null) return;
        k.setKey(event.key() == GLFW.GLFW_KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }

    static List<Platform.KeyBind> describe() {
        return ALL.stream().<Platform.KeyBind>map(k -> new Platform.KeyBind() {
            @Override public String label() { return I18n.get(k.getName()); }
            @Override public String boundKey() { return k.getTranslatedKeyMessage().getString(); }
            @Override public void rebind() { listening = listening == k ? null : k; }
            @Override public boolean isListening() { return listening == k; }
        }).toList();
    }
}
