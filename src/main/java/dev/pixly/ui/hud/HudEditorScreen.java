package dev.pixly.ui.hud;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixly.PixlyClient;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * Interactive blueprint-grid HUD Editor featuring magnetic snapping guides,
 * live corner-anchor badges, drag/resize/nudge controls, and a compact inspector card.
 */
public final class HudEditorScreen extends Screen {
    private static final int SNAP_THRESHOLD = 6;

    private final Screen parent;
    private final boolean restoreMockState;
    private HudElement selected;
    private HudElement dragging;
    private float dragOffsetX;
    private float dragOffsetY;
    private Integer snapLineX;
    private Integer snapLineY;
    private long lastFrameNanos = System.nanoTime();

    public HudEditorScreen(Screen parent) {
        super(Component.literal("Pixly HUD Editor"));
        this.parent = parent;
        this.restoreMockState = PixlyClient.parsers().isMockPreviewActive();
        if (PixlyClient.settings().showDemoDataInEditor.get()) {
            PixlyClient.parsers().setMockPreviewActive(true);
        }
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
        PixlyClient.parsers().setMockPreviewActive(restoreMockState);
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    //? if mc26_4 {
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        drawBackdrop(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        renderEditor(g, g.mouseX(), g.mouseY());
    }
    //?} else {
    /*@Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawBackdrop(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        renderEditor(g, mouseX, mouseY);
    }
    *///?}

    private void drawBackdrop(GuiGraphicsExtractor g) {
        int sw = this.width;
        int sh = this.height;
        g.fillGradient(0, 0, sw, sh,
                ColorUtils.argb(145, 5, 10, 22),
                ColorUtils.argb(175, 4, 8, 18));

        // Subtle blueprint dot grid
        int gridCol = ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.14f);
        for (int x = 16; x < sw; x += 24) {
            for (int y = 16; y < sh; y += 24) {
                g.fill(x, y, x + 1, y + 1, gridCol);
            }
        }
    }

