package com.jams.relicforge.core.stats;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What each attribute point gives. Every point is felt (about 1.5% of its headline stat, or a few
 * points of a pool); percentage stats ease off towards their caps ({@link Stats#effective}).
 *
 * <p>rf383: Mana and Stamina start small (a 20 pool, slow regen) and grow with levels: Intellect and Might
 * add 4 to the pools a point, Spirit and Vitality +15% regen a point. About 20 points in each (a level-30 build)
 * brings a player to roughly the old innate 100 pool and 3 / 8 a second.
 */
public final class StatRules {
    private StatRules() {}

    /** A player's Mana and Stamina with no points behind them: max, and regen a second (rf383; was 100, 3 and 100, 8). */
    public static final double BASE_MAX_MANA = 20, BASE_MANA_REGEN = 0.6;
    public static final double BASE_MAX_STAMINA = 20, BASE_STAMINA_REGEN = 1.6;
    /** What each point adds: flat to the pools, +x of base to the regen. */
    public static final double POOL_PER_POINT = 4, REGEN_PER_POINT = 0.15;

    /** One stat an attribute feeds, and how much per point. */
    public record Feed(String stat, double perPoint) {}

    public static final Map<Attribute, List<Feed>> FEEDS = new EnumMap<>(Attribute.class);
    static {
        FEEDS.put(Attribute.MIGHT, List.of(
                new Feed(Stats.MELEE_DAMAGE, 0.015), new Feed(Stats.MAX_STAMINA, POOL_PER_POINT), new Feed(Stats.PHYSICAL_POWER, 0.015)));
        FEEDS.put(Attribute.FINESSE, List.of(
                new Feed(Stats.ATTACK_SPEED, 0.01), new Feed(Stats.CRIT_CHANCE, 0.004), new Feed(Stats.COOLDOWN_RECOVERY, 0.005),
                new Feed(Stats.MOVE_SPEED, 0.002)));
        FEEDS.put(Attribute.VITALITY, List.of(
                new Feed(Stats.TOUGHNESS, 0.02), new Feed(Stats.HEALTH_REGEN, 0.005), new Feed(Stats.STAMINA_REGEN, REGEN_PER_POINT)));
        FEEDS.put(Attribute.INTELLECT, List.of(
                new Feed(Stats.ELEMENT_POWER, 0.015), new Feed(Stats.MAX_MANA, POOL_PER_POINT)));
        FEEDS.put(Attribute.SPIRIT, List.of(
                new Feed(Stats.MANA_REGEN, REGEN_PER_POINT), new Feed(Stats.HEALING_POWER, 0.015), new Feed(Stats.REACTIVE_RECOVERY, 0.005),
                new Feed(Stats.BOON_EFFICIENCY, 0.005)));
        FEEDS.put(Attribute.RESOLVE, List.of(
                new Feed(Stats.STATUS_RESIST, 0.01), new Feed(Stats.RESISTANCE, 0.0075), new Feed(Stats.ARMOR, 0.15),
                new Feed(Stats.KNOCKBACK_RES, 0.003)));
    }

    /** What these attribute values add to each derived stat (raw, before caps). */
    public static Map<String, Double> fromAttributes(Map<Attribute, Double> attributes) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Attribute a : Attribute.values()) {
            double points = attributes.getOrDefault(a, 0.0);
            if (points == 0) continue;
            for (Feed f : FEEDS.get(a)) out.merge(f.stat(), points * f.perPoint(), Double::sum);
        }
        return out;
    }

    /** Which attribute feeds a stat, and by how much per point, if any. */
    public static Feed feedOf(Attribute a, String stat) {
        for (Feed f : FEEDS.get(a)) if (f.stat().equals(stat)) return f;
        return null;
    }
}
