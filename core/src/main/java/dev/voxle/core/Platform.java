package dev.voxle.core;

import java.nio.file.Path;
import java.util.List;

/** Everything the core needs from a particular Minecraft version and mod loader. */
public interface Platform {
    interface KeyBind {
        String label();
        String boundKey();
        /** Starts listening for the next key press and binds it. */
        void rebind();
        boolean isListening();
    }

    /** Folder for settings, library and lyrics. */
    Path dataDir();
    void openUrl(String url);
    void openFolder(Path folder);
    String clipboard();
    /** Puts text on the clipboard. */
    default void copy(String text) {}
    List<? extends KeyBind> keyBinds();
    /** False where the window can't receive dropped files (LWJGL 2), so the interface doesn't suggest it. */
    default boolean canDropFiles() { return true; }
    /** True where Bed Wars mode is offered. */
    default boolean bedWars() { return false; }
}
