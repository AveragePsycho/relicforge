package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.PipeworkRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Pipework suite's entries (Withheld Index S3, behind the Blind Main), all on {@link Suite#PIPEWORK}'s origin:
 * <ul>
 *   <li>deliveries {@code plumb} (Rare, binds core.rite.PipeworkRite), {@code pneumatic} (a capsule shot through the
 *       ground that bursts up under where you aim) and {@code laid_line} (a shot that lays a pipe behind it; while the
 *       pipe stands, the next shot also sprays out of its far end)</li>
 *   <li>payloads {@code live_steam} (steam: a burn and a short blinding), {@code backflow} (its next blow comes back on it),
 *       {@code pressure_drop} (everything round it is sucked in, then it pops) and {@code lockout_tagout} (it can't use
 *       doors or blocks; a creature stands frozen)</li>
 *   <li>motifs {@code water_hammer} (a second hit of the relic just after the first slams and stuns) and
 *       {@code bleed_valve} (every fourth cast vents a scalding ring round you)</li>
 * </ul>
 */
public final class PipeworkEntries {
    private PipeworkEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.PIPEWORK.origin();
        pool.add(new AxisEntry(PipeworkRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", Rites.TAG + PipeworkRite.ID), Set.of(), Set.of(),
                List.of("Pipework", "Manifold", "Blind Main", "Plumbing")).withOrigin(o));
        pool.add(new AxisEntry("pneumatic", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area"), Set.of(), Set.of(),
                List.of("Pneumatic", "Capsule", "Tube Post")).withSettings(DeliverySpec.of("area", "eruption", "range", 22, "radius", 2, "cooldown", 3))
                .withOrigin(o));
        pool.add(new AxisEntry("laid_line", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Pipe Run", "Conduit Shot", "Laid Line")).withSettings(DeliverySpec.of("ray", "", "range", 20, "cooldown", 2.5, "targets", 1))
                .withOrigin(o));
        payload(pool, o, "live_steam", 4, Set.of("damage", "debuff"), fx("damage", "share", 0.35, "type", "steam"),
                fx("mob_effect", "effect", "minecraft:blindness", "seconds", 1.5, "amplifier", 0), fx("ignite", "seconds", 2));
        payload(pool, o, "backflow", 3, Set.of("defense"), fx("damage", "share", 0.15), fx("backflow", "seconds", 3));
        payload(pool, o, "pressure_drop", 3, Set.of("control", "damage"), fx("pressure_drop", "radius", 4, "share", 0.25));
        payload(pool, o, "lockout_tagout", 4, Set.of("control"), fx("damage", "share", 0.15), fx("lockout", "seconds", 2));
        motif(pool, o, "water_hammer", 4, Set.of(), NO_PULSE, new String[]{"of the Water Hammer", "of the Knocking Pipes"},
                MotifRule.of("hit", Map.of(), fx("water_hammer", "share", 0.4)));
        motif(pool, o, "bleed_valve", 4, Set.of(), NO_PULSE, new String[]{"of the Bleed Valve", "Vented"},
                MotifRule.of("cast", Map.of("every", 4), fx("area", "radius", 3, "effects", List.of(fx("damage", "share", 0.15, "type", "steam")))));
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
