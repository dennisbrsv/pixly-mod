package dev.pixly.core.util;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Formatting and parsing helpers for SkyBlock numbers (K/M/B/T), durations, and Roman numerals.
 */
public final class NumberFormatter {
    private static final Pattern COMPACT_NUMBER =
            Pattern.compile("(?i)(-?\\d+(?:[.,]\\d+)?)\\s*([kmbt])?");
    private static final NumberFormat INTEGER_FORMAT = NumberFormat.getIntegerInstance(Locale.US);

    private NumberFormatter() {
    }

    public static String formatCompact(double value) {
        double abs = Math.abs(value);
        String sign = value < 0 ? "-" : "";
        if (abs >= 1_000_000_000_000.0) {
            return sign + trim(abs / 1_000_000_000_000.0) + "T";
        }
        if (abs >= 1_000_000_000.0) {
            return sign + trim(abs / 1_000_000_000.0) + "B";
        }
        if (abs >= 1_000_000.0) {
            return sign + trim(abs / 1_000_000.0) + "M";
        }
        if (abs >= 1_000.0) {
            return sign + trim(abs / 1_000.0) + "K";
        }
        return sign + (abs == Math.rint(abs) ? Long.toString((long) abs) : trim(abs));
    }

    public static String formatCommas(long value) {
        synchronized (INTEGER_FORMAT) {
            return INTEGER_FORMAT.format(value);
        }
    }

    public static String formatCommas(double value) {
        return formatCommas(Math.round(value));
    }

    public static double parseCompact(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.replace(",", "").trim();
        Matcher m = COMPACT_NUMBER.matcher(normalized);
        if (!m.find()) {
            return fallback;
        }
        try {
            double num = Double.parseDouble(m.group(1));
            String suffix = m.group(2);
            if (suffix != null) {
                num *= switch (suffix.toLowerCase(Locale.ROOT)) {
                    case "k" -> 1_000.0;
                    case "m" -> 1_000_000.0;
                    case "b" -> 1_000_000_000.0;
                    case "t" -> 1_000_000_000_000.0;
                    default -> 1.0;
                };
            }
            return num;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static String formatDurationShort(long seconds) {
        if (seconds < 0) {
            seconds = 0;
        }
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) {
            return h + "h " + m + "m";
        }
        if (m > 0) {
            return m + "m " + s + "s";
        }
        return s + "s";
    }

    /**
     * Parses Hypixel compact duration strings like {@code "14m 32s"}, {@code "06m 10s"}, {@code "45s"}, or {@code "1h 5m"}.
     */
    public static int parseDurationSeconds(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        int total = 0;
        Matcher hm = Pattern.compile("(\\d+)h").matcher(raw);
        if (hm.find()) total += Integer.parseInt(hm.group(1)) * 3600;
        Matcher mm = Pattern.compile("(\\d+)m").matcher(raw);
        if (mm.find()) total += Integer.parseInt(mm.group(1)) * 60;
        Matcher sm = Pattern.compile("(\\d+)s").matcher(raw);
        if (sm.find()) total += Integer.parseInt(sm.group(1));
        return total;
    }

    public static int parseRoman(String roman) {
        if (roman == null || roman.isBlank()) {
            return 0;
        }
        int total = 0;
        int prev = 0;
        String upper = roman.trim().toUpperCase(Locale.ROOT);
        for (int i = upper.length() - 1; i >= 0; i--) {
            int val = switch (upper.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                case 'L' -> 50;
                case 'C' -> 100;
                case 'D' -> 500;
                case 'M' -> 1000;
                default -> 0;
            };
            if (val == 0) {
                return 0;
            }
            total += val < prev ? -val : val;
            prev = val;
        }
        return total;
    }

    private static String trim(double value) {
        if (value >= 100) {
            return String.format(Locale.US, "%.0f", value);
        }
        if (value >= 10) {
            return String.format(Locale.US, "%.1f", value).replaceAll("\\.0$", "");
        }
        return String.format(Locale.US, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
