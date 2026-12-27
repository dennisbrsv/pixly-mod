package dev.pixly.parser;

import dev.pixly.core.util.TextUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Nameable;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
//? if !mc26_2 {
import net.minecraft.world.level.block.entity.SignTextSlot;
//?}
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses targeted blocks, nearby blocks of interest (skulls/chests/signs/ores),
 * block entities, and records recent block updates for future mining/farming modules.
 */
public final class BlockParser {
    private static final int MAX_RECENT_UPDATES = 64;

    private final Deque<BlockUpdateRecord> recentUpdates = new ArrayDeque<>();

    public record BlockUpdateRecord(int x, int y, int z, String blockId, long timestampMs) {
    }

    public synchronized void recordUpdate(BlockPos pos, BlockState newState) {
        if (pos == null || newState == null) {
            return;
        }
        String id = BuiltInRegistries.BLOCK.getKey(newState.getBlock()).toString();
        recentUpdates.addFirst(new BlockUpdateRecord(pos.getX(), pos.getY(), pos.getZ(), id, System.currentTimeMillis()));
        while (recentUpdates.size() > MAX_RECENT_UPDATES) {
            recentUpdates.removeLast();
        }
    }

    public synchronized List<BlockUpdateRecord> recentUpdates() {
        return List.copyOf(recentUpdates);
    }

    public synchronized void reset() {
        recentUpdates.clear();
    }

    public ParsedBlock parseTarget(Minecraft client) {
        if (client == null || client.level == null || client.player == null) {
            return ParsedBlock.EMPTY;
        }
        HitResult hit = client.hitResult;
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            return ParsedBlock.EMPTY;
        }
        return parseAt(client.level, blockHit.getBlockPos(), client.player.position().distanceTo(blockHit.getLocation()));
    }

    public ParsedBlock parseAt(ClientLevel level, BlockPos pos, double distance) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return ParsedBlock.EMPTY;
        }
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        Map<String, String> props = new LinkedHashMap<>();
        for (Property<?> prop : state.getProperties()) {
            props.put(prop.getName(), state.getValue(prop).toString());
        }

        String blockEntityType = "";
        String containerTitle = "";
        List<String> signLines = List.of();
        String headTexture = "";

        BlockEntity be = level.getBlockEntity(pos);
        if (be != null) {
            blockEntityType = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()) != null
                    ? BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).toString()
                    : be.getClass().getSimpleName();
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                containerTitle = TextUtils.cleanSkyBlockText(nameable.getCustomName().getString());
            }
            if (be instanceof SignBlockEntity sign) {
                List<String> lines = new ArrayList<>(8);
                //? if mc26_2 {
                /*var frontText = sign.getFrontText();
                var backText = sign.getBackText();
                *///?} else {
                var frontText = sign.getText(SignTextSlot.FRONT);
                var backText = sign.getText(SignTextSlot.BACK);
                //?}
                for (Component c : frontText.getMessages(false)) {
                    String s = TextUtils.cleanSkyBlockText(c.getString());
                    if (!s.isEmpty()) {
                        lines.add(s);
                    }
                }
                for (Component c : backText.getMessages(false)) {
                    String s = TextUtils.cleanSkyBlockText(c.getString());
                    if (!s.isEmpty()) {
                        lines.add(s);
                    }
                }
                signLines = List.copyOf(lines);
            } else if (be instanceof SkullBlockEntity skull) {
                headTexture = ItemParser.extractHeadTexture(skull.getOwnerProfile());
            }
        }

        int skyLight = level.getBrightness(LightLayer.SKY, pos);
        int blockLight = level.getBrightness(LightLayer.BLOCK, pos);
        String biomeId = level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString()).orElse("");
        boolean hasCollision = !state.getCollisionShape(level, pos).isEmpty();

        return new ParsedBlock(
                pos.getX(),
                pos.getY(),
                pos.getZ(),
                blockId,
                Map.copyOf(props),
                blockEntityType,
                containerTitle,
                signLines,
                headTexture,
                skyLight,
                blockLight,
                biomeId,
                hasCollision,
                distance
        );
    }

    /**
     * Scans a small cubic radius around the player for block entities & interesting blocks.
     */
    public List<ParsedBlock> scanNearbyBlockEntities(Minecraft client, int radius, int limit) {
        if (client == null || client.level == null || client.player == null) {
            return List.of();
        }
        ClientLevel level = client.level;
        BlockPos origin = client.player.blockPosition();
        List<ParsedBlock> found = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int r = Math.min(16, Math.max(2, radius));
        for (int dx = -r; dx <= r && found.size() < limit; dx++) {
            for (int dy = -Math.min(8, r); dy <= Math.min(8, r) && found.size() < limit; dy++) {
                for (int dz = -r; dz <= r && found.size() < limit; dz++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (level.getBlockEntity(cursor) != null) {
                        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        found.add(parseAt(level, cursor.immutable(), dist));
                    }
                }
            }
        }
        return List.copyOf(found);
    }
}
