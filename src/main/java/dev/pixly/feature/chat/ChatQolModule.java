package dev.pixly.feature.chat;

import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.TextUtils;
import dev.pixly.ui.render.ToastManager;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Universal all-island chat filters, rare drop alerts, invite/full-inventory sounds,
 * and optional compact timestamps.
 */
public final class ChatQolModule implements PixlyModule {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern RARE_DROP = Pattern.compile(
            "(?i)(?:PRAY RNGESUS|INSANE|CRAZY RARE|VERY RARE|RARE|PET) DROP!"
    );
    private static final Pattern ABILITY_COOLDOWN = Pattern.compile("(?i)^This ability is on cooldown for ");
    private static final Pattern IMPLOSION = Pattern.compile("(?i)^Your Implosion hit \\d+ enem");
    private static final Pattern BLOCKS_IN_WAY = Pattern.compile("(?i)^There are blocks in the way!");
    private static final Pattern CANNOT_USE = Pattern.compile("(?i)^You cannot use this (?:item|ability) here!");
    private static final Pattern FIRE_SALE = Pattern.compile("(?i)(?:FIRE SALE|Taylor's Seasonal|Elizabeth's Fire Sale)");
    private static final Pattern LOBBY_JOIN = Pattern.compile("(?i)(?:joined the lobby!|spooked into the lobby!|slid into the lobby!)");
    private static final Pattern WATCHDOG = Pattern.compile("(?i)^\\[WATCHDOG ANNOUNCEMENT]");
    private static final Pattern INV_FULL = Pattern.compile("(?i)(?:Your inventory is full!|You don't have enough space in your inventory)");
    private static final Pattern PARTY_INVITE = Pattern.compile("(?i)has invited you to join their party!");
    private static final Pattern COOP_INVITE = Pattern.compile("(?i)invited you to join their co-op!");

    private BoolSetting enabled;
    private BoolSetting hideCooldownSpam;
    private BoolSetting hideImplosionSpam;
    private BoolSetting hideBlocksInWay;
    private BoolSetting hideFireSales;
    private BoolSetting hideLobbyJoins;
    private BoolSetting hideWatchdog;
    private BoolSetting rareDropAlert;
    private BoolSetting soundAlerts;
    private BoolSetting timestamps;

    @Override
    public String id() {
        return "chat_qol";
    }

    @Override
    public String name() {
        return "Chat QoL";
    }

    @Override
    public String description() {
        return "Filter spammy messages, alert on rare drops, and add timestamps.";
    }

    @Override
    public String category() {
        return "Chat";
    }

    @Override
    public boolean isEnabled() {
        return enabled == null || enabled.get();
    }

