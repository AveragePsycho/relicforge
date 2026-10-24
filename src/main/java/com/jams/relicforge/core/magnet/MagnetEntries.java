package com.jams.relicforge.core.magnet;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.MagnetismRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Magnetism's entries (cornerstone idea 27, core.rite.MagnetismRite):
 * <ul>
 *   <li>delivery {@code polarity} (Rare): cast charges what you aim at north, sneak-cast south; at nothing, your own pole.</li>
 *   <li>payload {@code polarize} (any relic): what it hits is charged opposite to the caster's pole (north if they carry none).</li>
 *   <li>motif {@code attraction} (any relic, Rare): what its casts hit is now and then yanked toward its bearer.</li>
 *   <li>modifier {@code field_strength} (Magnetism relics only): harder, wider fields that last longer.</li>
 * </ul>
 */
public final class MagnetEntries {
    private MagnetEntries() {}

    /** Every Magnetism relic provides this; field strength needs it. */
    public static final String TAG = "magnetism";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(MagnetismRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", TAG, Rites.TAG + MagnetismRite.ID), Set.of(), Set.of(),
                List.of("Pole", "Lodestone", "Field", "Needle")));
        pool.add(new AxisEntry(MagnetismRite.POLARIZE, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("control", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("polarize", "seconds", 8)), List.of(), ""));
        pool.add(new AxisEntry(MagnetismRite.ATTRACTION, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "toggle"),
                List.of("of Attraction", "of the Iron Pull", "of Lodestones"), List.of(),
                List.of(MotifRule.of("hit", Map.of("chance", 0.35), EffectSpec.of("attraction", "seconds", 3))), ""));
        pool.add(new AxisEntry(MagnetismRite.FIELD_STRENGTH, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
