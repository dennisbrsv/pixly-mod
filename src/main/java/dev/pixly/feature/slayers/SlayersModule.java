package dev.pixly.feature.slayers;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.parser.ParsedEntity;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.ScoreboardSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.hud.TextLineHudElement;
import dev.pixly.ui.render.ToastManager;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Flagship Slayers & Combat features modeled after SkyHanni and Skyblocker:
 * - Boss spawn, TTK timer, bosses slain counter & kill alerts
 * - Voidgloom Seraph hit-phase/beacon alert, Inferno Demonlord attunement tracking, Vampire Twinclaws/Mania alerts
 * - Zealot counter & Summoning Eye average tracker
 */
public final class SlayersModule implements PixlyModule {
    private BoolSetting bossAlerts;
    private BoolSetting phaseAlerts;
    private BoolSetting zealotCounter;

    private volatile String currentBoss = "";
    private volatile String progress = "";
    private volatile long bossSpawnMs = 0L;
    private volatile long lastKillDurationMs = 0L;
    private volatile int bossesKilled = 0;
    private volatile String blazeAttunement = "";
    private volatile boolean alertedBeacon = false;
    private volatile int zealotsSinceEye = 0;
    private volatile int totalEyes = 0;
    private volatile int totalZealots = 0;
    private final Set<Integer> seenZealotIds = new HashSet<>();

    @Override
    public String id() {
        return "slayers";
    }

    @Override
    public String name() {
        return "Slayers";
    }

    @Override
    public String description() {
        return "Boss timers, Voidgloom/Blaze/Vampire alerts, and Zealot eye counter.";
    }

    @Override
    public String category() {
        return "Slayers";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        bossAlerts = config.register(new BoolSetting(
                "slayers.boss_alerts", ConfigCategory.FEATURES, "Slayers",
                "Boss spawn & kill alerts", "Chime on boss spawn/slain and measure time-to-kill.",
                true, "slayer", "boss", "ttk", "alert"
        ));
        phaseAlerts = config.register(new BoolSetting(
                "slayers.phase_alerts", ConfigCategory.FEATURES, "Slayers",
                "Boss phase callouts", "Detect Voidgloom beacons, Inferno attunements, and Vampire attacks.",
                true, "slayer", "voidgloom", "beacon", "blaze", "attunement", "vampire"
        ));
        zealotCounter = config.register(new BoolSetting(
                "slayers.zealots", ConfigCategory.FEATURES, "Slayers",
                "Zealot / Eye counter", "Track Zealots killed since your last Summoning Eye.",
                true, "end", "zealot", "eye", "dragon"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.ScoreboardUpdateEvent.class, e -> onScoreboard(e.snapshot()));
        eventBus.subscribe(ParserEvents.EntityScanEvent.class, e -> onEntities(e.entities()));
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> onChat(e.clean()));
    }

    @Override
    public void onWorldReset() {
        seenZealotIds.clear();
        bossSpawnMs = 0L;
        blazeAttunement = "";
        alertedBeacon = false;
    }

