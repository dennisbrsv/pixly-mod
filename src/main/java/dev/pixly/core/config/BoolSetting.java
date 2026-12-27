package dev.pixly.core.config;

import java.util.List;

public final class BoolSetting extends Setting<Boolean> {
    public BoolSetting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            boolean defaultValue,
            String... tags
    ) {
        super(key, category, group, label, description, defaultValue, List.of(tags));
    }

    public void toggle() {
        set(!get());
    }
}
