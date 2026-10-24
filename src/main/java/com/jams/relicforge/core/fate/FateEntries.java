package com.jams.relicforge.core.fate;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.FateweaverRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * The Fateweaver cornerstone's entries on the relic axes (core.rite.FateweaverRite). Added last to the built-in pool, so
 * every earlier entry keeps its roll order.
 * <ul>
 *   <li>delivery {@code weave} (Rare): casting lays the readied knot; sneak-cast cuts.</li>
 *   <li>payload {@code knot}: a hit ties what it strikes to the last creature its bearer knotted (within a few seconds and
 *       blocks), so blows on one land on the other; on any relic.</li>
 *   <li>motif {@code shared_fate} (Fateweaver relics only): its threads share a quarter more.</li>
 *   <li>modifier {@code long_thread} (Fateweaver relics only): reaches half again as far, threads and doom last half again
 *       as long, a tied creature may stray two blocks further.</li>
 * </ul>
 */
public final class FateEntries {
    private FateEntries() {}

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + FateweaverRite.ID;
        String tag = FateweaverRite.TAG;
        pool.add(new AxisEntry(FateweaverRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "self_only", tag, bind),
                Set.of(), Set.of(), List.of("Loom", "Spindle", "Thread")));
        pool.add(new AxisEntry(FateweaverRite.KNOT, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("control", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("damage", "share", 0.4), EffectSpec.of("fate_knot", "seconds", FateweaverRite.KNOT_SECONDS,
                "share", FateweaverRite.KNOT_SHARE)), List.of(), ""));
        pool.add(new AxisEntry(FateweaverRite.SHARED_FATE, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(),
                List.of("of Shared Fate", "of the Red Thread", "of One Fate")));
        pool.add(new AxisEntry(FateweaverRite.LONG_THREAD, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(), List.of()));
    }
}
