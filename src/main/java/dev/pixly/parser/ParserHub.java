package dev.pixly.parser;

import dev.pixly.core.event.EventBus;
import dev.pixly.core.util.TimerUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/**
 * Central coordinator for all SkyBlock and world parsers.
 * Throttles scans on configurable tick intervals, records rolling microsecond timings,
 * and exposes clean immutable snapshots for modules and overlays.
 */
public final class ParserHub {
    private final EventBus eventBus;
    private final ScoreboardParser scoreboardParser = new ScoreboardParser();
    private final TabListParser tabListParser = new TabListParser();
    private final ActionBarParser actionBarParser = new ActionBarParser();
    private final EntityParser entityParser = new EntityParser();
    private final BlockParser blockParser = new BlockParser();
    private final ChatParser chatParser = new ChatParser();
    private final ContainerParser containerParser = new ContainerParser();

    private final TimerUtils.RollingAverage scoreboardTimeUs = new TimerUtils.RollingAverage(30);
    private final TimerUtils.RollingAverage tabTimeUs = new TimerUtils.RollingAverage(30);
    private final TimerUtils.RollingAverage entityTimeUs = new TimerUtils.RollingAverage(30);
    private final TimerUtils.RollingAverage blockTimeUs = new TimerUtils.RollingAverage(30);

    private volatile ScoreboardSnapshot scoreboard = ScoreboardSnapshot.EMPTY;
    private volatile TabListSnapshot tabList = TabListSnapshot.EMPTY;
    private volatile List<ParsedEntity> entities = List.of();
    private volatile ParsedBlock targetBlock = ParsedBlock.EMPTY;
    private volatile List<ParsedBlock> nearbyBlockEntities = List.of();
    private volatile SkyBlockContext context = SkyBlockContext.EMPTY;

    private volatile boolean parseScoreboard = true;
    private volatile boolean parseTabList = true;
    private volatile boolean parseEntities = true;
    private volatile boolean parseBlocks = true;
    private volatile double entityRadius = 28.0;
    private volatile int maxEntities = 64;
    private volatile int scanIntervalTicks = 5;
    private volatile boolean mockPreviewActive = false;

    // Authoritative Hypixel Mod API state (when available)
    private volatile boolean apiOnHypixel = false;
    private volatile boolean apiOnSkyBlock = false;
    private volatile String apiServerName = "";
    private volatile String apiMode = "";
    private volatile String apiMap = "";

    private long tickCount = 0L;
    private long lastTimePacketMs = 0L;
    private double estimatedTps = 20.0;
    private String lastArea = "";

    public ParserHub(EventBus eventBus) {
        this.eventBus = eventBus;
    }

    public void configure(
            boolean parseScoreboard,
            boolean parseTabList,
            boolean parseEntities,
            boolean parseBlocks,
            double entityRadius,
            int maxEntities,
            int scanIntervalTicks
    ) {
        this.parseScoreboard = parseScoreboard;
        this.parseTabList = parseTabList;
        this.parseEntities = parseEntities;
        this.parseBlocks = parseBlocks;
        this.entityRadius = Math.max(6.0, Math.min(80.0, entityRadius));
        this.maxEntities = Math.max(12, Math.min(200, maxEntities));
        this.scanIntervalTicks = Math.max(1, Math.min(40, scanIntervalTicks));
    }

    public void setMockPreviewActive(boolean active) {
        this.mockPreviewActive = active;
    }

    public void setAuthoritativeLocation(
            boolean onHypixel, boolean onSkyBlock, String serverName, String mode, String map
    ) {
        this.apiOnHypixel = onHypixel;
        this.apiOnSkyBlock = onSkyBlock;
        this.apiServerName = serverName == null ? "" : serverName;
        this.apiMode = mode == null ? "" : mode;
        this.apiMap = map == null ? "" : map;
    }

    public boolean isMockPreviewActive() {
        return mockPreviewActive;
    }

