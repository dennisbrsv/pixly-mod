package dev.pixly.ui.hud;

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
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Atomic JSON persistence for HUD overlay positions, anchors, scales, and styles.
 */
public final class HudConfig {
    private static final Logger LOGGER = Logger.getLogger("PixlyHudConfig");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<String, HudPlacement> placements = new LinkedHashMap<>();

    public HudConfig(Path file) {
        this.file = file;
    }

    public void registerDefault(String id, HudPlacement placement) {
        placements.putIfAbsent(id, placement.copy());
    }

    public HudPlacement get(String id) {
        return placements.get(id);
    }

    public void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement elem = JsonParser.parseString(raw);
            if (!elem.isJsonObject()) {
                return;
            }
            JsonObject root = elem.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                if (!entry.getValue().isJsonObject()) {
                    continue;
                }
                JsonObject obj = entry.getValue().getAsJsonObject();
                HudPlacement p = placements.get(entry.getKey());
                if (p == null) {
                    p = new HudPlacement(HudAnchor.TOP_LEFT, 10, 10, 1f, 1f, HudStyle.GLASS, true);
                    placements.put(entry.getKey(), p);
                }
                if (obj.has("anchor")) {
                    try {
                        p.anchor = HudAnchor.valueOf(obj.get("anchor").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                if (obj.has("offsetX")) {
                    p.offsetX = obj.get("offsetX").getAsFloat();
                }
                if (obj.has("offsetY")) {
                    p.offsetY = obj.get("offsetY").getAsFloat();
                }
                if (obj.has("scale")) {
                    p.scale = Math.max(0.5f, Math.min(2.0f, obj.get("scale").getAsFloat()));
                }
                if (obj.has("opacity")) {
                    p.opacity = Math.max(0.15f, Math.min(1.0f, obj.get("opacity").getAsFloat()));
                }
                if (obj.has("style")) {
                    try {
                        p.style = HudStyle.valueOf(obj.get("style").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                if (obj.has("enabled")) {
                    p.enabled = obj.get("enabled").getAsBoolean();
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to load HUD layout from " + file, e);
        }
    }

    public void save() {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            for (Map.Entry<String, HudPlacement> entry : placements.entrySet()) {
                HudPlacement p = entry.getValue();
                JsonObject obj = new JsonObject();
                obj.addProperty("anchor", p.anchor.name());
                obj.addProperty("offsetX", p.offsetX);
                obj.addProperty("offsetY", p.offsetY);
                obj.addProperty("scale", p.scale);
                obj.addProperty("opacity", p.opacity);
                obj.addProperty("style", p.style.name());
                obj.addProperty("enabled", p.enabled);
                root.add(entry.getKey(), obj);
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to save HUD layout to " + file, e);
        }
    }
}
