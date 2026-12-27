package dev.pixly.feature.dungeons;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.TextUtils;
import dev.pixly.mixin.AbstractContainerScreenAccessor;
import dev.pixly.parser.ActionBarSnapshot;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.ScoreboardSnapshot;
import dev.pixly.parser.TabListSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.hud.TextLineHudElement;
import dev.pixly.ui.render.ToastManager;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Catacombs module delegating all solver math and score formulas to {@link DungeonSolvers}.
 */
public final class DungeonsModule implements PixlyModule {
    private static final Pattern CLEARED_PCT = Pattern.compile("Cleared:\\s*(\\d+)%", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRETS_PCT = Pattern.compile("Secrets Found:\\s*([\\d.]+)%", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEATHS_PAT = Pattern.compile("Deaths:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CRYPTS_PAT = Pattern.compile("Crypts:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern STARTS_WITH_TERM = Pattern.compile("What starts with:\\s*'([A-Za-z])'\\?");
    private static final Pattern SELECT_COLOR_TERM = Pattern.compile("Select all the (.+) items!");

    private BoolSetting terminalSolvers;
    private BoolSetting puzzleSolvers;
    private BoolSetting scoreAlerts;
    private BoolSetting paulEzpz;
    private BoolSetting spiritPet;
    private BoolSetting mimicAlert;

    private volatile int clearedPct = 0;
    private volatile double secretsPct = 0.0;
    private volatile int deaths = 0;
    private volatile int crypts = 0;
    private volatile int failedPuzzles = 0;
    private volatile int timeElapsedSeconds = 0;
    private volatile boolean mimicKilled = false;
    private volatile boolean princeKilled = false;
    private volatile boolean alerted270 = false;
    private volatile boolean alerted300 = false;
    private volatile boolean alertedSecretsFull = false;

    @Override
    public String id() {
        return "dungeons";
    }

    @Override
    public String name() {
        return "Dungeons";
    }

    @Override
    public String description() {
        return "F7/M7 terminal solvers, puzzle solvers, exact floor score, and mimic/prince alerts.";
    }

    @Override
    public String category() {
        return "Dungeons";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        terminalSolvers = config.register(new BoolSetting(
                "dungeons.terminals", ConfigCategory.FEATURES, "Dungeons",
                "F7/M7 terminal solvers", "Highlight valid slots for Order, Color, Starts-With, Panes, Rubix, and Melody.",
                true, "dungeons", "f7", "m7", "terminal", "solver"
        ));
        puzzleSolvers = config.register(new BoolSetting(
                "dungeons.puzzles", ConfigCategory.FEATURES, "Dungeons",
                "Puzzle solvers", "Highlight winning answers for Three Weirdos and Quiz trivia.",
                true, "dungeons", "puzzle", "weirdos", "quiz", "trivia", "solver"
        ));
        scoreAlerts = config.register(new BoolSetting(
                "dungeons.score_alerts", ConfigCategory.FEATURES, "Dungeons",
                "270 / 300 score alerts", "Alert with sound when reaching S (270) or S+ (300) score.",
                true, "dungeons", "score", "s+", "alert"
        ));
        paulEzpz = config.register(new BoolSetting(
                "dungeons.paul_ezpz", ConfigCategory.FEATURES, "Dungeons",
                "Paul EZPZ bonus (+10)", "Include Mayor Paul's +10 bonus score in calculations.",
                false, "dungeons", "paul", "ezpz", "score"
        ));
        spiritPet = config.register(new BoolSetting(
                "dungeons.spirit_pet", ConfigCategory.FEATURES, "Dungeons",
                "Spirit Pet (-1 first death)", "Reduce first death penalty from -2 to -1.",
                false, "dungeons", "spirit", "death", "score"
        ));
        mimicAlert = config.register(new BoolSetting(
                "dungeons.mimic_alert", ConfigCategory.FEATURES, "Dungeons",
                "Mimic & Prince tracking", "Count Mimic (+2) and Prince (+1) bonus score kills.",
                true, "dungeons", "mimic", "prince", "score"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.TabListUpdateEvent.class, e -> parseDungeonTab(e.snapshot()));
        eventBus.subscribe(ParserEvents.ScoreboardUpdateEvent.class, e -> parseDungeonScoreboard(e.snapshot()));
        eventBus.subscribe(ParserEvents.ActionBarEvent.class, e -> checkSecretsFull(e.snapshot()));
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> onChat(e.clean()));

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) {
                return;
            }
            String title = TextUtils.cleanSkyBlockText(container.getTitle().getString());
            if (!isTerminalTitle(title)) {
                return;
            }
            //? if mc26_4 {
            ScreenEvents.afterExtract(screen).register((scr, graphics) ->
                    renderTerminalSolver(client, container, title, graphics));
            //?} else {
            /*ScreenEvents.afterExtract(screen).register((scr, graphics, mx, my, dt) ->
                    renderTerminalSolver(client, container, title, graphics));
            *///?}
        });
    }

