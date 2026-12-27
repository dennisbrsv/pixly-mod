package dev.pixly.feature.economy;

import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.core.util.TextUtils;
import dev.pixly.feature.waypoints.WaypointsModule;
import dev.pixly.mixin.AbstractContainerScreenAccessor;
import dev.pixly.parser.ItemParser;
import dev.pixly.parser.ParsedItem;
import dev.pixly.parser.ParserEvents;
import dev.pixly.ui.render.ToastManager;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hub / Economy flagship features modeled after NEU, SkyHanni, and Skyblocker:
 * - Live Lowest BIN & Bazaar tooltips
 * - Order / Auction fill alerts
 * - Experimentation Table solvers (Chronomatron, Ultrasequencer, Superpairs memory)
 * - Diana / Mythological Ritual burrow echo waypoint helper
 */
public final class EconomyModule implements PixlyModule {
    private static final Pattern ORDER_FILLED = Pattern.compile("(?i)(?:\\[Bazaar].*was filled!|Your (?:Buy|Sell) Order for .+ was filled)");
    private static final Pattern AH_BOUGHT = Pattern.compile("(?i)(?:You purchased .+ for |.+ bought .+ for |You were outbid on )");
    private static final Pattern BURROW_MSG = Pattern.compile("(?i)(?:You dug out a Griffin Burrow|You finished the Griffin burrow chain)");
    private static final Pattern SUPERPAIRS_PAIR_COLORS = Pattern.compile("(?i)(?:Superpairs|Metaphysical Serum|Pairs)");

    private static final int[] PAIR_COLORS = {
            0xFF3B82F6, 0xFF22C55E, 0xFFF59E0B, 0xFFEF4444,
            0xFFA855F7, 0xFF06B6D4, 0xFFEC4899, 0xFF84CC16
    };

    private final SkyBlockPriceService prices = new SkyBlockPriceService();

    private BoolSetting priceTooltips;
    private BoolSetting marketAlerts;
    private BoolSetting experimentationSolvers;
    private BoolSetting dianaBurrowHelper;

    // Experimentation Table solver state
    private String lastExperimentTitle = "";
    private int lastExperimentRound = -1;
    private final List<Integer> chronomatronSeq = new ArrayList<>();
    private final Map<Integer, Integer> ultrasequencerOrder = new LinkedHashMap<>();
    private final Map<Integer, String> superpairsMemory = new HashMap<>();
    private boolean chronoInRememberPhase = false;
    private int chronoExpectedIndex = 0;

    @Override
    public String id() {
        return "hub_economy";
    }

    @Override
    public String name() {
        return "Hub & Economy";
    }

    @Override
    public String description() {
        return "Live LBIN/BZ tooltips, Experimentation solvers, AH/BZ alerts, and Diana.";
    }

    @Override
    public String category() {
        return "Hub";
    }

    public SkyBlockPriceService prices() {
        return prices;
    }

