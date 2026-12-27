package dev.pixly;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixly.command.PixlyCommands;
import dev.pixly.core.config.ConfigChangedEvent;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.config.PixlySettings;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.CoreSubsystemModule;
import dev.pixly.core.module.ModuleManager;
import dev.pixly.dev.ScreenshotShowcaseController;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.ParserHub;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.hud.HudConfig;
import dev.pixly.ui.hud.HudEditorScreen;
import dev.pixly.ui.hud.HudManager;
import dev.pixly.ui.hud.elements.DebugMonitorElement;
import dev.pixly.ui.hud.elements.EntityRadarElement;
import dev.pixly.ui.hud.elements.SkyBlockVitalsElement;
import dev.pixly.ui.hud.elements.StatusIslandElement;
import dev.pixly.ui.hud.elements.TargetInspectorElement;
import dev.pixly.ui.theme.ThemeManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Main Fabric client entrypoint for Pixly.
 * Intentionally minimal — wires EventBus, Config, Parsers, HUD, Commands, and Keybinds.
 */
public final class PixlyClient implements ClientModInitializer {
    public static final String MOD_ID = "pixly";
    public static final Logger LOGGER = LoggerFactory.getLogger("Pixly");

    private static final EventBus EVENT_BUS = new EventBus();
    private static final ModuleManager MODULE_MANAGER = new ModuleManager();
    private static final ParserHub PARSER_HUB = new ParserHub(EVENT_BUS);
    private static ConfigManager configManager;
    private static PixlySettings settings;
    private static HudManager hudManager;

    private static KeyMapping openConfigKey;
    private static KeyMapping openHudEditorKey;

    @Override
    public void onInitializeClient() {
        Path configDir = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);
        configManager = new ConfigManager(configDir.resolve("config.json"), EVENT_BUS);
        settings = new PixlySettings(
                configManager,
                () -> Minecraft.getInstance().execute(() ->
                        Minecraft.getInstance().gui.setScreen(new HudEditorScreen(Minecraft.getInstance().gui.screen()))),
                () -> PixlyCommands.dump("all")
        );
        configManager.load();
        syncRuntimeSettings();

        // Register modular HUD overlay system
        hudManager = new HudManager(new HudConfig(configDir.resolve("hud.json")));
        hudManager.register(new StatusIslandElement());
        hudManager.register(new SkyBlockVitalsElement());
        hudManager.register(new EntityRadarElement());
        hudManager.register(new TargetInspectorElement());
        hudManager.register(new DebugMonitorElement());
        hudManager.load();

        // Register core subsystems for dashboard visibility & lifecycle
        MODULE_MANAGER.register(new CoreSubsystemModule("scoreboard_parser", "Scoreboard Parser",
                "Sidebar lines, purse, bits, motes, area & slayers.", "Parsing", settings.parseScoreboard::get));
        MODULE_MANAGER.register(new CoreSubsystemModule("tablist_parser", "Tablist & Widgets",
                "Header/footer, profile name & SkyBlock widgets.", "Parsing", settings.parseTabList::get));
        MODULE_MANAGER.register(new CoreSubsystemModule("entity_parser", "Entities & Holograms",
                "Mob HP, levels, NPCs & linked armor stands.", "Parsing", settings.parseEntities::get));
        MODULE_MANAGER.register(new CoreSubsystemModule("block_parser", "Blocks & Targets",
                "Target blockstates, signs, skulls & update feed.", "Parsing", settings.parseBlocks::get));
        MODULE_MANAGER.register(new CoreSubsystemModule("hud_engine", "Glass HUD Engine",
                "Snapping overlays, themes & dynamic scaling.", "UI", settings.masterHudEnabled::get));
        MODULE_MANAGER.initAll(EVENT_BUS);

        EVENT_BUS.subscribe(ConfigChangedEvent.class, e -> syncRuntimeSettings());
        EVENT_BUS.subscribe(ParserEvents.SkyBlockLocationChangeEvent.class, e -> {
            if (settings.logLocationChanges.get()) {
                LOGGER.info("[Pixly] Area changed: '{}' -> '{}' ({})", e.previousArea(), e.newArea(), e.island());
            }
        });

