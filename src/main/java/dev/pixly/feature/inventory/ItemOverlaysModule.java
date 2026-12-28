package dev.pixly.feature.inventory;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.mixin.AbstractContainerScreenAccessor;
import dev.pixly.parser.ItemParser;
import dev.pixly.parser.ParsedItem;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal container & inventory overlays:
 * - Subtle rarity backgrounds
 * - Dungeon star & recombobulated corner markers
 * - Pet level indicators
 * - Ctrl+F live container search dimming
 * - Protected item drop guard & manual slot locking (press L over a slot)
 */
public final class ItemOverlaysModule implements PixlyModule {
    private static final Pattern PET_LEVEL = Pattern.compile("\\[Lvl (\\d+)]");

    private BoolSetting rarityHighlight;
    private BoolSetting showStarsAndRecomb;
    private BoolSetting showPetLevel;
    private BoolSetting searchHighlight;
    private BoolSetting protectValuableDrops;

    private final Set<Integer> lockedPlayerSlots = new HashSet<>();
    private final Path locksFile = FabricLoader.getInstance().getConfigDir().resolve("pixly").resolve("slot-locks.txt");

    private boolean searchActive = false;
    private String searchQuery = "";

    @Override
    public String id() {
        return "item_overlays";
    }

    @Override
    public String name() {
        return "Inventory & Slots";
    }

    @Override
    public String description() {
        return "Rarity tints, stars, pet levels, Ctrl+F search, and drop protection.";
    }

