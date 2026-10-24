package com.jams.relicforge.core.cultivate;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.CultivationRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * The Cultivation cornerstone's entries on the relic axes (core.rite.CultivationRite). Added last to the built-in pool,
 * so every earlier entry keeps its roll order.
 * <ul>
 *   <li>delivery {@code cultivate} (Rare): casting performs the readied technique; sneak-cast with full qi breaks
 *       through.</li>
 *   <li>payload {@code qi_strike}: a hit lands a burst of qi (more the higher your realm) and gathers a little; on any
 *       relic.</li>
 *   <li>motif {@code foundation} (Cultivation relics only): your realm's might reaches your other relics' blows.</li>
 *   <li>modifier {@code steady_heart} (Cultivation relics only): tribulation strikes land softer.</li>
 * </ul>
 */
public final class CultivateEntries {
    private CultivateEntries() {}

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + CultivationRite.ID;
        String tag = CultivationRite.TAG;
        pool.add(new AxisEntry(CultivationRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "self_only", tag, bind),
                Set.of(), Set.of(), List.of("Dao", "Meridian", "Cultivator")));
        pool.add(new AxisEntry(CultivationRite.QI_STRIKE, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("damage", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("damage", "share", 0.5), EffectSpec.of("qi_strike", "share", CultivationRite.QI_STRIKE_SHARE)), List.of(), ""));
        pool.add(new AxisEntry(CultivationRite.FOUNDATION, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(),
                List.of("of the Foundation", "of the Firm Dao", "of Deep Roots")));
        pool.add(new AxisEntry(CultivationRite.STEADY_HEART, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(tag), Set.of(), List.of()));
    }
}
