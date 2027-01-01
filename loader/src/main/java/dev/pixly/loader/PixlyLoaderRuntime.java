package dev.pixly.loader;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds metadata about mod jars dynamically loaded from the Pixly server during preLaunch.
 */
public final class PixlyLoaderRuntime {
    private static final List<LoadedMod> LOADED_MODS = new ArrayList<>();

    private PixlyLoaderRuntime() {
    }

    public static synchronized void register(LoadedMod mod) {
        LOADED_MODS.add(mod);
    }

    public static synchronized List<LoadedMod> loadedMods() {
        return Collections.unmodifiableList(new ArrayList<>(LOADED_MODS));
    }

    public static synchronized boolean hasLoadedMod(String modId) {
        for (LoadedMod mod : LOADED_MODS) {
            if (mod.modId().equals(modId)) {
                return true;
            }
        }
        return false;
    }

    public record LoadedMod(
            String modId,
            String version,
            Path jarPath,
            String sha256,
            List<String> clientEntrypoints,
            List<String> modmenuEntrypoints
    ) {
    }
}
