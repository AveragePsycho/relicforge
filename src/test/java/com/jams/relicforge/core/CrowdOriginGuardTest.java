package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.gpu.OriginGuard;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Round 7 fix: the Flywheel crowd lets go of its instances the frame before Flywheel moves its render origin. */
class CrowdOriginGuardTest {
    @Test
    void flyingOutwardReleasesOnceTheFrameBeforeTheMove() {
        OriginGuard g = new OriginGuard();
        int releasedAt = -1, releases = 0;
        // Flying along x at 1.5 blocks a frame from the origin.
        for (int f = 0; f < 200; f++) {
            double x = f * 1.5;
            if (g.moveComing(0, 0, 0, x, 0, 0)) {
                releases++;
                if (releasedAt < 0) releasedAt = f;
            }
            if (x > OriginGuard.MAX_ORIGIN_DISTANCE) {
                // Flywheel moves the origin on this frame: the release came before.
                assertTrue(releasedAt >= 0 && releasedAt < f, "released at " + releasedAt + ", moved at " + f);
                break;
            }
        }
        assertEquals(1, releases);
    }

    @Test
    void standingOrHoveringNearTheLineDoesNotKeepReleasing() {
        OriginGuard g = new OriginGuard();
        int releases = 0;
        for (int f = 0; f < 2000; f++) if (g.moveComing(0, 0, 0, 255, 0, 0)) releases++;
        assertEquals(0, releases, "a still camera never crosses");
        // Drifting in and out by a block a frame right at the line: at most once a QUIET_FRAMES.
        for (int f = 0; f < 600; f++) if (g.moveComing(0, 0, 0, 254 + (f % 2 == 0 ? 1.5 : -1.5), 0, 0)) releases++;
        assertTrue(releases <= 600 / OriginGuard.QUIET_FRAMES + 1, "releases " + releases);
    }

    @Test
    void afterAMoveTheSpeedStartsOver() {
        OriginGuard g = new OriginGuard();
        g.moveComing(0, 0, 0, 0, 0, 0);
        g.moved();
        // A teleport (no speed known): nothing predicted from the jump itself.
        assertFalse(g.moveComing(0, 0, 0, 100, 0, 0));
    }
}
