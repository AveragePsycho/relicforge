package com.jams.relicforge.core.dream;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.DreamwalkerRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Dreamwalker's entries (cornerstone idea 25, core.rite.DreamwalkerRite):
 * <ul>
 *   <li>delivery {@code dreamwalk} (Rare): cast lulls a creature, or walks into its dream if it sleeps; sneak-cast visits a sleeper.</li>
 *   <li>payload {@code drowse} (any relic): what it hits grows drowsy (and falls asleep if it's badly hurt), ready to be walked into.</li>
 *   <li>motif {@code nightmare} (any relic, Rare): a cast sometimes hurts every sleeper near through its dream, and sends the drowsy under.</li>
 *   <li>modifier {@code lucid} (Dreamwalker relics only): longer dreams, weaker fears, a stronger shove, more taken out.</li>
 * </ul>
 */
public final class DreamEntries {
    private DreamEntries() {}

    /** Every Dreamwalker relic provides this; lucid needs it. */
    public static final String TAG = "dreamwalker";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(DreamwalkerRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", TAG, Rites.TAG + DreamwalkerRite.ID), Set.of(), Set.of(),
                List.of("Dream", "Slumber", "Reverie", "Nightmare")));
        pool.add(new AxisEntry(DreamwalkerRite.DROWSE, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("control", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("drowse", "seconds", 6)), List.of(), ""));
        pool.add(new AxisEntry(DreamwalkerRite.NIGHTMARE, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "channel", "toggle"),
                List.of("of Nightmares", "of Bad Dreams", "of the Night Terror"), List.of(),
                List.of(MotifRule.of("cast", Map.of("chance", 0.35), EffectSpec.of("nightmare", "power", 0.5))), ""));
        pool.add(new AxisEntry(DreamwalkerRite.LUCID, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
