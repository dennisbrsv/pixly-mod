package dev.pixly.ui.hud;

/**
 * Mutable persisted placement & visual overrides for a single HUD overlay element.
 */
public final class HudPlacement {
    public HudAnchor anchor;
    public float offsetX;
    public float offsetY;
    public float scale;
    public float opacity;
    public HudStyle style;
    public boolean enabled;

    public HudPlacement(
            HudAnchor anchor,
            float offsetX,
            float offsetY,
            float scale,
            float opacity,
            HudStyle style,
            boolean enabled
    ) {
        this.anchor = anchor;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.scale = scale;
        this.opacity = opacity;
        this.style = style;
        this.enabled = enabled;
    }

    public HudPlacement copy() {
        return new HudPlacement(anchor, offsetX, offsetY, scale, opacity, style, enabled);
    }

    public void copyFrom(HudPlacement other) {
        this.anchor = other.anchor;
        this.offsetX = other.offsetX;
        this.offsetY = other.offsetY;
        this.scale = other.scale;
        this.opacity = other.opacity;
        this.style = other.style;
        this.enabled = other.enabled;
    }
}
