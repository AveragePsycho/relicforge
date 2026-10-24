package com.jams.relicforge.core.beast;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.BoundBeastRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Bound Beast's entries (cornerstone idea 29, core.rite.BoundBeastRite):
 * <ul>
 *   <li>delivery {@code bound_beast} (Rare): cast draws another tail of the beast's cloak; sneak-cast lets it go.</li>
 *   <li>payload {@code beast_claw} (any relic): rakes what it hits for extra damage and tears its armour a while.</li>
 *   <li>motif {@code rampage} (any relic, Rare): struck, now and then the beast in you answers: a short burst of
 *       strength and speed, and a lunge at what hit you.</li>
 *   <li>modifier {@code tamed} (Bound Beast relics only): trust comes half again as fast and the beast pulls less.</li>
 * </ul>
 */
public final class BeastEntries {
    private BeastEntries() {}

    /** Every Bound Beast relic provides this; tamed needs it. */
    public static final String TAG = "bound_beast";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(BoundBeastRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", TAG, Rites.TAG + BoundBeastRite.ID), Set.of(), Set.of(),
                List.of("Beast", "Tail", "Hide", "Fang")));
        pool.add(new AxisEntry(BoundBeastRite.BEAST_CLAW, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("damage"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("beast_claw", "power", 0.5)), List.of(), ""));
        pool.add(new AxisEntry(BoundBeastRite.RAMPAGE, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "channel", "toggle"),
                List.of("of the Beast Within", "of Old Hunger", "of Bared Teeth"), List.of(),
                List.of(MotifRule.of("struck", struckRule(), EffectSpec.of("rampage", "seconds", 4))), ""));
        pool.add(new AxisEntry(BoundBeastRite.TAMED, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }

    /** A quarter of hits, at most every 12 seconds (an ordered map, so the shipped data stays the same each export). */
    private static Map<String, Object> struckRule() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("chance", 0.25);
        m.put("cooldown", 12);
        return m;
    }
}
