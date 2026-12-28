package dev.pixly.feature.crimson;

import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.feature.waypoints.WaypointsModule;
import dev.pixly.parser.ParserEvents;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;

/**
 * Flagship Crimson Isle & Kuudra features modeled after Odin and SkyHanni:
 * - Kuudra phase & run timer (Supplies -> Build -> Fuel -> Stun -> DPS)
 * - Fresh Tools alert
 * - Vanquisher spawn alert + automatic coordinate pin
 */
public final class CrimsonModule implements PixlyModule {
    private BoolSetting kuudraTimers;
    private BoolSetting vanquisherAlert;

    private volatile String kuudraPhase = "";
    private volatile long kuudraStartMs = 0L;
    private volatile long phaseStartMs = 0L;

    @Override
    public String id() {
        return "crimson";
    }

    @Override
    public String name() {
        return "Crimson & Kuudra";
    }

    @Override
    public String description() {
        return "Kuudra phase timers, Fresh Tools callouts, and Vanquisher alerts.";
    }

    @Override
    public String category() {
        return "Crimson";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        kuudraTimers = config.register(new BoolSetting(
                "crimson.kuudra", ConfigCategory.FEATURES, "Crimson",
                "Kuudra phase timers", "Track Supplies, Build, Fuel, Stun, and DPS phase timers + Fresh Tools.",
                true, "crimson", "kuudra", "timer", "fresh"
        ));
        vanquisherAlert = config.register(new BoolSetting(
                "crimson.vanquisher", ConfigCategory.FEATURES, "Crimson",
                "Vanquisher alert", "Chime, toast, and pin coordinates when a Vanquisher spawns.",
                true, "crimson", "vanquisher", "alert"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> onChat(e.clean()));
    }

    @Override
    public void onWorldReset() {
        kuudraPhase = "";
        kuudraStartMs = 0L;
        phaseStartMs = 0L;
    }

    public HudElement createKuudraOverlay() {
        return new HudElement(
                "kuudra_hud", "Kuudra Timer",
                "Current Kuudra phase and elapsed run time.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 116, 1.0f, 1.0f, HudStyle.COMPACT, false)
        ) {
            private String line() {
                long now = System.currentTimeMillis();
                long totalSec = kuudraStartMs > 0 ? (now - kuudraStartMs) / 1000 : 0;
                long phaseSec = phaseStartMs > 0 ? (now - phaseStartMs) / 1000 : 0;
                return "Kuudra: " + kuudraPhase + " (" + phaseSec + "s)  •  Total " + NumberFormatter.formatDurationShort(totalSec);
            }

            @Override
            public boolean isVisibleInGame() {
                return super.isVisibleInGame() && !kuudraPhase.isEmpty();
            }

            @Override
            public int width(Font font, boolean demo) {
                return Math.max(120, font.width(line()) + 16);
            }

            @Override
            public int height(Font font, boolean demo) {
                return 18;
            }

            @Override
            public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
                String t = line();
                drawCardFrame(g, x, y, width(font, demo), 18);
                g.text(font, t, x + 8, y + 5, ThemeManager.textPrimary(), false);
            }
        };
    }

    private void onChat(String clean) {
        Minecraft mc = Minecraft.getInstance();

        if (vanquisherAlert.get() && clean.contains("A Vanquisher is spawning nearby!")) {
            if (mc.player != null) {
                WaypointsModule.pinExternal("Vanquisher", mc.player.getX(), mc.player.getY() + 1.5, mc.player.getZ(), true);
                mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.1f);
            }
            ToastManager.push("Vanquisher spawned!", ToastManager.Kind.WARNING, 4.0);
        }

        if (!kuudraTimers.get()) {
            return;
        }
        if (clean.contains("Okay adventurers, I will go and fish up Kuudra!")) {
            kuudraStartMs = System.currentTimeMillis();
            setPhase("Supplies");
        } else if (clean.contains("OMG! Great work collecting my supplies!")) {
            setPhase("Build");
        } else if (clean.contains("Phew! The Ballista is finally ready!")) {
            setPhase("Fuel / Stun");
        } else if (clean.contains("has been stunned!")) {
            setPhase("DPS");
            ToastManager.push("Kuudra stunned", ToastManager.Kind.SUCCESS, 2.0);
        } else if (clean.contains("KUUDRA DOWN!")) {
            long sec = kuudraStartMs > 0 ? (System.currentTimeMillis() - kuudraStartMs) / 1000 : 0;
            ToastManager.push("Kuudra down (" + NumberFormatter.formatDurationShort(sec) + ")", ToastManager.Kind.SUCCESS, 4.0);
            kuudraPhase = "";
            kuudraStartMs = 0L;
        } else if (clean.contains("Your Fresh Tools Perk bonus doubles your building speed")) {
            ToastManager.push("Fresh Tools!", ToastManager.Kind.SUCCESS, 2.0);
            if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6f, 1.5f);
        }
    }

    private void setPhase(String phase) {
        this.kuudraPhase = phase;
        this.phaseStartMs = System.currentTimeMillis();
    }
}
