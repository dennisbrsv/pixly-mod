package dev.pixly.feature.dungeons;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import dev.pixly.core.util.NumberFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, unit-tested Hypixel Catacombs solvers and exact score calculation matching Skyblocker/Odin 1:1.
 */
public final class DungeonSolvers {
    public enum FloorRequirement {
        E(30, 1200, false),
        F1(30, 600, false),
        F2(40, 600, false),
        F3(50, 600, false),
        F4(60, 720, false),
        F5(70, 600, false),
        F6(85, 720, true),
        F7(100, 840, true),
        M1(100, 480, false),
        M2(100, 480, false),
        M3(100, 480, false),
        M4(100, 480, false),
        M5(100, 480, false),
        M6(100, 600, true),
        M7(100, 840, true),
        NONE(100, 0, false);

        public final int secretPercentage;
        public final int timeLimitSeconds;
        public final boolean hasMimic;

        FloorRequirement(int secretPercentage, int timeLimitSeconds, boolean hasMimic) {
            this.secretPercentage = secretPercentage;
            this.timeLimitSeconds = timeLimitSeconds;
            this.hasMimic = hasMimic;
        }

        public static FloorRequirement parse(String floorCode) {
            if (floorCode == null || floorCode.isBlank()) {
                return NONE;
            }
            try {
                return valueOf(floorCode.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NONE;
            }
        }
    }

    public static final Pattern THREE_WEIRDOS_PATTERN = Pattern.compile(
            "^\\[NPC] ([A-Z][a-z]+): (?:"
                    + "The reward is(?: not in my chest!|n't in any of our chests\\.)"
                    + "|My chest (?:doesn't have the reward\\. We are all telling the truth\\.|has the reward and I'm telling the truth!)"
                    + "|At least one of them is lying, and the reward is not in [A-Z][a-z]+'s chest!"
                    + "|Both of them are telling the truth\\. Also, [A-Z][a-z]+ has the reward in their chest!"
                    + ")$"
    );

    public static final Pattern MIMIC_KILL_PATTERN = Pattern.compile(
            ".*?(?:Mimic dead!?|Mimic Killed!|\\$SKYTILS-DUNGEON-SCORE-MIMIC\\$)$"
    );

    public static final Pattern PRINCE_KILL_PATTERN = Pattern.compile(
            ".*?(?:Prince dead!?|Prince Killed!|A Prince falls\\. \\+1 Bonus Score)$"
    );

    public static final List<String> RUBIX_ORDER = List.of("red", "orange", "yellow", "green", "blue");

    private static final Map<String, List<String>> TRIVIA_ANSWERS = Map.ofEntries(
            Map.entry("What is the status of The Watcher?", List.of("Stalker")),
            Map.entry("What is the status of Bonzo?", List.of("New Necromancer")),
            Map.entry("What is the status of Scarf?", List.of("Apprentice Necromancer")),
            Map.entry("What is the status of The Professor?", List.of("Professor")),
            Map.entry("What is the status of Thorn?", List.of("Shaman Necromancer")),
            Map.entry("What is the status of Livid?", List.of("Master Necromancer")),
            Map.entry("What is the status of Sadan?", List.of("Necromancer Lord")),
            Map.entry("What is the status of Maxor?", List.of("The Wither Lords")),
            Map.entry("What is the status of Goldor?", List.of("The Wither Lords")),
            Map.entry("What is the status of Storm?", List.of("The Wither Lords")),
            Map.entry("What is the status of Necron?", List.of("The Wither Lords")),
            Map.entry("What is the status of Maxor, Storm, Goldor, and Necron?", List.of("The Wither Lords")),
            Map.entry("Which brother is on the Spider's Den?", List.of("Rick")),
            Map.entry("What is the name of Rick's brother?", List.of("Pat")),
            Map.entry("glass?", List.of("Wool Weaver")),
            Map.entry("What is the name of the vendor in the Hub who sells stained glass?", List.of("Wool Weaver")),
            Map.entry("What is the name of the person that upgrades pets?", List.of("Kat")),
            Map.entry("What is the name of the lady of the Nether?", List.of("Elle")),
            Map.entry("Which villager in the Village gives you a Rogue Sword?", List.of("Jamie")),
            Map.entry("How many unique minions are there?", List.of("69 Minions")),
            Map.entry("Which of these enemies does not spawn in the Spider's Den?",
                    List.of("Zombie Spider", "Cave Spider", "Wither Skeleton", "Dashing Spooder", "Broodfather", "Night Spider")),
            Map.entry("Which of these monsters only spawns at night?", List.of("Zombie Villager", "Ghast")),
            Map.entry("Which of these is not a dragon in The End?",
                    List.of("Zoomer Dragon", "Weak Dragon", "Stonk Dragon", "Holy Dragon",
                            "Boomer Dragon", "Booger Dragon", "Older Dragon", "Elder Dragon",
                            "Stable Dragon", "Professor Dragon"))
    );

    public record ScoreBreakdown(int skill, int exploration, int speed, int bonus, int total, String grade) {
    }

    private DungeonSolvers() {
    }

