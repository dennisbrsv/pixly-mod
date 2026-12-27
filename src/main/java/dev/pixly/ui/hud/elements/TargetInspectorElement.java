package dev.pixly.ui.hud.elements;

import dev.pixly.PixlyClient;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.core.util.TextUtils;
import dev.pixly.parser.ParsedBlock;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Locale;

/**
 * Compact targeted block inspector displaying block ID, coordinates, light, and biome.
 */
public final class TargetInspectorElement extends HudElement {
    public TargetInspectorElement() {
        super(
                "target_inspector",
                "Target Block",
                "Live crosshair block ID, coords, light & block entity metadata.",
                new HudPlacement(HudAnchor.BOTTOM_LEFT, 10, 10, 1.0f, 1.0f, HudStyle.GLASS, true)
        );
    }

    @Override
    public boolean isVisibleInGame() {
        return super.isVisibleInGame()
                && (PixlyClient.parsers().isMockPreviewActive() || !PixlyClient.parsers().targetBlock().isEmpty());
    }

    @Override
    public int width(Font font, boolean demo) {
        return 184;
    }

    @Override
    public int height(Font font, boolean demo) {
        return 48;
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
        ParsedBlock block = PixlyClient.parsers().targetBlock();
        int w = width(font, demo);
        int h = height(font, demo);
        drawCardFrame(g, x, y, w, h, true);

        int pad = 10;
        String dist = block.isEmpty() ? "--" : String.format(Locale.US, "%.1fm", block.distance());
        String name = block.isEmpty() ? "No Block Targeted" : TextUtils.capitalizeWords(block.shortId());
        PixlyRenderer.textBold(g, font, PixlyRenderer.trimToWidth(font, name, w - pad * 2 - font.width(dist) - 10),
                x + pad, y + 8, ThemeManager.textPrimary(), false);
        PixlyRenderer.textRight(g, font, dist, x + w - pad, y + 8, ThemeManager.accentLight(), false);

        if (!block.isEmpty()) {
            String coords = block.x() + ", " + block.y() + ", " + block.z();
            g.text(font, coords, x + pad, y + 22, ThemeManager.textMuted(), false);
            String light = "L" + Math.max(block.skyLight(), block.blockLight());
            PixlyRenderer.textRight(g, font, light, x + w - pad, y + 22, ThemeManager.warning(), false);

            String meta = !block.signLines().isEmpty()
                    ? "Sign: " + block.signLines().getFirst()
                    : !block.containerTitle().isEmpty()
                    ? block.containerTitle()
                    : block.blockId();
            g.text(font, PixlyRenderer.trimToWidth(font, meta, w - pad * 2),
                    x + pad, y + 34, ThemeManager.textDim(), false);
        } else {
            g.text(font, "Look at a block to inspect", x + pad, y + 26, ThemeManager.textDim(), false);
        }
        PixlyRenderer.drawDivider(g, x + pad, y + h - 1, 0, ColorUtils.argb(0, 0, 0, 0));
    }
}
