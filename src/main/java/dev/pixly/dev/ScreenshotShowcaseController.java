package dev.pixly.dev;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.feature.updater.ManagedModEntry;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.hud.HudEditorScreen;
import dev.pixly.ui.theme.PixlyTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Automated UI screenshot driver enabled only via {@code -Dpixly.screenshotMode=true}.
 */
public final class ScreenshotShowcaseController {
    private static final boolean ENABLED = Boolean.getBoolean("pixly.screenshotMode");
    private static final Path OUT_DIR = Path.of(System.getProperty("pixly.screenshotDir", "screenshots"));

    private static int phase = 0;
    private static int waitFrames = 0;
    private static boolean captureInFlight = false;

    private ScreenshotShowcaseController() {
    }

    public static boolean isEnabled() {
        return ENABLED;
    }

    public static void onFrame(Minecraft mc, GuiGraphicsExtractor g) {
        if (!ENABLED || captureInFlight || mc == null || mc.getWindow() == null || mc.gui.overlay() != null) {
            return;
        }
        waitFrames++;
        if (waitFrames < 14) {
            return;
        }
        switch (phase) {
            case 0 -> {
                PixlyClient.settings().theme.set(PixlyTheme.DARK);
                PixlyClient.syncRuntimeSettings();
                PixlyClient.updater().setPreviewEntries(sampleEntries(), "6 files, 5 mapped, 2 updates");
                mc.execute(() -> mc.gui.setScreen(new PixlyConfigScreen(new BackdropScreen(), ConfigCategory.MODS)));
                phase++;
                waitFrames = 0;
            }
            case 1 -> captureAndAdvance(mc, "ui_mods_dark.png", () -> {
                PixlyClient.settings().theme.set(PixlyTheme.LIGHT);
                PixlyClient.syncRuntimeSettings();
            });
            case 2 -> captureAndAdvance(mc, "ui_mods_light.png", () -> {
                PixlyClient.settings().theme.set(PixlyTheme.DARK);
                PixlyClient.syncRuntimeSettings();
                if (mc.gui.screen() instanceof PixlyConfigScreen s) {
                    s.setActiveCategory(ConfigCategory.GENERAL);
                }
            });
            case 3 -> captureAndAdvance(mc, "ui_general_dark.png", () -> {
                PixlyClient.settings().theme.set(PixlyTheme.LIGHT);
                PixlyClient.syncRuntimeSettings();
            });
            case 4 -> captureAndAdvance(mc, "ui_general_light.png", () -> {
                PixlyClient.settings().theme.set(PixlyTheme.DARK);
                PixlyClient.syncRuntimeSettings();
                if (mc.gui.screen() instanceof PixlyConfigScreen s) {
                    s.setActiveCategory(ConfigCategory.HUD);
                }
            });
            case 5 -> captureAndAdvance(mc, "ui_hud_tab.png", () ->
                    mc.gui.setScreen(new HudEditorScreen(new BackdropScreen())));
            case 6 -> captureAndAdvance(mc, "ui_hud_editor.png", () -> {
                PixlyClient.LOGGER.info("Screenshots saved to {}", OUT_DIR.toAbsolutePath());
                mc.stop();
            });
            default -> {
            }
        }
    }

    private static List<ManagedModEntry> sampleEntries() {
        ManagedModEntry a = new ManagedModEntry("sodium-fabric-0.7.1+mc26.4.jar", Path.of("sodium.jar"), "", "sodium", "Sodium", "0.7.1");
        a.source = ManagedModEntry.MappingSource.MODRINTH_HASH;
        a.status = ManagedModEntry.Status.UPDATE_AVAILABLE;
        a.latestVersion = "0.7.3";
        a.downloadUrl = "https://example.invalid/sodium.jar";
        a.selected = true;

        ManagedModEntry b = new ManagedModEntry("fabric-api-0.169.4+26.4.jar", Path.of("fabric-api.jar"), "", "fabric-api", "Fabric API", "0.169.4+26.4");
        b.source = ManagedModEntry.MappingSource.MODRINTH_HASH;
        b.status = ManagedModEntry.Status.UPDATE_AVAILABLE;
        b.latestVersion = "0.170.1+26.4.1";
        b.downloadUrl = "https://example.invalid/fabric-api.jar";
        b.selected = true;

        ManagedModEntry c = new ManagedModEntry("modmenu-22.0.0-rc.3.jar", Path.of("modmenu.jar"), "", "modmenu", "Mod Menu", "22.0.0-rc.3");
        c.source = ManagedModEntry.MappingSource.MODRINTH_HASH;
        c.status = ManagedModEntry.Status.UP_TO_DATE;
        c.latestVersion = "22.0.0-rc.3";
        c.selected = true;

        ManagedModEntry d = new ManagedModEntry("custom-skyblock-tweaks.jar", Path.of("tweaks.jar"), "", "skyblock-tweaks", "SkyBlock Tweaks", "1.4.2");
        d.source = ManagedModEntry.MappingSource.MODRINTH_MAPPED;
        d.status = ManagedModEntry.Status.UP_TO_DATE;
        d.latestVersion = "1.4.2";
        d.selected = false;

        ManagedModEntry e = new ManagedModEntry("lithium-fabric-0.18.0.jar", Path.of("lithium.jar"), "", "lithium", "Lithium", "0.18.0");
        e.source = ManagedModEntry.MappingSource.MODRINTH_HASH;
        e.status = ManagedModEntry.Status.STAGED;
        e.latestVersion = "0.18.1";
        e.selected = true;

        ManagedModEntry f = new ManagedModEntry("local-experimental-mod.jar", Path.of("local.jar"), "", "localexp", "Local Experimental", "0.1.0");
        f.source = ManagedModEntry.MappingSource.UNMATCHED;
        f.status = ManagedModEntry.Status.UNMATCHED;
        f.selected = false;

        return List.of(a, b, e, c, d, f);
    }

    private static void captureAndAdvance(Minecraft mc, String filename, Runnable after) {
        captureInFlight = true;
        try {
            Files.createDirectories(OUT_DIR);
            File target = OUT_DIR.resolve(filename).toFile();
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
                try {
                    image.writeToFile(target);
                } catch (Exception e) {
                    PixlyClient.LOGGER.error("Failed writing {}", filename, e);
                } finally {
                    image.close();
                    mc.execute(() -> {
                        captureInFlight = false;
                        phase++;
                        waitFrames = 0;
                        after.run();
                    });
                }
            });
        } catch (Exception e) {
            captureInFlight = false;
            phase++;
            waitFrames = 0;
        }
    }

    private static final class BackdropScreen extends Screen {
        BackdropScreen() {
            super(Component.literal(""));
        }

        //? if mc26_4 {
        @Override
        public void extractBackground(GuiGraphicsExtractor g) {
            g.fill(0, 0, this.width, this.height, 0xFF1C2029);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(0, 0, this.width, this.height, 0xFF1C2029);
        }
        //?} else {
        /*@Override
        public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
            g.fill(0, 0, this.width, this.height, 0xFF1C2029);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
            g.fill(0, 0, this.width, this.height, 0xFF1C2029);
        }
        *///?}
    }
}
