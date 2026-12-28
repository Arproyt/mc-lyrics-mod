package dev.voxle.core.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.EnumMap;
import java.util.Map;
import java.util.StringTokenizer;

/**
 * Icons on a 24-unit grid. Path commands are absolute: M L C Z, plus "O cx cy r" for a circle and
 * "R x y w h r" for a rounded rectangle.
 */
public enum Icons {
    HOME(true, "M 12 3.2 L 20.5 10.6 L 20.5 20 C 20.5 20.8 20 21.3 19.2 21.3 L 14.6 21.3 L 14.6 15 L 9.4 15 L 9.4 21.3 L 4.8 21.3 C 4 21.3 3.5 20.8 3.5 20 L 3.5 10.6 Z"),
    SEARCH(false, "O 10.8 10.8 6.3 M 15.6 15.6 L 20.4 20.4"),
    LIBRARY(false, "M 5 4 L 5 20 M 10 4 L 10 20 M 14.6 4.8 L 19.2 19.6"),
    PLAYLISTS(false, "M 4 6.5 L 20 6.5 M 4 12 L 13 12 M 4 17.5 L 11 17.5 O 16.2 17.2 2.3 M 18.5 17.2 L 18.5 10.6 L 21 11.6"),
    NOW(false, "O 12 12 8.5 O 12 12 2.4"),
    LYRICS(false, "R 3.5 4.5 17 12.6 3 M 8 17.1 L 8 20.6 L 12.2 17.1 M 7.6 9 L 16.4 9 M 7.6 12.6 L 13 12.6"),
    SETTINGS(false, "M 4 7 L 9 7 M 14 7 L 20 7 O 11.5 7 2.4 M 4 17 L 10.5 17 M 15.5 17 L 20 17 O 13 17 2.4"),
    PLAY(true, "M 8 5.2 C 8 4.3 8.9 3.8 9.7 4.3 L 19.4 11 C 20.1 11.5 20.1 12.5 19.4 13 L 9.7 19.7 C 8.9 20.2 8 19.7 8 18.8 Z"),
    PAUSE(true, "R 6.4 4.6 4 14.8 1.3 R 13.6 4.6 4 14.8 1.3"),
    NEXT(true, "M 5 6.2 C 5 5.4 5.8 5 6.5 5.4 L 14.8 11.2 C 15.4 11.6 15.4 12.4 14.8 12.8 L 6.5 18.6 C 5.8 19 5 18.6 5 17.8 Z R 16.6 5 2.6 14 1.1"),
    PREVIOUS(true, "M 19 6.2 C 19 5.4 18.2 5 17.5 5.4 L 9.2 11.2 C 8.6 11.6 8.6 12.4 9.2 12.8 L 17.5 18.6 C 18.2 19 19 18.6 19 17.8 Z R 4.8 5 2.6 14 1.1"),
    SHUFFLE(false, "M 3.5 7 L 6.5 7 C 11.5 7 11.5 17 16.5 17 L 20 17 M 3.5 17 L 6.5 17 C 8.4 17 9.6 15.6 10.5 14 M 13 10 C 13.9 8.4 14.8 7 16.5 7 L 20 7 M 17.6 4.5 L 20.2 7 L 17.6 9.5 M 17.6 14.5 L 20.2 17 L 17.6 19.5"),
    REPEAT(false, "M 4 11.5 L 4 10 C 4 8.2 5.2 7 7 7 L 19.6 7 M 17 4.3 L 19.7 7 L 17 9.7 M 20 12.5 L 20 14 C 20 15.8 18.8 17 17 17 L 4.4 17 M 7 14.3 L 4.3 17 L 7 19.7"),
    HEART(false, "M 12 20 C 5 15.5 3.3 12.2 3.3 9 C 3.3 6.2 5.4 4.4 7.7 4.4 C 9.6 4.4 11.1 5.4 12 7 C 12.9 5.4 14.4 4.4 16.3 4.4 C 18.6 4.4 20.7 6.2 20.7 9 C 20.7 12.2 19 15.5 12 20 Z"),
    HEART_FULL(true, "M 12 20.6 C 4.6 16 2.6 12.4 2.6 9 C 2.6 5.8 5 3.7 7.7 3.7 C 9.5 3.7 11.1 4.6 12 6 C 12.9 4.6 14.5 3.7 16.3 3.7 C 19 3.7 21.4 5.8 21.4 9 C 21.4 12.4 19.4 16 12 20.6 Z"),
    VOLUME(false, "M 4 9.6 L 4 14.4 L 7.4 14.4 L 12 18.4 L 12 5.6 L 7.4 9.6 Z M 15.5 9.2 C 17 10.8 17 13.2 15.5 14.8 M 18.2 6.8 C 21 9.8 21 14.2 18.2 17.2"),
    MUTE(false, "M 4 9.6 L 4 14.4 L 7.4 14.4 L 12 18.4 L 12 5.6 L 7.4 9.6 Z M 15.8 9.6 L 20.6 14.4 M 20.6 9.6 L 15.8 14.4"),
    MORE(true, "O 5.5 12 1.7 O 12 12 1.7 O 18.5 12 1.7"),
    PLUS(false, "M 12 5 L 12 19 M 5 12 L 19 12"),
    CLOSE(false, "M 6 6 L 18 18 M 18 6 L 6 18"),
    BACK(false, "M 14.5 5.5 L 8 12 L 14.5 18.5"),
    CLOCK(false, "O 12 12 8.3 M 12 7.2 L 12 12 L 15.4 14"),
    FOLDER(false, "M 3.5 6.8 C 3.5 5.8 4.2 5.1 5.2 5.1 L 9.4 5.1 L 11.6 7.6 L 18.8 7.6 C 19.8 7.6 20.5 8.3 20.5 9.3 L 20.5 17.2 C 20.5 18.2 19.8 18.9 18.8 18.9 L 5.2 18.9 C 4.2 18.9 3.5 18.2 3.5 17.2 Z"),
    SKY(false, "M 7 18 C 4.6 18 3 16.4 3 14.3 C 3 12.3 4.5 10.8 6.5 10.7 C 7.1 8 9.4 6.2 12.2 6.2 C 15.4 6.2 17.8 8.5 18 11.5 C 19.8 11.7 21 13 21 14.7 C 21 16.6 19.6 18 17.6 18 Z"),
    EYE_OFF(false, "M 4 4.5 L 20 19.5 M 9.4 6.6 C 15.2 4.9 19.2 8.8 21 12 C 20.4 13.1 19.5 14.3 18.3 15.3 M 6.4 8 C 4.8 9.1 3.7 10.6 3 12 C 5 15.7 9.4 19.2 14.6 17.4"),
    QUEUE(false, "M 4 6.5 L 20 6.5 M 4 12 L 20 12 M 4 17.5 L 14 17.5"),
    TRASH(false, "M 4.5 7 L 19.5 7 M 9 7 L 9 4.6 L 15 4.6 L 15 7 M 6.5 7 L 7.4 19.6 L 16.6 19.6 L 17.5 7"),
    FORWARD(false, "M 9.5 5.5 L 16 12 L 9.5 18.5"),
    SLIDERS(false, "M 5 4 L 5 9.5 M 5 14.5 L 5 20 M 2.8 12 L 7.2 12 M 12 4 L 12 6 M 12 11 L 12 20 M 9.8 8.5 L 14.2 8.5 M 19 4 L 19 12.5 M 19 17.5 L 19 20 M 16.8 15 L 21.2 15"),
    EFFECTS(false, "M 3.5 12 C 6 4 8 4 10 12 C 12 20 14 20 16 12 C 17 8.5 18.4 7.6 20.5 10"),
    MINUS(false, "M 5 12 L 19 12"),
    CHECK(false, "M 5 12.6 L 10 17.4 L 19.2 7"),
    IMAGE(false, "R 3.5 5 17 14 3 M 4 16.5 L 9 11.5 L 13.5 16 L 16 13.6 L 20.2 17.2 O 15.4 9.4 1.2"),
    IMPORT(false, "M 12 4 L 12 14.5 M 7.6 10.4 L 12 14.8 L 16.4 10.4 M 4.5 16 L 4.5 19.5 L 19.5 19.5 L 19.5 16"),
    CHART(true, "R 4 12 3.8 8 1.4 R 10.1 5 3.8 15 1.4 R 16.2 9 3.8 11 1.4"),
    SPARK(true, "M 12 3 C 12.8 8.4 15.6 11.2 21 12 C 15.6 12.8 12.8 15.6 12 21 C 11.2 15.6 8.4 12.8 3 12 C 8.4 11.2 11.2 8.4 12 3 Z"),
    FOLDER_NOTE(true, "M 3 6.6 C 3 5.2 4 4.3 5.4 4.3 L 9.5 4.3 L 11.8 6.9 L 18.6 6.9 C 20 6.9 21 7.9 21 9.3 L 21 17.3 C 21 18.7 20 19.7 18.6 19.7 L 5.4 19.7 C 4 19.7 3 18.7 3 17.3 Z"),
    LINK(false, "M 10 14 L 14 10 M 11 7.4 L 13.2 5.2 C 15 3.4 17.6 3.4 19.1 5 C 20.6 6.5 20.6 9 18.8 10.8 L 16.6 13 M 13 16.6 L 10.8 18.8 C 9 20.6 6.4 20.6 4.9 19 C 3.4 17.5 3.4 15 5.2 13.2 L 7.4 11"),
    GIF(false, "R 3.5 5.5 17 13 3 M 10 10 C 8.4 8.8 6.6 10 6.6 12 C 6.6 14.2 8.6 15.2 10.2 14 L 10.2 12.4 L 9 12.4 M 12.8 9.4 L 12.8 14.6 M 17.8 9.4 L 15.2 9.4 L 15.2 14.6 M 15.2 12 L 17.2 12"),
    BRUSH(false, "M 20 4 L 11.5 13.5 M 14.2 16 L 9.2 11.2 M 9 12.4 C 6 12.2 5.4 15 5.2 17 C 5 18.8 4 19.4 3.4 19.6 C 7.4 21 12.4 19.4 12.4 15.6"),
    GLOBE(false, "O 12 12 8.4 M 3.8 12 L 20.2 12 M 12 3.6 C 8 8 8 16 12 20.4 C 16 16 16 8 12 3.6"),
    PERSON(false, "O 12 8 3.8 M 4.6 20 C 5 15.6 8 14 12 14 C 16 14 19 15.6 19.4 20"),
    COPY(false, "R 8.5 8.5 11 11 2.2 M 15.4 8.4 L 15.4 6.2 C 15.4 5 14.6 4.4 13.6 4.4 L 6.2 4.4 C 5 4.4 4.4 5.2 4.4 6.2 L 4.4 13.6 C 4.4 14.8 5.2 15.4 6.2 15.4 L 8.4 15.4"),
    PEN(false, "M 5 19 L 5.8 15.2 L 15.6 5.4 L 18.6 8.4 L 8.8 18.2 Z");

