package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.BallastRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ballast suite's entries (Withheld Index S5, behind the Bathysphere), all on {@link Suite#BALLAST}'s origin:
 * <ul>
 *   <li>deliveries {@code ballast} (Rare, binds core.rite.BallastRite), {@code air_bubble} (a slow bubble that carries
 *       what it hits up and pops at height) and {@code depth_charge} (a canister that sinks into the ground where you
 *       aim, then bursts up, throwing what's over it)</li>
 *   <li>payloads {@code sink} (Heavy a while: no jumping, fliers come down), {@code buoy} (Light: it floats up and
 *       drifts), {@code the_bends} (it's hurt for every block it moves) and {@code overburden} (more for every solid
 *       block over it; the design's {@code crush} is a motif)</li>
 *   <li>motifs {@code sea_legs} (wet, casts give some of their cost back) and {@code fathoms} (stronger the deeper you
 *       are; the design's {@code deep} is taken)</li>
 * </ul>
 */
public final class BallastEntries {
    private BallastEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.BALLAST.origin();
        pool.add(new AxisEntry(BallastRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", Rites.TAG + BallastRite.ID), Set.of(), Set.of(),
                List.of("Ballast", "Trim Tanks", "Bathysphere", "Sounding Line")).withOrigin(o));
        pool.add(new AxisEntry("air_bubble", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Air Bubble", "Rising Bell", "Bladder")).withSettings(DeliverySpec.of("ray", "", "range", 18, "cooldown", 3, "targets", 1))
                .withOrigin(o));
        pool.add(new AxisEntry("depth_charge", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area"), Set.of(), Set.of(),
                List.of("Depth Charge", "Canister", "Sounding Charge")).withSettings(DeliverySpec.of("area", "eruption", "range", 16, "radius", 3, "cooldown", 4))
                .withOrigin(o));
        payload(pool, o, "sink", 4, Set.of("control", "debuff"), fx("damage", "share", 0.15), fx("heavy", "seconds", 5));
        payload(pool, o, "buoy", 4, Set.of("control"), fx("damage", "share", 0.1), fx("buoy", "height", 4));
        payload(pool, o, "the_bends", 3, Set.of("damage", "debuff"), fx("damage", "share", 0.1), fx("the_bends", "seconds", 4, "share", 0.3));
        payload(pool, o, "overburden", 4, Set.of("damage"), fx("damage", "share", 0.15), fx("overburden", "share", 0.6));
        motif(pool, o, "sea_legs", 4, Set.of(), NO_PULSE, new String[]{"of Sea Legs", "Seaworthy"},
                MotifRule.of("cast", Map.of("self", "wet"), fx("refund", "share", 0.3)));
        motif(pool, o, "fathoms", 4, Set.of(), NO_PULSE, new String[]{"of the Fathoms", "Deep-Sounded"},
                MotifRule.of("cast", Map.of("y_below", 40), fx("power", "multiplier", 1.15)),
                MotifRule.of("cast", Map.of("y_below", 0), fx("power", "multiplier", 1.2)));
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
}
