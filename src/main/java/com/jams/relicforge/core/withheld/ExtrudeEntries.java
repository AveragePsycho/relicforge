package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Extrude suite's entries (Withheld Index S8, behind the Unfiled Drawer), all on {@link Suite#EXTRUDE}'s origin. No
 * cornerstone: the prize is a headline delivery.
 * <ul>
 *   <li>deliveries {@code extrude} (the walls round the target punch out at it) and {@code drawer} (a drawer slides out
 *       of the nearest wall and shuts on it)</li>
 *   <li>payloads {@code wall_flat} (pressed flat against a wall), {@code cornered} (shoved into the nearest corner) and
 *       {@code paper_cuts} (more for the paper round it; the design's {@code paper_cut} is a Floor payload)</li>
 *   <li>motifs {@code close_quarters} (stronger for the walls round you) and {@code unfiled} (each day it borrows a power
 *       from a suite this world has filed)</li>
 * </ul>
 */
public final class ExtrudeEntries {
    private ExtrudeEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.EXTRUDE.origin();
        pool.add(new AxisEntry("extrude", AxisType.DELIVERY, 3, Rarity.RARE, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Extrude", "Pistons", "the Drawer's Walls", "Unfiled")).withSettings(DeliverySpec.of("ray", "", "range", 18, "cooldown", 2, "targets", 1))
                .withOrigin(o));
        pool.add(new AxisEntry("drawer", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Drawer", "Filing Drawer", "the Runners")).withSettings(DeliverySpec.of("ray", "", "range", 14, "cooldown", 3, "targets", 1))
                .withOrigin(o));
        payload(pool, o, "wall_flat", 4, Set.of("control"), fx("damage", "share", 0.2), fx("wall_flat", "seconds", 3));
        payload(pool, o, "cornered", 4, Set.of("control"), fx("damage", "share", 0.2), fx("corner", "radius", 6));
        payload(pool, o, "paper_cuts", 3, Set.of("damage"), fx("damage", "share", 0.2), fx("paper_cuts", "share", 0.6));
        motif(pool, o, "close_quarters", 4, Set.of(), NO_PULSE, new String[]{"of Close Quarters", "of the Corridor"},
                MotifRule.of("hit", Map.of(), fx("close_quarters", "share", 0.5)));
        motif(pool, o, "unfiled", 3, Set.of(), NO_PULSE, new String[]{"Unfiled", "of the Loose Papers"},
                MotifRule.of("hit", Map.of("chance", 0.3), fx("unfiled")));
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
