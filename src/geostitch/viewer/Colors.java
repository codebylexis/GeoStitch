package geostitch.viewer;

/** Color conversion for the overlays. */
final class Colors {
    private Colors() {}

    /** Color of a stitch: the hue runs along the row and the lightness from the first row to the last. */
    static float[] forStitch(double alongRow, double acrossRows) {
        float lightness = 0.35f + 0.35f * (float) Math.max(0, Math.min(1, acrossRows));
        return hslToRgb((float) alongRow, 0.9f, lightness);
    }

    /** Converts HSL to RGB values from 0 to 1. Any finite hue is accepted and wraps around at 1. */
    static float[] hslToRgb(float h, float s, float l) {
        float hue = h - (float) Math.floor(h);
        float q = l < 0.5f ? l * (1 + s) : l + s - l * s;
        float p = 2 * l - q;
        return new float[] {channel(p, q, hue + 1 / 3f), channel(p, q, hue), channel(p, q, hue - 1 / 3f)};
    }

    private static float channel(float p, float q, float t) {
        if (t < 0) t += 1;
        if (t > 1) t -= 1;
        float value = p;
        if (t < 1 / 6f) value = p + (q - p) * 6 * t;
        else if (t < 1 / 2f) value = q;
        else if (t < 2 / 3f) value = p + (q - p) * (2 / 3f - t) * 6;
        return Math.max(0, Math.min(1, value));
    }
}
