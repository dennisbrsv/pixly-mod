package dev.pixly.feature.tracker;

import dev.pixly.PixlyClient;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.parser.ActionBarSnapshot;
import dev.pixly.parser.SkyBlockContext;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Clean, flat, minimal all-island HUD overlays (ALL OFF by default until user enables them in the HUD tab).
 */
public final class AllIslandsOverlays {
    private AllIslandsOverlays() {
    }

    public static final class CompactVitalsOverlay extends HudElement {
        public CompactVitalsOverlay() {
            super("compact_vitals", "Vitals", "HP, Defense, Mana & Overflow readout.",
                    new HudPlacement(HudAnchor.BOTTOM_CENTER, 0, 56, 1.0f, 1.0f, HudStyle.COMPACT, false));
        }

        private String text(boolean demo) {
            ActionBarSnapshot ab = PixlyClient.parsers().actionBar();
            if (!ab.hasData()) {
                return demo ? "4,820/5,140 HP  •  1,642 DEF  •  1,910/2,450 Mana" : "";
            }
            StringBuilder sb = new StringBuilder();
            if (ab.maxHealth() > 0) {
                sb.append(NumberFormatter.formatCommas(ab.health())).append("/")
                        .append(NumberFormatter.formatCommas(ab.maxHealth())).append(" HP");
            }
            if (ab.defense() > 0) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append(NumberFormatter.formatCommas(ab.defense())).append(" DEF");
            }
            if (ab.maxMana() > 0) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append(NumberFormatter.formatCommas(ab.mana())).append("/")
                        .append(NumberFormatter.formatCommas(ab.maxMana())).append(" Mana");
            }
            if (ab.overflowMana() > 0) {
                sb.append(" (+").append(NumberFormatter.formatCompact(ab.overflowMana())).append(")");
            }
            return sb.toString();
        }

        @Override
        public boolean isVisibleInGame() {
            return super.isVisibleInGame() && PixlyClient.parsers().actionBar().hasData();
        }

        @Override
        public int width(Font font, boolean demo) {
            return Math.max(120, font.width(text(demo)) + 16);
        }

        @Override
        public int height(Font font, boolean demo) {
            return 18;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
            String t = text(demo);
            if (t.isEmpty()) return;
            int w = width(font, demo);
            drawCardFrame(g, x, y, w, 18);
            g.text(font, t, x + 8, y + 5, ThemeManager.textPrimary(), false);
        }
    }

    public static final class PurseTrackerOverlay extends HudElement {
        private double baselinePurse = -1;
        private long sessionStartMs = System.currentTimeMillis();

        public PurseTrackerOverlay() {
            super("purse_tracker", "Purse Tracker", "Session coin delta and coins per hour.",
                    new HudPlacement(HudAnchor.TOP_LEFT, 8, 8, 1.0f, 1.0f, HudStyle.COMPACT, false));
        }

        private String line(boolean demo) {
            SkyBlockContext ctx = PixlyClient.parsers().context();
            double purse = ctx.purse();
            if (purse <= 0) {
                return demo ? "Purse: 124.5M  (+14.2M/hr)" : "Purse: --";
            }
            if (baselinePurse < 0) {
                baselinePurse = purse;
                sessionStartMs = System.currentTimeMillis();
            }
            double delta = purse - baselinePurse;
            double hours = Math.max(1.0 / 60.0, (System.currentTimeMillis() - sessionStartMs) / 3_600_000.0);
            String rate = NumberFormatter.formatCompact(delta / hours) + "/hr";
            String sign = delta >= 0 ? "+" : "";
            return "Purse: " + NumberFormatter.formatCompact(purse) + "  (" + sign + rate + ")";
        }

        @Override
        public int width(Font font, boolean demo) {
            return Math.max(100, font.width(line(demo)) + 16);
        }

        @Override
        public int height(Font font, boolean demo) {
            return 18;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
            String t = line(demo);
            drawCardFrame(g, x, y, width(font, demo), 18);
            g.text(font, t, x + 8, y + 5, ThemeManager.textPrimary(), false);
        }
    }

    public static final class PerformanceStripOverlay extends HudElement {
        public PerformanceStripOverlay() {
            super("perf_strip", "FPS / Ping / TPS", "Minimal status readout with no branding.",
                    new HudPlacement(HudAnchor.TOP_RIGHT, 8, 8, 1.0f, 1.0f, HudStyle.COMPACT, false));
        }

        private String line() {
            SkyBlockContext ctx = PixlyClient.parsers().context();
            return ctx.fps() + " FPS  •  " + ctx.pingMs() + "ms  •  " + String.format("%.1f TPS", ctx.estimatedTps());
        }

        @Override
        public int width(Font font, boolean demo) {
            return font.width(line()) + 16;
        }

        @Override
        public int height(Font font, boolean demo) {
            return 18;
        }

        @Override
        public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
            String t = line();
            drawCardFrame(g, x, y, width(font, demo), 18);
            g.text(font, t, x + 8, y + 5, ThemeManager.textMuted(), false);
        }
    }
}
