package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.LiquidShape;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Liquid bolts, splashes and puddles (rf77). */
class LiquidShapeTest {

    @Test
    void liquidElementsHaveTheirOwnLiquid() {
        assertEquals(LiquidShape.WATER, LiquidShape.of(List.of("water")));
        assertEquals(LiquidShape.BLOOD, LiquidShape.of(List.of("fire", "blood")));
        assertEquals(LiquidShape.CORROSIVE, LiquidShape.of(List.of("corrosive")));
        assertNull(LiquidShape.of(List.of("earth", "ice")));
        assertTrue(LiquidShape.BLOOD.thickness() > LiquidShape.WATER.thickness());
        assertTrue(LiquidShape.BLOOD.stainTicks() > LiquidShape.WATER.stainTicks());
        assertTrue(LiquidShape.CORROSIVE.bubbles());
    }

    @Test
    void theSphereIsClosedAndUnit() {
        LiquidShape.Mesh m = LiquidShape.icosphere(2);
        assertEquals(320, m.faces().length);
        assertEquals(162, m.vertices().length);
        for (double[] v : m.vertices()) assertEquals(1, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-9);
        // Closed: every edge is shared by exactly two faces.
        java.util.Map<Long, Integer> edges = new java.util.HashMap<>();
        for (int[] f : m.faces()) for (int i = 0; i < 3; i++) {
            int a = f[i], b = f[(i + 1) % 3];
            edges.merge(Math.min(a, b) * 1000L + Math.max(a, b), 1, Integer::sum);
        }
        for (int c : edges.values()) assertEquals(2, c);
    }

    @Test
    void aMovingBlobLeadsRoundAndTrailsATail() {
        assertEquals(1, LiquidShape.stretch(0));
        double s = LiquidShape.stretch(1.5);
        assertTrue(s > 1.5 && s <= 1.9);
        assertTrue(-LiquidShape.stretchAlong(-1, s) > LiquidShape.stretchAlong(1, s));
        assertTrue(LiquidShape.stretchAlong(1, s) > 1);
        double[] k1 = {1, 0, 0}, k2 = {0, 1, 0};
        for (double t = 0; t < 40; t += 0.7) {
            double w = LiquidShape.wobble(0.6, 0.8, 0, t, k1, k2, 0);
            assertTrue(w > 0.85 && w < 1.15);
            // Thick liquid wobbles less.
            assertTrue(Math.abs(LiquidShape.wobble(0.6, 0.8, 0, t, k1, k2, 1) - 1) <= Math.abs(w - 1) + 1e-12);
        }
    }

    @Test
    void puddlesSpreadThenSoakAwayAndCrownsRiseAndFall() {
        assertEquals(0, LiquidShape.puddleRadius(0, 1.5, 60));
        double early = LiquidShape.puddleRadius(4, 1.5, 60), mid = LiquidShape.puddleRadius(15, 1.5, 60);
        assertTrue(early > 0 && mid > early && mid <= 1.5);
        assertTrue(LiquidShape.puddleRadius(55, 1.5, 60) < mid);
        assertEquals(0, LiquidShape.puddleRadius(60, 1.5, 60));
        double[] start = LiquidShape.crown(0.5, 1, 0), peak = LiquidShape.crown(3, 1, 0);
        assertTrue(peak[2] > start[2] && peak[1] > start[1] && peak[1] > peak[0]);
        assertNull(LiquidShape.crown(LiquidShape.CROWN_TICKS, 1, 0));
        assertTrue(LiquidShape.crown(3, 1, 1)[2] < peak[2]);
        assertTrue(LiquidShape.drops(1, 1) < LiquidShape.drops(1, 0));
    }
}
