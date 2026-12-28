package dev.pixly.feature.shortcuts;

import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Clean client-side shorthand aliases for common Hypixel SkyBlock commands across all islands.
 */
public final class ShortcutsModule implements PixlyModule {
    private static final Map<String, String> ALIASES = new LinkedHashMap<>();

    static {
        ALIASES.put("ec", "enderchest");
        ALIASES.put("bp", "backpack");
        ALIASES.put("wd", "wardrobe");
        ALIASES.put("st", "storage");
        ALIASES.put("craft", "craftingtable");
        ALIASES.put("sacks", "sacks");
        ALIASES.put("dh", "warp dungeon_hub");
        ALIASES.put("hub", "warp hub");
        ALIASES.put("is", "warp home");
        ALIASES.put("garden", "warp garden");
        ALIASES.put("forge", "warp forge");
        ALIASES.put("ch", "warp hollows");
        ALIASES.put("cn", "warp nucleus");
        ALIASES.put("pt", "p transfer");
        ALIASES.put("pd", "p disband");
    }

    private BoolSetting enabled;

    @Override
    public String id() {
        return "shortcuts";
    }

    @Override
    public String name() {
        return "Command Shortcuts";
    }

    @Override
    public String description() {
        return "Short aliases like /ec, /wd, /dh, /cn, /forge, /garden, /pd.";
    }

    @Override
    public String category() {
        return "Shortcuts";
    }

    @Override
    public boolean isEnabled() {
        return enabled == null || enabled.get();
    }

    @Override
    public void registerSettings(ConfigManager config) {
        enabled = config.register(new BoolSetting(
                "shortcuts.enabled", ConfigCategory.FEATURES, "Shortcuts",
                "Command aliases", "Enable /ec, /wd, /bp, /dh, /cn, /forge, /garden, /pt, /pd shortcuts.",
                true, "command", "alias", "warp", "shortcut"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            for (Map.Entry<String, String> e : ALIASES.entrySet()) {
                String alias = e.getKey();
                String target = e.getValue();
                if (alias.equals(target)) {
                    continue;
                }
                dispatcher.register(ClientCommands.literal(alias).executes(ctx -> {
                    if (!isEnabled()) {
                        return 0;
                    }
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null && mc.getConnection() != null) {
                        mc.getConnection().sendCommand(target);
                    }
                    return 1;
                }));
            }
        });
    }
}
