package com.jams.relicforge.core.visual;

/** RGB/HSV helpers on packed 0xRRGGBB ints. No AWT, so it's safe anywhere. */
public final class ColorMath {
    private ColorMath() {}

    /** @return {hue 0..1, saturation 0..1, value 0..1} */
    public static float[] toHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h;
        if (d == 0) h = 0;
        else if (max == r) h = ((g - b) / d) % 6f;
        else if (max == g) h = (b - r) / d + 2f;
        else h = (r - g) / d + 4f;
        h /= 6f;
        if (h < 0) h += 1f;
        float s = max == 0 ? 0 : d / max;
        return new float[]{h, s, max};
    }

    public static int fromHsv(float h, float s, float v) {
        h = ((h % 1f) + 1f) % 1f;
        s = clamp01(s);
        v = clamp01(v);
        float c = v * s, x = c * (1 - Math.abs((h * 6f) % 2f - 1)), m = v - c;
        float r, g, b;
        int sector = (int) (h * 6f) % 6;
        switch (sector) {
            case 0 -> { r = c; g = x; b = 0; }
            case 1 -> { r = x; g = c; b = 0; }
            case 2 -> { r = 0; g = c; b = x; }
            case 3 -> { r = 0; g = x; b = c; }
            case 4 -> { r = x; g = 0; b = c; }
            default -> { r = c; g = 0; b = x; }
        }
        return (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }

    /** Linear blend of two colours, t in 0..1. */
    public static int mix(int a, int b, float t) {
        t = clamp01(t);
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    public static float red(int rgb) { return ((rgb >> 16) & 0xFF) / 255f; }
    public static float green(int rgb) { return ((rgb >> 8) & 0xFF) / 255f; }
    public static float blue(int rgb) { return (rgb & 0xFF) / 255f; }

    private static float clamp01(float f) {
        return Math.max(0f, Math.min(1f, f));
    }
}
