package dev.pixly.parser;

import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of a parsed Minecraft / SkyBlock item stack.
 */
public record ParsedItem(
        String registryId,
        String skyBlockId,
        String uuid,
        String displayName,
        String cleanName,
        List<String> loreLines,
        String rarity,
        String reforge,
        int stars,
        boolean recombobulated,
        int count,
        String headTexture,
        long timestamp,
        Map<String, Integer> enchantments,
        Map<String, String> extraAttributes
) {
    public static final ParsedItem EMPTY = new ParsedItem(
            "minecraft:air", "", "", "", "", List.of(), "", "", 0, false, 0, "", 0L, Map.of(), Map.of()
    );

    public boolean isEmpty() {
        return count <= 0 || registryId.equals("minecraft:air");
    }

    public boolean isSkyBlockItem() {
        return !skyBlockId.isEmpty();
    }
}