    @Override
    public String category() {
        return "Inventory";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        rarityHighlight = config.register(new BoolSetting(
                "inv.rarity_bg", ConfigCategory.FEATURES, "Inventory",
                "Rarity slot tint", "Draw a subtle colored border/tint behind SkyBlock items.",
                true, "rarity", "slot", "color"
        ));
        showStarsAndRecomb = config.register(new BoolSetting(
                "inv.stars_recomb", ConfigCategory.FEATURES, "Inventory",
                "Stars & recomb dots", "Show compact star count and recombobulated dot on slots.",
                true, "stars", "recomb", "dungeon"
        ));
        showPetLevel = config.register(new BoolSetting(
                "inv.pet_level", ConfigCategory.FEATURES, "Inventory",
                "Pet level badge", "Display pet level directly on pet item slots.",
                true, "pet", "level"
        ));
        searchHighlight = config.register(new BoolSetting(
                "inv.ctrl_f_search", ConfigCategory.FEATURES, "Inventory",
                "Container search (Ctrl+F)", "Dim slots that do not match the search box in menus/chests.",
                true, "search", "find", "ctrl", "highlight"
        ));
        protectValuableDrops = config.register(new BoolSetting(
                "inv.drop_protect", ConfigCategory.FEATURES, "Inventory",
                "Protect valuable drops", "Block pressing Drop (Q) on starred, recombobulated, Legendary+, or locked items.",
                true, "lock", "drop", "protect", "safe"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        loadLocks();

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) {
                searchActive = false;
                searchQuery = "";
                return;
            }
            searchActive = false;
            searchQuery = "";

            //? if mc26_4 {
            ScreenEvents.afterExtract(screen).register((scr, graphics) ->
                    renderContainerOverlays(client, container, graphics, graphics.mouseX(), graphics.mouseY()));
            //?} else {
            /*ScreenEvents.afterExtract(screen).register((scr, graphics, mouseX, mouseY, tickDelta) ->
                    renderContainerOverlays(client, container, graphics, mouseX, mouseY));
            *///?}

            ScreenKeyboardEvents.allowKeyPress(screen).register((scr, event) ->
                    handleKeyPress(client, container, event));
        });
    }

    private boolean handleKeyPress(Minecraft client, AbstractContainerScreen<?> container, KeyEvent event) {
        int key = event.key();

        // Ctrl+F toggles container search box
        if (searchHighlight.get() && (event.modifiers() & InputConstants.MOD_CONTROL) != 0 && key == InputConstants.KEY_F) {
            searchActive = !searchActive;
            if (!searchActive) {
                searchQuery = "";
            }
            return false;
        }

        if (searchActive) {
            if (key == InputConstants.KEY_ESCAPE) {
                searchActive = false;
                searchQuery = "";
                return false;
            }
            if (key == InputConstants.KEY_BACKSPACE) {
                if (!searchQuery.isEmpty()) {
                    searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                }
                return false;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                searchActive = false;
                return false;
            }
            char ch = keyToChar(key, (event.modifiers() & InputConstants.MOD_SHIFT) != 0);
            if (ch != 0 && searchQuery.length() < 24) {
                searchQuery += ch;
                return false;
            }
            return false;
        }

        // Toggle lock on hovered player slot with 'L'
        if (key == InputConstants.KEY_L && client.player != null) {
            Slot hovered = findHoveredSlot(client, container);
            if (hovered != null && hovered.container == client.player.getInventory()) {
                int idx = hovered.getContainerSlot();
                if (!lockedPlayerSlots.remove(idx)) {
                    lockedPlayerSlots.add(idx);
                    ToastManager.push("Locked slot", ToastManager.Kind.INFO, 1.4);
                } else {
                    ToastManager.push("Unlocked slot", ToastManager.Kind.INFO, 1.4);
                }
                saveLocks();
                return false;
            }
        }

        // Block Drop key on locked or valuable SkyBlock items
        if (protectValuableDrops.get() && keyMatchesDrop(client, key)) {
            Slot hovered = findHoveredSlot(client, container);
            if (hovered != null && hovered.hasItem()) {
                boolean isLocked = client.player != null
                        && hovered.container == client.player.getInventory()
                        && lockedPlayerSlots.contains(hovered.getContainerSlot());
                if (isLocked || isValuable(ItemParser.parse(hovered.getItem()))) {
                    ToastManager.push(isLocked ? "Slot is locked (L)" : "Blocked dropping valuable item",
                            ToastManager.Kind.WARNING, 1.8);
                    if (client.player != null) {
                        client.player.playSound(SoundEvents.VILLAGER_NO, 0.45f, 1.1f);
                    }
                    return false;
                }
            }
        }
        return true;
    }

    private void renderContainerOverlays(
            Minecraft client, AbstractContainerScreen<?> container, GuiGraphicsExtractor g, int mouseX, int mouseY
    ) {
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) container;
        int left = acc.pixly$leftPos();
        int top = acc.pixly$topPos();
        String filter = searchQuery.trim().toLowerCase(Locale.ROOT);
        boolean dimEnabled = searchHighlight.get() && !filter.isEmpty();

        for (Slot slot : container.getMenu().slots) {
            int sx = left + slot.x;
            int sy = top + slot.y;
            boolean isLocked = client.player != null
                    && slot.container == client.player.getInventory()
                    && lockedPlayerSlots.contains(slot.getContainerSlot());

            if (isLocked) {
                g.outline(sx, sy, 16, 16, 0xCCEF4444);
            }

            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) {
                continue;
            }

            ParsedItem parsed = ItemParser.parse(stack);
            if (parsed.isSkyBlockItem() || !parsed.rarity().isEmpty()) {
                if (rarityHighlight.get() && !parsed.rarity().isEmpty()) {
                    int col = rarityColor(parsed.rarity());
                    if (col != 0) {
                        g.fill(sx, sy, sx + 16, sy + 16, (col & 0x00FFFFFF) | 0x33000000);
                    }
                }
                if (showStarsAndRecomb.get()) {
                    if (parsed.recombobulated()) {
                        g.fill(sx + 13, sy + 1, sx + 15, sy + 3, 0xFFFFB800);
                    }
                    if (parsed.stars() > 0) {
                        String stars = parsed.stars() > 5 ? parsed.stars() + "*" : "*".repeat(Math.min(5, parsed.stars()));
                        g.pose().pushMatrix();
                        g.pose().translate(sx + 1, sy + 1);
                        g.pose().scale(0.6f, 0.6f);
                        g.text(client.font, stars, 0, 0, parsed.stars() > 5 ? 0xFFFF5555 : 0xFFFFD54F, true);
                        g.pose().popMatrix();
                    }
                }
                if (showPetLevel.get()) {
                    Matcher pm = PET_LEVEL.matcher(parsed.cleanName());
                    if (pm.find()) {
                        String lvl = pm.group(1);
                        g.pose().pushMatrix();
                        g.pose().translate(sx + 1, sy + 10);
                        g.pose().scale(0.65f, 0.65f);
                        g.text(client.font, lvl, 0, 0, 0xFFFFFFFF, true);
                        g.pose().popMatrix();
                    }
                }
            }

            if (dimEnabled) {
                boolean matches = parsed.cleanName().toLowerCase(Locale.ROOT).contains(filter)
                        || parsed.skyBlockId().toLowerCase(Locale.ROOT).contains(filter)
                        || parsed.loreLines().stream().anyMatch(l -> l.toLowerCase(Locale.ROOT).contains(filter));
                if (!matches) {
                    g.fill(sx, sy, sx + 16, sy + 16, 0xBF0B0D12);
                } else {
                    g.outline(sx - 1, sy - 1, 18, 18, ThemeManager.accent());
                }
            }
        }

        // Minimal flat search bar underneath the container when active
        if (searchHighlight.get() && (searchActive || !searchQuery.isEmpty())) {
            int bw = 160;
            int bh = 18;
            int bx = left + (acc.pixly$imageWidth() - bw) / 2;
            int by = top + acc.pixly$imageHeight() + 6;
            PixlyRenderer.drawPanel(g, bx, by, bw, bh, 4, ThemeManager.surface(),
                    searchActive ? ThemeManager.accent() : ThemeManager.border());
            boolean cursor = searchActive && ((int) (PixlyRenderer.nowSeconds() * 2) % 2 == 0);
            String txt = searchQuery.isEmpty() ? "Search items..." : searchQuery;
            g.text(client.font, PixlyRenderer.trimToWidth(client.font, txt, bw - 14) + (cursor ? "|" : ""),
                    bx + 6, by + 5, searchQuery.isEmpty() ? ThemeManager.textDim() : ThemeManager.textPrimary(), false);
        }
    }

    private Slot findHoveredSlot(Minecraft client, AbstractContainerScreen<?> container) {
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) container;
        double mx = client.mouseHandler.getScaledXPos(client.getWindow());
        double my = client.mouseHandler.getScaledYPos(client.getWindow());
        int left = acc.pixly$leftPos();
        int top = acc.pixly$topPos();
        for (Slot slot : container.getMenu().slots) {
            int sx = left + slot.x;
            int sy = top + slot.y;
            if (mx >= sx - 1 && mx < sx + 17 && my >= sy - 1 && my < sy + 17) {
                return slot;
            }
        }
        return null;
    }

    private static boolean keyMatchesDrop(Minecraft client, int key) {
        return key == KeyMappingHelper.getBoundKeyOf(client.options.keyDrop).getValue();
    }

    private static boolean isValuable(ParsedItem item) {
        if (item.isEmpty() || !item.isSkyBlockItem()) {
            return false;
        }
        if (item.recombobulated() || item.stars() > 0) {
            return true;
        }
        return switch (item.rarity()) {
            case "LEGENDARY", "MYTHIC", "DIVINE", "SPECIAL", "VERY SPECIAL", "ULTIMATE", "ADMIN" -> true;
            default -> false;
        };
    }

    private static int rarityColor(String rarity) {
        return switch (rarity.toUpperCase(Locale.ROOT)) {
            case "COMMON" -> 0xFFFFFFFF;
            case "UNCOMMON" -> 0xFF55FF55;
            case "RARE" -> 0xFF5555FF;
            case "EPIC" -> 0xFFAA00AA;
            case "LEGENDARY" -> 0xFFFFAA00;
            case "MYTHIC" -> 0xFFFF55FF;
            case "DIVINE" -> 0xFF55FFFF;
            case "SPECIAL", "VERY SPECIAL" -> 0xFFFF5555;
            default -> 0;
        };
    }

    private static char keyToChar(int key, boolean shift) {
        if (key >= InputConstants.KEY_A && key <= InputConstants.KEY_Z) {
            char c = (char) ('a' + (key - InputConstants.KEY_A));
            return shift ? Character.toUpperCase(c) : c;
        }
        if (key >= InputConstants.KEY_0 && key <= InputConstants.KEY_9) {
            return (char) ('0' + (key - InputConstants.KEY_0));
        }
        if (key == InputConstants.KEY_SPACE) {
            return ' ';
        }
        if (key == InputConstants.KEY_MINUS) {
            return shift ? '_' : '-';
        }
        return 0;
    }

    private void loadLocks() {
        if (!Files.exists(locksFile)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(locksFile, StandardCharsets.UTF_8)) {
                String t = line.trim();
                if (!t.isEmpty()) {
                    lockedPlayerSlots.add(Integer.parseInt(t));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void saveLocks() {
        try {
            Files.createDirectories(locksFile.getParent());
            StringBuilder sb = new StringBuilder();
            for (Integer slot : lockedPlayerSlots) {
                sb.append(slot).append('\n');
            }
            Files.writeString(locksFile, sb.toString(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }
}
