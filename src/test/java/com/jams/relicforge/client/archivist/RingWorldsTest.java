package com.jams.relicforge.client.archivist;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The ring worlds (the Return fought inside, Jams 2026-10-19) never cut into each other, the sun-eye or ring four. */
class RingWorldsTest {
    /** Blocks of clear air wanted between one ring world's band and the next thing in. */
    static final float GAP = 20;

    @Test
    void bandsClearEachOtherAndTheCore() {
        float k = WitnessMesh.INSIDE;
        assertTrue((WitnessMesh.floorR(0) - WitnessMesh.CORE) * k > GAP, "ring three clears the sun-eye");
        for (int i = 0; i < WitnessMesh.WORLDS - 1; i++) {
            float gap = (WitnessMesh.floorR(i + 1) - WitnessMesh.reachOut(i)) * k;
            assertTrue(gap > GAP, "ring world " + i + " clears the next out by " + gap);
        }
        // and the body grown round them: each outer ring clear of the one inside it, the hubs clear of ring six
        for (int i = WitnessMesh.WORLDS; i < 6; i++) {
            float inner = WitnessMesh.WORLD_R[i] - WitnessMesh.RING_W[i] * WitnessMesh.RING_T / 2;
            assertTrue(inner > WitnessMesh.reachOut(i - 1) + 100, "ring " + i + " clears the ring inside it");
        }
        assertTrue(WitnessMesh.WORLD_HUB_R - WitnessMesh.HUB > WitnessMesh.reachOut(5) + 100, "the hubs clear ring six");
    }

    @Test
    void ringOneIsTheSizeTheDesignSays() {
        float round = (float) (Math.PI * 2 * WitnessMesh.floorR(2)) * WitnessMesh.INSIDE;
        assertTrue(Math.abs(round - 2048) < 1, "ring one is 2048 blocks round: " + round);
    }
}
