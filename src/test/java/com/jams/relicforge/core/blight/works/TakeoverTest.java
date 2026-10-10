package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TakeoverTest {
    @Test
    void transmutationKeepsShapes() {
        assertEquals(Takeover.Into.STAIRS, Takeover.into(Takeover.Source.STAIRS));
        assertEquals(Takeover.Into.SLAB, Takeover.into(Takeover.Source.SLAB));
        assertEquals(Takeover.Into.PLATING, Takeover.into(Takeover.Source.PLANKS));
        assertEquals(Takeover.Into.MEMBRANE, Takeover.into(Takeover.Source.GLASS));
        assertEquals(Takeover.Into.STRUT, Takeover.into(Takeover.Source.FENCE));
        assertEquals(Takeover.Into.KEEP, Takeover.into(Takeover.Source.OTHER), "doors, crops, the ground stay");
        for (Takeover.Source s : Takeover.Source.values()) assertNotNull(Takeover.into(s));
        assertEquals(Takeover.Phase.TRANSMUTING, Takeover.after(Takeover.Phase.FOUND));
        assertEquals(Takeover.Phase.DONE, Takeover.after(Takeover.Phase.REORGANISING));
    }

    @Test
    void aHouseBecomesABayOrAnAnnex() {
        List<Takeover.Cell> bay = Takeover.house(0, 0, 6, 4, 64, 67, false);
        assertTrue(bay.stream().anyMatch(c -> c.part() == Part.ROTOR && c.y() == 68 && c.x() == 3 && c.z() == 2));
        assertTrue(bay.stream().anyMatch(c -> c.part() == Part.LENS && c.y() == 69));
        assertTrue(bay.stream().anyMatch(c -> c.part() == Part.GLYPH && c.y() == 64 && c.x() == 3), "a print bed");
        assertTrue(bay.stream().filter(c -> c.part() == Part.PILLAR).allMatch(c -> (c.x() == 0 || c.x() == 6) && (c.z() == 0 || c.z() == 4)));
        assertTrue(bay.stream().filter(c -> c.part() == Part.PLATE && c.y() <= 67).allMatch(c -> c.over() == Takeover.Over.SOLID),
                "walls keep their windows and doors");
        assertEquals(35, bay.stream().filter(c -> c.y() == 68).count(), "the whole footprint roofed");
        List<Takeover.Cell> annex = Takeover.house(0, 0, 6, 4, 64, 67, true);
        assertTrue(annex.stream().anyMatch(c -> c.part() == Part.COMB && c.over() == Takeover.Over.EMPTY));
        assertTrue(annex.stream().noneMatch(c -> c.part() == Part.LENS_DOWN));
    }

    @Test
    void roadsTunnelsAndTrees() {
        List<int[]> road = Takeover.road(0, 0, 9, 2);
        assertEquals(10, road.size());
        assertTrue(road.stream().allMatch(c -> c[1] == 1), "down the middle");
        List<Takeover.Cell> t = Takeover.tunnel(0, 20, 0, 12, 22, 2);
        assertEquals(13, t.stream().filter(c -> c.part() == Part.PIPE).count());
        assertTrue(t.stream().filter(c -> c.part() == Part.PIPE).allMatch(c -> c.y() == 19 && c.z() == 1));
        assertEquals(4, t.stream().filter(c -> c.part() == Part.LENS_DOWN).count(), "a lens every rib");
        assertTrue(t.stream().filter(c -> c.part() == Part.GRILLE).allMatch(c -> c.x() % Takeover.RIB == 0));
        assertTrue(Takeover.onSpoke(3, 0, 5, 0, 0.8));
        assertFalse(Takeover.onSpoke(-3, 0, 6, Math.PI / 6, 0.8) && Takeover.onSpoke(0, 3, 6, Math.PI / 6, 0.8) && Takeover.onSpoke(3, 0, 6, Math.PI / 6, 0.8));
        int kept = 0;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (Takeover.onSpoke(x, z, 5, 0.3, 0.8)) kept++;
        assertTrue(kept > 5 && kept < 30, "a crown trimmed to its spokes: " + kept);
    }
}
