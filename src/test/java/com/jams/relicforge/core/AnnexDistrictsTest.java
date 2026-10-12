package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexPlan.District;
import com.jams.relicforge.core.blight.annex.AnnexPlan.Kind;
import com.jams.relicforge.core.blight.works.Part;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Part 5, step 4: an Annex region's districts, the Grid between them and what stands in each. */
class AnnexDistrictsTest {
    @Test
    void threeToFiveDistrictsTheFoundryYardsAlwaysTheConvergenceOnlyFromTierThree() {
        Set<District> seen = EnumSet.noneOf(District.class);
        Set<Integer> counts = new HashSet<>();
        for (long seed = 0; seed < 60; seed++) {
            for (int tier : new int[]{1, 2, 3, 6}) {
                AnnexPlan p = AnnexPlan.of(seed, tier, (int) seed);
                List<District> ds = p.districts();
                counts.add(ds.size());
                assertTrue(ds.size() >= 3 && ds.size() <= 5, "3 to 5: " + ds);
                assertTrue(ds.contains(District.FOUNDRY_YARDS), "the Foundry Yards always: " + ds);
                assertEquals(ds.size(), new HashSet<>(ds).size(), "none twice: " + ds);
                if (tier < 3) assertFalse(ds.contains(District.CONVERGENCE), "no Convergence below tier 3");
                assertEquals(ds.contains(District.CONVERGENCE), p.spireAt() != null, "a Convergence has its Spire");
                seen.addAll(ds);
            }
        }
        assertEquals(EnumSet.allOf(District.class), seen, "every district turns up");
        assertEquals(Set.of(3, 4, 5), counts);
    }

    @Test
    void everyDistrictHoldsItsOwnGroundAndTheYardsKeepOffTheGrid() {
        for (long seed : new long[]{2024, 77, 5, 31337}) {
            AnnexPlan p = AnnexPlan.of(seed, 5, 3);
            Set<District> held = EnumSet.noneOf(District.class);
            for (AnnexPlan.Yard y : p.yards()) {
                assertEquals(p.district(y.x(), y.z()), y.district(), "a yard is its ground's: " + y);
                assertFalse(p.causeway(y.x(), y.z()), "nothing stands on the Grid: " + y);
                held.add(y.district());
            }
            assertEquals(EnumSet.copyOf(p.districts()), held, "every district has yards: " + p.districts());
            // The Grid: a causeway from the Beachhead's ring to the edge along every border.
            int ways = 0, off = 0;
            boolean[] on = new boolean[3600];
            for (int a = 0; a < 3600; a++) {
                double ang = a * Math.PI / 1800;
                on[a] = p.causeway((int) Math.round(Math.cos(ang) * 200), (int) Math.round(Math.sin(ang) * 200));
            }
            // Runs of causeway round a circle (a few cells of ground between them, so a ragged edge isn't two).
            int start = 0;
            while (on[start]) start++;
            for (int i = 0; i < 3600; i++) {
                boolean c = on[(start + i) % 3600];
                if (c && off >= 5) ways++;
                off = c ? 0 : off + 1;
            }
            assertEquals(p.districts().size(), ways, "a causeway on every border");
            assertTrue(p.causeway(AnnexPlan.RING, 0) && p.causeway(0, -AnnexPlan.RING), "and the ring round the Beachhead");
            for (int a = 0; a < 360; a += 3) {
                double ang = Math.toRadians(a);
                int x = (int) Math.round(Math.cos(ang) * AnnexPlan.RING), z = (int) Math.round(Math.sin(ang) * AnnexPlan.RING);
                assertNotNull(p.at(x, AnnexPlan.GROUND + 1, z), "the ring is raised a block all round, nothing dug through it, at " + a);
            }
        }
    }

    /** A region with each district, for the tests below. */
    private static AnnexPlan with(District d) {
        for (long seed = 0; seed < 400; seed++) {
            AnnexPlan p = AnnexPlan.of(seed, 6, (int) (seed % 50));
            if (p.districts().contains(d)) return p;
        }
        throw new AssertionError("no region with " + d);
    }

    private static AnnexPlan.Yard first(AnnexPlan p, Kind k) {
        return p.yards().stream().filter(y -> y.kind() == k).findFirst().orElseThrow();
    }