        // Keybindings (Right Shift opens Config GUI, Right Control opens HUD Editor)
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        openConfigKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pixly.open_config", InputConstants.KEY_RSHIFT, category));
        openHudEditorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pixly.open_hud", InputConstants.KEY_RCONTROL, category));

        // Client commands
        PixlyCommands.register();

        // Lifecycle hooks
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            PARSER_HUB.onTick(client);
            MODULE_MANAGER.tickAll();
            while (openConfigKey.consumeClick()) {
                if (client.gui.screen() == null) {
                    client.gui.setScreen(new PixlyConfigScreen(null));
                }
            }
            while (openHudEditorKey.consumeClick()) {
                if (client.gui.screen() == null) {
                    client.gui.setScreen(new HudEditorScreen(null));
                }
            }
        });

        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, world) -> {
            PARSER_HUB.onWorldReset();
            MODULE_MANAGER.resetWorldAll();
        });

        // Chat & ActionBar capture
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) ->
                PARSER_HUB.onChatMessage(message, false, false));
        ClientReceiveMessageEvents.GAME.register((message, overlay) ->
                PARSER_HUB.onChatMessage(message, true, overlay));

        // Register HUD rendering layer
        Identifier hudLayerId = Identifier.fromNamespaceAndPath(MOD_ID, "overlays");
        //? if mc26_4 {
        HudElementRegistry.addLast(hudLayerId, graphics -> hudManager.renderHud(graphics));
        //?} else {
        /*HudElementRegistry.addLast(hudLayerId, (graphics, deltaTracker) -> hudManager.renderHud(graphics));
        *///?}

        // Optional automated screenshot verification driver (only when -Dpixly.screenshotMode=true)
        if (ScreenshotShowcaseController.isEnabled()) {
            //? if mc26_4 {
            ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) ->
                    ScreenEvents.afterExtract(screen).register((scr, graphics) ->
                            ScreenshotShowcaseController.onFrame(client, graphics)));
            //?} else {
            /*ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) ->
                    ScreenEvents.afterExtract(screen).register((scr, graphics, mouseX, mouseY, tickDelta) ->
                            ScreenshotShowcaseController.onFrame(client, graphics)));
            *///?}
        }

        LOGGER.info("Pixly initialized (modules={}, hudElements={}).",
                MODULE_MANAGER.all().size(), hudManager.all().size());
    }

    public static void syncRuntimeSettings() {
        if (settings == null) {
            return;
        }
        ThemeManager.configure(
                settings.theme.get(),
                settings.useCustomAccent.get(),
                settings.customAccent.get(),
                settings.glassOpacity.floatValue() / 100f,
                settings.glowIntensity.floatValue(),
                settings.cornerRadius.floatValue(),
                settings.animationSpeed.floatValue(),
                settings.dropShadows.get(),
                settings.shimmerEffects.get()
        );
        PARSER_HUB.configure(
                settings.parseScoreboard.get(),
                settings.parseTabList.get(),
                settings.parseEntities.get(),
                settings.parseBlocks.get(),
                settings.entityScanRadius.get(),
                settings.maxTrackedEntities.intValue(),
                settings.scanIntervalTicks.intValue()
        );
    }

    public static void onShutdown() {
        if (configManager != null && configManager.isDirty()) {
            configManager.save();
        }
        if (hudManager != null) {
            hudManager.save();
        }
    }

    public static EventBus eventBus() {
        return EVENT_BUS;
    }

    public static ModuleManager modules() {
        return MODULE_MANAGER;
    }

    public static ParserHub parsers() {
        return PARSER_HUB;
    }

    public static ConfigManager config() {
        return configManager;
    }

    public static PixlySettings settings() {
        return settings;
    }

    public static HudManager hud() {
        return hudManager;
    }
}
