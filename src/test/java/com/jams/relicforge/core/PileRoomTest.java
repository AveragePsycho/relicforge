package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.*;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Round 7 B1 (Jams 2026-12-20: piled bodies scrambled through the wall's top block): every rig's pile clips stay in
 * {@link PileRoom}'s room, at every phase, so bodies the sim places by those numbers never sink into the wall.
 */
class PileRoomTest {
    static List<BakedBody> bodies() throws Exception {
        BodyPool pool = BakeMeshTest.pool();
        List<BakedBody> out = new ArrayList<>();
        for (BloomStrain st : BloomStrain.values()) for (int stage = 1; stage <= 3; stage++) for (int biome = 0; biome < 2; biome++)
            for (int s = 0; s < 3; s++) {
                long seed = new BloomKind(st, stage, biome).stamp(s * 977L + stage * 31L);
                BodyGenome g = BloomBodies.genome(seed);
                BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                out.add(BodyBaker.bake(body, g, skin, true));
            }
        return out;
    }

    /** The largest moves any body needs, blocks: brace back, climb back, crest back, crest up, drop forward, drop up. */
    static final float[] CAP = {0.5f, 0.5f, 0.35f, 0.2f, 0.4f, 0.2f};

    @Test
    void pileClipsNeedOnlySmallMoves() throws Exception {
        float[] worst = new float[6];
        float[] off = new float[2];
        List<String> bad = new ArrayList<>();
        String[] names = {"brace back", "climb back", "crest back", "crest up", "drop forward", "drop up"};
        for (BakedBody b : bodies()) {
            assertTrue(b.pileFit != null, "no pile fit");
            float[] m = new float[6];
            for (int k = 0; k <= 64; k++) {
                float t = k / 64f;
                PileRoom.offset(b, ClipSet.PILE_BRACE, t, off); m[0] = Math.max(m[0], off[0]);
                PileRoom.offset(b, ClipSet.PILE_CLIMB, t, off); m[1] = Math.max(m[1], off[0]);
                PileRoom.offset(b, ClipSet.PILE_CREST, t, off); m[2] = Math.max(m[2], off[0]); m[3] = Math.max(m[3], off[1]);
                PileRoom.offset(b, ClipSet.PILE_DROP, t, off); m[4] = Math.max(m[4], -off[0]); m[5] = Math.max(m[5], off[1]);
            }
            for (int i = 0; i < 6; i++) {
                worst[i] = Math.max(worst[i], m[i]);
                if (m[i] > CAP[i]) bad.add(names[i] + " " + m[i] + " seed " + b.seed);
            }
        }
        StringBuilder sb = new StringBuilder("pile moves, worst:");
        for (int i = 0; i < 6; i++) sb.append(String.format(" %s %.2f", names[i], worst[i]));
        System.out.println(sb);
        assertTrue(bad.isEmpty(), bad.size() + " over the cap, first: " + (bad.isEmpty() ? "" : bad.get(0)));
    }
}
