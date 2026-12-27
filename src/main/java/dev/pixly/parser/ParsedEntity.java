package dev.pixly.parser;

import java.util.List;

/**
 * Immutable snapshot of a nearby entity with linked SkyBlock holograms and parsed mob health.
 */
public record ParsedEntity(
        int entityId,
        String uuid,
        EntityKind kind,
        String entityTypeId,
        String rawName,
        String cleanName,
        double x,
        double y,
        double z,
        double vx,
        double vy,
        double vz,
        float yaw,
        float pitch,
        double distance,
        double health,
        double maxHealth,
        int mobLevel,
        boolean skyBlockHealthParsed,
        boolean invisible,
        boolean hasLineOfSight,
        String headTexture,
        ParsedItem mainHand,
        List<ParsedItem> armor,
        List<String> linkedHolograms
) {
    public enum EntityKind {
        PLAYER("Player"),
        NPC("NPC"),
        MOB("Mob"),
        SLAYER("Slayer"),
        ARMOR_STAND("Stand"),
        HOLOGRAM("Hologram"),
        DISPLAY("Display"),
        ITEM("Item"),
        PROJECTILE("Proj"),
        OTHER("Entity");

        private final String label;

        EntityKind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public float healthRatio() {
        return maxHealth <= 0 ? 0f : (float) Math.max(0.0, Math.min(1.0, health / maxHealth));
    }
}
