package dev.pixly.core.config;

import java.util.List;

public final class StringSetting extends Setting<String> {
    private final String placeholder;
    private final int maxLength;

    public StringSetting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            String defaultValue,
            String placeholder,
            int maxLength,
            String... tags
    ) {
        super(key, category, group, label, description, defaultValue, List.of(tags));
        this.placeholder = placeholder == null ? "" : placeholder;
        this.maxLength = Math.max(1, maxLength);
    }

    public String placeholder() {
        return placeholder;
    }

    public int maxLength() {
        return maxLength;
    }

    @Override
    protected String validate(String raw) {
        if (raw == null) {
            return defaultValue();
        }
        return raw.length() > maxLength ? raw.substring(0, maxLength) : raw;
    }
}
