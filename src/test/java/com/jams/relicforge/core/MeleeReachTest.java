package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.MeleeReach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** A plain blow lands where its hands can get to, not where its hitbox says. */
class MeleeReachTest {
    static final double SLACK = MeleeReach.SLACK, TOUCH = MeleeReach.TOUCH;

    /** How far in front of the body (edge to edge, blocks) a player-sized box can stand and still be hit. */
    static double frontGap(MeleeReach m, BodyStats s, double scale, double yaw) {
        BodyFrame f = new BodyFrame(10, 64, -3, yaw, scale);
        double ahead = Math.toRadians(yaw);
        double lo = 0, hi = 8;
        for (int i = 0; i < 40; i++) {
            double d = (lo + hi) / 2, c = s.width() / 2 + 0.3 + d;
            // Minecraft facing: yaw 0 looks along +Z, 90 along -X.
            double x = f.x() - Math.sin(ahead) * c, z = f.z() + Math.cos(ahead) * c;
            double[] min = {x - 0.3, f.y(), z - 0.3}, max = {x + 0.3, f.y() + 1.8, z + 0.3};
            if (m.reaches(f, min, max, SLACK)) lo = d;
            else hi = d;
        }
        return lo;
    }

    @Test
    void blowsLandNoFurtherThanVanillaAndUsuallyFarShort() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        double sumOld = 0, sumNew = 0, worstOld = 0, worstNew = 0;
        int n = 0, armless = 0;
        for (long seed = 0; seed < 600; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 31 + 5);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            BodyStats s = BodyStats.of(pool, g, a);
            MeleeReach m = MeleeReach.of(a);
            assertFalse(m.strikers().isEmpty(), g.toJson());
            if (g.armL() == null && g.armR() == null) armless++;
            // Vanilla 1.20.1: centre to the target's feet within sqrt((2w)^2 + target width).
            double old = Math.sqrt(Math.pow(2 * s.width(), 2) + 0.6) - s.width() / 2 - 0.3;
            double now = frontGap(m, s, a.scale(), 0);
            assertTrue(Double.isFinite(now));
            assertEquals(now, frontGap(m, s, a.scale(), 137), 0.15, "facing doesn't change its reach: " + g.toJson());
            // The entity never hits further than vanilla would have: its arms only take reach away.
            now = Math.min(now, old);
            sumOld += old;
            sumNew += now;
            worstOld = Math.max(worstOld, old);
            worstNew = Math.max(worstNew, now);
            n++;
        }
        System.out.printf("  melee gap past its own edge: vanilla avg %.2f max %.2f -> arms avg %.2f max %.2f (%d armless)%n",
                sumOld / n, worstOld, sumNew / n, worstNew, armless);
        assertTrue(sumNew < sumOld * 0.7, "shorter on the whole");
        assertTrue(worstNew < 2.8, "no body reaches absurdly far: " + worstNew);
    }

    @Test
    void aBodyCanStillHitWhatsPressedUpAgainstIt() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 600; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 17 + 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            BodyStats s = BodyStats.of(pool, g, a);
            MeleeReach m = MeleeReach.of(a);
            BodyFrame f = new BodyFrame(0, 0, 0, 0, a.scale());
            double c = s.width() / 2 + 0.3 + 0.05;
            double[] min = {-0.3, 0, c - 0.3}, max = {0.3, 1.8, c + 0.3};
            double hw = s.width() / 2;
            boolean pressed = MeleeReach.touching(new double[]{-hw, 0, -hw}, new double[]{hw, s.height(), hw}, min, max, TOUCH);
            assertTrue(m.reaches(f, min, max, SLACK) || pressed, "can't hit a player touching it: gap " + m.gap(f, min, max) + " " + g.toJson());
        }
    }
}
