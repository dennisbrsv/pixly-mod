package dev.pixly.feature.foraging;

import dev.pixly.PixlyClient;
import dev.pixly.core.config.BoolSetting;
import dev.pixly.core.config.ConfigCategory;
import dev.pixly.core.config.ConfigManager;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.parser.ParserEvents;
import dev.pixly.parser.TabListSnapshot;
import dev.pixly.ui.hud.HudAnchor;
import dev.pixly.ui.hud.HudElement;
import dev.pixly.ui.hud.HudPlacement;
import dev.pixly.ui.hud.HudStyle;
import dev.pixly.ui.hud.TextLineHudElement;
import dev.pixly.ui.render.ToastManager;

import java.util.Locale;

/**
 * Flagship Foraging / Galatea features modeled after SkyHanni and SkyOcean:
 * - Forest Whispers, HOTF, Agatha's Contest, and Shard drop tracking
 */
public final class ForagingModule implements PixlyModule {
    private BoolSetting shardAlerts;
    private volatile String whispers = "";
    private volatile String contest = "";
    private volatile int shardsCaught = 0;

    @Override
    public String id() {
        return "foraging";
    }

    @Override
    public String name() {
        return "Foraging";
    }

    @Override
    public String description() {
        return "HOTF Whispers, Agatha's Contest, and Shard alerts.";
    }

    @Override
    public String category() {
        return "Foraging";
    }

    @Override
    public void registerSettings(ConfigManager config) {
        shardAlerts = config.register(new BoolSetting(
                "foraging.shard_alerts", ConfigCategory.FEATURES, "Foraging",
                "Shard & contest alerts", "Notify on rare Attribute Shard drops and contest updates.",
                true, "foraging", "galatea", "hotf", "whisper", "shard"
        ));
    }

    @Override
    public void onInit(EventBus eventBus) {
        eventBus.subscribe(ParserEvents.TabListUpdateEvent.class, e -> onTab(e.snapshot()));
        eventBus.subscribe(ParserEvents.ChatMessageEvent.class, e -> {
            if (!shardAlerts.get()) return;
            String c = e.clean();
            if (c.contains("You caught a ") && c.contains("Shard")) {
                shardsCaught++;
                ToastManager.push(c, ToastManager.Kind.SUCCESS, 3.0);
            }
        });
    }

    public HudElement createForagingOverlay() {
        return new TextLineHudElement(
                "foraging_hud", "Foraging",
                "Whispers, contest status, and shards caught.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 160, 1.0f, 1.0f, HudStyle.COMPACT, false),
                () -> {
                    StringBuilder sb = new StringBuilder("Foraging");
                    if (!whispers.isEmpty()) sb.append("  •  Whispers: ").append(whispers);
                    if (!contest.isEmpty()) sb.append("  •  ").append(contest);
                    if (shardsCaught > 0) sb.append("  •  Shards: ").append(shardsCaught);
                    return sb.toString();
                },
                () -> {
                    String area = PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT);
                    return area.contains("galatea") || area.contains("park") || area.contains("forag");
                }
        );
    }

    private void onTab(TabListSnapshot tab) {
        TabListSnapshot.TabWidget ev = tab.widgets().get("Event");
        if (ev != null && !ev.lines().isEmpty() && ev.lines().getFirst().toLowerCase(Locale.ROOT).contains("agatha")) {
            contest = ev.lines().getFirst();
        }
        for (TabListSnapshot.TabEntry e : tab.entries()) {
            String c = e.cleanDisplay();
            if (c.contains("Whispers:")) {
                whispers = c.substring(c.indexOf(':') + 1).trim();
            }
        }
    }
}
