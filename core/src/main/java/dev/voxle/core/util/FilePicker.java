package dev.voxle.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Opens Windows' own "choose a file" window. It runs as a separate process, so it can't disturb the game. */
public final class FilePicker {
    public interface Then { void chosen(String path); }

    private static volatile Process open;

    private FilePicker() {}

    public static boolean available() { return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"); }

    public static final String PICTURES = "Pictures and GIFs|*.gif;*.png;*.jpg;*.jpeg;*.bmp", LISTS = "Playlists|*.txt;*.csv;*.xml;*.m3u;*.m3u8|All files|*.*";

    /** Calls back on another thread, or never when the window is closed without a choice. */
    public static void pick(final boolean folder, final String title, final String filter, final Then then) {
        if (!available()) return;
        Process before = open;
        if (before != null && before.isAlive()) before.destroy();
        Thread t = new Thread(() -> {
            try {
                StringBuilder script = new StringBuilder();
                try (InputStream in = FilePicker.class.getResourceAsStream("/voxle/pick.ps1")) {
                    for (String l : new String(Http.readAll(in, 100000), StandardCharsets.UTF_8).split("\\r?\\n")) if (!l.trim().startsWith("#") && !l.trim().isEmpty()) script.append(l.trim()).append(' ');
                }
                ProcessBuilder b = new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-STA", "-Command", script.toString()).redirectError(ProcessBuilder.Redirect.INHERIT);
                b.environment().put("VOXLE_PICK", folder ? "folder" : "file");
                b.environment().put("VOXLE_TITLE", title);
                b.environment().put("VOXLE_FILTER", filter == null ? "" : filter);
                Process p = open = b.start();
                p.getOutputStream().close();
                String path = new String(Http.readAll(p.getInputStream(), 40000), StandardCharsets.UTF_8).trim();
                if (!path.isEmpty()) then.chosen(path);
            } catch (IOException | RuntimeException e) { Log.info("The file window could not be opened: " + e); }
        }, "Voxle File Window");
        t.setDaemon(true);
        t.start();
    }
}
