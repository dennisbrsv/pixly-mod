package dev.pixly.feature.mining;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.feature.waypoints.WaypointsModule;
import dev.pixly.parser.ParsedEntity;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.TabListSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.hud.TextLineHudElement;
import dev.pixly.ui.render.ToastManager;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mining module delegating exact Fetchur, Puzzler, and Metal Detector math to {@link MiningSolvers}.
 */
public final class MiningModule implements PixlyModule {
    private static final Pattern ABILITY_USED = Pattern.compile("(?i)You used your (.+) Pickaxe Ability!");
    private static final Pattern ABILITY_READY = Pattern.compile("(?i)(.+) is now available!");

    private BoolSetting fetchurSolver;
    private BoolSetting puzzlerSolver;
    private BoolSetting metalDetectorSolver;
    private BoolSetting commissionAlerts;
    private BoolSetting abilityTracker;

    private volatile String activeAbility = "";
    private volatile long abilityReadyAtMs = 0L;
    private volatile MiningSolvers.BlockCoord minesCenter = null;
    private volatile double lastTreasureDist = -1;
    private volatile String lastCommissionsSummary = "";
    private volatile String gemstonePowder = "";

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
        return "Fetchur, Puzzler, Metal Detector (Keeper triangulation), commissions & abilities.";
    }

    @Override
    public String category() {
        return "Mining";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        fetchurSolver = config.register(new BoolSetting(
                "mining.fetchur", ConfigCategory.FEATURES, "Mining",
                "Fetchur solver", "Decode all 12 Fetchur daily clues and show the exact item needed.",
                true, "mining", "fetchur", "dwarven", "solver"
        ));
        puzzlerSolver = config.register(new BoolSetting(
                "mining.puzzler", ConfigCategory.FEATURES, "Mining",
                "Puzzler solver", "Compute and pin the exact block for Puzzler's arrow riddle.",
                true, "mining", "puzzler", "dwarven", "solver"
        ));
        metalDetectorSolver = config.register(new BoolSetting(
                "mining.metal_detector", ConfigCategory.FEATURES, "Mining",
                "Metal Detector solver", "Anchor to Divan Keepers and triangulate all 42 chest positions.",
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
        eventBus.subscribe(ParserEvents.EntityScanEvent.class, e -> detectKeeperAnchor(e.entities()));
    }

    @Override
    public void onWorldReset() {
        minesCenter = null;
        lastTreasureDist = -1;
        WaypointsModule.clearTemporary("Puzzler");
        WaypointsModule.clearTemporary("Treasure");
    }

    public HudElement createMiningOverlay() {
        return new TextLineHudElement(
                "mining_hud", "Mining",
                "Commissions, powder, and Pickaxe Ability cooldown.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 50, 1.0f, 1.0f, HudStyle.COMPACT, false),
                () -> {
                    StringBuilder sb = new StringBuilder();
                    if (!lastCommissionsSummary.isEmpty()) sb.append(lastCommissionsSummary);
                    if (abilityTracker.get() && abilityReadyAtMs > System.currentTimeMillis()) {
                        long sec = (abilityReadyAtMs - System.currentTimeMillis() + 999) / 1000;
                        if (sb.length() > 0) sb.append("  •  ");
                        sb.append(activeAbility.isEmpty() ? "Ability" : activeAbility)
                                .append(": ").append(NumberFormatter.formatDurationShort(sec));
                    }
                    if (!gemstonePowder.isEmpty()) {
                        if (sb.length() > 0) sb.append("  •  ");
                        sb.append("Gem: ").append(gemstonePowder);
                    }
                    return sb.isEmpty() ? "Mining: idle" : sb.toString();
                },
                () -> {
                    String area = PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT);
                    return area.contains("dwarven") || area.contains("crystal") || area.contains("glacite")
                            || area.contains("mines") || area.contains("magma") || area.contains("goblin") || area.contains("mithril");
                }
        );
    }

    private void detectKeeperAnchor(List<ParsedEntity> entities) {
        if (!metalDetectorSolver.get() || minesCenter != null) {
            return;
        }
        for (ParsedEntity e : entities) {
            if (e.kind() != ParsedEntity.EntityKind.HOLOGRAM && e.kind() != ParsedEntity.EntityKind.ARMOR_STAND) {
                continue;
            }
            MiningSolvers.BlockCoord center = MiningSolvers.computeMinesCenter(
                    e.cleanName(), (int) Math.floor(e.x()), (int) Math.floor(e.y()), (int) Math.floor(e.z()));
            if (center != null) {
                minesCenter = center;
                ToastManager.push("Divan center anchored", ToastManager.Kind.INFO, 2.0);
                return;
            }
        }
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
            gemstonePowder = powders.keyValues().getOrDefault("Gemstone", gemstonePowder);
        }
    }

    private void onActionBar(String clean) {
        if (!metalDetectorSolver.get() || minesCenter == null) {
            return;
        }
        Matcher m = MiningSolvers.TREASURE_PATTERN.matcher(clean);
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
        List<MiningSolvers.BlockCoord> matches = MiningSolvers.matchDivanTreasures(
                minesCenter, mc.player.getX(), mc.player.getY(), mc.player.getZ(), dist);
        if (matches.size() == 1) {
            MiningSolvers.BlockCoord chest = matches.getFirst();
            WaypointsModule.pinExternal("Treasure", chest.x() + 0.5, chest.y() + 1.0, chest.z() + 0.5, true);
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
        if (fetchurSolver.get()) {
            String answer = MiningSolvers.solveFetchur(clean);
            if (answer != null) {
                ToastManager.push("Fetchur: " + answer, ToastManager.Kind.SUCCESS, 5.5);
            }
        }
        if (puzzlerSolver.get()) {
            MiningSolvers.BlockCoord target = MiningSolvers.solvePuzzler(clean);
            if (target != null) {
                WaypointsModule.pinExternal("Puzzler", target.x() + 0.5, target.y() + 1.0, target.z() + 0.5, true);
                ToastManager.push("Puzzler: " + target.x() + ", " + target.y() + ", " + target.z(), ToastManager.Kind.SUCCESS, 5.0);
            }
        }
    }
}
