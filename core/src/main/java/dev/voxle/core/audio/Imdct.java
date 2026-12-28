package dev.voxle.core.audio;

/** Inverse modified discrete cosine transform through a quarter-length complex FFT. */
final class Imdct {
    private final int n, n2, n4, n8;
    private final float[] cos, sin, wr, wi, re, im;
    private final int[] rev;

    /** {@code n} is the window length: twice the number of coefficients. */
    Imdct(int n) {
        this.n = n;
        n2 = n / 2; n4 = n / 4; n8 = n / 8;
        cos = new float[n4]; sin = new float[n4];
        double s = Math.sqrt(2.0 / n);
        for (int k = 0; k < n4; k++) { double a = 2 * Math.PI * (k + 0.125) / n; cos[k] = (float) (s * Math.cos(a)); sin[k] = (float) (s * Math.sin(a)); }
        wr = new float[n4 / 2]; wi = new float[n4 / 2];
        for (int k = 0; k < n4 / 2; k++) { double a = 2 * Math.PI * k / n4; wr[k] = (float) Math.cos(a); wi[k] = (float) Math.sin(a); }
        re = new float[n4]; im = new float[n4];
        rev = new int[n4];
        int bits = Integer.numberOfTrailingZeros(n4);
        for (int i = 0; i < n4; i++) rev[i] = Integer.reverse(i) >>> 32 - bits;
    }

    /** out[i] = 2/n * sum of in[k] * cos(2 pi / n * (i + 1/2 + n/4) * (k + 1/2)) */
    void transform(float[] in, int at, float[] out) {
        for (int k = 0; k < n4; k++) {
            float a = in[at + 2 * k], b = in[at + n2 - 1 - 2 * k];
            int j = rev[k];
            im[j] = a * cos[k] + b * sin[k];
            re[j] = b * cos[k] - a * sin[k];
        }
        for (int len = 2; len <= n4; len <<= 1) {
            int half = len >> 1, step = n4 / len;
            for (int i = 0; i < n4; i += len) for (int k = 0, t = 0; k < half; k++, t += step) {
                int p = i + k, q = p + half;
                float xr = re[q] * wr[t] - im[q] * wi[t], xi = re[q] * wi[t] + im[q] * wr[t];
                re[q] = re[p] - xr; im[q] = im[p] - xi;
                re[p] += xr; im[p] += xi;
            }
        }
        for (int k = 0; k < n4; k++) {
            float r = re[k], i = im[k];
            im[k] = i * cos[k] + r * sin[k];
            re[k] = r * cos[k] - i * sin[k];
        }
        for (int k = 0; k < n8; k++) {
            out[2 * k] = im[n8 + k];
            out[2 * k + 1] = -re[n8 - 1 - k];
            out[n4 + 2 * k] = re[k];
            out[n4 + 2 * k + 1] = -im[n4 - 1 - k];
            out[n2 + 2 * k] = re[n8 + k];
            out[n2 + 2 * k + 1] = -im[n8 - 1 - k];
            out[n2 + n4 + 2 * k] = -im[k];
            out[n2 + n4 + 2 * k + 1] = re[n4 - 1 - k];
        }
    }
}