    public HudElement createSlayerOverlay() {
        return new TextLineHudElement(
                "slayer_hud", "Slayer & Zealots",
                "Active boss progress, TTK, and Zealot eye counter.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 94, 1.0f, 1.0f, HudStyle.COMPACT, false),
                () -> {
                    if (!currentBoss.isEmpty()) {
                        StringBuilder sb = new StringBuilder(currentBoss);
                        if (!progress.isEmpty()) sb.append("  •  ").append(progress);
                        if (lastKillDurationMs > 0) sb.append("  •  TTK ").append(String.format(Locale.US, "%.1fs", lastKillDurationMs / 1000.0));
                        if (!blazeAttunement.isEmpty()) sb.append("  •  ").append(blazeAttunement);
                        return sb.toString();
                    }
                    if (zealotCounter.get() && PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT).contains("end")) {
                        String avg = totalEyes > 0 ? String.format(Locale.US, " (avg %.0f)", (double) totalZealots / totalEyes) : "";
                        return "Zealots: " + zealotsSinceEye + "  •  Eyes: " + totalEyes + avg;
                    }
                    return "Slayer: idle";
                },
                () -> {
                    boolean inEnd = PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT).contains("end");
                    return !currentBoss.isEmpty() || (zealotCounter.get() && inEnd);
                }
        );
    }

    private void onScoreboard(ScoreboardSnapshot sb) {
        String prev = this.progress;
        this.currentBoss = sb.slayerBoss();
        this.progress = sb.slayerProgress();

        if (!bossAlerts.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (progress.equalsIgnoreCase("Slay the boss!") && !prev.equalsIgnoreCase("Slay the boss!")) {
            bossSpawnMs = System.currentTimeMillis();
            alertedBeacon = false;
            ToastManager.push(currentBoss + " spawned", ToastManager.Kind.WARNING, 2.5);
            if (mc.player != null) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 0.9f);
        } else if (progress.equalsIgnoreCase("Boss slain!") && !prev.equalsIgnoreCase("Boss slain!")) {
            if (bossSpawnMs > 0) {
                lastKillDurationMs = System.currentTimeMillis() - bossSpawnMs;
                bossSpawnMs = 0L;
            }
            bossesKilled++;
            blazeAttunement = "";
            String ttk = lastKillDurationMs > 0 ? String.format(Locale.US, " in %.1fs", lastKillDurationMs / 1000.0) : "";
            ToastManager.push("Boss slain" + ttk + " (#" + bossesKilled + ")", ToastManager.Kind.SUCCESS, 3.0);
        }
    }

    private void onEntities(List<ParsedEntity> entities) {
        // Track real Zealot kills via dead/disappearing Zealot entity IDs while in The End
        if (zealotCounter.get() && PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT).contains("end")) {
            Set<Integer> aliveZealots = new HashSet<>();
            for (ParsedEntity e : entities) {
                if (e.cleanName().toLowerCase(Locale.ROOT).contains("zealot")) {
                    if (e.maxHealth() > 0 && e.health() <= 0) {
                        if (seenZealotIds.remove(e.entityId())) {
                            zealotsSinceEye++;
                            totalZealots++;
                        }
                    } else {
                        aliveZealots.add(e.entityId());
                        seenZealotIds.add(e.entityId());
                    }
                }
            }
            seenZealotIds.retainAll(aliveZealots);
        }

        if (!phaseAlerts.get() || currentBoss.isEmpty()) {
            return;
        }
        String bossLower = currentBoss.toLowerCase(Locale.ROOT);
        for (ParsedEntity e : entities) {
            if (e.distance() > 24.0) continue;
            String combined = (e.cleanName() + " " + String.join(" ", e.linkedHolograms())).toUpperCase(Locale.ROOT);
            if (bossLower.contains("inferno")) {
                for (String att : new String[]{"ASHEN", "SPIRIT", "CRYSTAL", "AURIC"}) {
                    if (combined.contains(att)) {
                        blazeAttunement = att;
                        break;
                    }
                }
            } else if (bossLower.contains("voidgloom") && combined.contains("YANG GLYPH") && !alertedBeacon) {
                alertedBeacon = true;
                ToastManager.push("Yang Glyph beacon!", ToastManager.Kind.WARNING, 2.0);
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) mc.player.playSound(SoundEvents.VILLAGER_NO, 0.7f, 1.4f);
            } else if (bossLower.contains("riftstalker")) {
                if (combined.contains("TWINCLAWS")) {
                    ToastManager.push("Twinclaws!", ToastManager.Kind.WARNING, 1.5);
                } else if (combined.contains("MANIA")) {
                    ToastManager.push("Mania!", ToastManager.Kind.WARNING, 1.5);
                }
            }
        }
    }

    private void onChat(String clean) {
        if (!zealotCounter.get()) {
            return;
        }
        if (clean.contains("A special Zealot has spawned nearby!")) {
            totalEyes++;
            zealotsSinceEye = 0;
            ToastManager.push("Special Zealot spawned!", ToastManager.Kind.SUCCESS, 3.5);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
        }
    }
}
