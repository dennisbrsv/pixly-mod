package dev.pixly.parser;

import dev.pixly.core.util.TextUtils;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Maintains a rolling buffer of recent chat/system messages for parsing & debugging.
 */
public final class ChatParser {
    private static final int MAX_HISTORY = 120;
    private final Deque<ChatEntry> history = new ArrayDeque<>();

    public record ChatEntry(String raw, String clean, boolean system, long timestampMs) {
    }

    public synchronized String record(Component component, boolean system) {
        String raw = component == null ? "" : component.getString();
        String clean = TextUtils.cleanSkyBlockText(raw);
        if (!clean.isEmpty()) {
            history.addFirst(new ChatEntry(raw, clean, system, System.currentTimeMillis()));
            while (history.size() > MAX_HISTORY) {
                history.removeLast();
            }
        }
        return clean;
    }

    public synchronized List<ChatEntry> recent(int max) {
        return history.stream().limit(Math.max(1, max)).toList();
    }

    public synchronized void reset() {
        history.clear();
    }
}