    private void renderEditor(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000f));
        lastFrameNanos = now;

        int sw = this.width;
        int sh = this.height;
        float globalScale = PixlyClient.settings().globalHudScale.floatValue();
        boolean demo = PixlyClient.parsers().isMockPreviewActive();

        // Subtle centered hint pill directly above the centered inspector (zero overlap with any widget!)
        String header = "Drag • Scroll: scale • Shift: free";
        int hw = this.font.width(header) + 20;
        int hx = (sw - hw) / 2;
        int hy = (sh - 142) / 2 - 26;
        PixlyRenderer.drawGlassCard(g, hx, hy, hw, 18, 9, 0.92f, false, false);
        g.text(this.font, header, hx + 10, hy + 5, ThemeManager.textMuted(), false);

        // Snap guides
        if (snapLineX != null) {
            g.fill(snapLineX, 0, snapLineX + 1, sh, ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.72f));
        }
        if (snapLineY != null) {
            g.fill(0, snapLineY, sw, snapLineY + 1, ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.72f));
        }

        // Render all registered HUD elements with editable handles
        for (HudElement elem : PixlyClient.hud().all()) {
            float s = elem.placement().scale * globalScale;
            int w = elem.scaledWidth(this.font, demo, globalScale);
            int h = elem.scaledHeight(this.font, demo, globalScale);
            int x = elem.placement().anchor.resolveX(sw, w, elem.placement().offsetX);
            int y = elem.placement().anchor.resolveY(sh, h, elem.placement().offsetY);
            x = Math.max(2, Math.min(sw - w - 2, x));
            y = Math.max(2, Math.min(sh - h - 2, y));

            boolean isSelected = elem == selected;
            boolean isHovered = PixlyRenderer.isHovered(mouseX, mouseY, x - 2, y - 2, w + 4, h + 4);

            // Render actual element (dimmed if disabled)
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(s, s);
            elem.render(g, this.font, 0, 0, demo, dt);
            g.pose().popMatrix();

            if (!elem.placement().enabled) {
                PixlyRenderer.fillRoundedRect(g, x, y, w, h, ThemeManager.cornerRadius(), ColorUtils.argb(120, 8, 12, 22));
            }

            if (isSelected || isHovered) {
                int outline = isSelected ? ThemeManager.accentLight() : ColorUtils.withAlphaF(ThemeManager.accent(), 0.6f);
                PixlyRenderer.drawRoundedBorder(g, x - 2, y - 2, w + 4, h + 4, ThemeManager.cornerRadius() + 2, outline);
                if (isSelected) {
                    String badge = elem.name() + "  " + elem.placement().anchor.badge() + "  "
                            + String.format(Locale.US, "%.0f%%", elem.placement().scale * 100f);
                    int bw = this.font.width(badge) + 10;
                    int bx, by;
                    if (elem.placement().anchor == HudAnchor.TOP_CENTER) {
                        bx = Math.max(4, Math.min(sw - bw - 4, (sw - bw) / 2));
                        by = y + h + 4;
                    } else {
                        by = y > 18 ? y - 16 : y + h + 4;
                        bx = Math.max(4, Math.min(sw - bw - 4, x));
                    }
                    PixlyRenderer.drawPill(g, this.font, badge, bx, by,
                            ColorUtils.withAlphaF(ThemeManager.bgDeep(), 0.95f),
                            ThemeManager.accent(),
                            ThemeManager.accentLight());
                }
            }
        }

        // Right-side compact inspector popover for the selected overlay
        if (selected != null) {
            renderInspector(g, sw, sh, mouseX, mouseY);
        }

        // Bottom floating dock
        renderDock(g, sw, sh, mouseX, mouseY);

        ToastManager.render(g, this.font, sw, sh);
    }

    private void renderInspector(GuiGraphicsExtractor g, int sw, int sh, int mouseX, int mouseY) {
        int iw = 156;
        int ih = 142;
        // Center horizontally & vertically so all 4 corner widgets + top island remain 100% unobstructed!
        int ix = (sw - iw) / 2;
        int iy = (sh - ih) / 2;
        PixlyRenderer.drawGlassCard(g, ix, iy, iw, ih, 10, 0.96f, true, true);

        PixlyRenderer.textBold(g, this.font, PixlyRenderer.trimToWidth(this.font, selected.name(), iw - 20),
                ix + 10, iy + 9, ThemeManager.textPrimary(), false);
        PixlyRenderer.drawDivider(g, ix + 10, iy + 22, iw - 20, ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.55f));

        HudPlacement p = selected.placement();
        int ry = iy + 29;
        drawMiniRowButton(g, ix + 10, ry, iw - 20, 18, "Visible", p.enabled ? "ON" : "OFF",
                p.enabled ? ThemeManager.positive() : ThemeManager.negative(), mouseX, mouseY);
        ry += 22;
        drawMiniRowButton(g, ix + 10, ry, iw - 20, 18, "Style", p.style.label(), ThemeManager.accentLight(), mouseX, mouseY);
        ry += 22;
        drawMiniRowButton(g, ix + 10, ry, iw - 20, 18, "Anchor", p.anchor.badge(), ThemeManager.accentLight(), mouseX, mouseY);
        ry += 22;
        drawMiniRowButton(g, ix + 10, ry, iw - 20, 18, "Scale", String.format(Locale.US, "%.2fx", p.scale), ThemeManager.textPrimary(), mouseX, mouseY);
        ry += 22;
        drawMiniRowButton(g, ix + 10, ry, iw - 20, 18, "Opacity", String.format(Locale.US, "%.0f%%", p.opacity * 100f), ThemeManager.textPrimary(), mouseX, mouseY);
    }

    private void drawMiniRowButton(
            GuiGraphicsExtractor g, int x, int y, int w, int h,
            String label, String value, int valueColor, int mx, int my
    ) {
        boolean hover = PixlyRenderer.isHovered(mx, my, x, y, w, h);
        PixlyRenderer.fillRoundedRect(g, x, y, w, h, 5,
                hover ? ColorUtils.withAlphaF(ThemeManager.accent(), 0.20f) : ColorUtils.argb(80, 10, 16, 30));
        PixlyRenderer.drawRoundedBorder(g, x, y, w, h, 5,
                hover ? ColorUtils.withAlphaF(ThemeManager.accent(), 0.65f) : ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.35f));
        g.text(this.font, label, x + 7, y + 5, ThemeManager.textMuted(), false);
        PixlyRenderer.textRight(g, this.font, value, x + w - 7, y + 5, valueColor, false);
    }

    private void renderDock(GuiGraphicsExtractor g, int sw, int sh, int mouseX, int mouseY) {
        String[] labels = {
                PixlyClient.parsers().isMockPreviewActive() ? "Demo: ON" : "Demo: OFF",
                "Reset",
                "Config",
                "Done"
        };
        int btnW = 54;
        int gap = 5;
        int totalW = labels.length * btnW + (labels.length - 1) * gap + 12;
        int dx = (sw - totalW) / 2;
        int dy = sh - 34;

        PixlyRenderer.drawGlassCard(g, dx, dy, totalW, 26, 13, 0.96f, true, false);
        int bx = dx + 6;
        for (int i = 0; i < labels.length; i++) {
            boolean primary = (i == 3);
            boolean hover = PixlyRenderer.isHovered(mouseX, mouseY, bx, dy + 4, btnW, 18);
            int bg = primary
                    ? (hover ? ColorUtils.brighten(ThemeManager.accent(), 0.12f) : ThemeManager.accent())
                    : (hover ? ColorUtils.withAlphaF(ThemeManager.accent(), 0.25f) : ColorUtils.argb(90, 14, 22, 40));
            PixlyRenderer.fillRoundedRect(g, bx, dy + 4, btnW, 18, 9, bg);
            int tw = this.font.width(labels[i]);
            g.text(this.font, labels[i], bx + (btnW - tw) / 2, dy + 9,
                    primary ? 0xFFFFFFFF : ThemeManager.textPrimary(), false);
            bx += btnW + gap;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int sw = this.width;
        int sh = this.height;

        // Check bottom dock clicks
        int btnW = 54;
        int gap = 5;
        int totalW = 4 * btnW + 3 * gap + 12;
        int dx = (sw - totalW) / 2;
        int dy = sh - 34;
        if (my >= dy + 4 && my <= dy + 22 && mx >= dx + 6 && mx <= dx + totalW - 6) {
            int idx = (int) ((mx - (dx + 6)) / (btnW + gap));
            switch (idx) {
                case 0 -> {
                    boolean next = !PixlyClient.parsers().isMockPreviewActive();
                    PixlyClient.parsers().setMockPreviewActive(next);
                    ToastManager.push(next ? "Sample SkyBlock data enabled" : "Live data mode", ToastManager.Kind.INFO);
                }
                case 1 -> {
                    PixlyClient.hud().resetAll();
                    ToastManager.push("All HUD layouts reset", ToastManager.Kind.SUCCESS);
                }
                case 2 -> {
                    PixlyClient.hud().save();
                    PixlyClient.parsers().setMockPreviewActive(restoreMockState);
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new PixlyConfigScreen(parent));
                    }
                }
                case 3 -> onClose();
            }
            return true;
        }

        // Check right inspector clicks
        if (selected != null) {
            int iw = 156;
            int ih = 142;
            int ix = (sw - iw) / 2;
            int iy = (sh - ih) / 2;
            if (PixlyRenderer.isHovered(mx, my, ix, iy, iw, ih)) {
                int ry = iy + 29;
                HudPlacement p = selected.placement();
                if (PixlyRenderer.isHovered(mx, my, ix + 10, ry, iw - 20, 18)) {
                    p.enabled = !p.enabled;
                } else if (PixlyRenderer.isHovered(mx, my, ix + 10, ry + 22, iw - 20, 18)) {
                    p.style = p.style.next();
                } else if (PixlyRenderer.isHovered(mx, my, ix + 10, ry + 44, iw - 20, 18)) {
                    p.anchor = p.anchor.next();
                } else if (PixlyRenderer.isHovered(mx, my, ix + 10, ry + 66, iw - 20, 18)) {
                    p.scale = p.scale >= 1.55f ? 0.65f : Math.round((p.scale + 0.10f) * 100f) / 100f;
                } else if (PixlyRenderer.isHovered(mx, my, ix + 10, ry + 88, iw - 20, 18)) {
                    p.opacity = p.opacity <= 0.45f ? 1.0f : Math.round((p.opacity - 0.10f) * 100f) / 100f;
                }
                PixlyClient.hud().save();
                return true;
            }
        }

        // Check HUD element drag selection (reverse order for top-most hit)
        float globalScale = PixlyClient.settings().globalHudScale.floatValue();
        boolean demo = PixlyClient.parsers().isMockPreviewActive();
        List<HudElement> all = PixlyClient.hud().all();
        for (int i = all.size() - 1; i >= 0; i--) {
            HudElement elem = all.get(i);
            int w = elem.scaledWidth(this.font, demo, globalScale);
            int h = elem.scaledHeight(this.font, demo, globalScale);
            int x = elem.placement().anchor.resolveX(sw, w, elem.placement().offsetX);
            int y = elem.placement().anchor.resolveY(sh, h, elem.placement().offsetY);
            x = Math.max(2, Math.min(sw - w - 2, x));
            y = Math.max(2, Math.min(sh - h - 2, y));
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
        boolean demo = PixlyClient.parsers().isMockPreviewActive();
        int w = dragging.scaledWidth(this.font, demo, globalScale);
        int h = dragging.scaledHeight(this.font, demo, globalScale);

        float targetX = (float) event.x() - dragOffsetX;
        float targetY = (float) event.y() - dragOffsetY;
        snapLineX = null;
        snapLineY = null;

        boolean bypassSnap = (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
        if (!bypassSnap) {
            float centerX = sw * 0.5f;
            float centerY = sh * 0.5f;
            if (Math.abs((targetX + w * 0.5f) - centerX) <= SNAP_THRESHOLD) {
                targetX = centerX - w * 0.5f;
                snapLineX = Math.round(centerX);
            } else if (Math.abs(targetX - 10) <= SNAP_THRESHOLD) {
                targetX = 10;
                snapLineX = 10;
            } else if (Math.abs((targetX + w) - (sw - 10)) <= SNAP_THRESHOLD) {
                targetX = sw - 10 - w;
                snapLineX = sw - 10;
            }
            if (Math.abs((targetY + h * 0.5f) - centerY) <= SNAP_THRESHOLD) {
                targetY = centerY - h * 0.5f;
                snapLineY = Math.round(centerY);
            } else if (Math.abs(targetY - 8) <= SNAP_THRESHOLD) {
                targetY = 8;
                snapLineY = 8;
            } else if (Math.abs((targetY + h) - (sh - 10)) <= SNAP_THRESHOLD) {
                targetY = sh - 10 - h;
                snapLineY = sh - 10;
            }
        }

        targetX = Math.max(2, Math.min(sw - w - 2, targetX));
        targetY = Math.max(2, Math.min(sh - h - 2, targetY));

        HudPlacement p = dragging.placement();
        p.offsetX = p.anchor.toOffsetX(sw, w, targetX);
        p.offsetY = p.anchor.toOffsetY(sh, h, targetY);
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
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (selected != null) {
            int step = (event.modifiers() & InputConstants.MOD_SHIFT) != 0 ? 5 : 1;
            HudPlacement p = selected.placement();
            boolean changed = switch (key) {
                case InputConstants.KEY_LEFT -> { p.offsetX -= (p.anchor == HudAnchor.TOP_RIGHT || p.anchor == HudAnchor.BOTTOM_RIGHT) ? -step : step; yield true; }
                case InputConstants.KEY_RIGHT -> { p.offsetX += (p.anchor == HudAnchor.TOP_RIGHT || p.anchor == HudAnchor.BOTTOM_RIGHT) ? -step : step; yield true; }
                case InputConstants.KEY_UP -> { p.offsetY -= (p.anchor == HudAnchor.BOTTOM_LEFT || p.anchor == HudAnchor.BOTTOM_CENTER || p.anchor == HudAnchor.BOTTOM_RIGHT) ? -step : step; yield true; }
                case InputConstants.KEY_DOWN -> { p.offsetY += (p.anchor == HudAnchor.BOTTOM_LEFT || p.anchor == HudAnchor.BOTTOM_CENTER || p.anchor == HudAnchor.BOTTOM_RIGHT) ? -step : step; yield true; }
                default -> false;
            };
            if (changed) {
                PixlyClient.hud().save();
                return true;
            }
        }
        return super.keyPressed(event);
    }
}
