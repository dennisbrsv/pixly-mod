package dev.pixly.core.event;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Lightweight, thread-safe, typed event bus for decoupling parsers, modules, and UI.
 */
public final class EventBus {
    private static final Comparator<ListenerEntry<?>> BY_PRIORITY =
            Comparator.<ListenerEntry<?>>comparingInt(e -> e.priority().weight()).reversed();

    private final Map<Class<?>, CopyOnWriteArrayList<ListenerEntry<?>>> listeners = new ConcurrentHashMap<>();

    public <T extends PixlyEvent> Subscription subscribe(Class<T> eventType, Consumer<T> listener) {
        return subscribe(eventType, EventPriority.NORMAL, listener);
    }

    public <T extends PixlyEvent> Subscription subscribe(
            Class<T> eventType,
            EventPriority priority,
            Consumer<T> listener
    ) {
        ListenerEntry<T> entry = new ListenerEntry<>(eventType, priority, listener);
        CopyOnWriteArrayList<ListenerEntry<?>> list =
                listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>());
        synchronized (list) {
            list.add(entry);
            List<ListenerEntry<?>> sorted = new ArrayList<>(list);
            sorted.sort(BY_PRIORITY);
            list.clear();
            list.addAll(sorted);
        }
        return () -> list.remove(entry);
    }

    @SuppressWarnings("unchecked")
    public <T extends PixlyEvent> T post(T event) {
        CopyOnWriteArrayList<ListenerEntry<?>> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty()) {
            return event;
        }
        for (ListenerEntry<?> entry : list) {
            ((Consumer<T>) entry.listener()).accept(event);
        }
        return event;
    }

    public void clear() {
        listeners.clear();
    }

    public interface Subscription extends AutoCloseable {
        void unsubscribe();

        @Override
        default void close() {
            unsubscribe();
        }
    }

    private record ListenerEntry<T extends PixlyEvent>(
            Class<T> type,
            EventPriority priority,
            Consumer<T> listener
    ) {
    }
}