    /**
     * Exact Catacombs score calculation matching Hypixel / Skyblocker 1:1.
     */
    public static ScoreBreakdown calculateScore(
            FloorRequirement floor,
            int clearedPercent,
            double secretsPercent,
            int deaths,
            boolean hasSpiritPet,
            int failedPuzzles,
            int timeElapsedSeconds,
            int crypts,
            boolean mimicKilled,
            boolean princeKilled,
            boolean paulEzpz
    ) {
        int deathPenalty = deaths <= 0 ? 0 : (hasSpiritPet ? Math.max(0, deaths * 2 - 1) : deaths * 2);
        int skill = Math.max(20, Math.min(100,
                (int) Math.floor(20 + 80.0 * Math.min(100, Math.max(0, clearedPercent)) / 100.0)
                        - failedPuzzles * 10
                        - deathPenalty));

        int clearExplore = Math.max(0, Math.min(60, (int) Math.floor(60.0 * Math.min(100, clearedPercent) / 100.0)));
        int reqSec = Math.max(1, floor.secretPercentage);
        int secretExplore = Math.max(0, Math.min(40, (int) Math.floor(40.0 * Math.min(reqSec, Math.max(0.0, secretsPercent)) / reqSec)));
        int exploration = clearExplore + secretExplore;

        int speed = 100;
        if (floor.timeLimitSeconds > 0 && timeElapsedSeconds > floor.timeLimitSeconds) {
            double pctOver = ((double) (timeElapsedSeconds - floor.timeLimitSeconds) / floor.timeLimitSeconds) * 100.0;
            int penalty;
            if (pctOver <= 20.0) {
                penalty = (int) Math.ceil(pctOver * 0.5);
            } else if (pctOver <= 60.0) {
                penalty = 10 + (int) Math.ceil((pctOver - 20.0) * 1.0);
            } else {
                penalty = 50 + (int) Math.ceil((pctOver - 60.0) * 1.5);
            }
            speed = Math.max(0, 100 - penalty);
        }

        int bonus = Math.min(5, Math.max(0, crypts))
                + (mimicKilled ? 2 : 0)
                + (princeKilled ? 1 : 0)
                + (paulEzpz ? 10 : 0);

        int total = Math.max(0, skill + exploration + speed + bonus);
        return new ScoreBreakdown(skill, exploration, speed, bonus, total, gradeOf(total));
    }

    public static String gradeOf(int score) {
        if (score >= 300) return "S+";
        if (score >= 270) return "S";
        if (score >= 230) return "A";
        if (score >= 160) return "B";
        return "C";
    }

    public static int parseDungeonTimeSeconds(String raw) {
        return NumberFormatter.parseDurationSeconds(raw);
    }

    /**
     * Returns winning NPC name for Three Weirdos, or {@code null} if message is not a winner.
     */
    public static String matchThreeWeirdosWinner(String cleanChatLine) {
        if (cleanChatLine == null) {
            return null;
        }
        Matcher m = THREE_WEIRDOS_PATTERN.matcher(cleanChatLine.trim());
        return m.matches() ? m.group(1) : null;
    }

    public static List<String> lookupTriviaAnswers(String question) {
        if (question == null) {
            return List.of();
        }
        String q = question.trim();
        List<String> exact = TRIVIA_ANSWERS.get(q);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, List<String>> e : TRIVIA_ANSWERS.entrySet()) {
            if (q.endsWith(e.getKey()) || q.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return List.of();
    }

    /**
     * Exact item color matcher for F7/M7 "Select all the &lt;COLOR&gt; items!" terminal.
     * Avoids substring bugs like "blue" matching "light_blue" or "gray" matching "light_gray".
     */
    public static boolean matchesColorTerminal(String rawTargetColor, String itemRegistryId) {
        if (rawTargetColor == null || itemRegistryId == null || itemRegistryId.isEmpty()) {
            return false;
        }
        String path = itemRegistryId.toLowerCase(Locale.ROOT);
        int colon = path.indexOf(':');
        if (colon >= 0) {
            path = path.substring(colon + 1);
        }
        String color = rawTargetColor.trim().toLowerCase(Locale.ROOT);
        if (color.equals("silver")) {
            color = "light_gray";
        }
        color = color.replace(' ', '_');

        // Exact dye/alias exceptions used by Hypixel terminals
        if (color.equals("white") && path.equals("bone_meal")) return true;
        if (color.equals("black") && path.equals("ink_sac")) return true;
        if (color.equals("blue") && path.equals("lapis_lazuli")) return true;
        if (color.equals("brown") && path.equals("cocoa_beans")) return true;

        // Guard against light_ prefix collisions ("blue" vs "light_blue", "gray" vs "light_gray")
        if (color.equals("blue") && path.startsWith("light_blue_")) return false;
        if (color.equals("gray") && path.startsWith("light_gray_")) return false;

        return path.startsWith(color + "_");
    }

    public static int rubixColorIndex(String itemRegistryId) {
        if (itemRegistryId == null) {
            return -1;
        }
        String lower = itemRegistryId.toLowerCase(Locale.ROOT);
        if (!lower.contains("stained_glass_pane")) {
            return -1;
        }
        int colon = lower.indexOf(':');
        String path = colon >= 0 ? lower.substring(colon + 1) : lower;
        for (int i = 0; i < RUBIX_ORDER.size(); i++) {
            if (path.startsWith(RUBIX_ORDER.get(i) + "_")) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Computes minimal signed click delta (+left click, -right click) from {@code fromIndex} to {@code targetIndex}.
     */
    public static int rubixClickDelta(int fromIndex, int targetIndex) {
        int n = RUBIX_ORDER.size();
        int fwd = (targetIndex - fromIndex + n) % n;
        int bwd = (fromIndex - targetIndex + n) % n;
        return fwd <= bwd ? fwd : -bwd;
    }
}
