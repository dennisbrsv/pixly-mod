package dev.pixly.ui.hud;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixly.PixlyClient;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * Simple drag-and-drop overlay position editor with snapping guides.
 */
public final class HudEditorScreen extends Screen {
    private static final int SNAP_THRESHOLD = 6;

    private final Screen parent;
    private HudElement selected;
    private HudElement dragging;
    private float dragOffsetX;
    private float dragOffsetY;
    private Integer snapLineX;
    private Integer snapLineY;
    private long lastFrameNanos = System.nanoTime();

    public HudEditorScreen(Screen parent) {
        super(Component.literal("HUD Editor"));
        this.parent = parent;
        List<HudElement> all = PixlyClient.hud().all();
        if (!all.isEmpty()) {
            this.selected = all.getFirst();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        PixlyClient.hud().save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    //? if mc26_4 {
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, ThemeManager.isLight() ? 0xB8F2F4F7 : 0xB80E1014);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        renderEditor(g, g.mouseX(), g.mouseY());
    }
    //?} else {
    /*@Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, ThemeManager.isLight() ? 0xB8F2F4F7 : 0xB80E1014);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        renderEditor(g, mouseX, mouseY);
    }
    *///?}

    private void renderEditor(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000f));
        lastFrameNanos = now;

        int sw = this.width;
        int sh = this.height;

        if (snapLineX != null) {
            g.fill(snapLineX, 0, snapLineX + 1, sh, ThemeManager.accent());
        }
        if (snapLineY != null) {
            g.fill(0, snapLineY, sw, snapLineY + 1, ThemeManager.accent());
        }

        List<HudElement> all = PixlyClient.hud().all();
        if (all.isEmpty()) {
            int pw = 290;
            int ph = 52;
            int px = (sw - pw) / 2;
            int py = (sh - ph) / 2;
            PixlyRenderer.drawPanel(g, px, py, pw, ph, 5, ThemeManager.surface(), ThemeManager.border());
            String msg = "No overlays registered yet.";
            g.text(this.font, msg, px + (pw - this.font.width(msg)) / 2, py + 14, ThemeManager.textPrimary(), false);
            String sub = "Feature overlays will appear here.";
            g.text(this.font, sub, px + (pw - this.font.width(sub)) / 2, py + 29, ThemeManager.textDim(), false);
        } else {
            float globalScale = PixlyClient.settings().globalHudScale.floatValue();
            for (HudElement elem : all) {
                float s = elem.placement().scale * globalScale;
                int w = elem.scaledWidth(this.font, false, globalScale);
                int h = elem.scaledHeight(this.font, false, globalScale);
                int x = Math.max(2, Math.min(sw - w - 2, elem.placement().anchor.resolveX(sw, w, elem.placement().offsetX)));
                int y = Math.max(2, Math.min(sh - h - 2, elem.placement().anchor.resolveY(sh, h, elem.placement().offsetY)));

                g.pose().pushMatrix();
                g.pose().translate(x, y);
                g.pose().scale(s, s);
                elem.render(g, this.font, 0, 0, false, dt);
                g.pose().popMatrix();

                boolean isSel = elem == selected;
                boolean isHov = PixlyRenderer.isHovered(mouseX, mouseY, x - 2, y - 2, w + 4, h + 4);
                if (isSel || isHov) {
                    PixlyRenderer.drawRoundedBorder(g, x - 2, y - 2, w + 4, h + 4, 4,
                            isSel ? ThemeManager.accent() : ThemeManager.borderBright());
                }
            }
        }

        // Bottom bar
        int bw = 54;
        int gap = 6;
        int dockW = 3 * bw + 2 * gap + 12;
        int dx = (sw - dockW) / 2;
        int dy = sh - 34;
        PixlyRenderer.drawPanel(g, dx, dy, dockW, 26, 5, ThemeManager.surface(), ThemeManager.border());
        PixlyRenderer.drawButton(g, this.font, dx + 6, dy + 4, bw, 18, "Reset", false, true, mouseX, mouseY);
        PixlyRenderer.drawButton(g, this.font, dx + 6 + bw + gap, dy + 4, bw, 18, "Config", false, true, mouseX, mouseY);
        PixlyRenderer.drawButton(g, this.font, dx + 6 + (bw + gap) * 2, dy + 4, bw, 18, "Done", true, true, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int sw = this.width;
        int sh = this.height;

        int bw = 54;
        int gap = 6;
        int dockW = 3 * bw + 2 * gap + 12;
        int dx = (sw - dockW) / 2;
        int dy = sh - 34;
        if (my >= dy + 4 && my <= dy + 22 && mx >= dx + 6 && mx <= dx + dockW - 6) {
            int idx = (int) ((mx - (dx + 6)) / (bw + gap));
            switch (idx) {
                case 0 -> PixlyClient.hud().resetAll();
                case 1 -> {
                    PixlyClient.hud().save();
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new PixlyConfigScreen(parent));
                    }
                }
                case 2 -> onClose();
            }
            return true;
        }

        float globalScale = PixlyClient.settings().globalHudScale.floatValue();
        List<HudElement> all = PixlyClient.hud().all();
        for (int i = all.size() - 1; i >= 0; i--) {
            HudElement elem = all.get(i);
            int w = elem.scaledWidth(this.font, false, globalScale);
            int h = elem.scaledHeight(this.font, false, globalScale);
            int x = Math.max(2, Math.min(sw - w - 2, elem.placement().anchor.resolveX(sw, w, elem.placement().offsetX)));
            int y = Math.max(2, Math.min(sh - h - 2, elem.placement().anchor.resolveY(sh, h, elem.placement().offsetY)));
            if (PixlyRenderer.isHovered(mx, my, x - 3, y - 3, w + 6, h + 6)) {
                selected = elem;
                dragging = elem;
                dragOffsetX = (float) (mx - x);
                dragOffsetY = (float) (my - y);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) {
            return super.mouseDragged(event, dx, dy);
        }
        int sw = this.width;
        int sh = this.height;
        float globalScale = PixlyClient.settings().globalHudScale.floatValue();
        int w = dragging.scaledWidth(this.font, false, globalScale);
        int h = dragging.scaledHeight(this.font, false, globalScale);

        float tx = (float) event.x() - dragOffsetX;
        float ty = (float) event.y() - dragOffsetY;
        snapLineX = null;
        snapLineY = null;

        if ((event.modifiers() & InputConstants.MOD_SHIFT) == 0) {
            float cx = sw * 0.5f;
            float cy = sh * 0.5f;
            if (Math.abs((tx + w * 0.5f) - cx) <= SNAP_THRESHOLD) {
                tx = cx - w * 0.5f;
                snapLineX = Math.round(cx);
            }
            if (Math.abs((ty + h * 0.5f) - cy) <= SNAP_THRESHOLD) {
                ty = cy - h * 0.5f;
                snapLineY = Math.round(cy);
            }
        }
        tx = Math.max(2, Math.min(sw - w - 2, tx));
        ty = Math.max(2, Math.min(sh - h - 2, ty));
        HudPlacement p = dragging.placement();
        p.offsetX = p.anchor.toOffsetX(sw, w, tx);
        p.offsetY = p.anchor.toOffsetY(sh, h, ty);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            snapLineX = null;
            snapLineY = null;
            PixlyClient.hud().save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (selected != null && scrollY != 0) {
            HudPlacement p = selected.placement();
            p.scale = Math.max(0.55f, Math.min(1.85f, Math.round((p.scale + (scrollY > 0 ? 0.05f : -0.05f)) * 100f) / 100f));
            PixlyClient.hud().save();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}
