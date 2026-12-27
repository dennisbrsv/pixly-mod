package dev.pixly.parser;

import dev.pixly.core.util.NumberFormatter;
import dev.pixly.core.util.TextUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scans nearby entities, parses SkyBlock mob nametags/HP/levels, detects NPCs,
 * and links stacked hologram ArmorStands to their underlying entity.
 */
public final class EntityParser {
    private static final Pattern SB_LEVEL = Pattern.compile("\\[Lv(\\d+)]");
    private static final Pattern SB_HEALTH = Pattern.compile("([\\d.,]+[kKmMbBtT]?)/([\\d.,]+[kKmMbBtT]?)\\s*❤");

    public List<ParsedEntity> scan(Minecraft client, double maxRadius, int maxEntities) {
        if (client == null || client.level == null || client.player == null) {
            return List.of();
        }
        ClientLevel level = client.level;
        Player self = client.player;
        Vec3 selfPos = self.position();
        double maxDistSq = maxRadius * maxRadius;

        List<RawCandidate> raw = new ArrayList<>();
        List<ArmorStand> holograms = new ArrayList<>();

        for (Entity entity : level.entitiesForRendering()) {
            if (entity == self || entity.isRemoved()) {
                continue;
            }
            double distSq = entity.position().distanceToSqr(selfPos);
            if (distSq > maxDistSq) {
                continue;
            }
            if (entity instanceof ArmorStand stand && isHologramStand(stand)) {
                holograms.add(stand);
            }
            raw.add(new RawCandidate(entity, Math.sqrt(distSq)));
        }

        // Map stacked hologram text lines to the closest non-hologram entity underneath them
        Map<Integer, List<String>> linked = new HashMap<>();
        for (ArmorStand holo : holograms) {
            String text = TextUtils.cleanSkyBlockText(holo.getName().getString());
            if (text.isEmpty()) {
                continue;
            }
            Entity bestOwner = null;
            double bestScore = 1.65; // horizontal proximity threshold
            for (RawCandidate cand : raw) {
                Entity e = cand.entity();
                if (e instanceof ArmorStand) {
                    continue;
                }
                double dx = holo.getX() - e.getX();
                double dz = holo.getZ() - e.getZ();
                double dy = holo.getY() - e.getY();
                double horiz = Math.hypot(dx, dz);
                if (horiz < 1.25 && dy >= -0.35 && dy <= 4.2) {
                    double score = horiz + Math.abs(dy - 2.0) * 0.15;
                    if (score < bestScore) {
                        bestScore = score;
                        bestOwner = e;
                    }
                }
            }
            if (bestOwner != null) {
                linked.computeIfAbsent(bestOwner.getId(), k -> new ArrayList<>()).add(text);
            }
        }

        raw.sort(Comparator.comparingDouble(RawCandidate::distance));
        int limit = Math.min(raw.size(), Math.max(8, maxEntities));
        List<ParsedEntity> result = new ArrayList<>(limit);

        for (int i = 0; i < limit; i++) {
            RawCandidate cand = raw.get(i);
            Entity e = cand.entity();
            String typeId = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
            String rawName = e.hasCustomName() && e.getCustomName() != null
                    ? e.getCustomName().getString()
                    : e.getDisplayName().getString();
            String cleanName = TextUtils.cleanSkyBlockText(rawName);
            List<String> holoLines = linked.getOrDefault(e.getId(), List.of());

            double hp = 0;
            double maxHp = 0;
            int mobLevel = 0;
            boolean sbHpParsed = false;

            if (e instanceof LivingEntity living) {
                hp = living.getHealth();
                maxHp = living.getMaxHealth();
            }

            // Try parsing SkyBlock health & level from own name or linked hologram lines
            List<String> textSources = new ArrayList<>(holoLines.size() + 1);
            textSources.add(cleanName);
            textSources.addAll(holoLines);
            for (String src : textSources) {
                if (mobLevel == 0) {
                    Matcher lm = SB_LEVEL.matcher(src);
                    if (lm.find()) {
                        mobLevel = Integer.parseInt(lm.group(1));
                    }
                }
                if (!sbHpParsed) {
                    Matcher hm = SB_HEALTH.matcher(src);
                    if (hm.find()) {
                        hp = NumberFormatter.parseCompact(hm.group(1), hp);
                        maxHp = NumberFormatter.parseCompact(hm.group(2), maxHp);
                        sbHpParsed = true;
                    }
                }
            }

            ParsedEntity.EntityKind kind = classify(e, cleanName, holoLines);
            ParsedItem mainHand = ParsedItem.EMPTY;
            List<ParsedItem> armor = List.of();
            String headTexture = "";

            if (e instanceof LivingEntity living) {
                mainHand = ItemParser.parse(living.getMainHandItem());
                List<ParsedItem> armorList = new ArrayList<>(4);
                for (EquipmentSlot slot : new EquipmentSlot[]{
                        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
                }) {
                    ItemStack stack = living.getItemBySlot(slot);
                    ParsedItem parsed = ItemParser.parse(stack);
                    if (!parsed.isEmpty()) {
                        armorList.add(parsed);
                        if (slot == EquipmentSlot.HEAD && !parsed.headTexture().isEmpty()) {
                            headTexture = parsed.headTexture();
                        }
                    }
                }
                armor = List.copyOf(armorList);
            } else if (e instanceof ItemEntity itemEntity) {
                mainHand = ItemParser.parse(itemEntity.getItem());
            }

            if (headTexture.isEmpty() && e instanceof ArmorStand stand) {
                ItemStack head = stand.getItemBySlot(EquipmentSlot.HEAD);
                if (!head.isEmpty()) {
                    headTexture = ItemParser.extractHeadTexture(head.get(DataComponents.PROFILE));
                }
            }

            Vec3 vel = e.getDeltaMovement();
            boolean los = false;
            try {
                los = self.hasLineOfSight(e);
            } catch (Exception ignored) {
            }

            result.add(new ParsedEntity(
                    e.getId(),
                    e.getUUID().toString(),
                    kind,
                    typeId,
                    rawName,
                    cleanName,
                    e.getX(),
                    e.getY(),
                    e.getZ(),
                    vel.x,
                    vel.y,
                    vel.z,
                    e.getYRot(),
                    e.getXRot(),
                    cand.distance(),
                    hp,
                    maxHp,
                    mobLevel,
                    sbHpParsed,
                    e.isInvisible(),
                    los,
                    headTexture,
                    mainHand,
                    armor,
                    List.copyOf(holoLines)
            ));
        }

        return List.copyOf(result);
    }

