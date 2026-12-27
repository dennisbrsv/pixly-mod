package dev.pixly.ui.theme;

/**
 * Simple, flat Dark and Light UI palettes. No gradients or neon glows.
 */
public enum PixlyTheme {
    DARK(
            "Dark",
            0xFF101216,
            0xFF171A20,
            0xFF1E222A,
            0xFF2B303B,
            0xFF3A4150,
            0xFF3B82F6,
            0xFF60A5FA,
            0xFFF1F5F9,
            0xFF94A3B8,
            0xFF64748B,
            0xFF22C55E,
            0xFFF59E0B,
            0xFFEF4444
    ),
    LIGHT(
            "Light",
            0xFFF2F4F7,
            0xFFFFFFFF,
            0xFFEAEDF2,
            0xFFD6DBE4,
            0xFFBCC4D1,
            0xFF2563EB,
            0xFF1D4ED8,
            0xFF111827,
            0xFF4B5563,
            0xFF6B7280,
            0xFF16A34A,
            0xFFD97706,
            0xFFDC2626
    );

    public final String displayName;
    public final int bgDeep;
    public final int surface;
    public final int surfaceElevated;
    public final int border;
    public final int borderBright;
    public final int accent;
    public final int accentLight;
    public final int textPrimary;
    public final int textMuted;
    public final int textDim;
    public final int positive;
    public final int warning;
    public final int negative;

    PixlyTheme(
            String displayName,
            int bgDeep,
            int surface,
            int surfaceElevated,
            int border,
            int borderBright,
            int accent,
            int accentLight,
            int textPrimary,
            int textMuted,
            int textDim,
            int positive,
            int warning,
            int negative
    ) {
        this.displayName = displayName;
        this.bgDeep = bgDeep;
        this.surface = surface;
        this.surfaceElevated = surfaceElevated;
        this.border = border;
        this.borderBright = borderBright;
        this.accent = accent;
        this.accentLight = accentLight;
        this.textPrimary = textPrimary;
        this.textMuted = textMuted;
        this.textDim = textDim;
        this.positive = positive;
        this.warning = warning;
        this.negative = negative;
    }

    public boolean isLight() {
        return this == LIGHT;
    }
}
