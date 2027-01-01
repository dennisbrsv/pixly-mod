package dev.pixly.command;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.hud.HudEditorScreen;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;

/**
 * Minimal client commands to open settings or the overlay editor.
 */
public final class PixlyCommands {
    private PixlyCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("pixly")
                    .executes(ctx -> {
                        openConfig();
                        return 1;
                    })
                    .then(ClientCommands.literal("hud").executes(ctx -> {
                        openHudEditor();
                        return 1;
                    }))
                    .then(ClientCommands.literal("cloud").executes(ctx -> {
                        openCategory(ConfigCategory.CLOUD);
                        return 1;
                    }))
                    .then(ClientCommands.literal("sync").executes(ctx -> {
                        openCategory(ConfigCategory.CLOUD);
                        return 1;
                    }))
                    .then(ClientCommands.literal("login").executes(ctx -> {
                        openCategory(ConfigCategory.CLOUD);
                        if (!PixlyClient.cloudSync().isLoggedIn() && !PixlyClient.cloudSync().isLoggingIn()) {
                            PixlyClient.cloudSync().startClerkLoginAsync();
                        }
                        return 1;
                    }))
                    .then(ClientCommands.literal("scan").executes(ctx -> {
                        PixlyClient.updater().scanAsync(
                                PixlyClient.settings().updateChannel.get(),
                                PixlyClient.settings().fallbackNameMapping.get(),
                                false,
                                PixlyClient.settings().backupOldJars.get()
                        );
                        return 1;
                    })));

            dispatcher.register(ClientCommands.literal("px").executes(ctx -> {
                openConfig();
                return 1;
            }));
        });
    }

    private static void openConfig() {
        openCategory(ConfigCategory.MODS);
    }

    private static void openCategory(ConfigCategory category) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.setScreen(new PixlyConfigScreen(null, category)));
    }

    private static void openHudEditor() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.setScreen(new HudEditorScreen(null)));
    }
}
