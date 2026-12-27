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
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
 * Flagship Dungeons features modeled after Odin and Skyblocker:
 * - Live Catacombs Score Calculator (Skill + Exploration + Speed + Bonus, Paul EZPZ) + 270/300 alerts
 * - F7/M7 Phase 3 Terminal Solvers (Order, Starts-With, Colors, Correct Panes, Rubix, Melody)
 * - Quiz / Trivia & Three Weirdos puzzle solvers
 * - Mimic kill & Blood room timer alerts
 * - Clean flat Dungeon Score & Secrets HUD overlay
 */
public final class DungeonsModule implements PixlyModule {
    private static final Pattern CLEARED_PCT = Pattern.compile("Cleared:\\s*(\\d+)%", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRETS_PCT = Pattern.compile("Secrets Found:\\s*([\\d.]+)%", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEATHS_PAT = Pattern.compile("Deaths:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CRYPTS_PAT = Pattern.compile("Crypts:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PUZZLES_PAT = Pattern.compile("Puzzles:\\s*\\((\\d+)\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern STARTS_WITH_TERM = Pattern.compile("What starts with:\\s*'([A-Za-z])'\\?");
    private static final Pattern SELECT_COLOR_TERM = Pattern.compile("Select all the (.+) items!");

    private static final List<String> WEIRDOS_WINNERS = List.of(
            "The reward is not in my chest!",
            "At least one of them is lying, and the reward is not in",
            "My chest doesn't have the reward. We are all telling the truth.",
            "My chest has the reward and I'm telling the truth!",
            "The reward isn't in any of our chests.",
            "Both of them are telling the truth."
    );

    private static final Map<String, String> QUIZ_ANSWERS = Map.ofEntries(
            Map.entry("What is the status of The Watcher?", "Stalker"),
            Map.entry("What is the status of Bonzo?", "New Necromancer"),
            Map.entry("What is the status of Scarf?", "Apprentice Necromancer"),
            Map.entry("What is the status of The Professor?", "Professor"),
            Map.entry("What is the status of Thorn?", "Shaman Necromancer"),
            Map.entry("What is the status of Livid?", "Master Necromancer"),
            Map.entry("What is the status of Sadan?", "Necromancer Lord"),
            Map.entry("What is the status of Maxor", "The Wither Lords"),
            Map.entry("How many total Fairy Souls are there?", "247 Fairy Souls"),
            Map.entry("Which brother is on the Spider's Den?", "Rick"),
            Map.entry("What is the name of the Painter in the Hub?", "Marco"),
            Map.entry("Which flower is the rarest?", "Wither Rose"),
            Map.entry("What is the name of the Blacksmith?", "Malik"),
            Map.entry("Which mobs have not clip?", "Crypt Dreadlord")
    );

    private static final List<String> RUBIX_CYCLE = List.of("red", "orange", "yellow", "green", "blue");

    private BoolSetting terminalSolvers;
    private BoolSetting puzzleSolvers;
    private BoolSetting scoreAlerts;
    private BoolSetting paulEzpz;
    private BoolSetting mimicAlert;

    private volatile int clearedPct = 0;
    private volatile double secretsPct = 0.0;
    private volatile int deaths = 0;
    private volatile int crypts = 0;
    private volatile int completedPuzzles = 0;
    private volatile boolean mimicKilled = false;
    private volatile boolean alerted270 = false;
    private volatile boolean alerted300 = false;
    private volatile boolean alertedSecretsFull = false;
    private volatile long bloodOpenMs = 0L;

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
        return "F7/M7 terminal solvers, puzzle solvers, live score, and mimic/secret alerts.";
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
                true, "dungeons", "f7", "m7", "terminal", "solver", "odin"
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
        mimicAlert = config.register(new BoolSetting(
                "dungeons.mimic_alert", ConfigCategory.FEATURES, "Dungeons",
                "Mimic & blood timer", "Track Mimic kill status and Blood Room opening time.",
                true, "dungeons", "mimic", "blood", "watcher"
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
        completedPuzzles = 0;
        mimicKilled = false;
        alerted270 = false;
        alerted300 = false;
        alertedSecretsFull = false;
        bloodOpenMs = 0L;
    }

    public boolean inDungeon() {
        return !PixlyClient.parsers().scoreboard().dungeonFloor().isEmpty();
    }

    public int estimatedScore() {
        int skill = Math.max(20, Math.min(100, clearedPct - deaths * 2));
        int exploration = Math.min(60, (int) Math.round(clearedPct * 0.6))
                + Math.min(40, (int) Math.round(secretsPct * 0.4));
        int speed = 100; // Base before over-time penalty
        int bonus = Math.min(5, crypts) + (mimicKilled ? 2 : 0) + (paulEzpz.get() ? 10 : 0);
        return skill + exploration + speed + bonus;
    }

    public String scoreGrade(int score) {
        if (score >= 300) return "S+";
        if (score >= 270) return "S";
        if (score >= 230) return "A";
        if (score >= 160) return "B";
        return "C";
    }

    public HudElement createScoreOverlay() {
        return new HudElement(
                "dungeon_score", "Dungeon Score",
                "Live score, grade, secrets, crypts, deaths & mimic status.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 28, 1.0f, 1.0f, HudStyle.COMPACT, false)
        ) {
            private String line() {
                int score = estimatedScore();
                return "Score: " + score + " (" + scoreGrade(score) + ")"
                        + "  •  " + String.format(Locale.US, "%.0f%%", secretsPct) + " sec"
                        + "  •  Crypts: " + crypts
                        + "  •  Deaths: " + deaths
                        + (mimicKilled ? "  •  Mimic" : "");
            }

            @Override
            public boolean isVisibleInGame() {
                return super.isVisibleInGame() && inDungeon();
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

    private void parseDungeonScoreboard(ScoreboardSnapshot sb) {
        if (sb.dungeonFloor().isEmpty()) {
            return;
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
        for (TabListSnapshot.TabEntry e : tab.entries()) {
            String c = e.cleanDisplay();
            Matcher sm = SECRETS_PCT.matcher(c);
            if (sm.find()) secretsPct = Double.parseDouble(sm.group(1));
            Matcher dm = DEATHS_PAT.matcher(c);
            if (dm.find()) deaths = Integer.parseInt(dm.group(1));
            Matcher cr = CRYPTS_PAT.matcher(c);
            if (cr.find()) crypts = Integer.parseInt(cr.group(1));
            Matcher pz = PUZZLES_PAT.matcher(c);
            if (pz.find()) completedPuzzles = Integer.parseInt(pz.group(1));
        }
        checkScoreThresholds();
    }

    private void checkScoreThresholds() {
        if (!scoreAlerts.get() || !inDungeon()) {
            return;
        }
        int score = estimatedScore();
        Minecraft mc = Minecraft.getInstance();
        if (score >= 300 && !alerted300) {
            alerted300 = true;
            alerted270 = true;
            ToastManager.push("Score 300 (S+) reached", ToastManager.Kind.SUCCESS, 3.0);
            if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (score >= 270 && !alerted270) {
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
            if (clean.contains("Mimic Killed!") || clean.contains("Mimic dead!")) {
                mimicKilled = true;
                ToastManager.push("Mimic killed (+2 score)", ToastManager.Kind.SUCCESS, 2.5);
            }
            if (clean.startsWith("[BOSS] The Watcher:") && bloodOpenMs == 0L) {
                bloodOpenMs = System.currentTimeMillis();
            }
        }
        if (!puzzleSolvers.get()) {
            return;
        }
        // Three Weirdos solver
        if (clean.startsWith("[NPC] ")) {
            for (String win : WEIRDOS_WINNERS) {
                if (clean.contains(win)) {
                    String npc = clean.substring(6, Math.max(6, clean.indexOf(':'))).trim();
                    ToastManager.push("Three Weirdos: " + npc, ToastManager.Kind.SUCCESS, 4.5);
                    if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
                    return;
                }
            }
        }
        // Quiz / Trivia solver
        for (Map.Entry<String, String> q : QUIZ_ANSWERS.entrySet()) {
            if (clean.contains(q.getKey())) {
                ToastManager.push("Quiz answer: " + q.getValue(), ToastManager.Kind.SUCCESS, 5.0);
                return;
            }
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
            String color = cm.group(1).toLowerCase(Locale.ROOT).replace("silver", "light_gray");
            for (Slot s : slots) {
                if (s.index < 9 || s.index >= 45 || s.getItem().isEmpty()) continue;
                String id = itemId(s.getItem());
                boolean match = id.contains(color) && !s.getItem().hasFoil();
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
                int ci = rubixColorIndex(itemId(s.getItem()));
                if (ci >= 0) counts.merge(ci, 1, Integer::sum);
            }
            int target = -1;
            int bestCost = Integer.MAX_VALUE;
            for (int cand = 0; cand < RUBIX_CYCLE.size(); cand++) {
                int cost = 0;
                for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
                    int diff = Math.abs(cand - e.getKey());
                    cost += Math.min(diff, RUBIX_CYCLE.size() - diff) * e.getValue();
                }
                if (cost < bestCost) {
                    bestCost = cost;
                    target = cand;
                }
            }
            for (Slot s : slots) {
                int ci = rubixColorIndex(itemId(s.getItem()));
                if (ci < 0 || ci == target) continue;
                int fwd = (target - ci + RUBIX_CYCLE.size()) % RUBIX_CYCLE.size();
                int bwd = (ci - target + RUBIX_CYCLE.size()) % RUBIX_CYCLE.size();
                int clicks = fwd <= bwd ? fwd : -bwd;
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

    private static int rubixColorIndex(String id) {
        if (!id.contains("stained_glass_pane")) return -1;
        for (int i = 0; i < RUBIX_CYCLE.size(); i++) {
            if (id.contains(RUBIX_CYCLE.get(i) + "_")) return i;
        }
        return -1;
    }

    private static String itemId(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
    }
}
