package com.jams.relicforge.core;

import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Base;
import com.jams.relicforge.core.alchemy.BlightBrews;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight in alchemy: corrupt infusions (Hive Ichor) and Blightward (Hive Comb). */
class BlightBrewsTest {

    private static List<BrewEffect> brew(Map<String, Double> w) {
        return Brewing.effects(Rarity.RARE, Base.WATER, List.of(), w, Quality.FINE.scale(), false);
    }

    private static double value(List<BrewEffect> fx, String aspect) {
        for (BrewEffect e : fx) if (e.aspect().equals(aspect)) return e.value();
        return -1;
    }

    @Test
    void ichorCorruptsABrew() {
        Map<String, Double> plain = Map.of("ward", 3.0, "mend", 2.5, "keen", 2.0);
        Map<String, Double> corrupt = Map.of("ward", 3.0, "mend", 2.5, "keen", 2.0, Aspects.CORRUPT, 2.0);
        List<BrewEffect> a = brew(plain), b = brew(corrupt);
        assertEquals(Brewing.SLOTS[Rarity.RARE.ordinal()], a.size(), "plain: the rank's slots");
        assertNotNull(b.stream().filter(e -> e.aspect().equals(Aspects.TAINT)).findFirst().orElse(null), "corrupt brews taint");
        assertEquals(a.size() + 2, b.size(), "one more slot, and the taint");
        assertTrue(value(b, "ward") > value(a, "ward") * 0.75, "stronger per slot despite the extra share");
        double toxA = Brewing.toxicity(Rarity.RARE, Base.WATER, 5, a, 0.6, Quality.FINE);
        double toxB = Brewing.toxicity(Rarity.RARE, Base.WATER, 5, b, 0.6, Quality.FINE);
        assertTrue(toxB > toxA * 1.3, "and more toxic: " + toxA + " vs " + toxB + " " + b);
        assertTrue(Brewing.name(Form.DRAUGHT, b).startsWith("Corrupt Draught of"));
        assertFalse(Brewing.name(Form.DRAUGHT, a).contains("Corrupt"));
        assertTrue(BlightBrews.corruptPotency(100) <= 1 + BlightBrews.CORRUPT_MOST);
    }

    @Test
    void combWardsAndAFermentedEyeTurnsCorruptionIntoAWard() {
        List<BrewEffect> ward = brew(Map.of(Aspects.BLIGHTWARD, 2.0));
        assertEquals(Aspects.BLIGHTWARD, ward.get(0).aspect());
        assertEquals("Draught of Blightward", Brewing.name(Form.DRAUGHT, ward));
        List<BrewEffect> turned = brew(Map.of(Aspects.CORRUPT, 2.0, Aspects.INVERT, 1.0));
        assertTrue(turned.stream().anyMatch(e -> e.aspect().equals(Aspects.BLIGHTWARD)));
        assertTrue(turned.stream().noneMatch(e -> e.aspect().equals(Aspects.TAINT)), "no longer corrupt");
        double prev = 0;
        for (int t = 0; t < 5; t++) {
            assertTrue(BlightBrews.ward(t) > prev);
            prev = BlightBrews.ward(t);
        }
        assertTrue(BlightBrews.hurt(false, 4) < 0.5);
        assertTrue(BlightBrews.hurt(true, -1) > 1);
        assertTrue(BlightBrews.sense(false, true) < 1 && BlightBrews.sense(true, false) > 1);
    }
}
