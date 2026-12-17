package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.IdleLife;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W2: crowd bodies pick their clips from what they do, and walk without sliding feet. */
class CrowdClipPickTest {
    private static CrowdBodies one() {
        CrowdBodies b = new CrowdBodies();
        b.add(1, 5);
        b.seed[0] = 12345L;
        return b;
    }

    /** Sets this frame's playback: walked so far, speed (blocks a tick). */
    private static void at(CrowdBodies b, double walked, float speed) {
        b.pstride[0] = walked;
        b.pspeed[0] = speed;
        b.pmoving[0] = Math.min(1, speed * 12);
    }

    @Test
    void speedPicksWalkSprintAndBlend() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        at(b, 0, 0.08f);
        p.pick(b, 0, 100, 1);
        assertEquals(ClipSet.WALK, p.a);
        assertEquals(0, p.blend);
        at(b, 1, 0.14f);
        p.pick(b, 0, 101, 1);
        assertEquals(ClipSet.WALK, p.a);
        assertEquals(ClipSet.SPRINT, p.b);
        assertEquals(0.5f, p.blend, 1e-4);
        at(b, 2, 0.3f);
        p.pick(b, 0, 102, 1);
        assertEquals(1f, p.blend, 1e-6);
        assertEquals(ClipSet.SPRINT, p.b);
        // Standing still: an idle by activity.
        at(b, 2, 0);
        b.state[0] = Horde.WANDER;
        b.act[0] = IdleLife.LEAN;
        p.pick(b, 0, 103, 1);
        assertEquals(ClipSet.IDLE_LEAN, p.a);
        // ... blended in from the walk over 6 ticks.
        assertEquals(ClipSet.WALK, p.b);
        assertEquals(1f, p.blend, 1e-6);
        p.pick(b, 0, 106, 1);
        assertEquals(0.5f, p.blend, 1e-4);
        p.pick(b, 0, 109.5f, 1);
        assertEquals(0, p.blend);
        b.state[0] = Horde.REST;
        p.pick(b, 0, 200, 1);
        assertEquals(ClipSet.IDLE_SLUMP, p.a);
    }

    @Test
    void stridePhaseRunsWithDistanceNotTime() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        at(b, 0, 0.1f);
        p.pick(b, 0, 0, 1);
        float start = p.pa;
        // Ten ticks pass, no ground covered (a stall in the samples): phase holds.
        at(b, 0, 0.1f);
        p.pick(b, 0, 10, 1);
        assertEquals(start, p.pa, 1e-6);
        // One loop's distance walked in one frame: back to the same phase.
        float loop = ClipPick.loopBlocks(ClipSet.WALK, 1, 0.1f);
        at(b, loop * 0.25, 0.1f);
        p.pick(b, 0, 10.1f, 1);
        assertEquals(0.25f, p.pa - start, 1e-4);
        // The entity's own stride: 2 pi / (0.6662 x 4) blocks a walk loop at scale 1.
        assertEquals(2.358, loop, 1e-3);
        assertEquals(1.2 + 5 * 0.2, ClipPick.loopBlocks(ClipSet.SPRINT, 1, 0.2f), 1e-5);
    }

    @Test
    void oneShotsRampInAndOut() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        at(b, 0, 0.1f);
        ClipPick.shot(b, 0, ClipSet.LUNGE, 50);
        p.pick(b, 0, 50, 1);
        assertEquals(ClipSet.LUNGE, p.c);
        assertEquals(0, p.wc, 1e-6);
        p.pick(b, 0, 51, 1);
        assertEquals(0.5f, p.wc, 1e-6);
        p.pick(b, 0, 53, 1);
        assertEquals(1f, p.wc, 1e-6);
        assertEquals(0.3f, p.pc, 1e-6);
        p.pick(b, 0, 58.5f, 1);   // 1.5 ticks left of 10
        assertEquals(0.5f, p.wc, 1e-6);
        p.pick(b, 0, 60, 1);
        assertEquals(-1, p.c);
        assertEquals(-1, b.shot[0]);
    }

    @Test
    void crawlsOnALostLegAndFallsWhenDead() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        b.lost[0] = AgentEvents.LOST_LEG_R;
        at(b, 0, 0.2f);
        p.pick(b, 0, 5, 1);
        assertEquals(ClipSet.CRAWL, p.a);
        assertEquals(0, p.blend);   // no sprint for a crawler
        b.dieAt[0] = 10;
        p.pick(b, 0, 17, 1);
        assertEquals(ClipSet.FALL, p.a);
        assertEquals(0.5f, p.pa, 1e-6);
    }

    @Test
    void limpMatchesTheGenomeGait() {
        int limps = 0;
        for (BloomStrain s : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                for (long r = 0; r < 40; r++) {
                    long seed = new BloomKind(s, stage, (int) (r & 1)).stamp(r * 7919 + 13);
                    boolean want = BloomBodies.genome(seed).gait().equals("limp");
                    assertEquals(want, ClipPick.limps(seed), "seed " + seed);
                    if (want) limps++;
                }
            }
        }
        assertTrue(limps > 0);
    }
}
