package com.jams.relicforge.core;

import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.WallFace;
import com.jams.relicforge.dome.WallFace.Part;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf333: the dome wall's face pattern, which the worldgen builds and the sky paints from the same code. */
class DomeWallFaceTest {
    static final int TOP = 256;

    @Test
    void repeatsAlongTheWall() {
        // the face every REPEAT blocks, as the paint tiles it; the weathering every WEAR (rf348)
        for (int v = -3; v < TOP; v++) {
            for (int u = -300; u < 300; u++) {
                assertEquals(WallFace.face(u, v, TOP), WallFace.face(u + WallFace.REPEAT, v, TOP), "u " + u + " v " + v);
                assertEquals(WallFace.at(u, v, TOP), WallFace.at(u + WallFace.WEAR, v, TOP), "u " + u + " v " + v);
            }
        }
        assertEquals(0, WallFace.WEAR % WallFace.REPEAT);
    }

    @Test
    void plinthAtTheFootAndLampsUnderTheLedge() {
        assertEquals(Part.PLINTH, WallFace.face(64, 0, TOP));
        assertEquals(Part.PILASTER, WallFace.face(33, 50, TOP));
        assertEquals(Part.PIPE, WallFace.at(10, WallFace.PIPE_LOW, TOP));
        assertEquals(Part.LEDGE, WallFace.at(5, TOP - 1, TOP));
        assertEquals(Part.LAMP, WallFace.at(7, TOP - 6, TOP));
        assertEquals(Part.CONCRETE, WallFace.at(10, -1, TOP));
    }

    @Test
    void weatheredInPlacesButMostlyClean() {
        java.util.Map<Part, Integer> n = new java.util.EnumMap<>(Part.class);
        int all = 0;
        for (int u = 0; u < WallFace.WEAR; u++) {
            for (int v = 0; v < TOP; v++) {
                Part worn = WallFace.wear(u, v, TOP);
                all++;
                if (worn != null) n.merge(worn, 1, Integer::sum);
                // never over the pipes, the lamp band or the ledge
                if (v == WallFace.PIPE_LOW || v == WallFace.PIPE_HIGH || v >= TOP - 6) assertNull(worn);
            }
        }
        for (Part p : new Part[] {Part.DAMP, Part.WET, Part.RUST, Part.SPALL}) assertTrue(n.getOrDefault(p, 0) > 100, p + " " + n);
        int worn = n.values().stream().mapToInt(Integer::intValue).sum();
        assertTrue(worn < all * 0.4, "weathered " + worn + " of " + all);
    }

    @Test
    void brutalistNoDoorsWindowsOrVents() {
        // rf347: the vent banks read as windows from afar, so the face has none
        for (int u = 0; u < WallFace.REPEAT; u++) {
            for (int v = 0; v < TOP; v++) {
                Part p = WallFace.at(u, v, TOP);
                assertNotEquals(Part.SLIT, p, "slits are the pillars' only");
                assertNotEquals(Part.LOUVRE, p, "no vent banks");
                assertNotEquals(Part.STAIN, p, "no rust under vents");
            }
        }
    }

    @Test
    void baysSetBackBetweenTheFinsOnly() {
        assertFalse(WallFace.recessed(1, 40, TOP), "a fin");
        assertTrue(WallFace.recessed(10, 40, TOP), "a bay");
        assertFalse(WallFace.recessed(10, 2, TOP), "the plinth");
        assertFalse(WallFace.recessed(10, TOP - 6, TOP), "the lamp band");
    }

    @Test
    void roundTheWallIsBlocksOfArc() {
        int r = 15000;
        // one block along the wall at the +x axis is one step of u
        assertEquals(Dome.around(r, 0, r) + 1, Dome.around(r, 1, r));
        assertTrue(Dome.column(r, 0) >= r && Dome.column(r - 1, 0) < r);
    }
}
