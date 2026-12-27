package dev.pixly.core.config;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Metadata-rich config setting definition. Both JSON persistence and the Config GUI
 * are driven directly from these definitions so adding new options is effortless.
 */
public abstract class Setting<T> {
    private final String key;
    private final ConfigCategory category;
    private final String group;
    private final String label;
    private final String description;
    private final T defaultValue;
    private final List<String> tags;
    private BooleanSupplier visibleWhen = () -> true;
    private Consumer<T> onChange;
    private T value;

    protected Setting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            T defaultValue,
            List<String> tags
    ) {
        this.key = key;
        this.category = category;
        this.group = group;
        this.label = label;
        this.description = description;
        this.defaultValue = defaultValue;
        this.tags = tags;
        this.value = defaultValue;
    }

    public String key() {
        return key;
    }

    public ConfigCategory category() {
        return category;
    }

    public String group() {
        return group;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public T defaultValue() {
        return defaultValue;
    }

    public List<String> tags() {
        return tags;
    }

    public T get() {
        return value;
    }

    public void set(T newValue) {
        T validated = validate(newValue);
        if ((this.value == null && validated == null) || (this.value != null && this.value.equals(validated))) {
            return;
        }
        this.value = validated;
        if (onChange != null) {
            onChange.accept(validated);
        }
    }

    public void reset() {
        set(defaultValue);
    }

    public boolean isDefault() {
        return (value == null && defaultValue == null) || (value != null && value.equals(defaultValue));
    }

    public boolean isVisible() {
        return visibleWhen.getAsBoolean();
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S visibleWhen(BooleanSupplier predicate) {
        this.visibleWhen = predicate;
        return (S) this;
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S onChange(Consumer<T> callback) {
        this.onChange = callback;
        return (S) this;
    }

    public boolean matchesSearch(String query) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String q = query.trim().toLowerCase();
        if (label.toLowerCase().contains(q)
                || description.toLowerCase().contains(q)
                || group.toLowerCase().contains(q)
                || category.title().toLowerCase().contains(q)
                || key.toLowerCase().contains(q)) {
            return true;
        }
        for (String tag : tags) {
            if (tag.toLowerCase().contains(q)) {
                return true;
            }
        }
        return false;
    }

    protected T validate(T raw) {
        return raw == null ? defaultValue : raw;
    }
}
