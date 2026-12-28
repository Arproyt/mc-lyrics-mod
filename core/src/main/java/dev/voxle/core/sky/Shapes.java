package dev.voxle.core.sky;

import dev.voxle.core.ui.PixelImage;
import java.awt.image.BufferedImage;

/** Little pixel pictures for words that mean something: hearts, flames, drops, flakes, stars, coins, notes, smoke and blossoms. */
final class Shapes {
    private static final String[][] ART = {
        {".22.22.", "2112112", "2111112", "2111112", ".21112.", "..212..", "...2..."},
        {"...1...", "..11.1.", ".12111.", ".122211", "1123321", "1233321", ".12321."},
        {"...1...", ".1.1.1.", "..111..", "1112111", "..111..", ".1.1.1.", "...1..."},
        {"...1...", "...1...", "..121..", ".12221.", ".13221.", ".12221.", "..111.."},
        {"...1...", "...1...", "..121..", "1123211", "..121..", "...1...", "...1..."},
        {"..111..", ".12221.", "1232221", "1232221", "1222221", ".12221.", "..111.."},
        {"...1111", "...1..1", "...1..1", "...1..1", ".111111", "1111111", ".11..1."},
        {"..11...", ".12211.", "1222221", "1222222", ".122221", "..1111.", "......."},
        {"..1.1..", ".12121.", "1212121", ".13331.", "1212121", ".12121.", "..1.1.."}};
    private static final int[][] INKS = {{0xff5c8a, 0xd61f5a, 0}, {0xff5a1f, 0xffa52e, 0xffee8a}, {0xd9f6ff, 0x9fe6ff, 0}, {0x3f8cff, 0x7fc0ff, 0xe8f6ff}, {0xffd95a, 0xfff0ae, 0xffffff}, {0xd99a1c, 0xffd24a, 0xfff3b8}, {0xffffff, 0xffffff, 0}, {0x9a94ae, 0xc9c4d8, 0}, {0xff86bd, 0xffc4de, 0xffe27a}};
    private static final PixelImage[] READY = new PixelImage[ART.length];

    static PixelImage of(Expression.Mood m) {
        int i;
        switch (m) {
            case LOVE: i = 0; break;
            case FIRE: i = 1; break;
            case COLD: i = 2; break;
            case WATER: i = 3; break;
            case STAR: i = 4; break;
            case GOLD: i = 5; break;
            case MUSIC: i = 6; break;
            case SMOKE: i = 7; break;
            case FLOWER: i = 8; break;
            default: return null;
        }
        if (READY[i] == null) {
            int cell = 8, pad = 4;
            BufferedImage b = new BufferedImage(7 * cell + 2 * pad, 7 * cell + 2 * pad, BufferedImage.TYPE_INT_ARGB_PRE);
            for (int y = 0; y < 7; y++) for (int x = 0; x < 7; x++) {
                int c = ART[i][y].charAt(x) - '1';
                if (c >= 0) for (int k = 0; k < cell * cell; k++) b.setRGB(pad + x * cell + k % cell, pad + y * cell + k / cell, 0xff000000 | INKS[i][c]);
            }
            READY[i] = new PixelImage(b);
        }
        return READY[i];
    }

    private Shapes() {}
}
