package dev.pixly.core.config;

import dev.pixly.ui.theme.PixlyTheme;

/**
 * Minimal, clean global configuration registry.
 * Auto-updating is OFF by default.
 */
public final class PixlySettings {
    public enum UpdateChannel {
        RELEASE("Release"),
        BETA("Beta"),
        ALPHA("Alpha");

        private final String label;

        UpdateChannel(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    // General
    public final EnumSetting<PixlyTheme> theme;
    public final BoolSetting masterHudEnabled;
    public final BoolSetting hideInF3;
    public final NumberSetting globalHudScale;

    // Modrinth Auto-Updater (OFF by default)
    public final BoolSetting autoUpdateEnabled;
    public final EnumSetting<UpdateChannel> updateChannel;
    public final BoolSetting fallbackNameMapping;
    public final BoolSetting backupOldJars;

    // Internal Parser Settings (used by future features)
    public final BoolSetting parseScoreboard;
    public final BoolSetting parseTabList;
    public final BoolSetting parseEntities;
    public final BoolSetting parseBlocks;
    public final NumberSetting entityScanRadius;
    public final NumberSetting maxTrackedEntities;
    public final NumberSetting scanIntervalTicks;

    public PixlySettings(ConfigManager config) {
        theme = config.register(new EnumSetting<>(
                "ui.theme", ConfigCategory.GENERAL, "Appearance",
                "Theme", "Switch between Dark and Light backgrounds.",
                PixlyTheme.DARK, t -> t.displayName, "theme", "dark", "light"
        ));
        masterHudEnabled = config.register(new BoolSetting(
                "hud.enabled", ConfigCategory.HUD, "Display",
                "Enable overlays", "Show overlays registered by features.",
                true, "hud", "overlay"
        ));
        hideInF3 = config.register(new BoolSetting(
                "hud.hide_in_f3", ConfigCategory.HUD, "Display",
                "Hide in F3", "Hide overlays while the debug screen is open.",
                true, "f3", "debug"
        ));
        globalHudScale = config.register(new NumberSetting(
                "hud.global_scale", ConfigCategory.HUD, "Display",
                "Global scale", "Scale multiplier for all overlays.",
                1.0, 0.6, 1.6, 0.05, "x", 2, "scale", "size"
        ));

        autoUpdateEnabled = config.register(new BoolSetting(
                "updater.auto_update", ConfigCategory.GENERAL, "Mod Updates",
                "Auto-update on startup", "Check and stage selected Modrinth updates when Minecraft launches.",
                false, "modrinth", "update", "auto", "startup"
        ));
        updateChannel = config.register(new EnumSetting<>(
                "updater.channel", ConfigCategory.GENERAL, "Mod Updates",
                "Release channel", "Which version types to allow when checking Modrinth.",
                UpdateChannel.RELEASE, UpdateChannel::label, "channel", "release", "beta", "alpha"
        ));
        fallbackNameMapping = config.register(new BoolSetting(
                "updater.fallback_mapping", ConfigCategory.GENERAL, "Mod Updates",
                "Map unmatched jars", "Try matching unknown jar files on Modrinth by fabric.mod.json metadata.",
                true, "map", "search", "modrinth", "hash"
        ));
        backupOldJars = config.register(new BoolSetting(
                "updater.backup", ConfigCategory.GENERAL, "Mod Updates",
                "Keep old jar backups", "Move replaced jars into mods/.update-backup/ instead of deleting them.",
                true, "backup", "safety"
        ));

        parseScoreboard = config.register(new BoolSetting(
                "parse.scoreboard", ConfigCategory.GENERAL, "Data",
                "Scoreboard reader", "Internal scoreboard data reader for future features.",
                true, "scoreboard"
        ));
        parseTabList = config.register(new BoolSetting(
                "parse.tablist", ConfigCategory.GENERAL, "Data",
                "Tablist reader", "Internal tablist and widget reader for future features.",
                true, "tab"
        ));
        parseEntities = config.register(new BoolSetting(
                "parse.entities", ConfigCategory.GENERAL, "Data",
                "Entity reader", "Internal nearby entity and hologram reader for future features.",
                true, "entity"
        ));
        parseBlocks = config.register(new BoolSetting(
                "parse.blocks", ConfigCategory.GENERAL, "Data",
                "Block reader", "Internal block and target reader for future features.",
                true, "block"
        ));
        entityScanRadius = config.register(new NumberSetting(
                "parse.entity_radius", ConfigCategory.GENERAL, "Data",
                "Entity radius", "Scan range in blocks.",
                28.0, 8.0, 64.0, 2.0, "m", 0, "radius"
        ));
        maxTrackedEntities = config.register(new NumberSetting(
                "parse.max_entities", ConfigCategory.GENERAL, "Data",
                "Max entities", "Maximum entities scanned per cycle.",
                64.0, 16.0, 160.0, 8.0, "", 0, "limit"
        ));
        scanIntervalTicks = config.register(new NumberSetting(
                "parse.scan_interval", ConfigCategory.GENERAL, "Data",
                "Scan interval", "Ticks between background scans.",
                5.0, 1.0, 20.0, 1.0, "t", 0, "interval"
        ));
    }
}
