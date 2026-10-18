package com.jams.relicforge.client.archivist;

import com.jams.relicforge.client.sky.TornSky;
import com.jams.relicforge.core.archivist.setpieces.FingerShape;
import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import net.minecraft.client.Minecraft;

/**
 * The sky's side of the Fingers (the Return reworked, Jams R2A-R4A): the arm whose finger is down comes in over the
 * hole and points that finger along the world's blocks ({@link FingerShape}, the hand at {@link FingerShape#SC}), its
 * forefinger stopping exactly at the build limit where the blocks take over; severed, the stump yanks back up through
 * the hole; the sun-eye looks at what it stares at, or at whoever cut it, flinches when hurt, and comes down into the
 * hole while it leans in. Hooks for {@link ArchivistSky} (built only from {@link ReturnClient}).
 */
final class FingerSky {
    private FingerSky() {}

    private static boolean on(int[] p) {
        return ReturnClient.piece() == SetPiece.FINGERS && p.length >= ReturnClient.F_LEN;
    }

    private static float age(int[] p, int i) {
        return p[i] < 0 ? -1 : p[i] + ReturnClient.since();
    }

    /** The core's height with the lean and the flinch on it (dome units over the floor). */
    static float core(float y) {
        int[] p = ReturnClient.points();
        if (!on(p)) return y;
        float lean = age(p, ReturnClient.F_LEAN_AGE);
        if (lean >= 0 && lean < ReturnRules.LEAN) {
            float in = clamp((lean - ReturnRules.YANK / 4f) / 50), out = clamp((ReturnRules.LEAN - lean) / 40);
            float k = V.smooth(Math.min(in, out));
            y += (ReturnRules.LEAN_CORE - y) * k;
        }
        float flinch = age(p, ReturnClient.F_FLINCH_AGE);
        if (flinch >= 0 && flinch < 40) y += 220 * (float) Math.exp(-flinch / 6) * (float) Math.sin(flinch * 0.9 + 1);
        return y;
    }

    /** The finger's arm: in over the hole and pointing its forefinger down the world's finger, or yanking back up. */
    static void hand(WitnessMesh.Look l, int[] p) {
        if (!on(p) || p[ReturnClient.F_STATE] < 0 || p[ReturnClient.F_ARM] < 0) return;
        int arm = Math.floorMod(p[ReturnClient.F_ARM], WitnessMesh.ARMS);
        double fix = ReturnClient.FIX;
        FingerShape.Pose pose = new FingerShape.Pose(p[ReturnClient.F_KX] / fix, p[ReturnClient.F_KY] / fix, p[ReturnClient.F_KZ] / fix,
                p[ReturnClient.F_YAW] / (double) ReturnClient.YAW_FIX, p[ReturnClient.F_BUCK] / fix, 0);
        double[] d = FingerShape.down(pose);
        float sc = (float) FingerShape.SC;
        int state = p[ReturnClient.F_STATE], flags = p[ReturnClient.F_FLAGS];
        float age = age(p, ReturnClient.F_AGE);
        // the forefinger leaves the palm 420 x scale under the wrist, so the wrist is that far back up its line
        float[] wrist = TornSky.toDome(pose.kx() - d[0] * 420 * sc, pose.ky() - d[1] * 420 * sc, pose.kz() - d[2] * 420 * sc);
        float sp = TornSky.stretch();
        float[] aim = norm(new float[] {(float) (d[0] / sp), (float) d[1], (float) (d[2] / sp)});
        float[][] h = ReachPath.hole(wrist);
        float[] over = {h[0][0], h[0][1], h[0][2]}, under = {h[1][0], h[1][1], h[1][2]};
        float[][] via = new float[][] {over, under};
        float flick = 0;
        if (state == 0) {
            // coming down out of the hole onto its finger as the blocks come down the world
            float k = V.smooth(clamp(age / 24));
            int[] leg = {0};
            wrist = V.spline(new float[][] {lift(over, 2000), over, under, wrist}, 0.55f + 0.45f * k, leg);
        } else if (state >= 2) {
            // severed: the stump yanked back up through the hole
            float k = state == 2 ? V.smooth(clamp(age / ReturnRules.YANK)) : 1;
            int[] leg = {0};
            wrist = V.spline(new float[][] {wrist, under, over, lift(over, 4000)}, k * 0.999f, leg);
            via = leg[0] < 1 ? new float[][] {over, under} : leg[0] < 2 ? new float[][] {over} : new float[0][];
            aim = norm(new float[] {aim[0] * (1 - k), aim[1] - k, aim[2] * (1 - k)});
            if (l.severAt == null) {
                l.severAt = new float[WitnessMesh.ARMS];
                java.util.Arrays.fill(l.severAt, Float.MAX_VALUE);
            }
            l.severAt[arm] = (float) FingerShape.PROX;
        }
        if ((flags & ReturnClient.FLICK_WARN) != 0 && state == 1) flick = 0.35f + 0.15f * (float) Math.sin(l.time * 0.6);
        if ((flags & ReturnClient.SWATTING) != 0) {
            float s = age(p, ReturnClient.F_SWAT_AGE);
            flick = s < ReturnRules.SWAT_WARN ? clamp(s / ReturnRules.SWAT_WARN) : clamp(1 - (s - ReturnRules.SWAT_WARN) / 4);
        }
        if ((flags & ReturnClient.STAGGERED) != 0) flick = -0.2f;
        if (l.aim == null) l.aim = new float[WitnessMesh.ARMS][];
        if (l.handSc == null) l.handSc = new float[WitnessMesh.ARMS];
        l.reachTo[arm] = wrist;
        l.via[arm] = via;
        l.point[arm] = Math.max(0, flick);
        l.aim[arm] = aim;
        l.handSc[arm] = sc;
    }

