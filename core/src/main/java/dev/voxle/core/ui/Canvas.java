package dev.voxle.core.ui;

/** The only drawing operation an adapter must provide: tinted, textured quads. */
public interface Canvas {
    /**
     * Draws part of an image. Corners are x,y,z triples in the order top-left, bottom-left, bottom-right,
     * top-right: framebuffer pixels with z = 0 on the HUD, or blocks from the camera in the world.
     *
     * Colours are premultiplied ARGB multiplied with the (premultiplied) texture, for the left and right edge.
     * Blending must be ONE, ONE_MINUS_SRC_ALPHA; a tint whose alpha is lower than its colour therefore adds
     * light, which is how glow is drawn without a separate blend mode.
     */
    void quad(PixelImage image, float[] corners, float u0, float v0, float u1, float v1, int tintLeft, int tintRight);
}
