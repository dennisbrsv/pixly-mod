package dev.pixly.ui.theme;

import dev.pixly.core.util.ColorUtils;

/**
 * Resolves the active flat Dark/Light palette.
 */
public final class ThemeManager {
    private static PixlyTheme activeTheme = PixlyTheme.DARK;
    private static int cornerRadius = 4;

    private ThemeManager() {
    }

    public static void configure(PixlyTheme theme) {
        activeTheme = theme == null ? PixlyTheme.DARK : theme;
    }

    public static PixlyTheme theme() {
        return activeTheme;
    }

    public static boolean isLight() {
        return activeTheme.isLight();
    }

    public static int bgDeep() {
        return activeTheme.bgDeep;
    }

    public static int surface() {
        return activeTheme.surface;
    }

    public static int surfaceElevated() {
        return activeTheme.surfaceElevated;
    }

    public static int border() {
        return activeTheme.border;
    }

    public static int borderBright() {
        return activeTheme.borderBright;
    }

    public static int accent() {
        return activeTheme.accent;
    }

    public static int accentLight() {
        return activeTheme.accentLight;
    }

    public static int accentSoft(float alpha) {
        return ColorUtils.withAlphaF(activeTheme.accent, alpha);
    }

    public static int textPrimary() {
        return activeTheme.textPrimary;
    }

    public static int textMuted() {
        return activeTheme.textMuted;
    }

    public static int textDim() {
        return activeTheme.textDim;
    }

    public static int positive() {
        return activeTheme.positive;
    }

    public static int warning() {
        return activeTheme.warning;
    }

    public static int negative() {
        return activeTheme.negative;
    }

    public static int cornerRadius() {
        return cornerRadius;
    }
}
