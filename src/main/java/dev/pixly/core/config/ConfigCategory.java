package dev.pixly.core.config;

/**
 * Top-level sidebar categories shown in the Pixly Config GUI.
 */
public enum ConfigCategory {
    OVERVIEW("Overview", "Status, quick presets & module health", "◈"),
    OVERLAYS("Overlays", "HUD cards, vitals, radar & world inspector", "◫"),
    PARSING("Parsing", "Entities, scoreboard, tablist, blocks & chat", "◎"),
    APPEARANCE("Appearance", "Themes, glass opacity, radius & motion", "✦"),
    DEBUG("Debug", "Profiling, parser monitors & data dumps", "⌘");

    private final String title;
    private final String subtitle;
    private final String icon;

    ConfigCategory(String title, String subtitle, String icon) {
        this.title = title;
        this.subtitle = subtitle;
        this.icon = icon;
    }

    public String title() {
        return title;
    }

    public String subtitle() {
        return subtitle;
    }

    public String icon() {
        return icon;
    }
}
