package dev.voxle.core.ui;

import dev.voxle.core.util.Log;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads the player's own pictures and GIFs in the background, and lists those in the gifs folder. */
final class Media {
    private final File folder;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "Voxle Pictures"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; });
    private final Map<String, Gif> ready = Collections.synchronizedMap(new LinkedHashMap<String, Gif>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Gif> e) { if (size() <= 24) return false; e.getValue().texture.dispose(); return true; }
    });
    private final Set<String> pending = Collections.synchronizedSet(new HashSet<String>());
    private final Map<String, String> problems = Collections.synchronizedMap(new LinkedHashMap<String, String>());
    private volatile List<File> files = Collections.emptyList();
    private volatile long listed;

    Media(File folder) { this.folder = folder; }

    File folder() { return folder; }
    String problem(String path) { return problems.get(path); }

    /** Pictures in the gifs folder; looked at again every few seconds. */
    List<File> files() {
        long now = System.currentTimeMillis();
        if (now - listed > 3000 && !exec.isShutdown()) {
            listed = now;
            exec.execute(() -> {
                File[] all = folder.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).matches(".*\\.(gif|png|jpe?g|bmp)"));
                if (all == null) all = new File[0];
                Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                files = Collections.unmodifiableList(new ArrayList<File>(Arrays.asList(all).subList(0, Math.min(60, all.length))));
            });
        }
        return files;
    }

    private interface Make { Gif make() throws IOException; }

    private Gif get(final String key, final String path, final Make m) {
        Gif g = ready.get(key);
        if (g != null || problems.containsKey(path) || exec.isShutdown() || !pending.add(key)) return g;
        exec.execute(() -> {
            try { ready.put(key, m.make()); }
            catch (IOException e) { problems.put(path, e.getMessage()); Log.info("Picture: " + e.getMessage()); }
            catch (RuntimeException | OutOfMemoryError e) { problems.put(path, "That picture is too large to open"); Log.info("Picture: " + e); }
            finally { pending.remove(key); }
        });
        return null;
    }

    /** Forgets a failure, so a replaced file is tried again. */
    void retry(String path) { problems.remove(path); }

    Gif picture(final String path, final int side) { return path.startsWith("builtin:") ? get(path, path, () -> Critters.make(path.substring(8))) : get(path + "@" + side, path, () -> Gif.read(new File(path), side)); }

    /** A still picture for tiles, or null while it loads. */
    BufferedImage thumb(String path) { Gif g = picture(path, 240); return g == null ? null : g.frames.get(g.frames.size() / 3); }

    /** A picture cropped to the window's shape with its corners cut. */
    Gif wall(final String path, int w, int h, float radius) {
        final double ratio = Math.round(w * 200.0 / h) / 200.0, r = Math.round(radius * 1000.0 / h) / 1000.0;
        return get("wall" + path + "@" + ratio + ":" + r, path, () -> {
            Gif src = Gif.read(new File(path), 1600);
            if (src.moves()) ready.remove(path + "@1600");
            Gif o = new Gif();
            double k = Math.min(src.width / ratio, src.height);
            o.height = Math.max(1, (int) k);
            o.width = Math.max(1, (int) (k * ratio));
            if (!src.moves() && o.width < 1280) { o.height = (int) (o.height * 1280.0 / o.width); o.width = 1280; } // smooth corners even for small pictures
            for (BufferedImage f : src.frames) {
                BufferedImage i = new BufferedImage(o.width, o.height, BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D g = i.createGraphics();
                Images.quality(g);
                g.setColor(Color.WHITE);
                float q = (float) (r * o.height);
                g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, o.width, o.height, q * 2, q * 2));
                g.setComposite(AlphaComposite.SrcAtop);
                g.setColor(Color.BLACK);
                g.fillRect(0, 0, o.width, o.height);
                double z = Math.max(o.width / (double) f.getWidth(), o.height / (double) f.getHeight());
                int sw = (int) Math.ceil(f.getWidth() * z), sh = (int) Math.ceil(f.getHeight() * z);
                g.drawImage(f, (o.width - sw) / 2, (o.height - sh) / 2, sw, sh, null);
                g.dispose();
                o.frames.add(i);
            }
            o.timing(src);
            return o;
        });
    }

    void close() { exec.shutdownNow(); }
}
