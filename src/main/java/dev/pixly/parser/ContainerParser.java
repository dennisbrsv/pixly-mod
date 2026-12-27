package dev.pixly.parser;

import dev.pixly.core.util.TextUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * Inspects the currently open container screen (chests, Auction House, Bazaar, Menus).
 */
public final class ContainerParser {
    public record ContainerSnapshot(
            boolean open,
            String title,
            int containerId,
            int slotCount,
            List<SlotSnapshot> slots
    ) {
        public static final ContainerSnapshot CLOSED = new ContainerSnapshot(false, "", -1, 0, List.of());

        public List<SlotSnapshot> findByName(String substring) {
            String lower = substring.toLowerCase();
            return slots.stream()
                    .filter(s -> !s.item().isEmpty() && s.item().cleanName().toLowerCase().contains(lower))
                    .toList();
        }
    }

    public record SlotSnapshot(int index, int x, int y, ParsedItem item) {
    }

    public ContainerSnapshot parseOpen(Minecraft client) {
        if (client == null || !(client.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return ContainerSnapshot.CLOSED;
        }
        var menu = screen.getMenu();
        List<SlotSnapshot> slots = new ArrayList<>(menu.slots.size());
        for (Slot slot : menu.slots) {
            slots.add(new SlotSnapshot(slot.index, slot.x, slot.y, ItemParser.parse(slot.getItem())));
        }
        return new ContainerSnapshot(
                true,
                TextUtils.cleanSkyBlockText(screen.getTitle().getString()),
                menu.containerId,
                slots.size(),
                List.copyOf(slots)
        );
    }
}
