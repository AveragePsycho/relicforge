package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.HuntClips;
import com.jams.relicforge.core.facsimile.BodyAssembly;

import java.util.List;

/**
 * A near Bloomed (an elite, drawn live by FacsimileModel) hunting the way the crowd does (A2): the crowd's own hunt and
 * scramble clips (HuntClips, picked per seed by ClipPick, so a body handed over from the crowd keeps its moves) laid on
 * the animator's pose for the chest, head and arms.
 *
 * <p>The legs are left to the animator: up close they stand on real footholds (LimbRig), and a sprinter's swing free on
 * their own clock. The hips are left too (turning them tips the legs). Arms and chest go over to the clip by the weight
 * ({@code anim * (1 - w) + clip * w}); the head's turn is added, so the look toward its prey stays.
 */
public final class HuntLayer {
    private HuntLayer() {}

    /** One loop of the animator's walk in limbSwing units (BodyAnimator: phase = swing * tempo * 0.6662). */
    public static double loop(double limbSwing, double tempo) {
        double u = limbSwing * tempo * 0.6662 / (2 * Math.PI);
        return u - Math.floor(u);
    }

    /**
     * Lays the hunt on {@code anim} (BodyAnimator.pose's offsets, one row per bone).
     *
     * @param t       where in its stride loop it is, 0..1
     * @param hunt    how far over to hunting it is, 0..1 (eased by the caller)
     * @param run     how much of that is the scramble rather than the hunting walk, 0..1 (eased by the caller)
     * @param scratch three doubles to work in (nothing is allocated)
     */
    public static void apply(BodyAssembly.Assembled body, double[][] anim, long seed, boolean limping, double t, double hunt,
                             double run, double[] scratch) {
        if (hunt <= 0) return;
        double w = Math.min(1, hunt);
        int walk = ClipPick.huntClip(seed, limping, false), scramble = ClipPick.scrambleClip(seed);
        double lean = HuntClips.lean(body.pitch());
        List<BodyAssembly.Placed> bones = body.bones();
        for (int i = 0; i < bones.size() && i < anim.length; i++) {
            byte role = BodyBaker.roleOf(body, i, bones.get(i));
            boolean head = role == BakedBody.HEAD;
            boolean blended = role == BakedBody.CHEST || role == BakedBody.ARM_UPPER_L || role == BakedBody.ARM_UPPER_R
                    || role == BakedBody.ARM_LOWER_L || role == BakedBody.ARM_LOWER_R;
            if (!head && !blended) continue;
            double[] o = scratch;
            o[0] = o[1] = o[2] = 0;
            if (run < 1) {
                HuntClips.part(walk, role, t, o, lean);
                if (run > 0) for (int a = 0; a < 3; a++) o[a] *= 1 - run;
            }
            if (run > 0) {
                double x = o[0], y = o[1], z = o[2];
                o[0] = o[1] = o[2] = 0;
                HuntClips.part(scramble, role, t, o, lean);
                o[0] = x + o[0] * run;
                o[1] = y + o[1] * run;
                o[2] = z + o[2] * run;
            }
            double[] p = anim[i];
            for (int a = 0; a < 3; a++) p[a] = head ? p[a] + o[a] * w : p[a] * (1 - w) + o[a] * w;
        }
    }
}
