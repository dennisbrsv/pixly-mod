package dev.pixly.ui.hud.elements;

import dev.pixly.PixlyClient;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.parser.SkyBlockContext;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Sleek Dynamic-Island style top status bar displaying island/area, purse, bits,
 * server ID, TPS/ping health dots, and FPS.
 */
public final class StatusIslandElement extends HudElement {
    public StatusIslandElement() {
        super(
                "status_island",
                "Status Island",
                "Top pill showing area, purse, bits, server code, FPS & ping.",
                new HudPlacement(HudAnchor.TOP_CENTER, 0, 8, 1.0f, 1.0f, HudStyle.GLASS, true)
        );
    }

    private List<Segment> buildSegments(boolean demo) {
        SkyBlockContext ctx = PixlyClient.parsers().context();
        List<Segment> segs = new ArrayList<>();
        segs.add(new Segment("PIXLY", ThemeManager.accentLight(), true, true));
        segs.add(new Segment(ctx.area().isEmpty() ? "Overworld" : ctx.area(), ThemeManager.textPrimary(), false, false));
        if (ctx.onSkyBlock() || demo) {
            if (ctx.purse() > 0) {
                segs.add(new Segment(NumberFormatter.formatCompact(ctx.purse()) + " coins", 0xFFFCD34D, false, false));
            }
            if (ctx.bits() > 0) {
                segs.add(new Segment(NumberFormatter.formatCompact(ctx.bits()) + " bits", 0xFF67E8F9, false, false));
            }
            if (!ctx.serverCode().isEmpty()) {
                segs.add(new Segment(ctx.serverCode(), ThemeManager.textMuted(), false, false));
            }
        }
        int fpsColor = ctx.fps() >= 60 ? ThemeManager.positive() : ctx.fps() >= 30 ? ThemeManager.warning() : ThemeManager.negative();
        segs.add(new Segment(ctx.fps() + " FPS", fpsColor, false, false));
        if (ctx.pingMs() > 0) {
            segs.add(new Segment(ctx.pingMs() + "ms", ThemeManager.textMuted(), false, false));
        }
        return segs;
    }

    @Override
    public int width(Font font, boolean demo) {
        List<Segment> segs = buildSegments(demo);
        int w = 22; // left/right padding + status dot
        for (int i = 0; i < segs.size(); i++) {
            Segment s = segs.get(i);
            w += s.bold ? PixlyRenderer.widthBold(font, s.text) : font.width(s.text);
            if (i < segs.size() - 1) {
                w += 13;
            }
        }
        return Math.max(120, w);
    }

    @Override
    public int height(Font font, boolean demo) {
        return placement().style == HudStyle.COMPACT ? 18 : 22;
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
        List<Segment> segs = buildSegments(demo);
        int w = width(font, demo);
        int h = height(font, demo);
        drawCardFrame(g, x, y, w, h, false);

        int cy = y + h / 2;
        int ty = cy - 4;
        PixlyRenderer.drawStatusDot(g, x + 9, cy, 2, ThemeManager.accent(), true);

        int cx = x + 16;
        for (int i = 0; i < segs.size(); i++) {
            Segment s = segs.get(i);
            if (s.bold) {
                PixlyRenderer.textBold(g, font, s.text, cx, ty, s.color, false);
                cx += PixlyRenderer.widthBold(font, s.text);
            } else {
                g.text(font, s.text, cx, ty, s.color, false);
                cx += font.width(s.text);
            }
            if (i < segs.size() - 1) {
                g.fill(cx + 6, cy - 4, cx + 7, cy + 4, ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.7f));
                cx += 13;
            }
        }
    }

    private record Segment(String text, int color, boolean bold, boolean brand) {
    }
}
