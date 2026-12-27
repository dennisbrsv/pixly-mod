package dev.pixly.ui.hud.elements;

import dev.pixly.PixlyClient;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.parser.ParserHub;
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
 * Developer & profiling overlay showing live parser scan times (microseconds),
 * counts, and active context state.
 */
public final class DebugMonitorElement extends HudElement {
    public DebugMonitorElement() {
        super(
                "parser_debug",
                "Parser Debug",
                "Live microsecond scan timings & subsystem counts.",
                new HudPlacement(HudAnchor.BOTTOM_RIGHT, 10, 10, 1.0f, 1.0f, HudStyle.GLASS, false)
        );
    }

    @Override
    public boolean isVisibleInGame() {
        return super.isVisibleInGame() || PixlyClient.settings().debugOverlayEnabled.get();
    }

    @Override
    public int width(Font font, boolean demo) {
        return 176;
    }

    @Override
    public int height(Font font, boolean demo) {
        return 74;
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
        ParserHub p = PixlyClient.parsers();
        int w = width(font, demo);
        int h = height(font, demo);
        drawCardFrame(g, x, y, w, h, true);

        int pad = 10;
        PixlyRenderer.textBold(g, font, "PARSER PROFILER", x + pad, y + 8, ThemeManager.accentLight(), false);
        PixlyRenderer.textRight(g, font, String.format(Locale.US, "%.2fms", p.totalTimeMs()),
                x + w - pad, y + 8, ThemeManager.positive(), false);
        PixlyRenderer.drawDivider(g, x + pad, y + 19, w - pad * 2, ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.45f));

        int ry = y + 24;
        row(g, font, x + pad, x + w - pad, ry, "Scoreboard", String.format(Locale.US, "%d lines  %.0fμs", p.scoreboard().cleanLines().size(), p.scoreboardTimeUs()));
        row(g, font, x + pad, x + w - pad, ry + 11, "Tab Widgets", String.format(Locale.US, "%d tabs   %.0fμs", p.tabList().widgets().size(), p.tabTimeUs()));
        row(g, font, x + pad, x + w - pad, ry + 22, "Entities", String.format(Locale.US, "%d near   %.0fμs", p.entities().size(), p.entityTimeUs()));
        row(g, font, x + pad, x + w - pad, ry + 33, "Target Block", String.format(Locale.US, "%s  %.0fμs", p.targetBlock().isEmpty() ? "air" : "hit", p.blockTimeUs()));
    }

    private static void row(GuiGraphicsExtractor g, Font font, int lx, int rx, int y, String label, String val) {
        g.text(font, label, lx, y, ThemeManager.textMuted(), false);
        PixlyRenderer.textRight(g, font, val, rx, y, ThemeManager.textPrimary(), false);
    }
}
