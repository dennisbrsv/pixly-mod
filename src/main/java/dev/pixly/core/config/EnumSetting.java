package dev.pixly.core.config;

import java.util.List;
import java.util.function.Function;

public final class EnumSetting<E extends Enum<E>> extends Setting<E> {
    private final Class<E> enumType;
    private final E[] values;
    private final Function<E, String> labelProvider;

    public EnumSetting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            E defaultValue,
            Function<E, String> labelProvider,
            String... tags
    ) {
        super(key, category, group, label, description, defaultValue, List.of(tags));
        this.enumType = defaultValue.getDeclaringClass();
        this.values = enumType.getEnumConstants();
        this.labelProvider = labelProvider;
    }

    public Class<E> enumType() {
        return enumType;
    }

    public E[] values() {
        return values;
    }

    public String labelOf(E value) {
        return labelProvider.apply(value);
    }

    public void cycle(int delta) {
        int idx = get().ordinal();
        int next = (idx + delta + values.length) % values.length;
        set(values[next]);
    }
}
