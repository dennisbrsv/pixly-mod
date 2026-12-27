package dev.pixly.core.module;

import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry and lifecycle coordinator for modular Pixly features.
 */
public final class ModuleManager {
    private final Map<String, PixlyModule> modules = new LinkedHashMap<>();

    public void register(PixlyModule module) {
        if (modules.containsKey(module.id())) {
            throw new IllegalArgumentException("Duplicate module id: " + module.id());
        }
        modules.put(module.id(), module);
    }

    public void registerAllSettings(ConfigManager config) {
        for (PixlyModule module : modules.values()) {
            module.registerSettings(config);
        }
    }

    public void initAll(EventBus eventBus) {
        for (PixlyModule module : modules.values()) {
            module.onInit(eventBus);
        }
    }

    public void tickAll() {
        for (PixlyModule module : modules.values()) {
            if (module.isEnabled()) {
                module.onTick();
            }
        }
    }

    public void resetWorldAll() {
        for (PixlyModule module : modules.values()) {
            module.onWorldReset();
        }
    }

    public List<PixlyModule> all() {
        return Collections.unmodifiableList(new ArrayList<>(modules.values()));
    }

    public int enabledCount() {
        int count = 0;
        for (PixlyModule module : modules.values()) {
            if (module.isEnabled()) {
                count++;
            }
        }
        return count;
    }
}
