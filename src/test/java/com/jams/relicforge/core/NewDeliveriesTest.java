package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NewDeliveriesTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    private static RelicGenome with(String delivery, Rarity r) {
        return new RelicGenome(1, r, 1, 1.0, delivery, List.of("burst_damage"), List.of(), List.of(),
                List.of("fire"), List.of(), List.of(), "Test");
    }

    @Test
    void everyNewDeliveryCanRoll() {
        Set<String> seen = new HashSet<>();
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 1500; seed++) seen.add(generator.generate(r, seed, Set.of()).delivery());
        }
        for (String d : List.of("dash_strike", "blink", "wall", "rampart", "ground_trap", "sweeping_arc", "sentinel")) {
            assertTrue(seen.contains(d), d + " never rolled");
        }
    }

    @Test
    void sentinelsAreRareOrBetter() {
        for (long seed = 0; seed < 2000; seed++) {
            assertNotEquals("sentinel", generator.generate(Rarity.UNCOMMON, seed, Set.of()).delivery());
        }
    }

    @Test
    void profilesFitTheirShapes() {
        CastProfile dash = CastProfile.of(with("dash_strike", Rarity.COMMON), pool);
        assertEquals(9.0, dash.range(), 1e-9);
        assertEquals(ResourceKind.STAMINA, dash.resource());
        assertEquals(CastMode.INSTANT, dash.mode());
        assertEquals(14.0, CastProfile.of(with("blink", Rarity.UNCOMMON), pool).range(), 1e-9);
        assertEquals(4.5, CastProfile.of(with("sweeping_arc", Rarity.COMMON), pool).radius(), 1e-9);
        assertEquals(3.0, CastProfile.of(with("wall", Rarity.UNCOMMON), pool).radius(), 1e-9);
        assertEquals(2.5, CastProfile.of(with("ground_trap", Rarity.COMMON), pool).radius(), 1e-9);
        assertEquals(ResourceKind.STAMINA, CastProfile.of(with("touch", Rarity.COMMON), pool).resource());
    }

    @Test
    void wallsCanCarryTerrainModifiers() {
        boolean permanent = false;
        for (long seed = 0; seed < 4000 && !permanent; seed++) {
            RelicGenome g = generator.generate(Rarity.FABLED, seed, Set.of("wall"));
            if (g.delivery().equals("wall") && g.modifiers().contains("permanent_terrain")) permanent = true;
        }
        assertTrue(permanent, "a wall should be able to roll permanent_terrain");
    }
}
