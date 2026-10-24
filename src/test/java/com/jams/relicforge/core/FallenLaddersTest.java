package com.jams.relicforge.core;

import com.jams.relicforge.core.rank.EmpyreanArray;
import com.jams.relicforge.core.rank.FallenLadders;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.*;

/** Fallen Ladders (Transcendent lore): each ruin teaches the Array's layout by its own. */
class FallenLaddersTest {
    @Test
    void eachRuinStandsLikeARealArray() {
        int ruins = 0;
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -6; cz <= 6; cz++) {
                FallenLadders.Site s = FallenLadders.site(42L, cx, cz, 30_000_000);
                if (s == null) continue;
                ruins++;
                FallenLadders.Piece l = s.ladder();
                assertEquals(8, Math.floorMod(l.x(), 16), "built in its chunk's middle");
                EnumSet<EmpyreanArray.House> houses = EnumSet.noneOf(EmpyreanArray.House.class);
                boolean[] quarters = new boolean[4];
                for (FallenLadders.Piece w : s.witnesses()) {
                    double dx = w.x() - l.x(), dz = w.z() - l.z();
                    assertTrue(EmpyreanArray.placed(dx, dz), "far enough out, and not too far");
                    quarters[EmpyreanArray.quarter(dx, dz)] = true;
                    houses.add(w.house());
                    // Its own chunk finds it.
                    assertEquals(w, FallenLadders.pieceIn(42L, w.x() >> 4, w.z() >> 4, 30_000_000));
                }
                for (boolean q : quarters) assertTrue(q, "one to each quarter");
                assertEquals(4, houses.size(), "four houses");
                assertEquals(l, FallenLadders.pieceIn(42L, l.x() >> 4, l.z() >> 4, 30_000_000));
            }
        }
        assertTrue(ruins > 20 && ruins < 110, "rare, but there: " + ruins);
        assertNull(FallenLadders.site(42L, 50, 50, 15_000), "nothing past the dome");
        for (EmpyreanArray.House h : EmpyreanArray.House.values()) assertEquals(3, FallenLadders.mural(h).length);
    }
}
