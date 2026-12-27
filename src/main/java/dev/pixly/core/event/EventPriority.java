package dev.pixly.core.event;

/**
 * Listener execution priority. Higher values run earlier.
 */
public enum EventPriority {
    HIGHEST(100),
    HIGH(50),
    NORMAL(0),
    LOW(-50),
    LOWEST(-100);

    private final int weight;

    EventPriority(int weight) {
        this.weight = weight;
    }

    public int weight() {
        return weight;
    }
}
