package dev.pixly.ui.theme;

/**
 * Curated color & surface themes for Pixly's Config GUI and HUD overlays.
 * AZURE matches Pixly's signature midnight-navy & sky-azure brand palette.
 */
public enum PixlyTheme {
    AZURE(
            "Pixly Azure",
            "Midnight navy & radiant sky blue",
            0xFF0A111F,
            0xFF10192B,
            0xFF15223B,
            0xFF1C2E4F,
            0xFF28416C,
            0xFF3B9EFF,
            0xFF7CC4FF,
            0xFFEAF2FF,
            0xFF8FA9CA,
            0xFF5D7697,
            0xFF4ADE80,
            0xFFFBBF24,
            0xFFF87171
    ),
    AMETHYST(
            "Amethyst Void",
            "Deep obsidian & electric violet",
            0xFF0C0918,
            0xFF141026,
            0xFF1C1635,
            0xFF29204A,
            0xFF3E306E,
            0xFFA78BFA,
            0xFFD8B4FE,
            0xFFF2EDFF,
            0xFFA99CC8,
            0xFF746696,
            0xFF4ADE80,
            0xFFFBBF24,
            0xFFFB7185
    ),
    EMERALD(
            "Jade Forest",
            "Dark slate & crisp emerald mint",
            0xFF071311,
            0xFF0D1F1B,
            0xFF122B26,
            0xFF1A3D36,
            0xFF27594F,
            0xFF34D399,
            0xFF86EFAC,
            0xFFE8FAF3,
            0xFF8AB5A8,
            0xFF588276,
            0xFF4ADE80,
            0xFFFBBF24,
            0xFFF87171
    ),
    SOLAR(
            "Solar Obsidian",
            "Charcoal ink & warm gilded gold",
            0xFF120E08,
            0xFF1C160D,
            0xFF261E12,
            0xFF382C1B,
            0xFF544127,
            0xFFFBBF24,
            0xFFFDE68A,
            0xFFFFF7E6,
            0xFFC4B08E,
            0xFF8A775A,
            0xFF4ADE80,
            0xFFFB923C,
            0xFFF87171
    ),
    CRIMSON(
            "Crimson Slate",
            "Smoked velvet & luminous rose",
            0xFF14090D,
            0xFF1F0E14,
            0xFF2B141C,
            0xFF3F1D29,
            0xFF5D2A3C,
            0xFFFB7185,
            0xFFFDA4AF,
            0xFFFFEEF1,
            0xFFC69AA3,
            0xFF8F6670,
            0xFF4ADE80,
            0xFFFBBF24,
            0xFFFF6B6B
    );

    public final String displayName;
    public final String description;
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
            String description,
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
        this.description = description;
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
}
