package dev.pixly.ui.theme;

import dev.pixly.core.util.ColorUtils;

/**
 * Provides resolved theme colors incorporating user customization (glass opacity,
 * custom accent override, corner radius, glow intensity, and animation speed).
 */
public final class ThemeManager {
    private static PixlyTheme activeTheme = PixlyTheme.AZURE;
    private static boolean useCustomAccent = false;
    private static int customAccent = 0xFF3B9EFF;
    private static float glassOpacity = 0.84f;
    private static float glowIntensity = 0.65f;
    private static float cornerRadius = 8f;
    private static float animationSpeed = 1.0f;
    private static boolean dropShadows = true;
    private static boolean shimmerEnabled = true;

    private ThemeManager() {
    }

    public static void configure(
            PixlyTheme theme,
            boolean customAccentEnabled,
            int customAccentArgb,
            float glassOpacityValue,
            float glowIntensityValue,
            float cornerRadiusValue,
            float animSpeed,
            boolean shadows,
            boolean shimmer
    ) {
        activeTheme = theme == null ? PixlyTheme.AZURE : theme;
        useCustomAccent = customAccentEnabled;
        customAccent = customAccentArgb;
        glassOpacity = ColorUtils.clampF(glassOpacityValue);
        glowIntensity = ColorUtils.clampF(glowIntensityValue);
        cornerRadius = Math.max(0f, Math.min(16f, cornerRadiusValue));
        animationSpeed = Math.max(0.25f, Math.min(2.5f, animSpeed));
        dropShadows = shadows;
        shimmerEnabled = shimmer;
    }

    public static PixlyTheme theme() {
        return activeTheme;
    }

    public static int accent() {
        return useCustomAccent ? (0xFF000000 | customAccent) : activeTheme.accent;
    }

    public static int accentLight() {
        return useCustomAccent ? ColorUtils.brighten(accent(), 0.35f) : activeTheme.accentLight;
    }

    public static int accentSoft(float alpha) {
        return ColorUtils.withAlphaF(accent(), alpha);
    }

    public static int bgDeep() {
        return activeTheme.bgDeep;
    }

    public static int bgDeepGlass(float factor) {
        return ColorUtils.withAlphaF(activeTheme.bgDeep, glassOpacity * factor);
    }

    public static int surface() {
        return activeTheme.surface;
    }

    public static int surfaceGlass() {
        return ColorUtils.withAlphaF(activeTheme.surface, glassOpacity);
    }

    public static int surfaceGlass(float factor) {
        return ColorUtils.withAlphaF(activeTheme.surface, glassOpacity * factor);
    }

    public static int surfaceElevated() {
        return activeTheme.surfaceElevated;
    }

    public static int surfaceElevatedGlass() {
        return ColorUtils.withAlphaF(activeTheme.surfaceElevated, Math.min(0.98f, glassOpacity + 0.08f));
    }

    public static int border() {
        return activeTheme.border;
    }

    public static int borderGlass(float alpha) {
        return ColorUtils.withAlphaF(activeTheme.borderBright, alpha);
    }

    public static int borderBright() {
        return activeTheme.borderBright;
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

    public static float glassOpacity() {
        return glassOpacity;
    }

    public static float glowIntensity() {
        return glowIntensity;
    }

    public static int cornerRadius() {
        return Math.round(cornerRadius);
    }

    public static float animationSpeed() {
        return animationSpeed;
    }

    public static boolean dropShadows() {
        return dropShadows;
    }

    public static boolean shimmerEnabled() {
        return shimmerEnabled;
    }
}