    private static final Map<Icons, Path2D> PATHS = new EnumMap<Icons, Path2D>(Icons.class);
    private final boolean filled;
    private final String data;

    Icons(boolean filled, String data) { this.filled = filled; this.data = data; }

    private synchronized Path2D path() {
        Path2D p = PATHS.get(this);
        if (p == null) PATHS.put(this, p = parse(data));
        return p;
    }

    private static Path2D parse(String d) {
        Path2D p = new Path2D.Float(Path2D.WIND_NON_ZERO);
        StringTokenizer t = new StringTokenizer(d);
        while (t.hasMoreTokens()) {
            char c = t.nextToken().charAt(0);
            if (c == 'M') p.moveTo(f(t), f(t));
            else if (c == 'L') p.lineTo(f(t), f(t));
            else if (c == 'C') p.curveTo(f(t), f(t), f(t), f(t), f(t), f(t));
            else if (c == 'Z') p.closePath();
            else if (c == 'O') { float x = f(t), y = f(t), r = f(t); p.append(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), false); }
            else if (c == 'R') { float x = f(t), y = f(t), w = f(t), h = f(t), r = f(t); p.append(new RoundRectangle2D.Float(x, y, w, h, 2 * r, 2 * r), false); }
        }
        return p;
    }

    private static float f(StringTokenizer t) { return Float.parseFloat(t.nextToken()); }

    /** Draws the icon centred on a point. */
    public void draw(Graphics2D g, float cx, float cy, float size, Color c) {
        AffineTransform old = g.getTransform();
        g.translate(cx - size / 2, cy - size / 2);
        g.scale(size / 24, size / 24);
        g.setColor(c);
        if (filled) g.fill(path());
        else {
            g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(path());
        }
        g.setTransform(old);
    }
}
