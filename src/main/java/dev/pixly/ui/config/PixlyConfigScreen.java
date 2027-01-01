package dev.pixly.ui.config;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.config.EnumSetting;
import dev.pixly.core.config.NumberSetting;
import dev.pixly.core.config.Setting;
import dev.pixly.core.util.ColorUtils;
import dev.pixly.feature.sync.CloudAuthStore;
import dev.pixly.feature.sync.CloudSyncService;
import dev.pixly.feature.updater.ManagedModEntry;
import dev.pixly.feature.updater.ModrinthUpdaterService;
import dev.pixly.ui.hud.HudEditorScreen;
import dev.pixly.ui.hud.HudElement;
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
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Simple, uncluttered Dark/Light config screen.
 * Tabs: Mods (Modrinth auto-updater), General, HUD.
 */
public final class PixlyConfigScreen extends Screen {
    private static final int HEADER_H = 38;
    private static final int ROW_H = 34;

    private final Screen parent;
    private final ConfigManager config;
    private ConfigCategory activeCategory = ConfigCategory.MODS;
    private String activeFeatureGroup = "All";

    private String searchQuery = "";
    private boolean searchFocused = false;
    private float scrollTarget = 0f;
    private float scrollOffset = 0f;
    private float maxScroll = 0f;

    private final List<ClickZone> clickZones = new ArrayList<>();
    private final List<SliderZone> sliderZones = new ArrayList<>();
    private SliderZone activeSlider = null;

    private int panelX, panelY, panelW, panelH;
    private int bodyX, bodyY, bodyW, bodyH;

    public PixlyConfigScreen(Screen parent) {
        this(parent, ConfigCategory.MODS);
    }

    public PixlyConfigScreen(Screen parent, ConfigCategory initialCategory) {
        super(Component.literal("Pixly"));
        this.parent = parent;
        this.config = PixlyClient.config();
        this.activeCategory = initialCategory == null ? ConfigCategory.MODS : initialCategory;
    }

    public void setActiveFeatureGroup(String group) {
        this.activeFeatureGroup = (group == null || group.isBlank()) ? "All" : group;
        this.scrollTarget = 0f;
        this.scrollOffset = 0f;
    }

    public void setActiveCategory(ConfigCategory category) {
        if (category != null) {
            this.activeCategory = category;
            this.scrollTarget = 0f;
            this.scrollOffset = 0f;
            this.searchQuery = "";
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        boolean wasDirty = config.isDirty();
        if (wasDirty) {
            config.save();
            if (PixlyClient.cloudSync() != null) {
                PixlyClient.cloudSync().triggerAutoUploadIfEnabled();
            }
        }
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    //? if mc26_4 {
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, ThemeManager.isLight() ? 0xCCF2F4F7 : 0xCC0D0F13);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        renderScreen(g, g.mouseX(), g.mouseY());
    }
    //?} else {
    /*@Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, ThemeManager.isLight() ? 0xCCF2F4F7 : 0xCC0D0F13);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        renderScreen(g, mouseX, mouseY);
    }
    *///?}

    private void computeLayout() {
        panelW = Math.min(620, Math.max(440, this.width - 36));
        panelH = Math.min(360, Math.max(240, this.height - 28));
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        bodyX = panelX + 14;
        bodyY = panelY + HEADER_H + 10;
        bodyW = panelW - 28;
        bodyH = panelH - HEADER_H - 22;
    }

    private void renderScreen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        computeLayout();
        clickZones.clear();
        sliderZones.clear();

        scrollOffset += (scrollTarget - scrollOffset) * 0.35f;
        if (Math.abs(scrollTarget - scrollOffset) < 0.25f) {
            scrollOffset = scrollTarget;
        }

        // Main flat panel
        PixlyRenderer.drawPanel(g, panelX, panelY, panelW, panelH, 6, ThemeManager.bgDeep(), ThemeManager.border());

        // Header bar
        renderHeader(g, mouseX, mouseY);

        // Content body
        switch (activeCategory) {
            case MODS -> renderModsTab(g, mouseX, mouseY);
            case CLOUD -> renderCloudTab(g, mouseX, mouseY);
            case FEATURES -> renderFeaturesTab(g, mouseX, mouseY);
            case GENERAL -> renderSettingsTab(g, ConfigCategory.GENERAL, mouseX, mouseY);
            case HUD -> renderHudTab(g, mouseX, mouseY);
        }

