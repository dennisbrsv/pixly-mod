package dev.pixly.core.config;

import java.util.List;

public final class ActionSetting extends Setting<Boolean> {
    private final String buttonLabel;
    private final Runnable action;

    public ActionSetting(
            String key,
            ConfigCategory category,
            String group,
            String label,
            String description,
            String buttonLabel,
            Runnable action,
            String... tags
    ) {
        super(key, category, group, label, description, Boolean.FALSE, List.of(tags));
        this.buttonLabel = buttonLabel;
        this.action = action;
    }

    public String buttonLabel() {
        return buttonLabel;
    }

    public void run() {
        if (action != null) {
            action.run();
        }
    }
}
