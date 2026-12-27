package dev.pixly.core;

import dev.pixly.core.event.EventBus;
import dev.pixly.core.event.EventPriority;
import dev.pixly.core.event.PixlyEvent;
import dev.pixly.core.util.NumberFormatter;
import dev.pixly.core.util.TextUtils;
import dev.pixly.parser.ActionBarParser;
import dev.pixly.parser.ActionBarSnapshot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoreAndParsersTest {
    private record TestEvent(String value) implements PixlyEvent {}

    @Test
    void numberFormatterCompactCommasDurationAndRoman() {
        assertEquals("1.25M", NumberFormatter.formatCompact(1_250_000));
        assertEquals("2.5B", NumberFormatter.formatCompact(2_500_000_000.0));
        assertEquals("1,234,567", NumberFormatter.formatCommas(1_234_567L));
        assertEquals(2_500_000.0, NumberFormatter.parseCompact("2.5m", -1), 0.01);
        assertEquals(1_250.0, NumberFormatter.parseCompact("1,250", -1), 0.01);

        assertEquals("2m 5s", NumberFormatter.formatDurationShort(125));
        assertEquals("1h 2m", NumberFormatter.formatDurationShort(3725));
        assertEquals(872, NumberFormatter.parseDurationSeconds("14m 32s"));
        assertEquals(3900, NumberFormatter.parseDurationSeconds("1h 5m"));
        assertEquals(45, NumberFormatter.parseDurationSeconds("45s"));

        assertEquals(7, NumberFormatter.parseRoman("VII"));
        assertEquals(4, NumberFormatter.parseRoman("IV"));
        assertEquals(0, NumberFormatter.parseRoman("XYZ"));
    }

    @Test
    void textUtilsStripsCodesPuaAndDecorations() {
        assertEquals("Hyperion", TextUtils.cleanSkyBlockText("§6✦ Hyperion ⚚ \uE001"));
        assertEquals("Hello World", TextUtils.cleanSkyBlockText("§aHello   §bWorld"));
        assertEquals("Enchanted Sugar Cane", TextUtils.capitalizeWords("ENCHANTED_SUGAR_CANE"));
    }

    @Test
    void actionBarParserExtractsAllFields() {
        ActionBarParser parser = new ActionBarParser();
        ActionBarSnapshot snap = parser.parse(
                "§c4,820/5,140❤  §a1,642❈ Defense  §b1,910/2,450✎ Mana  §3420ʬ  §73/7 Secrets  §21,200/3,000 Fuel  §a14m 32s ф"
        );
        assertEquals(4820, snap.health());
        assertEquals(5140, snap.maxHealth());
        assertEquals(1642, snap.defense());
        assertEquals(1910, snap.mana());
        assertEquals(2450, snap.maxMana());
        assertEquals(420, snap.overflowMana());
        assertEquals(3, snap.secretsFound());
        assertEquals(7, snap.secretsTotal());
        assertEquals(1200, snap.drillFuel());
        assertEquals(3000, snap.maxDrillFuel());
        assertEquals("14m 32s", snap.riftTime());
    }

    @Test
    void eventBusRespectsPriorityAndUnsubscribe() {
        EventBus bus = new EventBus();
        List<String> order = new ArrayList<>();
        bus.subscribe(TestEvent.class, EventPriority.LOW, e -> order.add("low"));
        EventBus.Subscription high = bus.subscribe(TestEvent.class, EventPriority.HIGH, e -> order.add("high"));
        bus.subscribe(TestEvent.class, EventPriority.NORMAL, e -> order.add("normal"));

        bus.post(new TestEvent("x"));
        assertEquals(List.of("high", "normal", "low"), order);

        order.clear();
        high.unsubscribe();
        bus.post(new TestEvent("y"));
        assertEquals(List.of("normal", "low"), order);
    }
}
