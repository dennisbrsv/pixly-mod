package dev.pixly.feature.garden;

import java.util.Locale;
import java.util.Map;

/**
 * Pure name-to-Bazaar-ID normalization for Garden Visitor cost calculations.
 */
public final class GardenSolvers {
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("NETHER WART", "NETHER_STALK"),
            Map.entry("ENCHANTED NETHER WART", "ENCHANTED_NETHER_STALK"),
            Map.entry("MUTANT NETHER WART", "MUTANT_NETHER_STALK"),
            Map.entry("COCOA BEANS", "INK_SACK:3"),
            Map.entry("ENCHANTED COCOA BEANS", "ENCHANTED_COCOA"),
            Map.entry("ENCHANTED SUGAR CANE", "ENCHANTED_SUGAR_CANE"),
            Map.entry("RABBIT'S FOOT", "RABBIT_FOOT"),
            Map.entry("ENCHANTED RABBIT'S FOOT", "ENCHANTED_RABBIT_FOOT"),
            Map.entry("RAW CHICKEN", "RAW_CHICKEN"),
            Map.entry("ENCHANTED RAW CHICKEN", "ENCHANTED_RAW_CHICKEN"),
            Map.entry("POTATO", "POTATO_ITEM"),
            Map.entry("CARROT", "CARROT_ITEM"),
            Map.entry("WHEAT", "WHEAT"),
            Map.entry("RED MUSHROOM", "RED_MUSHROOM"),
            Map.entry("BROWN MUSHROOM", "BROWN_MUSHROOM"),
            Map.entry("POLISHED PUMPKIN", "POLISHED_PUMPKIN"),
            Map.entry("CONDENSED FERMENTO", "CONDENSED_FERMENTO"),
            Map.entry("ENCHANTED HAY BALE", "ENCHANTED_HAY_BLOCK"),
            Map.entry("TIGHTLY-TIED HAY BALE", "TIGHTLY_TIED_HAY_BALE"),
            Map.entry("BOX OF SEEDS", "BOX_OF_SEEDS")
    );

    private GardenSolvers() {
    }

    public static String toBazaarId(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            return "";
        }
        String upper = displayName.trim().toUpperCase(Locale.ROOT);
        String mapped = ALIASES.get(upper);
        if (mapped != null) {
            return mapped;
        }
        return upper.replace("'", "").replace('-', '_').replaceAll("\\s+", "_");
    }
}
