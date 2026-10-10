package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PatternTest {
    @Test
    void itLearnsWhereTheyWalkedMinedAndStood() {
        Pattern p = new Pattern();
        p.sample(1);
        p.sample(2);
        p.sample(2);
        p.sample(2);
        p.mined(9);
        p.mined(9);
        p.sample(3);
        assertArrayEquals(new long[]{1, 2, 9, 3}, p.points());
        assertArrayEquals(new byte[]{Pattern.WALK, Pattern.STAND, Pattern.MINE, Pattern.WALK}, p.flags());
        for (int i = 0; i < 100; i++) p.sample(100 + i);
        assertEquals(Pattern.KEEP, p.size());
        assertEquals(199, p.points()[Pattern.KEEP - 1], "the newest kept");
        assertEquals(0, Pattern.dwell(Pattern.WALK));
        assertTrue(Pattern.dwell(Pattern.STAND) > Pattern.dwell(Pattern.MINE));
    }
}
