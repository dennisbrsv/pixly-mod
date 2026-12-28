package dev.pixly.feature.fishing;

import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.parser.ParsedEntity;
import dev.pixly.parser.ParserEvents;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.hud.TextLineHudElement;
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;

import java.util.List;
import java.util.Locale;

/**
 * Flagship Fishing features modeled after SkyHanni and Skyblocker:
 * - Rare Sea Creature alerts (Jawbus, Thunder, Ragnarok, Yeti, Reindrake, etc.)
 * - Trophy Fish catch counter by tier (Bronze / Silver / Gold / Diamond)
 * - Barn Fishing cap counter
 */
public final class FishingModule implements PixlyModule {
    private BoolSetting rareScAlerts;
    private BoolSetting trophyTracker;

    private volatile int trophyCount = 0;
    private volatile int diamondCount = 0;
    private volatile int scCount = 0;
    private volatile int nearbySeaCreatures = 0;

    @Override
    public String id() {
        return "fishing";
    }

    @Override
    public String name() {
        return "Fishing";
    }

    @Override
    public String description() {
        return "Rare sea creature alerts, Trophy Fish counter, and barn cap readout.";
    }

    @Override
    public String category() {
        return "Fishing";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        rareScAlerts = config.register(new BoolSetting(
                "fishing.rare_sc", ConfigCategory.FEATURES, "Fishing",
                "Rare sea creature alerts", "Toast and sound alert on Jawbus, Thunder, Yeti, Reindrake, etc.",
                true, "fishing", "sea", "creature", "jawbus", "thunder", "alert"
        ));
        trophyTracker = config.register(new BoolSetting(
                "fishing.trophy_tracker", ConfigCategory.FEATURES, "Fishing",
                "Trophy Fish tracker", "Track caught Trophy Fish and Diamond drops in session.",
                true, "fishing", "trophy", "crimson", "diamond"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> onChat(e.clean()));
        eventBus.subscribe(ParserEvents.EntityScanEvent.class, e -> onEntities(e.entities()));
    }

    public HudElement createFishingOverlay() {
        return new TextLineHudElement(
                "fishing_hud", "Fishing",
                "Sea creature count, barn cap, and Trophy Fish totals.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 138, 1.0f, 1.0f, HudStyle.COMPACT, false),
                () -> "Rare SC: " + scCount + "  •  Near: " + nearbySeaCreatures
                        + (trophyTracker.get() && trophyCount > 0 ? "  •  Trophy: " + trophyCount + " (" + diamondCount + " Dia)" : ""),
                () -> true,
                () -> nearbySeaCreatures >= 50 ? ThemeManager.warning() : ThemeManager.textPrimary()
        );
    }

    private void onChat(String clean) {
        Minecraft mc = Minecraft.getInstance();

        if (trophyTracker.get()) {
            FishingSolvers.TrophyCatch tc = FishingSolvers.parseTrophyCatch(clean);
            if (tc != null) {
                trophyCount++;
                if (tc.tier().equals("DIAMOND")) {
                    diamondCount++;
                    ToastManager.push("Diamond " + tc.fishName() + "!", ToastManager.Kind.SUCCESS, 4.0);
                    if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
                }
                return;
            }
        }

        if (rareScAlerts.get()) {
            String sc = FishingSolvers.matchRareSeaCreatureCatch(clean);
            if (sc != null) {
                scCount++;
                ToastManager.push("Rare SC: " + sc.toUpperCase(Locale.ROOT), ToastManager.Kind.WARNING, 4.0);
                if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.8f, 1.15f);
            }
        }
    }

    private void onEntities(List<ParsedEntity> entities) {
        int count = 0;
        for (ParsedEntity e : entities) {
            if (e.kind() == ParsedEntity.EntityKind.MOB && e.distance() <= 20.0
                    && FishingSolvers.isKnownSeaCreature(e.cleanName())) {
                count++;
            }
        }
        nearbySeaCreatures = count;
    }
}
