package dev.pixly.feature.waypoints;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.parser.ParserEvents;
import dev.pixly.ui.render.PixlyRenderer;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal waypoints across all islands:
 * - /wp add &lt;name&gt;, /wp remove &lt;name&gt;, /wp list, /wp clear
 * - Optional auto-detection of coordinates shared in chat (e.g. "x: 120, y: 64, z: -45")
 * - Clean flat screen-space projected markers with distance labels
 */
public final class WaypointsModule implements PixlyModule {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern CHAT_COORDS = Pattern.compile(
            "(?i)x:\\s*(-?\\d+(?:\\.\\d+)?),?\\s+y:\\s*(-?\\d+(?:\\.\\d+)?),?\\s+z:\\s*(-?\\d+(?:\\.\\d+)?)"
    );
    private static final Pattern SENDER_PREFIX = Pattern.compile("^(?:(?:Party|Guild|Co-op|From)\\s*>\\s*)?(?:\\[[^]]+]\\s*)*([A-Za-z0-9_]{2,16}):");

    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("pixly").resolve("waypoints.json");
    private final List<Waypoint> waypoints = new ArrayList<>();

    private BoolSetting enabled;
    private BoolSetting autoParseChatCoords;

    public record Waypoint(String name, double x, double y, double z, boolean temporary) {
    }

    @Override
    public String id() {
        return "waypoints";
    }

    @Override
    public String name() {
        return "Waypoints";
    }

    @Override
    public String description() {
        return "Custom /wp markers and automatic chat coordinate pins.";
    }

    @Override
    public String category() {
        return "World";
    }

    @Override
    public boolean isEnabled() {
        return enabled == null || enabled.get();
    }

    @Override
    public void registerSettings(ConfigManager config) {
        enabled = config.register(new BoolSetting(
                "waypoints.enabled", ConfigCategory.FEATURES, "Waypoints",
                "Show waypoints", "Render saved and chat-shared coordinate markers on screen.",
                true, "waypoint", "coords", "marker", "wp"
        ));
        autoParseChatCoords = config.register(new BoolSetting(
                "waypoints.chat_coords", ConfigCategory.FEATURES, "Waypoints",
                "Pin chat coordinates", "Automatically create temporary markers from 'x: .. y: .. z: ..' chat messages.",
                true, "chat", "coords", "party", "waypoint"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        load();

        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> {
            if (!isEnabled() || !autoParseChatCoords.get()) {
                return;
            }
            Matcher m = CHAT_COORDS.matcher(e.clean());
            if (!m.find()) {
                return;
            }
            double x = Double.parseDouble(m.group(1));
            double y = Double.parseDouble(m.group(2));
            double z = Double.parseDouble(m.group(3));
            Matcher sm = SENDER_PREFIX.matcher(e.clean());
            String label = sm.find() ? sm.group(1) : "Chat";
            addTemporary(label, x, y, z);
            ToastManager.push("Pinned " + label + " (" + Math.round(x) + ", " + Math.round(y) + ", " + Math.round(z) + ")",
                    ToastManager.Kind.INFO, 2.5);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("wp")
                    .then(ClientCommands.literal("add")
                            .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                    .executes(ctx -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player == null) {
                                            return 0;
                                        }
                                        String name = StringArgumentType.getString(ctx, "name");
                                        addPermanent(name, mc.player.getX(), mc.player.getY() + 1.5, mc.player.getZ());
                                        reply("Saved waypoint: " + name);
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("remove")
                            .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                    .executes(ctx -> {
                                        String name = StringArgumentType.getString(ctx, "name");
                                        boolean removed = remove(name);
                                        reply(removed ? "Removed waypoint: " + name : "Waypoint not found: " + name);
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("clear").executes(ctx -> {
                        clear();
                        reply("Cleared all waypoints.");
                        return 1;
                    }))
                    .then(ClientCommands.literal("list").executes(ctx -> {
                        List<Waypoint> list = snapshot();
                        if (list.isEmpty()) {
                            reply("No waypoints saved.");
                        } else {
                            for (Waypoint wp : list) {
                                reply(wp.name() + " (" + Math.round(wp.x()) + ", " + Math.round(wp.y()) + ", " + Math.round(wp.z()) + ")");
                            }
                        }
                        return 1;
                    })));
        });

        Identifier layerId = Identifier.fromNamespaceAndPath("pixly", "waypoints");
        //? if mc26_4 {
        HudElementRegistry.addLast(layerId, this::renderMarkers);
        //?} else {
        /*HudElementRegistry.addLast(layerId, (graphics, deltaTracker) -> renderMarkers(graphics));
        *///?}
    }

    @Override
    public void onWorldReset() {
        synchronized (waypoints) {
            waypoints.removeIf(Waypoint::temporary);
        }
    }

    private void renderMarkers(GuiGraphicsExtractor g) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.gui.screen() != null) {
            return;
        }
        List<Waypoint> list = snapshot();
        if (list.isEmpty()) {
            return;
        }
        Camera cam = mc.gameRenderer.mainCamera();
        Vec3 camPos = cam.position();
        Vector3fc fwd = cam.forwardVector();
        Vector3fc left = cam.leftVector();
        Vector3fc up = cam.upVector();

        int sw = g.guiWidth();
        int sh = g.guiHeight();
        double fovRad = Math.toRadians(mc.options.fov().get());
        double tanHalfFov = Math.tan(fovRad * 0.5);
        double aspect = (double) sw / Math.max(1, sh);

        for (Waypoint wp : list) {
            double dx = wp.x() - camPos.x;
            double dy = wp.y() - camPos.y;
            double dz = wp.z() - camPos.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            double zCam = dx * fwd.x() + dy * fwd.y() + dz * fwd.z();
            if (zCam <= 0.2) {
                continue;
            }
            // Note: Camera.leftVector points left, so negate for right (+X screen)
            double xCam = -(dx * left.x() + dy * left.y() + dz * left.z());
            double yCam = dx * up.x() + dy * up.y() + dz * up.z();

            double ndcX = (xCam / zCam) / (tanHalfFov * aspect);
            double ndcY = (yCam / zCam) / tanHalfFov;
            if (Math.abs(ndcX) > 1.05 || Math.abs(ndcY) > 1.05) {
                continue;
            }

            int sx = (int) Math.round((ndcX * 0.5 + 0.5) * sw);
            int sy = (int) Math.round((0.5 - ndcY * 0.5) * sh);

            String label = wp.name() + " " + String.format(Locale.US, "%.0fm", dist);
            int tw = mc.font.width(label) + 10;
            int th = 14;
            int bx = Math.max(2, Math.min(sw - tw - 2, sx - tw / 2));
            int by = Math.max(2, Math.min(sh - th - 2, sy - th / 2));
            PixlyRenderer.drawPanel(g, bx, by, tw, th, 3,
                    wp.temporary() ? 0xD0181D26 : 0xD0111419,
                    wp.temporary() ? ThemeManager.accent() : ThemeManager.borderBright());
            g.text(mc.font, label, bx + 5, by + 3, ThemeManager.textPrimary(), false);
        }
    }