    @Override
    public void onWorldReset() {
        clearedPct = 0;
        secretsPct = 0.0;
        deaths = 0;
        crypts = 0;
        failedPuzzles = 0;
        timeElapsedSeconds = 0;
        mimicKilled = false;
        princeKilled = false;
        alerted270 = false;
        alerted300 = false;
        alertedSecretsFull = false;
    }

    public boolean inDungeon() {
        return !PixlyClient.parsers().scoreboard().dungeonFloor().isEmpty();
    }

    public DungeonSolvers.ScoreBreakdown score() {
        DungeonSolvers.FloorRequirement floor = DungeonSolvers.FloorRequirement.parse(
                PixlyClient.parsers().scoreboard().dungeonFloor());
        return DungeonSolvers.calculateScore(
                floor, clearedPct, secretsPct, deaths,
                spiritPet.get(), failedPuzzles, timeElapsedSeconds,
                crypts, mimicKilled, princeKilled, paulEzpz.get()
        );
    }

    public HudElement createScoreOverlay() {
        return new TextLineHudElement(
                "dungeon_score", "Dungeon Score",
                "Exact floor score, grade, secrets, crypts, deaths, mimic & prince.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 28, 1.0f, 1.0f, HudStyle.COMPACT, false),
                () -> {
                    DungeonSolvers.ScoreBreakdown sb = score();
                    return "Score: " + sb.total() + " (" + sb.grade() + ")"
                            + "  •  " + String.format(Locale.US, "%.0f%%", secretsPct) + " sec"
                            + "  •  Crypts: " + crypts
                            + "  •  Deaths: " + deaths
                            + (mimicKilled ? "  •  Mimic" : "")
                            + (princeKilled ? "  •  Prince" : "");
                },
                this::inDungeon
        );
    }

    private void parseDungeonScoreboard(ScoreboardSnapshot sb) {
        if (sb.dungeonFloor().isEmpty()) {
            return;
        }
        if (!sb.dungeonTime().isEmpty()) {
            timeElapsedSeconds = DungeonSolvers.parseDungeonTimeSeconds(sb.dungeonTime());
        }
        for (String line : sb.cleanLines()) {
            Matcher cm = CLEARED_PCT.matcher(line);
            if (cm.find()) clearedPct = Integer.parseInt(cm.group(1));
        }
        checkScoreThresholds();
    }

    private void parseDungeonTab(TabListSnapshot tab) {
        if (!inDungeon()) {
            return;
        }
        int fails = 0;
        for (TabListSnapshot.TabEntry e : tab.entries()) {
            String c = e.cleanDisplay();
            Matcher sm = SECRETS_PCT.matcher(c);
            if (sm.find()) secretsPct = Double.parseDouble(sm.group(1));
            Matcher dm = DEATHS_PAT.matcher(c);
            if (dm.find()) deaths = Integer.parseInt(dm.group(1));
            Matcher cr = CRYPTS_PAT.matcher(c);
            if (cr.find()) crypts = Integer.parseInt(cr.group(1));
            if (c.contains("[✖]")) fails++;
        }
        failedPuzzles = fails;
        checkScoreThresholds();
    }

