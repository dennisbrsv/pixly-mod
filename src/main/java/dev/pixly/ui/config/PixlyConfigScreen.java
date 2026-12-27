package dev.pixly.ui.config;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixly.PixlyClient;
import dev.pixly.core.config.ActionSetting;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ColorSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.config.EnumSetting;
import dev.pixly.core.config.NumberSetting;
import dev.pixly.core.config.Setting;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.AnimationUtils;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.parser.ParserHub;
import dev.pixly.parser.SkyBlockContext;
import dev.pixly.ui.hud.HudEditorScreen;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.PixlyTheme;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Schema-driven dashboard Config GUI for Pixly.
 * Features a glass sidebar, live cross-category search, interactive theme gallery,
 * real-time HUD preview card, spring-animated controls, inertia scrolling, and floating toasts.
 */
public final class PixlyConfigScreen extends Screen {
    private static final int SIDEBAR_W = 158;
    private static final int HEADER_H = 54;
    private static final int CARD_GAP = 8;

    private final Screen parent;
    private final ConfigManager config;
    private final double openTimeSec;

    private ConfigCategory activeCategory = ConfigCategory.OVERVIEW;
    private String searchQuery = "";
    private boolean searchFocused = false;
    private float scrollTarget = 0f;
    private float scrollOffset = 0f;
    private float maxScroll = 0f;
    private float indicatorY = 0f;
    private long lastFrameNanos = System.nanoTime();

    private final Map<String, Float> toggleAnim = new HashMap<>();
    private final Map<String, Float> hoverAnim = new HashMap<>();
    private final List<ClickZone> clickZones = new ArrayList<>();
    private final List<SliderZone> sliderZones = new ArrayList<>();
    private SliderZone activeSlider = null;
    private String hoveredTooltip = null;

    // Computed frame bounds
    private int panelX, panelY, panelW, panelH;
    private int contentX, contentY, contentW, contentH;

    public PixlyConfigScreen(Screen parent) {
        this(parent, ConfigCategory.OVERVIEW);
    }

    public PixlyConfigScreen(Screen parent, ConfigCategory initialCategory) {
        super(Component.literal("Pixly Settings"));
        this.parent = parent;
        this.config = PixlyClient.config();
        this.activeCategory = initialCategory == null ? ConfigCategory.OVERVIEW : initialCategory;
        this.openTimeSec = PixlyRenderer.nowSeconds();
    }

    public void setActiveCategory(ConfigCategory category) {
        if (category != null) {
            this.activeCategory = category;
            this.scrollTarget = 0f;
            this.scrollOffset = 0f;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (config.isDirty()) {
            config.save();
        }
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
        renderDashboard(g, g.mouseX(), g.mouseY());
    }
    //?} else {
    /*@Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawBackdrop(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        renderDashboard(g, mouseX, mouseY);
    }
    *///?}

    private void drawBackdrop(GuiGraphicsExtractor g) {
        if (PixlyClient.settings().blurBackground.get()) {
            try {
                g.blurBeforeThisStratum();
            } catch (Exception ignored) {
            }
        }
        g.fillGradient(0, 0, this.width, this.height,
                ColorUtils.withAlphaF(ColorUtils.darken(ThemeManager.bgDeep(), 0.25f), 0.72f),
                ColorUtils.withAlphaF(ColorUtils.darken(ThemeManager.bgDeep(), 0.45f), 0.86f));
    }

    private void computeLayout() {
        panelW = Math.min(720, Math.max(460, this.width - 40));
        panelH = Math.min(430, Math.max(290, this.height - 32));
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        contentX = panelX + SIDEBAR_W + 14;
        contentY = panelY + HEADER_H + 6;
        contentW = panelW - SIDEBAR_W - 28;
        contentH = panelH - HEADER_H - 18;
    }

    private void renderDashboard(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000f));
        lastFrameNanos = now;

        computeLayout();
        clickZones.clear();
        sliderZones.clear();
        hoveredTooltip = null;

        float animSpeed = ThemeManager.animationSpeed();
        float openProgress = AnimationUtils.easeOutQuint((float) Math.min(1.0, (PixlyRenderer.nowSeconds() - openTimeSec) / (0.28 / animSpeed)));
        scrollOffset = AnimationUtils.approach(scrollOffset, scrollTarget, 14f * animSpeed, dt);

        // Soft ambient glow behind the dashboard window
        if (ThemeManager.glowIntensity() > 0.05f) {
            PixlyRenderer.drawSoftShadow(g, panelX + 60, panelY - 4, panelW - 120, 26, 20, 18,
                    ColorUtils.withAlphaF(ThemeManager.accent(), 0.22f * ThemeManager.glowIntensity() * openProgress));
        }

        float scale = 0.96f + 0.04f * openProgress;
        int midX = panelX + panelW / 2;
        int midY = panelY + panelH / 2;
        g.pose().pushMatrix();
        g.pose().translate(midX, midY);
        g.pose().scale(scale, scale);
        g.pose().translate(-midX, -midY);

