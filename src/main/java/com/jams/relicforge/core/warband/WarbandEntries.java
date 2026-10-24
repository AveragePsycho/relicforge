package com.jams.relicforge.core.warband;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.WarbandRite;

import java.util.List;
import java.util.Set;

/**
 * Warband's entries on the relic axes (cornerstone 33, core.rite.WarbandRite), after every earlier entry.
 * <ul>
 *   <li>delivery {@code muster} (Rare): casting orders the company (at a foe: take it; at the ground: hold there; at the
 *       sky: back to me); sneak-cast at a villager, golem or wolf recruits it.</li>
 *   <li>payload {@code rally}: your allies near what it hits go for it (any relic: it needs no warband).</li>
 *   <li>motif {@code battle_standard} (muster relics only): near your banner, you and your soldiers hit harder and
 *       soldiers mend.</li>
 *   <li>modifier {@code drillmaster} (Warband relics only): soldiers learn twice as fast.</li>
 * </ul>
 */
public final class WarbandEntries {
    private WarbandEntries() {}

    public static final String TAG = "warband";
    public static final String CAST_TAG = "warband_cast";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + WarbandRite.ID;
        pool.add(new AxisEntry(WarbandRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "support", "self_only", TAG, CAST_TAG, bind),
                Set.of(), Set.of(), List.of("Muster", "Command", "Banner")));
        pool.add(new AxisEntry(WarbandRite.RALLY, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("control", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(WarbandRite.RALLY, "radius", WarbandRite.RALLY_RADIUS)), List.of(), ""));
        pool.add(new AxisEntry(WarbandRite.BATTLE_STANDARD, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(CAST_TAG), Set.of(),
                List.of("of the Standard", "of the Banner")));
        pool.add(new AxisEntry(WarbandRite.DRILLMASTER, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
