package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The perf lead's budget for plain Bloomed bodies (2026-12-19): the full mesh, mould included, is drawn out to 64 blocks,
 * so every seed and outfit must bake to at most {@link #BUDGET} verts.
 */
class BloomVertBudgetTest {
    static final int BUDGET = 1000, SEEDS = 50;

    @Test
    void everyPlainBodyFitsTheFullMeshBudget() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        // Bake with the real mould pass whatever an earlier test left installed (BakeLodTest swaps in its own).
        BodyBaker.Mould before = BodyBaker.mould;
        com.jams.relicforge.core.infected.BloomMould.install();
        try {
            bakeAll(pool);
        } finally {
            BodyBaker.mould = before;
        }
    }

    private static void bakeAll(BodyPool pool) {
        List<String> over = new ArrayList<>();
        int worst = 0;
        String worstKey = "";
        for (BloomStrain s : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                for (int biome = 0; biome < 2; biome++) {
                    for (int i = 0; i < SEEDS; i++) {
                        long seed = new BloomKind(s, stage, biome).stamp(1000 + i * 7919L);
                        BodyGenome g = BloomBodies.genome(seed);
                        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                        BakedBody b = BodyBaker.bake(body, g, skin, true);
                        if (b.vertsFull > worst) {
                            worst = b.vertsFull;
                            worstKey = s + " " + stage + "/" + biome + " seed " + seed;
                        }
                        if (b.vertsFull > BUDGET) over.add(s + " " + stage + "/" + biome + " " + b.vertsFull + " v: " + g.torso() + " "
                                + g.armL() + " " + g.legL() + " " + g.growths().stream().map(BodyGenome.Growth::part).toList());
                    }
                }
            }
        }
        System.out.println("plain Bloomed worst full " + worst + " v (" + worstKey + ")");
        assertTrue(worst > 0 && BodyBaker.mould != null, "baked with the mould pass");
        assertTrue(over.isEmpty(), over.size() + " bodies over " + BUDGET + " v:\n" + String.join("\n", over));
    }
}
