package dev.pixly.loader;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint invoked by Fabric once Minecraft initializes.
 * Delegates to every ClientModInitializer declared by the jars dynamically loaded from the Pixly server.
 */
public final class PixlyLoaderClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("PixlyLoader");

    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        for (PixlyLoaderRuntime.LoadedMod mod : PixlyLoaderRuntime.loadedMods()) {
            // Avoid double initialization if a standalone copy of the same mod is also in mods/
            if (loader.isModLoaded(mod.modId())) {
                LOGGER.info("Skipping dynamic client init for '{}' because it is already loaded natively.", mod.modId());
                continue;
            }
            for (String className : mod.clientEntrypoints()) {
                try {
                    Class<?> cls = Class.forName(className, true, PixlyLoaderClient.class.getClassLoader());
                    Object instance = cls.getDeclaredConstructor().newInstance();
                    if (instance instanceof ClientModInitializer initializer) {
                        initializer.onInitializeClient();
                        LOGGER.info("Initialized {} ({}) directly from server cache.", mod.modId(), mod.version());
                    } else {
                        LOGGER.warn("Entrypoint {} does not implement ClientModInitializer.", className);
                    }
                } catch (Throwable t) {
                    LOGGER.error("Failed initializing dynamically loaded entrypoint {}", className, t);
                }
            }
        }
    }
}
