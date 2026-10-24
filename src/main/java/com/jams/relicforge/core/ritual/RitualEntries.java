package com.jams.relicforge.core.ritual;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.RitualistRite;

import java.util.List;
import java.util.Set;

/**
 * Ritualist's entries on the relic axes (cornerstone 32, core.rite.RitualistRite), after every earlier entry.
 * <ul>
 *   <li>delivery {@code inscribe} (Rare): casting draws a ritual circle at your feet, or, standing in it, begins the
 *       chosen ritual; sneak-cast wipes the circle.</li>
 *   <li>payload {@code anoint} (any relic): what it hits is marked as an offering for a minute; killed in a ritual
 *       circle, it strengthens the next ritual there.</li>
 *   <li>motif {@code vigil} (inscribe relics only): standing in your circle, your relics hit harder.</li>
 *   <li>modifier {@code quick_rite} (Ritualist relics only): the vigil a ritual needs is half as long.</li>
 * </ul>
 */
public final class RitualEntries {
    private RitualEntries() {}

    public static final String TAG = "ritual";
    public static final String CAST_TAG = "ritual_cast";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + RitualistRite.ID;
        pool.add(new AxisEntry(RitualistRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "support", "self_only", TAG, CAST_TAG, bind),
                Set.of(), Set.of(), List.of("Rite", "Circle", "Ritual")));
        pool.add(new AxisEntry(RitualistRite.ANOINT, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(RitualistRite.ANOINT, "seconds", RitualistRite.ANOINT_SECONDS)), List.of(), ""));
        pool.add(new AxisEntry(RitualistRite.VIGIL, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(CAST_TAG), Set.of(),
                List.of("of the Vigil", "of the Circle")));
        pool.add(new AxisEntry(RitualistRite.QUICK_RITE, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
