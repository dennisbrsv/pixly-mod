package dev.pixly.parser;

/**
 * Immutable snapshot of parsed Hypixel SkyBlock action bar stats.
 */
public record ActionBarSnapshot(
        String rawClean,
        double health,
        double maxHealth,
        double defense,
        double mana,
        double maxMana,
        double overflowMana,
        int secretsFound,
        int secretsTotal,
        double drillFuel,
        double maxDrillFuel,
        String skillGainText,
        String riftTime,
        long timestampMs
) {
    public static final ActionBarSnapshot EMPTY = new ActionBarSnapshot(
            "", 0, 0, 0, 0, 0, 0, -1, -1, -1, -1, "", "", 0L
    );

    public double effectiveHealth() {
        return health * (1.0 + Math.max(0.0, defense) / 100.0);
    }

    public float healthRatio() {
        return maxHealth <= 0 ? 0f : (float) Math.max(0.0, Math.min(1.0, health / maxHealth));
    }

    public float manaRatio() {
        return maxMana <= 0 ? 0f : (float) Math.max(0.0, Math.min(1.0, mana / maxMana));
    }

    public boolean hasData() {
        return maxHealth > 0 || maxMana > 0 || defense > 0 || !rawClean.isEmpty();
    }
}
