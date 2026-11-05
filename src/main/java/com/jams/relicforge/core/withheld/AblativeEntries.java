package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.AblativeRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ablative suite's entries (Withheld Index S6, behind the Decommissioned Line), all on {@link Suite#ABLATIVE}'s
 * origin:
 * <ul>
 *   <li>deliveries {@code ablative} (Rare, binds core.rite.AblativeRite), {@code spall} (a short cone of shrapnel) and
 *       {@code rivet_gun} (fast rivets that pin what they hit to a wall if one's near)</li>
 *   <li>payloads {@code riveted} (pinned to the block behind it), {@code stripped} (armour off, stacking) and
 *       {@code scrap} (it sheds a plate: stock for an Ablative bearer)</li>
 *   <li>motifs {@code strip_for_parts} (kills give plating stock; the design's {@code salvage} is taken) and
 *       {@code last_plate} (with one plate left, its hits land twice)</li>
 * </ul>
 */
public final class AblativeEntries {
    private AblativeEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.ABLATIVE.origin();
        pool.add(new AxisEntry(AblativeRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "defense", Rites.TAG + AblativeRite.ID), Set.of(), Set.of(),
                List.of("Ablative", "Plating", "Bulkhead", "the Line")).withOrigin(o));
        pool.add(new AxisEntry("spall", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area"), Set.of(), Set.of(),
                List.of("Spall", "Shrapnel", "Flak")).withSettings(DeliverySpec.of("cone", "", "range", 7, "cooldown", 2))
                .withOrigin(o));
        pool.add(new AxisEntry("rivet_gun", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Rivet Gun", "Rivets", "Riveter")).withSettings(DeliverySpec.of("ray", "", "range", 20, "cooldown", 0.8, "targets", 1))
                .withOrigin(o));
        payload(pool, o, "riveted", 4, Set.of("control"), fx("damage", "share", 0.2), fx("rivet", "seconds", 2));
        payload(pool, o, "stripped", 4, Set.of("debuff"), fx("damage", "share", 0.2), fx("strip", "seconds", 6));
        payload(pool, o, "scrap", 3, Set.of("damage"), fx("damage", "share", 0.25), fx("scrap_plate"));
        motif(pool, o, "strip_for_parts", 4, Set.of(), NO_PULSE, new String[]{"Stripped for Parts", "of the Breaker's Yard"},
                MotifRule.of("kill", Map.of(), fx("scrap_plate")));
        motif(pool, o, "last_plate", 3, Set.of(), NO_PULSE, new String[]{"of the Last Plate", "Down to the Frame"},
                MotifRule.of("hit", Map.of(), fx("last_plate", "share", 0.5)));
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
