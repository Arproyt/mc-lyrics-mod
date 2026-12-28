package dev.voxle.core.audio;

import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Plays the formats Voxle has no decoder of its own for. The file is converted once to a temporary WAV, by
 * ffmpeg when it is installed and otherwise by the codecs that come with Windows.
 */
public final class Converter {
    private static final int KEEP = 12;
    private static volatile boolean busy;
    private static String ffmpeg;
    private static boolean looked;

    private Converter() {}

    /** True while a file is being converted, so the interface can say so. */
    public static boolean busy() { return busy; }

    private static File folder() { return new File(System.getProperty("java.io.tmpdir"), "voxle-converted"); }
    private static boolean windows() { return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows"); }

    /** Finds an installed ffmpeg on the PATH or where Scoop, Chocolatey and WinGet put it. */
    static synchronized String ffmpeg() {
        if (looked) return ffmpeg;
        looked = true;
        String exe = windows() ? "ffmpeg.exe" : "ffmpeg", home = System.getProperty("user.home"), path = System.getenv("PATH");
        java.util.ArrayList<String> dirs = new java.util.ArrayList<String>(Arrays.asList((path == null ? "" : path).split(File.pathSeparator)));
        if (windows()) dirs.addAll(Arrays.asList(home + "\\scoop\\shims", "C:\\ProgramData\\chocolatey\\bin", home + "\\AppData\\Local\\Microsoft\\WinGet\\Links", "C:\\ffmpeg\\bin", "C:\\Program Files\\ffmpeg\\bin"));
        for (String d : dirs) if (!d.isEmpty() && new File(d, exe).isFile()) return ffmpeg = new File(d, exe).getPath();
        return null;
    }

    static PcmSource open(File f) throws IOException {
        File dir = folder();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not create a temporary folder");
        String name = Integer.toHexString(f.getAbsolutePath().hashCode()) + "-" + Long.toHexString(f.lastModified() * 31 + f.length()) + ".wav";
        File out = new File(dir, name);
        if (!out.isFile()) {
            busy = true;
            try { convert(f, dir, name, out); }
            finally { busy = false; }
            trim(dir, out);
        } else out.setLastModified(System.currentTimeMillis());
        return new WavSource(out);
    }

    private static void convert(File f, File dir, String name, File out) throws IOException {
        String part = "part-" + name;
        File tmp = new File(dir, part);
        boolean done = false;
        if (ffmpeg() != null) done = run(new ProcessBuilder(ffmpeg(), "-v", "error", "-nostdin", "-y", "-i", f.getAbsolutePath(), "-map", "0:a:0", "-ac", "2", "-c:a", "pcm_s16le", tmp.getPath()), tmp);
        if (!done && windows()) {
            StringBuilder script = new StringBuilder();
            try (InputStream in = Converter.class.getResourceAsStream("/voxle/decode.ps1")) {
                for (String l : new String(dev.voxle.core.util.Http.readAll(in, 100000), StandardCharsets.UTF_8).split("\\r?\\n")) if (!l.trim().startsWith("#") && !l.trim().isEmpty()) script.append(l.trim()).append(' ');
            }
            ProcessBuilder p = new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", script.toString());
            p.environment().put("VOXLE_IN", f.getAbsolutePath());
            p.environment().put("VOXLE_DIR", dir.getAbsolutePath());
            p.environment().put("VOXLE_OUT", part);
            done = run(p, tmp);
        }
        if (!done || !tmp.renameTo(out)) {
            tmp.delete();
            throw new IOException("This computer can't open " + dev.voxle.core.util.Files2.extension(f.getName()).toUpperCase(java.util.Locale.ROOT) + " files" + (ffmpeg() == null ? ". Installing ffmpeg adds them" : ""));
        }
    }

    private static boolean run(ProcessBuilder b, File result) {
        try {
            File log = File.createTempFile("voxle", ".log");
            try {
                Process p = b.redirectErrorStream(true).redirectOutput(log).start();
                p.getOutputStream().close();
                if (!p.waitFor(90, TimeUnit.SECONDS)) { p.destroyForcibly(); return false; }
                if (p.exitValue() == 0 && result.length() > 44) return true;
                String text = new String(java.nio.file.Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8).trim();
                Log.info("Converting failed: " + text.substring(0, Math.min(400, text.length())));
            } finally { log.delete(); }
        } catch (IOException e) { Log.info("Converting failed: " + e); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return false;
    }

    /** Converted files are large, so only the latest few stay. */
    private static void trim(File dir, File keep) {
        File[] all = dir.listFiles();
        if (all == null) return;
        Arrays.sort(all, new Comparator<File>() { @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); } });
        for (int i = KEEP; i < all.length; i++) if (!all[i].equals(keep)) all[i].delete(); // on Windows an open file simply stays
    }
}
