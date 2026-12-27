package dev.pixly.core.config;

import dev.pixly.ui.theme.PixlyTheme;

/**
 * Strongly-typed global settings registry driving both runtime behavior and the Config GUI.
 */
public final class PixlySettings {
    // --- Appearance ---
    public final EnumSetting<PixlyTheme> theme;
    public final BoolSetting useCustomAccent;
    public final ColorSetting customAccent;
    public final NumberSetting glassOpacity;
    public final NumberSetting cornerRadius;
    public final NumberSetting glowIntensity;
    public final NumberSetting animationSpeed;
    public final BoolSetting dropShadows;
    public final BoolSetting shimmerEffects;
    public final BoolSetting blurBackground;

    // --- Overlays ---
    public final BoolSetting masterHudEnabled;
    public final BoolSetting hideInF3;
    public final BoolSetting hideWithoutSkyBlock;
    public final BoolSetting smoothBarInterpolation;
    public final BoolSetting showDemoDataInEditor;
    public final NumberSetting globalHudScale;

    // --- Parsing ---
    public final BoolSetting parseScoreboard;
    public final BoolSetting parseTabList;
    public final BoolSetting parseEntities;
    public final BoolSetting parseBlocks;
    public final NumberSetting entityScanRadius;
    public final NumberSetting maxTrackedEntities;
    public final NumberSetting scanIntervalTicks;

    // --- Debug ---
    public final BoolSetting debugOverlayEnabled;
    public final BoolSetting copyDumpToClipboard;
    public final BoolSetting logLocationChanges;