        // Outer glass shell
        int shellR = Math.max(10, ThemeManager.cornerRadius() + 4);
        PixlyRenderer.drawSoftShadow(g, panelX, panelY, panelW, panelH, shellR, 14, ColorUtils.argb(170, 2, 5, 14));
        PixlyRenderer.fillRoundedGradient(g, panelX, panelY, panelW, panelH, shellR,
                ColorUtils.withAlphaF(ThemeManager.bgDeep(), 0.92f),
                ColorUtils.withAlphaF(ColorUtils.darken(ThemeManager.bgDeep(), 0.16f), 0.96f));
        PixlyRenderer.drawRoundedBorder(g, panelX, panelY, panelW, panelH, shellR,
                ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.65f));
        // Subtle top glass rim
        g.fill(panelX + shellR, panelY + 1, panelX + panelW - shellR, panelY + 2, ColorUtils.argb(45, 225, 240, 255));

        renderSidebar(g, mouseX, mouseY, dt);
        renderHeader(g, mouseX, mouseY);
        renderContentViewport(g, mouseX, mouseY, dt);

        g.pose().popMatrix();

        // Floating tooltip
        if (hoveredTooltip != null && !hoveredTooltip.isEmpty()) {
            renderTooltip(g, hoveredTooltip, mouseX, mouseY);
        }

        ToastManager.render(g, this.font, this.width, this.height);
    }

    private void renderSidebar(GuiGraphicsExtractor g, int mouseX, int mouseY, float dt) {
        int sx = panelX;
        int sy = panelY;
        int shellR = Math.max(10, ThemeManager.cornerRadius() + 4);

        // Slightly deeper translucent sidebar rail
        PixlyRenderer.fillRoundedGradient(g, sx + 1, sy + 1, SIDEBAR_W - 1, panelH - 2, shellR - 1,
                ColorUtils.withAlphaF(ColorUtils.darken(ThemeManager.bgDeep(), 0.18f), 0.88f),
                ColorUtils.withAlphaF(ColorUtils.darken(ThemeManager.bgDeep(), 0.30f), 0.94f));
        g.fill(sx + SIDEBAR_W, sy + 12, sx + SIDEBAR_W + 1, sy + panelH - 12,
                ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.40f));

        // Brand Header
        PixlyRenderer.drawBrandBadge(g, sx + 14, sy + 14, 24);
        PixlyRenderer.drawScaledBoldText(g, this.font, "PIXLY", sx + 45, sy + 15, 1.15f, ThemeManager.textPrimary(), false);
        g.text(this.font, "SkyBlock  v1.0", sx + 45, sy + 28, ThemeManager.accentLight(), false);

        // Search input pill
        int searchX = sx + 12;
        int searchY = sy + 49;
        int searchW = SIDEBAR_W - 24;
        int searchH = 22;
        boolean searchHover = PixlyRenderer.isHovered(mouseX, mouseY, searchX, searchY, searchW, searchH);
        PixlyRenderer.fillRoundedRect(g, searchX, searchY, searchW, searchH, 7,
                ColorUtils.withAlphaF(ThemeManager.surface(), searchFocused ? 0.98f : 0.72f));
        PixlyRenderer.drawRoundedBorder(g, searchX, searchY, searchW, searchH, 7,
                searchFocused ? ThemeManager.accent()
                        : (searchHover ? ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.9f) : ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.45f)));

        g.text(this.font, "⌕", searchX + 7, searchY + 7, searchFocused ? ThemeManager.accentLight() : ThemeManager.textDim(), false);
        String displaySearch = searchQuery.isEmpty() ? "Search settings…" : searchQuery;
        boolean cursorOn = searchFocused && ((int) (PixlyRenderer.nowSeconds() * 2) % 2 == 0);
        int textCol = searchQuery.isEmpty() ? ThemeManager.textDim() : ThemeManager.textPrimary();
        String clipped = PixlyRenderer.trimToWidth(this.font, displaySearch, searchW - 32);
        g.text(this.font, clipped + (cursorOn ? "|" : ""), searchX + 18, searchY + 7, textCol, false);

        if (!searchQuery.isEmpty()) {
            int clearX = searchX + searchW - 15;
            g.text(this.font, "×", clearX, searchY + 7, ThemeManager.textMuted(), false);
            clickZones.add(new ClickZone(clearX - 3, searchY, 18, searchH, () -> {
                searchQuery = "";
                scrollTarget = 0f;
            }));
        } else {
            clickZones.add(new ClickZone(searchX, searchY, searchW, searchH, () -> searchFocused = true));
        }

        // Section label
        g.text(this.font, "NAVIGATION", sx + 14, sy + 82, ThemeManager.textDim(), false);

        // Nav Tabs
        ConfigCategory[] cats = ConfigCategory.values();
        int navStartY = sy + 95;
        int navStep = 28;
        float targetIndY = navStartY + activeCategory.ordinal() * navStep;
        if (indicatorY == 0f) {
            indicatorY = targetIndY;
        }
        indicatorY = AnimationUtils.approach(indicatorY, targetIndY, 18f * ThemeManager.animationSpeed(), dt);

        if (searchQuery.isBlank()) {
            PixlyRenderer.fillRoundedRect(g, sx + 10, Math.round(indicatorY), SIDEBAR_W - 20, 24, 7,
                    ColorUtils.withAlphaF(ThemeManager.accent(), 0.16f));
            PixlyRenderer.drawRoundedBorder(g, sx + 10, Math.round(indicatorY), SIDEBAR_W - 20, 24, 7,
                    ColorUtils.withAlphaF(ThemeManager.accent(), 0.48f));
            PixlyRenderer.fillRoundedRect(g, sx + 10, Math.round(indicatorY) + 5, 2, 14, 1, ThemeManager.accentLight());
        }

        for (int i = 0; i < cats.length; i++) {
            ConfigCategory cat = cats[i];
            int ty = navStartY + i * navStep;
            boolean active = searchQuery.isBlank() && cat == activeCategory;
            boolean hover = PixlyRenderer.isHovered(mouseX, mouseY, sx + 10, ty, SIDEBAR_W - 20, 24);
            if (!active && hover) {
                PixlyRenderer.fillRoundedRect(g, sx + 10, ty, SIDEBAR_W - 20, 24, 7,
                        ColorUtils.withAlphaF(ThemeManager.surfaceElevated(), 0.55f));
            }
            int iconCol = active ? ThemeManager.accentLight() : (hover ? ThemeManager.textPrimary() : ThemeManager.textMuted());
            int lblCol = active ? ThemeManager.textPrimary() : (hover ? ThemeManager.textPrimary() : ThemeManager.textMuted());
            PixlyRenderer.drawCategoryIcon(g, i, sx + 18, ty + 8, iconCol);
            g.text(this.font, cat.title(), sx + 34, ty + 8, lblCol, false);

            long modCount = config.byCategory(cat).stream().filter(s -> !(s instanceof ActionSetting) && !s.isDefault()).count();
            if (modCount > 0) {
                String badge = String.valueOf(modCount);
                int bw = this.font.width(badge) + 8;
                PixlyRenderer.fillRoundedRect(g, sx + SIDEBAR_W - 14 - bw, ty + 6, bw, 12, 6,
                        ColorUtils.withAlphaF(ThemeManager.accent(), 0.25f));
                g.text(this.font, badge, sx + SIDEBAR_W - 10 - bw, ty + 8, ThemeManager.accentLight(), false);
            }

            clickZones.add(new ClickZone(sx + 10, ty, SIDEBAR_W - 20, 24, () -> {
                searchFocused = false;
                searchQuery = "";
                activeCategory = cat;
                scrollTarget = 0f;
            }));
        }

        // Bottom quick theme swatch dock
        int footerY = sy + panelH - 52;
        PixlyRenderer.drawDivider(g, sx + 12, footerY, SIDEBAR_W - 24, ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.35f));
        g.text(this.font, "THEME", sx + 14, footerY + 8, ThemeManager.textDim(), false);
        PixlyTheme currentTheme = PixlyClient.settings().theme.get();
        String themeShort = currentTheme == PixlyTheme.AZURE ? "Azure" : currentTheme.displayName.split(" ")[0];
        PixlyRenderer.textRight(g, this.font, themeShort,
                sx + SIDEBAR_W - 14, footerY + 8, ThemeManager.accentLight(), false);

        PixlyTheme[] themes = PixlyTheme.values();
        int swX = sx + 14;
        int swY = footerY + 23;
        for (PixlyTheme t : themes) {
            boolean cur = PixlyClient.settings().theme.get() == t;
            boolean hov = PixlyRenderer.isHovered(mouseX, mouseY, swX - 1, swY - 1, 20, 20);
            if (cur || hov) {
                PixlyRenderer.drawRoundedBorder(g, swX - 2, swY - 2, 20, 20, 7,
                        cur ? t.accentLight : ColorUtils.withAlphaF(t.accent, 0.55f));
            }
            PixlyRenderer.fillRoundedGradient(g, swX, swY, 16, 16, 5, t.accentLight, ColorUtils.darken(t.accent, 0.25f));
            clickZones.add(new ClickZone(swX - 2, swY - 2, 20, 20, () -> {
                PixlyClient.settings().theme.set(t);
                PixlyClient.settings().useCustomAccent.set(false);
                PixlyClient.syncRuntimeSettings();
                config.markDirty();
                ToastManager.push("Theme: " + t.displayName, ToastManager.Kind.INFO, 1.8);
            }));
            swX += 27;
        }
    }

    private void renderHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int hx = panelX + SIDEBAR_W + 14;
        int hy = panelY + 12;
        int hw = panelW - SIDEBAR_W - 28;

        boolean searching = !searchQuery.isBlank();
        String title = searching ? "Search Results" : activeCategory.title();
        String subtitle = searching
                ? config.search(searchQuery).size() + " matching settings for \"" + searchQuery + "\""
                : activeCategory.subtitle();

        PixlyRenderer.drawScaledBoldText(g, this.font, title, hx, hy + 2, 1.25f, ThemeManager.textPrimary(), false);
        g.text(this.font, PixlyRenderer.trimToWidth(this.font, subtitle, hw - 190), hx, hy + 19, ThemeManager.textMuted(), false);

        // Top-right action buttons
        int bx = hx + hw;
        bx = drawHeaderButton(g, bx, hy + 5, "Save", true, config.isDirty(), mouseX, mouseY, () -> {
            config.save();
            ToastManager.push("Settings saved to disk", ToastManager.Kind.SUCCESS);
        });
        bx -= 6;
        bx = drawHeaderButton(g, bx, hy + 5, "Reset", false, false, mouseX, mouseY, () -> {
            config.resetCategory(activeCategory);
            PixlyClient.syncRuntimeSettings();
            ToastManager.push("Reset " + activeCategory.title() + " defaults", ToastManager.Kind.INFO);
        });
        bx -= 6;
        drawHeaderButton(g, bx, hy + 5, "Edit HUD", false, false, mouseX, mouseY, () -> {
            config.save();
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new HudEditorScreen(this));
            }
        });

        PixlyRenderer.drawDivider(g, hx, panelY + HEADER_H - 2, hw, ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.42f));
    }

    private int drawHeaderButton(
            GuiGraphicsExtractor g, int rightX, int y, String label,
            boolean primary, boolean glowDot, int mx, int my, Runnable action
    ) {
        int bw = this.font.width(label) + (glowDot ? 24 : 18);
        int bh = 22;
        int x = rightX - bw;
        boolean hover = PixlyRenderer.isHovered(mx, my, x, y, bw, bh);

        if (primary) {
            int top = hover ? ColorUtils.brighten(ThemeManager.accent(), 0.14f) : ThemeManager.accent();
            int bot = ColorUtils.darken(ThemeManager.accent(), 0.22f);
            PixlyRenderer.fillRoundedGradient(g, x, y, bw, bh, 7, top, bot);
            PixlyRenderer.drawRoundedBorder(g, x, y, bw, bh, 7, ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.7f));
        } else {
            PixlyRenderer.fillRoundedRect(g, x, y, bw, bh, 7,
                    hover ? ColorUtils.withAlphaF(ThemeManager.accent(), 0.20f) : ColorUtils.withAlphaF(ThemeManager.surfaceElevated(), 0.85f));
            PixlyRenderer.drawRoundedBorder(g, x, y, bw, bh, 7,
                    hover ? ColorUtils.withAlphaF(ThemeManager.accent(), 0.65f) : ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.5f));
        }

        int tx = x + (glowDot ? 15 : 9);
        if (glowDot) {
            PixlyRenderer.drawStatusDot(g, x + 8, y + bh / 2, 2, ThemeManager.warning(), true);
        }
        g.text(this.font, label, tx, y + 7, primary ? 0xFFFFFFFF : ThemeManager.textPrimary(), false);
        clickZones.add(new ClickZone(x, y, bw, bh, action));
        return x;
    }

    private void renderContentViewport(GuiGraphicsExtractor g, int mouseX, int mouseY, float dt) {
        g.enableScissor(contentX - 4, contentY, contentX + contentW + 6, contentY + contentH);

        int y = contentY - Math.round(scrollOffset);
        int contentStartY = y;

        if (!searchQuery.isBlank()) {
            List<Setting<?>> matches = config.search(searchQuery);
            if (matches.isEmpty()) {
                PixlyRenderer.drawGlassCard(g, contentX, y + 12, contentW, 56, 10, 0.85f, false, false);
                PixlyRenderer.textBold(g, this.font, "No matching settings found", contentX + 16, y + 26, ThemeManager.textPrimary(), false);
                g.text(this.font, "Try searching for \"glass\", \"entity\", \"theme\", \"scale\", or \"debug\".",
                        contentX + 16, y + 42, ThemeManager.textMuted(), false);
                y += 80;
            } else {
                y = renderGroupedSettings(g, matches, y, mouseX, mouseY, dt);
            }
        } else {
            switch (activeCategory) {
                case OVERVIEW -> y = renderOverviewPage(g, y, mouseX, mouseY, dt);
                case APPEARANCE -> {
                    y = renderThemeGallery(g, y, mouseX, mouseY);
                    y = renderLivePreviewCard(g, y);
                    y = renderGroupedSettings(g, config.byCategory(ConfigCategory.APPEARANCE), y, mouseX, mouseY, dt);
                }
                default -> y = renderGroupedSettings(g, config.byCategory(activeCategory), y, mouseX, mouseY, dt);
            }
        }

        int totalHeight = (y - contentStartY) + 12;
        maxScroll = Math.max(0f, totalHeight - contentH);
        scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));

        g.disableScissor();

        // Slim rounded scrollbar
        if (maxScroll > 1f) {
            int trackX = contentX + contentW + 3;
            int trackH = contentH - 4;
            PixlyRenderer.fillRoundedRect(g, trackX, contentY + 2, 3, trackH, 1, ColorUtils.argb(70, 120, 150, 200));
            float ratio = (float) contentH / Math.max(1f, totalHeight);
            int thumbH = Math.max(20, Math.round(trackH * ratio));
            int thumbY = contentY + 2 + Math.round((trackH - thumbH) * (scrollOffset / maxScroll));
            PixlyRenderer.fillRoundedRect(g, trackX, thumbY, 3, thumbH, 1, ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.78f));
        }
    }

    private int renderOverviewPage(GuiGraphicsExtractor g, int y, int mouseX, int mouseY, float dt) {
        ParserHub p = PixlyClient.parsers();
        SkyBlockContext ctx = p.context();

        // Hero Banner Card
        int heroH = 68;
        PixlyRenderer.drawGlassCard(g, contentX, y, contentW, heroH, 10, 0.96f, true, true);
        // Subtle seamless top-to-bottom accent tint wash across entire banner
        PixlyRenderer.fillHorizontalGradientRounded(g, contentX + 1, y + 1, contentW - 2, heroH - 2, 9,
                ColorUtils.argb(0, 0, 0, 0),
                ColorUtils.withAlphaF(ThemeManager.accent(), 0.14f));

        PixlyRenderer.drawBrandBadge(g, contentX + 14, y + 13, 40);
        PixlyRenderer.drawScaledBoldText(g, this.font, "Welcome to Pixly", contentX + 66, y + 13, 1.28f, ThemeManager.textPrimary(), false);
        g.text(this.font, PixlyRenderer.trimToWidth(this.font,
                "Modular Fabric framework  •  Official mappings  •  MC 26.2–26.4", contentW - 78),
                contentX + 66, y + 30, ThemeManager.textMuted(), false);

        int pillX = contentX + 66;
        String envLabel = ctx.onSkyBlock() ? "SKYBLOCK LIVE" : (ctx.onHypixel() ? "HYPIXEL" : "OFFLINE / PREVIEW");
        int envCol = ctx.onSkyBlock() ? ThemeManager.positive() : ThemeManager.accent();
        pillX += PixlyRenderer.drawPill(g, this.font, envLabel, pillX, y + 45,
                ColorUtils.withAlphaF(envCol, 0.22f), ColorUtils.withAlphaF(envCol, 0.65f),
                ColorUtils.brighten(envCol, 0.3f)) + 6;
        PixlyRenderer.drawPill(g, this.font, ThemeManager.theme().displayName, pillX, y + 45,
                ColorUtils.withAlphaF(ThemeManager.accent(), 0.18f), ColorUtils.withAlphaF(ThemeManager.accent(), 0.45f),
                ThemeManager.accentLight());
        y += heroH + 9;

        // 4 KPI Metric Cards
        int gap = CARD_GAP;
        int kpiW = (contentW - gap * 3) / 4;
        String[] kpiLabels = {"MODULES", "ENTITIES", "TAB WIDGETS", "SCAN TIME"};
        String[] kpiValues = {
                PixlyClient.modules().enabledCount() + " active",
                String.valueOf(p.entities().size()),
                String.valueOf(p.tabList().widgets().size()),
                String.format(Locale.US, "%.2fms", p.totalTimeMs())
        };
        int[] kpiCols = {ThemeManager.positive(), ThemeManager.accentLight(), 0xFFD8B4FE, 0xFFFCD34D};
        for (int i = 0; i < 4; i++) {
            int kx = contentX + i * (kpiW + gap);
            PixlyRenderer.drawGlassCard(g, kx, y, kpiW, 44, 8, 0.9f, false, false);
            g.text(this.font, kpiLabels[i], kx + 10, y + 8, ThemeManager.textDim(), false);
            PixlyRenderer.drawScaledBoldText(g, this.font, kpiValues[i], kx + 10, y + 21, 1.15f, kpiCols[i], false);
        }
        y += 54;

        // Quick Actions section
        y = renderGroupedSettings(g, config.byCategory(ConfigCategory.OVERVIEW), y, mouseX, mouseY, dt);

        // Registered Modules list
        y = renderSectionHeader(g, "Registered Subsystems", y);
        List<PixlyModule> modules = PixlyClient.modules().all();
        int colW = (contentW - gap) / 2;
        for (int i = 0; i < modules.size(); i++) {
            PixlyModule m = modules.get(i);
            int col = i % 2;
            int mx = contentX + col * (colW + gap);
            int my = y;
            PixlyRenderer.drawGlassCard(g, mx, my, colW, 42, 8, 0.85f, false, false);
            PixlyRenderer.drawStatusDot(g, mx + 12, my + 15, 2, m.isEnabled() ? ThemeManager.positive() : ThemeManager.textDim(), m.isEnabled());
            PixlyRenderer.textBold(g, this.font, m.name(), mx + 20, my + 9, ThemeManager.textPrimary(), false);
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, m.description(), colW - 22),
                    mx + 12, my + 24, ThemeManager.textMuted(), false);
            if (col == 1 || i == modules.size() - 1) {
                y += 42 + gap;
            }
        }
        return y;
    }

    private int renderThemeGallery(GuiGraphicsExtractor g, int y, int mouseX, int mouseY) {
        y = renderSectionHeader(g, "Curated Themes", y);
        PixlyTheme[] themes = PixlyTheme.values();
        int gap = 6;
        int cardW = (contentW - gap * (themes.length - 1)) / themes.length;
        int cardH = 52;
        for (int i = 0; i < themes.length; i++) {
            PixlyTheme t = themes[i];
            int cx = contentX + i * (cardW + gap);
            boolean active = PixlyClient.settings().theme.get() == t;
            boolean hover = PixlyRenderer.isHovered(mouseX, mouseY, cx, y, cardW, cardH);

            PixlyRenderer.fillRoundedGradient(g, cx, y, cardW, cardH, 8, t.surfaceElevated, t.bgDeep);
            PixlyRenderer.drawRoundedBorder(g, cx, y, cardW, cardH, 8,
                    active ? t.accentLight : (hover ? t.accent : t.borderBright));
            // Accent bar preview
            PixlyRenderer.fillHorizontalGradientRounded(g, cx + 8, y + 9, cardW - 16, 8, 4, t.accent, t.accentLight);
            // Tiny fake text bars
            PixlyRenderer.fillRoundedRect(g, cx + 8, y + 23, Math.max(12, cardW - 28), 3, 1, ColorUtils.withAlphaF(t.textPrimary, 0.7f));
            String shortLabel = t == PixlyTheme.AZURE ? "Azure" : t.displayName.split(" ")[0];
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, shortLabel, cardW - 14),
                    cx + 8, y + 34, active ? t.accentLight : t.textMuted, false);

            clickZones.add(new ClickZone(cx, y, cardW, cardH, () -> {
                PixlyClient.settings().theme.set(t);
                PixlyClient.settings().useCustomAccent.set(false);
                PixlyClient.syncRuntimeSettings();
                config.markDirty();
                ToastManager.push("Applied " + t.displayName, ToastManager.Kind.SUCCESS, 1.8);
            }));
        }
        return y + cardH + 10;
    }

    private int renderLivePreviewCard(GuiGraphicsExtractor g, int y) {
        int h = 58;
        PixlyRenderer.fillRoundedGradient(g, contentX, y, contentW, h, 10,
                ColorUtils.argb(140, 12, 24, 46), ColorUtils.argb(170, 6, 14, 28));
        PixlyRenderer.drawRoundedBorder(g, contentX, y, contentW, h, 10,
                ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.4f));
        g.text(this.font, "LIVE PREVIEW", contentX + 12, y + 9, ThemeManager.textDim(), false);

        // Mini glass overlay mock inside preview area
        int px = contentX + 12;
        int py = y + 21;
        int pw = Math.min(220, contentW - 24);
        PixlyRenderer.drawGlassCard(g, px, py, pw, 28, Math.min(12, ThemeManager.cornerRadius()), 1.0f, false, true);
        PixlyRenderer.drawStatusDot(g, px + 11, py + 14, 2, ThemeManager.accent(), true);
        PixlyRenderer.textBold(g, this.font, "Magma Fields", px + 19, py + 5, ThemeManager.textPrimary(), false);
        PixlyRenderer.textRight(g, this.font, "1.24B", px + pw - 10, py + 5, 0xFFFCD34D, false);
        PixlyRenderer.drawProgressBar(g, px + 19, py + 17, pw - 29, 5, 0.78f,
                ThemeManager.accent(), ThemeManager.accentLight(), true);

        // Second miniature badge
        if (contentW > 340) {
            int bx = px + pw + 12;
            int bw = contentW - pw - 36;
            PixlyRenderer.drawGlassCard(g, bx, py, bw, 28, Math.min(12, ThemeManager.cornerRadius()), 1.0f, false, false);
            g.text(this.font, "Glass " + PixlyClient.settings().glassOpacity.formatValue(),
                    bx + 10, py + 5, ThemeManager.textMuted(), false);
            PixlyRenderer.textRight(g, this.font, "R" + ThemeManager.cornerRadius() + "px",
                    bx + bw - 10, py + 5, ThemeManager.accentLight(), false);
            PixlyRenderer.drawProgressBar(g, bx + 10, py + 17, bw - 20, 5,
                    PixlyClient.settings().glowIntensity.floatValue(), 0xFFEF4444, 0xFFFB7185, true);
        }
        return y + h + 8;
    }

    private int renderGroupedSettings(GuiGraphicsExtractor g, List<Setting<?>> list, int y, int mouseX, int mouseY, float dt) {
        Map<String, List<Setting<?>>> grouped = new LinkedHashMap<>();
        for (Setting<?> s : list) {
            if (!s.isVisible()) {
                continue;
            }
            grouped.computeIfAbsent(s.group(), k -> new ArrayList<>()).add(s);
        }
        int colW = (contentW - CARD_GAP) / 2;
        for (Map.Entry<String, List<Setting<?>>> groupEntry : grouped.entrySet()) {
            y = renderSectionHeader(g, groupEntry.getKey(), y);
            List<Setting<?>> items = groupEntry.getValue();
            for (int i = 0; i < items.size(); i++) {
                Setting<?> s = items.get(i);
                int col = i % 2;
                int sx = contentX + col * (colW + CARD_GAP);
                renderSettingCard(g, s, sx, y, colW, 50, mouseX, mouseY, dt);
                if (col == 1 || i == items.size() - 1) {
                    y += 50 + CARD_GAP;
                }
            }
        }
        return y;
    }

    private int renderSectionHeader(GuiGraphicsExtractor g, String title, int y) {
        g.text(this.font, title.toUpperCase(Locale.ROOT), contentX + 2, y + 4, ThemeManager.accentLight(), false);
        int tw = this.font.width(title.toUpperCase(Locale.ROOT));
        PixlyRenderer.drawDivider(g, contentX + tw + 10, y + 8, Math.max(0, contentW - tw - 10),
                ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.35f));
        return y + 18;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void renderSettingCard(
            GuiGraphicsExtractor g, Setting<?> setting, int x, int y, int w, int h,
            int mouseX, int mouseY, float dt
    ) {
        boolean hover = PixlyRenderer.isHovered(mouseX, mouseY, x, y, w, h)
                && mouseY >= contentY && mouseY <= contentY + contentH;
        float hov = hoverAnim.getOrDefault(setting.key(), 0f);
        hov = AnimationUtils.approach(hov, hover ? 1f : 0f, 16f * ThemeManager.animationSpeed(), dt);
        hoverAnim.put(setting.key(), hov);

        if (hover) {
            hoveredTooltip = setting.description();
        }

        PixlyRenderer.drawGlassCard(g, x, y, w, h, Math.min(10, ThemeManager.cornerRadius()), 0.90f, hov > 0.35f, false);
        if (hov > 0.05f) {
            PixlyRenderer.drawRoundedBorder(g, x, y, w, h, Math.min(10, ThemeManager.cornerRadius()),
                    ColorUtils.withAlphaF(ThemeManager.accent(), 0.55f * hov));
            PixlyRenderer.fillRoundedRect(g, x + 1, y + 9, 2, h - 18, 1,
                    ColorUtils.withAlphaF(ThemeManager.accentLight(), hov));
        }

        // Modified indicator dot
        if (!(setting instanceof ActionSetting) && !setting.isDefault()) {
            PixlyRenderer.fillRoundedRect(g, x + w - 9, y + 7, 4, 4, 2, ThemeManager.accentLight());
        }

        // Title & description (full inner width — controls sit cleanly on the bottom row!)
        int titleReserve = (!(setting instanceof ActionSetting) && !setting.isDefault()) ? 28 : 20;
        String title = PixlyRenderer.trimToWidth(this.font, setting.label(), w - titleReserve);
        PixlyRenderer.textBold(g, this.font, title, x + 11, y + 7, ThemeManager.textPrimary(), false);
        String desc = PixlyRenderer.trimToWidth(this.font, setting.description(), w - 22);
        g.text(this.font, desc, x + 11, y + 19, ThemeManager.textMuted(), false);

        // Interactive control by setting type
        if (setting instanceof BoolSetting b) {
            float target = b.get() ? 1f : 0f;
            float anim = toggleAnim.getOrDefault(b.key(), target);
            anim = AnimationUtils.approach(anim, target, 18f * ThemeManager.animationSpeed(), dt);
            toggleAnim.put(b.key(), anim);

            int tw = 30;
            int th = 14;
            int tx = x + w - tw - 11;
            int ty = y + 31;
            int trackCol = ColorUtils.lerp(ColorUtils.argb(180, 28, 38, 60), ThemeManager.accent(), anim);
            PixlyRenderer.fillRoundedRect(g, tx, ty, tw, th, 7, trackCol);
            PixlyRenderer.drawRoundedBorder(g, tx, ty, tw, th, 7,
                    ColorUtils.lerp(ColorUtils.withAlphaF(ThemeManager.borderBright(), 0.6f), ThemeManager.accentLight(), anim));
            int knobX = tx + 2 + Math.round(anim * (tw - 14));
            PixlyRenderer.fillRoundedRect(g, knobX, ty + 2, 10, 10, 5, 0xFFFFFFFF);
            g.text(this.font, b.get() ? "Enabled" : "Disabled", x + 11, y + 34,
                    b.get() ? ThemeManager.positive() : ThemeManager.textDim(), false);

            clickZones.add(new ClickZone(x, y, w, h, () -> {
                b.toggle();
                PixlyClient.syncRuntimeSettings();
                config.markDirty();
            }));
        } else if (setting instanceof NumberSetting n) {
            int sx = x + 11;
            int sy = y + 36;
            int sw = w - 62;
            float norm = n.normalized();
            PixlyRenderer.drawProgressBar(g, sx, sy, sw, 5, norm, ThemeManager.accent(), ThemeManager.accentLight(), false);
            int thumbX = sx + Math.round(sw * norm);
            PixlyRenderer.fillRoundedRect(g, thumbX - 5, sy - 3, 10, 10, 5, ColorUtils.withAlphaF(ThemeManager.accentLight(), 0.28f));
            PixlyRenderer.fillRoundedRect(g, thumbX - 3, sy - 1, 6, 6, 3, 0xFFFFFFFF);

            String val = n.formatValue();
            PixlyRenderer.textRight(g, this.font, val, x + w - 11, y + 33, ThemeManager.accentLight(), false);
            sliderZones.add(new SliderZone(sx - 4, sy - 6, sw + 8, 16, n));
        } else if (setting instanceof EnumSetting e) {
            String cur = e.labelOf((Enum) e.get());
            int pw = this.font.width(cur) + 18;
            int px = x + 11;
            int py = y + 31;
            PixlyRenderer.fillRoundedRect(g, px, py, pw, 13, 6, ColorUtils.withAlphaF(ThemeManager.accent(), 0.18f));
            PixlyRenderer.drawRoundedBorder(g, px, py, pw, 13, 6, ColorUtils.withAlphaF(ThemeManager.accent(), 0.55f));
            g.text(this.font, cur + " ▾", px + 7, py + 3, ThemeManager.accentLight(), false);
            clickZones.add(new ClickZone(x, y, w, h, () -> {
                e.cycle(1);
                PixlyClient.syncRuntimeSettings();
                config.markDirty();
            }));
        } else if (setting instanceof ColorSetting c) {
            int cx = x + 11;
            int cy = y + 32;
            for (int col : c.presets()) {
                boolean selected = (c.get() & 0xFFFFFF) == (col & 0xFFFFFF);
                if (selected) {
                    PixlyRenderer.drawRoundedBorder(g, cx - 2, cy - 2, 16, 16, 5, 0xFFFFFFFF);
                }
                PixlyRenderer.fillRoundedRect(g, cx, cy, 12, 12, 4, 0xFF000000 | col);
                int finalCol = col;
                clickZones.add(new ClickZone(cx - 1, cy - 1, 14, 14, () -> {
                    c.set(finalCol);
                    PixlyClient.syncRuntimeSettings();
                    config.markDirty();
                }));
                cx += 16;
            }
            PixlyRenderer.textRight(g, this.font, ColorUtils.toHex(c.get()), x + w - 11, y + 34, ThemeManager.textMuted(), false);
        } else if (setting instanceof ActionSetting a) {
            int bw = this.font.width(a.buttonLabel()) + 20;
            int bx = x + 11;
            int by = y + 30;
            boolean btnHov = PixlyRenderer.isHovered(mouseX, mouseY, bx, by, bw, 15);
            PixlyRenderer.fillRoundedGradient(g, bx, by, bw, 15, 7,
                    btnHov ? ColorUtils.brighten(ThemeManager.accent(), 0.14f) : ThemeManager.accent(),
                    ColorUtils.darken(ThemeManager.accent(), 0.25f));
            g.text(this.font, a.buttonLabel(), bx + 10, by + 4, 0xFFFFFFFF, false);
            clickZones.add(new ClickZone(bx, by, bw, 15, a::run));
        }
    }

    private void renderTooltip(GuiGraphicsExtractor g, String text, int mouseX, int mouseY) {
        int maxW = 200;
        String line = PixlyRenderer.trimToWidth(this.font, text, maxW);
        int tw = this.font.width(line) + 16;
        int th = 19;
        int tx = Math.min(this.width - tw - 6, mouseX + 10);
        int ty = Math.min(this.height - th - 6, mouseY + 12);
        PixlyRenderer.drawSoftShadow(g, tx, ty, tw, th, 6, 5, ColorUtils.argb(140, 2, 6, 16));
        PixlyRenderer.fillRoundedRect(g, tx, ty, tw, th, 6, ColorUtils.withAlphaF(ThemeManager.bgDeep(), 0.96f));
        PixlyRenderer.drawRoundedBorder(g, tx, ty, tw, th, 6, ColorUtils.withAlphaF(ThemeManager.accent(), 0.65f));
        g.text(this.font, line, tx + 8, ty + 6, ThemeManager.textPrimary(), false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        // Click outside search clears focus
        searchFocused = false;

        // Sliders inside viewport
        if (my >= contentY && my <= contentY + contentH) {
            for (SliderZone sz : sliderZones) {
                if (PixlyRenderer.isHovered(mx, my, sz.x, sz.y, sz.w, sz.h)) {
                    activeSlider = sz;
                    updateSliderFromMouse(sz, mx);
                    return true;
                }
            }
        }

        // Click zones (sidebar, header, cards)
        for (int i = clickZones.size() - 1; i >= 0; i--) {
            ClickZone z = clickZones.get(i);
            if (PixlyRenderer.isHovered(mx, my, z.x, z.y, z.w, z.h)) {
                z.action.run();
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (activeSlider != null) {
            updateSliderFromMouse(activeSlider, event.x());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (activeSlider != null) {
            activeSlider = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0f && scrollY != 0) {
            scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget - (float) scrollY * 28f));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (searchFocused && !searchQuery.isEmpty()) {
                searchQuery = "";
                searchFocused = false;
                return true;
            }
            onClose();
            return true;
        }
        if (searchFocused && key == InputConstants.KEY_BACKSPACE && !searchQuery.isEmpty()) {
            searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
            scrollTarget = 0f;
            return true;
        }
        if ((event.modifiers() & InputConstants.MOD_CONTROL) != 0 && key == InputConstants.KEY_F) {
            searchFocused = true;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (searchFocused && event.isAllowedChatCharacter() && searchQuery.length() < 32) {
            searchQuery += event.codepointAsString();
            scrollTarget = 0f;
            return true;
        }
        return super.charTyped(event);
    }

    private void updateSliderFromMouse(SliderZone sz, double mouseX) {
        double t = (mouseX - (sz.x + 4)) / Math.max(1.0, sz.w - 8);
        sz.setting.setNormalized(t);
        PixlyClient.syncRuntimeSettings();
        config.markDirty();
    }

    private record ClickZone(int x, int y, int w, int h, Runnable action) {
    }

    private record SliderZone(int x, int y, int w, int h, NumberSetting setting) {
    }
}
