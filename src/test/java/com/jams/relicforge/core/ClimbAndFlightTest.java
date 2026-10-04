package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.HandRig;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.core.facsimile.SurfaceFrame;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Facsimiles on walls and ceilings (SurfaceFrame, LimbRig, HandRig) and in flight (BodyAnimator's wingbeat effort). */
class ClimbAndFlightTest {
    /** Floor at y 0 and a wall filling z < -3 (its face looking +Z), as voxels. */
    static boolean solid(int x, int y, int z) {
        return y < 0 || (z < -3 && y < 12);
    }

    static final LimbRig.Ground WORLD = new LimbRig.Ground() {
        public double surface(double x, double z, double near) {
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            for (int y = (int) Math.floor(near + 1.1); y >= (int) Math.floor(near - 3); y--) if (solid(bx, y, bz)) return y + 1;
            return Double.NaN;
        }

        public double[] cast(double x0, double y0, double z0, double x1, double y1, double z1) {
            if (solid((int) Math.floor(x0), (int) Math.floor(y0), (int) Math.floor(z0))) return null;
            double px = x0, py = y0, pz = z0;
            for (int i = 1; i <= 400; i++) {
                double t = i / 400.0, x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t, z = z0 + (z1 - z0) * t;
                int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
                if (solid(bx, by, bz)) {
                    int ox = (int) Math.floor(px), oy = (int) Math.floor(py), oz = (int) Math.floor(pz);
                    double nx = 0, ny = 0, nz = 0;
                    if (ox != bx) nx = ox > bx ? 1 : -1;
                    else if (oy != by) ny = oy > by ? 1 : -1;
                    else nz = oz > bz ? 1 : -1;
                    if (nx != 0) x = nx > 0 ? bx + 1 : bx;
                    if (ny != 0) y = ny > 0 ? by + 1 : by;
                    if (nz != 0) z = nz > 0 ? bz + 1 : bz;
                    return new double[]{x, y, z, nx, ny, nz};
                }
                px = x;
                py = y;
                pz = z;
            }
            return null;
        }
    };

    static final double[] WALL = {0, 0, 1};

    private static BodyGenome find(BodyPool pool, String family) {
        for (long seed = 0; seed < 4000; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            if (g.growths().stream().anyMatch(gr -> gr.part().startsWith("wings"))) continue;
            if (BodyAssembly.assemble(pool, g).family().equals(family)) return g;
        }
        throw new AssertionError("no " + family + " body");
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    @Test
    void aCentipedeTurnsOntoTheWallAndCeilingAndBackUpright() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, find(pool, "many"));
        SurfaceFrame s = new SurfaceFrame(body);
        assertTrue(s.liesDown());
        for (int t = 0; t < 10; t++) s.tick(SurfaceFrame.Mode.GROUND, null, 180, 0);
        assertFalse(s.turned(), "on the floor it stays exactly upright");

        for (int t = 0; t < 60; t++) s.tick(SurfaceFrame.Mode.WALL, WALL, 180, 0.3);
        BodyFrame f = s.frame(0, 1, -2.7, 180, 1f);
        assertTrue(dot(f.up(), WALL) > 0.95, "its back faces out of the wall: " + java.util.Arrays.toString(f.up()));
        double[] head = f.toWorld(0, 0, -16);
        double[] tail = f.toWorld(0, 0, 0);
        assertTrue(head[1] > tail[1] + 0.9 * body.scale(), "head first up the wall");
        assertArrayEquals(WALL, s.surfaceUp(), 1e-9);

        for (int t = 0; t < 60; t++) s.tick(SurfaceFrame.Mode.CEILING, null, 180, 0.5);
        assertTrue(s.frame(0, 2, 0, 180, 1f).up()[1] < -0.95, "upside down under the ceiling");
        assertArrayEquals(new double[]{0, -1, 0}, s.surfaceUp(), 1e-9);

        for (int t = 0; t < 80; t++) s.tick(SurfaceFrame.Mode.GROUND, null, 180, 0);
        s.tick(SurfaceFrame.Mode.GROUND, null, 180, 0);
        assertFalse(s.turned(), "back on the floor it settles exactly upright again");
        assertNull(s.surfaceUp());
    }

    @Test
    void aCentipedesFeetHoldOnToTheWall() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = find(pool, "many");
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
        LimbRig rig = new LimbRig(limbs, body.family());
        SurfaceFrame s = new SurfaceFrame(body);
        double y = 1.5;
        for (int t = 0; t < 80; t++) {
            y += 0.04;
            s.tick(SurfaceFrame.Mode.WALL, WALL, 180, 0.3);
            BodyFrame f = s.frame(0.5, y, -2.7, 180, 1f);
            rig.hold(s.homeRaise(), s.hug());
            rig.tick(f, new double[]{0, 0.04, 0}, s.surfaceUp(), true, false, g.gait(), WORLD);
        }
        assertTrue(rig.placed());
        int onWall = 0;
        for (int i = 0; i < limbs.size(); i++) {
            if (rig.stepping(i)) continue;
            double[] foot = rig.foot(i, 1f);
            assertEquals(-3, foot[2], 0.05, "planted foot " + i + " on the wall's face");
            onWall++;
        }
        assertTrue(onWall >= limbs.size() / 2, "most feet hold on while it climbs");
    }

    @Test
    void aClimbersHandsGripTheWallAboveItsShoulders() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, find(pool, "biped"));
        List<BodyLimbs.Limb> arms = BodyLimbs.reaching(body);
        assertFalse(arms.isEmpty());
        HandRig hands = new HandRig(arms);
        BodyFrame f = new BodyFrame(0.5, 2, -3 + 0.3, 180, body.scale());
        for (int t = 0; t < 12; t++) hands.tick(f, 0, 0, 0, false, false, WORLD, WALL);
        double k = body.scale() / 16.0;
        int gripping = 0;
        for (int i = 0; i < hands.size(); i++) {
            if (!hands.braced(i)) continue;
            gripping++;
            double[] hand = hands.hand(i, 1f);
            BodyLimbs.Limb arm = arms.get(i);
            double[] shoulder = f.toWorld(arm.hip()[0], arm.hip()[1], arm.hip()[2]);
            assertTrue(hand[2] < -3 + arm.drop() * k + 0.1, "hand " + i + " is at the wall: " + hand[2]);
            assertTrue(hand[1] > shoulder[1], "hand " + i + " reaches up past its shoulder");
        }
        assertTrue(gripping > 0, "it takes hold of the wall");
        // Off the wall again it lets go of the face.
        for (int t = 0; t < 12; t++) hands.tick(new BodyFrame(0.5, 0, 3, 180, body.scale()), 0, 0, 0, false, false, WORLD);
        for (int i = 0; i < hands.size(); i++) {
            if (hands.braced(i)) assertTrue(hands.hand(i, 1f)[2] > -2, "no hand left on the wall behind it");
        }
    }

    @Test
    void wingsWorkHardestHoveringAndClimbingAndRestGlidingDown() {
        double cruise = 0.2;
        double hover = BodyAnimator.effort(0, 0, cruise, 0);
        double level = BodyAnimator.effort(cruise, 0, cruise, 0);
        double climb = BodyAnimator.effort(cruise, cruise * 0.5, cruise, 0);
        double glide = BodyAnimator.effort(cruise, -cruise * 0.3, cruise, 0);
        double soar = BodyAnimator.effort(cruise, 0, cruise, 1);
        assertEquals(1, hover, 1e-9);
        assertEquals(1, climb, 1e-9);
        assertEquals(0.5, level, 1e-9);
        assertEquals(0, glide, 1e-9);
        assertTrue(soar < level - 0.3, "resting its wings cruising level: " + soar);
        assertTrue(BodyAnimator.flapRate(1) > BodyAnimator.flapRate(0));
        assertEquals(0, BodyAnimator.heave(null, 1), 1e-12);
        BodyAnimator.Flight still = new BodyAnimator.Flight(1.3, 0, 0, 0, 0, 0, 0);
        assertEquals(0, BodyAnimator.heave(still, 1), 1e-12, "no heave while its wings rest");
    }
}