    public void onTick(Minecraft client) {
        tickCount++;
        eventBus.post(new ParserEvents.ClientTickEvent(tickCount));

        if (client == null || client.level == null || client.player == null) {
            return;
        }
        if (mockPreviewActive) {
            return;
        }

        // Target block updates every 2 ticks for crisp crosshair inspector responsiveness
        if (parseBlocks && (tickCount % 2 == 0)) {
            long start = System.nanoTime();
            targetBlock = blockParser.parseTarget(client);
            blockTimeUs.add((System.nanoTime() - start) / 1000.0);
        }

        if (tickCount % scanIntervalTicks != 0) {
            return;
        }

        if (parseScoreboard) {
            long start = System.nanoTime();
            ScoreboardSnapshot next = scoreboardParser.parse(client);
            scoreboard = next;
            scoreboardTimeUs.add((System.nanoTime() - start) / 1000.0);
            eventBus.post(new ParserEvents.ScoreboardUpdateEvent(next));
        }

        if (parseTabList) {
            long start = System.nanoTime();
            TabListSnapshot next = tabListParser.parse(client);
            tabList = next;
            tabTimeUs.add((System.nanoTime() - start) / 1000.0);
            eventBus.post(new ParserEvents.TabListUpdateEvent(next));
        }

        if (parseEntities) {
            long start = System.nanoTime();
            List<ParsedEntity> next = entityParser.scan(client, entityRadius, maxEntities);
            entities = next;
            entityTimeUs.add((System.nanoTime() - start) / 1000.0);
            eventBus.post(new ParserEvents.EntityScanEvent(next));
        }

        if (parseBlocks && (tickCount % (scanIntervalTicks * 4L) == 0)) {
            nearbyBlockEntities = blockParser.scanNearbyBlockEntities(client, 10, 32);
        }

        rebuildContext(client);
    }

    public void onWorldReset() {
        tabListParser.reset();
        actionBarParser.reset();
        blockParser.reset();
        chatParser.reset();
        scoreboard = ScoreboardSnapshot.EMPTY;
        tabList = TabListSnapshot.EMPTY;
        entities = List.of();
        targetBlock = ParsedBlock.EMPTY;
        nearbyBlockEntities = List.of();
        context = SkyBlockContext.EMPTY;
        lastArea = "";
        lastTimePacketMs = 0L;
        estimatedTps = 20.0;
        apiServerName = "";
        apiMode = "";
        apiMap = "";
        eventBus.post(new ParserEvents.WorldResetEvent());
    }

    public void onChatMessage(Component message, boolean system, boolean overlay) {
        if (message == null) {
            return;
        }
        if (overlay) {
            ActionBarSnapshot ab = actionBarParser.parse(message.getString());
            eventBus.post(new ParserEvents.ActionBarEvent(message, ab.rawClean(), ab));
            return;
        }
        String clean = chatParser.record(message, system);
        eventBus.post(new ParserEvents.ChatMessageEvent(message, clean, system, System.currentTimeMillis()));
    }

    public void onTabHeaderFooter(Component header, Component footer) {
        tabListParser.updateHeaderFooter(header, footer);
        eventBus.post(new ParserEvents.TabHeaderFooterEvent(header, footer));
    }

    public void onBlockUpdate(BlockPos pos, BlockState state) {
        blockParser.recordUpdate(pos, state);
        eventBus.post(new ParserEvents.BlockUpdateEvent(pos, state, System.currentTimeMillis()));
    }

    public void onServerTimePacket() {
        long now = System.currentTimeMillis();
        if (lastTimePacketMs > 0) {
            long deltaMs = now - lastTimePacketMs;
            if (deltaMs >= 200 && deltaMs <= 10_000) {
                double instantTps = Math.max(0.0, Math.min(20.0, 20_000.0 / deltaMs));
                estimatedTps = estimatedTps * 0.75 + instantTps * 0.25;
            }
        }
        lastTimePacketMs = now;
    }