    public static Optional<ParsedEntity> findNearest(List<ParsedEntity> entities, String nameSubstring) {
        String lower = nameSubstring.toLowerCase();
        return entities.stream()
                .filter(e -> e.cleanName().toLowerCase().contains(lower)
                        || e.linkedHolograms().stream().anyMatch(h -> h.toLowerCase().contains(lower)))
                .min(Comparator.comparingDouble(ParsedEntity::distance));
    }

    private static boolean isHologramStand(ArmorStand stand) {
        return stand.isInvisible() && stand.hasCustomName() && stand.getCustomName() != null;
    }

    private static ParsedEntity.EntityKind classify(Entity e, String cleanName, List<String> holos) {
        if (e instanceof Player p) {
            // Hypixel NPCs typically use v2 UUIDs (version 2)
            return p.getUUID().version() == 2 ? ParsedEntity.EntityKind.NPC : ParsedEntity.EntityKind.PLAYER;
        }
        if (e instanceof ArmorStand stand) {
            return isHologramStand(stand) ? ParsedEntity.EntityKind.HOLOGRAM : ParsedEntity.EntityKind.ARMOR_STAND;
        }
        if (e instanceof Display) {
            return ParsedEntity.EntityKind.DISPLAY;
        }
        if (e instanceof ItemEntity) {
            return ParsedEntity.EntityKind.ITEM;
        }
        if (e instanceof Projectile) {
            return ParsedEntity.EntityKind.PROJECTILE;
        }
        if (e instanceof LivingEntity) {
            String combined = (cleanName + " " + String.join(" ", holos)).toLowerCase();
            if (combined.contains("revenant") || combined.contains("tarantula broodfather")
                    || combined.contains("sven packmaster") || combined.contains("voidgloom")
                    || combined.contains("inferno demonlord") || combined.contains("riftstalker")) {
                return ParsedEntity.EntityKind.SLAYER;
            }
            return ParsedEntity.EntityKind.MOB;
        }
        return ParsedEntity.EntityKind.OTHER;
    }

    private record RawCandidate(Entity entity, double distance) {
    }
}
