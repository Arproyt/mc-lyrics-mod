package dev.voxle.core.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;

/** Small animated pixel stickers that come with Voxle. */
final class Critters {
    static final String[] NAMES = {"cube", "cat", "duck", "tape", "record", "ghost", "flower"};
    static final String[] LABELS = {"Jelly cube", "Headphone cat", "Duck", "Cassette", "Record", "Ghost", "Dancing flower"};

    private Critters() {}

    private static final String[] CAT = {
        "................", "...K.......K....", "..KOK.....KOK...", "..KOOKKKKKOOK...", ".RROOOOOOOOORR..", ".RRKOOOOOOOKRR..", ".RRKWKOOOWKKRR..", ".RRKKKOPOKKKRR..",
        "..KOOOOKOOOOK...", "..KOOOKKKOOOK...", "...KKOOOOOKK....", "..KOOOOOOOOOK...", ".KOOKOOOOOKOOK..", ".KOOKOOOOOKOOK..", "..KKOOKKKOOKK...", "...KKK...KKK...."};
    private static final String[] DUCK = {
        "................", ".....KKKK.......", "....KYYYYK......", "...KYYYYYYK.....", "...KYYKYYYK.....", ".KKKYYYYYYK.....", "KNNNNYYYYYK.....", ".KKKYYYYYK...KK.",
        "....KYYYKKKKKYK.", "...KYYYYYYYYYYK.", "..KYYYYKKYYYYYK.", "..KYYYYYKKKYYK..", "..KYYYYYYYYYYK..", "...KYYYYYYYYK...", "....KKKKKKKK....", ".....NN..NN....."};
    private static final String[] GHOST = {
        "................", "....KKKKKK......", "...KWWWWWWK.....", "..KWWWWWWWWK....", ".KWWWWWWWWWWK...", ".KWWKKWWKKWWK...", ".KWWKKWWKKWWK...", ".KWWWWWWWWWWK...",
        ".KWPWWKKWWPWK...", ".KWWWWKKWWWWK...", ".KWWWWWWWWWWK...", ".KWWWWWWWWWWK...", ".KWWWWWWWWWWK...", ".KWKWWKKWWKWK...", ".KK.KK..KK.KK...", "................"};
    private static final String[] TAPE = {
        "................", ".KKKKKKKKKKKKKK.", ".KTTTTTTTTTTTTK.", ".KTWWWWWWWWWWTK.", ".KTWRRRRRRRRWTK.", ".KTWWWWWWWWWWTK.", ".KTWKKKKKKKKWTK.", ".KTKWWK..KWWKTK.",
        ".KTKW.K..K.WKTK.", ".KTKWWK..KWWKTK.", ".KTWKKKKKKKKWTK.", ".KTTTTTTTTTTTTK.", ".KTTKNNNNNNKTTK.", ".KTKNNNNNNNNKTK.", ".KKKKKKKKKKKKKK.", "................"};
    private static final String[] FLOWER = {
        "......PPP.......", "....PPPPPPP.....", "...PPPYYYPPP....", "...PPYKYKYPP....", "...PPYYYYYPP....", "...PPYKKKYPP....", "....PPYYYPP.....", ".....PPPPP......",
        ".......G........", "..GG...G...GG...", "...GGG.G.GGG....", ".....GGGGG......", ".......G........", "....NNNNNNN.....", ".....NNNNN......", ".....NNNNN......"};

    private static final String[] CUBE = {
        "................", "...HHHHHHHHHH...", "..HH........HH..", "..H..JJJJJJ..H..", "..H.JLLJJJJJ.H..", ".RRJLLJJJJJJJRR.", ".RRJLJJJJJJJJRR.", ".RRJJKKJJKKJJRR.",
        ".RRJJKWJJKWJJRR.", "...JJKKJJKKJJ...", "...JPJJJJJJPJ...", "...JJJKKKKJJJ...", "...JJJJRRJJJJ...", "...jJJJJJJJJj...", "....jjjjjjjj....", "................"};

    private static int color(char c) {
        switch (c) {
            case 'J': return 0xff6fe08a; case 'j': return 0xff3fae62; case 'L': return 0xffc9ffd6; case 'H': return 0xff2a2a36;
            case 'K': return 0xff1b1b24; case 'O': return 0xfff29a3d; case 'W': return 0xffffffff; case 'P': return 0xffff8fb8; case 'R': return 0xffe8394f; case 'Y': return 0xffffd23f;
            case 'N': return 0xffe07a2c; case 'T': return 0xff2fa8a0; case 'G': return 0xff4fae4a; default: return 0;
        }
    }