    private void rebuildContext(Minecraft client) {
        ServerData serverData = client.getCurrentServer();
        String address = serverData != null ? serverData.ip : "singleplayer";
        boolean onHypixel = apiOnHypixel || address.toLowerCase(Locale.ROOT).contains("hypixel.net");
        boolean onSkyBlock = apiOnSkyBlock || scoreboard.skyBlockDetected() || tabList.widgets().containsKey("Profile");

        String area = !scoreboard.area().isEmpty() ? scoreboard.area()
                : !tabList.area().isEmpty() ? tabList.area()
                : !apiMap.isEmpty() ? apiMap : "Overworld";
        String island = !apiMode.isEmpty() ? apiMode
                : !tabList.area().isEmpty() ? tabList.area()
                : (onSkyBlock ? area : "Singleplayer");
        String serverCode = !apiServerName.isEmpty() ? apiServerName
                : !scoreboard.serverCode().isEmpty() ? scoreboard.serverCode() : tabList.serverId();
        String profile = !tabList.profileName().isEmpty() ? tabList.profileName() : "Main";

        String activeEvent = "";
        TabListSnapshot.TabWidget ev = tabList.widgets().get("Event");
        if (ev != null && !ev.lines().isEmpty()) {
            activeEvent = ev.lines().getFirst();
        }

        int ping = 0;
        if (client.getConnection() != null && client.player != null) {
            PlayerInfo selfInfo = client.getConnection().getPlayerInfo(client.player.getUUID());
            if (selfInfo != null) {
                ping = selfInfo.getLatency();
            }
        }

        if (!area.equals(lastArea)) {
            String prev = lastArea;
            lastArea = area;
            eventBus.post(new ParserEvents.SkyBlockLocationChangeEvent(prev, area, island));
        }

        context = new SkyBlockContext(
                onHypixel,
                onSkyBlock,
                address,
                serverCode,
                island,
                area,
                profile,
                scoreboard.inRift(),
                scoreboard.purse(),
                scoreboard.bits(),
                scoreboard.motes(),
                scoreboard.copper(),
                scoreboard.date(),
                scoreboard.time(),
                activeEvent,
                tabList.playerCount(),
                client.getFps(),
                ping,
                estimatedTps,
                actionBarParser.latest()
        );
    }

    public ScoreboardSnapshot scoreboard() {
        return mockPreviewActive ? MockShowcaseData.SCOREBOARD : scoreboard;
    }

    public TabListSnapshot tabList() {
        return mockPreviewActive ? MockShowcaseData.TAB_LIST : tabList;
    }

    public List<ParsedEntity> entities() {
        return mockPreviewActive ? MockShowcaseData.ENTITIES : entities;
    }

    public ParsedBlock targetBlock() {
        return mockPreviewActive ? MockShowcaseData.TARGET_BLOCK : targetBlock;
    }

    public List<ParsedBlock> nearbyBlockEntities() {
        return nearbyBlockEntities;
    }

    public SkyBlockContext context() {
        if (mockPreviewActive) {
            Minecraft mc = Minecraft.getInstance();
            return MockShowcaseData.contextWithFps(mc != null ? mc.getFps() : 144);
        }
        return context;
    }

    public ActionBarSnapshot actionBar() {
        return mockPreviewActive ? MockShowcaseData.VITALS : actionBarParser.latest();
    }

    public ChatParser chat() {
        return chatParser;
    }

    public BlockParser blocks() {
        return blockParser;
    }

    public ContainerParser containers() {
        return containerParser;
    }

    public double scoreboardTimeUs() {
        return scoreboardTimeUs.average();
    }

    public double tabTimeUs() {
        return tabTimeUs.average();
    }

    public double entityTimeUs() {
        return entityTimeUs.average();
    }

    public double blockTimeUs() {
        return blockTimeUs.average();
    }

    public double totalTimeMs() {
        return (scoreboardTimeUs.average() + tabTimeUs.average() + entityTimeUs.average() + blockTimeUs.average()) / 1000.0;
    }

    public long tickCount() {
        return tickCount;
    }
}
