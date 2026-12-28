package dev.voxle.core.library;

import java.util.regex.Pattern;

/** Tells music from everything else that lives in the same folders. */
public final class Filter {
    private static final Pattern FOLDER = Pattern.compile("(?i)__macosx|\\$recycle\\.bin|s\\.?f\\.?x.*|.*[ _-]sfx|sound[ _-]?(effects?|fx).*|.*[ _-]sound[ _-]?effects?|foley|voice[ _-]?overs?|\\..+");

    private Filter() {}

    /** True for folders that hold sound effects or system files rather than songs. */
    public static boolean skipsFolder(String name) { return FOLDER.matcher(name).matches(); }

    /** True for the invisible companion files macOS leaves in archives. */
    public static boolean skipsFile(String name) { return name.startsWith("._"); }
}
