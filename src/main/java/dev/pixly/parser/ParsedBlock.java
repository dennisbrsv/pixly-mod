package dev.pixly.parser;

import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of a targeted or scanned block, including block entity metadata.
 */
public record ParsedBlock(
        int x,
        int y,
        int z,
        String blockId,
        Map<String, String> properties,
        String blockEntityType,
        String containerTitle,
        List<String> signLines,
        String headTexture,
        int skyLight,
        int blockLight,
        String biomeId,
        boolean hasCollision,
        double distance
) {
    public static final ParsedBlock EMPTY = new ParsedBlock(
            0, 0, 0, "minecraft:air", Map.of(), "", "", List.of(), "", 0, 0, "", false, 0
    );

    public boolean isEmpty() {
        return blockId.equals("minecraft:air");
    }

    public String shortId() {
        int colon = blockId.indexOf(':');
        return colon >= 0 ? blockId.substring(colon + 1) : blockId;
    }
}
