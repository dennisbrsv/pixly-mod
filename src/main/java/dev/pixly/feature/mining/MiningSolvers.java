package dev.pixly.feature.mining;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, unit-tested Mining solvers matching Skyblocker/SkyHanni 1:1:
 * - Fetchur (all 12 exact Hypixel clues)
 * - Puzzler (exact arrow direction glyphs ▲▼◀▶ at 181, 195, 135)
 * - Metal Detector (Mines of Divan Keeper anchors + all 42 verified chest offsets)
 */
public final class MiningSolvers {
    public record BlockCoord(int x, int y, int z) {
        public BlockCoord offset(int dx, int dy, int dz) {
            return new BlockCoord(x + dx, y + dy, z + dz);
        }

        public double distanceTo(double px, double py, double pz) {
            double dx = (x + 0.5) - px;
            double dy = (y + 0.5) - py;
            double dz = (z + 0.5) - pz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public static final BlockCoord PUZZLER_ORIGIN = new BlockCoord(181, 195, 135);
    public static final Pattern PUZZLER_PATTERN = Pattern.compile("^\\[NPC] Puzzler: ((?:▲|▶|◀|▼|►|◄){10})$");
    public static final Pattern FETCHUR_PATTERN = Pattern.compile("^\\[NPC] Fetchur: (?:its|theyre) ([a-zA-Z, \\-]*)$");
    public static final Pattern KEEPER_PATTERN = Pattern.compile("Keeper of (\\w+)");
    public static final Pattern TREASURE_PATTERN = Pattern.compile("TREASURE:\\s*([\\d.]+)m");

    private static final Map<String, String> FETCHUR_ANSWERS = Map.ofEntries(
            Map.entry("yellow and see through", "20x Yellow Stained Glass"),
            Map.entry("circular and sometimes moves", "1x Compass"),
            Map.entry("expensive minerals", "20x Mithril"),
            Map.entry("useful during celebrations", "1x Firework Rocket"),
            Map.entry("hot and gives energy", "1x Cheap / Decent / Black Coffee"),
            Map.entry("tall and can be opened", "1x Wooden / Iron Door"),
            Map.entry("brown and fluffy", "3x Rabbit's Foot"),
            Map.entry("explosive but more than usual", "1x Superboom TNT"),
            Map.entry("wearable and grows", "1x Pumpkin"),
            Map.entry("shiny and makes sparks", "1x Flint and Steel"),
            Map.entry("green and some dudes trade stuff for it", "1x Emerald"),
            Map.entry("red and soft", "50x Red Wool")
    );

    // Exact Keeper -> Mines of Divan center offsets (Skyblocker 1:1)
    public static final Map<String, BlockCoord> KEEPER_TO_CENTER = Map.of(
            "Diamond", new BlockCoord(33, 0, 3),
            "Lapis", new BlockCoord(-33, 0, -3),
            "Emerald", new BlockCoord(-3, 0, 33),
            "Gold", new BlockCoord(3, 0, -33)
    );

    // All 42 verified Mines of Divan treasure offsets relative to center (Skyblocker 1:1)
    public static final List<BlockCoord> DIVAN_TREASURE_OFFSETS = List.of(
            new BlockCoord(-38, -22, 26), new BlockCoord(38, -22, -26),
            new BlockCoord(-40, -22, 18), new BlockCoord(-41, -20, 22),
            new BlockCoord(-5, -21, 16), new BlockCoord(40, -22, -30),
            new BlockCoord(-42, -20, -28), new BlockCoord(-43, -22, -40),
            new BlockCoord(42, -19, -41), new BlockCoord(43, -21, -16),
            new BlockCoord(-1, -22, -20), new BlockCoord(6, -21, 28),
            new BlockCoord(7, -21, 11), new BlockCoord(7, -21, 22),
            new BlockCoord(-12, -21, -44), new BlockCoord(12, -22, 31),
            new BlockCoord(12, -22, -22), new BlockCoord(12, -21, 7),
            new BlockCoord(12, -21, -43), new BlockCoord(-14, -21, 43),
            new BlockCoord(-14, -21, 22), new BlockCoord(-17, -21, 20),
            new BlockCoord(-20, -22, 0), new BlockCoord(1, -21, 20),
            new BlockCoord(19, -22, 29), new BlockCoord(20, -22, 0),
            new BlockCoord(20, -21, -26), new BlockCoord(-23, -22, 40),
            new BlockCoord(22, -21, -14), new BlockCoord(-24, -22, 12),
            new BlockCoord(23, -22, 26), new BlockCoord(23, -22, -39),
            new BlockCoord(24, -22, 27), new BlockCoord(25, -22, 17),
            new BlockCoord(29, -21, -44), new BlockCoord(-31, -21, -12),
            new BlockCoord(-31, -21, -40), new BlockCoord(30, -21, -25),
            new BlockCoord(-32, -21, -40), new BlockCoord(-36, -20, 42),
            new BlockCoord(-37, -21, -14), new BlockCoord(-37, -21, -22)
    );

    private MiningSolvers() {
    }

    public static String solveFetchur(String cleanChatLine) {
        if (cleanChatLine == null) {
            return null;
        }
        Matcher m = FETCHUR_PATTERN.matcher(cleanChatLine.trim());
        if (!m.matches()) {
            return null;
        }
        String clue = m.group(1).trim().toLowerCase(Locale.ROOT);
        return FETCHUR_ANSWERS.get(clue);
    }

    public static BlockCoord solvePuzzler(String cleanChatLine) {
        if (cleanChatLine == null) {
            return null;
        }
        Matcher m = PUZZLER_PATTERN.matcher(cleanChatLine.trim());
        if (!m.matches()) {
            return null;
        }
        int x = PUZZLER_ORIGIN.x();
        int z = PUZZLER_ORIGIN.z();
        for (char c : m.group(1).toCharArray()) {
            switch (c) {
                case '▲' -> z++;
                case '▼' -> z--;
                case '◀', '◄' -> x++;
                case '▶', '►' -> x--;
            }
        }
        return new BlockCoord(x, PUZZLER_ORIGIN.y(), z);
    }

    public static BlockCoord computeMinesCenter(String keeperLabel, int keeperX, int keeperY, int keeperZ) {
        if (keeperLabel == null) {
            return null;
        }
        Matcher m = KEEPER_PATTERN.matcher(keeperLabel);
        if (!m.find()) {
            return null;
        }
        BlockCoord offset = KEEPER_TO_CENTER.get(m.group(1));
        return offset == null ? null : new BlockCoord(keeperX, keeperY, keeperZ).offset(offset.x(), offset.y(), offset.z());
    }

    /**
     * Filters all 42 known Mines of Divan chest positions matching the reported treasure distance
     * relative to the discovered {@code minesCenter}.
     */
    public static List<BlockCoord> matchDivanTreasures(
            BlockCoord minesCenter, double playerX, double playerY, double playerZ, double reportedDistance
    ) {
        if (minesCenter == null) {
            return List.of();
        }
        List<BlockCoord> matches = new ArrayList<>();
        for (BlockCoord off : DIVAN_TREASURE_OFFSETS) {
            // Skyblocker computes distance to block above chest (y + 1)
            BlockCoord above = minesCenter.offset(off.x(), off.y() + 1, off.z());
            double d = above.distanceTo(playerX, playerY, playerZ);
            if (Math.abs(d - reportedDistance) <= 0.35) {
                matches.add(minesCenter.offset(off.x(), off.y(), off.z()));
            }
        }
        return matches;
    }
}
