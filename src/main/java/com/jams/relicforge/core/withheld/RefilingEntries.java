package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.RefileRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Re-filing suite's entries (Withheld Index S7, behind Cell Zero), all on {@link Suite#REFILING}'s origin:
 * <ul>
 *   <li>deliveries {@code refile} (Rare, binds core.rite.RefileRite), {@code misfiled} (its target trades places with
 *       a spot near it; the design's {@code misfile} is a motif action already) and {@code cut_and_paste} (what it hits
 *       and what stands by it are lifted out and set down in front of you)</li>
 *   <li>payloads {@code transposed} (trades places with another foe), {@code wrong_room} (its pathing breaks),
 *       {@code cross_referenced} (two targets hit close together share the hit) and {@code filed_away} (gone into a
 *       drawer, then back)</li>
 *   <li>motifs {@code in_triplicate} (every third cast goes out three times) and {@code filed_under} (more on what
 *       stands on the block you stand on)</li>
 * </ul>
 */
public final class RefilingEntries {
    private RefilingEntries() {}

    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    public static void add(AxisPool pool) {
        String o = Suite.REFILING.origin();
        pool.add(new AxisEntry(RefileRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", Rites.TAG + RefileRite.ID), Set.of(), Set.of(),
                List.of("Re-filing", "Folders", "the Index", "Cell Zero")).withOrigin(o));
        pool.add(new AxisEntry("misfiled", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Misfiled", "Wrong Drawer", "Misplaced")).withSettings(DeliverySpec.of("ray", "", "range", 16, "cooldown", 1.5, "targets", 1))
                .withOrigin(o));
        pool.add(new AxisEntry("cut_and_paste", AxisType.DELIVERY, 4, Rarity.COMMON, Set.of("projectile"), Set.of(), Set.of(),
                List.of("Cut and Paste", "Clipping", "Paste-Up")).withSettings(DeliverySpec.of("ray", "", "range", 18, "cooldown", 2.5, "targets", 1))
                .withOrigin(o));
        payload(pool, o, "transposed", 4, Set.of("control"), fx("damage", "share", 0.2), fx("transpose", "radius", 12));
        payload(pool, o, "wrong_room", 4, Set.of("control"), fx("damage", "share", 0.2), fx("wrong_room", "seconds", 4));
        payload(pool, o, "cross_referenced", 3, Set.of("damage"), fx("damage", "share", 0.25), fx("cross_reference", "share", 0.5));
        payload(pool, o, "filed_away", 3, Set.of("control"), fx("damage", "share", 0.15), fx("file_away", "seconds", 3));
        motif(pool, o, "in_triplicate", 4, Set.of(), NO_PULSE, new String[]{"in Triplicate", "of the Carbon Copies"},
                MotifRule.of("cast", Map.of("every", 3), fx("afterimage", "delay", 6, "power", 0.6), fx("afterimage", "delay", 12, "power", 0.6)));
        motif(pool, o, "filed_under", 3, Set.of(), NO_PULSE, new String[]{"Filed Under", "of the Same Heading"},
                MotifRule.of("hit", Map.of(), fx("filed_under", "share", 0.4)));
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
