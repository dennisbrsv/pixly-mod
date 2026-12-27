package dev.pixly.mixin;

import dev.pixly.PixlyClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures tablist header/footer, block updates, and server time packets (for TPS estimation)
 * with zero reflection and minimal overhead.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleTabListCustomisation", at = @At("TAIL"))
    private void pixly$onTabList(ClientboundTabListPacket packet, CallbackInfo ci) {
        PixlyClient.parsers().onTabHeaderFooter(packet.header(), packet.footer());
    }

    @Inject(method = "handleBlockUpdate", at = @At("TAIL"))
    private void pixly$onBlockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        PixlyClient.parsers().onBlockUpdate(packet.getPos(), packet.getBlockState());
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At("TAIL"))
    private void pixly$onSectionBlockUpdate(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
        packet.runUpdates((pos, state) -> PixlyClient.parsers().onBlockUpdate(pos.immutable(), state));
    }

    @Inject(method = "handleSetTime", at = @At("TAIL"))
    private void pixly$onTimeUpdate(ClientboundSetTimePacket packet, CallbackInfo ci) {
        PixlyClient.parsers().onServerTimePacket();
    }
}
