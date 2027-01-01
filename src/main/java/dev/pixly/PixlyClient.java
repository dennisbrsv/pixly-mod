package dev.pixly;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixly.command.PixlyCommands;
import dev.pixly.core.config.ConfigChangedEvent;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.config.PixlySettings;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.ModuleManager;
import dev.pixly.dev.ScreenshotShowcaseController;
import dev.pixly.feature.chat.ChatQolModule;
import dev.pixly.feature.crimson.CrimsonModule;
import dev.pixly.feature.dungeons.DungeonsModule;
import dev.pixly.feature.economy.EconomyModule;
import dev.pixly.feature.fishing.FishingModule;
import dev.pixly.feature.foraging.ForagingModule;
import dev.pixly.feature.garden.GardenModule;
import dev.pixly.feature.hypixel.HypixelStateModule;
import dev.pixly.feature.inventory.ItemOverlaysModule;
import dev.pixly.feature.mining.MiningModule;
import dev.pixly.feature.rift.RiftModule;
import dev.pixly.feature.shortcuts.ShortcutsModule;
import dev.pixly.feature.slayers.SlayersModule;
import dev.pixly.feature.sync.CloudSyncService;
import dev.pixly.feature.tooltip.TooltipQolModule;
import dev.pixly.feature.tracker.AllIslandsOverlays;
import dev.pixly.feature.updater.ModrinthUpdaterService;
import dev.pixly.feature.waypoints.WaypointsModule;
import dev.pixly.parser.ParserHub;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.hud.HudConfig;
import dev.pixly.ui.hud.HudEditorScreen;
import dev.pixly.ui.hud.HudManager;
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
 * Main Fabric client entrypoint.
 * Keeps parsing, events, HUD manager, and Modrinth updater wired for future features.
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
    private static ModrinthUpdaterService updaterService;
    private static CloudSyncService cloudSyncService;
    private static EconomyModule economyModule;

    private static KeyMapping openConfigKey;
    private static KeyMapping openHudEditorKey;

    @Override
    public void onInitializeClient() {
        Path configDir = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);
        configManager = new ConfigManager(configDir.resolve("config.json"), EVENT_BUS);
        settings = new PixlySettings(configManager);

        // Register flagship per-island & universal SkyBlock feature modules
        economyModule = new EconomyModule();
        DungeonsModule dungeons = new DungeonsModule();
        MiningModule mining = new MiningModule();
        GardenModule garden = new GardenModule(economyModule.prices());
        SlayersModule slayers = new SlayersModule();
        CrimsonModule crimson = new CrimsonModule();
        FishingModule fishing = new FishingModule();
        RiftModule rift = new RiftModule();
        ForagingModule foraging = new ForagingModule();

        MODULE_MANAGER.register(new HypixelStateModule());
        MODULE_MANAGER.register(dungeons);
        MODULE_MANAGER.register(mining);
        MODULE_MANAGER.register(garden);
        MODULE_MANAGER.register(economyModule);
        MODULE_MANAGER.register(slayers);
        MODULE_MANAGER.register(crimson);
        MODULE_MANAGER.register(fishing);
        MODULE_MANAGER.register(rift);
        MODULE_MANAGER.register(foraging);
        MODULE_MANAGER.register(new ChatQolModule());
        MODULE_MANAGER.register(new ItemOverlaysModule());
        MODULE_MANAGER.register(new TooltipQolModule());
        MODULE_MANAGER.register(new ShortcutsModule());
        MODULE_MANAGER.register(new WaypointsModule());
        MODULE_MANAGER.registerAllSettings(configManager);

        configManager.load();
        syncRuntimeSettings();

        hudManager = new HudManager(new HudConfig(configDir.resolve("hud.json")));
        hudManager.register(dungeons.createScoreOverlay());
        hudManager.register(mining.createMiningOverlay());
        hudManager.register(garden.createGardenOverlay());
        hudManager.register(slayers.createSlayerOverlay());
        hudManager.register(crimson.createKuudraOverlay());
        hudManager.register(fishing.createFishingOverlay());
        hudManager.register(foraging.createForagingOverlay());
        hudManager.register(new AllIslandsOverlays.CompactVitalsOverlay());
        hudManager.register(new AllIslandsOverlays.PurseTrackerOverlay());
        hudManager.register(AllIslandsOverlays.createPerformanceStripOverlay());
        hudManager.load();

        updaterService = new ModrinthUpdaterService(configDir);
        cloudSyncService = new CloudSyncService(configDir);
        MODULE_MANAGER.initAll(EVENT_BUS);

        EVENT_BUS.subscribe(ConfigChangedEvent.class, e -> syncRuntimeSettings());

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        openConfigKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pixly.open_config", InputConstants.KEY_RSHIFT, category));
        openHudEditorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pixly.open_hud", InputConstants.KEY_RCONTROL, category));

        PixlyCommands.register();

        // Optional startup auto-update check (OFF by default)
        if (settings.autoUpdateEnabled.get() && !ScreenshotShowcaseController.isEnabled()) {
            updaterService.scanAsync(
                    settings.updateChannel.get(),
                    settings.fallbackNameMapping.get(),
                    true,
                    settings.backupOldJars.get()
            );
        }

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

        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) ->
                PARSER_HUB.onChatMessage(message, false, false));
        ClientReceiveMessageEvents.GAME.register((message, overlay) ->
                PARSER_HUB.onChatMessage(message, true, overlay));

        Identifier hudLayerId = Identifier.fromNamespaceAndPath(MOD_ID, "overlays");
        //? if mc26_4 {
        HudElementRegistry.addLast(hudLayerId, graphics -> hudManager.renderHud(graphics));
        //?} else {
        /*HudElementRegistry.addLast(hudLayerId, (graphics, deltaTracker) -> hudManager.renderHud(graphics));
        *///?}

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
    }

    public static void syncRuntimeSettings() {
        if (settings == null) {
            return;
        }
        ThemeManager.configure(settings.theme.get());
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
        if (economyModule != null) {
            economyModule.prices().stop();
        }
        if (configManager != null && configManager.isDirty()) {
            configManager.save();
        }
        if (hudManager != null) {
            hudManager.save();
        }
        if (cloudSyncService != null) {
            cloudSyncService.spawnShutdownApplierIfNeeded();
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

    public static ModrinthUpdaterService updater() {
        return updaterService;
    }

    public static CloudSyncService cloudSync() {
        return cloudSyncService;
    }
}
