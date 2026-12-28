package dev.pixly.feature.updater;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persists per-file update selection toggles and manual Modrinth project mappings.
 */
public final class UpdaterConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<String, Boolean> selectedByFile = new LinkedHashMap<>();
    private final Map<String, String> manualProjectByFile = new LinkedHashMap<>();

    public UpdaterConfig(Path file) {
        this.file = file;
    }

    public boolean isSelected(String fileName, boolean defaultValue) {
        return selectedByFile.getOrDefault(fileName, defaultValue);
    }

    public void setSelected(String fileName, boolean selected) {
        selectedByFile.put(fileName, selected);
    }

    public String manualProject(String fileName) {
        return manualProjectByFile.getOrDefault(fileName, "");
    }

    public void setManualProject(String fileName, String projectIdOrSlug) {
        if (projectIdOrSlug == null || projectIdOrSlug.isBlank()) {
            manualProjectByFile.remove(fileName);
        } else {
            manualProjectByFile.put(fileName, projectIdOrSlug.trim());
        }
    }

    public void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                return;
            }
            JsonObject root = parsed.getAsJsonObject();
            if (root.has("selected") && root.get("selected").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("selected").entrySet()) {
                    selectedByFile.put(e.getKey(), e.getValue().getAsBoolean());
                }
            }
            if (root.has("mappings") && root.get("mappings").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("mappings").entrySet()) {
                    manualProjectByFile.put(e.getKey(), e.getValue().getAsString());
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void save() {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            JsonObject sel = new JsonObject();
            selectedByFile.forEach(sel::addProperty);
            JsonObject map = new JsonObject();
            manualProjectByFile.forEach(map::addProperty);
            root.add("selected", sel);
            root.add("mappings", map);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) {
        }
    }
}
