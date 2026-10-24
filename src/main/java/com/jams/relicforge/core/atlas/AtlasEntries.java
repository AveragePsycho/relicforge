package com.jams.relicforge.core.atlas;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.AtlasRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Atlas's entries (cornerstone idea 24, core.rite.AtlasRite):
 * <ul>
 *   <li>delivery {@code atlas} (Rare): casting gives the mark the pen rests on its order; sneak-cast inks a new one.</li>
 *   <li>payload {@code charted} (any relic): what it hits shows on your Atlas for a while, and can be stormed or
 *       folded to like a mark.</li>
 *   <li>motif {@code cartographer} (any aimed relic, Rare): its casts sometimes land on your Atlas's chosen mark too,
 *       fired down onto it from above.</li>
 *   <li>modifier {@code fine_nib} (Atlas relics only): two more marks, a wider storm, traps nobody sees.</li>
 * </ul>
 */
public final class AtlasEntries {
    private AtlasEntries() {}

    /** Every Atlas relic provides this; the fine nib needs it. */
    public static final String TAG = "atlas";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(AtlasRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "sense", TAG, Rites.TAG + AtlasRite.ID), Set.of(), Set.of(),
                List.of("Atlas", "Chart", "Map", "Wayfinder")));
        pool.add(new AxisEntry(AtlasRite.CHARTED, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("sense", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("chart", "seconds", AtlasSpec.CHARTED_SECONDS)), List.of(), ""));
        pool.add(new AxisEntry(AtlasRite.CARTOGRAPHER, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "rite_cast", "touch", "channel", "toggle", "conjured", "martial", "dash", "blink"),
                List.of("of the Cartographer", "of Far Marks", "of the Inked Road"), List.of(),
                List.of(MotifRule.of("cast", Map.of("chance", 0.3), EffectSpec.of("chart_echo", "power", 0.6))), ""));
        pool.add(new AxisEntry(AtlasRite.FINE_NIB, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
