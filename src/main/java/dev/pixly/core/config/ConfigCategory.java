package dev.pixly.core.config;

/**
 * Top-level tabs shown in the config menu.
 */
public enum ConfigCategory {
    MODS("Mods"),
    FEATURES("Features"),
    GENERAL("General"),
    HUD("HUD");

    private final String title;

    ConfigCategory(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