    /** The mod's own mark: the jelly cube, crisp at any size. */
    static void mark(Graphics2D g, float x, float y, float size) {
        float u = size / 14;
        for (int r = 1; r < 15; r++) for (int k = 1; k < 15; k++) { int c = color(CUBE[r].charAt(k)); if (c == 0) continue; g.setColor(new Color(c == 0xff2a2a36 && Theme.skin.light() ? 0xff2a2a36 : c == 0xff2a2a36 ? 0xfff2f2fa : c)); g.fill(new java.awt.geom.Rectangle2D.Float(x + (k - 1) * u, y + (r - 1) * u, u + 0.35f, u + 0.35f)); }
    }

    static Gif make(String name) throws IOException {
        Gif g = new Gif();
        if (name.equals("record")) { for (int i = 0; i < 24; i++) g.add(record(i * 15), (i + 1) * 60); return g; }
        String[] art = name.equals("cube") ? CUBE : name.equals("cat") ? CAT : name.equals("duck") ? DUCK : name.equals("ghost") ? GHOST : name.equals("tape") ? TAPE : name.equals("flower") ? FLOWER : null;
        if (art == null) throw new IOException("Unknown sticker");
        int frames = 8;
        for (int f = 0; f < frames; f++) g.add(pixels(art, name, f / (double) frames), (f + 1) * 95);
        return g;
    }

    /** Bobs, leans or turns the little picture, always in whole pixels. */
    private static BufferedImage pixels(String[] art, String name, double t) {
        int u = 12, n = 20;
        BufferedImage i = new BufferedImage(n * u, n * u, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = i.createGraphics();
        double wave = Math.sin(t * Math.PI * 2);
        for (int y = 0; y < 16; y++) for (int x = 0; x < art[y].length(); x++) {
            char c = art[y].charAt(x);
            if (c == '.') continue;
            int dx = 0, dy = 0;
            if (name.equals("ghost")) { dy = (int) Math.round(wave * 1.4); if (y > 12) dx = (int) Math.round(Math.sin(t * Math.PI * 2 + x)); }
            else if (name.equals("flower")) dx = y < 13 ? (int) Math.round(wave * (13 - y) / 5.0) : 0;
            else if (name.equals("tape")) { if (c == 'W' && y > 6 && y < 10 && (x + y + (int) (t * 8)) % 3 == 0) c = 'T'; dy = wave > 0.6 ? -1 : 0; }
            else { dy = wave > 0 && y < 11 ? 1 : 0; if (name.equals("duck") && y < 9) dx = wave > 0.5 ? -1 : 0; if (y < 11 && name.equals("cat")) dx = Math.cos(t * Math.PI * 2) > 0.5 ? 1 : 0; }
            g.setColor(new Color(color(c), true));
            g.fillRect((x + 2 + dx) * u, (y + 2 + dy) * u, u, u);
        }
        g.dispose();
        return i;
    }

    private static BufferedImage record(double degrees) {
        int n = 240;
        BufferedImage i = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = i.createGraphics();
        Images.quality(g);
        g.rotate(Math.toRadians(degrees), n / 2.0, n / 2.0);
        g.setColor(new Color(0x17151a)); g.fill(new java.awt.geom.Ellipse2D.Float(6, 6, n - 12, n - 12));
        for (int k = 0; k < 6; k++) { g.setColor(new Color(255, 255, 255, 22)); float q = 52 + k * 10; g.draw(new java.awt.geom.Ellipse2D.Float(n / 2f - q, n / 2f - q, 2 * q, 2 * q)); }
        g.setColor(new Color(255, 255, 255, 60)); g.fill(new java.awt.geom.Arc2D.Float(10, 10, n - 20, n - 20, 20, 24, java.awt.geom.Arc2D.PIE)); g.fill(new java.awt.geom.Arc2D.Float(10, 10, n - 20, n - 20, 200, 24, java.awt.geom.Arc2D.PIE));
        g.setColor(new Color(0xff5a3c)); g.fill(new java.awt.geom.Ellipse2D.Float(n / 2f - 44, n / 2f - 44, 88, 88));
        g.setColor(new Color(0xffd23f)); g.fill(new java.awt.geom.Arc2D.Float(n / 2f - 44, n / 2f - 44, 88, 88, 0, 180, java.awt.geom.Arc2D.PIE));
        g.setColor(new Color(0x17151a)); g.fill(new java.awt.geom.Ellipse2D.Float(n / 2f - 7, n / 2f - 7, 14, 14));
        g.dispose();
        return i;
    }
}
