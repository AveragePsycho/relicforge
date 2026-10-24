package com.jams.relicforge.core.seal;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.SealsRite;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Seals' entries (cornerstone idea 26, core.rite.SealsRite):
 * <ul>
 *   <li>delivery {@code seal} (Rare): cast seals what you aim at; sneak-cast lets out the chosen talisman.</li>
 *   <li>payload {@code seal_mark} (any relic): what it hits is marked a while, sealable from far off and while still strong.</li>
 *   <li>motif {@code trap_seal} (any relic, Rare): a cast sometimes lays a talisman down where you look, which springs on
 *       what comes near (seals it, if a Seals relic you wear has room and it's weak enough; else binds and hurts it).</li>
 *   <li>modifier {@code iron_seal} (Seals relics only): a stronger seal and a slot more.</li>
 * </ul>
 */
public final class SealEntries {
    private SealEntries() {}

    /** Every Seals relic provides this; the iron seal needs it. */
    public static final String TAG = "seals";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(SealsRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", "control", TAG, Rites.TAG + SealsRite.ID), Set.of(), Set.of(),
                List.of("Seal", "Talisman", "Binding", "Ofuda")));
        pool.add(new AxisEntry(SealsRite.SEAL_MARK, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("control", "exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("seal_mark", "seconds", 20)), List.of(), ""));
        pool.add(new AxisEntry(SealsRite.TRAP_SEAL, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "channel", "toggle"),
                List.of("of Laid Seals", "of the Paper Trap", "of Waiting Wards"), List.of(),
                List.of(MotifRule.of("cast", Map.of("chance", 0.3), EffectSpec.of("trap_seal", "power", 0.6))), ""));
        pool.add(new AxisEntry(SealsRite.IRON_SEAL, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
