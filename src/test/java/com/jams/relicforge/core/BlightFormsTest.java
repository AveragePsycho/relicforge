package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Amalgam;
import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.blight.HiveLord;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, step 5: Amalgams and the Hive Lord. */
class BlightFormsTest {

    @Test
    void amalgamsWearMoreAsStrainRises() {
        assertEquals(0, Amalgam.count(Amalgam.FROM - 1, false));
        assertEquals(1, Amalgam.count(Amalgam.FROM, false));
        assertEquals(Amalgam.MAX, Amalgam.count(1000, false));
        assertEquals(Amalgam.LORD_MAX, Amalgam.count(1000, true));
        assertTrue(Amalgam.count(0, true) >= 1, "a Lord always wears something");
        List<String> eaten = List.of("a", "b", "c");
        List<String> worn = Amalgam.pick(42, eaten, 3);
        assertEquals(3, new HashSet<>(worn).size(), "different kinds while there are enough");
        assertEquals(worn, Amalgam.pick(42, eaten, 3), "seeded");
        assertEquals(4, Amalgam.pick(1, List.of("a"), 4).size(), "repeats when it has eaten few kinds");
        assertTrue(Amalgam.pick(1, List.of(), 3).isEmpty());
    }

    @Test
    void bodiesTearLooseAsItWeakens() {
        for (int grown = 1; grown <= Amalgam.LORD_MAX; grown++) {
            assertEquals(0, Amalgam.shed(1.0, grown));
            assertEquals(grown, Amalgam.shed(0.01, grown), "all gone before it dies");
            int last = 0;
            for (double h = 1; h > 0; h -= 0.01) {
                int n = Amalgam.shed(h, grown);
                assertTrue(n >= last, "never grows back");
                last = n;
            }
        }
        for (int i = 0; i < 4; i++) {
            Amalgam.Anchor a = Amalgam.anchor(7, i, 4);
            assertTrue(a.azimuth() >= 60 && a.azimuth() <= 300, "on its back half");
            assertTrue(a.sink() > 0 && a.sink() < 0.5);
        }
        assertEquals(0.25, Amalgam.scale(0.5, 4), 1e-9);
        assertEquals(1.0, Amalgam.scale(4, 0.5), 1e-9);
    }

    @Test
    void theLordIsTheHivesPrize() {
        assertEquals(0, HiveLord.phase(0.9));
        assertEquals(1, HiveLord.phase(0.5));
        assertEquals(2, HiveLord.phase(0.2));
        for (int s = 0; s < 300; s++) {
            assertTrue(HiveLord.xp(s) > BlightLoot.xp(s) * 5, "far more than a kill");
            assertTrue(HiveLord.xp(s) < BlightLoot.heartXp(s), "less than the Heart it guards");
        }
        assertTrue(HiveLord.PULSE_CHARGE + 10 < HiveLord.PULSE_COOLDOWN);
    }
}