    private void checkScoreThresholds() {
        if (!scoreAlerts.get() || !inDungeon()) {
            return;
        }
        int total = score().total();
        Minecraft mc = Minecraft.getInstance();
        if (total >= 300 && !alerted300) {
            alerted300 = true;
            alerted270 = true;
            ToastManager.push("Score 300 (S+) reached", ToastManager.Kind.SUCCESS, 3.0);
            if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (total >= 270 && !alerted270) {
            alerted270 = true;
            ToastManager.push("Score 270 (S) reached", ToastManager.Kind.INFO, 2.5);
            if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        }
    }

    private void checkSecretsFull(ActionBarSnapshot ab) {
        if (ab.secretsTotal() > 0 && ab.secretsFound() >= ab.secretsTotal()) {
            if (!alertedSecretsFull) {
                alertedSecretsFull = true;
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f, 1.8f);
            }
        } else {
            alertedSecretsFull = false;
        }
    }

    private void onChat(String clean) {
        Minecraft mc = Minecraft.getInstance();
        if (mimicAlert.get()) {
            if (DungeonSolvers.MIMIC_KILL_PATTERN.matcher(clean).matches()) {
                mimicKilled = true;
                ToastManager.push("Mimic killed (+2 score)", ToastManager.Kind.SUCCESS, 2.5);
            } else if (DungeonSolvers.PRINCE_KILL_PATTERN.matcher(clean).matches()) {
                princeKilled = true;
                ToastManager.push("Prince killed (+1 score)", ToastManager.Kind.SUCCESS, 2.5);
            }
        }
        if (!puzzleSolvers.get()) {
            return;
        }
        String winner = DungeonSolvers.matchThreeWeirdosWinner(clean);
        if (winner != null) {
            ToastManager.push("Three Weirdos: " + winner, ToastManager.Kind.SUCCESS, 4.5);
            if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
            return;
        }
        List<String> trivia = DungeonSolvers.lookupTriviaAnswers(clean);
        if (!trivia.isEmpty()) {
            ToastManager.push("Quiz: " + String.join(" / ", trivia), ToastManager.Kind.SUCCESS, 5.0);
        }
    }

    private static boolean isTerminalTitle(String title) {
        return title.startsWith("Click in order!")
                || title.startsWith("Select all the ")
                || title.startsWith("What starts with:")
                || title.startsWith("Change all to same color!")
                || title.startsWith("Click the button on time!")
                || title.startsWith("Correct all the panes!");
    }

    private void renderTerminalSolver(
            Minecraft client, AbstractContainerScreen<?> container, String title, GuiGraphicsExtractor g
    ) {
        if (!terminalSolvers.get()) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) container;
        int left = acc.pixly$leftPos();
        int top = acc.pixly$topPos();
        List<Slot> slots = container.getMenu().slots;

        if (title.startsWith("Click in order!")) {
            List<Slot> red = slots.stream()
                    .filter(s -> s.index >= 9 && s.index <= 26 && itemId(s.getItem()).contains("red_stained_glass_pane"))
                    .sorted(Comparator.comparingInt(s -> s.getItem().getCount()))
                    .toList();
            for (int i = 0; i < Math.min(3, red.size()); i++) {
                Slot s = red.get(i);
                int col = i == 0 ? 0xFF22C55E : (i == 1 ? 0xFFF59E0B : 0xFF64748B);
                g.outline(left + s.x, top + s.y, 16, 16, col);
                g.text(client.font, String.valueOf(s.getItem().getCount()), left + s.x + 2, top + s.y + 2, col, true);
            }
            return;
        }

