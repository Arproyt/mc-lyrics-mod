package dev.voxle.core.sky;

import java.awt.Graphics2D;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** A 5 by 7 block alphabet in capitals, drawn as squares so it stays razor sharp at any size. */
final class PixelLetters {
    static final int CELL = 9;
    private static final Map<Character, String[]> GLYPHS = new HashMap<Character, String[]>();

    private static void put(char c, String rows) { GLYPHS.put(c, rows.split("/")); }

    static {
        put('A', " ### /#   #/#   #/#####/#   #/#   #/#   #");
        put('B', "#### /#   #/#   #/#### /#   #/#   #/#### ");
        put('C', " ### /#   #/#    /#    /#    /#   #/ ### ");
        put('D', "#### /#   #/#   #/#   #/#   #/#   #/#### ");
        put('E', "#####/#    /#    /#### /#    /#    /#####");
        put('F', "#####/#    /#    /#### /#    /#    /#    ");
        put('G', " ### /#   #/#    /# ###/#   #/#   #/ ### ");
        put('H', "#   #/#   #/#   #/#####/#   #/#   #/#   #");
        put('I', "###/ # / # / # / # / # /###");
        put('J', "    #/    #/    #/    #/#   #/#   #/ ### ");
        put('K', "#   #/#  # /# #  /##   /# #  /#  # /#   #");
        put('L', "#    /#    /#    /#    /#    /#    /#####");
        put('M', "#   #/## ##/# # #/# # #/#   #/#   #/#   #");
        put('N', "#   #/##  #/# # #/#  ##/#   #/#   #/#   #");
        put('O', " ### /#   #/#   #/#   #/#   #/#   #/ ### ");
        put('P', "#### /#   #/#   #/#### /#    /#    /#    ");
        put('Q', " ### /#   #/#   #/#   #/# # #/#  # / ## #");
        put('R', "#### /#   #/#   #/#### /# #  /#  # /#   #");
        put('S', " ####/#    /#    / ### /    #/    #/#### ");
        put('T', "#####/  #  /  #  /  #  /  #  /  #  /  #  ");
        put('U', "#   #/#   #/#   #/#   #/#   #/#   #/ ### ");
        put('V', "#   #/#   #/#   #/#   #/#   #/ # # /  #  ");
        put('W', "#   #/#   #/#   #/# # #/# # #/## ##/#   #");
        put('X', "#   #/#   #/ # # /  #  / # # /#   #/#   #");
        put('Y', "#   #/#   #/ # # /  #  /  #  /  #  /  #  ");
        put('Z', "#####/    #/   # /  #  / #   /#    /#####");
        put('0', " ### /#   #/#  ##/# # #/##  #/#   #/ ### ");
        put('1', " # /## / # / # / # / # /###");
        put('2', " ### /#   #/    #/  ## / #   /#    /#####");
        put('3', "#### /    #/    #/ ### /    #/    #/#### ");
        put('4', "#   #/#   #/#   #/#####/    #/    #/    #");
        put('5', "#####/#    /#### /    #/    #/#   #/ ### ");
        put('6', " ### /#    /#    /#### /#   #/#   #/ ### ");
        put('7', "#####/    #/   # /  #  /  #  /  #  /  #  ");
        put('8', " ### /#   #/#   #/ ### /#   #/#   #/ ### ");
        put('9', " ### /#   #/#   #/ ####/    #/    #/ ### ");
        put(' ', "   /   /   /   /   /   /   ");
        put('.', " / / / / / /#");
        put(',', "  /  /  /  /  / #/# ");
        put('!', "#/#/#/#/#/ /#");
        put('?', " ### /#   #/    #/   # /  #  /     /  #  ");
        put('\'', "#/#/ / / / / ");
        put('"', "# #/# #/   /   /   /   /   ");
        put('-', "   /   /   /###/   /   /   ");
        put(':', " / /#/ / /#/ ");
        put(';', "  /  / #/  /  / #/# ");
        put('(', " #/# /# /# /# /# / #");
        put(')', "# / #/ #/ #/ #/ #/# ");
        put('&', " ##  /#  # /# #  / #   /# # #/#  # / ## #");
        put('/', "    #/    #/   # /  #  / #   /#    /#    ");
        put('*', "     /# # #/ ### /#####/ ### /# # #/     ");
    }

    private PixelLetters() {}

    private static String plain(String s) {
        return Normalizer.normalize(s.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201c', '"').replace('\u201d', '"').replace('\u2013', '-').replace('\u2014', '-').replace("\u2026", "..."), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").toUpperCase(Locale.ROOT);
    }

    static boolean covers(String s) {
        for (char c : plain(s).toCharArray()) if (!GLYPHS.containsKey(c)) return false;
        return true;
    }

    static int columns(String s) {
        int n = -2;
        for (char c : plain(s).toCharArray()) n += GLYPHS.get(c)[0].length() + 2; // two columns apart: airy, like signage
        return Math.max(1, n);
    }

    static void draw(Graphics2D g, String s, int x, int y) {
        for (char c : plain(s).toCharArray()) {
            String[] rows = GLYPHS.get(c);
            for (int r = 0; r < 7; r++) for (int k = 0; k < rows[r].length(); k++) if (rows[r].charAt(k) == '#') g.fillRect(x + k * CELL, y + r * CELL, CELL, CELL);
            x += (rows[0].length() + 2) * CELL;
        }
    }
}