    @Test
    void tanksHoldIchorUnderCatwalksBehindAMembraneLip() {
        AnnexPlan p = with(District.REFINERY_FLATS);
        AnnexPlan.Yard t = first(p, Kind.TANK);
        // Off the catwalks, the ichor; under it, chitin.
        int[] off = null;
        for (int dx = 4; dx < 12 && off == null; dx++)
            for (int dz = 4; dz < 12 && off == null; dz++) {
                AnnexPlan.Cell c = p.at(t.x() + dx, AnnexPlan.ICHOR_TOP, t.z() + dz);
                if (c != null && c.fill() == AnnexPlan.Fill.ICHOR && p.at(t.x() + dx, AnnexPlan.GROUND, t.z() + dz) == null) off = new int[]{dx, dz};
            }
        assertNotNull(off, "a pool of ichor two below the ground");
        assertNull(p.at(t.x() + off[0], AnnexPlan.ICHOR_TOP + 1, t.z() + off[1]), "open over it");
        // The island in its middle stands level with the ground, a vent stack on it.
        assertEquals(Part.GRILLE, p.at(t.x(), AnnexPlan.GROUND, t.z()).part());
        assertEquals(Part.VENT, p.at(t.x(), AnnexPlan.GROUND + 1, t.z()).part());
        // A catwalk runs out from it, level with the ground.
        int walks = 0;
        for (int d = 4; d < 9; d++) {
            for (int[] q : new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}}) {
                AnnexPlan.Cell c = p.at(t.x() + q[0], AnnexPlan.GROUND, t.z() + q[1]);
                if (c != null && c.part() == Part.GANTRY_TOP) walks++;
            }
        }
        assertTrue(walks > 0, "catwalks across it");
        int membrane = 0;
        for (int dx = -30; dx <= 30; dx++) {
            AnnexPlan.Cell c = p.at(t.x() + dx, AnnexPlan.GROUND + 1, t.z() + 3);
            if (c != null && c.part() == Part.MEMBRANE) membrane++;
        }
        assertTrue(membrane > 0, "a membrane lip round it");
    }

    @Test
    void siphonPitsStepDownToTheirTerraceWithARampUpEachSpoke() {
        AnnexPlan p = with(District.SIPHON_FIELDS);
        AnnexPlan.Yard s = first(p, Kind.SIPHON);
        assertEquals(AnnexPlan.GROUND - AnnexPlan.PIT, s.floor());
        AnnexPlan.Cell bore = p.at(s.x(), s.floor() - 4, s.z());
        assertNull(bore, "its bore is open below the terrace");
        // Somewhere round it the climb out goes up a block at a time (a ramp up a spoke).
        boolean ramp = false;
        for (int a = 0; a < 360 && !ramp; a += 2) {
            double ang = Math.toRadians(a);
            int last = Integer.MIN_VALUE;
            boolean ok = true;
            for (int d = 0; d < 40; d++) {
                int x = s.x() + (int) Math.round(Math.cos(ang) * d), z = s.z() + (int) Math.round(Math.sin(ang) * d);
                int h = top(p, x, z);
                if (last != Integer.MIN_VALUE && h - last > 1) {
                    ok = false;
                    break;
                }
                last = h;
            }
            ramp = ok && last >= AnnexPlan.GROUND;
        }
        assertTrue(ramp, "a way up out of the pit");
    }

    /** The highest block you could stand on in a column (pits and plinths; not what floats over them). */
    private static int top(AnnexPlan p, int x, int z) {
        for (int y = AnnexPlan.GROUND + AnnexPlan.MAX_RISE; y > AnnexPlan.FLOOR; y--) {
            AnnexPlan.Cell c = p.at(x, y, z);
            if (c == null || c.part() == Part.AIR) continue;
            if (c.part() == Part.STRUT || c.part() == Part.PIPE || c.part() == Part.PILLAR || c.part() == Part.LENS || c.part() == Part.ROTOR) continue;
            return y;
        }
        return AnnexPlan.FLOOR;
    }

    @Test
    void theMastForestBristlesWithTurretsAndTheCloistersKeepSpecimens() {
        AnnexPlan forest = with(District.MAST_FOREST);
        List<int[]> turrets = forest.turrets();
        long low = turrets.stream().filter(t -> t[1] < AnnexPlan.GROUND + 20).count();
        assertTrue(low >= 20, "pickets low enough to see the ground: " + low);
        for (int[] t : turrets) assertEquals(Part.TURRET, forest.at(t[0], t[1], t[2]).part());
        AnnexPlan cloisters = with(District.INDEX_CLOISTERS);
        int kept = 0;
        for (int x = -340; x <= 340; x++)
            for (int z = -340; z <= 340; z += 1) {
                if (cloisters.district(x, z) != District.INDEX_CLOISTERS) continue;
                AnnexPlan.Cell c = cloisters.at(x, AnnexPlan.GROUND + 3, z);
                if (c != null && c.part() == Part.SPECIMEN) kept++;
            }
        assertTrue(kept > 30, "specimen cases in the walls: " + kept);
    }

    @Test
    void aConvergenceRaisesItsSpire() {
        AnnexPlan p = with(District.CONVERGENCE);
        int[] at = p.spireAt();
        assertEquals(District.CONVERGENCE, p.district(at[0], at[1]));
        int lattice = 0;
        for (int y = AnnexPlan.GROUND + 10; y < AnnexPlan.GROUND + 40; y++)
            for (int dx = -9; dx <= 9; dx++) {
                AnnexPlan.Cell c = p.at(at[0] + dx, y, at[1]);
                if (c != null && c.fill() == AnnexPlan.Fill.LATTICE) lattice++;
            }
        assertTrue(lattice > 10, "a lattice tower: " + lattice);
        for (AnnexPlan.Yard y : p.yards()) {
            if (y.kind() == Kind.SPIRE) continue;
            assertTrue(Math.hypot(y.x() - at[0], y.z() - at[1]) > p.spire().radius() + 30, "room round it: " + y);
        }
    }

    @Test
    void everyYardHasRoomToPrintBesideIt() {
        for (long seed : new long[]{1, 2024, 77, 31337, 9}) {
            AnnexPlan p = AnnexPlan.of(seed, 6, 4);
            for (AnnexPlan.Yard y : p.yards()) {
                int[] s = p.spot(y);
                if (y.kind() == Kind.SPIRE) {
                    assertNull(s);
                    continue;
                }
                assertNull(p.at(s[0], s[1], s[2]), "room for feet at " + y + " " + java.util.Arrays.toString(s));
                assertNull(p.at(s[0], s[1] + 1, s[2]), "and a head at " + y);
                assertNotNull(p.at(s[0], s[1] - 1, s[2]), "on something at " + y);
            }
        }
    }
}
