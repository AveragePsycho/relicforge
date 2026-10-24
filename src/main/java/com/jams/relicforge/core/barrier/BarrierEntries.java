package com.jams.relicforge.core.barrier;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.BarrierRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * Barrier Arts' entries on the relic axes (cornerstone 40, core.rite.BarrierRite), after every earlier entry.
 * <ul>
 *   <li>delivery {@code box_in} (Rare): casting raises the chain's next technique; sneak-cast crushes the newest box.</li>
 *   <li>payload {@code encase}: what it hits is boxed in tight for a moment (rooted, and nothing gets in). Binds the
 *       rite.</li>
 *   <li>motif {@code crush} (box_in relics only): a crushing box lays the relic's payloads on what it holds, each
 *       second.</li>
 *   <li>modifier {@code true_edge} (Barrier relics only): every box fits as closely as a box can, and crushes harder.</li>
 * </ul>
 */
public final class BarrierEntries {
    private BarrierEntries() {}

    public static final String TAG = "barrier";
    /** Only the delivery provides this (the crush motif needs a relic that crushes). Not self_only, so its payloads are blows. */
    public static final String CAST_TAG = "barrier_cast";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + BarrierRite.ID;
        pool.add(new AxisEntry(BarrierRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "control", TAG, CAST_TAG, bind),
                Set.of(), Set.of(), List.of("Box", "Ward", "Square")));
        pool.add(new AxisEntry(BarrierRite.ENCASE, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("control", "exotic", TAG, bind), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(BarrierRite.ENCASE, "seconds", BarrierRite.ENCASE_SECONDS)), List.of(), ""));
        pool.add(new AxisEntry(BarrierRite.CRUSH_MOTIF, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(CAST_TAG), Set.of(),
                List.of("of Crushing", "of the Closing Box")));
        pool.add(new AxisEntry(BarrierRite.TRUE_EDGE, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
