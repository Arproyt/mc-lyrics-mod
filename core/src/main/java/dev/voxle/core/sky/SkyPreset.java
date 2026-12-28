package dev.voxle.core.sky;

import dev.voxle.core.Settings;

/** One-click looks for Sky Lyrics. */
public enum SkyPreset {
    PINK_NEON("Pink neon", Settings.SkyColors.GRADIENT, 0xff4fb4, 0xffa05f, 1.15f),
    PURPLE_GALAXY("Purple galaxy", Settings.SkyColors.GRADIENT, 0x7a5cff, 0xe06bff, 1.25f),
    ORANGE_SUNSET("Orange sunset", Settings.SkyColors.GRADIENT, 0xff9a3c, 0xff4f7b, 1.05f),
    LAVENDER("Lavender", Settings.SkyColors.GRADIENT, 0xf1eaff, 0xa98bff, 0.7f),
    ICE("Ice", Settings.SkyColors.GRADIENT, 0x8fe9ff, 0x5a9dff, 1.1f),
    GOLD("Gold", Settings.SkyColors.GRADIENT, 0xffe08a, 0xffa531, 1f),
    WHITE("Clean white", Settings.SkyColors.SOLID, 0xffffff, 0xffffff, 0.35f),
    MINT("Mint", Settings.SkyColors.GRADIENT, 0xb8ffe0, 0x3fd8a4, 0.9f),
    CHERRY("Cherry", Settings.SkyColors.GRADIENT, 0xffb3c8, 0xff2f62, 1.05f),
    LIME("Lime", Settings.SkyColors.GRADIENT, 0xf1ff8a, 0x86e83a, 1f),
    BLOOD("Blood", Settings.SkyColors.GRADIENT, 0xff6a5a, 0xb30f1e, 1.2f),
    CYBER("Cyber", Settings.SkyColors.GRADIENT, 0x35e8ff, 0xff4fd0, 1.25f),
    CREAM("Cream", Settings.SkyColors.SOLID, 0xfff2d6, 0xfff2d6, 0.4f),
    COFFEE("Copper", Settings.SkyColors.GRADIENT, 0xffd2a8, 0xc8743a, 0.8f),
    INK("Ink", Settings.SkyColors.SOLID, 0x1c2233, 0x1c2233, 0f),
    BUBBLEGUM("Bubblegum", Settings.SkyColors.GRADIENT, 0xff9ad5, 0x9ad8ff, 0.8f),
    PEACH("Peach", Settings.SkyColors.GRADIENT, 0xffd3b0, 0xff8f8f, 0.8f),
    OCEAN("Ocean", Settings.SkyColors.GRADIENT, 0x7ff0e0, 0x2f7dff, 1.1f),
    GRAPE("Grape soda", Settings.SkyColors.GRADIENT, 0xc9a0ff, 0x6a4bff, 1.1f),
    EMERALD("Emerald", Settings.SkyColors.GRADIENT, 0x5dffb0, 0x12b981, 1.1f),
    BUTTER("Butter", Settings.SkyColors.SOLID, 0xffe89a, 0xffe89a, 0.55f),
    RAINBOW("Rainbow", Settings.SkyColors.RAINBOW, 0xff5fc0, 0xb06bff, 1f);

    public final String label;
    public final Settings.SkyColors colors;
    public final int a, b;
    private final float glow;

    SkyPreset(String label, Settings.SkyColors colors, int a, int b, float glow) { this.label = label; this.colors = colors; this.a = a; this.b = b; this.glow = glow; }

    public void apply(Settings s) {
        s.skyColors = colors;
        s.skyColorA = a;
        s.skyColorB = b;
        s.skyGlow = glow;
        s.changed();
    }

    public boolean matches(Settings s) { return s.skyColors == colors && (colors == Settings.SkyColors.RAINBOW || s.skyColorA == a && s.skyColorB == b); }
}
