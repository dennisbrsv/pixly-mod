package dev.pixly.ui.hud;

import dev.pixly.core.util.ColorUtils;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Base class for every modular Pixly HUD overlay.
 * Future features register a subclass with {@link HudManager} and automatically inherit
 * persistence, snapping drag-and-drop editing, scaling, opacity, and 4 card styles.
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

    /**
     * Draws the styled card shell matching the element's selected {@link HudStyle}.
     */
    protected void drawCardFrame(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean accentLeftBar) {
        float op = placement.opacity;
        int r = Math.min(ThemeManager.cornerRadius(), Math.min(w, h) / 2);
        switch (placement.style) {
            case GLASS -> {
                PixlyRenderer.drawGlassCard(g, x, y, w, h, r, op, false, false);
                if (accentLeftBar && h > 16) {
                    int barH = h - 14;
                    PixlyRenderer.fillRoundedGradient(
                            g, x + 1, y + 7, 2, barH, 1,
                            ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.9f * op),
                            ColorUtils.withAlphaF(ThemeManager.accent(), 0.7f * op)
                    );
                }
            }
            case BORDERED -> {
                PixlyRenderer.fillRoundedRect(g, x, y, w, h, r,
                        ColorUtils.withAlphaF(ThemeManager.bgDeep(), 0.62f * op));
                PixlyRenderer.drawRoundedBorder(g, x, y, w, h, r,
                        ColorUtils.withAlphaF(ThemeManager.accent(), 0.85f * op));
            }
            case MINIMAL -> {
                PixlyRenderer.fillRoundedRect(g, x, y, w, h, Math.max(4, r - 2),
                        ColorUtils.withAlphaF(0xFF000000, 0.34f * op));
            }
            case COMPACT -> {
                PixlyRenderer.fillRoundedRect(g, x, y, w, h, Math.max(4, r - 2),
                        ColorUtils.withAlphaF(ThemeManager.surface(), 0.78f * op));
                PixlyRenderer.drawRoundedBorder(g, x, y, w, h, Math.max(4, r - 2),
                        ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.45f * op));
            }
        }
    }

    public int scaledWidth(Font font, boolean demo, float globalScale) {
        return Math.max(12, Math.round(width(font, demo) * placement.scale * globalScale));
    }

    public int scaledHeight(Font font, boolean demo, float globalScale) {
        return Math.max(12, Math.round(height(font, demo) * placement.scale * globalScale));
    }
}
