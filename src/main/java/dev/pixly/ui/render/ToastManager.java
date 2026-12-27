package dev.pixly.ui.render;

import dev.pixly.core.util.AnimationUtils;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Spring-animated floating notification toasts rendered inside screens and HUD.
 */
public final class ToastManager {
    public enum Kind {
        INFO,
        SUCCESS,
        WARNING,
        ERROR
    }

    private static final List<ToastEntry> TOASTS = new ArrayList<>();

    private ToastManager() {
    }

    public static void push(String message, Kind kind) {
        push(message, kind, 2.4);
    }

    public static void push(String message, Kind kind, double durationSeconds) {
        synchronized (TOASTS) {
            TOASTS.add(new ToastEntry(message, kind, PixlyRenderer.nowSeconds(), durationSeconds));
            while (TOASTS.size() > 4) {
                TOASTS.removeFirst();
            }
        }
    }

    public static void render(GuiGraphicsExtractor g, Font font, int screenW, int screenH) {
        double now = PixlyRenderer.nowSeconds();
        synchronized (TOASTS) {
            if (TOASTS.isEmpty()) {
                return;
            }
            Iterator<ToastEntry> it = TOASTS.iterator();
            int idx = 0;
            while (it.hasNext()) {
                ToastEntry t = it.next();
                double age = now - t.startSec;
                if (age >= t.durationSec) {
                    it.remove();
                    continue;
                }
                float in = AnimationUtils.easeOutBack((float) Math.min(1.0, age / 0.25));
                float out = age > t.durationSec - 0.35 ? (float) ((t.durationSec - age) / 0.35) : 1f;
                float alpha = ColorUtils.clampF(Math.min((float) (age / 0.15), out));

                int tw = font.width(t.message) + 26;
                int th = 22;
                int x = (screenW - tw) / 2;
                int targetY = screenH - 36 - idx * 28;
                int y = Math.round(targetY + (1f - in) * 18f);

                int accent = switch (t.kind) {
                    case SUCCESS -> ThemeManager.positive();
                    case WARNING -> ThemeManager.warning();
                    case ERROR -> ThemeManager.negative();
                    case INFO -> ThemeManager.accent();
                };

                PixlyRenderer.fillRoundedRect(g, x, y, tw, th, 11,
                        ColorUtils.withAlphaF(ThemeManager.surfaceElevated(), 0.94f * alpha));
                PixlyRenderer.drawRoundedBorder(g, x, y, tw, th, 11,
                        ColorUtils.withAlphaF(accent, 0.72f * alpha));
                PixlyRenderer.drawStatusDot(g, x + 11, y + th / 2, 2, ColorUtils.withAlphaF(accent, alpha), false);
                g.text(font, t.message, x + 19, y + 7, ColorUtils.withAlphaF(ThemeManager.textPrimary(), alpha), false);
                idx++;
            }
        }
    }

    private record ToastEntry(String message, Kind kind, double startSec, double durationSec) {
    }
}
