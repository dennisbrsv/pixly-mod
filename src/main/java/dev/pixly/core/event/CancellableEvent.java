package dev.pixly.core.event;

/**
 * Abstract base for events that listeners may cancel.
 */
public abstract class CancellableEvent implements PixlyEvent {
    private boolean cancelled;

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        this.cancelled = true;
    }
}
