package dev.pixly.mixin;

import dev.pixly.PixlyClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lightweight lifecycle hook into Minecraft client shutdown for clean config persistence.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "stop", at = @At("HEAD"))
    private void pixly$onStop(CallbackInfo ci) {
        PixlyClient.onShutdown();
    }
}
