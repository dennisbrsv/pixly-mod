package dev.pixly.ui.hud;

import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Reusable single-line flat HUD overlay eliminating duplicated boilerplate across modules.
 */
public final class TextLineHudElement extends HudElement {
    private final Supplier<String> textSupplier;
    private final BooleanSupplier visibilityPredicate;
    private final IntSupplier colorSupplier;

    public TextLineHudElement(
            String id,
            String name,
            String description,
            HudPlacement defaultPlacement,
            Supplier<String> textSupplier,
            BooleanSupplier visibilityPredicate,
            IntSupplier colorSupplier
    ) {
        super(id, name, description, defaultPlacement);
        this.textSupplier = textSupplier;
        this.visibilityPredicate = visibilityPredicate;
        this.colorSupplier = colorSupplier;
    }

    public TextLineHudElement(
            String id,
            String name,
            String description,
            HudPlacement defaultPlacement,
            Supplier<String> textSupplier,
            BooleanSupplier visibilityPredicate
    ) {
        this(id, name, description, defaultPlacement, textSupplier, visibilityPredicate, ThemeManager::textPrimary);
    }

    @Override
    public boolean isVisibleInGame() {
        return super.isVisibleInGame() && visibilityPredicate.getAsBoolean();
    }

    @Override
    public int width(Font font, boolean demo) {
        String text = safeText();
        return Math.max(96, font.width(text) + 16);
    }

    @Override
    public int height(Font font, boolean demo) {
        return 18;
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
        String text = safeText();
        if (text.isEmpty()) {
            return;
        }
        drawCardFrame(g, x, y, width(font, demo), 18);
        g.text(font, text, x + 8, y + 5, colorSupplier.getAsInt(), false);
    }

    private String safeText() {
        String s = textSupplier.get();
        return s == null ? "" : s;
    }
}
