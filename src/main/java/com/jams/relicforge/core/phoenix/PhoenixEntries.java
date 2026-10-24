package com.jams.relicforge.core.phoenix;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.PhoenixRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * The Phoenix's entries on the relic axes (cornerstone 36, core.rite.PhoenixRite). Added after every earlier entry, so
 * those keep their roll order.
 * <ul>
 *   <li>payload {@code cinder}: what it hits smoulders, burning for a share of the hit each second, hotter with every
 *       ember its caster's Phoenix carries. Binds the rite.</li>
 *   <li>motif {@code last_flame}: low on health, the relic's casts burn hotter (and set what they hit alight). Binds the
 *       rite.</li>
 *   <li>modifier {@code slow_ash} (Phoenix relics only): Ashen lasts half as long, but the relic sleeps a day longer.</li>
 * </ul>
 */
public final class PhoenixEntries {
    private PhoenixEntries() {}

    /** Every Phoenix entry provides this; slow_ash needs it. */
    public static final String TAG = "phoenix";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + PhoenixRite.ID;
        pool.add(new AxisEntry(PhoenixRite.CINDER, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("damage", "fire", TAG, bind), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(PhoenixRite.CINDER, "seconds", PhoenixRules.CINDER_SECONDS,
                "share", PhoenixRules.CINDER_SHARE)), List.of(), ""));
        pool.add(new AxisEntry(PhoenixRite.LAST_FLAME, AxisType.MOTIF, 3, Rarity.COMMON, Set.of(TAG, bind), Set.of("damage"), Set.of(),
                List.of("of the Last Flame", "of Dying Embers")));
        pool.add(new AxisEntry(PhoenixRite.SLOW_ASH, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
