package dev.pixly.core.util;

/**
 * ARGB color math helpers for glass surfaces, gradients, glows, and smooth UI transitions.
 */
public final class ColorUtils {
    private ColorUtils() {
    }

    public static int argb(int a, int r, int g, int b) {
        return ((clamp(a) & 0xFF) << 24)
                | ((clamp(r) & 0xFF) << 16)
                | ((clamp(g) & 0xFF) << 8)
                | (clamp(b) & 0xFF);
    }

    public static int rgb(int r, int g, int b) {
        return argb(255, r, g, b);
    }

    public static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    public static int red(int color) {
        return (color >>> 16) & 0xFF;
    }

    public static int green(int color) {
        return (color >>> 8) & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    public static int withAlpha(int color, int alpha) {
        return (clamp(alpha) << 24) | (color & 0x00FFFFFF);
    }

    public static int withAlphaF(int color, float alphaFactor) {
        return withAlpha(color, Math.round(clampF(alphaFactor) * 255f));
    }

    public static int multiplyAlpha(int color, float factor) {
        return withAlpha(color, Math.round(alpha(color) * clampF(factor)));
    }

    public static int lerp(int from, int to, float t) {
        float k = clampF(t);
        int a = Math.round(alpha(from) + (alpha(to) - alpha(from)) * k);
        int r = Math.round(red(from) + (red(to) - red(from)) * k);
        int g = Math.round(green(from) + (green(to) - green(from)) * k);
        int b = Math.round(blue(from) + (blue(to) - blue(from)) * k);
        return argb(a, r, g, b);
    }

    public static int brighten(int color, float amount) {
        return lerp(color, withAlpha(0xFFFFFF, alpha(color)), amount);
    }

    public static int darken(int color, float amount) {
        return lerp(color, withAlpha(0x000000, alpha(color)), amount);
    }

    public static int hsvToArgb(float h, float s, float v, int alpha) {
        float hh = ((h % 1f) + 1f) % 1f;
        float ss = clampF(s);
        float vv = clampF(v);
        int i = (int) (hh * 6f);
        float f = hh * 6f - i;
        float p = vv * (1f - ss);
        float q = vv * (1f - f * ss);
        float t = vv * (1f - (1f - f) * ss);
        float r, g, b;
        switch (i % 6) {
            case 0 -> { r = vv; g = t; b = p; }
            case 1 -> { r = q; g = vv; b = p; }
            case 2 -> { r = p; g = vv; b = t; }
            case 3 -> { r = p; g = q; b = vv; }
            case 4 -> { r = t; g = p; b = vv; }
            default -> { r = vv; g = p; b = q; }
        }
        return argb(alpha, Math.round(r * 255f), Math.round(g * 255f), Math.round(b * 255f));
    }

    public static float[] argbToHsv(int color) {
        float r = red(color) / 255f;
        float g = green(color) / 255f;
        float b = blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float h = 0f;
        if (delta > 0.0001f) {
            if (max == r) {
                h = ((g - b) / delta) % 6f;
            } else if (max == g) {
                h = ((b - r) / delta) + 2f;
            } else {
                h = ((r - g) / delta) + 4f;
            }
            h /= 6f;
            if (h < 0f) {
                h += 1f;
            }
        }
        float s = max <= 0.0001f ? 0f : delta / max;
        return new float[]{h, s, max};
    }

    public static String toHex(int color) {
        return String.format("#%06X", color & 0x00FFFFFF);
    }

    public static int parseHex(String hex, int fallback) {
        if (hex == null) {
            return fallback;
        }
        String s = hex.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        try {
            if (s.length() == 6) {
                return 0xFF000000 | Integer.parseInt(s, 16);
            }
            if (s.length() == 8) {
                return (int) Long.parseLong(s, 16);
            }
        } catch (NumberFormatException ignored) {
        }
        return fallback;
    }

    public static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    public static float clampF(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
