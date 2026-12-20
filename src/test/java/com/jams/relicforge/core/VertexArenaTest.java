package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.gpu.VertexArena;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Round 7c: the Direct path's vertex buffer free list never overlaps, never leaks, and merges what is freed. */
class VertexArenaTest {
    @Test
    void randomFillAndFreeNeverOverlapsOrLeaks() {
        VertexArena a = new VertexArena(100_000);
        Random r = new Random(5);
        List<int[]> held = new ArrayList<>();
        boolean[] taken = new boolean[400_000];
        for (int step = 0; step < 20_000; step++) {
            if (held.isEmpty() || r.nextInt(3) > 0) {
                int count = 50 + r.nextInt(3000);
                int at = a.alloc(count);
                if (at < 0) {
                    a.grow(a.size() * 2);
                    at = a.alloc(count);
                    assertTrue(at >= 0, "fits after growing");
                }
                for (int v = at; v < at + count; v++) {
                    assertFalse(taken[v], "overlap at " + v);
                    taken[v] = true;
                }
                held.add(new int[]{at, count});
            } else {
                int[] h = held.remove(r.nextInt(held.size()));
                a.free(h[0], h[1]);
                for (int v = h[0]; v < h[0] + h[1]; v++) taken[v] = false;
            }
            if (a.size() >= 300_000 && held.size() > 40) {
                // Keep it from growing forever: drop half.
                for (int k = 0; k < held.size() / 2; k++) {
                    int[] h = held.remove(0);
                    a.free(h[0], h[1]);
                    for (int v = h[0]; v < h[0] + h[1]; v++) taken[v] = false;
                }
            }
            int sum = 0;
            for (int[] h : held) sum += h[1];
            assertEquals(sum, a.used());
        }
        for (int[] h : held) a.free(h[0], h[1]);
        assertEquals(0, a.used());
        assertEquals(1, a.freeRanges(), "everything merged back into one range");
        assertEquals(a.size(), a.largestFree());
    }

    @Test
    void doubleFreeIsCaught() {
        VertexArena a = new VertexArena(1000);
        int x = a.alloc(100);
        a.free(x, 100);
        assertThrows(IllegalStateException.class, () -> a.free(x, 100));
    }
}
