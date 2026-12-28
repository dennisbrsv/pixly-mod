package dev.pixly.feature.dungeons;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DungeonSolversTest {
    @Test
    void floorRequirementsMatchHypixel() {
        assertEquals(30, DungeonSolvers.FloorRequirement.E.secretPercentage);
        assertEquals(1200, DungeonSolvers.FloorRequirement.E.timeLimitSeconds);
        assertEquals(85, DungeonSolvers.FloorRequirement.F6.secretPercentage);
        assertTrue(DungeonSolvers.FloorRequirement.F6.hasMimic);
        assertEquals(100, DungeonSolvers.FloorRequirement.F7.secretPercentage);
        assertEquals(840, DungeonSolvers.FloorRequirement.F7.timeLimitSeconds);
        assertTrue(DungeonSolvers.FloorRequirement.M7.hasMimic);
        assertEquals(480, DungeonSolvers.FloorRequirement.M5.timeLimitSeconds);
        assertFalse(DungeonSolvers.FloorRequirement.M5.hasMimic);
        assertEquals(DungeonSolvers.FloorRequirement.NONE, DungeonSolvers.FloorRequirement.parse("invalid"));
    }

    @Test
    void exactScoreBreakdownAndGradeThresholds() {
        // Perfect F7 clear with 5 crypts, mimic, prince, no deaths, under 14m -> 308 (S+)
        DungeonSolvers.ScoreBreakdown perfect = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F7, 100, 100.0, 0, false, 0, 420, 5, true, true, false
        );
        assertEquals(100, perfect.skill());
        assertEquals(100, perfect.exploration());
        assertEquals(100, perfect.speed());
        assertEquals(8, perfect.bonus());
        assertEquals(308, perfect.total());
        assertEquals("S+", perfect.grade());

        // Mimic must NOT be assumed killed just because secrets are 100%
        DungeonSolvers.ScoreBreakdown noMimic = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F7, 100, 100.0, 0, false, 0, 420, 5, false, false, false
        );
        assertEquals(5, noMimic.bonus());
        assertEquals(305, noMimic.total());

        // Spirit Pet reduces first death from -2 to -1
        DungeonSolvers.ScoreBreakdown withSpirit = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F7, 100, 100.0, 1, true, 0, 420, 5, false, false, false
        );
        assertEquals(99, withSpirit.skill());
        DungeonSolvers.ScoreBreakdown withoutSpirit = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F7, 100, 100.0, 1, false, 0, 420, 5, false, false, false
        );
        assertEquals(98, withoutSpirit.skill());

        // Paul EZPZ (+10) and failed puzzle (-10)
        DungeonSolvers.ScoreBreakdown paulAndFail = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F7, 100, 100.0, 0, false, 1, 420, 5, false, false, true
        );
        assertEquals(90, paulAndFail.skill());
        assertEquals(15, paulAndFail.bonus());
        assertEquals(305, paulAndFail.total());

        // Crypt cap at 5
        DungeonSolvers.ScoreBreakdown manyCrypts = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F5, 100, 70.0, 0, false, 0, 300, 9, false, false, false
        );
        assertEquals(5, manyCrypts.bonus());
        assertEquals(305, manyCrypts.total());
    }

    @Test
    void speedPenaltyTiers() {
        // F5 limit = 600s. 10% over (660s) => ceil(10 * 0.5) = 5 penalty => 95 speed
        DungeonSolvers.ScoreBreakdown tier1 = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F5, 100, 70.0, 0, false, 0, 660, 0, false, false, false
        );
        assertEquals(95, tier1.speed());

        // 40% over (840s) => 10 + ceil(20 * 1.0) = 30 penalty => 70 speed
        DungeonSolvers.ScoreBreakdown tier2 = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F5, 100, 70.0, 0, false, 0, 840, 0, false, false, false
        );
        assertEquals(70, tier2.speed());

        // 80% over (1080s) => 50 + ceil(20 * 1.5) = 80 penalty => 20 speed
        DungeonSolvers.ScoreBreakdown tier3 = DungeonSolvers.calculateScore(
                DungeonSolvers.FloorRequirement.F5, 100, 70.0, 0, false, 0, 1080, 0, false, false, false
        );
        assertEquals(20, tier3.speed());
    }

    @Test
    void threeWeirdosAndMimicPrincePatterns() {
        assertEquals("Alex", DungeonSolvers.matchThreeWeirdosWinner(
                "[NPC] Alex: The reward isn't in any of our chests."));
        assertEquals("Steve", DungeonSolvers.matchThreeWeirdosWinner(
                "[NPC] Steve: My chest has the reward and I'm telling the truth!"));
        assertNull(DungeonSolvers.matchThreeWeirdosWinner(
                "[NPC] Bob: The reward is in Alex's chest."));
        assertTrue(DungeonSolvers.MIMIC_KILL_PATTERN.matcher("Mimic dead!").matches());
        assertTrue(DungeonSolvers.MIMIC_KILL_PATTERN.matcher("$SKYTILS-DUNGEON-SCORE-MIMIC$").matches());
        assertTrue(DungeonSolvers.PRINCE_KILL_PATTERN.matcher("A Prince falls. +1 Bonus Score").matches());
    }

    @Test
    void triviaLookupHandlesExactAndMultiline() {
        assertEquals("Stalker", DungeonSolvers.lookupTriviaAnswers("What is the status of The Watcher?").getFirst());
        assertEquals("Wool Weaver", DungeonSolvers.lookupTriviaAnswers("who sells stained glass?").getFirst());
        assertTrue(DungeonSolvers.lookupTriviaAnswers("What is the name of the lady of the Nether?").contains("Elle"));
        assertTrue(DungeonSolvers.lookupTriviaAnswers("Not a real question").isEmpty());
    }

    @Test
    void colorTerminalAvoidsCollisionsAndMatchesAliases() {
        assertTrue(DungeonSolvers.matchesColorTerminal("blue", "minecraft:blue_wool"));
        assertTrue(DungeonSolvers.matchesColorTerminal("blue", "minecraft:lapis_lazuli"));
        assertFalse(DungeonSolvers.matchesColorTerminal("blue", "minecraft:light_blue_wool"));
        assertTrue(DungeonSolvers.matchesColorTerminal("light blue", "minecraft:light_blue_wool"));

        assertTrue(DungeonSolvers.matchesColorTerminal("silver", "minecraft:light_gray_dye"));
        assertFalse(DungeonSolvers.matchesColorTerminal("gray", "minecraft:light_gray_wool"));
        assertTrue(DungeonSolvers.matchesColorTerminal("white", "minecraft:bone_meal"));
        assertTrue(DungeonSolvers.matchesColorTerminal("black", "minecraft:ink_sac"));
        assertTrue(DungeonSolvers.matchesColorTerminal("brown", "minecraft:cocoa_beans"));
    }

    @Test
    void rubixCycleAndShortestClicks() {
        assertEquals(0, DungeonSolvers.rubixColorIndex("minecraft:red_stained_glass_pane"));
        assertEquals(4, DungeonSolvers.rubixColorIndex("minecraft:blue_stained_glass_pane"));
        assertEquals(-1, DungeonSolvers.rubixColorIndex("minecraft:red_wool"));

        assertEquals(0, DungeonSolvers.rubixClickDelta(2, 2));
        assertEquals(2, DungeonSolvers.rubixClickDelta(0, 2));
        assertEquals(-1, DungeonSolvers.rubixClickDelta(0, 4));
        assertEquals(1, DungeonSolvers.rubixClickDelta(4, 0));
    }
}
