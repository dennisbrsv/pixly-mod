package dev.pixly.parser;

import java.util.List;
import java.util.Map;

/**
 * Curated realistic Hypixel SkyBlock snapshots used exclusively in HUD Editor preview
 * and automated visual showcase / screenshot verification.
 */
public final class MockShowcaseData {
    private MockShowcaseData() {
    }

    public static final ActionBarSnapshot VITALS = new ActionBarSnapshot(
            "4,820/5,140❤   1,642❈ Defense   1,910/2,450✎ Mana   420ʬ   +184.5 Mining (68.4%)",
            4820, 5140,
            1642,
            1910, 2450,
            420,
            6, 7,
            74500, 100000,
            "+184.5 Mining (68.4%)",
            "",
            System.currentTimeMillis()
    );

    public static final ScoreboardSnapshot SCOREBOARD = new ScoreboardSnapshot(
            "SKYBLOCK",
            List.of("Late Summer 14th", "7:40pm", "⏣ Crystal Hollows", "Purse: 1,248,500,210", "Bits: 42,800"),
            List.of(
                    "Late Summer 14th",
                    "7:40pm m184B",
                    "⏣ Magma Fields",
                    "Purse: 1,248,500,210",
                    "Bits: 42,800",
                    "Slayer Quest",
                    "Voidgloom Seraph IV",
                    "79/100 Kills"
            ),
            true,
            "Late Summer 14th",
            "7:40pm",
            "m184B",
            "Magma Fields",
            false,
            1_248_500_210,
            42_800,
            0,
            18_420,
            "Voidgloom Seraph IV",
            "79/100 Kills",
            "",
            "",
            Map.of("Purse", "1,248,500,210", "Bits", "42,800", "Server", "m184B"),
            System.currentTimeMillis()
    );

    public static final TabListSnapshot TAB_LIST = new TabListSnapshot(
            "You are playing on MC.HYPIXEL.NET",
            "Ranks, Boosters & MORE! STORE.HYPIXEL.NET",
            List.of(),
            Map.of(
                    "Profile", new TabListSnapshot.TabWidget("Profile", List.of("Mango", "SB Level: 342"), Map.of("SB Level", "342")),
                    "Commissions", new TabListSnapshot.TabWidget("Commissions", List.of("Topaz Gemstone: 84%", "Automaton Slayer: DONE"), Map.of()),
                    "Event", new TabListSnapshot.TabWidget("Event", List.of("Mining Fiesta (28m)"), Map.of())
            ),
            "Mango",
            "m184B",
            "Crystal Hollows",
            23,
            System.currentTimeMillis()
    );

    public static final List<ParsedEntity> ENTITIES = List.of(
            new ParsedEntity(101, "0000-0001", ParsedEntity.EntityKind.SLAYER, "minecraft:enderman",
                    "Voidgloom Seraph IV", "Voidgloom Seraph IV",
                    12.4, 64.0, -8.2, 0, 0, 0, 0, 0, 4.2,
                    148_500_000, 210_000_000, 420, true, false, true, "",
                    ParsedItem.EMPTY, List.of(), List.of("Voidgloom Seraph IV 148.5M/210M❤")),
            new ParsedEntity(102, "0000-0002", ParsedEntity.EntityKind.MOB, "minecraft:zombie",
                    "[Lv100] Yog", "[Lv100] Yog",
                    18.1, 64.0, -3.5, 0, 0, 0, 0, 0, 8.7,
                    18_200, 35_000, 100, true, false, true, "",
                    ParsedItem.EMPTY, List.of(), List.of("[Lv100] Yog 18.2k/35k❤")),
            new ParsedEntity(103, "0000-0003", ParsedEntity.EntityKind.NPC, "minecraft:player",
                    "Odawa", "Odawa",
                    6.0, 65.0, -14.0, 0, 0, 0, 0, 0, 11.4,
                    20, 20, 0, false, false, true, "",
                    ParsedItem.EMPTY, List.of(), List.of("CLICK")),
            new ParsedEntity(104, "0000-0004", ParsedEntity.EntityKind.PLAYER, "minecraft:player",
                    "Refraction", "Refraction",
                    20.5, 64.0, -11.0, 0, 0, 0, 0, 0, 14.9,
                    20, 20, 0, false, false, true, "",
                    ParsedItem.EMPTY, List.of(), List.of()),
            new ParsedEntity(105, "0000-0005", ParsedEntity.EntityKind.ITEM, "minecraft:item",
                    "Flawless Topaz Gemstone", "Flawless Topaz Gemstone",
                    11.2, 64.0, -7.8, 0, 0, 0, 0, 0, 3.1,
                    0, 0, 0, false, false, true, "",
                    ParsedItem.EMPTY, List.of(), List.of())
    );

    public static final ParsedBlock TARGET_BLOCK = new ParsedBlock(
            512, 41, -308,
            "minecraft:magenta_stained_glass",
            Map.of("waterlogged", "false", "hardness", "4.8"),
            "",
            "",
            List.of(),
            "",
            0,
            12,
            "minecraft:basalt_deltas",
            true,
            3.4
    );

    public static SkyBlockContext contextWithFps(int fps) {
        return new SkyBlockContext(
                true,
                true,
                "mc.hypixel.net",
                "m184B",
                "Crystal Hollows",
                "Magma Fields",
                "Mango",
                false,
                1_248_500_210,
                42_800,
                0,
                18_420,
                "Late Summer 14th",
                "7:40pm",
                "Mining Fiesta (28m)",
                23,
                Math.max(1, fps),
                24,
                19.9,
                VITALS
        );
    }
}
