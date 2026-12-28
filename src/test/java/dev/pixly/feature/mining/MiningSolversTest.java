package dev.pixly.feature.mining;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MiningSolversTest {
    @Test
    void allTwelveFetchurCluesMatch() {
        Map<String, String> cases = Map.ofEntries(
                Map.entry("[NPC] Fetchur: theyre yellow and see through", "20x Yellow Stained Glass"),
                Map.entry("[NPC] Fetchur: its circular and sometimes moves", "1x Compass"),
                Map.entry("[NPC] Fetchur: its expensive minerals", "20x Mithril"),
                Map.entry("[NPC] Fetchur: its useful during celebrations", "1x Firework Rocket"),
                Map.entry("[NPC] Fetchur: its hot and gives energy", "1x Cheap / Decent / Black Coffee"),
                Map.entry("[NPC] Fetchur: its tall and can be opened", "1x Wooden / Iron Door"),
                Map.entry("[NPC] Fetchur: theyre brown and fluffy", "3x Rabbit's Foot"),
                Map.entry("[NPC] Fetchur: its explosive but more than usual", "1x Superboom TNT"),
                Map.entry("[NPC] Fetchur: its wearable and grows", "1x Pumpkin"),
                Map.entry("[NPC] Fetchur: its shiny and makes sparks", "1x Flint and Steel"),
                Map.entry("[NPC] Fetchur: its green and some dudes trade stuff for it", "1x Emerald"),
                Map.entry("[NPC] Fetchur: theyre red and soft", "50x Red Wool")
        );
        cases.forEach((line, expected) -> assertEquals(expected, MiningSolvers.solveFetchur(line), line));
        assertNull(MiningSolvers.solveFetchur("[NPC] Fetchur: Hello there!"));
    }

    @Test
    void puzzlerSolvesStandardAndFallbackGlyphs() {
        // ▲: z++, ▼: z--, ◀: x++, ▶: x--
        MiningSolvers.BlockCoord origin = MiningSolvers.PUZZLER_ORIGIN;
        assertEquals(new MiningSolvers.BlockCoord(origin.x(), origin.y(), origin.z() + 10),
                MiningSolvers.solvePuzzler("[NPC] Puzzler: ▲▲▲▲▲▲▲▲▲▲"));
        assertEquals(new MiningSolvers.BlockCoord(origin.x() + 2, origin.y(), origin.z() - 2),
                MiningSolvers.solvePuzzler("[NPC] Puzzler: ◀◀▼▼◀▶▲▼▲▼"));
        // Fallback glyphs ◄ / ► (7 left, 1 right => x + 6; 1 up, 1 down => z + 0)
        assertEquals(new MiningSolvers.BlockCoord(origin.x() + 6, origin.y(), origin.z()),
                MiningSolvers.solvePuzzler("[NPC] Puzzler: ◄◄◄◄◄◄◄►▲▼"));
        assertNull(MiningSolvers.solvePuzzler("[NPC] Puzzler: ▲▲▲"));
    }

    @Test
    void minesOfDivanKeepersAndAll42OffsetsAreDistinct() {
        assertEquals(42, MiningSolvers.DIVAN_TREASURE_OFFSETS.size());
        assertEquals(42, new HashSet<>(MiningSolvers.DIVAN_TREASURE_OFFSETS).size());

        MiningSolvers.BlockCoord center = MiningSolvers.computeMinesCenter("Keeper of Diamond", 500, 100, 500);
        assertEquals(new MiningSolvers.BlockCoord(533, 100, 503), center);
        assertEquals(new MiningSolvers.BlockCoord(467, 100, 497),
                MiningSolvers.computeMinesCenter("Keeper of Lapis", 500, 100, 500));
        assertEquals(new MiningSolvers.BlockCoord(497, 100, 533),
                MiningSolvers.computeMinesCenter("Keeper of Emerald", 500, 100, 500));
        assertEquals(new MiningSolvers.BlockCoord(503, 100, 467),
                MiningSolvers.computeMinesCenter("Keeper of Gold", 500, 100, 500));
        assertNull(MiningSolvers.computeMinesCenter("Keeper of Cobble", 0, 0, 0));

        // Verify exact triangulation on a real offset
        MiningSolvers.BlockCoord targetOff = MiningSolvers.DIVAN_TREASURE_OFFSETS.getFirst();
        MiningSolvers.BlockCoord expectedChest = center.offset(targetOff.x(), targetOff.y(), targetOff.z());
        double dist = center.offset(targetOff.x(), targetOff.y() + 1, targetOff.z()).distanceTo(510.5, 80.0, 520.5);
        List<MiningSolvers.BlockCoord> matched = MiningSolvers.matchDivanTreasures(center, 510.5, 80.0, 520.5, dist);
        assertTrue(matched.contains(expectedChest));
    }
}
