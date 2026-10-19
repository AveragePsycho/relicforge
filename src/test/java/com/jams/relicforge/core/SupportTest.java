package com.jams.relicforge.core;

import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.support.SupportRules;
import com.jams.relicforge.core.ui.StackGlyphs;
import com.jams.relicforge.core.visual.ShellShape;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Support powers: barrier rules, the barrier shell, thrown pieces and buff tablets. */
class SupportTest {

    @Test
    void barriersDontStackButRenewAndRegrow() {
        SupportRules.Barrier b = SupportRules.raise(null, 50, 200, 0);
        assertEquals(50, b.points(), 1e-9);
        assertEquals(1, b.fraction(), 1e-9);
        // A weaker barrier changes nothing (a cheap toggle can't keep a strong shell up).
        assertSame(b, SupportRules.raise(b, 20, 300, 10));
        SupportRules.Barrier weaker = SupportRules.raise(b, 50, 300, 10);
        assertEquals(50, weaker.points(), 1e-9);
        assertEquals(300, weaker.until(), "an equal renewal extends it");
        // Hit down to 10, then renewed by the same power: it grows back to full.
        SupportRules.Soak s = SupportRules.soak(weaker, 40);
        assertEquals(0, s.through(), 1e-9);
        assertEquals(0.2, s.after().fraction(), 1e-9);
        SupportRules.Barrier renewed = SupportRules.raise(s.after(), 50, 250, 20);
        assertEquals(1, renewed.fraction(), 1e-9);
        assertEquals(300, renewed.until(), "never shortened");
        // A stronger one replaces it outright.
        SupportRules.Barrier stronger = SupportRules.raise(renewed, 80, 100, 30);
        assertEquals(80, stronger.capacity(), 1e-9);
        // An expired barrier is replaced whatever its strength.
        assertEquals(5, SupportRules.raise(stronger, 5, 900, 400).points(), 1e-9);
    }

    @Test
    void aBarrierSoaksUntilItBreaks() {
        SupportRules.Barrier b = new SupportRules.Barrier(30, 30, 100);
        SupportRules.Soak s = SupportRules.soak(b, 45);
        assertEquals(15, s.through(), 1e-9);
        assertTrue(s.broke());
        assertFalse(s.after().up(0));
        assertEquals(7, SupportRules.soak(null, 7).through(), 1e-9);
    }

    @Test
    void barrierStrengthScalesAndIsCapped() {
        double common = SupportRules.barrierPoints(15, 1, 1, false, 200);
        double mythic = SupportRules.barrierPoints(110, 1, 1, false, 200);
        assertTrue(mythic > common && common > 30);
        assertEquals(120, SupportRules.barrierPoints(500, 1, 1, false, 200), 1e-9, "capped at 60% of the bearer's pool");
        assertEquals(120, SupportRules.capped(500, 200), 1e-9);
        assertEquals(common * SupportRules.SUSTAINED_SHARE, SupportRules.barrierPoints(15, 0.05, 1, true, 200), 1e-9,
                "a toggled barrier ignores the pulse's small intensity");
    }

    @Test
    void theShellCoversItsBearerEvenly() {
        for (double[] size : new double[][]{{0.6, 1.8}, {0.4, 0.5}, {1.4, 0.9}, {3, 4}}) {
            List<ShellShape.Plate> plates = ShellShape.layout(size[0], size[1], 1234);
            int n = plates.size();
            assertTrue(n >= ShellShape.MIN_PLATES && n <= ShellShape.MAX_PLATES);
            double[] r = ShellShape.radii(size[0], size[1]);
            for (ShellShape.Plate p : plates) {
                // On the ellipsoid, outside the hitbox, normal pointing out.
                double e = (p.x() * p.x() + p.z() * p.z()) / (r[0] * r[0]) + p.y() * p.y() / (r[1] * r[1]);
                assertEquals(1, e, 1e-6);
                assertTrue(Math.abs(Math.hypot(p.nx(), Math.hypot(p.ny(), p.nz())) - 1) < 1e-9);
                assertTrue(p.nx() * p.x() + p.ny() * p.y() + p.nz() * p.z() > 0);
                // Clear of the body (the ellipsoid inscribed in the hitbox), with room to spare.
                double body = (p.x() * p.x() + p.z() * p.z()) / sq(size[0] / 2) + p.y() * p.y() / sq(size[1] / 2);
                assertTrue(body > 1.2, "inside the body: " + body);
            }
            // No big holes: every plate has a neighbour within about two plate radii.
            for (ShellShape.Plate p : plates) {
                double nearest = Double.MAX_VALUE;
                for (ShellShape.Plate q : plates) {
                    if (q == p) continue;
                    nearest = Math.min(nearest, Math.sqrt(sq(p.x() - q.x()) + sq(p.y() - q.y()) + sq(p.z() - q.z())));
                }
                assertTrue(nearest < p.radius() * 2.6, "gap " + nearest + " vs radius " + p.radius());
            }
        }
    }

