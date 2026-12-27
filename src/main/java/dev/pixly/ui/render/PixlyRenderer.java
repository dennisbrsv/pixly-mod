package dev.pixly.ui.render;

import dev.pixly.core.util.AnimationUtils;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * High-craft 2D rendering toolkit delivering anti-aliased rounded rectangles,
 * soft velvet drop shadows, glass specular rims, smooth gradients, shimmer sweeps,
 * and crisp typographic helpers — 100% compatible across Minecraft 26.2, 26.3, and 26.4.1.
 */
public final class PixlyRenderer {
    public static final Identifier PIXLY_ICON = Identifier.fromNamespaceAndPath("pixly", "icon.png");

    private PixlyRenderer() {
    }

    public static double nowSeconds() {
        return System.nanoTime() / 1_000_000_000.0;
    }

    /**
     * Draws a solid anti-aliased rounded rectangle using exact circle coverage on the 4 corners.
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

        // Center body (full width)
        if (h > 2 * r) {
            g.fill(x, y + r, x + w, y + h - r, color);
        }
        // Top & bottom middle spans
        if (w > 2 * r) {
            g.fill(x + r, y, x + w - r, y + r, color);
            g.fill(x + r, y + h - r, x + w - r, y + h, color);
        }

        // Anti-aliased corner quadrants (1px vertical spans + fractional edge pixels)
        int baseAlpha = ColorUtils.alpha(color);
        for (int dy = 0; dy < r; dy++) {
            float cy = (r - dy - 0.5f);
            float insideSq = r * r - cy * cy;
            float arcW = insideSq > 0 ? (float) Math.sqrt(insideSq) : 0f;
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
     * Draws a vertically gradient-filled rounded rectangle.
     */
    public static void fillRoundedGradient(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            int radius,
            int topColor,
            int bottomColor
    ) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.fillGradient(x, y, x + w, y + h, topColor, bottomColor);
            return;
        }
        // Fast center gradient fill
        if (h > 2 * r) {
            float tTop = (float) r / h;
            float tBot = (float) (h - r) / h;
            g.fillGradient(
                    x, y + r, x + w, y + h - r,
                    ColorUtils.lerp(topColor, bottomColor, tTop),
                    ColorUtils.lerp(topColor, bottomColor, tBot)
            );
        }
        // Rounded top and bottom caps row by row
        for (int dy = 0; dy < r; dy++) {
            float cy = r - dy - 0.5f;
            float arcW = (float) Math.sqrt(Math.max(0f, r * r - cy * cy));
            int fullSpan = (int) Math.floor(arcW);
            float frac = arcW - fullSpan;

            int topY = y + dy;
            int botY = y + h - 1 - dy;
            int cTop = ColorUtils.lerp(topColor, bottomColor, (float) dy / Math.max(1, h - 1));
            int cBot = ColorUtils.lerp(topColor, bottomColor, (float) (h - 1 - dy) / Math.max(1, h - 1));

            int leftX = x + r - fullSpan;
            int rightX = x + w - r + fullSpan;
            if (rightX > leftX) {
                g.fill(leftX, topY, rightX, topY + 1, cTop);
                g.fill(leftX, botY, rightX, botY + 1, cBot);
            }
            if (frac > 0.04f && fullSpan < r) {
                int aaTop = ColorUtils.multiplyAlpha(cTop, frac);
                int aaBot = ColorUtils.multiplyAlpha(cBot, frac);
                g.fill(leftX - 1, topY, leftX, topY + 1, aaTop);
                g.fill(rightX, topY, rightX + 1, topY + 1, aaTop);
                g.fill(leftX - 1, botY, leftX, botY + 1, aaBot);
                g.fill(rightX, botY, rightX + 1, botY + 1, aaBot);
            }
        }
    }

    /**
     * Draws a horizontally gradient-filled rounded rectangle (ideal for sleek HUD progress bars & accents).
     */
    public static void fillHorizontalGradientRounded(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            int radius,
            int leftColor,
            int rightColor
    ) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        int step = Math.max(1, w / 28);
        for (int dx = 0; dx < w; dx += step) {
            int segW = Math.min(step, w - dx);
            float t = (float) (dx + segW * 0.5f) / Math.max(1, w);
            int col = ColorUtils.lerp(leftColor, rightColor, t);
            int topInset = 0;
            if (dx < r) {
                float cx = r - dx - segW * 0.5f;
                float arc = (float) Math.sqrt(Math.max(0f, r * r - cx * cx));
                topInset = Math.max(0, Math.round(r - arc));
            } else if (dx + segW > w - r) {
                float cx = (dx + segW * 0.5f) - (w - r);
                float arc = (float) Math.sqrt(Math.max(0f, r * r - cx * cx));
                topInset = Math.max(0, Math.round(r - arc));
            }
            if (h - 2 * topInset > 0) {
                g.fill(x + dx, y + topInset, x + dx + segW, y + h - topInset, col);
            }
        }
    }

    /**
     * Draws a crisp 1px rounded rectangle outline with anti-aliased corner dots.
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

        // Straight edges
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);

        // Smooth ring pixels at corners
        int baseA = ColorUtils.alpha(color);
        for (int dy = 0; dy < r; dy++) {
            for (int dx = 0; dx < r; dx++) {
                float cx = r - dx - 0.5f;
                float cy = r - dy - 0.5f;
                float dist = (float) Math.sqrt(cx * cx + cy * cy);
                float ring = 1.0f - Math.abs(dist - (r - 0.55f));
                if (ring > 0.12f) {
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
     * Draws a soft floating velvet drop shadow behind a rounded card.
     */
    public static void drawSoftShadow(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            int radius,
            int spread,
            int shadowColor
    ) {
        if (spread <= 0 || ColorUtils.alpha(shadowColor) == 0) {
            return;
        }
        int baseA = ColorUtils.alpha(shadowColor);
        int rgb = shadowColor & 0x00FFFFFF;
        int steps = Math.min(6, Math.max(2, spread / 2));
        for (int i = steps; i >= 1; i--) {
            float t = (float) i / steps;
            int pad = Math.round(t * spread);
            int yOff = Math.round(t * Math.max(1, spread * 0.45f));
            float falloff = (1f - t) * (1f - t) * 0.42f + 0.08f * (1f - t);
            int a = Math.max(1, Math.round(baseA * falloff));
            fillRoundedRect(g, x - pad, y - pad + yOff, w + pad * 2, h + pad * 2, radius + pad, (a << 24) | rgb);
        }
    }

    /**
     * Draws a signature Pixly glass card: soft shadow, vertical glass gradient,
     * top specular highlight rim, optional accent glow border, and crisp hairline outline.
     */
    public static void drawGlassCard(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            int radius,
            float opacityFactor,
            boolean elevated,
            boolean highlighted
    ) {
        if (ThemeManager.dropShadows()) {
            int shadowA = highlighted ? 130 : 95;
            drawSoftShadow(g, x, y, w, h, radius, highlighted ? 8 : 6, ColorUtils.argb(shadowA, 2, 6, 16));
        }

        int base = elevated ? ThemeManager.surfaceElevated() : ThemeManager.surface();
        int topCol = ColorUtils.withAlphaF(ColorUtils.brighten(base, 0.06f), ThemeManager.glassOpacity() * opacityFactor);
        int botCol = ColorUtils.withAlphaF(ColorUtils.darken(base, 0.14f), Math.min(0.98f, (ThemeManager.glassOpacity() + 0.05f) * opacityFactor));
        fillRoundedGradient(g, x, y, w, h, radius, topCol, botCol);

        // Top subtle specular rim (Apple/Linear glass feel)
        int innerR = Math.max(0, radius - 1);
        int rimAlpha = highlighted ? 48 : 26;
        g.fill(x + innerR + 1, y + 1, x + w - innerR - 1, y + 2, ColorUtils.argb(rimAlpha, 235, 244, 255));

        // Outer hairline border
        int borderCol;
        if (highlighted) {
            borderCol = ColorUtils.lerp(ThemeManager.borderBright(), ThemeManager.accent(), 0.72f);
            float glow = ThemeManager.glowIntensity();
            if (glow > 0.05f) {
                drawSoftShadow(g, x, y, w, h, radius, 4, ColorUtils.withAlphaF(ThemeManager.accent(), 0.24f * glow));
            }
        } else {
            borderCol = ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.55f);
        }
        drawRoundedBorder(g, x, y, w, h, radius, borderCol);
    }

    /**
     * Draws a sleek progress bar with recessed track, smooth gradient fill, optional animated shimmer,
     * and crisp cap highlight.
     */
    public static void drawProgressBar(
            GuiGraphicsExtractor g,
            int x, int y, int w, int h,
            float progress,
            int startColor,
            int endColor,
            boolean shimmer
    ) {
        int r = Math.max(2, h / 2);
        fillRoundedRect(g, x, y, w, h, r, ColorUtils.argb(135, 6, 10, 20));
        drawRoundedBorder(g, x, y, w, h, r, ColorUtils.argb(55, 180, 210, 255));

        float clamped = ColorUtils.clampF(progress);
        int fillW = Math.round(w * clamped);
        if (fillW > 2) {
            fillHorizontalGradientRounded(g, x, y, fillW, h, r, startColor, endColor);
            // Subtle top gloss on bar fill
            if (h >= 4 && fillW > r * 2) {
                g.fill(x + r, y + 1, x + fillW - r, y + 2, ColorUtils.argb(65, 255, 255, 255));
            }
            if (shimmer && ThemeManager.shimmerEnabled() && fillW > 16) {
                float cycle = (float) ((nowSeconds() * 0.55) % 1.8);
                if (cycle <= 1.0f) {
                    int sx = x + Math.round((fillW - 10) * cycle);
                    int sw = Math.min(12, x + fillW - sx);
                    if (sw > 1) {
                        g.fill(sx, y + 1, sx + sw, y + h - 1, ColorUtils.argb(55, 255, 255, 255));
                    }
                }
            }
        }
    }

    /**
     * Draws a small pill badge (e.g. "SKYBLOCK", "TL", "NEW", "LIVE", "24ms").
     */
    public static int drawPill(
            GuiGraphicsExtractor g,
            Font font,
            String text,
            int x, int y,
            int bgColor,
            int borderColor,
            int textColor
    ) {
        int tw = font.width(text);
        int pw = tw + 10;
        int ph = 13;
        fillRoundedRect(g, x, y, pw, ph, ph / 2, bgColor);
        if (ColorUtils.alpha(borderColor) > 0) {
            drawRoundedBorder(g, x, y, pw, ph, ph / 2, borderColor);
        }
        g.text(font, text, x + 5, y + 3, textColor, false);
        return pw;
    }

    /**
     * Draws a tiny glowing status dot.
     */
    public static void drawStatusDot(GuiGraphicsExtractor g, int cx, int cy, int radius, int color, boolean pulse) {
        float glowMul = pulse ? (0.55f + 0.45f * AnimationUtils.pulse(nowSeconds(), 0.7)) : 0.7f;
        fillRoundedRect(g, cx - radius - 2, cy - radius - 2, (radius + 2) * 2, (radius + 2) * 2, radius + 2,
                ColorUtils.withAlphaF(color, 0.25f * glowMul));
        fillRoundedRect(g, cx - radius, cy - radius, radius * 2, radius * 2, radius, color);
        g.fill(cx - 1, cy - 1, cx, cy, ColorUtils.argb(170, 255, 255, 255));
    }

    /**
     * Draws the Pixly logo badge inside a rounded luminous frame.
     */
    public static void drawBrandBadge(GuiGraphicsExtractor g, int x, int y, int size) {
        int r = Math.max(5, size / 4);
        drawSoftShadow(g, x, y, size, size, r, 5, ColorUtils.withAlphaF(ThemeManager.accent(), 0.35f));
        fillRoundedGradient(g, x, y, size, size, r,
                ColorUtils.brighten(ThemeManager.accent(), 0.10f),
                ColorUtils.darken(ThemeManager.accent(), 0.35f));
        drawRoundedBorder(g, x, y, size, size, r, ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.85f));
        try {
            int pad = Math.max(2, size / 8);
            g.blit(PIXLY_ICON, x + pad, y + pad, x + size - pad, y + size - pad, 0f, 1f, 0f, 1f);
        } catch (Exception ignored) {
            // Geometric fallback diamond
            int mid = size / 2;
            g.fill(x + mid - 3, y + mid - 3, x + mid + 3, y + mid + 3, 0xFFFFFFFF);
        }
    }

    public static void textBold(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color, boolean shadow) {
        Component c = Component.literal(text).setStyle(Style.EMPTY.withBold(true));
        g.text(font, c, x, y, color, shadow);
    }

    public static int widthBold(Font font, String text) {
        return font.width(Component.literal(text).setStyle(Style.EMPTY.withBold(true)));
    }

    public static void textRight(GuiGraphicsExtractor g, Font font, String text, int rightX, int y, int color, boolean shadow) {
        g.text(font, text, rightX - font.width(text), y, color, shadow);
    }

    public static String trimToWidth(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 6) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int ellW = font.width(ellipsis);
        String trimmed = font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellW));
        return trimmed + ellipsis;
    }

    public static void drawDivider(GuiGraphicsExtractor g, int x, int y, int w, int color) {
        g.fill(x, y, x + w, y + 1, color);
    }

    /**
     * Draws crisp custom 9x9 geometric category icons (zero uneven Unicode glyph issues).
     */
    public static void drawCategoryIcon(GuiGraphicsExtractor g, int index, int x, int y, int color) {
        int soft = ColorUtils.multiplyAlpha(color, 0.55f);
        switch (index) {
            case 0 -> { // Overview: sleek 2x2 bento grid
                g.fill(x + 1, y + 1, x + 4, y + 4, color);
                g.fill(x + 5, y + 1, x + 8, y + 4, soft);
                g.fill(x + 1, y + 5, x + 4, y + 8, soft);
                g.fill(x + 5, y + 5, x + 8, y + 8, color);
            }
            case 1 -> { // Overlays: stacked HUD panels
                g.fill(x + 1, y + 1, x + 8, y + 3, color);
                g.fill(x + 1, y + 4, x + 5, y + 8, soft);
                g.fill(x + 6, y + 4, x + 8, y + 8, color);
            }
            case 2 -> { // Parsing: radar concentric frame + center pip
                g.outline(x + 1, y + 1, 7, 7, soft);
                g.fill(x + 3, y + 3, x + 6, y + 6, color);
            }
            case 3 -> { // Appearance: luminous diamond sparkle
                g.fill(x + 4, y + 0, x + 5, y + 9, soft);
                g.fill(x + 0, y + 4, x + 9, y + 5, soft);
                g.fill(x + 3, y + 3, x + 6, y + 6, color);
            }
            default -> { // Debug: terminal prompt >_
                g.fill(x + 1, y + 2, x + 2, y + 3, color);
                g.fill(x + 2, y + 3, x + 3, y + 4, color);
                g.fill(x + 3, y + 4, x + 4, y + 5, color);
                g.fill(x + 2, y + 5, x + 3, y + 6, color);
                g.fill(x + 1, y + 6, x + 2, y + 7, color);
                g.fill(x + 5, y + 6, x + 8, y + 7, soft);
            }
        }
    }

    public static boolean isHovered(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static void drawScaledText(GuiGraphicsExtractor g, Font font, String text, int x, int y, float scale, int color, boolean shadow) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, shadow);
        g.pose().popMatrix();
    }

    public static void drawScaledBoldText(GuiGraphicsExtractor g, Font font, String text, int x, int y, float scale, int color, boolean shadow) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        textBold(g, font, text, 0, 0, color, shadow);
        g.pose().popMatrix();
    }
}
