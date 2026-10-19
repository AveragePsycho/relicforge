package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Geometry;
import com.jams.relicforge.core.blight.HoldPlan;
import com.jams.relicforge.core.blight.ThronePlan;
import com.jams.relicforge.core.random.SeededRandom;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf193: the Blight's built shapes, its Hold rooms and its bigger Throne. */
class BlightGeometryTest {

    @Test
    void everyShapeIsSeededLitAndOfASensibleSize() {
        for (int strain : new int[]{0, 60, 160}) {
            for (Geometry.Shape shape : Geometry.Shape.values()) {
                List<Geometry.Voxel> a = Geometry.roll(shape, strain, new SeededRandom(9)), b = Geometry.roll(shape, strain, new SeededRandom(9));
                assertEquals(a, b, "seeded: " + shape);
                assertTrue(a.size() >= 10 && a.size() <= 1000, shape + " size " + a.size());
                assertTrue(a.stream().anyMatch(Geometry.Voxel::lit), shape + " has lit comb");
                Set<List<Integer>> seen = new HashSet<>();
                for (Geometry.Voxel v : a) assertTrue(seen.add(List.of(v.x(), v.y(), v.z())), shape + ": one block a place");
            }
        }
    }

    @Test
    void spiresStandAndShardsHang() {
        List<Geometry.Voxel> spire = Geometry.spire(12, 2, 0.1);
        assertTrue(spire.stream().allMatch(v -> v.y() >= 0 && v.y() <= 12));
        assertTrue(spire.stream().filter(v -> v.y() == 0).count() > spire.stream().filter(v -> v.y() == 9).count(), "it narrows");
        assertTrue(Geometry.shard(6, 1.2, 0.2).stream().allMatch(v -> v.y() <= 0));
        // The sponge has its middles cut out.
        assertEquals(401, Geometry.lattice(2).size(), "400 of 729 blocks, and a lit core");
    }

    @Test
    void hivesRaiseMoreShapesAsTheyGrow() {
        for (int r = 0; r < 200; r++) assertTrue(Geometry.structures(r + 1) >= Geometry.structures(r), "fewer at " + (r + 1));
        assertTrue(Geometry.structures(24) > 0, "a young Hive raises some");
        assertTrue(Geometry.structures(60) > Geometry.structures(30));
        assertEquals(Geometry.structures(1000), Geometry.structures(2000), "up to a cap");
    }

    @Test
    void roomsAreHexHallsWithAFacetedRoofAndAnOpenMiddle() {
        HoldPlan.Chamber c = new HoldPlan.Chamber(HoldPlan.Room.NEST, 0, 0, 0, 6, 5);
        for (int y = 0; y <= 4; y++) assertEquals(HoldPlan.Cell.AIR, HoldPlan.cell(c, 0, y, 0), "open over the middle at " + y);
        assertTrue(HoldPlan.roof(c, 0) > HoldPlan.roof(c, 6), "the roof steps down toward the walls");
        assertTrue(HoldPlan.roof(c, 6) >= 3, "head room at the walls");
        int comb = 0, air = 0;
        for (int x = -9; x <= 9; x++) {
            for (int z = -9; z <= 9; z++) {
                for (int y = -3; y <= 9; y++) {
                    HoldPlan.Cell k = HoldPlan.cell(c, x, y, z);
                    if (k == HoldPlan.Cell.COMB) comb++;
                    if (k == HoldPlan.Cell.AIR) air++;
                    if (k == HoldPlan.Cell.AIR) assertTrue(HoldPlan.inside(c, x, y, z));
                }
            }
        }
        assertTrue(comb > 20, "lit corners, ribs and floor rings: " + comb);
        assertTrue(air > 200, "room to fight: " + air);
        // Sealed: nothing open sits next to the outside.
        LevelWalk.assertSealed(-8, 8, 1, -2, 8, 1, -8, 8, 1, (x, y, z) -> HoldPlan.cell(c, x, y, z) == HoldPlan.Cell.AIR,
                (x, y, z) -> HoldPlan.cell(c, x, y, z) == HoldPlan.Cell.NONE, "a hex hall");
    }

    @Test
    void theThroneIsBigEnoughForItsSovereign() {
        assertTrue(ThronePlan.radius(400) > ThronePlan.radius(0));
        for (int strain : new int[]{0, 80, 200}) {
            int h = ThronePlan.height(strain);
            assertTrue(h >= com.jams.relicforge.core.blight.Sovereign.height(strain) * 1.5, "height " + h + " at " + strain);
        }
        assertTrue(HoldPlan.traps(3, 120) > HoldPlan.traps(0, 0));
        // Danger is a rune trap site's (0 to 4), rising a floor down and with strain.
        for (int index = 0; index < 6; index++) for (int strain = 0; strain <= 400; strain += 20) {
            int d = HoldPlan.trapDanger(index, strain);
            assertTrue(d >= 0 && d <= 4, "danger " + d);
            assertTrue(HoldPlan.trapDanger(index + 1, strain) >= d && HoldPlan.trapDanger(index, strain + 20) >= d);
        }
        assertEquals(4, HoldPlan.trapDanger(6, 1000), "the deepest, strongest floors reach the top");
    }
}
