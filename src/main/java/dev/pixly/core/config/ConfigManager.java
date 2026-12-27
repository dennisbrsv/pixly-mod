package dev.pixly.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pixly.core.event.EventBus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Schema-driven JSON configuration manager with atomic writes and live change events.
 */
public final class ConfigManager {
    private static final Logger LOGGER = Logger.getLogger("PixlyConfig");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path configFile;
    private final EventBus eventBus;
    private final Map<String, Setting<?>> settings = new LinkedHashMap<>();
    private boolean dirty;
    private boolean suppressEvents;

    public ConfigManager(Path configFile, EventBus eventBus) {
        this.configFile = configFile;
        this.eventBus = eventBus;
    }

    public <S extends Setting<?>> S register(S setting) {
        if (settings.containsKey(setting.key())) {
            throw new IllegalArgumentException("Duplicate setting key: " + setting.key());
        }
        settings.put(setting.key(), setting);
        return setting;
    }

    public List<Setting<?>> allSettings() {
        return Collections.unmodifiableList(new ArrayList<>(settings.values()));
    }

    public List<Setting<?>> byCategory(ConfigCategory category) {
        List<Setting<?>> result = new ArrayList<>();
        for (Setting<?> s : settings.values()) {
            if (s.category() == category) {
                result.add(s);
            }
        }
        return result;
    }

    public List<Setting<?>> search(String query) {
        List<Setting<?>> result = new ArrayList<>();
        for (Setting<?> s : settings.values()) {
            if (!(s instanceof ActionSetting) && s.matchesSearch(query)) {
                result.add(s);
            }
        }
        return result;
    }

    public Setting<?> find(String key) {
        return settings.get(key);
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markDirty() {
        this.dirty = true;
        if (!suppressEvents && eventBus != null) {
            eventBus.post(new ConfigChangedEvent(this));
        }
    }

    public void load() {
        if (!Files.exists(configFile)) {
            save();
            return;
        }
        suppressEvents = true;
        try {
            String raw = Files.readString(configFile, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) {
                return;
            }
            JsonObject root = parsed.getAsJsonObject();
            for (Setting<?> setting : settings.values()) {
                if (setting instanceof ActionSetting) {
                    continue;
                }
                if (!root.has(setting.key())) {
                    continue;
                }
                readSetting(setting, root.get(setting.key()));
            }
            dirty = false;
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to load Pixly config from " + configFile, e);
        } finally {
            suppressEvents = false;
        }
    }

    public void save() {
        try {
            Files.createDirectories(configFile.getParent());
            JsonObject root = new JsonObject();
            for (Setting<?> setting : settings.values()) {
                if (setting instanceof ActionSetting) {
                    continue;
                }
                writeSetting(root, setting);
            }
            Path temp = configFile.resolveSibling(configFile.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temp, configFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to save Pixly config to " + configFile, e);
        }
    }

    public void resetCategory(ConfigCategory category) {
        suppressEvents = true;
        try {
            for (Setting<?> setting : settings.values()) {
                if (setting.category() == category && !(setting instanceof ActionSetting)) {
                    setting.reset();
                }
            }
        } finally {
            suppressEvents = false;
        }
        markDirty();
    }

    public void resetAll() {
        suppressEvents = true;
        try {
            for (Setting<?> setting : settings.values()) {
                if (!(setting instanceof ActionSetting)) {
                    setting.reset();
                }
            }
        } finally {
            suppressEvents = false;
        }
        markDirty();
    }

    public int modifiedCount() {
        int count = 0;
        for (Setting<?> setting : settings.values()) {
            if (!(setting instanceof ActionSetting) && !setting.isDefault()) {
                count++;
            }
        }
        return count;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void readSetting(Setting<?> setting, JsonElement elem) {
        if (elem == null || elem.isJsonNull()) {
            return;
        }
        try {
            if (setting instanceof BoolSetting b) {
                b.set(elem.getAsBoolean());
            } else if (setting instanceof NumberSetting n) {
                n.set(elem.getAsDouble());
            } else if (setting instanceof ColorSetting c) {
                c.set(elem.getAsInt());
            } else if (setting instanceof StringSetting s) {
                s.set(elem.getAsString());
            } else if (setting instanceof EnumSetting e) {
                String name = elem.getAsString();
                for (Object constant : e.values()) {
                    if (((Enum<?>) constant).name().equalsIgnoreCase(name)) {
                        e.set(constant);
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void writeSetting(JsonObject root, Setting<?> setting) {
        if (setting instanceof BoolSetting b) {
            root.addProperty(b.key(), b.get());
        } else if (setting instanceof NumberSetting n) {
            root.addProperty(n.key(), n.get());
        } else if (setting instanceof ColorSetting c) {
            root.addProperty(c.key(), c.get());
        } else if (setting instanceof StringSetting s) {
            root.addProperty(s.key(), s.get());
        } else if (setting instanceof EnumSetting<?> e) {
            root.addProperty(e.key(), e.get().name());
        }
    }
}
