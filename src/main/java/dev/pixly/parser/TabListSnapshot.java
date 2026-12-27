package dev.pixly.parser;

import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of the player tab list, header/footer, and parsed SkyBlock widgets.
 */
public record TabListSnapshot(
        String header,
        String footer,
        List<TabEntry> entries,
        Map<String, TabWidget> widgets,
        String profileName,
        String serverId,
        String area,
        int playerCount,
        long timestampMs
) {
    public static final TabListSnapshot EMPTY = new TabListSnapshot(
            "", "", List.of(), Map.of(), "", "", "", 0, 0L
    );

    public record TabEntry(
            String uuid,
            String profileName,
            String rawDisplay,
            String cleanDisplay,
            int latency,
            String teamName
    ) {
    }

    public record TabWidget(
            String title,
            List<String> lines,
            Map<String, String> keyValues
    ) {
    }
}
