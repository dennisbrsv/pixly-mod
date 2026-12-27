package dev.pixly.ui.hud.elements;

import dev.pixly.PixlyClient;
import dev.pixly.core.util.AnimationUtils;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.parser.ActionBarSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Glass SkyBlock vitals card featuring smooth spring-interpolated Health, Mana,
 * Overflow, Effective HP, and Defense indicators.
 */
public final class SkyBlockVitalsElement extends HudElement {
    private float smoothedHp = 0.85f;
    private float smoothedMana = 0.72f;

    public SkyBlockVitalsElement() {
        super(
                "skyblock_vitals",
                "SkyBlock Vitals",
                "Animated HP, Defense, Mana, EHP & Overflow bar card.",
                new HudPlacement(HudAnchor.TOP_LEFT, 10, 38, 1.0f, 1.0f, HudStyle.GLASS, true)
        );
    }

    @Override
    public boolean isVisibleInGame() {
        return super.isVisibleInGame()
                && (PixlyClient.parsers().isMockPreviewActive() || PixlyClient.parsers().actionBar().hasData());
    }

    @Override
    public int width(Font font, boolean demo) {
        return placement().style == HudStyle.COMPACT ? 162 : 186;
    }

    @Override
    public int height(Font font, boolean demo) {
        return placement().style == HudStyle.COMPACT ? 54 : 68;
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
        ActionBarSnapshot ab = PixlyClient.parsers().actionBar();
        if (!ab.hasData() && demo) {
            ab = dev.pixly.parser.MockShowcaseData.VITALS;
        }
        int w = width(font, demo);
        int h = height(font, demo);
        boolean compact = placement().style == HudStyle.COMPACT;
        drawCardFrame(g, x, y, w, h, true);

        float targetHp = ab.maxHealth() > 0 ? ab.healthRatio() : 1f;
        float targetMana = ab.maxMana() > 0 ? ab.manaRatio() : 1f;
        boolean smooth = PixlyClient.settings().smoothBarInterpolation.get();
        if (smooth) {
            float speed = 9f * ThemeManager.animationSpeed();
            smoothedHp = AnimationUtils.approach(smoothedHp, targetHp, speed, dt);
            smoothedMana = AnimationUtils.approach(smoothedMana, targetMana, speed, dt);
        } else {
            smoothedHp = targetHp;
            smoothedMana = targetMana;
        }

        int pad = compact ? 8 : 10;
        int innerW = w - pad * 2;
        int cy = y + (compact ? 7 : 9);

        // Header row
        PixlyRenderer.textBold(g, font, "VITALS", x + pad, cy, ThemeManager.textPrimary(), false);
        String defBadge = "DEF " + NumberFormatter.formatCommas(ab.defense());
        PixlyRenderer.drawPill(
                g, font, defBadge,
                x + w - pad - (font.width(defBadge) + 10), cy - 2,
                ColorUtils.argb(120, 34, 197, 94),
                ColorUtils.argb(110, 74, 222, 128),
                0xFFBBF7D0
        );
        cy += compact ? 13 : 16;

        // Health bar
        String hpVal = NumberFormatter.formatCommas(ab.health()) + " / " + NumberFormatter.formatCommas(ab.maxHealth());
        g.text(font, "Health", x + pad, cy, 0xFFFCA5A5, false);
        PixlyRenderer.textRight(g, font, hpVal, x + w - pad, cy, ThemeManager.textPrimary(), false);
        cy += 10;
        PixlyRenderer.drawProgressBar(g, x + pad, cy, innerW, compact ? 5 : 6, smoothedHp, 0xFFEF4444, 0xFFFB7185, true);
        cy += compact ? 8 : 10;

        // Mana bar
        String manaVal = NumberFormatter.formatCommas(ab.mana()) + " / " + NumberFormatter.formatCommas(ab.maxMana())
                + (ab.overflowMana() > 0 ? " +" + NumberFormatter.formatCompact(ab.overflowMana()) : "");
        g.text(font, "Mana", x + pad, cy, 0xFF93C5FD, false);
        PixlyRenderer.textRight(g, font, manaVal, x + w - pad, cy, ThemeManager.textPrimary(), false);
        cy += 10;
        PixlyRenderer.drawProgressBar(g, x + pad, cy, innerW, compact ? 5 : 6, smoothedMana,
                ThemeManager.accent(), ThemeManager.accentLight(), true);
    }
}
