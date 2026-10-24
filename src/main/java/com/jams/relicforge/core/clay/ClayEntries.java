package com.jams.relicforge.core.clay;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.ClayArtRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * The Clay Art cornerstone's entries on the relic axes (core.rite.ClayArtRite). Added last to the built-in pool, so every
 * earlier entry keeps its roll order.
 * <ul>
 *   <li>delivery {@code sculpt} (Rare): casting looses the readied figure; sneak-cast sets them off, or digs clay.</li>
 *   <li>payload {@code clay_seed}: a hit leaves a lump of clay on what it strikes, which bursts a few seconds later (or
 *       when a Clay Art relic sets its clay off); on any relic.</li>
 *   <li>motif {@code chain_blast} (Clay Art relics only): a blast sets off clay near it, each link a little bigger.</li>
 *   <li>modifier {@code fine_clay} (Clay Art relics only): a quarter more blast, a clay cheaper a figure, sculpting
 *       counts a tenth better.</li>
 * </ul>
 */
public final class ClayEntries {
    private ClayEntries() {}

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + ClayArtRite.ID;
        String tag = ClayArtRite.TAG;
        pool.add(new AxisEntry(ClayArtRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "self_only", tag, bind),
                Set.of(), Set.of(), List.of("Clay", "Kiln", "Sculpture")));
        pool.add(new AxisEntry(ClayArtRite.CLAY_SEED, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("damage", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("damage", "share", 0.4), EffectSpec.of("clay_seed", "seconds", ClayArtRite.SEED_SECONDS,
                "share", ClayArtRite.SEED_SHARE)), List.of(), ""));
        pool.add(new AxisEntry(ClayArtRite.CHAIN_BLAST, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(),
                List.of("of the Chain Blast", "of Art That Bursts", "of the Fleeting")));
        pool.add(new AxisEntry(ClayArtRite.FINE_CLAY, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(), List.of()));
    }
}
