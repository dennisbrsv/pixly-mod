package dev.pixly.feature.rift;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.parser.ActionBarSnapshot;
import dev.pixly.parser.ParserEvents;
import dev.pixly.ui.render.ToastManager;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;

/**
 * Flagship Rift features modeled after SkyHanni and Skyblocker:
 * - Low Rift Time warnings (2m and 1m left)
 * - Mirrorverse / Effigy / Enigma Soul alerts
 */
public final class RiftModule implements PixlyModule {
    private BoolSetting lowTimeAlert;
    private volatile boolean warned2m = false;
    private volatile boolean warned1m = false;

    @Override
    public String id() {
        return "rift";
    }

    @Override
    public String name() {
        return "The Rift";
    }

    @Override
    public String description() {
        return "Low Rift Time warnings and Enigma Soul alerts.";
    }

    @Override
    public String category() {
        return "Rift";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        lowTimeAlert = config.register(new BoolSetting(
                "rift.low_time_alert", ConfigCategory.FEATURES, "Rift",
                "Low Rift Time alert", "Warn with sound when Rift Time drops below 2m or 1m.",
                true, "rift", "time", "effigy", "alert"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.ActionBarEvent.class, e -> checkTime(e.snapshot()));
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> {
            if (e.clean().contains("SOUL! You found an Enigma Soul!")) {
                ToastManager.push("Enigma Soul found", ToastManager.Kind.SUCCESS, 3.0);
            }
        });
    }

    @Override
    public void onWorldReset() {
        warned2m = false;
        warned1m = false;
    }

    private void checkTime(ActionBarSnapshot ab) {
        if (!lowTimeAlert.get() || !PixlyClient.parsers().scoreboard().inRift()) {
            return;
        }
        String rt = ab.riftTime().trim();
        if (rt.isEmpty()) {
            return;
        }
        int totalSec = parseRiftSeconds(rt);
        if (totalSec <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (totalSec > 130) {
            warned2m = false;
            warned1m = false;
        } else if (totalSec <= 60 && !warned1m) {
            warned1m = true;
            ToastManager.push("Rift time low: " + rt, ToastManager.Kind.WARNING, 3.0);
            if (mc.player != null) mc.player.playSound(SoundEvents.VILLAGER_NO, 0.6f, 1.2f);
        } else if (totalSec <= 120 && !warned2m) {
            warned2m = true;
            ToastManager.push("Rift time: " + rt, ToastManager.Kind.INFO, 2.5);
        }
    }

    private static int parseRiftSeconds(String raw) {
        int sec = 0;
        try {
            String[] parts = raw.split("\\s+");
            for (String p : parts) {
                if (p.endsWith("m")) sec += Integer.parseInt(p.replace("m", "")) * 60;
                else if (p.endsWith("s")) sec += Integer.parseInt(p.replace("s", ""));
            }
        } catch (NumberFormatException ignored) {
        }
        return sec;
    }
}
