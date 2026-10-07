package com.jams.relicforge.core;

import com.jams.relicforge.core.flight.FlightMotion;
import com.jams.relicforge.core.flight.FlightStyle;
import com.jams.relicforge.core.flight.WingRig;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.form.MeshSink;
import com.jams.relicforge.core.role.Boons;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** True Flight (rf98): styles by element, the flight's physics, the kick guard, and the wings. */
class FlightTest {
    private static final double SPEED = 14; // blocks a second

    private static FlightMotion.Input in(double pitch, double forward, boolean jump, boolean sneak, boolean beat) {
        return new FlightMotion.Input(0, pitch, forward, 0, jump, sneak, beat);
    }

    /** Runs {@code ticks} of flight as the client does: vanilla's air step, then the flight's. */
    private static double[] fly(FlightStyle s, double[] v, FlightMotion.Input input, int ticks, double[] pos) {
        for (int t = 0; t < ticks; t++) {
            v = FlightMotion.step(s, v, input, SPEED);
            for (int i = 0; i < 3; i++) pos[i] += v[i];
            // Vanilla's own drag and gravity, which the next tick takes back out.
            v = FlightMotion.undoAir(new double[]{v[0] * 0.91, (v[1] - 0.08) * 0.98, v[2] * 0.91});
        }
        return v;
    }

    @Test
    void elementsPickTheStyle() {
        assertEquals(FlightStyle.WINGS, FlightStyle.of(List.of("fire")));
        assertEquals(FlightStyle.HOVER, FlightStyle.of(List.of("psychic", "fire")));
        assertEquals(FlightStyle.SOAR, FlightStyle.of(List.of("ice")));
        assertEquals(FlightStyle.WINGS, FlightStyle.of(List.of()));
        assertTrue(Boons.get("flight").isPresent());
        assertEquals(Boons.Usage.SUSTAINED, Boons.get("flight").get().usage());
    }

    @Test
    void undoAirTakesBackVanillasStep() {
        double[] v = {0.3, 0.2, -0.1};
        double[] back = FlightMotion.undoAir(new double[]{v[0] * 0.91, (v[1] - 0.08) * 0.98, v[2] * 0.91});
        for (int i = 0; i < 3; i++) assertEquals(v[i], back[i], 1e-9);
    }

    @Test
    void hoverHoldsItsHeightClimbsAndSinks() {
        double[] pos = {0, 10, 0};
        fly(FlightStyle.HOVER, new double[]{0, 0, 0}, in(0, 0, false, false, false), 60, pos);
        assertEquals(10, pos[1], 0.05, "holds height");
        fly(FlightStyle.HOVER, new double[]{0, 0, 0}, in(0, 0, true, false, false), 40, pos);
        assertTrue(pos[1] > 15, "climbs on jump: " + pos[1]);
        double before = pos[1];
        fly(FlightStyle.HOVER, new double[]{0, 0, 0}, in(0, 0, false, true, false), 40, pos);
        assertTrue(pos[1] < before - 5, "sinks on sneak");
        double[] v = fly(FlightStyle.HOVER, new double[]{0, 0, 0}, in(0, 1, false, false, false), 60, pos);
        assertEquals(FlightMotion.cruise(FlightStyle.HOVER, SPEED), Math.hypot(v[0], v[2]), 0.02, "drifts at cruise");
    }

    @Test
    void wingsGlideDownAndBeatUp() {
        double[] pos = {0, 50, 0};
        double[] v = fly(FlightStyle.WINGS, new double[]{0, 0, 0}, in(0, 1, false, false, false), 80, pos);
        assertTrue(v[1] >= -0.23 && v[1] < 0, "a slow glide down: " + v[1]);
        assertTrue(v[2] > 0.3, "carried forward");
        double y = pos[1];
        for (int i = 0; i < 6; i++) {
            v = fly(FlightStyle.WINGS, v, in(0, 1, false, false, true), 1, pos);
            v = fly(FlightStyle.WINGS, v, in(0, 1, false, false, false), FlightMotion.BEAT_EVERY - 1, pos);
        }
        assertTrue(pos[1] > y + 2, "beating climbs");
        double[] dive = fly(FlightStyle.WINGS, v, in(60, 0, false, true, false), 30, pos);
        assertTrue(dive[1] < -0.8, "folded wings dive");
    }

    @Test
    void soaringDivesForSpeedAndPullsUp() {
        double[] pos = {0, 100, 0};
        double cruise = FlightMotion.cruise(FlightStyle.SOAR, SPEED);
        double[] v = fly(FlightStyle.SOAR, new double[]{0, 0, cruise}, in(50, 0, false, false, false), 40, pos);
        double fast = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        assertTrue(fast > cruise * 1.2, "a dive gathers speed");
        assertTrue(fast <= cruise * 1.5 + 1e-9, "but not past the cap");
        boolean climbed = false;
        for (int t = 0; t < 40 && !climbed; t++) {
            v = fly(FlightStyle.SOAR, v, in(-30, 0, false, false, false), 1, pos);
            climbed = v[1] > 0;
        }
        assertTrue(climbed, "pulling up trades speed for height");
    }

    @Test
    void kickGuardDipsThenGivesItBack() {
        FlightMotion.KickGuard g = new FlightMotion.KickGuard();
        double y = 0;
        int dips = 0;
        for (int t = 0; t < 200; t++) {
            double vy = g.vy(0);
            if (vy < -0.03125) dips++;
            y += vy;
        }
        assertTrue(dips >= 3, "a drop at least every 80 ticks");
        assertEquals(0, y, 0.051, "and no height lost for it");
    }

    @Test
    void wingsGrowBeatShedAndFoldAway() {
        FormWorld floor = FormWorld.FLAT;
        for (String e : List.of("fire", "earth", "ice", "verdant", "blood", "necrotic", "water", "void", "corrosive")) {
            WingRig rig = WingRig.of(e, 3, 0x884422, 0x221100, 0xFFDDAA);
            double y = 3;
            for (int t = 0; t < 120; t++) {
                if (t % 10 == 0 && t < 80) rig.beat();
                WingRig.Mount m = WingRig.mount(t * 0.05, y, 0, -90, t < 60 ? 10 : 60, 1);
                rig.tick(m, 1, t < 60 ? 0 : 1, t < 60 ? 0.3 : 0.9, floor);
            }
            assertTrue(rig.spread() > 0.9, e + " opens");
            assertTrue(rig.shedCount() > 0, e + " sheds");
            final int[] n = {0};
            final double[] low = {Double.MAX_VALUE};
            MeshSink count = new MeshSink() {
                void see(double[]... ps) {
                    for (double[] p : ps) {
                        for (double c : p) assertTrue(Double.isFinite(c));
                        low[0] = Math.min(low[0], p[1]);
                    }
                    n[0]++;
                }

                public void quad(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) { see(a, b, c, d); }

                public void puff(double[] c, double r, int rgb, float alpha) { see(c); }
            };
            rig.draw(count, WingRig.mount(6, y, 0, -90, 60, 1), 0.5);
            assertTrue(n[0] > 30, e + " draws its wings");
            assertTrue(low[0] > -0.05, e + ": nothing below the floor");
            rig.leave();
            for (int t = 0; t < 400 && !rig.gone(); t++) rig.tick(WingRig.mount(6, 0, 0, -90, 0, 1), 1, 0, 0, floor);
            assertTrue(rig.gone(), e + " folds away and what it shed is gone");
        }
    }
}
