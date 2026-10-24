package com.jams.relicforge.core.prism;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.PrismRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Prism's entries (cornerstone idea 28, core.rite.PrismRite):
 * <ul>
 *   <li>delivery {@code prism} (Rare): cast fires a beam of stored sunlight; sneak-cast sets a prism (Fabled).</li>
 *   <li>payload {@code glare} (any relic): what it hits is dazzled a moment and takes more from beams for a while.</li>
 *   <li>motif {@code prismatic} (any relic, Rare): a cast now and then throws off two thin rays beside it, and gives a
 *       Prism relic you wear a little light.</li>
 *   <li>modifier {@code wide_lens} (Prism relics only): wider beams, a fourth split arm, cheaper beams.</li>
 * </ul>
 */
public final class PrismEntries {
    private PrismEntries() {}

    /** Every Prism relic provides this; the wide lens needs it. */
    public static final String TAG = "prism";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(PrismRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", TAG, Rites.TAG + PrismRite.ID), Set.of(), Set.of(),
                List.of("Prism", "Lens", "Facet", "Sunglass")));
        pool.add(new AxisEntry(PrismRite.GLARE, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("control", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("glare", "seconds", 8)), List.of(), ""));
        pool.add(new AxisEntry(PrismRite.PRISMATIC, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "channel", "toggle"),
                List.of("of Many Colours", "of the Split Light", "of Prisms"), List.of(),
                List.of(MotifRule.of("cast", Map.of("chance", 0.3), EffectSpec.of("prismatic", "power", 0.4))), ""));
        pool.add(new AxisEntry(PrismRite.WIDE_LENS, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
