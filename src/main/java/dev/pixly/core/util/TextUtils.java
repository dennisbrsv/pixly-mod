package dev.pixly.core.util;

import java.util.regex.Pattern;

/**
 * Utilities for cleaning, stripping, and normalizing Minecraft/SkyBlock text.
 */
public final class TextUtils {
    private static final Pattern LEGACY_CODE = Pattern.compile("(?i)§[0-9a-fk-orx]");
    private static final Pattern PUA_OR_DECOR = Pattern.compile("[\\uE000-\\uF8FF✦⚚]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern NON_ASCII_PREFIX = Pattern.compile("^[^\\p{Alnum}(\\[{+\\-<>]+\\s*");

    private TextUtils() {
    }

    public static String stripFormatting(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        return LEGACY_CODE.matcher(input).replaceAll("");
    }

    public static String cleanSkyBlockText(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String stripped = stripFormatting(input);
        stripped = PUA_OR_DECOR.matcher(stripped).replaceAll("");
        return MULTI_SPACE.matcher(stripped).replaceAll(" ").trim();
    }

    public static String stripLeadingSymbols(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        return NON_ASCII_PREFIX.matcher(input.trim()).replaceFirst("").trim();
    }

    public static String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 3 || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars - 1) + "…";
    }

    public static String capitalizeWords(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String[] parts = input.replace('_', ' ').toLowerCase().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
