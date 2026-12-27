package dev.pixly.feature.hypixel;

import dev.pixly.PixlyClient;
import dev.pixly.core.event.EventBus;
import dev.pixly.core.module.PixlyModule;
import dev.pixly.parser.ParserEvents;
import net.hypixel.modapi.HypixelModAPI;
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket;

/**
 * Integrates with the official Hypixel Mod API to receive authoritative
 * server, game mode, lobby, and SkyBlock island updates directly from packets.
 */
public final class HypixelStateModule implements PixlyModule {
    private volatile boolean onHypixel;
    private volatile boolean onSkyBlock;
    private volatile String serverName = "";
    private volatile String mode = "";
    private volatile String map = "";
    private volatile String lobbyName = "";

    @Override
    public String id() {
        return "hypixel_state";
    }

    @Override
    public String name() {
        return "Hypixel Mod API";
    }

    @Override
    public String description() {
        return "Authoritative location and mode detection from Hypixel packets.";
    }

    @Override
    public String category() {
        return "Core";
    }

    @Override
    public void onInit(EventBus eventBus) {
        try {
            HypixelModAPI api = HypixelModAPI.getInstance();
            api.subscribeToEventPacket(ClientboundLocationPacket.class);
            api.createHandler(ClientboundLocationPacket.class, packet -> {
                String prevMode = this.mode;
                this.onHypixel = true;
                this.serverName = packet.getServerName();
                this.lobbyName = packet.getLobbyName().orElse("");
                this.mode = packet.getMode().orElse("");
                this.map = packet.getMap().orElse("");
                this.onSkyBlock = packet.getServerType()
                        .map(t -> "SKYBLOCK".equalsIgnoreCase(t.getName()))
                        .orElse(false);

                PixlyClient.parsers().setAuthoritativeLocation(
                        this.onHypixel, this.onSkyBlock, this.serverName, this.mode, this.map
                );

                if (!this.mode.equals(prevMode)) {
                    eventBus.post(new ParserEvents.SkyBlockLocationChangeEvent(prevMode, this.mode, this.map));
                }
            });
        } catch (Throwable ignored) {
            // Gracefully fall back to scoreboard/tablist parsing if API is unavailable
        }
    }

    @Override
    public void onWorldReset() {
        this.serverName = "";
        this.mode = "";
        this.map = "";
        this.lobbyName = "";
    }

    public boolean isOnHypixel() {
        return onHypixel;
    }

    public boolean isOnSkyBlock() {
        return onSkyBlock;
    }

    public String serverName() {
        return serverName;
    }

    public String mode() {
        return mode;
    }

    public String map() {
        return map;
    }

    public String lobbyName() {
        return lobbyName;
    }
}
