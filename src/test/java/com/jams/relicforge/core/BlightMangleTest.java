package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Anatomy;
import com.jams.relicforge.core.blight.Mangle;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, step 2: finding a model's head, body and limbs without knowing it, and the mangling plan. */
class BlightMangleTest {

    private static double[] box(double x, double y, double z, double w, double h, double d) {
        return new double[]{x, y, z, x + w, y + h, z + d};
    }

    private static Anatomy.Part part(int parent, String name, double x, double y, double z, double xr, double... b) {
        List<double[]> boxes = new ArrayList<>();
        for (int i = 0; i + 5 < b.length; i += 6) boxes.add(box(b[i], b[i + 1], b[i + 2], b[i + 3], b[i + 4], b[i + 5]));
        return new Anatomy.Part(parent, name, x, y, z, xr, 0, 0, boxes);
    }

    /** Vanilla CowModel, as reflection sees it in a shipped game: fields with no usable names. */
    static Anatomy cow() {
        return Anatomy.of(List.of(
                part(-1, null, 0, 4, -8, 0, -4, -4, -6, 8, 8, 6, -5, -5, -4, 1, 3, 1, 4, -5, -4, 1, 3, 1),
                part(-1, null, 0, 5, 2, 90, -6, -10, -7, 12, 18, 10, -2, 2, -8, 4, 6, 1),
                part(-1, null, -4, 12, 7, 0, -2, 0, -2, 4, 12, 4),
                part(-1, null, 4, 12, 7, 0, -2, 0, -2, 4, 12, 4),
                part(-1, null, -4, 12, -6, 0, -2, 0, -2, 4, 12, 4),
                part(-1, null, 4, 12, -6, 0, -2, 0, -2, 4, 12, 4)));
    }

    /** Vanilla HumanoidModel (a zombie): head, its hat layer, body, arms raised, legs. */
    static Anatomy zombie() {
        return Anatomy.of(List.of(
                part(-1, null, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8),
                part(-1, null, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8),
                part(-1, null, 0, 0, 0, 0, -4, 0, -2, 8, 12, 4),
                part(-1, null, -5, 2, 0, -90, -3, -2, -2, 4, 12, 4),
                part(-1, null, 5, 2, 0, -90, -1, -2, -2, 4, 12, 4),
                part(-1, null, -1.9, 12, 0, 0, -2, 0, -2, 4, 12, 4),
                part(-1, null, 1.9, 12, 0, 0, -2, 0, -2, 4, 12, 4)));
    }

    /** A hierarchical model with names (like SpiderModel): a root with no cubes, named children. */
    static Anatomy spider() {
        List<Anatomy.Part> p = new ArrayList<>();
        p.add(part(-1, "root", 0, 0, 0, 0));
        p.add(part(0, "head", 0, 15, -3, 0, -4, -4, -8, 8, 8, 8));
        p.add(part(0, "body0", 0, 15, 0, 0, -3, -3, -3, 6, 6, 6));
        p.add(part(0, "body1", 0, 15, 9, 0, -5, -4, -6, 10, 8, 12));
        for (int i = 0; i < 4; i++) {
            p.add(new Anatomy.Part(0, "right_leg_" + i, -4, 15, 2 - i, 0, 0, 45, List.of(box(-15, -1, -1, 16, 2, 2))));
            p.add(new Anatomy.Part(0, "left_leg_" + i, 4, 15, 2 - i, 0, 0, -45, List.of(box(-1, -1, -1, 16, 2, 2))));
        }
        return Anatomy.of(p);
    }

    @Test
    void findsTheCowsPartsByShape() {
        Anatomy a = cow();
        assertEquals(1, a.body, "the bulkiest part");
        assertEquals(0, a.head, "compact, up and ahead of the body");
        assertArrayEquals(new int[]{2, 3, 4, 5}, a.limbs);
        assertEquals(24, a.ground, 1e-6, "feet on the ground");
    }

    @Test
    void findsTheZombiesPartsAndKnowsTheHatIsALayer() {
        Anatomy a = zombie();
        assertEquals(2, a.body);
        assertEquals(0, a.head);
        assertArrayEquals(new int[]{1}, a.twins[0], "the hat moves with the head");
        assertEquals(4, a.limbs.length, java.util.Arrays.toString(a.limbs) + " " + java.util.Arrays.toString(a.roles));
        for (int l : a.limbs) assertTrue(l >= 3);
    }

    @Test
    void namesWinWhenTheModelHasThem() {
        Anatomy a = spider();
        assertEquals("head", a.parts.get(a.head).name());
        assertEquals(8, a.limbs.length);
        assertEquals(Anatomy.Role.OTHER, a.roles[0], "the root holds no cubes");
    }

    @Test
    void plansAreStableAndGrowWithStage() {
        Anatomy a = cow();
        List<Mutation> all = List.of(Mutation.values());
        for (long seed = 0; seed < 50; seed++) {
            Mangle m1 = Mangle.plan(a, seed, Strain.DEEP, all), m2 = Mangle.plan(a, seed, Strain.DEEP, all);
            assertEquals(m1.pieces.size(), m2.pieces.size(), "seeded");
            assertEquals(m1.detached, m2.detached);
            assertEquals(3, m1.detached.size(), "REACH plus two more when deep");
            assertTrue(m1.distorts());
            assertEquals(2, m1.buds.size());
            assertEquals(3, m1.tethers.size());
            Mangle plain = Mangle.plan(a, seed, Strain.BLIGHTED, List.of(Mutation.CROWN));
            assertFalse(plain.distorts(), "no limbs come away without REACH or depth");
            assertTrue(plain.pieces.size() > 0, "comb and crown");
            assertTrue(Mangle.plan(a, seed, Strain.INFECTED, all).pieces.isEmpty(), "nothing grows while turning");
        }
    }

    @Test
    void aDetachedLimbKeepsItsFootDown() {
        for (Anatomy a : new Anatomy[]{cow(), zombie(), spider()}) {
            Mangle m = Mangle.plan(a, 3, Strain.DEEP, List.of(Mutation.REACH));
            assertFalse(m.detached.isEmpty());
            for (Mangle.Detach d : m.detached) {
                double[] b = a.mainBox(d.part());
                double far = d.sign() > 0 ? b[d.axis() + 3] : -b[d.axis()];
                assertEquals(far, d.length(), 1e-9, "length runs to the far end");
                double shift = (1 - d.keep()) * d.length();
                assertEquals(far, far * d.keep() + shift, 1e-9, "shrunk then slid: the far end stays");
                assertTrue(shift > 1.5, "a gap you can see");
                assertTrue(a.roles[d.part()] == Anatomy.Role.LIMB);
            }
        }
    }

    @Test
    void combSitsOnTheBack() {
        Anatomy a = cow();
        Mangle m = Mangle.plan(a, 9, Strain.BLIGHTED, List.of(Mutation.COMB));
        double top = a.bounds[a.body][1];
        int onBody = 0;
        for (Mangle.Piece p : m.pieces) {
            if (p.frame() != a.body) continue;
            double[] at = a.frames[a.body].mul(p.at()).origin();
            assertTrue(at[1] <= top + 0.01, "above the back: " + at[1] + " vs " + top);
            onBody++;
        }
        assertTrue(onBody > 10, "a spread of cells: " + onBody);
    }
}
