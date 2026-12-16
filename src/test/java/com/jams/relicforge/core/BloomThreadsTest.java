package com.jams.relicforge.core;

import com.jams.relicforge.core.infected.BloomInfection.Level;
import com.jams.relicforge.core.infected.BloomThreads;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Bloom tells' layout (thread D, mockup approved 2026-12-16): more threads by level, all on the frame, a cough reaches further. */
class BloomThreadsTest {
    @Test
    void threadsGrowWithTheLevelAndStayOnTheFrame() {
        int w = 480, h = 270;
        assertTrue(BloomThreads.screen(Level.CLEAR, w, h, 1).isEmpty());
        int e = BloomThreads.screen(Level.EXPOSED, w, h, 1).size(), t = BloomThreads.screen(Level.TAKING, w, h, 1).size(),
                r = BloomThreads.screen(Level.ROOTING, w, h, 1).size();
        assertTrue(e > 0 && e < t && t < r, e + " " + t + " " + r);
        for (var px : BloomThreads.screen(Level.ROOTING, w, h, 1)) assertTrue(px.x() >= 0 && px.y() >= 0 && px.x() < w && px.y() < h);
        assertEquals(BloomThreads.screen(Level.TAKING, w, h, 9), BloomThreads.screen(Level.TAKING, w, h, 9));
    }

    @Test
    void aCoughShowsWhatRestHides() {
        var far = BloomThreads.screen(Level.TAKING, 480, 270, 3).stream().filter(p -> p.t() > 1.1f).findFirst().orElseThrow();
        assertEquals(0, BloomThreads.alpha(far, 1));
        assertTrue(BloomThreads.alpha(far, BloomThreads.COUGH_REACH) > 0);
    }

    @Test
    void handThreadsFitTheSleeve() {
        for (Level l : Level.values())
            for (var px : BloomThreads.hand(l, 16, 12, 5)) assertTrue(px.x() >= 0 && px.x() < 16 && px.y() >= 0 && px.y() < 12);
        assertTrue(BloomThreads.hand(Level.ROOTING, 16, 12, 5).size() > BloomThreads.hand(Level.TAKING, 16, 12, 5).size());
    }
}