    /** After the body's place is settled: where the world takes over the forefinger, and where its eye looks. */
    static void after(WitnessMesh.Look l, float[] built) {
        int[] p = ReturnClient.points();
        if (!on(p)) return;
        int state = p[ReturnClient.F_STATE];
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && (state == 0 || state == 1)) l.worldTop = (mc.level.getMaxBuildHeight() - 63) - built[1];
        float[] at = null;
        if (p[ReturnClient.F_STARE] > 0) {
            float k = clamp((age(p, ReturnClient.F_STARE_AGE) - ReturnRules.STARE_WARN) / ReturnRules.STARE_SWEEP);
            double fix = ReturnClient.FIX;
            double x = p[ReturnClient.F_SX0] / fix + (p[ReturnClient.F_SX1] - p[ReturnClient.F_SX0]) / fix * k;
            double z = p[ReturnClient.F_SZ0] / fix + (p[ReturnClient.F_SZ1] - p[ReturnClient.F_SZ0]) / fix * k;
            at = TornSky.toDome(x, p[ReturnClient.F_GROUND], z);
            l.eyes = 0.9f;
        } else if (p[ReturnClient.F_LOOK_AGE] >= 0) {
            double fix = ReturnClient.FIX;
            at = TornSky.toDome(p[ReturnClient.F_LOOK_X] / fix, p[ReturnClient.F_LOOK_Y] / fix, p[ReturnClient.F_LOOK_Z] / fix);
            l.eyes = 0.8f;
        }
        if (at != null) {
            l.ex = at[0] - built[0];
            l.ey = at[1] - built[1];
            l.ez = at[2] - built[2];
        }
        float flinch = age(p, ReturnClient.F_FLINCH_AGE);
        if (flinch >= 0 && flinch < 14) l.eyes = 0.05f; // they slam shut
    }

    private static float[] lift(float[] p, float h) {
        return new float[] {p[0], p[1] + h, p[2]};
    }

    private static float[] norm(float[] v) {
        float n = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return n < 1e-6f ? new float[] {0, -1, 0} : new float[] {v[0] / n, v[1] / n, v[2] / n};
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
