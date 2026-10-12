package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.hegemon.CrucibleJobs;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonHealth;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonSetPiece;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.SeededRandom;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Part 3, step 5: the Crucible, what the Hegemon builds in it, its conduits and its set pieces. */
class BlightCrucibleTest {
    @Test
    void itsSizeFollowsStrain() {
        assertEquals(50, CruciblePlan.radius(100));
        assertEquals(64, CruciblePlan.radius(400));
        assertEquals(32, CruciblePlan.height(100));
        assertEquals(48, CruciblePlan.height(1000));
        assertEquals(3, CruciblePlan.conduits(100));
        assertEquals(6, CruciblePlan.conduits(900));
    }

    @Test
    void theHallIsClosedAndItsEntryOpen() {
        for (int strain : new int[]{100, 250, 400}) {
            CruciblePlan.Plan p = CruciblePlan.plan(strain, strain * 31L);
            // Walled all round, floored and roofed: every open block has hall blocks on every side.
            int r = p.radius(), w = CruciblePlan.WALL;
            for (int x = p.cx() - r - w; x <= p.cx() + r + w; x += 3) {
                for (int z = -r - w; z <= r + w; z += 3) {
                    for (int y = 0; y < p.height(); y += 3) {
                        if (p.block(x, y, z) != CruciblePlan.Block.AIR) continue;
                        for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                            assertNotEquals(CruciblePlan.Block.NONE, p.block(x + d[0], y + d[1], z + d[2]), "open to the void at " + x + "," + y + "," + z);
                        }
                    }
                }
            }
            // You come in on open floor.
            for (int y = 0; y < 3; y++) assertEquals(CruciblePlan.Block.AIR, p.block(1, y, 0));
            assertNotEquals(CruciblePlan.Block.AIR, p.block(1, -1, 0));
        }
    }

    @Test
    void conduitsRunEdgeToEdgeFromTheWallInward() {
        CruciblePlan.Plan p = CruciblePlan.plan(300, 7);
        assertEquals(5, p.conduits().size());
        for (CruciblePlan.Conduit c : p.conduits()) {
            int[] s = c.socket(), in = c.inner();
            assertTrue(p.hexDistance(s[0], s[1]) > p.radius() - 2.5, "starts at the wall");
            assertTrue(p.hexDistance(in[0], in[1]) < p.radius() * 0.35, "runs in toward the middle");
            for (int i = 1; i < c.cells().size(); i++) {
                int[] a = c.cells().get(i - 1), b = c.cells().get(i);
                assertEquals(1, Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]), "joined edge to edge");
            }
            for (int[] cell : c.cells()) {
                assertFalse(p.entry(cell[0], cell[1]), "never across the entry");
                assertEquals(CruciblePlan.Block.AIR, p.block(cell[0], 0, cell[1]), "on open floor");
            }
        }
    }

    @Test
    void itIsUnfinishedAndHasScaffolds() {
        CruciblePlan.Plan p = CruciblePlan.plan(200, 99);
        assertTrue(p.scaffolds().size() >= 6);
        int lattice = 0, comb = 0, ribTops = 0;
        for (int x = p.cx() - p.radius(); x <= p.cx() + p.radius(); x++) {
            for (int z = -p.radius(); z <= p.radius(); z++) {
                for (int y = -1; y < p.height(); y++) {
                    CruciblePlan.Block b = p.block(x, y, z);
                    if (b == CruciblePlan.Block.LATTICE) lattice++;
                    if (b == CruciblePlan.Block.COMB) comb++;
                }
            }
        }
        for (int i = 0; i < p.ribs(); i++) if (p.ribTop(i) < p.height()) ribTops++;
        assertTrue(lattice > 200, "scaffolds stand: " + lattice);
        assertTrue(comb > 50, "some light: " + comb);
        assertTrue(ribTops > p.ribs() / 2, "most ribs stop short");
    }

    @Test
    void piecesKeepTheHallsRules() {
        CruciblePlan.Plan p = CruciblePlan.plan(200, 5);
        SeededRandom rng = new SeededRandom(3);
        List<HegemonLattice.Piece> standing = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            V3 body = new V3(p.cx() + rng.nextInt(-10, 10), 0, rng.nextInt(-10, 10));
            List<V3> cores = List.of(body.add(new V3(0, 6 + rng.nextInt(18), 0)), body.add(new V3(3, 3, 0)));
            for (HegemonLattice.Piece piece : HegemonLattice.next(p, rng, cores, body, 10, standing)) {
                for (int[] b : piece.blocks()) {
                    assertTrue(p.inside(b[0], b[2]), "inside");
                    assertFalse(p.entry(b[0], b[2]), "never by the entry");
                    assertFalse(p.conduit(b[0], b[2], 0), "never on a conduit");
                    assertTrue(b[1] >= 0 && b[1] < p.ceiling(b[0], b[2]), "between floor and ceiling");
                }
                for (int k = 1; k < piece.blocks().size(); k++) assertTrue(piece.blocks().get(k)[1] >= piece.blocks().get(k - 1)[1], "built bottom up");
                List<int[]> down = piece.unbuild();
                for (int k = 1; k < down.size(); k++) assertTrue(down.get(k)[1] <= down.get(k - 1)[1], "taken down top first");
                standing.add(piece);
                if (standing.size() > HegemonLattice.MAX_STANDING) standing.remove(0);
            }
        }
        assertFalse(standing.isEmpty());
    }

    @Test
    void aRampClimbsHalfABlockAStepToItsCore() {
        CruciblePlan.Plan p = CruciblePlan.plan(200, 5);
        V3 core = new V3(p.cx() + 6, 14, 4);
        List<HegemonLattice.Piece> way = HegemonLattice.next(p, new SeededRandom(1), List.of(core), new V3(p.cx(), 0, 0), 10, List.of());
        assertFalse(way.isEmpty());
        HegemonLattice.Piece last = way.get(way.size() - 1);
        assertTrue(last.kind() == HegemonLattice.Kind.RAMP || last.kind() == HegemonLattice.Kind.BRIDGE);
        assertEquals(core.y() - 3, last.top()[1], 1.01, "its landing puts the core in reach");
        assertTrue(Math.hypot(last.top()[0] - core.x(), last.top()[2] - core.z()) < 6, "beside the core");
        // Once served, it isn't built again.
        List<HegemonLattice.Piece> again = HegemonLattice.next(p, new SeededRandom(2), List.of(core), new V3(p.cx(), 0, 0), 10, way);
        for (HegemonLattice.Piece piece : again) assertNotEquals(HegemonLattice.Kind.RAMP, piece.kind());
        // A ramp walked from its foot: never more than half a block up at a time until it runs out of room.
        HegemonLattice.Piece ramp = HegemonLattice.ramp(p, p.cx() - 20, 10, 1, 0, 8, 16, 1);
        java.util.TreeMap<Integer, Double> top = new java.util.TreeMap<>();
        for (int[] b : ramp.blocks()) if (b[2] == 10) top.merge(b[0], b[1] + (b[3] == 1 ? 0.5 : 1.0), Math::max);
        double h = 0;
        for (double t : top.values()) {
            assertTrue(t - h <= 0.5 + 1e-9, "half a block a step");
            h = t;
        }
        assertEquals(8, h, 1e-9, "up to its height");
    }

    @Test
    void routesNoticeWhenEveryWayToItsCoresIsShut() {
        CruciblePlan.Plan p = CruciblePlan.plan(100, 1);
        List<int[]> targets = HegemonLattice.around(p.cx(), 0, 3);
        assertTrue(HegemonLattice.routes(p, Set.of(), targets));
        // A ring of wall all the way round the middle shuts it in.
        Set<Long> ring = new HashSet<>();
        for (int a = 0; a < 720; a++) {
            double t = a * Math.PI / 360;
            for (double r = 9; r <= 10.5; r += 0.5) ring.add(HegemonLattice.cell(p.cx() + (int) Math.round(Math.cos(t) * r), (int) Math.round(Math.sin(t) * r)));
        }
        assertFalse(HegemonLattice.routes(p, ring, targets));
        // Columns from the floor grid never shut it in: they stand apart.
        Set<Long> cols = new HashSet<>();
        for (int[] g : p.grid()) {
            for (int[] b : HegemonLattice.column(p, g[0], g[1], 2, 6).blocks()) if (HegemonLattice.blocksFloor(b)) cols.add(HegemonLattice.cell(b[0], b[2]));
        }
        assertTrue(HegemonLattice.routes(p, cols, targets));
    }

    @Test
    void aConduitRegrowsBrokenPlatesAndCages() {
        for (long seed = 1; seed < 40; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, 220, Aspect.HOLLOW, null);
            int plate = -1;
            for (int i = 0; i < g.parts().size(); i++) {
                HegemonPart p = g.parts().get(i);
                if (p.kind() == HegemonPart.Kind.PLATE && p.parent() >= 0 && g.parts().get(p.parent()).kind() == HegemonPart.Kind.CORE) plate = i;
            }
            if (plate < 0) continue;
            HegemonHealth h = new HegemonHealth(g, 10_000, 10_000);
            int core = h.coreOf(plate);
            while (h.alive()[plate]) h.hit(plate, 50, false);
            assertFalse(h.alive()[plate]);
            assertEquals(plate, h.regrow(core));
            assertTrue(h.alive()[plate]);
            assertEquals(h.max(plate) * 0.5, h.health(plate), 1e-9);
            return;
        }
        fail("no genome with a plate on a core");
    }

    @Test
    void setPiecesComeFromItsParts() {
        int checked = 0;
        for (long seed = 1; seed <= 200; seed++) {
            HegemonGenome g = HegemonGen.generate(seed * 13, 100 + (int) (seed % 4) * 100, Aspect.HOLLOW, null);
            List<HegemonSetPiece> mine = HegemonSetPiece.of(g);
            assertEquals(mine, HegemonSetPiece.of(g), "the same every time");
            assertTrue(mine.size() >= 2 && mine.size() <= 3, "2 or 3");
            assertEquals(mine.size(), new HashSet<>(mine).size(), "no repeats");
            for (HegemonSetPiece s : mine) {
                assertTrue(s.fits(g) || s == HegemonSetPiece.ACCRETION || s == HegemonSetPiece.BLUEPRINT, s + " from what it has");
                assertNotEquals(HegemonSetPiece.TESSELLATE, s, "Tessellate waits for phase 3");
            }
            List<HegemonSetPiece> three = HegemonSetPiece.forPhase(g, 3);
            assertTrue(three.contains(HegemonSetPiece.finale(g)));
            if (g.locomotion() == HegemonGenome.Locomotion.DRIFTER) assertEquals(HegemonSetPiece.TESSELLATE, HegemonSetPiece.finale(g));
            checked++;
        }
        assertEquals(200, checked);
    }

    @Test
    void setPieceTellsAreReadable() {
        assertTrue(HegemonSetPiece.ACCRETION_TELL >= 14);
        assertTrue(HegemonSetPiece.BLUEPRINT_TELL >= 14);
        assertTrue(HegemonSetPiece.TESSELLATE_DROP >= 14);
        assertTrue(HegemonSetPiece.LANTERN_CLOSE + HegemonSetPiece.LANTERN_FLICKER >= 14);
        CruciblePlan.Plan p = CruciblePlan.plan(200, 2);
        for (HegemonSetPiece.Cell c : HegemonSetPiece.accretion(p, 4)) assertEquals(HegemonSetPiece.ACCRETION_TELL, c.punch() - c.light());
        // Each ring lights after the one outside it.
        List<HegemonSetPiece.Cell> cells = HegemonSetPiece.accretion(p, 4);
        for (HegemonSetPiece.Cell a : cells) {
            for (HegemonSetPiece.Cell b : cells) {
                if (p.hexDistance(a.x(), a.z()) > p.hexDistance(b.x(), b.z()) + CruciblePlan.GRID) assertTrue(a.light() < b.light());
            }
        }
    }

    @Test
    void theHelixTightensOnTheBeatAndItsGapTravels() {
        double r0 = HegemonSetPiece.helixRadius(50, 0);
        assertEquals(50, r0, 1e-9);
        double prev = r0;
        for (int t = 1; t <= HegemonSetPiece.HELIX_BEATS * HegemonMoves.BEAT; t++) {
            double r = HegemonSetPiece.helixRadius(50, t);
            assertTrue(r <= prev);
            if (t % HegemonMoves.BEAT != 0) assertEquals(prev, r, 1e-9, "only on the beat");
            prev = r;
        }
        assertEquals(50 * HegemonSetPiece.HELIX_INNER, prev, 1e-9);
        assertTrue(HegemonSetPiece.inGap(1.0, HegemonSetPiece.helixGap(1.0, 1, 0), HegemonSetPiece.HELIX_GAP));
        assertFalse(HegemonSetPiece.inGap(1.0, HegemonSetPiece.helixGap(1.0, 1, 40), HegemonSetPiece.HELIX_GAP));
    }

    @Test
    void theOrrerysGapsLineUpOnTheChord() {
        int chord = HegemonSetPiece.ORRERY_CHORD * HegemonMoves.BEAT;
        for (int k = 0; k < 4; k++) {
            double a = HegemonSetPiece.orreryGap(0, 0.7, k * chord);
            for (int ring = 1; ring < 3; ring++) assertTrue(HegemonSetPiece.inGap(a, HegemonSetPiece.orreryGap(ring, 0.7, k * chord), 1e-6));
        }
        // ...and not between.
        double a = HegemonSetPiece.orreryGap(0, 0.7, chord / 2.0);
        assertFalse(HegemonSetPiece.inGap(a, HegemonSetPiece.orreryGap(1, 0.7, chord / 2.0), HegemonSetPiece.ORRERY_GAP));
    }

    @Test
    void tessellatesPathIsAlwaysWalkable() {
        for (int wave = 0; wave < 20; wave++) {
            int[] from = HegemonSetPiece.hexCell(-30, 4), to = HegemonSetPiece.hexCell(0, 0);
            List<int[]> path = HegemonSetPiece.path(from, to, 42, wave);
            assertArrayEquals(from, path.get(0));
            assertArrayEquals(to, path.get(path.size() - 1));
            for (int i = 1; i < path.size(); i++) assertTrue(HegemonSetPiece.adjacent(path.get(i - 1), path.get(i)), "each cell next to the last");
        }
        assertNotEquals(HegemonSetPiece.safe(HegemonSetPiece.path(new int[]{-8, 0}, new int[]{0, 0}, 42, 0)),
                HegemonSetPiece.safe(HegemonSetPiece.path(new int[]{-8, 0}, new int[]{0, 0}, 42, 1)), "it shifts");
        // A point is in the cell whose middle is nearest.
        for (int q = -3; q <= 3; q++) for (int r = -3; r <= 3; r++) {
            double[] c = HegemonSetPiece.hexCentre(q, r);
            assertArrayEquals(new int[]{q, r}, HegemonSetPiece.hexCell(c[0] + 0.4, c[1] - 0.3));
        }
    }

    @Test
    void healingABudsReturnTopsUpItsCores() {
        HegemonGenome g = HegemonGen.generate(5, 200, Aspect.HOLLOW, null);
        HegemonHealth h = new HegemonHealth(g, 10_000, 10_000);
        h.hit(0, 1000, true);
        double before = h.cores();
        h.healCores(HegemonSetPiece.RECURSION_HEAL);
        assertTrue(h.cores() > before);
        assertTrue(h.cores() <= h.coresMax() + 1e-9);
        assertEquals(h.standing(), (int) java.util.stream.IntStream.range(0, g.parts().size()).filter(i -> HegemonBoxes.alive(g.parts(), h.cutBits())[i]).count());
    }

    // --- rf263: the Crucible reworked (Jams's answers 64B-71A) -------------------------------------------------------

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static boolean open(CruciblePlan.Block b) {
        return b == CruciblePlan.Block.AIR;
    }

    @Test
    void theRoomsAndTheUndercroftAreClosed() {
        for (int strain : new int[]{100, 300}) {
            CruciblePlan.Plan p = CruciblePlan.plan(strain, strain * 17L);
            int r = p.radius();
            for (int x = CruciblePlan.ROOM_X0 - 3; x <= p.cx() + r + 3; x++) {
                for (int z = -r - 3; z <= r + 3; z += (x < 0 ? 1 : 2)) {
                    for (int y = -CruciblePlan.UNDER - 1; y < (x < 0 ? CruciblePlan.GALLERY_TOP + 3 : 0); y++) {
                        if (!open(p.block(x, y, z))) continue;
                        for (int[] d : SIDES) {
                            assertNotEquals(CruciblePlan.Block.NONE, p.block(x + d[0], y + d[1], z + d[2]), "open to the void at " + x + "," + y + "," + z);
                        }
                    }
                }
            }
        }
    }

    @Test
    void theAntechamberLeadsInAndTheGalleryLooksIn() {
        CruciblePlan.Plan p = CruciblePlan.plan(200, 5);
        int[] s = CruciblePlan.RESPAWN;
        assertTrue(p.antechamber(s[0], s[1], s[2]));
        assertEquals(CruciblePlan.Block.AIR, p.block(s[0], 0, s[2]));
        assertEquals(CruciblePlan.Block.AIR, p.block(s[0], 1, s[2]));
        assertNotEquals(CruciblePlan.Block.AIR, p.block(s[0], -1, s[2]), "a floor to stand on");
        // A way on foot from the antechamber through the door to the entry.
        for (int x = s[0]; x <= 1; x++) {
            assertEquals(CruciblePlan.Block.AIR, p.block(x, 0, 0), "door at " + x);
            assertEquals(CruciblePlan.Block.AIR, p.block(x, 1, 0), "door at " + x);
            assertNotEquals(CruciblePlan.Block.AIR, p.block(x, -1, 0), "floor at " + x);
        }
        // The gallery's window is membrane, open air on both sides of it.
        int y = CruciblePlan.GALLERY_Y + 1;
        assertEquals(CruciblePlan.Block.MEMBRANE, p.block(-5, y, 0));
        assertTrue(p.gallery(-8, y, 0));
        assertEquals(CruciblePlan.Block.AIR, p.block(-8, y, 0));
        assertEquals(CruciblePlan.Block.AIR, p.block(2, y, 0));
        // The stair's shaft opens the gallery's floor; the gallery isn't the hall (watching it from there wakes nothing).
        assertEquals(CruciblePlan.Block.AIR, p.block(CruciblePlan.STAIR_X + 2, CruciblePlan.ANTE_TOP + 1, CruciblePlan.STAIR_Z));
        assertTrue(p.hexDistance(-8, 0) > p.radius() + 1);
    }

    @Test
    void rampsClimbOutOfTheUndercroft() {
        CruciblePlan.Plan p = CruciblePlan.plan(250, 11);
        assertEquals(3, p.ramps().size());
        for (double a : p.ramps()) {
            double ux = Math.cos(a), uz = Math.sin(a);
            double lo = 99, hi = -99, prev = Double.NaN;
            for (double t = 0; t < p.radius() * 1.2; t += 0.25) {
                double sfc = p.rampSurface(p.cx() + ux * t, p.cz() + uz * t);
                if (Double.isNaN(sfc)) continue;
                if (!Double.isNaN(prev)) assertTrue(sfc - prev <= 0.5 + 1e-9, "half a block a step at most");
                prev = sfc;
                lo = Math.min(lo, sfc);
                hi = Math.max(hi, sfc);
            }
            assertEquals(CruciblePlan.UNDER_FLOOR, lo, 1e-9, "from the undercroft's floor");
            assertEquals(0, hi, 1e-9, "up to the hall's");
        }
        // The undercroft is open under the floor, between its posts.
        int open = 0;
        for (int x = p.cx() - 20; x < p.cx() + 20; x++) if (p.block(x, CruciblePlan.UNDER_FLOOR, 7) == CruciblePlan.Block.AIR) open++;
        assertTrue(open > 20);
    }

    @Test
    void lensesAndValvesSitWhereTheyCanBeReached() {
        for (int strain : new int[]{100, 300, 600}) {
            CruciblePlan.Plan p = CruciblePlan.plan(strain, strain + 3L);
            assertFalse(p.lenses().isEmpty());
            assertTrue(p.lenses().size() <= 3);
            for (int[] l : p.lenses()) {
                assertEquals(CruciblePlan.Block.LENS, p.block(l[0], l[1], l[2]));
                assertTrue(p.hexDistance(l[0], l[2]) > p.radius(), "in the wall");
                boolean faces = false;
                for (int[] d : SIDES) faces |= p.block(l[0] + d[0], l[1] + d[1], l[2] + d[2]) == CruciblePlan.Block.AIR;
                assertTrue(faces, "it faces into the hall");
                assertFalse(p.entry(l[0], l[2]));
            }
            for (CruciblePlan.Conduit c : p.conduits()) {
                int[] v = c.valve();
                assertEquals(CruciblePlan.Block.AIR, p.block(v[0], 0, v[1]), "on open floor");
                double d = p.hexDistance(v[0], v[1]);
                assertTrue(d > p.radius() * 0.4 && d < p.radius() - 3, "mid-floor");
            }
        }
    }

    @Test
    void jobsHaveHeartsAndKeepTheRules() {
        CruciblePlan.Plan p = CruciblePlan.plan(300, 23);
        V3 body = new V3(p.cx(), 0, p.cz());
        List<HegemonLattice.Piece> standing = new ArrayList<>();
        SeededRandom rng = new SeededRandom(9);
        Set<HegemonLattice.Kind> seen = new HashSet<>();
        for (int i = 0; i < 12; i++) {
            List<HegemonLattice.Piece> next = CrucibleJobs.next(p, rng, List.of(new V3(p.cx(), 4, p.cz())), body, 10, standing, List.of(), true, 2);
            if (next.isEmpty()) break;
            for (HegemonLattice.Piece piece : next) {
                seen.add(piece.kind());
                assertFalse(piece.blocks().isEmpty());
                for (int[] b : piece.blocks()) {
                    assertTrue(p.inside(b[0], b[2]));
                    assertFalse(p.entry(b[0], b[2]));
                    assertFalse(p.conduit(b[0], b[2], 0));
                }
                int[] h = CrucibleJobs.heart(piece);
                assertEquals(piece.kind().hasHeart(), h != null);
                if (h != null) for (int[] b : piece.blocks()) assertFalse(b[0] == h[0] && b[1] == h[1] && b[2] == h[2], "its heart is its own block");
                assertTrue(CrucibleJobs.life(piece.kind()) > 0, piece.kind() + " comes down by itself");
                standing.add(piece);
            }
        }
        assertTrue(seen.containsAll(Set.of(HegemonLattice.Kind.FOUNDRY, HegemonLattice.Kind.MAST, HegemonLattice.Kind.PYLON)), "" + seen);
        assertEquals(CrucibleJobs.PYLONS, standing.stream().filter(x -> x.kind() == HegemonLattice.Kind.PYLON).count());
        // No Beam, no pylons; phase 1, no Foundry.
        List<HegemonLattice.Piece> none = new ArrayList<>();
        for (int i = 0; i < 6; i++) none.addAll(CrucibleJobs.next(p, new SeededRandom(i), List.of(), body, 10, none, List.of(), false, 1));
        assertTrue(none.stream().noneMatch(x -> x.kind() == HegemonLattice.Kind.PYLON || x.kind() == HegemonLattice.Kind.FOUNDRY));
    }

    @Test
    void itAnswersWhereYouStand() {
        CruciblePlan.Plan p = CruciblePlan.plan(200, 31);
        V3 body = new V3(p.cx(), 0, p.cz());
        double px = p.cx(), pz = p.cz() + 30;
        List<HegemonLattice.Piece> far = CrucibleJobs.next(p, new SeededRandom(1), List.of(), body, 10, List.of(),
                List.of(new CrucibleJobs.Player(px, pz, CrucibleJobs.ANSWER_AFTER, 0)), false, 1);
        assertEquals(HegemonLattice.Kind.WALL, far.get(0).kind());
        for (int[] b : far.get(0).blocks()) assertTrue(b[2] < pz && b[2] > p.cz(), "between you and it");
        List<HegemonLattice.Piece> close = CrucibleJobs.next(p, new SeededRandom(1), List.of(), body, 10, List.of(),
                List.of(new CrucibleJobs.Player(p.cx() + 9, p.cz(), 0, CrucibleJobs.ANSWER_AFTER)), false, 1);
        assertEquals(HegemonLattice.Kind.COVER, close.get(0).kind());
        for (int[] b : close.get(0).blocks()) assertTrue(Math.hypot(b[0] - (p.cx() + 9), b[2] - p.cz()) > 3, "never in your space");
    }

    @Test
    void conduitsFeedAndStarveTheirCores() {
        boolean[] lit = {true, true, true, true};
        // Four conduits, three cores: core 0 gets two.
        assertEquals(0, CrucibleJobs.feeds(3, 3));
        assertTrue(CrucibleJobs.fed(0, 3, lit));
        lit[0] = false;
        assertTrue(CrucibleJobs.fed(0, 3, lit), "still one left");
        assertFalse(CrucibleJobs.starved(0, 3, lit));
        lit[3] = false;
        assertTrue(CrucibleJobs.starved(0, 3, lit));
        assertFalse(CrucibleJobs.fed(0, 3, lit));
        // A core with no conduit of its own is never starved.
        assertFalse(CrucibleJobs.starved(4, 5, new boolean[]{false, false}));
    }

    @Test
    void accretionSpiralsInARingAtATime() {
        CruciblePlan.Plan p = CruciblePlan.plan(200, 2);
        List<HegemonSetPiece.Cell> cells = HegemonSetPiece.accretion(p, 3, 1.0);
        assertTrue(cells.size() > 8, "more than one ring");
        for (int i = 1; i < cells.size(); i++) assertEquals(HegemonSetPiece.ACCRETION_STEP, cells.get(i).light() - cells.get(i - 1).light());
        // Within a ring it goes round one way.
        double prev = -1;
        int turns = 0;
        for (int i = 0; i < Math.min(HegemonSetPiece.ACCRETION_PER_RING, cells.size()); i++) {
            HegemonSetPiece.Cell c = cells.get(i);
            double a = Math.floorMod((long) Math.round((Math.atan2(c.z() - p.cz(), c.x() - p.cx()) - 1.0) * 1e6), (long) Math.round(Math.PI * 2e6)) / 1e6;
            if (a < prev) turns++;
            prev = a;
        }
        assertEquals(0, turns);
    }
}
