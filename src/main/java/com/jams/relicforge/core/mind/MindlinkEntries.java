package com.jams.relicforge.core.mind;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.MindlinkRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Set;

/**
 * Mindlink's entries on the relic axes (cornerstone 38, core.rite.MindlinkRite), after every earlier entry.
 * <ul>
 *   <li>delivery {@code mind_reach} (Rare): casting sends a thought to the web (linked creatures go for what you look
 *       at); sneak-cast at an ally links or cuts it, and at Mythic, aimed at nothing linkable, makes the web one mind.</li>
 *   <li>payload {@code intrude}: what it hits is linked for a moment, against its will: you see it through walls and
 *       what it means to go for. Binds the rite.</li>
 *   <li>motif {@code shared_pain} (intrude relics only): a hit on an intruded enemy hurts every other enemy intruded near it.</li>
 *   <li>modifier {@code wide_web} (Mindlink relics only): two links more, twice the reach.</li>
 * </ul>
 */
public final class MindlinkEntries {
    private MindlinkEntries() {}

    public static final String TAG = "mindlink";
    /** Only the intrude payload provides this (shared pain passes between intruded enemies). */
    public static final String INTRUDE_TAG = "mind_intrude";

    public static void add(AxisPool pool) {
        String bind = Rites.TAG + MindlinkRite.ID;
        pool.add(new AxisEntry(MindlinkRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", "support", "self_only", TAG, bind),
                Set.of(), Set.of(), List.of("Thought", "Link", "Communion")));
        pool.add(new AxisEntry(MindlinkRite.INTRUDE, AxisType.PAYLOAD, 3, Rarity.COMMON, Set.of("control", "exotic", TAG, INTRUDE_TAG, bind), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of(MindlinkRite.INTRUDE, "seconds", MindlinkRite.INTRUDE_SECONDS)), List.of(), ""));
        pool.add(new AxisEntry(MindlinkRite.SHARED_PAIN, AxisType.MOTIF, 4, Rarity.COMMON, Set.of(), Set.of(INTRUDE_TAG), Set.of(),
                List.of("of Shared Pain", "of One Nerve")));
        pool.add(new AxisEntry(MindlinkRite.WIDE_WEB, AxisType.MODIFIER, 5, Rarity.COMMON, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
