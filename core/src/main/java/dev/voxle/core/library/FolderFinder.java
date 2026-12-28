package dev.voxle.core.library;

import dev.voxle.core.audio.Decoders;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;

/** Looks for music in the usual places, so a new user can add it with one click. Only counts files; reads none. */
public final class FolderFinder {
    public static final class Found {
        public final File folder;
        public final int songs;
        Found(File folder, int songs) { this.folder = folder; this.songs = songs; }
    }

    private volatile List<Found> found = Collections.emptyList();
    private volatile boolean started;
    private final File home;
    private int budget;

    public FolderFinder(File home) { this.home = home; }

    public List<Found> found() { return found; }

    public void start(ExecutorService io) {
        if (started || io.isShutdown()) return;
        started = true;
        io.execute(new Runnable() {
            @Override public void run() {
                List<Found> l = new ArrayList<Found>();
                for (String n : new String[] {"Music", "Downloads", "Desktop", "Documents"}) {
                    File f = new File(home, n);
                    budget = 20000;
                    int c = count(f, 0);
                    if (c > 0) l.add(new Found(f, c));
                }
                found = l;
            }
        });
    }

    private int count(File dir, int depth) {
        File[] files = depth > 4 ? null : dir.listFiles();
        if (files == null) return 0;
        int n = 0;
        for (File f : files) {
            if (--budget < 0) return n;
            if (f.isDirectory()) { if (!Filter.skipsFolder(f.getName())) n += count(f, depth + 1); }
            else if (Decoders.supports(f.getName()) && !Filter.skipsFile(f.getName())) n++;
        }
        return n;
    }
}
