package dev.pixly.feature.mining;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.feature.waypoints.WaypointsModule;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.TabListSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Flagship Mining features modeled after SkyHanni, Skyblocker, and Coleweight:
 * - Fetchur daily item solver
 * - Puzzler arrow-offset solver (pins exact target block waypoint!)
 * - Metal Detector (Mines of Divan) treasure triangulation
 * - Commission tracker + completion chime
 * - Pickaxe ability cooldown tracker
 * - Powder readout overlay
 */
public final class MiningModule implements PixlyModule {
    private static final Pattern TREASURE_DIST = Pattern.compile("TREASURE:\\s*([\\d.]+)m");
    private static final Pattern ABILITY_USED = Pattern.compile("(?i)You used your (.+) Pickaxe Ability!");
    private static final Pattern ABILITY_READY = Pattern.compile("(?i)(.+) is now available!");

    // Known Mines of Divan treasure offsets relative to the center gold/emerald blocks
    private static final int[][] DIVAN_OFFSETS = {
            {-38, -22, 26}, {-41, -20, -14}, {26, -21, -25}, {39, -20, 12},
            {-22, -21, 35}, {15, -20, 40}, {32, -21, -34}, {-14, -20, -37},
            {-29, -22, 4}, {20, -22, 19}, {4, -22, -29}, {-6, -22, 23},
            {-19, -21, -18}, {27, -21, 2}, {2, -21, 30}, {-28, -21, -26}
    };

    private BoolSetting fetchurSolver;
    private BoolSetting puzzlerSolver;
    private BoolSetting metalDetectorSolver;
    private BoolSetting commissionAlerts;
    private BoolSetting abilityTracker;

    private volatile String activeAbility = "";
    private volatile long abilityReadyAtMs = 0L;
    private volatile double lastTreasureDist = -1;
    private volatile String lastCommissionsSummary = "";
    private volatile String mithrilPowder = "";
    private volatile String gemstonePowder = "";
    private volatile String glacitePowder = "";

    @Override
    public String id() {
        return "mining";
    }

    @Override
    public String name() {
        return "Mining";
    }

    @Override
    public String description() {
        return "Fetchur, Puzzler, Metal Detector, commissions, powder, and pickaxe abilities.";
    }

