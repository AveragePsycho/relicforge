package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.relic.Rarity;

/**
 * P13 (audit 03 finding 5, Q18 A): when a carried Phoenix Cinder burns to save a left forge or lab stage. Only on work
 * worth saving: a Rare or higher work, or any relic job. A practice-grade Common piece just counts as botched and the
 * cinder stays in the bag. The forge's and the lab's Leave plaque says which way it will go.
 */
public final class Cinders {
    private Cinders() {}

    public static boolean worthSaving(Rarity rarity, boolean relic) {
        return relic || rarity != null && rarity.atLeast(Rarity.RARE);
    }
}
