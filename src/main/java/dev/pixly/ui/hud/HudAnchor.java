package dev.pixly.ui.hud;

/**
 * Screen-edge anchor corner used to preserve HUD positions across window resizes.
 */
public enum HudAnchor {
    TOP_LEFT("TL"),
    TOP_CENTER("TC"),
    TOP_RIGHT("TR"),
    BOTTOM_LEFT("BL"),
    BOTTOM_CENTER("BC"),
    BOTTOM_RIGHT("BR");

    private final String badge;

    HudAnchor(String badge) {
        this.badge = badge;
    }

    public String badge() {
        return badge;
    }

    public int resolveX(int screenW, int elemW, float offsetX) {
        return switch (this) {
            case TOP_LEFT, BOTTOM_LEFT -> Math.round(offsetX);
            case TOP_CENTER, BOTTOM_CENTER -> Math.round((screenW - elemW) * 0.5f + offsetX);
            case TOP_RIGHT, BOTTOM_RIGHT -> Math.round(screenW - elemW - offsetX);
        };
    }

    public int resolveY(int screenH, int elemH, float offsetY) {
        return switch (this) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> Math.round(offsetY);
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> Math.round(screenH - elemH - offsetY);
        };
    }

    public float toOffsetX(int screenW, int elemW, float absX) {
        return switch (this) {
            case TOP_LEFT, BOTTOM_LEFT -> absX;
            case TOP_CENTER, BOTTOM_CENTER -> absX - (screenW - elemW) * 0.5f;
            case TOP_RIGHT, BOTTOM_RIGHT -> screenW - elemW - absX;
        };
    }

    public float toOffsetY(int screenH, int elemH, float absY) {
        return switch (this) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> absY;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> screenH - elemH - absY;
        };
    }

    public HudAnchor next() {
        HudAnchor[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