        ToastManager.render(g, this.font, this.width, this.height);
    }

    private void renderHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int hy = panelY;
        PixlyRenderer.fillRoundedRect(g, panelX + 1, hy + 1, panelW - 2, HEADER_H - 1, 5, ThemeManager.surface());
        PixlyRenderer.drawDivider(g, panelX + 1, hy + HEADER_H, panelW - 2, ThemeManager.border());

        // Title (only place where "Pixly" appears)
        PixlyRenderer.textBold(g, this.font, "Pixly", panelX + 14, hy + 15, ThemeManager.textPrimary());

        // Horizontal flat tabs
        int tx = panelX + 64;
        for (ConfigCategory cat : ConfigCategory.values()) {
            boolean active = cat == activeCategory;
            int tw = this.font.width(cat.title()) + 16;
            boolean hover = PixlyRenderer.isHovered(mouseX, mouseY, tx, hy + 7, tw, 24);
            if (active) {
                g.fill(tx, hy + HEADER_H - 2, tx + tw, hy + HEADER_H, ThemeManager.accent());
            } else if (hover) {
                PixlyRenderer.fillRoundedRect(g, tx, hy + 7, tw, 24, 4, ThemeManager.surfaceElevated());
            }
            g.text(this.font, cat.title(), tx + 8, hy + 15,
                    active ? ThemeManager.textPrimary() : ThemeManager.textMuted(), false);
            clickZones.add(new ClickZone(tx, hy + 7, tw, 24, () -> setActiveCategory(cat)));
            tx += tw + 4;
        }

        // Right quick buttons: Light/Dark toggle & Save/Done
        int rx = panelX + panelW - 14;
        int doneW = 46;
        if (PixlyRenderer.drawButton(g, this.font, rx - doneW, hy + 9, doneW, 20, "Done", true, true, mouseX, mouseY)) {
            // hover handled
        }
        clickZones.add(new ClickZone(rx - doneW, hy + 9, doneW, 20, this::onClose));
        rx -= doneW + 6;

        String themeLabel = ThemeManager.isLight() ? "Dark" : "Light";
        int themeW = this.font.width(themeLabel) + 16;
        PixlyRenderer.drawButton(g, this.font, rx - themeW, hy + 9, themeW, 20, themeLabel, false, true, mouseX, mouseY);
        clickZones.add(new ClickZone(rx - themeW, hy + 9, themeW, 20, () -> {
            PixlyTheme next = ThemeManager.isLight() ? PixlyTheme.DARK : PixlyTheme.LIGHT;
            PixlyClient.settings().theme.set(next);
            PixlyClient.syncRuntimeSettings();
            config.markDirty();
        }));
    }

    private void renderModsTab(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        ModrinthUpdaterService updater = PixlyClient.updater();
        boolean autoOn = PixlyClient.settings().autoUpdateEnabled.get();

        // Compact top toolbar
        int tbY = bodyY;
        int searchW = Math.min(180, bodyW - 260);
        PixlyRenderer.drawPanel(g, bodyX, tbY, searchW, 20, 4, ThemeManager.surface(),
                searchFocused ? ThemeManager.accent() : ThemeManager.border());
        boolean cursorOn = searchFocused && ((int) (PixlyRenderer.nowSeconds() * 2) % 2 == 0);
        String sText = searchQuery.isEmpty() ? "Filter mods..." : searchQuery;
        g.text(this.font, PixlyRenderer.trimToWidth(this.font, sText, searchW - 14) + (cursorOn ? "|" : ""),
                bodyX + 7, tbY + 6, searchQuery.isEmpty() ? ThemeManager.textDim() : ThemeManager.textPrimary(), false);
        clickZones.add(new ClickZone(bodyX, tbY, searchW, 20, () -> searchFocused = true));

        int rx = bodyX + bodyW;
        long selectedUpdates = updater.entries().stream().filter(e -> e.selected && e.canUpdate()).count();
        String updateLabel = selectedUpdates > 0 ? "Update (" + selectedUpdates + ")" : "Update";
        int uw = this.font.width(updateLabel) + 16;
        PixlyRenderer.drawButton(g, this.font, rx - uw, tbY, uw, 20, updateLabel, selectedUpdates > 0,
                selectedUpdates > 0 && !updater.isBusy(), mouseX, mouseY);
        if (selectedUpdates > 0 && !updater.isBusy()) {
            clickZones.add(new ClickZone(rx - uw, tbY, uw, 20, () -> {
                updater.stageSelectedAsync(PixlyClient.settings().backupOldJars.get())
                        .thenAccept(count -> ToastManager.push(
                                count > 0 ? "Staged " + count + " update(s) for next launch" : "Nothing staged",
                                count > 0 ? ToastManager.Kind.SUCCESS : ToastManager.Kind.INFO
                        ));
            }));
        }
        rx -= uw + 6;

        String scanLabel = updater.isBusy() ? "Scanning..." : "Scan";
        int sw = this.font.width(scanLabel) + 16;
        PixlyRenderer.drawButton(g, this.font, rx - sw, tbY, sw, 20, scanLabel, false, !updater.isBusy(), mouseX, mouseY);
        if (!updater.isBusy()) {
            clickZones.add(new ClickZone(rx - sw, tbY, sw, 20, () -> {
                updater.scanAsync(
                        PixlyClient.settings().updateChannel.get(),
                        PixlyClient.settings().fallbackNameMapping.get(),
                        false,
                        PixlyClient.settings().backupOldJars.get()
                );
            }));
        }
        rx -= sw + 6;

        String autoLabel = autoOn ? "Auto: ON" : "Auto: OFF";
        int aw = this.font.width(autoLabel) + 16;
        PixlyRenderer.drawButton(g, this.font, rx - aw, tbY, aw, 20, autoLabel, autoOn, true, mouseX, mouseY);
        clickZones.add(new ClickZone(rx - aw, tbY, aw, 20, () -> {
            PixlyClient.settings().autoUpdateEnabled.toggle();
            config.markDirty();
            config.save();
        }));

        // Secondary info line (status + select all / none)
        int metaY = tbY + 26;
        g.text(this.font, updater.statusMessage(), bodyX, metaY, ThemeManager.textMuted(), false);

        int selRx = bodyX + bodyW;
        int noneW = this.font.width("None") + 6;
        g.text(this.font, "None", selRx - noneW + 3, metaY, ThemeManager.textMuted(), false);
        clickZones.add(new ClickZone(selRx - noneW, metaY - 2, noneW, 12, () -> updater.selectAll(false)));
        selRx -= noneW + 8;
        int allW = this.font.width("All") + 6;
        g.text(this.font, "All", selRx - allW + 3, metaY, ThemeManager.accentLight(), false);
        clickZones.add(new ClickZone(selRx - allW, metaY - 2, allW, 12, () -> updater.selectAll(true)));

        // Mod list container
        int listY = metaY + 14;
        int listH = bodyY + bodyH - listY;
        PixlyRenderer.drawPanel(g, bodyX, listY, bodyW, listH, 4, ThemeManager.surface(), ThemeManager.border());

        String filter = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<ManagedModEntry> filtered = updater.entries().stream()
                .filter(e -> filter.isEmpty()
                        || e.displayName.toLowerCase(Locale.ROOT).contains(filter)
                        || e.fileName.toLowerCase(Locale.ROOT).contains(filter)
                        || e.modId.toLowerCase(Locale.ROOT).contains(filter))
                .toList();

        if (filtered.isEmpty()) {
            String msg = updater.entries().isEmpty()
                    ? "Click Scan to check mods/ against Modrinth."
                    : "No matching files.";
            int mw = this.font.width(msg);
            g.text(this.font, msg, bodyX + (bodyW - mw) / 2, listY + listH / 2 - 4, ThemeManager.textDim(), false);
            maxScroll = 0f;
            scrollTarget = 0f;
            return;
        }

        g.enableScissor(bodyX + 1, listY + 1, bodyX + bodyW - 1, listY + listH - 1);
        int y = listY + 1 - Math.round(scrollOffset);
        int totalH = filtered.size() * ROW_H;
        maxScroll = Math.max(0f, totalH - (listH - 2));
        scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));

        for (int i = 0; i < filtered.size(); i++) {
            ManagedModEntry entry = filtered.get(i);
            if (y + ROW_H >= listY && y <= listY + listH) {
                renderModRow(g, updater, entry, bodyX + 1, y, bodyW - 2, ROW_H, i < filtered.size() - 1, mouseX, mouseY, listY, listH);
            }
            y += ROW_H;
        }
        g.disableScissor();

        renderScrollbar(g, bodyX + bodyW - 4, listY + 3, listH - 6, totalH);
    }

    private void renderCloudTab(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        CloudSyncService cloud = PixlyClient.cloudSync();
        if (cloud == null) {
            return;
        }
        maxScroll = 0f;
        scrollTarget = 0f;

        int x = bodyX;
        int y = bodyY;
        int w = bodyW;

        if (!cloud.isLoggedIn()) {
            // Sign-in card
            int cardH = cloud.isLoggingIn() ? 132 : 114;
            PixlyRenderer.drawPanel(g, x, y, w, cardH, 5, ThemeManager.surface(), ThemeManager.border());
            PixlyRenderer.textBold(g, this.font, "Pixly Cloud Sync", x + 14, y + 14, ThemeManager.textPrimary());
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "Sign in with your Pixly account (Clerk) to sync your mods/ and config/ folders across PCs.", w - 28),
                    x + 14, y + 30, ThemeManager.textMuted(), false);
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "One snapshot per account with auto-sync & one-click restore. Manage plans on pixly.noemt.dev/dashboard.", w - 28),
                    x + 14, y + 42, ThemeManager.textDim(), false);

            int btnY = y + 64;
            if (cloud.isLoggingIn()) {
                String msg = cloud.statusMessage().isBlank() ? "Waiting for authorization on pixly.noemt.dev/dashboard..." : cloud.statusMessage();
                g.text(this.font, PixlyRenderer.trimToWidth(this.font, msg, w - 28), x + 14, btnY, ThemeManager.accentLight(), false);

                int actY = btnY + 18;
                int bx = x + 14;
                String pendingUrl = cloud.pendingAuthUrl();
                if (!pendingUrl.isBlank()) {
                    int copyW = 94;
                    PixlyRenderer.drawButton(g, this.font, bx, actY, copyW, 22, "Copy Link", true, true, mouseX, mouseY);
                    clickZones.add(new ClickZone(bx, actY, copyW, 22, () -> {
                        if (this.minecraft != null) {
                            this.minecraft.keyboardHandler.setClipboard(pendingUrl);
                            ToastManager.push("Copied sign-in URL", ToastManager.Kind.INFO);
                        }
                    }));
                    bx += copyW + 8;

                    int openW = 96;
                    PixlyRenderer.drawButton(g, this.font, bx, actY, openW, 22, "Open Browser", false, true, mouseX, mouseY);
                    clickZones.add(new ClickZone(bx, actY, openW, 22, () -> CloudSyncService.openBrowserUrl(pendingUrl)));
                    bx += openW + 8;
                }
                int cancelW = 64;
                PixlyRenderer.drawButton(g, this.font, bx, actY, cancelW, 22, "Cancel", false, true, mouseX, mouseY);
                clickZones.add(new ClickZone(bx, actY, cancelW, 22, cloud::cancelLogin));
            } else {
                int loginW = 132;
                PixlyRenderer.drawButton(g, this.font, x + 14, btnY, loginW, 24, "Sign In (Clerk)", true, true, mouseX, mouseY);
                clickZones.add(new ClickZone(x + 14, btnY, loginW, 24, cloud::startClerkLoginAsync));

                int dashW = 100;
                PixlyRenderer.drawButton(g, this.font, x + 22 + loginW, btnY, dashW, 24, "Dashboard", false, true, mouseX, mouseY);
                clickZones.add(new ClickZone(x + 22 + loginW, btnY, dashW, 24, () -> CloudSyncService.openBrowserUrl(cloud.dashboardUrl())));

                if (!cloud.statusMessage().isBlank()) {
                    g.text(this.font, PixlyRenderer.trimToWidth(this.font, cloud.statusMessage(), w - loginW - dashW - 44),
                            x + 30 + loginW + dashW, btnY + 8, ThemeManager.textMuted(), false);
                }
            }

            // Security info panel
            int infoY = y + cardH + 10;
            int infoH = 68;
            PixlyRenderer.drawPanel(g, x, infoY, w, infoH, 5, ThemeManager.surface(), ThemeManager.border());
            g.text(this.font, "Security & Privacy", x + 14, infoY + 11, ThemeManager.textPrimary(), false);
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "• Uploads are cryptographically signed by Pixly Mod and bound to your Clerk account.", w - 28),
                    x + 14, infoY + 26, ThemeManager.textDim(), false);
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "• Auth tokens, keys, cloud-auth.json, and Pixly loader jars are automatically excluded.", w - 28),
                    x + 14, infoY + 38, ThemeManager.textDim(), false);
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "• Dashboard: " + cloud.dashboardUrl(), w - 28),
                    x + 14, infoY + 50, ThemeManager.textDim(), false);
            return;
        }

        // Logged-in view
        CloudAuthStore auth = cloud.auth();
        CloudSyncService.SnapshotMeta snap = cloud.snapshot();
        boolean paid = auth.hasCloudSync();

        // 1. Account bar
        int accH = 40;
        PixlyRenderer.drawPanel(g, x, y, w, accH, 5, ThemeManager.surface(), ThemeManager.border());
        String displayName = auth.globalName();
        PixlyRenderer.textBold(g, this.font, displayName, x + 14, y + 9, ThemeManager.textPrimary());
        int tagX = x + 14 + this.font.width(displayName) + 10;
        String planBadge = paid ? ("Pro · " + auth.plan()) : "Free Plan";
        int badgeColor = paid ? ThemeManager.positive() : ThemeManager.warning();
        PixlyRenderer.drawTag(g, this.font, planBadge, tagX, y + 8,
                ColorUtils.withAlphaF(badgeColor, ThemeManager.isLight() ? 0.14f : 0.22f),
                badgeColor);
        String subId = !auth.username().isBlank() ? "@" + auth.username() : auth.email();
        g.text(this.font, subId, x + 14, y + 23, ThemeManager.textDim(), false);

        int rx = x + w - 12;
        int logoutW = 50;
        PixlyRenderer.drawButton(g, this.font, rx - logoutW, y + 10, logoutW, 20, "Logout", false, !cloud.isBusy(), mouseX, mouseY);
        if (!cloud.isBusy()) {
            clickZones.add(new ClickZone(rx - logoutW, y + 10, logoutW, 20, cloud::logoutAsync));
        }
        rx -= logoutW + 5;

        int refreshW = 54;
        PixlyRenderer.drawButton(g, this.font, rx - refreshW, y + 10, refreshW, 20, "Refresh", false, !cloud.isBusy(), mouseX, mouseY);
        if (!cloud.isBusy()) {
            clickZones.add(new ClickZone(rx - refreshW, y + 10, refreshW, 20, cloud::refreshStatusAsync));
        }
        rx -= refreshW + 5;

        int dashBtnW = 68;
        PixlyRenderer.drawButton(g, this.font, rx - dashBtnW, y + 10, dashBtnW, 20, "Dashboard", false, true, mouseX, mouseY);
        clickZones.add(new ClickZone(rx - dashBtnW, y + 10, dashBtnW, 20, () -> CloudSyncService.openBrowserUrl(cloud.dashboardUrl())));
        y += accH + 10;

        // Paid plan gate card when user is on Free tier
        if (!paid) {
            int gateH = 92;
            int warnBorder = ColorUtils.withAlphaF(ThemeManager.warning(), 0.65f);
            PixlyRenderer.drawPanel(g, x, y, w, gateH, 5, ThemeManager.surface(), warnBorder);
            PixlyRenderer.textBold(g, this.font, "Cloud Sync Requires a Paid Plan", x + 14, y + 13, ThemeManager.warning());
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "Upgrade on pixly.noemt.dev/dashboard to unlock auto-sync & 1-click transfers of your mods and configs.", w - 28),
                    x + 14, y + 29, ThemeManager.textMuted(), false);
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "After upgrading in your browser, click Check Subscription below—access unlocks immediately.", w - 28),
                    x + 14, y + 41, ThemeManager.textDim(), false);

            int upgW = 136;
            PixlyRenderer.drawButton(g, this.font, x + 14, y + 58, upgW, 22, "Upgrade on Dashboard", true, true, mouseX, mouseY);
            clickZones.add(new ClickZone(x + 14, y + 58, upgW, 22, () -> CloudSyncService.openBrowserUrl(cloud.billingUrl())));

            int chkW = 118;
            PixlyRenderer.drawButton(g, this.font, x + 22 + upgW, y + 58, chkW, 22, "Check Subscription", false, !cloud.isBusy(), mouseX, mouseY);
            if (!cloud.isBusy()) {
                clickZones.add(new ClickZone(x + 22 + upgW, y + 58, chkW, 22, cloud::refreshStatusAsync));
            }
            return;
        }

        // 2. Cloud Snapshot Status Card
        int snapH = 66;
        PixlyRenderer.drawPanel(g, x, y, w, snapH, 5, ThemeManager.surface(), ThemeManager.border());
        if (snap.exists()) {
            PixlyRenderer.textBold(g, this.font, "Cloud Snapshot", x + 14, y + 11, ThemeManager.textPrimary());
            if (snap.mojangVerified()) {
                int vTagX = x + 14 + this.font.width("Cloud Snapshot") + 10;
                PixlyRenderer.drawTag(g, this.font, "Verified", vTagX, y + 10,
                        ColorUtils.withAlphaF(ThemeManager.accent(), ThemeManager.isLight() ? 0.14f : 0.22f),
                        ThemeManager.accentLight());
            }
            String ageText = formatRelativeTime(snap.updatedAt());
            PixlyRenderer.textRight(g, this.font, ageText, x + w - 14, y + 11, ThemeManager.textMuted());

            String summary = snap.modCount() + " mod" + (snap.modCount() == 1 ? "" : "s")
                    + "  •  " + snap.configCount() + " config" + (snap.configCount() == 1 ? "" : "s")
                    + "  •  " + CloudSyncService.formatBytes(snap.sizeBytes())
                    + (snap.mcVersion().isBlank() ? "" : "  •  MC " + snap.mcVersion());
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, summary, w - 28),
                    x + 14, y + 29, ThemeManager.textPrimary(), false);

            String shortSha = snap.sha256().length() >= 12 ? snap.sha256().substring(0, 12) : snap.sha256();
            String sub = "Device: " + (snap.deviceName().isBlank() ? "Unknown" : snap.deviceName())
                    + (shortSha.isBlank() ? "" : "  •  SHA-256 " + shortSha);
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, sub, w - 28),
                    x + 14, y + 45, ThemeManager.textDim(), false);
        } else {
            PixlyRenderer.textBold(g, this.font, "No Cloud Snapshot Yet", x + 14, y + 15, ThemeManager.textPrimary());
            g.text(this.font,
                    PixlyRenderer.trimToWidth(this.font,
                            "Press Upload Snapshot below (or enable Auto-Sync) to save your mods and configs.", w - 28),
                    x + 14, y + 34, ThemeManager.textDim(), false);
        }
        y += snapH + 10;

        // 3. Sync Scope + Auto-Sync Checkboxes
        int scopeH = 30;
        PixlyRenderer.drawPanel(g, x, y, w, scopeH, 5, ThemeManager.surface(), ThemeManager.border());
        g.text(this.font, "Sync:", x + 14, y + 11, ThemeManager.textMuted(), false);
        int cx = x + 52;
        cx = renderInlineCheckbox(g, cx, y + 9, "mods/", auth.includeMods(), !cloud.isBusy(), mouseX, mouseY,
                () -> auth.setIncludeMods(!auth.includeMods()));
        cx = renderInlineCheckbox(g, cx + 14, y + 9, "config/", auth.includeConfigs(), !cloud.isBusy(), mouseX, mouseY,
                () -> auth.setIncludeConfigs(!auth.includeConfigs()));
        cx = renderInlineCheckbox(g, cx + 14, y + 9, "options.txt", auth.includeOptions(), !cloud.isBusy(), mouseX, mouseY,
                () -> auth.setIncludeOptions(!auth.includeOptions()));
        renderInlineCheckbox(g, cx + 16, y + 9, "Auto-Sync", auth.autoSyncEnabled(), !cloud.isBusy(), mouseX, mouseY,
                () -> {
                    boolean next = !auth.autoSyncEnabled();
                    auth.setAutoSyncEnabled(next);
                    ToastManager.push(next ? "Auto-Sync enabled" : "Auto-Sync disabled", ToastManager.Kind.INFO);
                });
        y += scopeH + 10;

        // 4. Primary Action Buttons
        boolean canAct = !cloud.isBusy() && (auth.includeMods() || auth.includeConfigs() || auth.includeOptions());
        int upW = 132;
        PixlyRenderer.drawButton(g, this.font, x, y, upW, 24,
                snap.exists() ? "Overwrite Snapshot" : "Upload Snapshot",
                true, canAct, mouseX, mouseY);
        if (canAct) {
            clickZones.add(new ClickZone(x, y, upW, 24, cloud::uploadSnapshotAsync));
        }

        int restX = x + upW + 8;
        int restW = 132;
        boolean canRestore = canAct && snap.exists();
        PixlyRenderer.drawButton(g, this.font, restX, y, restW, 24, "Restore Snapshot",
                snap.exists(), canRestore, mouseX, mouseY);
        if (canRestore) {
            clickZones.add(new ClickZone(restX, y, restW, 24, cloud::restoreSnapshotAsync));
        }

        if (snap.exists()) {
            int delW = 64;
            PixlyRenderer.drawButton(g, this.font, x + w - delW, y, delW, 24, "Delete",
                    false, !cloud.isBusy(), mouseX, mouseY);
            if (!cloud.isBusy()) {
                clickZones.add(new ClickZone(x + w - delW, y, delW, 24, cloud::deleteSnapshotAsync));
            }
        }
        y += 34;

        // 5. Progress bar OR Staged Restore Banner OR Status text
        if (cloud.isBusy()) {
            PixlyRenderer.drawPanel(g, x, y, w, 34, 4, ThemeManager.surface(), ThemeManager.border());
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, cloud.statusMessage(), w - 24),
                    x + 12, y + 7, ThemeManager.textPrimary(), false);
            int barX = x + 12;
            int barY = y + 21;
            int barW = w - 24;
            PixlyRenderer.fillRoundedRect(g, barX, barY, barW, 5, 2, ThemeManager.surfaceElevated());
            int fillW = Math.max(4, Math.round(barW * Math.max(0f, Math.min(1f, cloud.progress()))));
            PixlyRenderer.fillRoundedRect(g, barX, barY, fillW, 5, 2, ThemeManager.accent());
        } else if (cloud.hasStagedRestore()) {
            int bannerH = 42;
            int posBorder = ColorUtils.withAlphaF(ThemeManager.positive(), 0.7f);
            PixlyRenderer.drawPanel(g, x, y, w, bannerH, 5, ThemeManager.surface(), posBorder);
            g.fill(x + 1, y + 5, x + 4, y + bannerH - 5, ThemeManager.positive());
            PixlyRenderer.textBold(g, this.font, "Ready to Apply", x + 14, y + 8, ThemeManager.positive());
            int quitW = 96;
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, cloud.stagedSummary(), w - quitW - 34),
                    x + 14, y + 23, ThemeManager.textPrimary(), false);
            PixlyRenderer.drawButton(g, this.font, x + w - quitW - 10, y + 10, quitW, 22, "Quit & Apply",
                    true, true, mouseX, mouseY);
            clickZones.add(new ClickZone(x + w - quitW - 10, y + 10, quitW, 22, cloud::quitMinecraftToApply));
        } else if (!cloud.statusMessage().isBlank()) {
            g.text(this.font, PixlyRenderer.trimToWidth(this.font, cloud.statusMessage(), w),
                    x + 2, y + 4, ThemeManager.textMuted(), false);
        }
    }

    private int renderInlineCheckbox(
            GuiGraphicsExtractor g, int x, int y, String label, boolean checked,
            boolean enabled, int mouseX, int mouseY, Runnable onToggle
    ) {
        int lw = this.font.width(label);
        int totalW = 12 + 6 + lw;
        boolean hover = enabled && PixlyRenderer.isHovered(mouseX, mouseY, x - 2, y - 4, totalW + 4, 20);
        PixlyRenderer.drawCheckbox(g, x, y, 12, checked, hover);
        g.text(this.font, label, x + 17, y + 2, enabled ? ThemeManager.textPrimary() : ThemeManager.textDim(), false);
        if (enabled) {
            clickZones.add(new ClickZone(x - 2, y - 4, totalW + 4, 20, onToggle));
        }
        return x + totalW;
    }

    private static String formatRelativeTime(long epochSeconds) {
        if (epochSeconds <= 0) {
            return "";
        }
        long diff = Math.max(0L, java.time.Instant.now().getEpochSecond() - epochSeconds);
        if (diff < 60) return "Updated just now";
        if (diff < 3600) return "Updated " + (diff / 60) + "m ago";
        if (diff < 86400) return "Updated " + (diff / 3600) + "h ago";
        return "Updated " + (diff / 86400) + "d ago";
    }

    private void renderModRow(
            GuiGraphicsExtractor g, ModrinthUpdaterService updater, ManagedModEntry entry,
            int x, int y, int w, int h, boolean divider, int mouseX, int mouseY, int clipTop, int clipH
    ) {
        boolean rowHover = PixlyRenderer.isHovered(mouseX, mouseY, x, y, w, h)
                && mouseY >= clipTop && mouseY <= clipTop + clipH;
        if (rowHover) {
            g.fill(x, y, x + w, y + h, ThemeManager.surfaceElevated());
        }
        if (divider) {
            PixlyRenderer.drawDivider(g, x + 10, y + h - 1, w - 20, ThemeManager.border());
        }

        // Checkbox
        int cbX = x + 10;
        int cbY = y + (h - 12) / 2;
        boolean cbEnabled = entry.source != ManagedModEntry.MappingSource.UNMATCHED;
        if (cbEnabled) {
            PixlyRenderer.drawCheckbox(g, cbX, cbY, 12, entry.selected, rowHover);
            clickZones.add(new ClickZone(cbX - 2, y, 22, h, () -> updater.setSelected(entry, !entry.selected)));
        } else {
            PixlyRenderer.drawPanel(g, cbX, cbY, 12, 12, 3, ThemeManager.surfaceElevated(), ThemeManager.border());
        }

        // Right side: status badge
        String statusText = switch (entry.status) {
            case UPDATE_AVAILABLE -> "Update";
            case STAGED -> "Staged";
            case UP_TO_DATE -> "Current";
            case DOWNLOADING -> "Saving...";
            case UNMATCHED -> "Unmatched";
            case ERROR -> "Error";
            default -> "Pending";
        };
        int statusBg;
        int statusFg;
        switch (entry.status) {
            case UPDATE_AVAILABLE -> {
                statusBg = ColorUtils.withAlphaF(ThemeManager.accent(), ThemeManager.isLight() ? 0.14f : 0.22f);
                statusFg = ThemeManager.accentLight();
            }
            case STAGED, UP_TO_DATE -> {
                statusBg = ColorUtils.withAlphaF(ThemeManager.positive(), ThemeManager.isLight() ? 0.14f : 0.20f);
                statusFg = ThemeManager.positive();
            }
            case ERROR -> {
                statusBg = ColorUtils.withAlphaF(ThemeManager.negative(), 0.20f);
                statusFg = ThemeManager.negative();
            }
            default -> {
                statusBg = ThemeManager.surfaceElevated();
                statusFg = ThemeManager.textMuted();
            }
        }
        int tagW = this.font.width(statusText) + 8;
        PixlyRenderer.drawTag(g, this.font, statusText, x + w - tagW - 10, y + (h - 12) / 2, statusBg, statusFg);

        // Source small label to the left of status
        String src = entry.source.label;
        int srcW = this.font.width(src);
        int srcX = x + w - tagW - 18 - srcW;
        g.text(this.font, src, srcX, y + (h - 8) / 2, ThemeManager.textDim(), false);

        // Left text: display name + version/filename
        int textMaxW = Math.max(80, srcX - (cbX + 26));
        String title = PixlyRenderer.trimToWidth(this.font, entry.displayName, textMaxW);
        g.text(this.font, title, cbX + 20, y + 7,
                cbEnabled ? ThemeManager.textPrimary() : ThemeManager.textMuted(), false);

        String sub;
        if (entry.status == ManagedModEntry.Status.UPDATE_AVAILABLE || entry.status == ManagedModEntry.Status.STAGED) {
            sub = entry.currentVersion + " -> " + entry.latestVersion + "   " + entry.fileName;
        } else {
            sub = entry.currentVersion + "   " + entry.fileName;
        }
        g.text(this.font, PixlyRenderer.trimToWidth(this.font, sub, textMaxW), cbX + 20, y + 19, ThemeManager.textDim(), false);
    }

    private void renderFeaturesTab(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<Setting<?>> all = config.byCategory(ConfigCategory.FEATURES);
        List<String> groups = new ArrayList<>();
        groups.add("All");
        for (Setting<?> s : all) {
            if (!groups.contains(s.group())) {
                groups.add(s.group());
            }
        }

        // Compact flat island filter bar (wraps cleanly to 2 lines if needed)
        int fx = bodyX;
        int fy = bodyY;
        int pillH = 16;
        int gap = 4;
        for (String grp : groups) {
            int pw = this.font.width(grp) + 12;
            if (fx + pw > bodyX + bodyW && fx > bodyX) {
                fx = bodyX;
                fy += pillH + gap;
            }
            boolean active = grp.equals(activeFeatureGroup);
            boolean hover = PixlyRenderer.isHovered(mouseX, mouseY, fx, fy, pw, pillH);
            int bg = active ? ThemeManager.accent() : (hover ? ThemeManager.surfaceElevated() : ThemeManager.surface());
            int border = active ? ThemeManager.accent() : ThemeManager.border();
            PixlyRenderer.drawPanel(g, fx, fy, pw, pillH, 3, bg, border);
            g.text(this.font, grp, fx + 6, fy + 4, active ? 0xFFFFFFFF : ThemeManager.textMuted(), false);
            String finalGrp = grp;
            clickZones.add(new ClickZone(fx, fy, pw, pillH, () -> setActiveFeatureGroup(finalGrp)));
            fx += pw + gap;
        }

        int listTop = fy + pillH + 10;
        int listHeight = bodyY + bodyH - listTop;
        if (listHeight < 20) {
            return;
        }

        List<Setting<?>> filtered = "All".equals(activeFeatureGroup)
                ? all
                : all.stream().filter(s -> activeFeatureGroup.equals(s.group())).toList();

        renderSettingsRegion(g, filtered, bodyX, listTop, bodyW, listHeight, mouseX, mouseY);
    }

    private void renderSettingsTab(GuiGraphicsExtractor g, ConfigCategory category, int mouseX, int mouseY) {
        renderSettingsRegion(g, config.byCategory(category), bodyX, bodyY, bodyW, bodyH, mouseX, mouseY);
    }

    private void renderSettingsRegion(
            GuiGraphicsExtractor g, List<Setting<?>> list, int rx, int ry, int rw, int rh, int mouseX, int mouseY
    ) {
        Map<String, List<Setting<?>>> grouped = new LinkedHashMap<>();
        for (Setting<?> s : list) {
            if (s.isVisible()) {
                grouped.computeIfAbsent(s.group(), k -> new ArrayList<>()).add(s);
            }
        }

        g.enableScissor(rx, ry, rx + rw, ry + rh);
        int y = ry - Math.round(scrollOffset);
        int startY = y;

        for (Map.Entry<String, List<Setting<?>>> group : grouped.entrySet()) {
            g.text(this.font, group.getKey(), rx + 2, y + 2, ThemeManager.textMuted(), false);
            y += 14;

            List<Setting<?>> items = group.getValue();
            int cardH = items.size() * ROW_H;
            PixlyRenderer.drawPanel(g, rx, y, rw, cardH, 4, ThemeManager.surface(), ThemeManager.border());

            for (int i = 0; i < items.size(); i++) {
                Setting<?> s = items.get(i);
                renderSettingRow(g, s, rx + 1, y + i * ROW_H, rw - 2, ROW_H, i < items.size() - 1, mouseX, mouseY);
            }
            y += cardH + 14;
        }

        int totalH = y - startY;
        maxScroll = Math.max(0f, totalH - rh);
        scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));
        g.disableScissor();

        renderScrollbar(g, rx + rw - 3, ry + 2, rh - 4, totalH);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void renderSettingRow(
            GuiGraphicsExtractor g, Setting<?> s, int x, int y, int w, int h, boolean divider, int mouseX, int mouseY
    ) {
        if (divider) {
            PixlyRenderer.drawDivider(g, x + 12, y + h - 1, w - 24, ThemeManager.border());
        }
        int textMax = w - 130;
        g.text(this.font, PixlyRenderer.trimToWidth(this.font, s.label(), textMax), x + 12, y + 7, ThemeManager.textPrimary(), false);
        g.text(this.font, PixlyRenderer.trimToWidth(this.font, s.description(), textMax), x + 12, y + 19, ThemeManager.textDim(), false);

        if (s instanceof BoolSetting b) {
            int bw = 42;
            int bh = 18;
            int bx = x + w - bw - 12;
            int by = y + (h - bh) / 2;
            PixlyRenderer.drawButton(g, this.font, bx, by, bw, bh, b.get() ? "On" : "Off", b.get(), true, mouseX, mouseY);
            clickZones.add(new ClickZone(bx, by, bw, bh, () -> {
                b.toggle();
                PixlyClient.syncRuntimeSettings();
                config.markDirty();
            }));
        } else if (s instanceof EnumSetting e) {
            String cur = e.labelOf((Enum) e.get());
            int bw = Math.max(66, this.font.width(cur) + 18);
            int bh = 18;
            int bx = x + w - bw - 12;
            int by = y + (h - bh) / 2;
            PixlyRenderer.drawButton(g, this.font, bx, by, bw, bh, cur, false, true, mouseX, mouseY);
            clickZones.add(new ClickZone(bx, by, bw, bh, () -> {
                e.cycle(1);
                PixlyClient.syncRuntimeSettings();
                config.markDirty();
            }));
        } else if (s instanceof NumberSetting n) {
            int sw = 92;
            int sx = x + w - sw - 46;
            int sy = y + h / 2 - 2;
            PixlyRenderer.fillRoundedRect(g, sx, sy, sw, 4, 2, ThemeManager.surfaceElevated());
            int fillW = Math.round(sw * n.normalized());
            if (fillW > 0) {
                PixlyRenderer.fillRoundedRect(g, sx, sy, fillW, 4, 2, ThemeManager.accent());
            }
            int kx = sx + fillW - 3;
            PixlyRenderer.fillRoundedRect(g, kx, sy - 3, 6, 10, 2, ThemeManager.textPrimary());
            PixlyRenderer.textRight(g, this.font, n.formatValue(), x + w - 12, y + h / 2 - 4, ThemeManager.textMuted());
            sliderZones.add(new SliderZone(sx - 4, sy - 6, sw + 8, 16, n));
        }
    }

    private void renderHudTab(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int y = bodyY;
        g.text(this.font, "Overlays", bodyX + 2, y + 4, ThemeManager.textMuted(), false);
        int btnW = 90;
        PixlyRenderer.drawButton(g, this.font, bodyX + bodyW - btnW, y, btnW, 20, "Edit Positions", true, true, mouseX, mouseY);
        clickZones.add(new ClickZone(bodyX + bodyW - btnW, y, btnW, 20, () -> {
            config.save();
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new HudEditorScreen(this));
            }
        }));
        y += 28;

        // Overlays list (scrollable when many island overlays are registered)
        List<HudElement> overlays = PixlyClient.hud().all();
        int listH = Math.min(bodyH - 132, Math.max(64, overlays.size() * ROW_H));
        if (overlays.isEmpty()) {
            PixlyRenderer.drawPanel(g, bodyX, y, bodyW, 56, 4, ThemeManager.surface(), ThemeManager.border());
            String msg = "No overlays registered yet.";
            g.text(this.font, msg, bodyX + (bodyW - this.font.width(msg)) / 2, y + 24, ThemeManager.textDim(), false);
            y += 70;
            maxScroll = 0f;
            scrollTarget = 0f;
        } else {
            int totalH = overlays.size() * ROW_H;
            maxScroll = Math.max(0f, totalH - listH);
            scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));
            PixlyRenderer.drawPanel(g, bodyX, y, bodyW, listH, 4, ThemeManager.surface(), ThemeManager.border());
            g.enableScissor(bodyX + 1, y + 1, bodyX + bodyW - 1, y + listH - 1);
            int ry = y + 1 - Math.round(scrollOffset);
            for (int i = 0; i < overlays.size(); i++) {
                HudElement el = overlays.get(i);
                if (ry + ROW_H >= y && ry <= y + listH) {
                    if (i < overlays.size() - 1) {
                        PixlyRenderer.drawDivider(g, bodyX + 12, ry + ROW_H - 1, bodyW - 24, ThemeManager.border());
                    }
                    g.text(this.font, el.name(), bodyX + 12, ry + 7, ThemeManager.textPrimary(), false);
                    g.text(this.font, PixlyRenderer.trimToWidth(this.font, el.description(), bodyW - 76),
                            bodyX + 12, ry + 19, ThemeManager.textDim(), false);
                    int bw = 42;
                    int bx = bodyX + bodyW - bw - 12;
                    int by = ry + (ROW_H - 18) / 2;
                    PixlyRenderer.drawButton(g, this.font, bx, by, bw, 18, el.placement().enabled ? "On" : "Off",
                            el.placement().enabled, true, mouseX, mouseY);
                    if (by >= y && by + 18 <= y + listH) {
                        clickZones.add(new ClickZone(bx, by, bw, 18, () -> {
                            el.placement().enabled = !el.placement().enabled;
                            PixlyClient.hud().save();
                        }));
                    }
                }
                ry += ROW_H;
            }
            g.disableScissor();
            renderScrollbar(g, bodyX + bodyW - 4, y + 3, listH - 6, totalH);
            y += listH + 12;
        }

        // HUD settings below
        List<Setting<?>> hudSettings = config.byCategory(ConfigCategory.HUD);
        if (!hudSettings.isEmpty()) {
            g.text(this.font, "Display", bodyX + 2, y + 2, ThemeManager.textMuted(), false);
            y += 14;
            int cardH = hudSettings.size() * ROW_H;
            PixlyRenderer.drawPanel(g, bodyX, y, bodyW, cardH, 4, ThemeManager.surface(), ThemeManager.border());
            for (int i = 0; i < hudSettings.size(); i++) {
                renderSettingRow(g, hudSettings.get(i), bodyX + 1, y + i * ROW_H, bodyW - 2, ROW_H,
                        i < hudSettings.size() - 1, mouseX, mouseY);
            }
        }
    }

    private void renderScrollbar(GuiGraphicsExtractor g, int trackX, int trackY, int trackH, int totalH) {
        if (maxScroll <= 1f || totalH <= 0) {
            return;
        }
        float ratio = Math.min(1f, (float) trackH / totalH);
        int thumbH = Math.max(18, Math.round(trackH * ratio));
        int thumbY = trackY + Math.round((trackH - thumbH) * (scrollOffset / maxScroll));
        g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, ThemeManager.borderBright());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        searchFocused = false;

        for (SliderZone sz : sliderZones) {
            if (PixlyRenderer.isHovered(mx, my, sz.x, sz.y, sz.w, sz.h)) {
                activeSlider = sz;
                updateSlider(sz, mx);
                return true;
            }
        }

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
            updateSlider(activeSlider, event.x());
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
            scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget - (float) scrollY * 24f));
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
        if ((event.modifiers() & InputConstants.MOD_CONTROL) != 0 && key == InputConstants.KEY_F && activeCategory == ConfigCategory.MODS) {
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

    private void updateSlider(SliderZone sz, double mouseX) {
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