    public PixlySettings(ConfigManager config, Runnable openHudEditorAction, Runnable dumpSnapshotAction) {
        // Overview quick actions
        config.register(new ActionSetting(
                "overview.open_editor", ConfigCategory.OVERVIEW, "Quick Actions",
                "Open HUD Editor", "Drag, resize, snap & restyle every overlay live on screen.",
                "Edit HUD", openHudEditorAction, "hud", "move", "drag", "layout"
        ));
        config.register(new ActionSetting(
                "overview.dump_snapshot", ConfigCategory.OVERVIEW, "Quick Actions",
                "Dump Live Parser Snapshot", "Export parsed scoreboard, tablist, entities & target block.",
                "Dump Data", dumpSnapshotAction, "debug", "copy", "parse", "json"
        ));

        // Overlays
        masterHudEnabled = config.register(new BoolSetting(
                "hud.enabled", ConfigCategory.OVERLAYS, "Master Controls",
                "Enable HUD Overlays", "Master switch for all Pixly in-game overlays.",
                true, "hud", "overlay", "toggle", "all"
        ));
        hideInF3 = config.register(new BoolSetting(
                "hud.hide_in_f3", ConfigCategory.OVERLAYS, "Master Controls",
                "Hide While F3 Open", "Automatically conceal overlays when the debug screen is visible.",
                true, "f3", "debug", "hide"
        ));
        hideWithoutSkyBlock = config.register(new BoolSetting(
                "hud.only_skyblock", ConfigCategory.OVERLAYS, "Master Controls",
                "SkyBlock Only Mode", "Only display SkyBlock overlays while connected to Hypixel SkyBlock.",
                false, "hypixel", "skyblock", "visibility"
        ));
        smoothBarInterpolation = config.register(new BoolSetting(
                "hud.smooth_bars", ConfigCategory.OVERLAYS, "Motion & Feel",
                "Smooth Bar Transitions", "Spring-interpolate HP, Mana, and mob health bars.",
                true, "animation", "smooth", "vitals", "hp", "mana"
        ));
        showDemoDataInEditor = config.register(new BoolSetting(
                "hud.editor_demo", ConfigCategory.OVERLAYS, "Motion & Feel",
                "Sample Data in HUD Editor", "Display realistic SkyBlock sample data while positioning overlays.",
                true, "preview", "demo", "mock", "editor"
        ));
        globalHudScale = config.register(new NumberSetting(
                "hud.global_scale", ConfigCategory.OVERLAYS, "Motion & Feel",
                "Global HUD Scale", "Master scale multiplier applied on top of per-overlay scales.",
                1.0, 0.6, 1.6, 0.05, "x", 2, "scale", "size", "hud"
        ));

        // Parsing
        parseScoreboard = config.register(new BoolSetting(
                "parse.scoreboard", ConfigCategory.PARSING, "Data Sources",
                "Scoreboard Parser", "Parse sidebar lines, purse, bits, motes, area, server ID & slayers.",
                true, "scoreboard", "sidebar", "purse", "bits"
        ));
        parseTabList = config.register(new BoolSetting(
                "parse.tablist", ConfigCategory.PARSING, "Data Sources",
                "Tablist & Widgets Parser", "Extract tab header/footer, profile name & SkyBlock widgets.",
                true, "tab", "tablist", "widgets", "commissions"
        ));
        parseEntities = config.register(new BoolSetting(
                "parse.entities", ConfigCategory.PARSING, "Data Sources",
                "Entity & Hologram Parser", "Scan nearby mobs, NPCs, players & link floating hologram armor stands.",
                true, "entity", "mob", "npc", "hologram", "radar"
        ));
        parseBlocks = config.register(new BoolSetting(
                "parse.blocks", ConfigCategory.PARSING, "Data Sources",
                "Block & Target Parser", "Inspect targeted blocks, blockstates, signs, skulls & block updates.",
                true, "block", "target", "sign", "skull", "chunk"
        ));
        entityScanRadius = config.register(new NumberSetting(
                "parse.entity_radius", ConfigCategory.PARSING, "Performance",
                "Entity Scan Radius", "Maximum distance in blocks for nearby entity scanning.",
                28.0, 8.0, 64.0, 2.0, "m", 0, "radius", "range", "distance"
        ));
        maxTrackedEntities = config.register(new NumberSetting(
                "parse.max_entities", ConfigCategory.PARSING, "Performance",
                "Max Tracked Entities", "Upper limit on closest entities snapshotted per scan cycle.",
                64.0, 16.0, 160.0, 8.0, "", 0, "limit", "cap", "fps"
        ));
        scanIntervalTicks = config.register(new NumberSetting(
                "parse.scan_interval", ConfigCategory.PARSING, "Performance",
                "Scan Interval", "Ticks between heavy scoreboard, tablist & entity scans (20 = 1s).",
                5.0, 1.0, 20.0, 1.0, "t", 0, "interval", "ticks", "throttle", "fps"
        ));

        // Appearance
        theme = config.register(new EnumSetting<>(
                "ui.theme", ConfigCategory.APPEARANCE, "Color Palette",
                "Visual Theme", "Curated Obsidian glass color system used across GUI & overlays.",
                PixlyTheme.AZURE, t -> t.displayName, "theme", "color", "palette", "style"
        ));
        useCustomAccent = config.register(new BoolSetting(
                "ui.use_custom_accent", ConfigCategory.APPEARANCE, "Color Palette",
                "Custom Accent Override", "Replace the theme accent with your own picked highlight color.",
                false, "accent", "color", "custom"
        ));
        customAccent = config.register(new ColorSetting(
                "ui.custom_accent", ConfigCategory.APPEARANCE, "Color Palette",
                "Accent Color", "Primary glow, active pills, sliders & border highlight tint.",
                0xFF3B9EFF,
                new int[]{0xFF3B9EFF, 0xFF60A5FA, 0xFFA78BFA, 0xFF34D399, 0xFFFBBF24, 0xFFFB7185, 0xFF22D3EE},
                "color", "hex", "accent"
        )).visibleWhen(useCustomAccent::get);

        glassOpacity = config.register(new NumberSetting(
                "ui.glass_opacity", ConfigCategory.APPEARANCE, "Surface & Depth",
                "Glass Opacity", "Controls translucency of glass panels and overlay cards.",
                86.0, 35.0, 100.0, 1.0, "%", 0, "glass", "opacity", "alpha", "blur"
        ));
        cornerRadius = config.register(new NumberSetting(
                "ui.corner_radius", ConfigCategory.APPEARANCE, "Surface & Depth",
                "Corner Radius", "Anti-aliased roundness of cards, buttons, pills & tooltips.",
                8.0, 2.0, 14.0, 1.0, "px", 0, "radius", "round", "corners"
        ));
        glowIntensity = config.register(new NumberSetting(
                "ui.glow_intensity", ConfigCategory.APPEARANCE, "Surface & Depth",
                "Accent Glow Intensity", "Strength of luminous halo around active controls & headers.",
                0.65, 0.0, 1.0, 0.05, "", 2, "glow", "halo", "light"
        ));
        dropShadows = config.register(new BoolSetting(
                "ui.drop_shadows", ConfigCategory.APPEARANCE, "Surface & Depth",
                "Soft Drop Shadows", "Render feathered elevation shadows behind floating panels.",
                true, "shadow", "depth", "elevation"
        ));
        blurBackground = config.register(new BoolSetting(
                "ui.blur_bg", ConfigCategory.APPEARANCE, "Surface & Depth",
                "Blur Behind Screens", "Apply native backdrop blur behind the Config GUI.",
                true, "blur", "backdrop", "glass"
        ));

        animationSpeed = config.register(new NumberSetting(
                "ui.anim_speed", ConfigCategory.APPEARANCE, "Motion",
                "Animation Speed", "Multiplier for spring transitions, fades & hover glides.",
                1.0, 0.4, 2.0, 0.1, "x", 1, "animation", "speed", "motion"
        ));
        shimmerEffects = config.register(new BoolSetting(
                "ui.shimmer", ConfigCategory.APPEARANCE, "Motion",
                "Progress Bar Shimmer", "Subtle light sweep gliding across active vitals & XP bars.",
                true, "shimmer", "shine", "glow", "bar"
        ));

        // Debug
        debugOverlayEnabled = config.register(new BoolSetting(
                "debug.overlay", ConfigCategory.DEBUG, "Diagnostics",
                "Parser Performance Overlay", "Show live scan times (μs), entity counts & cache status in HUD.",
                false, "debug", "perf", "timings", "profiler"
        ));
        copyDumpToClipboard = config.register(new BoolSetting(
                "debug.copy_dump", ConfigCategory.DEBUG, "Diagnostics",
                "Copy /pixly dump Output", "Automatically copy structured parser dumps to clipboard.",
                true, "clipboard", "dump", "export"
        ));
        logLocationChanges = config.register(new BoolSetting(
                "debug.log_location", ConfigCategory.DEBUG, "Diagnostics",
                "Log Area Changes", "Print detected SkyBlock island/area transitions to game log.",
                false, "log", "location", "area", "island"
        ));
    }
}
