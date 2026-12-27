package dev.pixly.parser;

import dev.pixly.core.event.PixlyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Typed events emitted by {@link ParserHub} and packet/client hooks.
 */
public final class ParserEvents {
    private ParserEvents() {
    }

    public record ClientTickEvent(long tickCount) implements PixlyEvent {
    }

    public record WorldResetEvent() implements PixlyEvent {
    }

    public record ChatMessageEvent(Component raw, String clean, boolean isSystem, long timestampMs) implements PixlyEvent {
    }

    public record ActionBarEvent(Component raw, String clean, ActionBarSnapshot snapshot) implements PixlyEvent {
    }

    public record ScoreboardUpdateEvent(ScoreboardSnapshot snapshot) implements PixlyEvent {
    }

    public record TabListUpdateEvent(TabListSnapshot snapshot) implements PixlyEvent {
    }

    public record TabHeaderFooterEvent(Component header, Component footer) implements PixlyEvent {
    }

    public record EntityScanEvent(List<ParsedEntity> entities) implements PixlyEvent {
    }

    public record BlockUpdateEvent(BlockPos pos, BlockState newState, long timestampMs) implements PixlyEvent {
    }

    public record SkyBlockLocationChangeEvent(String previousArea, String newArea, String island) implements PixlyEvent {
    }
}
