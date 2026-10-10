package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EchoTest {
    @Test
    void writingIsCutFromWhatItRead() {
        List<String> read = List.of("Welcome to Jams's farm!", "Keep out, creepers", "wheat 3 rows");
        for (long seed = 0; seed < 200; seed++) {
            String w = Echo.cutUp(read, List.of(), seed);
            assertFalse(w.isEmpty());
            assertTrue(w.matches("[A-Z0-9 ]+"), w);
            String[] words = w.split(" ");
            assertTrue(words.length <= Echo.WORDS, w);
            String all = String.join(" ", read).toUpperCase().replaceAll("[^A-Z0-9]+", " ");
            for (String word : words) assertTrue((" " + all + " ").contains(" " + word + " "), word + " in " + w);
        }
        assertEquals(Echo.cutUp(read, List.of(), 9), Echo.cutUp(read, List.of(), 9), "deterministic");
        assertEquals("", Echo.cutUp(List.of(), List.of(), 1), "nothing read, no names: nothing to write");
        assertEquals("STEVE", Echo.cutUp(List.of(), List.of("Steve"), 1), "a name alone");
        int names = 0;
        for (long seed = 0; seed < 400; seed++) if (Echo.cutUp(read, List.of("Alex"), seed).equals("ALEX")) names++;
        assertTrue(names > 50 && names < 180, "sometimes a name: " + names);
    }

    @Test
    void writingWrapsAndSurfacesForABeat() {
        for (String l : Echo.lines("THE QUICK BROWN FOX JUMPS OVER THE LAZY DOG")) assertTrue(l.length() <= Echo.LINE, l);
        assertEquals(List.of("ABCDEFGHIJKLMNOPQRSTUVWXYZ"), Echo.lines("ABCDEFGHIJKLMNOPQRSTUVWXYZ"), "a long word stays whole");
        assertEquals(0, Echo.shown(-1));
        assertEquals(0, Echo.shown(Echo.SHOWN));
        assertEquals(1, Echo.shown(Echo.SHOWN / 2.0), 1e-9);
        assertTrue(Echo.shown(2) < Echo.shown(8));
    }

    @Test
    void borrowedSoundsAreSlowedIntoAFifth() {
        for (long seed = 0; seed < 50; seed++) {
            float[] p = Echo.bend(seed);
            assertTrue(p[0] >= 0.5f && p[0] <= 0.7f);
            assertEquals(p[0] * 1.5f, p[1], 1e-6);
        }
    }
}