    private static WaypointsModule instance;

    public WaypointsModule() {
        instance = this;
    }

    public static void pinExternal(String name, double x, double y, double z, boolean temporary) {
        if (instance == null) {
            return;
        }
        if (temporary) {
            instance.addTemporary(name, x, y, z);
        } else {
            instance.addPermanent(name, x, y, z);
        }
    }

    public static void clearTemporary(String namePrefix) {
        if (instance == null) {
            return;
        }
        String lower = namePrefix.toLowerCase(Locale.ROOT);
        synchronized (instance.waypoints) {
            instance.waypoints.removeIf(w -> w.temporary() && w.name().toLowerCase(Locale.ROOT).startsWith(lower));
        }
    }

    private synchronized void addPermanent(String name, double x, double y, double z) {
        waypoints.removeIf(w -> w.name().equalsIgnoreCase(name));
        waypoints.add(new Waypoint(name, x, y, z, false));
        save();
    }

    private synchronized void addTemporary(String name, double x, double y, double z) {
        waypoints.removeIf(w -> w.temporary() && w.name().equalsIgnoreCase(name));
        waypoints.add(new Waypoint(name, x, y, z, true));
    }

    private synchronized boolean remove(String name) {
        boolean ok = waypoints.removeIf(w -> w.name().equalsIgnoreCase(name));
        if (ok) {
            save();
        }
        return ok;
    }

    private synchronized void clear() {
        waypoints.clear();
        save();
    }

    private synchronized List<Waypoint> snapshot() {
        return List.copyOf(waypoints);
    }

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            JsonElement el = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!el.isJsonArray()) {
                return;
            }
            for (JsonElement e : el.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                waypoints.add(new Waypoint(
                        o.get("name").getAsString(),
                        o.get("x").getAsDouble(),
                        o.get("y").getAsDouble(),
                        o.get("z").getAsDouble(),
                        false
                ));
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            JsonArray arr = new JsonArray();
            for (Waypoint wp : waypoints) {
                if (wp.temporary()) {
                    continue;
                }
                JsonObject o = new JsonObject();
                o.addProperty("name", wp.name());
                o.addProperty("x", wp.x());
                o.addProperty("y", wp.y());
                o.addProperty("z", wp.z());
                arr.add(o);
            }
            Files.writeString(file, GSON.toJson(arr), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static void reply(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("§7" + text));
        }
    }
}
