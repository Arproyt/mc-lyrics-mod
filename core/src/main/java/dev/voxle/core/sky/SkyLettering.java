package dev.voxle.core.sky;

import dev.voxle.core.Settings;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;

/** Draws a sample of a lyric font for the settings page, using the same letters as the sky. */
public final class SkyLettering {
    private SkyLettering() {}

    public static float width(String text, Settings.SkyFont font, float size) { return WordImages.measure(text, font) * size / WordImages.FONT_PX; }

    public static void draw(Graphics2D g, String text, Settings.SkyFont font, float x, float baseline, float size, Color c) {
        g.setColor(c);
        if (font == Settings.SkyFont.PIXEL && PixelLetters.covers(text)) {
            AffineTransform t = g.getTransform();
            double k = size / WordImages.FONT_PX;
            g.translate(x, baseline - 7 * PixelLetters.CELL * k);
            g.scale(k, k);
            PixelLetters.draw(g, text, 0, 0);
            g.setTransform(t);
            return;
        }
        Font f = WordImages.font(text, font);
        g.setFont(f.deriveFont(f.getSize2D() * size / WordImages.FONT_PX));
        g.drawString(text, x, baseline);
    }
}
