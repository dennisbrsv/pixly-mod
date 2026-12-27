package dev.pixly.parser;

import dev.pixly.core.util.NumberFormatter;
import dev.pixly.core.util.TextUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the active sidebar scoreboard into clean ordered lines and structured SkyBlock fields.
 */
public final class ScoreboardParser {
    private static final Pattern SERVER_CODE = Pattern.compile("\\b([mM]ini\\w+|[mM]\\d+[A-Za-z]+|[sS]\\d+|[lL]\\d+[A-Za-z]*)\\b");
    private static final Pattern DATE_PATTERN = Pattern.compile("(?:Early |Late )?(?:Spring|Summer|Autumn|Winter) \\d+(?:st|nd|rd|th)");
    private static final Pattern TIME_PATTERN = Pattern.compile("\\d{1,2}:\\d{2}(?:am|pm)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PURSE_PATTERN = Pattern.compile("(?:Purse|Piggy):\\s*([\\d,]+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BITS_PATTERN = Pattern.compile("Bits:\\s*([\\d,]+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MOTES_PATTERN = Pattern.compile("Motes:\\s*([\\d,]+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COPPER_PATTERN = Pattern.compile("Copper:\\s*([\\d,]+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DUNGEON_FLOOR = Pattern.compile("The Catacombs\\s*\\(([MF]\\d+)\\)");
    private static final Pattern DUNGEON_TIME = Pattern.compile("Time Elapsed:\\s*([\\dhms:]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SLAYER_PROGRESS = Pattern.compile("(\\d+(?:\\.\\d+)?[kKmMbB]?/\\d+(?:\\.\\d+)?[kKmMbB]?\\s*(?:Kills|Combat XP)|Slay the boss!|Boss slain!)", Pattern.CASE_INSENSITIVE);

    public ScoreboardSnapshot parse(Minecraft client) {
        if (client == null || client.level == null) {
            return ScoreboardSnapshot.EMPTY;
        }
        Scoreboard scoreboard = client.level.getScoreboard();
        Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) {
            return ScoreboardSnapshot.EMPTY;
        }

        String title = TextUtils.cleanSkyBlockText(sidebar.getDisplayName().getString());
        List<PlayerScoreEntry> entries = new ArrayList<>(scoreboard.listPlayerScores(sidebar));
        entries.removeIf(e -> e.isHidden());
        entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed()
                .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));

        List<String> rawLines = new ArrayList<>(entries.size());
        List<String> cleanLines = new ArrayList<>(entries.size());
        for (PlayerScoreEntry entry : entries) {
            PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
            Component formatted = PlayerTeam.formatNameForTeam(team, Component.literal(entry.owner()));
            String raw = formatted.getString();
            String clean = TextUtils.cleanSkyBlockText(raw);
            if (!clean.isEmpty()) {
                rawLines.add(raw);
                cleanLines.add(clean);
            }
        }

        String upperTitle = title.toUpperCase(Locale.ROOT);
        boolean skyBlock = upperTitle.contains("SKYBLOCK") || upperTitle.contains("SKIBLOCK");
        String date = "";
        String time = "";
        String serverCode = "";
        String area = "";
        boolean inRift = false;
        double purse = 0;
        double bits = 0;
        double motes = 0;
        double copper = 0;
        String slayerBoss = "";
        String slayerProgress = "";
        String dungeonFloor = "";
        String dungeonTime = "";
        Map<String, String> extras = new LinkedHashMap<>();

        boolean expectSlayerBoss = false;
        for (String line : cleanLines) {
            Matcher dm = DATE_PATTERN.matcher(line);
            if (dm.find() && date.isEmpty()) {
                date = dm.group();
            }
            Matcher tm = TIME_PATTERN.matcher(line);
            if (tm.find() && time.isEmpty()) {
                time = tm.group();
            }
            Matcher sm = SERVER_CODE.matcher(line);
            if (sm.find() && serverCode.isEmpty() && !line.contains(":")) {
                serverCode = sm.group(1);
            }
            if (line.contains("⏣") || line.contains("ф")) {
                inRift = line.contains("ф");
                area = line.replace("⏣", "").replace("ф", "").trim();
            }
            Matcher pm = PURSE_PATTERN.matcher(line);
            if (pm.find()) {
                purse = NumberFormatter.parseCompact(pm.group(1), purse);
            }
            Matcher bm = BITS_PATTERN.matcher(line);
            if (bm.find()) {
                bits = NumberFormatter.parseCompact(bm.group(1), bits);
            }
            Matcher mm = MOTES_PATTERN.matcher(line);
            if (mm.find()) {
                motes = NumberFormatter.parseCompact(mm.group(1), motes);
            }
            Matcher cm = COPPER_PATTERN.matcher(line);
            if (cm.find()) {
                copper = NumberFormatter.parseCompact(cm.group(1), copper);
            }
            Matcher df = DUNGEON_FLOOR.matcher(line);
            if (df.find()) {
                dungeonFloor = df.group(1);
            }
            Matcher dt = DUNGEON_TIME.matcher(line);
            if (dt.find()) {
                dungeonTime = dt.group(1);
            }
            if (line.equalsIgnoreCase("Slayer Quest")) {
                expectSlayerBoss = true;
                continue;
            }
            if (expectSlayerBoss && slayerBoss.isEmpty()) {
                slayerBoss = line;
                expectSlayerBoss = false;
                continue;
            }
            Matcher sp = SLAYER_PROGRESS.matcher(line);
            if (sp.find()) {
                slayerProgress = sp.group(1);
            }
            int colon = line.indexOf(':');
            if (colon > 0 && colon < line.length() - 1) {
                String k = line.substring(0, colon).trim();
                String v = line.substring(colon + 1).trim();
                if (k.length() <= 24 && !v.isEmpty()) {
                    extras.putIfAbsent(k, v);
                }
            }
        }

        return new ScoreboardSnapshot(
                title,
                List.copyOf(rawLines),
                List.copyOf(cleanLines),
                skyBlock,
                date,
                time,
                serverCode,
                area,
                inRift,
                purse,
                bits,
                motes,
                copper,
                slayerBoss,
                slayerProgress,
                dungeonFloor,
                dungeonTime,
                Map.copyOf(extras),
                System.currentTimeMillis()
        );
    }
}
