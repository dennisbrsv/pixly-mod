package dev.pixly.parser;

import com.mojang.authlib.properties.Property;
import dev.pixly.core.util.TextUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Extracts SkyBlock item metadata directly from Minecraft 26.x {@link DataComponents}.
 */
public final class ItemParser {
    private static final Set<String> RARITIES = Set.of(
            "COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC",
            "DIVINE", "SPECIAL", "VERY SPECIAL", "ULTIMATE", "ADMIN"
    );

    private ItemParser() {
    }

    public static ParsedItem parse(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ParsedItem.EMPTY;
        }
        String registryId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String displayName = stack.getHoverName().getString();
        String cleanName = TextUtils.cleanSkyBlockText(displayName);

        List<String> loreLines = new ArrayList<>();
        String rarity = "";
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                String clean = TextUtils.cleanSkyBlockText(line.getString());
                loreLines.add(clean);
            }
            for (int i = loreLines.size() - 1; i >= 0; i--) {
                String upper = loreLines.get(i).toUpperCase(Locale.ROOT);
                for (String r : RARITIES) {
                    if (upper.equals(r) || upper.startsWith(r + " ")) {
                        rarity = r;
                        break;
                    }
                }
                if (!rarity.isEmpty()) {
                    break;
                }
            }
        }

        String skyBlockId = "";
        String uuid = "";
        String reforge = "";
        int stars = 0;
        boolean recomb = false;
        long timestamp = 0L;
        Map<String, Integer> enchantments = new LinkedHashMap<>();
        Map<String, String> extras = new LinkedHashMap<>();

        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData != null) {
            CompoundTag root = customData.copyTag();
            CompoundTag extra = root.getCompound("ExtraAttributes").orElse(root);
            skyBlockId = extra.getString("id").orElse("");
            uuid = extra.getString("uuid").orElse("");
            reforge = extra.getString("modifier").orElse("");
            stars = extra.getInt("upgrade_level").orElse(extra.getInt("dungeon_item_level").orElse(0));
            recomb = extra.getInt("rarity_upgrades").orElse(0) > 0;
            timestamp = extra.getLong("timestamp").orElse(0L);

            Optional<CompoundTag> enchTag = extra.getCompound("enchantments");
            if (enchTag.isPresent()) {
                CompoundTag et = enchTag.get();
                for (String key : et.keySet()) {
                    et.getInt(key).ifPresent(lvl -> enchantments.put(key, lvl));
                }
            }
            for (String key : extra.keySet()) {
                if (key.equals("enchantments") || key.equals("id") || key.equals("uuid")) {
                    continue;
                }
                extra.getString(key).ifPresent(val -> extras.put(key, val));
                extra.getInt(key).ifPresent(val -> extras.put(key, String.valueOf(val)));
            }
        }

        String headTexture = extractHeadTexture(stack.get(DataComponents.PROFILE));

        return new ParsedItem(
                registryId,
                skyBlockId,
                uuid,
                displayName,
                cleanName,
                List.copyOf(loreLines),
                rarity,
                reforge,
                stars,
                recomb,
                stack.getCount(),
                headTexture,
                timestamp,
                Map.copyOf(enchantments),
                Map.copyOf(extras)
        );
    }

    public static String extractHeadTexture(ResolvableProfile profile) {
        if (profile == null) {
            return "";
        }
        try {
            var props = profile.partialProfile().properties().get("textures");
            for (Property prop : props) {
                if (prop.value() != null && !prop.value().isEmpty()) {
                    return prop.value();
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }
}
