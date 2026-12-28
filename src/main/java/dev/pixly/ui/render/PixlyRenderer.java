package dev.pixly.ui.render;

import dev.pixly.core.util.ColorUtils;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * Clean, flat 2D drawing primitives for Dark/Light UI surfaces.
 * Intentionally free of gradients, glows, and shimmers.
 */
public final class PixlyRenderer {
    private PixlyRenderer() {
    }

    public static double nowSeconds() {
        return System.nanoTime() / 1_000_000_000.0;
    }

    /**
     * Draws a solid anti-aliased rounded rectangle.
     */
    public static void fillRoundedRect(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            int radius,
            int color
    ) {
        if (w <= 0 || h <= 0 || ColorUtils.alpha(color) == 0) {
            return;
        }
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        if (h > 2 * r) {
            g.fill(x, y + r, x + w, y + h - r, color);
        }
        if (w > 2 * r) {
            g.fill(x + r, y, x + w - r, y + r, color);
            g.fill(x + r, y + h - r, x + w - r, y + h, color);
        }
        int baseAlpha = ColorUtils.alpha(color);
        for (int dy = 0; dy < r; dy++) {
            float cy = r - dy - 0.5f;
            float arcW = (float) Math.sqrt(Math.max(0f, r * r - cy * cy));
            int fullSpan = (int) Math.floor(arcW);
            float frac = arcW - fullSpan;
            int topY = y + dy;
            int botY = y + h - 1 - dy;
            if (fullSpan > 0) {
                int lx = x + r - fullSpan;
                int rx = x + w - r;
                g.fill(lx, topY, x + r, topY + 1, color);
                g.fill(rx, topY, rx + fullSpan, topY + 1, color);
                g.fill(lx, botY, x + r, botY + 1, color);
                g.fill(rx, botY, rx + fullSpan, botY + 1, color);
            }
            if (frac > 0.04f && fullSpan < r) {
                int aaColor = ColorUtils.withAlpha(color, Math.round(baseAlpha * frac));
                int lx = x + r - fullSpan - 1;
                int rx = x + w - r + fullSpan;
                g.fill(lx, topY, lx + 1, topY + 1, aaColor);
                g.fill(rx, topY, rx + 1, topY + 1, aaColor);
                g.fill(lx, botY, lx + 1, botY + 1, aaColor);
                g.fill(rx, botY, rx + 1, botY + 1, aaColor);
            }
        }
    }

    /**
     * Draws a crisp 1px rounded rectangle border.
     */
    public static void drawRoundedBorder(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            int radius,
            int color
    ) {
        if (w <= 2 || h <= 2 || ColorUtils.alpha(color) == 0) {
            return;
        }
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.outline(x, y, w, h, color);
            return;
        }
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);

        int baseA = ColorUtils.alpha(color);
        for (int dy = 0; dy < r; dy++) {
            for (int dx = 0; dx < r; dx++) {
                float cx = r - dx - 0.5f;
                float cy = r - dy - 0.5f;
                float dist = (float) Math.sqrt(cx * cx + cy * cy);
                float ring = 1.0f - Math.abs(dist - (r - 0.55f));
                if (ring > 0.15f) {
                    int c = ColorUtils.withAlpha(color, Math.round(baseA * Math.min(1f, ring)));
                    g.fill(x + dx, y + dy, x + dx + 1, y + dy + 1, c);
                    g.fill(x + w - 1 - dx, y + dy, x + w - dx, y + dy + 1, c);
                    g.fill(x + dx, y + h - 1 - dy, x + dx + 1, y + h - dy, c);
                    g.fill(x + w - 1 - dx, y + h - 1 - dy, x + w - dx, y + h - dy, c);
                }
            }
        }
    }

    /**
     * Draws a flat surface card with a 1px hairline border.
     */
    public static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int bgColor, int borderColor) {
        fillRoundedRect(g, x, y, w, h, radius, bgColor);
        drawRoundedBorder(g, x, y, w, h, radius, borderColor);
    }

    /**
     * Draws a flat button and returns whether it is hovered.
     */
    public static boolean drawButton(
            GuiGraphicsExtractor g,
            Font font,
            int x, int y, int w, int h,
            String label,
            boolean primary,
            boolean enabled,
            int mouseX, int mouseY
    ) {
        boolean hover = enabled && isHovered(mouseX, mouseY, x, y, w, h);
        int bg;
        int border;
        int fg;
        if (!enabled) {
            bg = ThemeManager.surfaceElevated();
            border = ThemeManager.border();
            fg = ThemeManager.textDim();
        } else if (primary) {
            bg = hover ? ColorUtils.brighten(ThemeManager.accent(), 0.08f) : ThemeManager.accent();
            border = bg;
            fg = 0xFFFFFFFF;
        } else {
            bg = hover ? ThemeManager.surfaceElevated() : ThemeManager.surface();
            border = hover ? ThemeManager.borderBright() : ThemeManager.border();
            fg = ThemeManager.textPrimary();
        }
        drawPanel(g, x, y, w, h, 4, bg, border);
        int tw = font.width(label);
        g.text(font, label, x + (w - tw) / 2, y + (h - 8) / 2, fg, false);
        return hover;
    }

    /**
     * Draws a flat checkbox square.
     */
    public static void drawCheckbox(GuiGraphicsExtractor g, int x, int y, int size, boolean checked, boolean hovered) {
        int bg = checked ? ThemeManager.accent() : ThemeManager.surface();
        int border = checked ? ThemeManager.accent() : (hovered ? ThemeManager.borderBright() : ThemeManager.border());
        drawPanel(g, x, y, size, size, 3, bg, border);
        if (checked) {
            // Simple crisp checkmark
            int c = 0xFFFFFFFF;
            g.fill(x + 3, y + size / 2, x + 4, y + size / 2 + 1, c);
            g.fill(x + 4, y + size / 2 + 1, x + 5, y + size / 2 + 2, c);
            g.fill(x + 5, y + size / 2, x + 6, y + size / 2 + 1, c);
            g.fill(x + 6, y + size / 2 - 1, x + 7, y + size / 2, c);
            g.fill(x + 7, y + size / 2 - 2, x + 8, y + size / 2 - 1, c);
            g.fill(x + 8, y + size / 2 - 3, x + 9, y + size / 2 - 2, c);
        }
    }

    /**
     * Draws a flat pill badge with a solid subtle fill.
     */
    public static int drawTag(
            GuiGraphicsExtractor g,
            Font font,
            String text,
            int x, int y,
            int bgColor,
            int textColor
    ) {
        int tw = font.width(text);
        int pw = tw + 8;
        int ph = 12;
        fillRoundedRect(g, x, y, pw, ph, 3, bgColor);
        g.text(font, text, x + 4, y + 2, textColor, false);
        return pw;
    }

    public static void textBold(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.text(font, Component.literal(text).setStyle(Style.EMPTY.withBold(true)), x, y, color, false);
    }

    public static void textRight(GuiGraphicsExtractor g, Font font, String text, int rightX, int y, int color) {
        g.text(font, text, rightX - font.width(text), y, color, false);
    }

    public static String trimToWidth(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 6) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellW = font.width(ellipsis);
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellW)) + ellipsis;
    }

    public static void drawDivider(GuiGraphicsExtractor g, int x, int y, int w, int color) {
        g.fill(x, y, x + w, y + 1, color);
    }

    public static boolean isHovered(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