    @Test
    void hitsKnockLooseThePlateFacingTheBlow() {
        List<ShellShape.Plate> plates = ShellShape.layout(0.6, 1.8, 7);
        boolean[] gone = new boolean[plates.size()];
        int i = ShellShape.struck(plates, gone, 1, 0, 0);
        assertTrue(plates.get(i).nx() > 0.8);
        gone[i] = true;
        int j = ShellShape.struck(plates, gone, 1, 0, 0);
        assertNotEquals(i, j);
        assertTrue(plates.get(j).nx() > 0.5);
        java.util.Arrays.fill(gone, true);
        assertEquals(-1, ShellShape.struck(plates, gone, 1, 0, 0));
    }

    @Test
    void plateCountFollowsStrength() {
        assertEquals(0, ShellShape.attached(30, 0));
        assertEquals(1, ShellShape.attached(30, 0.001));
        assertEquals(15, ShellShape.attached(30, 0.5));
        assertEquals(30, ShellShape.attached(30, 1));
        assertEquals(30, ShellShape.attached(30, 1.5));
    }

    @Test
    void platesSeatInTurn() {
        assertEquals(0, ShellShape.seat(0, 0), 1e-9);
        assertEquals(1, ShellShape.seat(ShellShape.FLY_TICKS, 0), 1e-9);
        assertTrue(ShellShape.seat(4, 0) > ShellShape.seat(4, 5));
        int total = 30;
        assertEquals(1, ShellShape.seat(ShellShape.assembleTicks(total), total - 1), 1e-9);
    }

    @Test
    void throwsArcAndLand() {
        double[] a = {0, 1, 0}, b = {10, 1, 0};
        assertArrayEquals(a, ShellShape.arc(a, b, 0, 2), 1e-9);
        assertArrayEquals(b, ShellShape.arc(a, b, 1, 2), 1e-9);
        assertEquals(3, ShellShape.arc(a, b, 0.5, 2)[1], 1e-9);
        assertTrue(ShellShape.flight(30) > ShellShape.flight(2));
        assertTrue(ShellShape.lift(100) <= 2.5);
    }

    @Test
    void tabletsCircleOutsideTheBearerAndWearKnownGlyphs() {
        for (int n = 1; n <= ShellShape.MAX_TABLETS; n++) {
            for (int i = 0; i < n; i++) {
                double[] t = ShellShape.tablet(i, n, 37.5, 0.6, 1.8);
                assertTrue(Math.hypot(t[0], t[2]) > 0.3 + 0.3);
                assertTrue(Math.abs(t[1]) < 0.9);
            }
        }
        for (String id : List.of("minecraft:strength", "minecraft:speed", "minecraft:resistance", "minecraft:regeneration",
                "minecraft:haste", "minecraft:absorption", "minecraft:jump_boost", "modded:whatever")) {
            assertTrue(StackGlyphs.has(ShellShape.glyph(id)), id);
        }
    }

    @Test
    void everyElementHasAMaterial() {
        List<String> elements = new java.util.ArrayList<>(Stats.ELEMENTS);
        elements.add("");
        for (String e : elements) {
            ShellShape.Material m = ShellShape.material(e);
            assertTrue(m.glass() || m.block().startsWith("minecraft:"), e);
            assertTrue(List.of("stone", "glass", "metal", "bone", "flesh", "wood").contains(m.sound()), e + " " + m.sound());
        }
    }

    private static double sq(double v) {
        return v * v;
    }
}
