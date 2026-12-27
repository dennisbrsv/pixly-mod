package dev.pixly.ui.hud;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.PixlySettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry and frame renderer for all Pixly HUD overlays.
 */
public final class HudManager {
    private final HudConfig config;
    private final Map<String, HudElement> elements = new LinkedHashMap<>();
    private long lastFrameNanos = System.nanoTime();

    public HudManager(HudConfig config) {
        this.config = config;
    }

    public void register(HudElement element) {
        config.registerDefault(element.id(), element.defaultPlacement());
        element.bindPlacement(config.get(element.id()));
        elements.put(element.id(), element);
    }

    public void load() {
        config.load();
        for (HudElement e : elements.values()) {
            e.bindPlacement(config.get(e.id()));
        }
    }

    public void save() {
        config.save();
    }

    public List<HudElement> all() {
        return Collections.unmodifiableList(new ArrayList<>(elements.values()));
    }

    public HudElement get(String id) {
        return elements.get(id);
    }

    public void resetAll() {
        for (HudElement e : elements.values()) {
            e.placement().copyFrom(e.defaultPlacement());
        }
        save();
    }

    public void renderHud(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) {
            return;
        }
        // Do not double-render underneath the HUD Editor (it handles live dragging & selection outlines)
        if (mc.gui.screen() instanceof HudEditorScreen) {
            return;
        }
        PixlySettings settings = PixlyClient.settings();
        if (!settings.masterHudEnabled.get()) {
            return;
        }
        if (settings.hideInF3.get() && mc.debugEntries.isOverlayVisible()) {
            return;
        }
        boolean demo = PixlyClient.parsers().isMockPreviewActive();
        if (settings.hideWithoutSkyBlock.get() && !demo && !PixlyClient.parsers().context().onSkyBlock()) {
            return;
        }

        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000f));
        lastFrameNanos = now;

        int sw = g.guiWidth();
        int sh = g.guiHeight();
        float globalScale = settings.globalHudScale.floatValue();
        Font font = mc.font;

        for (HudElement element : elements.values()) {
            if (!element.isVisibleInGame()) {
                continue;
            }
            float s = element.placement().scale * globalScale;
            int w = element.scaledWidth(font, demo, globalScale);
            int h = element.scaledHeight(font, demo, globalScale);
            int x = element.placement().anchor.resolveX(sw, w, element.placement().offsetX);
            int y = element.placement().anchor.resolveY(sh, h, element.placement().offsetY);
            x = Math.max(2, Math.min(sw - w - 2, x));
            y = Math.max(2, Math.min(sh - h - 2, y));

            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(s, s);
            element.render(g, font, 0, 0, demo, dt);
            g.pose().popMatrix();
        }
    }
}
