package dev.pixly.ui.hud;

import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Base class for feature-registered overlays.
 * Future features register subclasses with {@link HudManager}.
 */
public abstract class HudElement {
    private final String id;
    private final String name;
    private final String description;
    private final HudPlacement defaultPlacement;
    private HudPlacement placement;

    protected HudElement(String id, String name, String description, HudPlacement defaultPlacement) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.defaultPlacement = defaultPlacement.copy();
        this.placement = defaultPlacement.copy();
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public HudPlacement defaultPlacement() {
        return defaultPlacement;
    }

    public HudPlacement placement() {
        return placement;
    }

    public void bindPlacement(HudPlacement placement) {
        this.placement = placement;
    }

    public boolean isVisibleInGame() {
        return placement.enabled;
    }

    public abstract int width(Font font, boolean demo);

    public abstract int height(Font font, boolean demo);

    public abstract void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dtSeconds);

    protected void drawCardFrame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        PixlyRenderer.drawPanel(g, x, y, w, h, 4, ThemeManager.surface(), ThemeManager.border());
    }

    public int scaledWidth(Font font, boolean demo, float globalScale) {
        return Math.max(12, Math.round(width(font, demo) * placement.scale * globalScale));
    }

    public int scaledHeight(Font font, boolean demo, float globalScale) {
        return Math.max(12, Math.round(height(font, demo) * placement.scale * globalScale));
    }
}
