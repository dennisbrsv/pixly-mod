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
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Flagship Fishing features modeled after SkyHanni and Skyblocker:
 * - Rare Sea Creature alerts (Jawbus, Thunder, Ragnarok, Yeti, Reindrake, etc.)
 * - Trophy Fish catch counter by tier (Bronze / Silver / Gold / Diamond)
 * - Barn Fishing cap counter
 */
public final class FishingModule implements PixlyModule {
    private static final Set<String> RARE_CREATURES = Set.of(
            "lord jawbus", "thunder", "ragnarok", "plhlegblast", "yeti",
            "reindrake", "grim reaper", "phantom fisher", "great white shark",
            "alligator", "blue ringed octopus", "wiki tiki", "titanoboa"
    );
    private static final Pattern TROPHY_FISH = Pattern.compile("(?i)TROPHY FISH! You caught a (BRONZE|SILVER|GOLD|DIAMOND) (.+)!");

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
        return new HudElement(
                "fishing_hud", "Fishing",
                "Sea creature count, barn cap, and Trophy Fish totals.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 138, 1.0f, 1.0f, HudStyle.COMPACT, false)
        ) {
            private String line() {
                return "SC: " + scCount + "  •  Near: " + nearbySeaCreatures
                        + (trophyTracker.get() && trophyCount > 0 ? "  •  Trophy: " + trophyCount + " (" + diamondCount + " Dia)" : "");
            }

            @Override
            public int width(Font font, boolean demo) {
                return Math.max(110, font.width(line()) + 16);
            }

            @Override
            public int height(Font font, boolean demo) {
                return 18;
            }

            @Override
            public void render(GuiGraphicsExtractor g, Font font, int x, int y, boolean demo, float dt) {
                String t = line();
                drawCardFrame(g, x, y, width(font, demo), 18);
                g.text(font, t, x + 8, y + 5, nearbySeaCreatures >= 50 ? ThemeManager.warning() : ThemeManager.textPrimary(), false);
            }
        };
    }

    private void onChat(String clean) {
        Minecraft mc = Minecraft.getInstance();
        String lower = clean.toLowerCase(Locale.ROOT);

        if (trophyTracker.get()) {
            Matcher tm = TROPHY_FISH.matcher(clean);
            if (tm.find()) {
                trophyCount++;
                String tier = tm.group(1).toUpperCase(Locale.ROOT);
                if (tier.equals("DIAMOND")) {
                    diamondCount++;
                    ToastManager.push("Diamond " + tm.group(2) + "!", ToastManager.Kind.SUCCESS, 4.0);
                    if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
                }
                return;
            }
        }

        if (rareScAlerts.get()) {
            for (String sc : RARE_CREATURES) {
                if (lower.contains(sc) && (lower.contains("spawn") || lower.contains("caught") || lower.contains("emerged") || lower.contains("fished") || lower.contains("lured") || lower.contains("risen") || lower.contains("appeared"))) {
                    scCount++;
                    ToastManager.push("Rare SC: " + sc.toUpperCase(Locale.ROOT), ToastManager.Kind.WARNING, 4.0);
                    if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.8f, 1.15f);
                    return;
                }
            }
        }
    }

    private void onEntities(List<ParsedEntity> entities) {
        int count = 0;
        for (ParsedEntity e : entities) {
            if (e.kind() == ParsedEntity.EntityKind.MOB && e.mobLevel() > 0 && e.distance() <= 20.0) {
                count++;
            }
        }
        nearbySeaCreatures = count;
    }
}
