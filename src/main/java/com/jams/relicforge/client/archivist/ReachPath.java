package com.jams.relicforge.client.archivist;

import com.jams.relicforge.client.archivist.fight.FightClient;
import com.jams.relicforge.client.sky.TornSky;
import com.jams.relicforge.core.archivist.ArchivistClient;

/**
 * rf438: where an Act 1 reach's hand is, shared by the sky (which draws the arm) and the lifted ground (which hangs
 * from its finger). The arm comes in over the hole and down through it, under the screens and out to its target, the
 * hand pointing down with one finger out and hovering so only that fingertip comes down; it taps the ground, and what
 * it takes hangs from the fingertip all the way back up through the hole and out of the dome. Dome units throughout.
 */
public final class ReachPath {
    private ReachPath() {}

    /** From the wrist of a pointing hand down to its fingertip ({@link WitnessMesh#POINT_SC} times the hand). */
    public static final float POINT = WitnessMesh.POINT_LEN;
    /** How far over the hole the fingertip comes in, and how far under the screens the wrist keeps once inside. */
    static final float OVER = 1800, UNDER = 1800;
    /** The fingertip waits this far over the ground before it taps. */
    static final float POISE = 40;

    /** A reach's hand this tick: the wrist, the points the arm runs through on its way (shoulder first), the tap. */
    public static final class Pose {
        public float[] wrist;
        public float[][] via;
        /** How far the pointing finger is flicked in the tap, 0..1. */
        public float flick;
    }

    /** The fingertip on the ground: the middle of the reach, a little over its surface. */
    static float[] tap(FightClient.Reach r) {
        return TornSky.toDome(r.x(), r.groundY() + 2, r.z());
    }

    /** Over the hole (fingertip), and under the screens below it (fingertip), toward {@code tap}. */
    static float[][] hole(float[] tap) {
        float[] c = TornSky.toDome(ArchivistClient.tearX(), 0, ArchivistClient.tearZ());
        float dx = tap[0] - c[0], dz = tap[2] - c[2], d = (float) Math.hypot(dx, dz);
        float off = Math.min(DomeTear.HOLE * 0.3f, d * 0.5f);
        float x = d > 1 ? c[0] + dx / d * off : c[0], z = d > 1 ? c[2] + dz / d * off : c[2];
        float vault = DomeTear.vaultY((float) Math.hypot(x, z));
        float under = Math.max(tap[1] + POISE + 400, vault - UNDER - POINT);
        return new float[][] {{x, vault + OVER, z}, {x, under, z}};
    }

    private static float[] up(float[] p, float h) {
        return new float[] {p[0], p[1] + h, p[2]};
    }

    /** The hand at phase {@code ph} ({@link FightClient.Reach#phase}), coming from the wrist {@code from}. */
    public static Pose pose(FightClient.Reach r, float ph, float[] from) {
        float[] tap = tap(r);
        float[][] h = hole(tap);
        float[] over = up(h[0], POINT), under = up(h[1], POINT);
        Pose p = new Pose();
        int[] leg = {0};
        if (ph < 1) {
            float[] poised = up(tap, POISE + POINT);
            if (ph < 0.9f) {
                p.wrist = V.spline(new float[][] {from, over, under, poised}, V.smooth(ph / 0.9f), leg);
            } else {
                // the tap: down onto it and, as the ground comes away, that's where it stays
                float d = (ph - 0.9f) / 0.1f;
                p.wrist = up(tap, POINT + POISE * (1 - V.smooth(d)));
                p.flick = (float) Math.sin(Math.PI * d);
                leg[0] = 3;
            }
            p.via = leg[0] >= 2 ? new float[][] {over, under} : leg[0] >= 1 ? new float[][] {over} : new float[0][];
        } else {
            float[] tip = tip(r, ph, tap, h);
            p.wrist = up(tip, POINT);
            V.spline(ascent(tap, h), rise(ph), leg);
            p.via = leg[0] < 1 ? new float[][] {over, under} : leg[0] < 2 ? new float[][] {over} : new float[0][];
        }
        return p;
    }

    /** The way in for any hand reaching {@code wrist} inside the dome (over the hole, then under it), or null. */
    public static float[][] into(float[] wrist) {
        if (wrist[1] > DomeTear.vaultY((float) Math.hypot(wrist[0], wrist[2])) - 200) return null;
        return hole(wrist);
    }

    /** The fingertip on its way back up: off the ground, up under the hole, through it and away. */
    private static float[][] ascent(float[] tap, float[][] h) {
        return new float[][] {tap, h[1], h[0], up(h[0], 4000)};
    }

    /** Slow off the ground, then away. */
    private static float rise(float ph) {
        float x = Math.max(0, Math.min(1, ph - 1));
        return x * x * (3 - 2 * x) * (0.4f + 0.6f * x);
    }

    private static float[] tip(FightClient.Reach r, float ph, float[] tap, float[][] h) {
        return ph <= 1 ? tap : V.spline(ascent(tap, h), rise(ph), null);
    }

    /**
     * How far what the reach took has been carried from where it was, world blocks {x, y, z}, or null once it is out
     * of the dome (or the reach is over).
     */
    public static double[] carried(FightClient.Reach r, long now, float partial) {
        float ph = r.phase(now, partial);
        if (ph >= 2) return null;
        float[] tap = tap(r);
        float[] tip = tip(r, ph, tap, hole(tap));
        if (tip[1] > DomeTear.vaultY((float) Math.hypot(tip[0], tip[2])) + 200) return null;
        float sp = TornSky.stretch();
        return new double[] {(tip[0] - tap[0]) * sp, tip[1] - tap[1], (tip[2] - tap[2]) * sp};
    }
}
