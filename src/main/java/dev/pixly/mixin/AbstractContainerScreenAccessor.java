package dev.pixly.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes container screen coordinates for slot overlays, locking, and search dimming.
 */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int pixly$leftPos();

    @Accessor("topPos")
    int pixly$topPos();

    @Accessor("imageWidth")
    int pixly$imageWidth();

    @Accessor("imageHeight")
    int pixly$imageHeight();
}
