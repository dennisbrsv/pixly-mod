package dev.pixly.command;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.pixly.PixlyClient;
import dev.pixly.parser.ItemParser;
import dev.pixly.parser.ParserHub;
import dev.pixly.ui.config.PixlyConfigScreen;
import dev.pixly.ui.hud.HudEditorScreen;
import dev.pixly.ui.render.ToastManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client-side commands for opening GUIs, toggling debug/demo modes, and dumping parsed SkyBlock data.
 */
public final class PixlyCommands {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private PixlyCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("pixly")
                    .executes(ctx -> {
                        openConfig();
                        return 1;
                    })
                    .then(ClientCommands.literal("config").executes(ctx -> {
                        openConfig();
                        return 1;
                    }))
                    .then(ClientCommands.literal("hud").executes(ctx -> {
                        openHudEditor();
                        return 1;
                    }))
                    .then(ClientCommands.literal("debug").executes(ctx -> {
                        boolean next = !PixlyClient.settings().debugOverlayEnabled.get();
                        PixlyClient.settings().debugOverlayEnabled.set(next);
                        PixlyClient.config().save();
                        send("Debug parser overlay: " + (next ? "ON" : "OFF"));
                        return 1;
                    }))
                    .then(ClientCommands.literal("demo").executes(ctx -> {
                        boolean next = !PixlyClient.parsers().isMockPreviewActive();
                        PixlyClient.parsers().setMockPreviewActive(next);
                        send("Sample SkyBlock preview data: " + (next ? "ON" : "OFF"));
                        return 1;
                    }))
                    .then(ClientCommands.literal("dump")
                            .executes(ctx -> {
                                dump("all");
                                return 1;
                            })
                            .then(ClientCommands.argument("scope", StringArgumentType.word())
                                    .executes(ctx -> {
                                        dump(StringArgumentType.getString(ctx, "scope"));
                                        return 1;
                                    }))));

            dispatcher.register(ClientCommands.literal("px").executes(ctx -> {
                openConfig();
                return 1;
            }));
        });
    }

    private static void openConfig() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.setScreen(new PixlyConfigScreen(null)));
    }

    private static void openHudEditor() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.setScreen(new HudEditorScreen(null)));
    }

    public static void dump(String scope) {
        Minecraft mc = Minecraft.getInstance();
        ParserHub p = PixlyClient.parsers();
        Map<String, Object> out = new LinkedHashMap<>();
        String key = scope.toLowerCase();

        switch (key) {
            case "scoreboard" -> out.put("scoreboard", p.scoreboard());
            case "tab", "tablist" -> out.put("tabList", p.tabList());
            case "entities", "entity" -> out.put("entities", p.entities());
            case "blocks", "block" -> {
                out.put("targetBlock", p.targetBlock());
                out.put("nearbyBlockEntities", p.nearbyBlockEntities());
                out.put("recentUpdates", p.blocks().recentUpdates());
            }
            case "item", "hand" -> out.put("mainHand",
                    mc.player != null ? ItemParser.parse(mc.player.getMainHandItem()) : "none");
            case "container" -> out.put("container", p.containers().parseOpen(mc));
            case "context" -> out.put("context", p.context());
            default -> {
                out.put("context", p.context());
                out.put("scoreboard", p.scoreboard());
                out.put("tabWidgets", p.tabList().widgets());
                out.put("entitiesCount", p.entities().size());
                out.put("entitiesSample", p.entities().stream().limit(15).toList());
                out.put("targetBlock", p.targetBlock());
                out.put("recentChat", p.chat().recent(10));
            }
        }

        String json = GSON.toJson(out);
        if (PixlyClient.settings().copyDumpToClipboard.get()) {
            mc.keyboardHandler.setClipboard(json);
            ToastManager.push("Copied " + key + " dump (" + json.length() + " chars)", ToastManager.Kind.SUCCESS);
            send("Copied " + key + " snapshot to clipboard (" + json.length() + " chars).");
        } else {
            send(json.length() > 600 ? json.substring(0, 600) + "..." : json);
        }
        PixlyClient.LOGGER.info("[Pixly Dump: {}]\n{}", key, json);
    }

    private static void send(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("§b[Pixly] §f" + text));
        }
    }
}
