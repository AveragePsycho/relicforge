package com.jams.relicforge.core.sonance;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.SonanceRite;

import java.util.List;
import java.util.Set;

/**
 * The Sonance cornerstone's entries on the relic axes (core.rite.SonanceRite). Added last to the built-in pool, so every
 * earlier entry keeps its roll order.
 * <ul>
 *   <li>delivery {@code sonar} (Rare): casting performs the rite (ping, strike, the world's note).</li>
 *   <li>payload {@code resonate}: a hit rattles the target for a moment, and binds the rite to any relic, where a hit
 *       sometimes rings the target's note through its kin.</li>
 *   <li>motif {@code echo} (Sonance relics only): strikes and rings sound again a second later, at half strength.</li>
 *   <li>modifier {@code perfect_pitch} (Sonance relics only): learns from one hearing, holds four more tunings, strikes a
 *       fifth harder.</li>
 * </ul>
 */
public final class SonanceEntries {
    private SonanceEntries() {}

    /** The tag every Sonance entry provides, which the motif and modifier require. */
    public static final String TAG = "sonance";
    public static final String RESONATE = "resonate";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + SonanceRite.ID;
        pool.add(new AxisEntry(SonanceRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "zone", "centered", "sense", TAG, bind), Set.of(), Set.of(),
                List.of("Sonar", "Tuning Fork", "Chorus")));
        pool.add(new AxisEntry(RESONATE, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("control", "exotic", TAG, bind), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("stun", "seconds", 0.4, "cue", "stagger")), List.of(), ""));
        pool.add(new AxisEntry(SonanceRite.ECHO, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(),
                List.of("of Echoes", "of the Second Note", "of Ringing Halls")));
        pool.add(new AxisEntry(SonanceRite.PERFECT_PITCH, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
