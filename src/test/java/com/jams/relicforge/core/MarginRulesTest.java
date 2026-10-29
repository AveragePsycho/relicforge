package com.jams.relicforge.core;

import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.margin.MarginRules;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Margin's Rubrics and Seals, their numbers. */
class MarginRulesTest {
    private static final CastProfile P = new CastProfile(CastMode.INSTANT, ResourceKind.MANA, 10, 0, 100, 25, 16, 0, 0, true, 0, 0, 0);

    @Test
    void spellbladeHandCastsCostMore() {
        assertSame(P, MarginRules.cast(P, Set.of()));
        assertEquals(15, MarginRules.cast(P, Set.of("spellblade_pommel")).cost(), 1e-9);
        assertNull(MarginRules.cast(null, Set.of("spellblade_pommel")));
    }

    @Test
    void hollowCoreAndTurnAside() {
        Map<String, Double> m = new HashMap<>(Map.of(Stats.MOVE_SPEED, 0.03));
        MarginRules.stats(m, Set.of("hollow_core", "turn_aside"), 0.13);
        assertEquals(0.40, m.get(Stats.TOUGHNESS), 1e-9);
        assertEquals(13, m.get(Stats.ARMOR), 1e-9);
        assertEquals(0.03 - 0.13, m.get(Stats.MOVE_SPEED), 1e-9);
        // Nothing to turn aside when there's no speed to give.
        Map<String, Double> none = new HashMap<>();
        MarginRules.stats(none, Set.of("turn_aside"), -0.1);
        assertTrue(none.isEmpty());
    }

    @Test
    void mightNumbers() {
        assertEquals(1, MarginRules.plainStrokes(0), 1e-9);
        assertEquals(1 + 0.8 * 0.4, MarginRules.plainStrokes(30), 1e-9);
        assertEquals(0.5, MarginRules.wild(0), 1e-9);
        assertTrue(MarginRules.wild(0.999) < 1.8);
        assertTrue(MarginRules.borrows(5, 20));
        assertFalse(MarginRules.borrows(7, 20));
        assertFalse(MarginRules.borrows(0, 20));
    }

    @Test
    void finesseNumbers() {
        assertEquals(1.3, MarginRules.close(2), 1e-9);
        assertEquals(1.0, MarginRules.close(14), 1e-9);
        assertEquals(0.7, MarginRules.close(40), 1e-9);
        assertEquals(0.8, MarginRules.untouched(200), 1e-9);
        assertEquals(1.2, MarginRules.untouched(20), 1e-9);
        assertEquals(3, MarginRules.shots(1, Set.of("splinter")));
        assertEquals(5, MarginRules.shots(1, Set.of("splinter", "twin_shot")));
        assertEquals(0.4 * 0.6, MarginRules.share(1, Set.of("splinter", "twin_shot")), 1e-9);
        java.util.Map<com.jams.relicforge.core.stats.Attribute, Double> a = new java.util.EnumMap<>(com.jams.relicforge.core.stats.Attribute.class);
        a.put(com.jams.relicforge.core.stats.Attribute.MIGHT, 10.0);
        a.put(com.jams.relicforge.core.stats.Attribute.FINESSE, 4.0);
        a.put(com.jams.relicforge.core.stats.Attribute.INTELLECT, 12.0);
        MarginRules.attributes(a, Set.of("wit_to_speed"));
        assertEquals(16, a.get(com.jams.relicforge.core.stats.Attribute.FINESSE), 1e-9);
        assertEquals(0, a.get(com.jams.relicforge.core.stats.Attribute.MIGHT), 1e-9);
        assertEquals(12, a.get(com.jams.relicforge.core.stats.Attribute.INTELLECT), 1e-9);
    }

    @Test
    void vitalityNumbers() {
        // Shield First: 10 element damage resisted down to 6 comes through at 8.
        assertEquals(8, MarginRules.shieldFirst(10, 6), 1e-9);
        assertEquals(1, MarginRules.rot(0), 1e-9);
        assertEquals(3, MarginRules.rot(20), 1e-9);
        Map<String, Double> m = new HashMap<>();
        MarginRules.stats(m, Set.of("reserve_blood"), 0, true);
        assertEquals(-0.20, m.get(Stats.TOUGHNESS), 1e-9);
        Map<String, Double> idle = new HashMap<>();
        MarginRules.stats(idle, Set.of("reserve_blood"), 0, false);
        assertTrue(idle.isEmpty());
    }
}
