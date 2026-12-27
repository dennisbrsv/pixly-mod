package dev.pixly.core.module;

import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;

/**
 * Contract for every modular Pixly feature or subsystem.
 * Future features implement this interface and register with {@link ModuleManager}.
 */
public interface PixlyModule {
    String id();

    String name();

    String description();

    default String category() {
        return "General";
    }

    default void registerSettings(ConfigManager config) {
    }

    default void onInit(EventBus eventBus) {
    }

    default void onTick() {
    }

    default void onWorldReset() {
    }

    default boolean isEnabled() {
        return true;
    }
}
