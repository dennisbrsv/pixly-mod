package dev.pixly.parser;

import dev.pixly.core.util.NumberFormatter;
import dev.pixly.core.util.TextUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Hypixel SkyBlock action bar messages for HP, Defense, Mana, Overflow,
 * Secrets, Drill Fuel, Skill XP gains, and Rift Time.
 */
public final class ActionBarParser {
    private static final Pattern HEALTH_PATTERN = Pattern.compile("([\\d,]+)/([\\d,]+)❤");
    private static final Pattern DEFENSE_PATTERN = Pattern.compile("([\\d,]+)\\s*❈\\s*Defense", Pattern.CASE_INSENSITIVE);
    private static final Pattern MANA_PATTERN = Pattern.compile("([\\d,]+)/([\\d,]+)✎\\s*Mana", Pattern.CASE_INSENSITIVE);
    private static final Pattern OVERFLOW_PATTERN = Pattern.compile("([\\d,]+)ʬ");
    private static final Pattern SECRETS_PATTERN = Pattern.compile("(\\d+)/(\\d+)\\s*Secrets", Pattern.CASE_INSENSITIVE);
    private static final Pattern DRILL_FUEL_PATTERN = Pattern.compile("([\\d,]+[kKmM]?)/([\\d,]+[kKmM]?)\\s*Fuel", Pattern.CASE_INSENSITIVE);
    private static final Pattern SKILL_XP_PATTERN = Pattern.compile("(\\+[\\d,.]+\\s+[A-Za-z]+\\s*\\([^)]+\\))");
    private static final Pattern RIFT_TIME_PATTERN = Pattern.compile("(\\d+[ms]\\s*\\d*s?)\\s*ф");

    private volatile ActionBarSnapshot latest = ActionBarSnapshot.EMPTY;

    public ActionBarSnapshot latest() {
        return latest;
    }

    public void setSnapshot(ActionBarSnapshot snapshot) {
        this.latest = snapshot == null ? ActionBarSnapshot.EMPTY : snapshot;
    }

    public void reset() {
        this.latest = ActionBarSnapshot.EMPTY;
    }

    public ActionBarSnapshot parse(String rawText) {
        String clean = TextUtils.cleanSkyBlockText(rawText);
        if (clean.isEmpty()) {
            return latest;
        }
        ActionBarSnapshot prev = this.latest;
        double hp = prev.health();
        double maxHp = prev.maxHealth();
        double def = prev.defense();
        double mana = prev.mana();
        double maxMana = prev.maxMana();
        double overflow = prev.overflowMana();
        int secretsFound = prev.secretsFound();
        int secretsTotal = prev.secretsTotal();
        double fuel = prev.drillFuel();
        double maxFuel = prev.maxDrillFuel();
        String skillGain = "";
        String riftTime = prev.riftTime();

        Matcher hm = HEALTH_PATTERN.matcher(clean);
        if (hm.find()) {
            hp = NumberFormatter.parseCompact(hm.group(1), hp);
            maxHp = NumberFormatter.parseCompact(hm.group(2), maxHp);
        }
        Matcher dm = DEFENSE_PATTERN.matcher(clean);
        if (dm.find()) {
            def = NumberFormatter.parseCompact(dm.group(1), def);
        }
        Matcher mm = MANA_PATTERN.matcher(clean);
        if (mm.find()) {
            mana = NumberFormatter.parseCompact(mm.group(1), mana);
            maxMana = NumberFormatter.parseCompact(mm.group(2), maxMana);
        }
        Matcher om = OVERFLOW_PATTERN.matcher(clean);
        if (om.find()) {
            overflow = NumberFormatter.parseCompact(om.group(1), overflow);
        }
        Matcher sm = SECRETS_PATTERN.matcher(clean);
        if (sm.find()) {
            secretsFound = Integer.parseInt(sm.group(1));
            secretsTotal = Integer.parseInt(sm.group(2));
        }
        Matcher fm = DRILL_FUEL_PATTERN.matcher(clean);
        if (fm.find()) {
            fuel = NumberFormatter.parseCompact(fm.group(1), fuel);
            maxFuel = NumberFormatter.parseCompact(fm.group(2), maxFuel);
        }
        Matcher skm = SKILL_XP_PATTERN.matcher(clean);
        if (skm.find()) {
            skillGain = skm.group(1).trim();
        }
        Matcher rtm = RIFT_TIME_PATTERN.matcher(clean);
        if (rtm.find()) {
            riftTime = rtm.group(1).trim();
        }

        ActionBarSnapshot snapshot = new ActionBarSnapshot(
                clean, hp, maxHp, def, mana, maxMana, overflow,
                secretsFound, secretsTotal, fuel, maxFuel, skillGain, riftTime,
                System.currentTimeMillis()
        );
        this.latest = snapshot;
        return snapshot;
    }
}
