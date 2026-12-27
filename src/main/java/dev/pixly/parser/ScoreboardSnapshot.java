package dev.pixly.parser;

import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of parsed sidebar scoreboard lines and SkyBlock metadata.
 */
public record ScoreboardSnapshot(
        String title,
        List<String> rawLines,
        List<String> cleanLines,
        boolean skyBlockDetected,
        String date,
        String time,
        String serverCode,
        String area,
        boolean inRift,
        double purse,
        double bits,
        double motes,
        double copper,
        String slayerBoss,
        String slayerProgress,
        String dungeonFloor,
        String dungeonTime,
        Map<String, String> extras,
        long timestampMs
) {
    public static final ScoreboardSnapshot EMPTY = new ScoreboardSnapshot(
            "", List.of(), List.of(), false, "", "", "", "", false,
            0, 0, 0, 0, "", "", "", "", Map.of(), 0L
    );
}
