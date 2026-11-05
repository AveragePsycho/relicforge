package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.ConfiscationRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Confiscation suite's entries (Withheld Index S2, behind the Renovation), all on {@link Suite#CONFISCATION}'s origin:
 * <ul>
 *   <li>deliveries {@code confiscate} (Rare, binds core.rite.ConfiscationRite), {@code pat_down} (a sweep in front that
 *       takes one thing off each it touches) and {@code claim_ticket} (a ticket stuck on the first thing down the line:
 *       when it dies or gets far off, its thing comes to you)</li>
 *   <li>payloads {@code impound} (its held item locked away a while), {@code void_warranty} (its armour counts half),
 *       {@code dispossess} (its best effect moves to you) and {@code out_of_service} (no special: no fuse, no draw, no
 *       part move, no casting)</li>
 *   <li>motifs {@code finders_keepers} (a kill drops what it held) and {@code unattended} (a hit on something not looking
 *       at you takes one thing too)</li>
 * </ul>
 * (The design's {@code out_of_order} is a Lobby motif already, so its payload is {@code out_of_service}.)
 */
public final class ConfiscationEntries {
    private ConfiscationEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.CONFISCATION.origin();
        pool.add(new AxisEntry(ConfiscationRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", Rites.TAG + ConfiscationRite.ID), Set.of(), Set.of(),
                List.of("Lost Property", "Confiscation", "Docket", "Pound")).withOrigin(o));
        pool.add(new AxisEntry("pat_down", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("melee"), Set.of(), Set.of(),
                List.of("Pat-Down", "Frisk", "Search")).withSettings(DeliverySpec.of("arc", "swing", "radius", 3.5, "cooldown", 2)).withOrigin(o));
        pool.add(new AxisEntry("claim_ticket", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Claim Ticket", "Ticket", "Stub")).withSettings(DeliverySpec.of("ray", "", "range", 24, "cooldown", 3, "targets", 1)).withOrigin(o));
        payload(pool, o, "impound", 4, Set.of("control"), fx("damage", "share", 0.2), fx("impound", "seconds", ConfiscationRules.IMPOUND_TICKS / 20.0));
        payload(pool, o, "void_warranty", 4, Set.of("debuff"), fx("damage", "share", 0.2),
                fx("attribute", "attribute", "minecraft:generic.armor", "amount", -0.5, "operation", "multiply_total", "seconds", 6));
        payload(pool, o, "dispossess", 3, Set.of("debuff", "support"), fx("damage", "share", 0.2), fx("dispossess"));
        payload(pool, o, "out_of_service", 4, Set.of("control"), fx("damage", "share", 0.2), fx("silence", "seconds", 4), fx("disarm", "seconds", 4),
                fx("out_of_service", "seconds", 4));
        motif(pool, o, "finders_keepers", 4, Set.of(), NO_PULSE, new String[]{"Finders Keepers", "of Lost Property"},
                MotifRule.of("kill", Map.of(), fx("finders_keepers")));
        motif(pool, o, "unattended", 4, Set.of(), NO_PULSE, new String[]{"Unattended", "of the Unattended Bag"},
                MotifRule.of("hit", Map.of(), fx("unattended")));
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
