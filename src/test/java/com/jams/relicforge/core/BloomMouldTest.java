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
}
