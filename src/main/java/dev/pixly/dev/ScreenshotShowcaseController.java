package dev.pixly.dev;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.ConfigCategory;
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

/**
 * Opt-in automated visual verification driver.
 * Activated ONLY when JVM property {@code -Dpixly.screenshotMode=true} is passed.
 * Captures real rendered frames of the Config GUI, Theme variants, HUD Editor, and HUD Overlays,
 * then exits cleanly so visuals can be inspected directly from a live Minecraft client.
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
        if (!ENABLED || captureInFlight || mc == null || mc.getWindow() == null) {
            return;
        }
        if (mc.gui.overlay() != null) {
            return; // Wait until loading splash screen finishes
        }
        waitFrames++;
        if (waitFrames < 18) {
            return; // Allow animations & textures to settle cleanly
        }
        switch (phase) {
            case 0 -> {
                PixlyClient.parsers().setMockPreviewActive(true);
                PixlyClient.settings().theme.set(PixlyTheme.AZURE);
                PixlyClient.settings().useCustomAccent.set(false);
                PixlyClient.settings().debugOverlayEnabled.set(true);
                PixlyClient.syncRuntimeSettings();
                mc.execute(() -> mc.gui.setScreen(new PixlyConfigScreen(new ShowcaseSceneScreen(), ConfigCategory.OVERVIEW)));
                advance();
            }
            case 1 -> captureAndAdvance(mc, "config_overview.png", () -> {
                if (mc.gui.screen() instanceof PixlyConfigScreen s) {
                    s.setActiveCategory(ConfigCategory.APPEARANCE);
                }
            });
            case 2 -> captureAndAdvance(mc, "config_appearance_azure.png", () -> {
                PixlyClient.settings().theme.set(PixlyTheme.AMETHYST);
                PixlyClient.syncRuntimeSettings();
            });
            case 3 -> captureAndAdvance(mc, "config_appearance_amethyst.png", () -> {
                PixlyClient.settings().theme.set(PixlyTheme.AZURE);
                PixlyClient.syncRuntimeSettings();
                if (mc.gui.screen() instanceof PixlyConfigScreen s) {
                    s.setActiveCategory(ConfigCategory.PARSING);
                }
            });
            case 4 -> captureAndAdvance(mc, "config_parsing.png", () ->
                    mc.gui.setScreen(new HudEditorScreen(new ShowcaseSceneScreen())));
            case 5 -> captureAndAdvance(mc, "hud_editor.png", () ->
                    mc.gui.setScreen(new ShowcaseHudScreen()));
            case 6 -> captureAndAdvance(mc, "hud_ingame.png", () -> {
                PixlyClient.LOGGER.info("Screenshot showcase complete! Saved to {}", OUT_DIR.toAbsolutePath());
                mc.stop();
            });
            default -> {
            }
        }
    }

    private static void advance() {
        phase++;
        waitFrames = 0;
    }

    private static void captureAndAdvance(Minecraft mc, String filename, Runnable afterCapture) {
        captureInFlight = true;
        try {
            Files.createDirectories(OUT_DIR);
            File target = OUT_DIR.resolve(filename).toFile();
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
                try {
                    image.writeToFile(target);
                    PixlyClient.LOGGER.info("Saved showcase screenshot: {}", target.getAbsolutePath());
                } catch (Exception e) {
                    PixlyClient.LOGGER.error("Failed writing screenshot {}", filename, e);
                } finally {
                    image.close();
                    mc.execute(() -> {
                        captureInFlight = false;
                        phase++;
                        waitFrames = 0;
                        afterCapture.run();
                    });
                }
            });
        } catch (Exception e) {
            PixlyClient.LOGGER.error("Failed taking screenshot {}", filename, e);
            captureInFlight = false;
            phase++;
            waitFrames = 0;
        }
    }

    /**
     * Rich atmospheric backdrop simulating an in-game SkyBlock cavern scene behind GUIs.
     */
    public static class ShowcaseSceneScreen extends Screen {
        public ShowcaseSceneScreen() {
            super(Component.literal("Pixly Showcase"));
        }

        //? if mc26_4 {
        @Override
        public void extractBackground(GuiGraphicsExtractor g) {
            renderScene(g);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            renderScene(g);
        }
        //?} else {
        /*@Override
        public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
            renderScene(g);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
            renderScene(g);
        }
        *///?}

        protected void renderScene(GuiGraphicsExtractor g) {
            int w = this.width;
            int h = this.height;
            // Smooth atmospheric twilight SkyBlock sky + distant horizon glow (zero harsh rectangles)
            g.fillGradient(0, 0, w, h, 0xFF0C1A33, 0xFF151226);
            g.fillGradient(0, h / 2, w, h, 0x00122238, 0xCC060A12);
            // Subtle distant horizon aurora band
            g.fillGradient(0, h / 3, w, h * 2 / 3, 0x003B9EFF, 0x223B9EFF);
            g.fillGradient(0, h * 2 / 3, w, h, 0x223B9EFF, 0x003B9EFF);
            // Distant twinkling stars
            int[] stars = {42, 34, 118, 62, 195, 28, 284, 55, 360, 40, 442, 68, 520, 32, 588, 58, 92, 112, 230, 96, 488, 108, 605, 98};
            for (int i = 0; i < stars.length; i += 2) {
                g.fill(stars[i], stars[i + 1], stars[i] + 1, stars[i + 1] + 1, 0x88CBE4FF);
            }
        }
    }

    /**
     * Renders all live HUD overlays over the simulated scene to verify overlay spacing & readability.
     */
    public static final class ShowcaseHudScreen extends ShowcaseSceneScreen {
        @Override
        protected void renderScene(GuiGraphicsExtractor g) {
            super.renderScene(g);
            PixlyClient.hud().renderHud(g);
        }
    }
}
