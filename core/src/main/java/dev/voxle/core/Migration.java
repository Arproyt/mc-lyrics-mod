package dev.voxle.core;

import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Voxle was called Skysong up to version 0.4. The first start under the new name copies settings, playlists, lyrics and
 * themes over. Nothing is moved or deleted, so the old folder still works for whoever goes back.
 */
final class Migration {
    private Migration() {}

    /** Returns the old folder when something was taken over, otherwise null. */
    static Path run(Path now, Path oldData, Path secretsNow, Path secretsOld) {
        try {
            if (!Files.exists(secretsNow) && Files.isRegularFile(secretsOld.resolve("spotify.json"))) {
                Files.createDirectories(secretsNow);
                Files.copy(secretsOld.resolve("spotify.json"), secretsNow.resolve("spotify.json"));
            }
        } catch (IOException e) { Log.info("The Spotify connection was not taken over: " + e.getMessage()); }
        if (Files.exists(now.resolve("settings.json")) || !Files.isDirectory(oldData)) return null;
        try {
            Files.createDirectories(now);
            File[] files = oldData.toFile().listFiles();
            if (files != null) for (File f : files) if (f.isFile() && f.getName().endsWith(".json")) Files.copy(f.toPath(), now.resolve(f.getName()), StandardCopyOption.REPLACE_EXISTING);
            for (String d : new String[] {"lyrics", "themes", "gifs"}) copy(oldData.resolve(d), now.resolve(d));
            return oldData;
        } catch (IOException e) { Log.warn("Settings from Skysong could not be taken over", e); return null; }
    }

    private static void copy(Path from, Path to) throws IOException {
        File[] l = from.toFile().listFiles();
        if (l == null) return;
        Files.createDirectories(to);
        for (File f : l) if (f.isFile() && f.length() < 200L << 20) Files.copy(f.toPath(), to.resolve(f.getName()), StandardCopyOption.REPLACE_EXISTING);
    }
}
