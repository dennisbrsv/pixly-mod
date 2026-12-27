package dev.pixly.ui.hud;

/**
 * Visual card presentation mode selectable per HUD overlay or globally.
 */
public enum HudStyle {
    GLASS("Glass"),
    BORDERED("Bordered"),
    MINIMAL("Minimal"),
    COMPACT("Compact");

    private final String label;

    HudStyle(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public HudStyle next() {
        HudStyle[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
