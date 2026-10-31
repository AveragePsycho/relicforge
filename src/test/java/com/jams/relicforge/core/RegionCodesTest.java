package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.RegionCodes;
import com.jams.relicforge.core.secret.HouseScript;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The House Script and the Backrooms' region codes (secrets step 1): forty distinct glyphs that read as one script, and
 * codes that move along each level's own cycle, the same steps in every region, so a player can learn what comes next.
 */
class RegionCodesTest {
    @Test
    void glyphsAreDistinctEvenMirrored() {
        Set<Integer> seen = new HashSet<>();
        for (int g = 0; g < HouseScript.COUNT; g++) {
            int m = HouseScript.mask(g);
            Set<Integer> family = new HashSet<>(java.util.List.of(m, mirror(m), flip(m), mirror(flip(m))));
            for (int form : family) assertFalse(seen.contains(form), "glyph " + g + " repeats another, mirrored or flipped");
            seen.addAll(family);
        }
    }

    @Test
    void glyphsSpanTopToBottomInThreeToSixStrokes() {
        for (int g = 0; g < HouseScript.COUNT; g++) {
            int[][] s = HouseScript.strokes(g);
            assertTrue(s.length >= 3 && s.length <= 6, "glyph " + g + " has " + s.length + " strokes");
            boolean top = false, bottom = false;
            for (int[] e : s) {
                top |= e[1] == 0 || e[3] == 0;
                bottom |= e[1] == 2 || e[3] == 2;
            }
            assertTrue(top && bottom, "glyph " + g + " doesn't reach top and bottom");
        }
    }

    @Test
    void eachSlotCyclesThroughEveryGlyph() {
        for (int slot = 0; slot < RegionCodes.LENGTH; slot++) {
            int[] next = RegionCodes.cycle(42L, "lobby", slot);
            int g = 0, n = 0;
            do { g = next[g]; n++; } while (g != 0 && n <= HouseScript.COUNT);
            assertEquals(HouseScript.COUNT, n, "slot " + slot + " isn't one cycle");
        }
    }

    @Test
    void codesStepAlongTheLevelsCycleAndIgnoreTheGenerationFlag() {
        long seed = 1234L;
        for (int rx = -3; rx <= 3; rx++) {
            for (int rz = -3; rz <= 3; rz++) {
                for (int e = 0; e < 50; e++) {
                    int[] now = RegionCodes.code(seed, "hotel", rx, rz, e), then = RegionCodes.code(seed, "hotel", rx, rz, e + 1);
                    for (int slot = 0; slot < RegionCodes.LENGTH; slot++)
                        assertEquals(RegionCodes.cycle(seed, "hotel", slot)[now[slot]], then[slot]);
                    assertArrayEquals(now, RegionCodes.code(seed, "hotel", rx, rz, e | Epochs.MODERN));
                }
            }
        }
    }

    @Test
    void codesDifferByRegionLevelAndWorld() {
        Set<Integer> codes = new HashSet<>();
        for (int rx = 0; rx < 10; rx++) for (int rz = 0; rz < 10; rz++) codes.add(RegionCodes.pack(RegionCodes.code(7L, "lobby", rx, rz, 0)));
        assertTrue(codes.size() > 95, "too many regions share a code");
        assertFalse(java.util.Arrays.equals(RegionCodes.code(7L, "lobby", 1, 1, 3), RegionCodes.code(7L, "mall", 1, 1, 3)));
        assertFalse(java.util.Arrays.equals(RegionCodes.code(7L, "lobby", 1, 1, 3), RegionCodes.code(8L, "lobby", 1, 1, 3)));
        int[] c = RegionCodes.code(7L, "lobby", -4, 9, 12);
        assertArrayEquals(c, RegionCodes.unpack(RegionCodes.pack(c)));
    }

    static int mirror(int m) {
        return remap(m, true);
    }

    static int flip(int m) {
        return remap(m, false);
    }

    /** The mask with every stroke mirrored left to right ({@code mirror}) or top to bottom. */
    static int remap(int m, boolean mirror) {
        int out = 0;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 2; c++) if ((m >> (r * 2 + c) & 1) != 0) {
            int nr = mirror ? r : 2 - r, nc = mirror ? 1 - c : c;
            out |= 1 << (nr * 2 + nc);
        }
        for (int r = 0; r < 2; r++) for (int c = 0; c < 3; c++) if ((m >> (6 + r * 3 + c) & 1) != 0) {
            int nr = mirror ? r : 1 - r, nc = mirror ? 2 - c : c;
            out |= 1 << (6 + nr * 3 + nc);
        }
        return out;
    }
}
