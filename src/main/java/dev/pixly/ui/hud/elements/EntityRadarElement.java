package dev.pixly.ui.hud.elements;

import dev.pixly.PixlyClient;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.parser.ParsedEntity;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;
import java.util.Locale;

/**
 * Live radar panel showing nearby parsed SkyBlock entities, kind badges, distances, and mob HP bars.
 */
public final class EntityRadarElement extends HudElement {
    private static final int MAX_ROWS = 4;

    public EntityRadarElement() {
        super(
                "entity_radar",
                "Entity Radar",
                "Nearby parsed mobs, slayers, NPCs, players & HP bars.",
                new HudPlacement(HudAnchor.TOP_RIGHT, 10, 38, 1.0f, 1.0f, HudStyle.GLASS, true)
        );
    }

    private List<ParsedEntity> pickRows() {
        return PixlyClient.parsers().entities().stream()
                .filter(e -> e.kind() != ParsedEntity.EntityKind.HOLOGRAM && e.kind() != ParsedEntity.EntityKind.PROJECTILE)
                .limit(MAX_ROWS)
                .toList();
    }

    @Override
    public int width(Font font, boolean demo) {
        return 206;
    }

    @Override
    public int height(Font font, boolean demo) {
        List<ParsedEntity> rows = pickRows();
        return 27 + Math.max(1, rows.size()) * 17;
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
        List<ParsedEntity> rows = pickRows();
        int w = width(font, demo);
        int h = height(font, demo);
        drawCardFrame(g, x, y, w, h, true);

        int pad = 10;
        PixlyRenderer.textBold(g, font, "NEARBY", x + pad, y + 8, ThemeManager.textPrimary(), false);
        String countPill = PixlyClient.parsers().entities().size() + " tracked";
        PixlyRenderer.textRight(g, font, countPill, x + w - pad, y + 8, ThemeManager.accentLight(), false);
        PixlyRenderer.drawDivider(g, x + pad, y + 20, w - pad * 2, ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.45f));

        int ry = y + 25;
        if (rows.isEmpty()) {
            g.text(font, "No entities in range", x + pad, ry + 2, ThemeManager.textDim(), false);
            return;
        }
        for (ParsedEntity e : rows) {
            int dotCol = switch (e.kind()) {
                case SLAYER -> 0xFFFB7185;
                case MOB -> 0xFFFBBF24;
                case NPC -> 0xFF34D399;
                case PLAYER -> ThemeManager.accentLight();
                case ITEM -> 0xFFD8B4FE;
                default -> ThemeManager.textMuted();
            };
            PixlyRenderer.fillRoundedRect(g, x + pad, ry + 2, 3, 10, 1, dotCol);
            String label = e.cleanName().isEmpty() ? e.entityTypeId() : e.cleanName();
            String dist = String.format(Locale.US, "%.1fm", e.distance());
            int rightReserve = font.width(dist) + 6;
            if (e.skyBlockHealthParsed() && e.maxHealth() > 0) {
                String hpText = NumberFormatter.formatCompact(e.health());
                rightReserve += font.width(hpText) + 6;
                PixlyRenderer.textRight(g, font, hpText, x + w - pad - font.width(dist) - 6, ry + 2, dotCol, false);
            }
            g.text(font, PixlyRenderer.trimToWidth(font, label, w - pad * 2 - 8 - rightReserve),
                    x + pad + 7, ry + 2, ThemeManager.textPrimary(), false);
            PixlyRenderer.textRight(g, font, dist, x + w - pad, ry + 2, ThemeManager.textDim(), false);
            if (e.maxHealth() > 0 && (e.kind() == ParsedEntity.EntityKind.SLAYER || e.kind() == ParsedEntity.EntityKind.MOB)) {
                PixlyRenderer.drawProgressBar(g, x + pad + 7, ry + 12, w - pad * 2 - 7, 2, e.healthRatio(), dotCol,
                        ColorUtils.brighten(dotCol, 0.25f), false);
            }
            ry += 17;
        }
    }
}
