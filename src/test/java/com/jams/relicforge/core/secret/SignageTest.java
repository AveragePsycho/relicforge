package com.jams.relicforge.core.secret;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SignageTest {
    @Test
    void theClockHandSitsUnderTheWordForTheTimeOfDayNow() {
        for (long t = 0; t < 24000; t += 50) {
            int quarter = (int) Math.floor(Signage.hand(t) * 4 + 0.5) % 4;   // the word the hand is nearest
            assertEquals(Word.time(SealRules.timeOfDay(t)), Signage.DIAL[quarter], "at " + t);
        }
    }

    @Test
    void everyVerbHasAPictogramAndEveryLevelAPlacard() {
        for (Word v : Signage.VERBS) assertNotNull(Signage.pictogram(v), v.name());
        for (String id : Word.LEVEL_IDS) {
            assertNotNull(Signage.level(id), id);
            for (double r = 0; r < 1; r += 0.1) {
                int[] p = Signage.placard(id, r);
                assertNotNull(Signage.pictogram(Word.values()[p[0]]));
            }
        }
    }

    @Test
    void numbersAreTheirDigits() {
        assertArrayEquals(new Word[] {Word.TWO, Word.ONE, Word.FOUR}, Signage.digits(214));
    }
}