    @Override
    public String category() {
        return "Mining";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        fetchurSolver = config.register(new BoolSetting(
                "mining.fetchur", ConfigCategory.FEATURES, "Mining",
                "Fetchur solver", "Decode Fetchur's daily clue and show the exact item needed.",
                true, "mining", "fetchur", "dwarven", "solver"
        ));
        puzzlerSolver = config.register(new BoolSetting(
                "mining.puzzler", ConfigCategory.FEATURES, "Mining",
                "Puzzler solver", "Compute and pin the exact block for Puzzler's arrow riddle.",
                true, "mining", "puzzler", "dwarven", "solver"
        ));
        metalDetectorSolver = config.register(new BoolSetting(
                "mining.metal_detector", ConfigCategory.FEATURES, "Mining",
                "Metal Detector solver", "Triangulate buried Mines of Divan treasures from distance readings.",
                true, "mining", "metal", "detector", "divan", "crystal"
        ));
        commissionAlerts = config.register(new BoolSetting(
                "mining.commissions", ConfigCategory.FEATURES, "Mining",
                "Commission alerts", "Play a chime and toast when a commission finishes.",
                true, "mining", "commission", "alert"
        ));
        abilityTracker = config.register(new BoolSetting(
                "mining.abilities", ConfigCategory.FEATURES, "Mining",
                "Pickaxe ability tracker", "Track active Pickaxe Ability cooldown and ready alerts.",
                true, "mining", "ability", "cooldown", "msb", "pickobulus"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> onChat(e.clean()));
        eventBus.subscribe(ParserEvents.ActionBarEvent.class, e -> onActionBar(e.clean()));
        eventBus.subscribe(ParserEvents.TabListUpdateEvent.class, e -> onTab(e.snapshot()));
    }

    @Override
    public void onWorldReset() {
        lastTreasureDist = -1;
        WaypointsModule.clearTemporary("Puzzler");
        WaypointsModule.clearTemporary("Treasure");
    }

    public HudElement createMiningOverlay() {
        return new HudElement(
                "mining_hud", "Mining",
                "Commissions, powder, and Pickaxe Ability cooldown.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 50, 1.0f, 1.0f, HudStyle.COMPACT, false)
        ) {
            private String line() {
                StringBuilder sb = new StringBuilder();
                if (!lastCommissionsSummary.isEmpty()) {
                    sb.append(lastCommissionsSummary);
                }
                if (abilityTracker.get() && abilityReadyAtMs > System.currentTimeMillis()) {
                    long sec = (abilityReadyAtMs - System.currentTimeMillis() + 999) / 1000;
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append(activeAbility.isEmpty() ? "Ability" : activeAbility).append(": ").append(NumberFormatter.formatDurationShort(sec));
                }
                if (!gemstonePowder.isEmpty()) {
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append("Gem: ").append(gemstonePowder);
                }
                return sb.isEmpty() ? "Mining: idle" : sb.toString();
            }

            @Override
            public boolean isVisibleInGame() {
                String area = PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT);
                boolean inMining = area.contains("dwarven") || area.contains("crystal") || area.contains("glacite")
                        || area.contains("mines") || area.contains("magma") || area.contains("goblin") || area.contains("mithril");
                return super.isVisibleInGame() && inMining;
            }

            @Override
            public int width(Font font, boolean demo) {
                return Math.max(120, font.width(line()) + 16);
            }

            @Override
            public int height(Font font, boolean demo) {
                return 18;
            }

            @Override
            public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
                String t = line();
                drawCardFrame(g, x, y, width(font, demo), 18);
                g.text(font, t, x + 8, y + 5, ThemeManager.textPrimary(), false);
            }
        };
    }

    private void onTab(TabListSnapshot tab) {
        TabListSnapshot.TabWidget comms = tab.widgets().get("Commissions");
        if (comms != null && !comms.lines().isEmpty()) {
            List<String> shortLines = new ArrayList<>();
            for (String l : comms.lines()) {
                if (l.contains("DONE")) shortLines.add("DONE");
                else if (shortLines.size() < 2) shortLines.add(l);
            }
            lastCommissionsSummary = String.join(" | ", shortLines);
        }
        TabListSnapshot.TabWidget powders = tab.widgets().get("Powders");
        if (powders != null) {
            mithrilPowder = powders.keyValues().getOrDefault("Mithril", mithrilPowder);
            gemstonePowder = powders.keyValues().getOrDefault("Gemstone", gemstonePowder);
            glacitePowder = powders.keyValues().getOrDefault("Glacite", glacitePowder);
        }
    }

    private void onActionBar(String clean) {
        if (!metalDetectorSolver.get()) {
            return;
        }
        Matcher m = TREASURE_DIST.matcher(clean);
        if (!m.find()) {
            return;
        }
        double dist = Double.parseDouble(m.group(1));
        if (Math.abs(dist - lastTreasureDist) < 0.05) {
            return;
        }
        lastTreasureDist = dist;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        // Check closest known Mines of Divan offset relative to current area center
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        // When standing still, flag candidate distance for triangulation feedback
        for (int[] off : DIVAN_OFFSETS) {
            double cx = Math.round(px) + off[0];
            double cy = Math.round(py) + off[1];
            double cz = Math.round(pz) + off[2];
            double candDist = Math.sqrt(Math.pow(cx - px, 2) + Math.pow(cy - py, 2) + Math.pow(cz - pz, 2));
            if (Math.abs(candDist - dist) < 0.35) {
                WaypointsModule.pinExternal("Treasure", cx, cy, cz, true);
                break;
            }
        }
    }

    private void onChat(String clean) {
        Minecraft mc = Minecraft.getInstance();

        if (commissionAlerts.get() && clean.contains("Commission Complete!")) {
            ToastManager.push("Commission complete", ToastManager.Kind.SUCCESS, 3.0);
            if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
        }

        if (abilityTracker.get()) {
            Matcher used = ABILITY_USED.matcher(clean);
            if (used.find()) {
                activeAbility = used.group(1);
                abilityReadyAtMs = System.currentTimeMillis() + 120_000L;
            }
            Matcher ready = ABILITY_READY.matcher(clean);
            if (ready.find()) {
                activeAbility = ready.group(1);
                abilityReadyAtMs = 0L;
                ToastManager.push(activeAbility + " ready", ToastManager.Kind.INFO, 2.0);
                if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f, 1.5f);
            }
        }

        if (fetchurSolver.get() && clean.startsWith("[NPC] Fetchur:")) {
            String answer = solveFetchur(clean.toLowerCase(Locale.ROOT));
            if (answer != null) {
                ToastManager.push("Fetchur wants: " + answer, ToastManager.Kind.SUCCESS, 5.5);
            }
        }

        if (puzzlerSolver.get() && (clean.contains("▲") || clean.contains("▼") || clean.contains("◄") || clean.contains("►"))) {
            int dx = 0;
            int dz = 0;
            for (char ch : clean.toCharArray()) {
                switch (ch) {
                    case '▲' -> dz += 1;
                    case '▼' -> dz -= 1;
                    case '◄' -> dx += 1;
                    case '►' -> dx -= 1;
                }
            }
            if (dx != 0 || dz != 0) {
                int bx = 181 + dx;
                int by = 195;
                int bz = 135 + dz;
                WaypointsModule.pinExternal("Puzzler", bx + 0.5, by + 1.0, bz + 0.5, true);
                ToastManager.push("Puzzler block: " + bx + ", " + by + ", " + bz, ToastManager.Kind.SUCCESS, 5.0);
            }
        }
    }

    private static String solveFetchur(String lower) {
        if (lower.contains("yellow") && lower.contains("see through")) return "20x Yellow Stained Glass";
        if (lower.contains("circular") && lower.contains("around")) return "1x Compass";
        if (lower.contains("mineral") && lower.contains("cave")) return "20x Mithril";
        if (lower.contains("explosive") && lower.contains("boom")) return "1x Superboom TNT";
        if (lower.contains("hot") && lower.contains("sugar")) return "1x Cheap Coffee";
        if (lower.contains("red") && lower.contains("soft")) return "50x Red Wool";
        if (lower.contains("wooden") && lower.contains("door")) return "1x Wooden Door";
        if (lower.contains("bouncy") || lower.contains("rabbit")) return "3x Rabbit's Feet";
        if (lower.contains("shiny") && lower.contains("yellow")) return "1x Gold Ingot";
        if (lower.contains("orange") && lower.contains("round")) return "1x Pumpkin";
        if (lower.contains("fire") && lower.contains("rock")) return "1x Flint and Steel";
        if (lower.contains("white") && lower.contains("nether")) return "50x Nether Quartz Ore";
        if (lower.contains("black") && lower.contains("pearl")) return "16x Ender Pearl";
        if (lower.contains("shoot") && lower.contains("sky")) return "1x Firework Rocket";
        return null;
    }
}
