package dev.pixly.core.config;

import java.util.List;

public final class ColorSetting extends Setting<Integer> {
    private final int[] presets;

    public ColorSetting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            int defaultArgb,
            int[] presets,
            String... tags
    ) {
        super(key, category, group, label, description, defaultArgb, List.of(tags));
        this.presets = presets == null ? new int[0] : presets.clone();
    }

    public int[] presets() {
        return presets.clone();
    }
}
