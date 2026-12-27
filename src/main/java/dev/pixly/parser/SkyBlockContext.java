package dev.pixly.parser;

/**
 * Unified high-level snapshot of where the player is and what SkyBlock state is active.
 */
public record SkyBlockContext(
        boolean onHypixel,
        boolean onSkyBlock,
        String serverAddress,
        String serverCode,
        String island,
        String area,
        String profileName,
        boolean inRift,
        double purse,
        double bits,
        double motes,
        double copper,
        String date,
        String time,
        String activeEvent,
        int onlinePlayers,
        int fps,
        int pingMs,
        double estimatedTps,
        ActionBarSnapshot vitals
) {
    public static final SkyBlockContext EMPTY = new SkyBlockContext(
            false, false, "", "", "Unknown", "Overworld", "None", false,
            0, 0, 0, 0, "", "", "", 0, 0, 0, 20.0, ActionBarSnapshot.EMPTY
    );
}
