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
import dev.pixly.ui.render.ToastManager;
import dev.pixly.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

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
        return new HudElement(
                "foraging_hud", "Foraging",
                "Whispers, contest status, and shards caught.",
                new HudPlacement(HudAnchor.TOP_LEFT, 8, 160, 1.0f, 1.0f, HudStyle.COMPACT, false)
        ) {
            private String line() {
                StringBuilder sb = new StringBuilder("Foraging");
                if (!whispers.isEmpty()) sb.append("  •  Whispers: ").append(whispers);
                if (!contest.isEmpty()) sb.append("  •  ").append(contest);
                if (shardsCaught > 0) sb.append("  •  Shards: ").append(shardsCaught);
                return sb.toString();
            }

            @Override
            public boolean isVisibleInGame() {
                String area = PixlyClient.parsers().context().area().toLowerCase(Locale.ROOT);
                return super.isVisibleInGame() && (area.contains("galatea") || area.contains("park") || area.contains("forag"));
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
                g.text(font, t, x + 8, y + 5, ThemeManager.textPrimary(), false);
            }
        };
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
