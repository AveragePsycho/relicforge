package com.jams.relicforge.core.star;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.StarchartRite;

import java.util.List;
import java.util.Set;

/**
 * Starchart's entries on the relic axes (cornerstone 37, core.rite.StarchartRite), after every earlier entry.
 * <ul>
 *   <li>delivery {@code star_call} (Rare): casting at a star charts it; otherwise it calls the chosen constellation.
 *       At Mythic, sneak-cast by night brings a star down where you look.</li>
 *   <li>payload {@code starmark} (any relic): what it hits is marked by a star for a while; falling stars go for it
 *       first, and hit it harder.</li>
 *   <li>motif {@code alignment} (star_call relics only): another constellation up when you call answers too.</li>
 *   <li>modifier {@code clear_skies} (Starchart relics only): rain doesn't hide the stars, and they work better by day.</li>
 * </ul>
 */
public final class StarEntries {
    private StarEntries() {}

    public static final String TAG = "starchart";
    public static final String CAST_TAG = "star_cast";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + StarchartRite.ID;
        pool.add(new AxisEntry(StarchartRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "self_only", TAG, CAST_TAG, bind),
                Set.of(), Set.of(), List.of("Star", "Constellation", "Chart")));
        pool.add(new AxisEntry(StarchartRite.STARMARK, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(StarchartRite.STARMARK, "seconds", StarchartRite.STARMARK_SECONDS)), List.of(), ""));
        pool.add(new AxisEntry(StarchartRite.ALIGNMENT, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(CAST_TAG), Set.of(),
                List.of("of Alignment", "of the Conjunction")));
        pool.add(new AxisEntry(StarchartRite.CLEAR_SKIES, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