        Matcher sw = STARTS_WITH_TERM.matcher(title);
        if (sw.find()) {
            String letter = sw.group(1).toLowerCase(Locale.ROOT);
            for (Slot s : slots) {
                if (s.index < 9 || s.index >= 45 || s.getItem().isEmpty()) continue;
                String name = TextUtils.cleanSkyBlockText(s.getItem().getHoverName().getString()).toLowerCase(Locale.ROOT);
                boolean match = name.startsWith(letter) && !s.getItem().hasFoil();
                if (match) {
                    g.outline(left + s.x, top + s.y, 16, 16, 0xFF22C55E);
                } else {
                    g.fill(left + s.x, top + s.y, left + s.x + 16, top + s.y + 16, 0xB80B0D12);
                }
            }
            return;
        }

        Matcher cm = SELECT_COLOR_TERM.matcher(title);
        if (cm.find()) {
            String color = cm.group(1);
            for (Slot s : slots) {
                if (s.index < 9 || s.index >= 45 || s.getItem().isEmpty()) continue;
                boolean match = DungeonSolvers.matchesColorTerminal(color, itemId(s.getItem())) && !s.getItem().hasFoil();
                if (match) {
                    g.outline(left + s.x, top + s.y, 16, 16, 0xFF22C55E);
                } else {
                    g.fill(left + s.x, top + s.y, left + s.x + 16, top + s.y + 16, 0xB80B0D12);
                }
            }
            return;
        }

        if (title.startsWith("Correct all the panes!")) {
            for (Slot s : slots) {
                if (s.index < 9 || s.index >= 45) continue;
                if (itemId(s.getItem()).contains("red_stained_glass_pane")) {
                    g.outline(left + s.x, top + s.y, 16, 16, 0xFF22C55E);
                }
            }
            return;
        }

        if (title.startsWith("Change all to same color!")) {
            Map<Integer, Integer> counts = new HashMap<>();
            for (Slot s : slots) {
                int ci = DungeonSolvers.rubixColorIndex(itemId(s.getItem()));
                if (ci >= 0) counts.merge(ci, 1, Integer::sum);
            }
            int target = 0;
            int bestCost = Integer.MAX_VALUE;
            for (int cand = 0; cand < DungeonSolvers.RUBIX_ORDER.size(); cand++) {
                int cost = 0;
                for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
                    cost += Math.abs(DungeonSolvers.rubixClickDelta(e.getKey(), cand)) * e.getValue();
                }
                if (cost < bestCost) {
                    bestCost = cost;
                    target = cand;
                }
            }
            for (Slot s : slots) {
                int ci = DungeonSolvers.rubixColorIndex(itemId(s.getItem()));
                if (ci < 0 || ci == target) continue;
                int clicks = DungeonSolvers.rubixClickDelta(ci, target);
                String lbl = clicks > 0 ? "+" + clicks : String.valueOf(clicks);
                g.outline(left + s.x, top + s.y, 16, 16, clicks > 0 ? 0xFF3B82F6 : 0xFFEF4444);
                g.text(client.font, lbl, left + s.x + 2, top + s.y + 4, 0xFFFFFFFF, true);
            }
            return;
        }

        if (title.startsWith("Click the button on time!")) {
            int targetCol = -1;
            for (int col = 1; col <= 7; col++) {
                if (slots.size() > col && itemId(slots.get(col).getItem()).contains("magenta_stained_glass_pane")) {
                    targetCol = col;
                    break;
                }
            }
            if (targetCol >= 0) {
                for (int row = 1; row <= 4; row++) {
                    int idx = row * 9 + targetCol;
                    if (idx < slots.size()) {
                        Slot s = slots.get(idx);
                        g.outline(left + s.x, top + s.y, 16, 16, 0xFF22C55E);
                    }
                }
            }
        }
    }

    private static String itemId(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
    }
}
