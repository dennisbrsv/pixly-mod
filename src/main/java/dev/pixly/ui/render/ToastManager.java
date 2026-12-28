package dev.pixly.ui.render;

import dev.pixly.core.util.ColorUtils;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Simple flat notification toasts rendered at the bottom of the screen.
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
        push(message, kind, 2.5);
    }

    public static void push(String message, Kind kind, double durationSeconds) {
        synchronized (TOASTS) {
            TOASTS.add(new ToastEntry(message, kind, PixlyRenderer.nowSeconds(), durationSeconds));
            while (TOASTS.size() > 3) {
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
                float alpha = age > t.durationSec - 0.3 ? (float) ((t.durationSec - age) / 0.3) : 1f;
                int tw = font.width(t.message) + 20;
                int th = 20;
                int x = (screenW - tw) / 2;
                int y = screenH - 32 - idx * 24;

                int accent = switch (t.kind) {
                    case SUCCESS -> ThemeManager.positive();
                    case WARNING -> ThemeManager.warning();
                    case ERROR -> ThemeManager.negative();
                    case INFO -> ThemeManager.accent();
                };

                PixlyRenderer.drawPanel(
                        g, x, y, tw, th, 4,
                        ColorUtils.withAlphaF(ThemeManager.surface(), 0.96f * alpha),
                        ColorUtils.withAlphaF(ThemeManager.borderBright(), alpha)
                );
                g.fill(x + 1, y + 4, x + 3, y + th - 4, ColorUtils.withAlphaF(accent, alpha));
                g.text(font, t.message, x + 10, y + 6, ColorUtils.withAlphaF(ThemeManager.textPrimary(), alpha), false);
                idx++;
            }
        }
    }

    private record ToastEntry(String message, Kind kind, double startSec, double durationSec) {
    }
}
