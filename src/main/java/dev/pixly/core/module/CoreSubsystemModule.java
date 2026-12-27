package dev.pixly.core.module;

import java.util.function.BooleanSupplier;

/**
 * Lightweight descriptor module for registering core subsystems on the Overview dashboard.
 */
public record CoreSubsystemModule(
        String id,
        String name,
        String description,
        String category,
        BooleanSupplier enabledCheck
) implements PixlyModule {
    @Override
    public boolean isEnabled() {
        return enabledCheck.getAsBoolean();
    }
}
