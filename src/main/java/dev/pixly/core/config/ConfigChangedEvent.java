package dev.pixly.core.config;

import dev.pixly.core.event.PixlyEvent;

/**
 * Fired whenever a configuration setting changes or resets.
 */
public record ConfigChangedEvent(ConfigManager config) implements PixlyEvent {
}
