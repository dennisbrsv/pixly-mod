package dev.pixly.core.config;

import java.util.List;
import java.util.Locale;

public final class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final String suffix;
    private final int decimals;

    public NumberSetting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            double defaultValue,
            double min,
            double max,
            double step,
            String suffix,
            int decimals,
            String... tags
    ) {
        super(key, category, group, label, description, defaultValue, List.of(tags));
        this.min = min;
        this.max = max;
        this.step = step;
        this.suffix = suffix == null ? "" : suffix;
        this.decimals = Math.max(0, decimals);
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    public double step() {
        return step;
    }

    public String suffix() {
        return suffix;
    }

    public int decimals() {
        return decimals;
    }

    public int intValue() {
        return (int) Math.round(get());
    }

    public float floatValue() {
        return get().floatValue();
    }

    public float normalized() {
        if (max <= min) {
            return 0f;
        }
        return (float) ((get() - min) / (max - min));
    }

    public void setNormalized(double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        set(min + clamped * (max - min));
    }

    public String formatValue() {
        if (decimals == 0) {
            return Math.round(get()) + suffix;
        }
        return String.format(Locale.US, "%." + decimals + "f%s", get(), suffix);
    }

    @Override
    protected Double validate(Double raw) {
        if (raw == null || Double.isNaN(raw) || Double.isInfinite(raw)) {
            return defaultValue();
        }
        double clamped = Math.max(min, Math.min(max, raw));
        if (step > 0.0) {
            clamped = Math.round((clamped - min) / step) * step + min;
            clamped = Math.max(min, Math.min(max, clamped));
        }
        return clamped;
    }
}
