package com.jams.relicforge.core.ravenous;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.RavenousRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * Ravenous Edge's entries on the relic axes (cornerstone 34, core.rite.RavenousRite), after every earlier entry.
 * <ul>
 *   <li>payload {@code devour}: what it hits, if badly hurt, is eaten whole (it dies, counts as two meals and gives a
 *       little health back). Binds the rite.</li>
 *   <li>motif {@code glut} (Ravenous relics only): kills in quick succession overfeed it: harder hits, a heavier step.</li>
 *   <li>modifier {@code picky_eater} (Ravenous relics only): its favourite meal counts three times, anything else every
 *       other time.</li>
 * </ul>
 */
public final class RavenousEntries {
    private RavenousEntries() {}

    public static final String TAG = "ravenous";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + RavenousRite.ID;
        pool.add(new AxisEntry(RavenousRite.DEVOUR, AxisType.PAYLOAD, 3, Rarity.RARE, Set.of("damage", "exotic", TAG, bind), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(RavenousRite.DEVOUR, "below", RavenousSpec.DEVOUR_BELOW)), List.of(), ""));
        pool.add(new AxisEntry(RavenousRite.GLUT, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(),
                List.of("of Gluttony", "of the Glut")));
        pool.add(new AxisEntry(RavenousRite.PICKY_EATER, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
