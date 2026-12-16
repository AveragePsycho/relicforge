package com.jams.relicforge.core;

import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomSiteHint;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BloomSiteHintTest {
    @Test
    void siteRidesUnderTheKindAndLeavesTheRandomBits() {
        long raw = 0x0123_4567_89AB_CDEFL;
        BloomKind kind = new BloomKind(BloomStrain.values()[1], 2, 1);
        long seed = BloomSiteHint.stamp(kind.stamp(raw), CitySite.HOSPITAL);
        assertEquals(CitySite.HOSPITAL, BloomSiteHint.of(seed));
        assertEquals(kind, BloomKind.of(seed));
        assertEquals(raw & 0xFFFF_FFFF_FFFFL, seed & 0xFFFF_FFFF_FFFFL);
        assertEquals(CitySite.NONE, BloomSiteHint.of(0L));
        assertEquals(CitySite.NONE, BloomSiteHint.of(0x00FF_0000_0000_0000L));
    }
}
