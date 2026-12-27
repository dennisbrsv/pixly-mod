package dev.pixly.feature.garden;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.core.util.TextUtils;
import dev.pixly.feature.economy.SkyBlockPriceService;
import dev.pixly.mixin.AbstractContainerScreenAccessor;
import dev.pixly.parser.ItemParser;
import dev.pixly.parser.ParsedItem;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.TabListSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Flagship Garden / Farming features modeled after SkyHanni:
 * - Pest Tracker, spawn alerts, and cooldown timer
 * - Visitor Helper showing live Bazaar item cost inside visitor offer GUIs
 * - Composter status tracker & alert when empty/done
 * - Jacob's Contest tracker overlay
 */
public final class GardenModule implements PixlyModule {
    private static final Pattern PEST_SPAWN = Pattern.compile("(?i)(?:YUCK!|EWW!|GROSS!|EW!)\\s*(\\d+)\\s*Pests? have spawned in Plot - ([^!]+)");
    private static final Pattern ALIVE_PESTS = Pattern.compile("Alive:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COPPER_REWARD = Pattern.compile("([\\d,]+)\\s*Copper", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM_QTY = Pattern.compile("^(.+?)\\s*x([\\d,]+)$");

    private final SkyBlockPriceService prices;

    private BoolSetting pestAlerts;
    private BoolSetting visitorProfit;
    private BoolSetting composterTracker;

    private volatile int activePests = 0;
    private volatile String lastPestPlot = "";
    private volatile String composterTime = "";
    private volatile String visitorsWaiting = "";

    public GardenModule(SkyBlockPriceService prices) {
        this.prices = prices;
    }

    @Override
    public String id() {
        return "garden";
    }

    @Override
    public String name() {
        return "Garden";
    }

    @Override
    public String description() {
        return "Pest alerts, Visitor BZ cost helper, and Composter tracker.";
    }

    @Override
    public String category() {
        return "Garden";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        pestAlerts = config.register(new BoolSetting(
                "garden.pest_alerts", ConfigCategory.FEATURES, "Garden",
                "Pest spawn alerts", "Sound alert and toast when pests spawn in a Garden plot.",
                true, "garden", "pest", "farming", "alert"
        ));
        visitorProfit = config.register(new BoolSetting(
                "garden.visitor_cost", ConfigCategory.FEATURES, "Garden",
                "Visitor cost overlay", "Show estimated Bazaar cost and Copper reward in Visitor menus.",
                true, "garden", "visitor", "copper", "bazaar", "profit"
        ));
        composterTracker = config.register(new BoolSetting(
                "garden.composter", ConfigCategory.FEATURES, "Garden",
                "Composter status", "Track active Composter time left from tablist.",
                true, "garden", "composter", "farming"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> onChat(e.clean()));
        eventBus.subscribe(ParserEvents.TabListUpdateEvent.class, e -> onTab(e.snapshot()));

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) {
                return;
            }
            if (container.getMenu().slots.size() < 34) {
                return;
            }
            ItemStack accept = container.getMenu().slots.get(29).getItem();
            if (accept.isEmpty() || !TextUtils.cleanSkyBlockText(accept.getHoverName().getString()).equalsIgnoreCase("Accept Offer")) {
                return;
            }
            //? if mc26_4 {
            ScreenEvents.afterExtract(screen).register((scr, graphics) ->
                    renderVisitorHelper(client.font, container, graphics));
            //?} else {
            /*ScreenEvents.afterExtract(screen).register((scr, graphics, mx, my, dt) ->
                    renderVisitorHelper(client.font, container, graphics));
            *///?}
        });
    }

    public HudElement createGardenOverlay() {
        return new HudElement(
                "garden_hud", "Garden",
                "Active pests, waiting visitors, and composter timer.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 72, 1.0f, 1.0f, HudStyle.COMPACT, false)
        ) {
            private String line() {
                StringBuilder sb = new StringBuilder();
                sb.append("Pests: ").append(activePests);
                if (!visitorsWaiting.isEmpty()) {
                    sb.append("  •  Visitors: ").append(visitorsWaiting);
                }
                if (composterTracker.get() && !composterTime.isEmpty()) {
                    sb.append("  •  Composter: ").append(composterTime);
                }
                return sb.toString();
            }

            @Override
            public boolean isVisibleInGame() {
                return super.isVisibleInGame() && PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT).contains("garden");
            }

            @Override
            public int width(Font font, boolean demo) {
                return Math.max(110, font.width(line()) + 16);
            }

            @Override
            public int height(Font font, boolean demo) {
                return 18;
            }

            @Override
            public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
                String t = line();
                drawCardFrame(g, x, y, width(font, demo), 18);
                g.text(font, t, x + 8, y + 5, activePests >= 4 ? ThemeManager.warning() : ThemeManager.textPrimary(), false);
            }
        };
    }

    private void onTab(TabListSnapshot tab) {
        TabListSnapshot.TabWidget pests = tab.widgets().get("Pests");
        if (pests != null) {
            for (String line : pests.lines()) {
                Matcher am = ALIVE_PESTS.matcher(line);
                if (am.find()) activePests = Integer.parseInt(am.group(1));
            }
        }
        TabListSnapshot.TabWidget visitors = tab.widgets().get("Visitors");
        if (visitors != null && !visitors.lines().isEmpty()) {
            visitorsWaiting = visitors.lines().getFirst().replace("(", "").replace(")", "").trim();
        }
        TabListSnapshot.TabWidget comp = tab.widgets().get("Composter");
        if (comp != null) {
            composterTime = comp.keyValues().getOrDefault("Time Left", composterTime);
        }
    }

    private void onChat(String clean) {
        if (!pestAlerts.get()) {
            return;
        }
        Matcher m = PEST_SPAWN.matcher(clean);
        if (m.find()) {
            int count = Integer.parseInt(m.group(1));
            lastPestPlot = m.group(2).trim();
            ToastManager.push(count + " pest(s) in " + lastPestPlot, ToastManager.Kind.WARNING, 3.5);
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 0.75f);
        }
    }

    private void renderVisitorHelper(Font font, AbstractContainerScreen<?> container, GuiGraphicsExtractor g) {
        if (!visitorProfit.get()) {
            return;
        }
        ParsedItem offer = ItemParser.parse(container.getMenu().slots.get(29).getItem());
        int copper = 0;
        double estCost = 0.0;
        for (String line : offer.loreLines()) {
            Matcher cm = COPPER_REWARD.matcher(line);
            if (cm.find()) {
                copper = (int) NumberFormatter.parseCompact(cm.group(1), copper);
            }
            Matcher qm = ITEM_QTY.matcher(line.trim());
            if (qm.find()) {
                int qty = (int) NumberFormatter.parseCompact(qm.group(2), 1);
                String normId = qm.group(1).trim().toUpperCase(Locale.ROOT).replace(' ', '_');
                double unit = prices.bestUnitPrice(normId);
                if (unit > 0) estCost += unit * qty;
            }
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) container;
        int bx = acc.pixly$leftPos() + acc.pixly$imageWidth() + 6;
        int by = acc.pixly$topPos() + 12;
        int bw = 136;
        int bh = copper > 0 ? 44 : 28;
        PixlyRenderer.drawPanel(g, bx, by, bw, bh, 4, ThemeManager.surface(), ThemeManager.border());
        g.text(font, "Cost: " + (estCost > 0 ? NumberFormatter.formatCompact(estCost) : "n/a"),
                bx + 8, by + 8, ThemeManager.textPrimary(), false);
        if (copper > 0) {
            double cpc = estCost > 0 ? estCost / copper : 0;
            g.text(font, copper + " Copper" + (cpc > 0 ? " (" + NumberFormatter.formatCompact(cpc) + "/c)" : ""),
                    bx + 8, by + 24, ThemeManager.textMuted(), false);
        }
    }
}
