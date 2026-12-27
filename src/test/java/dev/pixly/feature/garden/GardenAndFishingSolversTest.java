package dev.pixly.feature.garden;

import dev.pixly.feature.fishing.FishingSolvers;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GardenAndFishingSolversTest {
    @Test
    void gardenBazaarIdNormalization() {
        assertEquals("NETHER_STALK", GardenSolvers.toBazaarId("Nether Wart"));
        assertEquals("MUTANT_NETHER_STALK", GardenSolvers.toBazaarId("Mutant Nether Wart"));
        assertEquals("INK_SACK:3", GardenSolvers.toBazaarId("Cocoa Beans"));
        assertEquals("POTATO_ITEM", GardenSolvers.toBazaarId("Potato"));
        assertEquals("CARROT_ITEM", GardenSolvers.toBazaarId("Carrot"));
        assertEquals("ENCHANTED_HAY_BLOCK", GardenSolvers.toBazaarId("Enchanted Hay Bale"));
        assertEquals("ENCHANTED_RABBIT_FOOT", GardenSolvers.toBazaarId("Enchanted Rabbit's Foot"));
        assertEquals("ENCHANTED_MELON_BLOCK", GardenSolvers.toBazaarId("Enchanted Melon Block"));
        assertEquals("", GardenSolvers.toBazaarId("  "));
    }

    @Test
    void fishingSolversIdentifyCreaturesAndTrophyFish() {
        assertTrue(FishingSolvers.isKnownSeaCreature("[Lv200] Lord Jawbus 100M/100M❤"));
        assertTrue(FishingSolvers.isKnownSeaCreature("[Lv12] Sea Walker 1500/1500❤"));
        assertFalse(FishingSolvers.isKnownSeaCreature("[Lv50] Enderman 10000/10000❤"));

        assertEquals("lord jawbus", FishingSolvers.matchRareSeaCreatureCatch(
                "You have angered a legendary creature... Lord Jawbus has spawned!"));
        assertEquals("thunder", FishingSolvers.matchRareSeaCreatureCatch(
                "You caught a Thunder!"));
        assertNull(FishingSolvers.matchRareSeaCreatureCatch(
                "Someone in chat just said Lord Jawbus"));

        FishingSolvers.TrophyCatch tc = FishingSolvers.parseTrophyCatch(
                "TROPHY FISH! You caught a DIAMOND Golden Fish!");
        assertNotNull(tc);
        assertEquals("DIAMOND", tc.tier());
        assertEquals("Golden Fish", tc.fishName());
        assertNull(FishingSolvers.parseTrophyCatch("You caught a cod."));
    }
}
