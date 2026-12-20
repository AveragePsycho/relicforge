package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomMould;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework R6: the Bloomed mould pass (caps, growth with stage, determinism, baked onto the full mesh only). */
class BloomMouldTest {
    private static BodyAssembly.Assembled body(BodyGenome g) throws IOException {
        return BodyAssembly.assemble(BakeMeshTest.pool(), g);
    }

    @Test
    void capsHoldAndMouldGrowsWithStage() throws IOException {
        for (BloomStrain s : BloomStrain.values()) {
            int[] total = new int[4];
            for (int stage = 1; stage <= 3; stage++) {
                for (int biome = 0; biome < 2; biome++) {
                    for (long r = 1; r <= 6; r++) {
                        long seed = new BloomKind(s, stage, biome).stamp(r * 7919L);
                        BodyGenome g = BloomBodies.genome(seed);
                        BodyBaker.Coat c = BloomMould.coat(body(g), g);
                        assertTrue(c.rects().size() <= BloomMould.MAX_RECTS, s + " " + stage);
                        assertTrue(c.tufts().size() <= BloomMould.MAX_TUFTS, s + " " + stage);
                        for (BodyBaker.Rect x : c.rects()) {
                            assertTrue(x.s0() >= 0 && x.s1() <= 1.0001 && x.s0() < x.s1() && x.t0() >= 0 && x.t1() <= 1.0001 && x.t0() < x.t1());
                            assertTrue((x.u1() - x.u0()) * 512 <= 16.01 && (x.v1() - x.v0()) * 512 <= 16.01, "rect within one tile");
                        }
                        total[stage] += c.rects().size();
                    }
                }
            }
            assertTrue(total[1] < total[2] && total[2] < total[3], s + " mould by stage " + total[1] + " " + total[2] + " " + total[3]);
        }
    }

    @Test
    void sameSeedSameCoat() throws IOException {
        long seed = new BloomKind(BloomStrain.values()[0], 2, 0).stamp(4242);
        BodyGenome g = BloomBodies.genome(seed);
        BodyBaker.Coat a = BloomMould.coat(body(g), g), b = BloomMould.coat(body(g), g);
        assertEquals(a.rects(), b.rects());
        assertEquals(a.tufts().size(), b.tufts().size());
        for (int i = 0; i < a.tufts().size(); i++) {
            assertArrayEquals(a.tufts().get(i).cube().from(), b.tufts().get(i).cube().from());
            assertArrayEquals(a.tufts().get(i).cube().to(), b.tufts().get(i).cube().to());
        }
    }

    @Test
    void bakedOnFullMeshOnly() throws IOException {
        BloomMould.install();
        long seed = new BloomKind(BloomStrain.values()[3], 3, 0).stamp(99);
        BodyPool pool = BakeMeshTest.pool();
        BodyGenome g = BloomBodies.genome(seed);
        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        BakedBody b = BodyBaker.bake(body(g), g, skin, true);
        int full = 0, lod = 0;
        for (BakedMesh m : b.full) for (int i = 0; i < m.quads; i++) if ((m.flags[i] & BakedMesh.MOULD) != 0) full++;
        int mid = 0;
        for (BakedMesh m : b.mid) for (int i = 0; i < m.quads; i++) if ((m.flags[i] & BakedMesh.MOULD) != 0) mid++;
        for (BakedMesh m : b.far) for (int i = 0; i < m.quads; i++) if ((m.flags[i] & BakedMesh.MOULD) != 0) lod++;
        assertTrue(full > 10, "a Fruiting body wears mould: " + full);
        assertTrue(mid <= full, "mid keeps at most the coat's large rects: " + mid);
        assertEquals(0, lod, "far takes the mould into its colours, not as patches");
        assertTrue(b.vertsFull <= 6000, "full mesh budget " + b.vertsFull);
    }

    @Test
    void faceDecalsAreFlaggedApartAndNeverAtMid() throws IOException {
        // Jams 2026-12-19: gore reads the eyes and mouth apart from the mould (BakedMesh.DECAL, with MOULD).
        BodyBaker.Mould before = BodyBaker.mould;
        BloomMould.install();
        try {
            BodyPool pool = BakeMeshTest.pool();
            for (BloomStrain s : new BloomStrain[]{BloomStrain.DWELLER, BloomStrain.BLIND}) {
                BodyGenome g = BloomBodies.genome(new BloomKind(s, 2, 0).stamp(3));
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                BakedBody b = BodyBaker.bake(body(g), g, skin, true);
                int decals = 0, mid = 0;
                for (BakedMesh m : b.full)
                    for (int i = 0; i < m.quads; i++)
                        if ((m.flags[i] & BakedMesh.DECAL) != 0) {
                            assertTrue((m.flags[i] & BakedMesh.MOULD) != 0, "a decal is coat too");
                            decals++;
                        }
                if (b.mid != b.full) for (BakedMesh m : b.mid) for (int i = 0; i < m.quads; i++) if ((m.flags[i] & BakedMesh.DECAL) != 0) mid++;
                assertEquals(s == BloomStrain.BLIND ? 1 : 3, decals, s + ": eyes and mouth (a Blind's eyes are under its mould)");
                assertEquals(0, mid, s + ": no face decals at mid");
            }
        } finally {
            BodyBaker.mould = before;
        }
    }

    @Test
    void liftComesInCloseBy() {
        // Jams 2026-12-19: at a block the full lift read as a shell standing off the head.
        assertEquals(1, BodyBaker.liftScale(64), 1e-6);
        assertEquals(1, BodyBaker.liftScale(48), 1e-6);
        assertTrue(BodyBaker.MOULD_LIFT * BodyBaker.liftScale(1) <= 0.011f, "about 0.01 px at a block");
        assertEquals(0, BodyBaker.liftBack(0, 0.1f), 1e-9, "body quads never move");
        assertEquals(BodyBaker.MOULD_LIFT * 0.9f, BodyBaker.liftBack(BakedMesh.MOULD, 0.1f), 1e-6);
        assertEquals(BodyBaker.DECAL_LIFT * 0.9f, BodyBaker.liftBack(BakedMesh.MOULD | BakedMesh.DECAL, 0.1f), 1e-6);
        // Decals stay over the mould at every distance.
        for (double d : new double[]{0.5, 1, 4, 16, 48, 96})
            assertTrue(BodyBaker.DECAL_LIFT * BodyBaker.liftScale(d) > BodyBaker.MOULD_LIFT * BodyBaker.liftScale(d));
    }
}
