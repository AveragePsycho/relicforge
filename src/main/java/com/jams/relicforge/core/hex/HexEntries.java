package com.jams.relicforge.core.hex;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.HexcraftRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * The Hexcraft cornerstone's entries on the relic axes (core.rite.HexcraftRite). Added last to the built-in pool, so every
 * earlier entry keeps its roll order.
 * <ul>
 *   <li>delivery {@code hex_doll} (Rare): casting works the readied effigy; sneak-cast snips a lock.</li>
 *   <li>payload {@code lock_of_hair}: a hit takes a lock of what it strikes, for the bearer's Hexcraft relic, and binds the
 *       rite.</li>
 *   <li>motif {@code sympathy} (Hexcraft relics only): what's done to an effigy spreads to its kin near its creature.</li>
 *   <li>modifier {@code strong_link} (Hexcraft relics only): links half again stronger, twice the reach, effigies last
 *       longer.</li>
 * </ul>
 */
public final class HexEntries {
    private HexEntries() {}

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + HexcraftRite.ID;
        String tag = HexcraftRite.TAG;
        pool.add(new AxisEntry(HexcraftRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "self_only", tag, bind),
                Set.of(), Set.of(), List.of("Poppet", "Effigy", "Doll")));
        pool.add(new AxisEntry(HexcraftRite.LOCK_OF_HAIR, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("debuff", "exotic", tag, bind), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("damage", "share", 0.4), EffectSpec.of("take_lock")), List.of(), ""));
        pool.add(new AxisEntry(HexcraftRite.SYMPATHY, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(),
                List.of("of Sympathy", "of the Kindred Pin", "of Like for Like")));
        pool.add(new AxisEntry(HexcraftRite.STRONG_LINK, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(), List.of()));
    }
}
