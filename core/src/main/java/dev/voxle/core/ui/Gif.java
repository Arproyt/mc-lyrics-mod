package dev.voxle.core.ui;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import org.w3c.dom.NodeList;

/** An animated or still picture, decoded completely and scaled to fit a memory budget. */
final class Gif {
    final List<BufferedImage> frames = new ArrayList<BufferedImage>();
    /** End time of each frame in milliseconds. */
    private final List<Integer> ends = new ArrayList<Integer>();
    final PixelImage texture = new PixelImage();
    int width, height;
    private int shown = -1;

    /** At most this many pixels over all frames: 80 MB. */
    private static final long BUDGET = 20L << 20;

    static Gif read(File f, int maxSide) throws IOException {
        if (!f.isFile()) throw new IOException("That picture isn't there any more: " + f.getName());
        if (f.length() > 120L << 20) throw new IOException("That picture is too large. Try one under 120 MB");
        try (ImageInputStream in = ImageIO.createImageInputStream(f)) {
            Iterator<ImageReader> i = in == null ? null : ImageIO.getImageReaders(in);
            if (i == null || !i.hasNext()) throw new IOException("That file isn't a GIF, PNG or JPG picture");
            ImageReader r = i.next();
            try {
                r.setInput(in, false, false);
                return r.getFormatName().equalsIgnoreCase("gif") ? animated(r, maxSide) : still(r.read(0), maxSide);
            } catch (IIOException | RuntimeException e) { throw new IOException("That picture is damaged or in an unusual format"); }
            finally { r.dispose(); }
        }
    }

    static Gif still(BufferedImage b, int maxSide) {
        Gif g = new Gif();
        double k = Math.min(1, maxSide / (double) Math.max(b.getWidth(), b.getHeight()));
        g.width = Math.max(1, (int) Math.round(b.getWidth() * k));
        g.height = Math.max(1, (int) Math.round(b.getHeight() * k));
        g.frames.add(scaled(b, g.width, g.height));
        g.ends.add(Integer.MAX_VALUE);
        return g;
    }

    /** Halves first, so large reductions stay smooth. */
    private static BufferedImage scaled(BufferedImage b, int w, int h) {
        while (b.getWidth() / 2 >= w && b.getHeight() / 2 >= h) b = draw(b, b.getWidth() / 2, b.getHeight() / 2);
        return draw(b, w, h);
    }

    private static BufferedImage draw(BufferedImage b, int w, int h) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(b, 0, 0, w, h, null);
        g.dispose();
        return o;
    }

    private static int attr(IIOMetadataNode n, String name, int def) { try { return Integer.parseInt(n.getAttribute(name)); } catch (NumberFormatException e) { return def; } }

    private static Gif animated(ImageReader r, int maxSide) throws IOException {
        int n = r.getNumImages(true), sw = 0, sh = 0;
        IIOMetadata sm = r.getStreamMetadata();
        if (sm != null) {
            NodeList l = ((IIOMetadataNode) sm.getAsTree("javax_imageio_gif_stream_1.0")).getElementsByTagName("LogicalScreenDescriptor");
            if (l.getLength() > 0) { sw = attr((IIOMetadataNode) l.item(0), "logicalScreenWidth", 0); sh = attr((IIOMetadataNode) l.item(0), "logicalScreenHeight", 0); }
        }
        if (sw <= 0 || sh <= 0) { sw = r.getWidth(0); sh = r.getHeight(0); }
        if ((long) sw * sh > 40000000L) throw new IOException("That GIF is too large");
        Gif g = new Gif();
        n = Math.min(n, 1200);
        int skip = 1;
        double k = Math.min(1, maxSide / (double) Math.max(sw, sh));
        k = Math.min(k, Math.sqrt(BUDGET / (double) ((long) sw * sh * n)));
        // Long clips would get too small, so they lose every second or third frame instead.
        while (k * Math.max(sw, sh) < Math.min(420, Math.max(sw, sh)) && skip < 4) { skip++; k = Math.min(Math.min(1, maxSide / (double) Math.max(sw, sh)), Math.sqrt(BUDGET / (double) ((long) sw * sh * (n / skip + 1)))); }
        g.width = Math.max(1, (int) (sw * k));
        g.height = Math.max(1, (int) (sh * k));
        BufferedImage canvas = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
        int time = 0;
        for (int i = 0; i < n; i++) {
            BufferedImage part;
            IIOMetadataNode m;
            try { part = r.read(i); m = (IIOMetadataNode) r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0"); }
            catch (IOException | RuntimeException e) { if (g.frames.isEmpty()) throw new IOException("That GIF is damaged"); break; } // keep what was readable
            IIOMetadataNode at = (IIOMetadataNode) m.getElementsByTagName("ImageDescriptor").item(0);
            NodeList cl = m.getElementsByTagName("GraphicControlExtension");
            IIOMetadataNode ctl = cl.getLength() > 0 ? (IIOMetadataNode) cl.item(0) : null;
            int x = attr(at, "imageLeftPosition", 0), y = attr(at, "imageTopPosition", 0), delay = ctl == null ? 10 : attr(ctl, "delayTime", 10);
            String after = ctl == null ? "none" : ctl.getAttribute("disposalMethod");
            BufferedImage before = null;
            if (after.equals("restoreToPrevious")) { before = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB); before.setData(canvas.getData()); }
            Graphics2D q = canvas.createGraphics();
            q.drawImage(part, x, y, null);
            time += Math.max(20, (delay <= 1 ? 10 : delay) * 10); // browsers treat "as fast as possible" as ten a second
            if (i % skip == 0) { g.frames.add(scaled(canvas, g.width, g.height)); g.ends.add(time); } else g.ends.set(g.ends.size() - 1, time);
            if (after.equals("restoreToBackgroundColor")) { q.setComposite(AlphaComposite.Clear); q.fillRect(x, y, part.getWidth(), part.getHeight()); }
            q.dispose();
            if (before != null) canvas = before;
        }
        if (g.frames.isEmpty()) throw new IOException("That GIF is empty");
        return g;
    }

    void timing(Gif g) { ends.clear(); ends.addAll(g.ends); }
    void add(BufferedImage i, int until) { frames.add(i); ends.add(until); width = i.getWidth(); height = i.getHeight(); }

    boolean moves() { return frames.size() > 1; }
    int length() { return ends.get(ends.size() - 1); }

    /** Index of the frame at a point in time. */
    int at(double ms) {
        if (frames.size() < 2) return 0;
        int t = (int) (ms % length()), lo = 0, hi = frames.size() - 1;
        while (lo < hi) { int mid = (lo + hi) / 2; if (ends.get(mid) > t) hi = mid; else lo = mid + 1; }
        return lo;
    }

    /** Makes the texture hold the current frame. Render thread only. */
    PixelImage now(double ms) {
        int i = at(ms);
        if (i != shown) { texture.set(frames.get(i)); shown = i; }
        return texture;
    }
}
