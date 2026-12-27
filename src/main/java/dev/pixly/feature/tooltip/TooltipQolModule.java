package dev.pixly.feature.tooltip;

import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.parser.ItemParser;
import dev.pixly.parser.ParsedItem;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Adds clean SkyBlock metadata lines (ID, stars, reforge, recomb, creation date, UUID)
 * to item tooltips — while holding Shift by default.
 */
public final class TooltipQolModule implements PixlyModule {
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    private BoolSetting enabled;
    private BoolSetting requireShift;
    private BoolSetting showTimestamp;
    private BoolSetting showUuid;

    @Override
    public String id() {
        return "tooltip_qol";
    }

    @Override
    public String name() {
        return "Tooltip Info";
    }

    @Override
    public String description() {
        return "Show SkyBlock item ID, stars, date, and UUID on tooltips.";
    }

    @Override
    public String category() {
        return "Tooltips";
    }

    @Override
    public boolean isEnabled() {
        return enabled == null || enabled.get();
    }

    @Override
    public void registerSettings(ConfigManager config) {
        enabled = config.register(new BoolSetting(
                "tooltip.enabled", ConfigCategory.FEATURES, "Tooltips",
                "Show SkyBlock ID", "Append SkyBlock item ID and metadata to item tooltips.",
                true, "tooltip", "id", "nbt"
        ));
        requireShift = config.register(new BoolSetting(
                "tooltip.require_shift", ConfigCategory.FEATURES, "Tooltips",
                "Only while holding Shift", "Keep tooltips clean unless Shift is held.",
                true, "tooltip", "shift"
        ));
        showTimestamp = config.register(new BoolSetting(
                "tooltip.show_date", ConfigCategory.FEATURES, "Tooltips",
                "Show item date", "Display item creation date formatted as YYYY-MM-DD.",
                true, "tooltip", "date", "timestamp"
        ));
        showUuid = config.register(new BoolSetting(
                "tooltip.show_uuid", ConfigCategory.FEATURES, "Tooltips",
                "Show item UUID", "Include truncated item UUID when inspecting with Shift.",
                false, "tooltip", "uuid"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        ItemTooltipCallback.EVENT.register((stack, ctx, flag, lines) -> {
            if (!isEnabled()) {
                return;
            }
            if (requireShift.get() && !Minecraft.getInstance().hasShiftDown()) {
                return;
            }
            ParsedItem item = ItemParser.parse(stack);
            if (!item.isSkyBlockItem()) {
                return;
            }
            lines.add(Component.literal("§8ID: §7" + item.skyBlockId()
                    + (item.stars() > 0 ? " §6(" + item.stars() + "*)" : "")
                    + (item.recombobulated() ? " §e[R]" : "")));
            if (showTimestamp.get() && item.timestamp() > 0L) {
                long epochSec = item.timestamp() > 10_000_000_000L ? item.timestamp() / 1000L : item.timestamp();
                String date = DATE_FMT.format(Instant.ofEpochSecond(epochSec));
                lines.add(Component.literal("§8Created: §7" + date));
            }
            if (showUuid.get() && !item.uuid().isBlank()) {
                String shortId = item.uuid().length() > 13 ? item.uuid().substring(0, 13) + "..." : item.uuid();
                lines.add(Component.literal("§8UUID: §7" + shortId));
            }
        });
    }
}