    @Override
    public void registerSettings(ConfigManager config) {
        priceTooltips = config.register(new BoolSetting(
                "hub.price_tooltips", ConfigCategory.FEATURES, "Hub",
                "Live LBIN / BZ tooltips", "Show Lowest BIN and Bazaar insta-buy/sell prices on items.",
                true, "hub", "economy", "price", "lbin", "bazaar", "bz", "ah"
        ));
        marketAlerts = config.register(new BoolSetting(
                "hub.market_alerts", ConfigCategory.FEATURES, "Hub",
                "AH / BZ fill alerts", "Toast and sound alert when Bazaar orders fill or auctions sell/outbid.",
                true, "hub", "bazaar", "auction", "alert"
        ));
        experimentationSolvers = config.register(new BoolSetting(
                "hub.experiment_solvers", ConfigCategory.FEATURES, "Hub",
                "Experimentation solvers", "Solve Chronomatron, Ultrasequencer, and remember Superpairs slots.",
                true, "hub", "experiments", "chronomatron", "ultrasequencer", "superpairs", "solver"
        ));
        dianaBurrowHelper = config.register(new BoolSetting(
                "hub.diana_helper", ConfigCategory.FEATURES, "Hub",
                "Diana burrow helper", "Clear completed burrow pins and assist Ancestral Spade tracking.",
                true, "hub", "diana", "griffin", "burrow", "mythological"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        prices.start();

        // Live LBIN / Bazaar tooltips
        ItemTooltipCallback.EVENT.register((stack, ctx, flag, lines) -> {
            if (!priceTooltips.get()) {
                return;
            }
            ParsedItem item = ItemParser.parse(stack);
            if (!item.isSkyBlockItem()) {
                return;
            }
            SkyBlockPriceService.BazaarPrice bz = prices.bazaarPrice(item.skyBlockId());
            if (bz != null && (bz.instaBuy() > 0 || bz.instaSell() > 0)) {
                lines.add(Component.literal("§8BZ Buy: §6" + NumberFormatter.formatCompact(bz.instaBuy())
                        + " §8| Sell: §a" + NumberFormatter.formatCompact(bz.instaSell())));
                if (item.count() > 1 && bz.instaSell() > 0) {
                    lines.add(Component.literal("§8Stack (x" + item.count() + "): §e"
                            + NumberFormatter.formatCompact(bz.instaSell() * item.count())));
                }
                return;
            }
            Double lbin = prices.lowestBinPrice(item.skyBlockId());
            if (lbin != null && lbin > 0) {
                lines.add(Component.literal("§8Lowest BIN: §6" + NumberFormatter.formatCompact(lbin)));
            }
        });

        // Order fill & Diana chat alerts
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> {
            Minecraft mc = Minecraft.getInstance();
            String clean = e.clean();
            if (marketAlerts.get()) {
                if (ORDER_FILLED.matcher(clean).find() || AH_BOUGHT.matcher(clean).find()) {
                    ToastManager.push(TextUtils.truncate(clean, 52), ToastManager.Kind.INFO, 3.0);
                    if (mc.player != null) {
                        mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55f, 1.25f);
                    }
                }
            }
            if (dianaBurrowHelper.get() && BURROW_MSG.matcher(clean).find()) {
                WaypointsModule.clearTemporary("Burrow");
            }
        });

        // Experimentation Table GUI solvers
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) {
                return;
            }
            String title = TextUtils.cleanSkyBlockText(container.getTitle().getString());
            if (!title.equals(lastExperimentTitle)) {
                resetExperiments();
                lastExperimentTitle = title;
            }
            if (!title.startsWith("Chronomatron") && !title.startsWith("Ultrasequencer") && !title.startsWith("Superpairs")) {
                return;
            }
            //? if mc26_4 {
            ScreenEvents.afterExtract(screen).register((scr, graphics) ->
                    renderExperimentSolver(client, container, title, graphics));
            //?} else {
            /*ScreenEvents.afterExtract(screen).register((scr, graphics, mx, my, dt) ->
                    renderExperimentSolver(client, container, title, graphics));
            *///?}
            if (title.startsWith("Chronomatron")) {
                ScreenMouseEvents.afterMouseClick(screen).register((scr, event, consumed) -> {
                    onChronomatronClick(container, event.x(), event.y());
                    return consumed;
                });
            }
        });
    }

    @Override
    public void onWorldReset() {
        resetExperiments();
    }

    private void resetExperiments() {
        lastExperimentRound = -1;
        chronomatronSeq.clear();
        ultrasequencerOrder.clear();
        superpairsMemory.clear();
        chronoInRememberPhase = false;
        chronoExpectedIndex = 0;
    }

    private void renderExperimentSolver(
            Minecraft client, AbstractContainerScreen<?> container, String title, GuiGraphicsExtractor g
    ) {
        if (!experimentationSolvers.get()) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) container;
        int left = acc.pixly$leftPos();
        int top = acc.pixly$topPos();

        if (title.startsWith("Chronomatron")) {
            solveChronomatron(client, container, g, left, top);
        } else if (title.startsWith("Ultrasequencer")) {
            solveUltrasequencer(client, container, g, left, top);
        } else if (title.startsWith("Superpairs")) {
            solveSuperpairs(client, container, g, left, top);
        }
    }

    private void solveChronomatron(
            Minecraft client, AbstractContainerScreen<?> container, GuiGraphicsExtractor g, int left, int top
    ) {
        ItemStack timerStack = container.getMenu().slots.size() > 49 ? container.getMenu().slots.get(49).getItem() : ItemStack.EMPTY;
        String timerName = TextUtils.cleanSkyBlockText(timerStack.getHoverName().getString());
        boolean remember = timerName.toLowerCase(Locale.ROOT).contains("remember");

        if (remember && !chronoInRememberPhase) {
            // Transitioned into remember phase: reset click cursor
            chronoInRememberPhase = true;
            chronoExpectedIndex = 0;
        } else if (!remember && chronoInRememberPhase) {
            chronoInRememberPhase = false;
        }

        // Detect newly lit (enchantment glint / terracotta/stained) slot in rows 1-4
        if (remember) {
            int round = container.getMenu().slots.size() > 4 ? container.getMenu().slots.get(4).getItem().getCount() : -1;
            if (round != lastExperimentRound) {
                for (Slot slot : container.getMenu().slots) {
                    if (slot.index < 9 || slot.index >= 45) continue;
                    if (slot.getItem().hasFoil()) {
                        chronomatronSeq.add(slot.index);
                        lastExperimentRound = round;
                        break;
                    }
                }
            }
            return;
        }

        // Draw sequence numbers on memorized slots
        Map<Integer, List<Integer>> bySlot = new HashMap<>();
        for (int i = 0; i < chronomatronSeq.size(); i++) {
            bySlot.computeIfAbsent(chronomatronSeq.get(i), k -> new ArrayList<>()).add(i + 1);
        }
        for (Map.Entry<Integer, List<Integer>> e : bySlot.entrySet()) {
            if (e.getKey() >= container.getMenu().slots.size()) continue;
            Slot slot = container.getMenu().slots.get(e.getKey());
            int sx = left + slot.x;
            int sy = top + slot.y;
            boolean isNext = e.getValue().contains(chronoExpectedIndex + 1);
            g.outline(sx, sy, 16, 16, isNext ? 0xFF22C55E : 0xFF3B82F6);
            String label = String.valueOf(e.getValue().getFirst());
            g.text(client.font, label, sx + 2, sy + 2, isNext ? 0xFF4ADE80 : 0xFFFFFFFF, true);
        }
    }

    private void onChronomatronClick(AbstractContainerScreen<?> container, double mouseX, double mouseY) {
        if (!experimentationSolvers.get() || chronoInRememberPhase || chronoExpectedIndex >= chronomatronSeq.size()) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) container;
        int expectedSlotIdx = chronomatronSeq.get(chronoExpectedIndex);
        if (expectedSlotIdx < 0 || expectedSlotIdx >= container.getMenu().slots.size()) {
            return;
        }
        Slot slot = container.getMenu().slots.get(expectedSlotIdx);
        int sx = acc.pixly$leftPos() + slot.x;
        int sy = acc.pixly$topPos() + slot.y;
        if (mouseX >= sx && mouseX < sx + 16 && mouseY >= sy && mouseY < sy + 16) {
            chronoExpectedIndex++;
        }
    }

    private void solveUltrasequencer(
            Minecraft client, AbstractContainerScreen<?> container, GuiGraphicsExtractor g, int left, int top
    ) {
        ItemStack center = container.getMenu().slots.size() > 49 ? container.getMenu().slots.get(49).getItem() : ItemStack.EMPTY;
        String centerName = TextUtils.cleanSkyBlockText(center.getHoverName().getString()).toLowerCase(Locale.ROOT);
        boolean remember = centerName.contains("remember");

        if (remember) {
            ultrasequencerOrder.clear();
            for (Slot slot : container.getMenu().slots) {
                if (slot.index < 9 || slot.index >= 45 || slot.getItem().isEmpty()) continue;
                String id = BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString().toLowerCase(Locale.ROOT);
                if (!id.contains("glass_pane")) {
                    ultrasequencerOrder.put(slot.getItem().getCount(), slot.index);
                }
            }
            return;
        }

        // Show exact click numbers during input phase
        for (Map.Entry<Integer, Integer> e : ultrasequencerOrder.entrySet()) {
            int order = e.getKey();
            int slotIdx = e.getValue();
            if (slotIdx >= container.getMenu().slots.size()) continue;
            Slot slot = container.getMenu().slots.get(slotIdx);
            if (!slot.getItem().isEmpty()
                    && !BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString().toLowerCase(Locale.ROOT).contains("stained_glass")) {
                continue;
            }
            int sx = left + slot.x;
            int sy = top + slot.y;
            g.outline(sx, sy, 16, 16, order == 1 ? 0xFF22C55E : 0xFF3B82F6);
            String txt = String.valueOf(order);
            g.text(client.font, txt, sx + (16 - client.font.width(txt)) / 2, sy + 4,
                    order == 1 ? 0xFF4ADE80 : 0xFFFFFFFF, true);
        }
    }

    private void solveSuperpairs(
            Minecraft client, AbstractContainerScreen<?> container, GuiGraphicsExtractor g, int left, int top
    ) {
        // Record any currently revealed non-pane slot into memory
        for (Slot slot : container.getMenu().slots) {
            if (slot.index < 9 || slot.index >= 45 || slot.getItem().isEmpty()) continue;
            String id = BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString().toLowerCase(Locale.ROOT);
            ParsedItem parsed = ItemParser.parse(slot.getItem());
            String name = parsed.cleanName();
            if (!id.contains("stained_glass") && !name.equalsIgnoreCase("Click a second button!")
                    && !name.equalsIgnoreCase("Click any button!") && !name.equalsIgnoreCase("?")) {
                // Include first lore line + count so distinct Enchanted Books don't collide!
                String detail = parsed.loreLines().isEmpty() ? "" : parsed.loreLines().getFirst();
                superpairsMemory.put(slot.index, id + "|" + slot.getItem().getCount() + "|" + name + "|" + detail);
            }
        }

        // Group known items by name to highlight discovered pairs
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : superpairsMemory.entrySet()) {
            groups.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).add(e.getKey());
        }
        int colorIdx = 0;
        for (List<Integer> slots : groups.values()) {
            if (slots.size() < 2) continue;
            int col = PAIR_COLORS[colorIdx++ % PAIR_COLORS.length];
            for (int idx : slots) {
                if (idx >= container.getMenu().slots.size()) continue;
                Slot slot = container.getMenu().slots.get(idx);
                g.outline(left + slot.x, top + slot.y, 16, 16, col);
            }
        }
    }
}
