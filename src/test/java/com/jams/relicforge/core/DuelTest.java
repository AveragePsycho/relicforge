package com.jams.relicforge.core;

import com.jams.relicforge.core.control.DuelRules;
import com.jams.relicforge.core.control.DuelRules.Arena;
import com.jams.relicforge.core.control.DuelRules.Part;
import com.jams.relicforge.core.control.DuelRules.Theme;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DuelTest {

    @Test
    void theElementPicksTheArena() {
        assertEquals(Theme.SCORCHED, DuelRules.theme(List.of("fire"), 1));
        assertEquals(Theme.RINK, DuelRules.theme(List.of("ice", "fire"), 7));
        assertEquals(Theme.BLOOD_PIT, DuelRules.theme(List.of("blood"), 3));
        Arena a = DuelRules.arena(List.of("earth"), 42), b = DuelRules.arena(List.of("earth"), 42);
        for (int dx = -14; dx <= 14; dx++)
            for (int dz = -14; dz <= 14; dz++)
                for (int dy = -2; dy <= 5; dy++) assertEquals(a.part(dx, dy, dz), b.part(dx, dy, dz), "same relic, same arena");
    }

    @Test
    void everyArenaIsAClosedRingWithAFloor() {
        for (long seed = 0; seed < 300; seed++) {
            Arena a = DuelRules.arena(List.of(seed % 2 == 0 ? "ice" : "fire"), seed * 7919);
            assertTrue(a.radius() >= 9 && a.radius() <= 13);
            int r = a.radius() + 1;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (!a.inside(dx, dz)) continue;
                    assertNotEquals(Part.AIR, a.part(dx, -1, dz), "floor at " + dx + "," + dz);
                    assertNotEquals(Part.AIR, a.part(dx, -2, dz));
                }
            }
            // Walk out from the centre in every direction: a wall stands before the void, full height.
            for (int i = 0; i < 64; i++) {
                double ang = Math.PI * 2 * i / 64;
                boolean walled = false;
                for (double d = 0; d < r + 1 && !walled; d += 0.25) {
                    int x = (int) Math.round(Math.cos(ang) * d), z = (int) Math.round(Math.sin(ang) * d);
                    if (a.part(x, 0, z) == Part.WALL) {
                        walled = true;
                        for (int y = 0; y < DuelRules.WALL_HEIGHT; y++) assertEquals(Part.WALL, a.part(x, y, z));
                    } else {
                        assertNotEquals(Part.AIR, a.part(x, -1, z), "a hole in the floor before the wall, seed " + seed);
                    }
                }
                assertTrue(walled, "no wall at angle " + i + ", seed " + seed);
            }
        }
    }

    @Test
    void bothArriveOnClearFloor() {
        for (long seed = 0; seed < 200; seed++) {
            Arena a = DuelRules.arena(List.of(), seed);
            for (boolean caster : new boolean[]{true, false}) {
                double[] s = a.start(caster);
                int x = (int) Math.floor(s[0]), z = (int) Math.floor(s[1]);
                assertTrue(a.inside(x, z));
                assertEquals(Part.AIR, a.part(x, 0, z));
                assertEquals(Part.AIR, a.part(x, 1, z));
            }
            double[] c = a.start(true), t = a.start(false);
            assertTrue(Math.hypot(c[0] - t[0], c[1] - t[1]) > a.radius(), "they start well apart");
        }
    }

    @Test
    void itIsLit() {
        for (Theme theme : Theme.values()) {
            for (long seed = 0; seed < 40; seed++) {
                Arena a = DuelRules.arena(List.of(), seed);
                Arena t = new Arena(theme, a.radius(), a.sides(), a.turn(), a.pillars(), a.pattern());
                int lights = 0;
                for (int dx = -14; dx <= 14; dx++)
                    for (int dz = -14; dz <= 14; dz++)
                        for (int dy = -2; dy <= 6; dy++) if (t.part(dx, dy, dz) == Part.LIGHT) lights++;
                assertTrue(lights >= 4, theme + " has " + lights + " lights");
            }
        }
    }

    @Test
    void theClockCountsDown() {
        assertEquals(60, DuelRules.secondsLeft(0, DuelRules.LIMIT_TICKS));
        assertEquals(1, DuelRules.secondsLeft(DuelRules.LIMIT_TICKS - 1, DuelRules.LIMIT_TICKS));
        assertEquals(0, DuelRules.secondsLeft(DuelRules.LIMIT_TICKS, DuelRules.LIMIT_TICKS));
    }
}
