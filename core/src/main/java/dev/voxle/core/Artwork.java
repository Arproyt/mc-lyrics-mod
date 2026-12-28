package dev.voxle.core;

import dev.voxle.core.library.AudioTags;
import dev.voxle.core.library.Library;
import dev.voxle.core.model.Track;
import dev.voxle.core.util.Http;
import dev.voxle.core.util.Log;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import javax.imageio.ImageIO;

/** Loads cover art in the background and keeps recent covers in memory at a bounded size. */
public final class Artwork implements dev.voxle.core.provider.MediaSessionProvider.ArtStore {
    private static final int MAX_SIDE = 512;
    private static final int MAX_ENTRIES = 220;
    private static final String[] COVER_FILES = {"cover.jpg", "cover.png", "folder.jpg", "folder.png", "front.jpg", "front.png", "album.jpg"};

    private final ExecutorService exec;
    private final Map<String, BufferedImage> cache = Collections.synchronizedMap(new LinkedHashMap<String, BufferedImage>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) {
            long px = 0;
            for (BufferedImage i : values()) px += i.getWidth() * (long) i.getHeight();
            return size() > MAX_ENTRIES || px > 42L << 20; // about 170 MB
        }
    });
    private final Set<String> pending = Collections.synchronizedSet(new HashSet<String>());
    private final Set<String> missing = Collections.synchronizedSet(new HashSet<String>());
    private volatile int version;
    /** Finds a picture's address for songs that carry none. */
    public interface Finder { String cover(Track t); }
    private volatile Finder finder;
    public void setFinder(Finder f) { finder = f; }

    public Artwork(ExecutorService exec) { this.exec = exec; }

    /** Changes whenever a cover arrives, so the UI knows to repaint. */
    public int version() { return version; }

    private static String key(Track t) { return t.artUrl != null ? t.artUrl : t.key(); }

    /** Returns the cover, or null while it loads or when there is none. */
    public BufferedImage get(final Track t) {
        if (t == null) return null;
        final String k = key(t);
        BufferedImage i = cache.get(k);
        if (i != null || k.startsWith("session:")) return i;
        if (missing.contains(k)) {
            Finder f = finder;
            String url = t.artUrl != null || f == null ? null : f.cover(t);
            return url == null ? null : getUrl(url);
        }
        load(k, t);
        return null;
    }

    public BufferedImage getUrl(String url) { return url == null ? null : get(new Track("url", url, "", "", "", 0, url)); }

    private void load(final String k, final Track t) {
        if (exec.isShutdown() || !pending.add(k)) return;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    BufferedImage img = read(t);
                    if (img != null) cache.put(k, img); else missing.add(k);
                    version++;
                } catch (IOException | RuntimeException e) {
                    missing.add(k);
                    Log.info("No cover for " + t.title + ": " + e.getMessage());
                } finally { pending.remove(k); }
            }
        });
    }

    private static BufferedImage read(Track t) throws IOException {
        if (t.artUrl != null) {
            if (!t.artUrl.startsWith("https://") && !t.artUrl.startsWith("http://127.0.0.1")) return null;
            Http.Response r = Http.get(t.artUrl);
            return r.ok() ? decode(r.body, t.artUrl.contains("/artist/") ? 1000 : MAX_SIDE) : null;
        }
        if (!t.provider.equals(Library.LOCAL)) return null;
        File f = new File(t.uri);
        AudioTags tags = AudioTags.read(f, true);
        if (tags.art != null) { BufferedImage i = decode(tags.art); if (i != null) return i; }
        for (String n : COVER_FILES) {
            File c = new File(f.getParentFile(), n);
            if (c.isFile() && c.length() < 32 << 20) return decode(Files.readAllBytes(c.toPath()));
        }
        return null;
    }

    private static BufferedImage decode(byte[] data) throws IOException { return decode(data, MAX_SIDE); }

    private static BufferedImage decode(byte[] data, int most) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(data));
        if (src == null) return null;
        int crop = Math.min(src.getWidth(), src.getHeight());
        int side = Math.min(most, crop);
        int sx = (src.getWidth() - crop) / 2, sy = (src.getHeight() - crop) / 2;
        BufferedImage out = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, side, side, sx, sy, sx + crop, sy + crop, null);
        g.dispose();
        return out;
    }

    @Override public void put(String key, byte[] image) {
        try {
            BufferedImage i = decode(image);
            if (i != null) { cache.put(key, i); version++; }
        } catch (IOException | RuntimeException e) { Log.info("Unreadable cover from the desktop player"); }
    }
}
