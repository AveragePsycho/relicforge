package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.CradleRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Cat's Cradle suite's entries (Withheld Index S4, behind the Unwoven Knot), all on {@link Suite#CRADLE}'s origin:
 * <ul>
 *   <li>deliveries {@code cradle} (Rare, binds core.rite.CradleRite), {@code guy_line} (one cast plants a post, the
 *       next another; for a while the line between them lands the relic on whatever crosses it) and
 *       {@code strand_shot} (a bolt trailing a strand that ties what it hits to the nearest block)</li>
 *   <li>payloads {@code thrum} (a stun that spreads to whatever touches it), {@code tension} (it and the nearest other
 *       foe are pulled together and slammed), {@code unravel} (its boons come off one a second) and {@code tied_off}
 *       (it can't get far from where it was hit; the design's {@code knotted} is a deed)</li>
 *   <li>motifs {@code drawn_string} (more the farther the target, like a drawn string; the design's {@code taut} is
 *       taken) and {@code resonant_span} (a hit on one foe echoes on every foe the relic hit in the last 3 s)</li>
 * </ul>
 */
public final class CradleEntries {
    private CradleEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.CRADLE.origin();
        pool.add(new AxisEntry(CradleRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", Rites.TAG + CradleRite.ID), Set.of(), Set.of(),
                List.of("Cat's Cradle", "Cradle", "Loom", "String Figure")).withOrigin(o));
        pool.add(new AxisEntry("guy_line", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("area"), Set.of(), Set.of(),
                List.of("Guy Line", "Tripline", "Stay Wire")).withSettings(DeliverySpec.of("area", "guy_post", "range", 20, "radius", 1, "cooldown", 1.5))
                .withOrigin(o));
        pool.add(new AxisEntry("strand_shot", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Strand Shot", "Tether Bolt", "Loose End")).withSettings(DeliverySpec.of("ray", "", "range", 22, "cooldown", 2, "targets", 1))
                .withOrigin(o));
        payload(pool, o, "thrum", 4, Set.of("control"), fx("damage", "share", 0.15), fx("thrum", "seconds", 1, "radius", 1.5));
        payload(pool, o, "tension", 3, Set.of("control", "damage"), fx("tension", "radius", 8, "share", 0.3));
        payload(pool, o, "unravel", 4, Set.of("debuff"), fx("damage", "share", 0.2), fx("unravel", "seconds", 4));
        payload(pool, o, "tied_off", 4, Set.of("control"), fx("damage", "share", 0.2), fx("tied_off", "seconds", 6, "radius", CradleRules.TIED));
        motif(pool, o, "drawn_string", 4, Set.of(), NO_PULSE, new String[]{"of the Drawn String", "Taut"},
                MotifRule.of("hit", Map.of(), fx("drawn_string", "share", 0.4)));
        motif(pool, o, "resonant_span", 3, Set.of(), NO_PULSE, new String[]{"of the Resonant Span", "Sympathetic"},
                MotifRule.of("hit", Map.of(), fx("resonant_span", "share", 0.25)));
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
