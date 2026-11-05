package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.RiggingRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Rigging suite's entries (Withheld Index S1, behind the Dome Footing), all on {@link Suite#RIGGING}'s origin:
 * <ul>
 *   <li>deliveries {@code rigging} (Rare, binds core.rite.RiggingRite), {@code flyline} (a line drops onto where you aim,
 *       from straight above, and snatches what's there up off its feet) and {@code sandbag} (a weight falls onto it,
 *       harder the higher the sky or roof over it)</li>
 *   <li>payloads {@code hoist} (yanked up and left hanging), {@code tangle} (legs wrapped: slow, no jumping),
 *       {@code flown_out} (hauled sideways along an overhead track) and {@code dead_weight} (falls fast and hard, can't
 *       be knocked up)</li>
 *   <li>motifs {@code counterweight} (what the cast moves, you move half as far the other way) and {@code from_the_grid}
 *       (under a roof, casts come down from above, harder)</li>
 * </ul>
 */
public final class RiggingEntries {
    private RiggingEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.RIGGING.origin();
        pool.add(new AxisEntry(RiggingRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", Rites.TAG + RiggingRite.ID), Set.of(), Set.of(),
                List.of("Fly Loft", "Rigging", "Pin Rail", "Grid")).withOrigin(o));
        pool.add(new AxisEntry("flyline", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area"), Set.of(), Set.of(),
                List.of("Flyline", "Drop Line", "Lift Line")).withSettings(DeliverySpec.of("area", "flyline", "range", 20, "radius", 1.5, "cooldown", 2.5))
                .withOrigin(o));
        pool.add(new AxisEntry("sandbag", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area"), Set.of(), Set.of(),
                List.of("Sandbag", "Counterweight", "Dead Drop")).withSettings(DeliverySpec.of("area", "sandbag", "range", 18, "radius", 2, "cooldown", 4))
                .withOrigin(o));
        payload(pool, o, "hoist", 4, Set.of("control"), fx("damage", "share", 0.2), fx("hoist", "height", RiggingRules.HOIST_HEIGHT, "seconds", 2));
        payload(pool, o, "tangle", 4, Set.of("control", "debuff"), fx("damage", "share", 0.15), fx("tangle", "seconds", 4));
        payload(pool, o, "flown_out", 3, Set.of("control", "mobility"), fx("damage", "share", 0.2), fx("flown_out", "distance", RiggingRules.FLOWN_DISTANCE));
        payload(pool, o, "dead_weight", 4, Set.of("control", "debuff"), fx("damage", "share", 0.2), fx("dead_weight", "seconds", 5));
        motif(pool, o, "counterweight", 4, Set.of(), NO_PULSE, new String[]{"of the Counterweight", "of Equal Weight"},
                MotifRule.of("hit", Map.of(), fx("counterweight", "share", RiggingRules.COUNTER_SHARE)), MotifRule.of("cast", Map.of(), fx("power", "multiplier", 1.1)));
        motif(pool, o, "from_the_grid", 4, Set.of(), NO_PULSE, new String[]{"from the Grid", "of the Fly Loft"},
                MotifRule.of("cast", Map.of("world", "!open_sky"), fx("power", "multiplier", 1.3)),
                MotifRule.of("hit", ordered("world", "!open_sky", "chance", 0.3), fx("hoist", "height", 3, "seconds", 1)));
    }

    private static void payload(AxisPool p, String o, String id, int w, Set<String> provides, EffectSpec... effects) {
        p.add(new AxisEntry(id, AxisType.PAYLOAD, w, Rarity.COMMON, provides, Set.of(), ON_TARGET, List.of(), List.of(effects),
                List.of(), "").withOrigin(o));
    }

    private static void motif(AxisPool p, String o, String id, int w, Set<String> requiresAny, Set<String> excludes, String[] phrases,
                              MotifRule... rules) {
        p.add(new AxisEntry(id, AxisType.MOTIF, w, Rarity.COMMON, Set.of(), requiresAny, excludes, List.of(phrases), List.of(),
                List.of(rules), "").withOrigin(o));
    }

    private static EffectSpec fx(String type, Object... params) {
        return EffectSpec.of(type, params);
    }

    /** Conditions in a fixed order (a two-entry Map.of iterates in a different order each run, so the export drifted). */
    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
}
