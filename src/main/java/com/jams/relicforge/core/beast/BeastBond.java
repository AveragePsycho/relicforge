package com.jams.relicforge.core.beast;

import com.jams.relicforge.core.data.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A Bound Beast relic's bond with its beast (cornerstone 29), kept on its stack: trust (0-100), and today's tallies
 * (food eaten, kills while cloaked, whether you met it), counted per in-game day so they come back each morning.
 * Immutable.
 *
 * @param trust the bond; it lets you hold more tails without strain
 * @param day   the in-game day the tallies are for
 * @param fed   food it ate today
 * @param kills kills made cloaked today that it counted
 * @param met   you met it in the relic today
 */
public record BeastBond(double trust, long day, int fed, int kills, boolean met) {
    public static final BeastBond NEW = new BeastBond(0, -1, 0, 0, false);

    public BeastBond {
        trust = Math.max(0, Math.min(BeastSpec.TRUST_MAX, trust));
    }

    /** The bond as of {@code today}: yesterday's tallies cleared. */
    public BeastBond on(long today) {
        return today == day ? this : new BeastBond(trust, today, 0, 0, false);
    }

    public boolean hungry() {
        return fed < BeastSpec.FEEDS;
    }

    /** Fed once ({@code favourite} counts twice); a full beast takes nothing. */
    public BeastBond feed(boolean favourite, BeastSpec spec) {
        if (!hungry()) return this;
        return new BeastBond(trust + spec.trustGain(BeastSpec.FEED * (favourite ? 2 : 1)), day, fed + 1, kills, met);
    }

    /** A kill made cloaked: counted up to {@link BeastSpec#KILLS} a day. */
    public BeastBond kill(BeastSpec spec) {
        if (kills >= BeastSpec.KILLS) return this;
        return new BeastBond(trust + spec.trustGain(BeastSpec.KILL), day, fed, kills + 1, met);
    }

    /** The day's meeting, gaining {@code gain}. */
    public BeastBond meet(double gain, BeastSpec spec) {
        return new BeastBond(trust + spec.trustGain(gain), day, fed, kills, true);
    }

    /** It broke loose. */
    public BeastBond rampaged() {
        return new BeastBond(trust - BeastSpec.RAMPAGE_TRUST, day, fed, kills, met);
    }

    /** It fell fighting beside you. */
    public BeastBond fell() {
        return new BeastBond(trust - BeastSpec.RAMPAGE_TRUST / 2, day, fed, kills, met);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("trust", Math.round(trust * 100) / 100.0);
        m.put("day", day);
        m.put("fed", fed);
        m.put("kills", kills);
        m.put("met", met);
        return Json.write(m);
    }

    public static BeastBond fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            return new BeastBond(num(m, "trust"), (long) num(m, "day"), (int) num(m, "fed"), (int) num(m, "kills"), Boolean.TRUE.equals(m.get("met")));
        } catch (RuntimeException e) {
            return NEW;
        }
    }

    private static double num(Map<String, Object> m, String k) {
        return m.get(k) instanceof Number n ? n.doubleValue() : 0;
    }
}
