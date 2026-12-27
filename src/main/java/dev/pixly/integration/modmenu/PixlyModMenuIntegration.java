package dev.pixly.integration.modmenu;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.pixly.ui.config.PixlyConfigScreen;

/**
 * Optional ModMenu integration opening the Pixly dashboard config screen.
 */
public final class PixlyModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return PixlyConfigScreen::new;
    }
}