    @Override
    public void registerSettings(ConfigManager config) {
        enabled = config.register(new BoolSetting(
                "chat.enabled", ConfigCategory.FEATURES, "Chat",
                "Chat filters & alerts", "Master toggle for chat cleanup and sound alerts.",
                true, "chat", "filter", "spam"
        ));
        hideCooldownSpam = config.register(new BoolSetting(
                "chat.hide_cooldown", ConfigCategory.FEATURES, "Chat",
                "Hide ability cooldown", "Suppress 'This ability is on cooldown' spam.",
                true, "cooldown", "ability", "spam"
        ));
        hideImplosionSpam = config.register(new BoolSetting(
                "chat.hide_implosion", ConfigCategory.FEATURES, "Chat",
                "Hide implosion hits", "Suppress 'Your Implosion hit X enemies' messages.",
                true, "implosion", "wither", "hyperion", "spam"
        ));
        hideBlocksInWay = config.register(new BoolSetting(
                "chat.hide_blocks_in_way", ConfigCategory.FEATURES, "Chat",
                "Hide teleport warnings", "Suppress 'There are blocks in the way' and cannot-use messages.",
                true, "blocks", "aotv", "aote", "spam"
        ));
        hideFireSales = config.register(new BoolSetting(
                "chat.hide_fire_sales", ConfigCategory.FEATURES, "Chat",
                "Hide fire sale ads", "Hide fire sale and promotional announcements.",
                false, "fire", "sale", "ads"
        ));
        hideLobbyJoins = config.register(new BoolSetting(
                "chat.hide_lobby_joins", ConfigCategory.FEATURES, "Chat",
                "Hide lobby joins", "Suppress player lobby join announcements.",
                true, "lobby", "join", "spam"
        ));
        hideWatchdog = config.register(new BoolSetting(
                "chat.hide_watchdog", ConfigCategory.FEATURES, "Chat",
                "Hide Watchdog banners", "Hide periodic Watchdog announcement lines.",
                false, "watchdog", "spam"
        ));
        rareDropAlert = config.register(new BoolSetting(
                "chat.rare_drop_alert", ConfigCategory.FEATURES, "Chat",
                "Rare drop alerts", "Show a toast and play a chime when a rare drop appears.",
                true, "rng", "drop", "alert", "sound"
        ));
        soundAlerts = config.register(new BoolSetting(
                "chat.sound_alerts", ConfigCategory.FEATURES, "Chat",
                "Invite & full-inv sounds", "Play a soft ping on party/co-op invites or full inventory.",
                true, "party", "coop", "inventory", "sound"
        ));
        timestamps = config.register(new BoolSetting(
                "chat.timestamps", ConfigCategory.FEATURES, "Chat",
                "Chat timestamps", "Prefix game chat lines with [HH:mm].",
                false, "time", "clock", "chat"
        ));
    }

    @Override
    public void onInit(dev.pixly.core.event.EventBus eventBus) {
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay || !isEnabled() || message == null) {
                return true;
            }
            String clean = TextUtils.cleanSkyBlockText(message.getString());
            if (shouldFilter(clean)) {
                return false;
            }
            checkAlerts(clean);
            return true;
        });

        ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> {
            if (overlay || !isEnabled() || !timestamps.get() || message == null) {
                return message;
            }
            String clean = TextUtils.cleanSkyBlockText(message.getString());
            if (clean.isEmpty()) {
                return message;
            }
            String prefix = "§8[" + LocalTime.now().format(TIME_FMT) + "] §r";
            return Component.literal(prefix).append(message);
        });
    }

    private boolean shouldFilter(String clean) {
        if (clean.isEmpty()) {
            return false;
        }
        if (hideCooldownSpam.get() && ABILITY_COOLDOWN.matcher(clean).find()) {
            return true;
        }
        if (hideImplosionSpam.get() && IMPLOSION.matcher(clean).find()) {
            return true;
        }
        if (hideBlocksInWay.get() && (BLOCKS_IN_WAY.matcher(clean).find() || CANNOT_USE.matcher(clean).find())) {
            return true;
        }
        if (hideFireSales.get() && FIRE_SALE.matcher(clean).find()) {
            return true;
        }
        if (hideLobbyJoins.get() && LOBBY_JOIN.matcher(clean).find()) {
            return true;
        }
        if (hideWatchdog.get() && WATCHDOG.matcher(clean).find()) {
            return true;
        }
        return false;
    }

    private void checkAlerts(String clean) {
        Minecraft mc = Minecraft.getInstance();
        if (rareDropAlert.get() && RARE_DROP.matcher(clean).find()) {
            ToastManager.push(TextUtils.truncate(clean, 56), ToastManager.Kind.SUCCESS, 4.0);
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.35f);
            }
            return;
        }
        if (!soundAlerts.get() || mc.player == null) {
            return;
        }
        if (INV_FULL.matcher(clean).find()) {
            ToastManager.push("Inventory is full", ToastManager.Kind.WARNING, 2.5);
            mc.player.playSound(SoundEvents.VILLAGER_NO, 0.6f, 1.0f);
        } else if (PARTY_INVITE.matcher(clean).find() || COOP_INVITE.matcher(clean).find()) {
            mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
        }
    }

    public static boolean matchesKnownRarity(String rarity) {
        return rarity != null && !rarity.isBlank() && rarity.toUpperCase(Locale.ROOT).contains("RARE");
    }
}
