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
    void profilesFitTheirShapes() {
        CastProfile dash = CastProfile.of(with("dash_strike", Rarity.COMMON), pool);
        assertTrue(dash.range() > 0);
        assertEquals(ResourceKind.STAMINA, dash.resource());
        assertEquals(CastMode.INSTANT, dash.mode());
        assertTrue(CastProfile.of(with("blink", Rarity.UNCOMMON), pool).range() > 0);
        for (String area : List.of("sweeping_arc", "wall", "ground_trap")) {
            assertTrue(CastProfile.of(with(area, Rarity.UNCOMMON), pool).radius() > 0, area);
        }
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
