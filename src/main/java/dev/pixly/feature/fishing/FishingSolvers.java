package dev.pixly.feature.fishing;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure SkyBlock Sea Creature database & Trophy Fish parser so barn cap counts real sea creatures only.
 */
public final class FishingSolvers {
    public static final Set<String> RARE_SEA_CREATURES = Set.of(
            "lord jawbus", "thunder", "ragnarok", "plhlegblast", "yeti",
            "reindrake", "grim reaper", "phantom fisher", "great white shark",
            "alligator", "blue ringed octopus", "wiki tiki", "titanoboa", "flaming worm"
    );

    public static final Set<String> ALL_KNOWN_SEA_CREATURES = Set.of(
            "squid", "sea walker", "night squid", "sea guardian", "sea witch",
            "sea archer", "rider of the deep", "catfish", "carrot king",
            "sea leech", "guardian defender", "deep sea protector", "water hydra",
            "sea emperor", "frozen steve", "frosty", "grinch", "yeti", "nutcracker",
            "reindrake", "scarecrow", "nightmare", "werewolf", "phantom fisher",
            "grim reaper", "nurse shark", "blue shark", "tiger shark", "great white shark",
            "agarimoo", "oasis rabbit", "oasis sheep", "water worm", "poisoned water worm",
            "flaming worm", "lava blaze", "lava pigman", "magma slug", "moogma",
            "lava leech", "pyroclastic worm", "lava flame", "fire eel", "taurus",
            "thunder", "lord jawbus", "plhlegblast", "ragnarok", "alligator",
            "blue ringed octopus", "wiki tiki", "titanoboa", "bogged"
    );

    public static final Pattern TROPHY_FISH_PATTERN = Pattern.compile(
            "(?i)TROPHY FISH! You caught a (BRONZE|SILVER|GOLD|DIAMOND) (.+?)!"
    );

    public record TrophyCatch(String tier, String fishName) {
    }

    private FishingSolvers() {
    }

    public static boolean isKnownSeaCreature(String entityCleanName) {
        if (entityCleanName == null || entityCleanName.isBlank()) {
            return false;
        }
        String lower = entityCleanName.toLowerCase(Locale.ROOT);
        for (String sc : ALL_KNOWN_SEA_CREATURES) {
            if (lower.contains(sc)) {
                return true;
            }
        }
        return false;
    }

    public static String matchRareSeaCreatureCatch(String cleanChatLine) {
        if (cleanChatLine == null) {
            return null;
        }
        String lower = cleanChatLine.toLowerCase(Locale.ROOT);
        boolean isCatchMsg = lower.contains("spawn") || lower.contains("caught") || lower.contains("emerged")
                || lower.contains("fished") || lower.contains("lured") || lower.contains("risen")
                || lower.contains("appeared") || lower.contains("stumbled") || lower.contains("reeling");
        if (!isCatchMsg) {
            return null;
        }
        for (String sc : RARE_SEA_CREATURES) {
            if (lower.contains(sc)) {
                return sc;
            }
        }
        return null;
    }

    public static TrophyCatch parseTrophyCatch(String cleanChatLine) {
        if (cleanChatLine == null) {
            return null;
        }
        Matcher m = TROPHY_FISH_PATTERN.matcher(cleanChatLine);
        return m.find() ? new TrophyCatch(m.group(1).toUpperCase(Locale.ROOT), m.group(2).trim()) : null;
    }
}
