package dev.pixly.parser;

import dev.pixly.core.util.TextUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses tab list entries, packet-captured header/footer, and modern Hypixel SkyBlock tab widgets.
 */
public final class TabListParser {
    private static final Set<String> KNOWN_WIDGETS = Set.of(
            "Skills", "Stats", "Event", "Events", "Commissions", "Forges", "Powders",
            "Profile", "Server", "Area", "Pet", "Garden", "Composter", "Visitors",
            "Dungeon", "Party", "Election", "Timers", "Effects", "Bestiary", "Info",
            "Crystal Hollows", "Dwarven Mines", "Mineshaft", "Glacite", "Slayer",
            "Active Effects", "Cookie Buff", "God Potion", "Fire Sale", "Jacob's Contest",
            "Trapper", "Bingo", "Essence", "Motes", "Rift", "Mayor", "Minions", "Bank",
            "Interest", "Upgrades", "Collection", "Pests", "Plot", "Bazaar", "Auction"
    );
    private static final Pattern PROFILE_PATTERN = Pattern.compile("Profile:\\s*([A-Za-z0-9_]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SERVER_PATTERN = Pattern.compile("Server:\\s*([A-Za-z0-9_-]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AREA_PATTERN = Pattern.compile("Area:\\s*(.+)", Pattern.CASE_INSENSITIVE);

    private volatile String lastHeader = "";
    private volatile String lastFooter = "";

    public void updateHeaderFooter(Component header, Component footer) {
        if (header != null) {
            this.lastHeader = TextUtils.cleanSkyBlockText(header.getString());
        }
        if (footer != null) {
            this.lastFooter = TextUtils.cleanSkyBlockText(footer.getString());
        }
    }

    public void reset() {
        this.lastHeader = "";
        this.lastFooter = "";
    }

    public TabListSnapshot parse(Minecraft client) {
        if (client == null || client.getConnection() == null) {
            return TabListSnapshot.EMPTY;
        }
        ClientPacketListener conn = client.getConnection();
        List<PlayerInfo> infos = new ArrayList<>(conn.getListedOnlinePlayers());
        infos.sort(Comparator.comparing(info -> info.getProfile().name(), String.CASE_INSENSITIVE_ORDER));

        List<TabListSnapshot.TabEntry> entries = new ArrayList<>(infos.size());
        Map<String, List<String>> rawWidgets = new LinkedHashMap<>();
        String currentWidget = null;
        String profileName = "";
        String serverId = "";
        String area = "";

        for (PlayerInfo info : infos) {
            Component display = info.getTabListDisplayName();
            String raw = display != null ? display.getString() : info.getProfile().name();
            String clean = TextUtils.cleanSkyBlockText(raw);
            String teamName = info.getTeam() != null ? info.getTeam().getName() : "";

            entries.add(new TabListSnapshot.TabEntry(
                    info.getProfile().id().toString(),
                    info.getProfile().name(),
                    raw,
                    clean,
                    info.getLatency(),
                    teamName
            ));

            if (clean.isEmpty()) {
                continue;
            }
            Matcher pm = PROFILE_PATTERN.matcher(clean);
            if (pm.find() && profileName.isEmpty()) {
                profileName = pm.group(1);
            }
            Matcher sm = SERVER_PATTERN.matcher(clean);
            if (sm.find() && serverId.isEmpty()) {
                serverId = sm.group(1);
            }
            Matcher am = AREA_PATTERN.matcher(clean);
            if (am.find() && area.isEmpty()) {
                area = am.group(1).trim();
            }

            // Detect Hypixel SkyBlock tablist section headers (e.g. "Skills: Farming 60", "Commissions:")
            if (isWidgetHeader(clean)) {
                int colon = clean.indexOf(':');
                String title = clean.substring(0, colon).trim();
                currentWidget = title;
                List<String> lines = rawWidgets.computeIfAbsent(title, k -> new ArrayList<>());
                String rest = clean.substring(colon + 1).trim();
                if (!rest.isEmpty()) {
                    lines.add(rest);
                }
            } else if (currentWidget != null) {
                rawWidgets.get(currentWidget).add(clean);
            }
        }

        Map<String, TabListSnapshot.TabWidget> widgets = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : rawWidgets.entrySet()) {
            Map<String, String> kv = new LinkedHashMap<>();
            for (String line : e.getValue()) {
                int colon = line.indexOf(':');
                if (colon > 0 && colon < line.length() - 1) {
                    kv.putIfAbsent(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
                }
            }
            widgets.put(e.getKey(), new TabListSnapshot.TabWidget(
                    e.getKey(),
                    List.copyOf(e.getValue()),
                    Map.copyOf(kv)
            ));
        }

        return new TabListSnapshot(
                lastHeader,
                lastFooter,
                List.copyOf(entries),
                Map.copyOf(widgets),
                profileName,
                serverId,
                area,
                infos.size(),
                System.currentTimeMillis()
        );
    }

    private static boolean isWidgetHeader(String clean) {
        int colon = clean.indexOf(':');
        if (colon <= 0) {
            return false;
        }
        String candidate = clean.substring(0, colon).trim();
        if (KNOWN_WIDGETS.contains(candidate)) {
            return true;
        }
        // Heuristic for Hypixel custom widgets ending cleanly with ":" and short title
        return colon == clean.length() - 1 && candidate.length() >= 3 && candidate.length() <= 22;
    }
}
