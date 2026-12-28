package dev.voxle.core.audio;

/** Folds any channel layout down to stereo without clipping. */
final class Downmix {
    /** Channel orders used by the containers this package reads. */
    enum Order { WAVE, MPEG }

    private final float[] left, right;

    Downmix(int channels, Order order) {
        left = new float[channels];
        right = new float[channels];
        // L R C F(LFE) l r (surround) l r (side)
        String wave = channels == 1 ? "C" : channels == 2 ? "LR" : channels == 3 ? "LRC" : channels == 4 ? "LRlr" : channels == 5 ? "LRClr" : channels == 6 ? "LRCFlr" : channels == 7 ? "LRCFClr" : "LRCFlrlr";
        String mpeg = channels == 1 ? "C" : channels == 2 ? "LR" : channels == 3 ? "CLR" : channels == 4 ? "CLRC" : channels == 5 ? "CLRlr" : channels == 6 ? "CLRlrF" : "CLRlrlrF";
        String map = order == Order.WAVE ? wave : mpeg;
        for (int i = 0; i < channels; i++) {
            char c = i < map.length() ? map.charAt(i) : 'F';
            if (c == 'L') left[i] = 1;
            else if (c == 'R') right[i] = 1;
            else if (c == 'C') left[i] = right[i] = channels == 1 ? 1 : 0.7071f;
            else if (c == 'l') left[i] = 0.7071f;
            else if (c == 'r') right[i] = 0.7071f;
        }
        float l = 0, r = 0;
        for (int i = 0; i < channels; i++) { l += left[i]; r += right[i]; }
        float peak = Math.max(1, Math.max(l, r));
        for (int i = 0; i < channels; i++) { left[i] /= peak; right[i] /= peak; }
    }

    int channels() { return left.length; }

    /** Mixes one frame whose channels start at {@code in[at]}. */
    void mix(float[] in, int at, float[] out, int o) {
        float l = 0, r = 0;
        for (int i = 0; i < left.length; i++) { l += in[at + i] * left[i]; r += in[at + i] * right[i]; }
        out[o] = l;
        out[o + 1] = r;
    }
}
