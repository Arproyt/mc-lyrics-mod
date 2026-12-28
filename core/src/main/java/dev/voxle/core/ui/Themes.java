package dev.voxle.core.ui;

import dev.voxle.core.Settings;
import dev.voxle.core.Voxle;
import dev.voxle.core.util.Files2;
import dev.voxle.core.util.Json;
import dev.voxle.core.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Chooses, edits, saves and shares skins. */
public final class Themes {
    public interface Edit { void apply(Skin s); }

    private final Voxle app;
    private final Settings s;
    private final File folder;
    private volatile List<Skin> own = Collections.emptyList();
    private String active = "";

    Themes(Voxle app) {
        this.app = app;
        this.s = app.settings;
        this.folder = app.platform.dataDir().resolve("themes").toFile();
        reload();
    }

    public File folder() { return folder; }
    /** Themes the player saved or was given. */
    public List<Skin> own() { return own; }

    public void reload() {
        List<Skin> l = new ArrayList<Skin>();
        File[] all = folder.listFiles((d, n) -> n.toLowerCase(java.util.Locale.ROOT).endsWith(".json"));
        if (all != null) {
            Arrays.sort(all);
            for (File f : all) try {
                if (f.length() > 100000) continue;
                Skin k = Skin.fromJson(Json.parseObject(Files2.read(f.toPath())), Skin.builtIn("skyline"));
                k.id = "file:" + f.getName();
                l.add(k);
            } catch (IOException | RuntimeException e) { Log.info("Theme " + f.getName() + " skipped: " + e.getMessage()); }
        }
        own = Collections.unmodifiableList(l);
    }

    private Skin base() {
        Skin b = Skin.builtIn(s.theme);
        if (b == null) for (Skin k : own) if (k.id.equals(s.theme)) b = k;
        return b == null ? Skin.builtIn("skyline") : b;
    }

    /** Makes the chosen theme current. Cheap when nothing changed. */
    void refresh() {
        String key = s.theme + "|" + s.themeEdits;
        if (key.equals(active)) return;
        active = key;
        Skin b = base();
        if (!s.themeEdits.isEmpty()) try { b = Skin.fromJson(Json.parseObject(s.themeEdits), b); } catch (RuntimeException e) { Log.info("Theme changes ignored: " + e.getMessage()); }
        Theme.use(b);
    }

    public Skin now() { refresh(); return Theme.skin; }
    public boolean edited() { return !s.themeEdits.isEmpty(); }
    public boolean chosen(Skin k) { return s.theme.equals(k.id); }

    public void choose(Skin k) {
        s.theme = k.id;
        s.themeEdits = "";
        backdrop(k);
        refresh();
    }

    private void backdrop(Skin k) {
        s.accent = k.accent;
        s.accentFromCover = k.coverAccent;
        s.wallpaper = k.scene;
        s.wallpaperDim = 0;
        s.changed();
    }

    /** Undoes the player's own changes to the current theme. */
    public void reset() { s.themeEdits = ""; backdrop(base()); refresh(); }

    public void edit(Edit e) {
        Skin k = now().copy();
        e.apply(k);
        s.themeEdits = Json.write(k.toJson());
        s.changed();
        refresh();
    }

    /** The current look as one skin, wallpaper and accent included. */
    private Skin complete(String name) {
        Skin k = now().copy();
        k.name = name;
        k.about = "Made by you";
        k.accent = s.accent;
        k.coverAccent = s.accentFromCover;
        k.scene = s.wallpaper.equals("file") ? "skyline" : s.wallpaper;
        return k;
    }

    public void save(String name) {
        try {
            String wall = s.wallpaper;
            File f = new File(folder, Files2.safeName(name) + ".json");
            Files2.writeAtomic(f.toPath(), Json.write(complete(name).toJson()));
            reload();
            s.theme = "file:" + f.getName();
            s.themeEdits = "";
            s.wallpaper = wall;
            s.changed();
            app.show("Saved as " + name);
        } catch (IOException e) { app.show("The theme couldn't be saved"); }
    }

    public void delete(Skin k) {
        if (!k.id.startsWith("file:")) return;
        new File(folder, k.id.substring(5)).delete();
        reload();
        if (chosen(k)) choose(Skin.builtIn("skyline"));
    }

    public String code() { return Json.write(complete(now().name).toJson()); }

    /** Adds a theme from the text another player copied. Returns false when it isn't one. */
    public boolean paste(String text) {
        try {
            Object m = Json.parseObject(text.trim());
            if (Json.num(m, 0, "voxleTheme") < 1 && Json.num(m, 0, "skysongTheme") < 1) return false; // the second is from before the mod was renamed
            Skin k = Skin.fromJson(m, Skin.builtIn("skyline"));
            File f = new File(folder, Files2.safeName(k.name) + ".json");
            for (int i = 2; f.exists(); i++) f = new File(folder, Files2.safeName(k.name) + " " + i + ".json");
            Files2.writeAtomic(f.toPath(), Json.write(k.toJson()));
            reload();
            for (Skin o : own) if (o.id.equals("file:" + f.getName())) choose(o);
            return true;
        } catch (IOException | RuntimeException e) { return false; }
    }
}
