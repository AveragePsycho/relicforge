package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyLimbs;

import java.util.ArrayList;
import java.util.List;

/**
 * The feet a blighted creature walks on as the Hive works it (core.facsimile.LimbRig plants them): its detached legs,
 * which hang from where they last touched down, and later the chitin stilts it grows. Each is a
 * {@link BodyLimbs.Limb} in body space (pixels, Y up, front -Z, soles at 0): a vanilla model's space turned over
 * (x and y flipped, Y measured up from the model's ground).
 */
public final class Puppet {
    private Puppet() {}

    /**
     * One foot: the limb the rig plants, and what it moves: a detached part (an index into the plan's detached list) or
     * a stilt (an index into its stilts); the other is -1.
     */
    public record Foot(BodyLimbs.Limb limb, int detach, int stilt) {}

    private static final double[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /** The detached limbs that stand on the ground (legs, not arms held off it), then its stilts. */
    public static List<Foot> feet(Anatomy a, Mangle m) {
        List<Foot> out = new ArrayList<>();
        for (int k = 0; k < m.detached.size(); k++) {
            Mangle.Detach d = m.detached.get(k);
            double[] b = a.bounds[d.part()];
            if (b == null || b[4] < a.ground - 1.5) continue; // doesn't reach the ground: held up, not walked on
            double[] hip = toBody(a, a.frames[d.part()].origin());
            double[] sole = toBody(a, new double[]{(b[0] + b[3]) / 2, b[4], (b[2] + b[5]) / 2});
            double length = Math.max(1, hip[1] - sole[1]);
            int side = hip[0] < -0.5 ? -1 : hip[0] > 0.5 ? 1 : 0;
            BodyLimbs.Limb limb = new BodyLimbs.Limb(new int[]{d.part()}, BodyAssembly.Kind.LEG, side, 0,
                    new double[]{sole[0], 0, sole[2]}, 0, length, new double[]{0, 0, -1}, IDENTITY, hip, 0, length * 0.5);
            out.add(new Foot(limb, k, -1));
        }
        for (int k = 0; k < m.stilts.size(); k++) {
            Mangle.Stilt st = m.stilts.get(k);
            // Where its hip is drawn at rest (model space: the body's rest frame, grown, raised).
            double[] h = a.frames[a.body].apply(st.hip()[0], st.hip()[1], st.hip()[2]);
            double g = m.grow;
            double[] hipModel = {h[0] * g, a.ground - (a.ground - h[1]) * g - m.raise, h[2] * g};
            double[] hip = toBody(a, hipModel);
            double[] home = toBody(a, st.home());
            BodyLimbs.Limb limb = new BodyLimbs.Limb(new int[]{-1}, BodyAssembly.Kind.LEG, st.side(), 0,
                    new double[]{home[0], 0, home[2]}, 0, st.length(), new double[]{0, 0, -1}, IDENTITY, hip, 0, st.length() * 0.3);
            out.add(new Foot(limb, -1, k));
        }
        return out;
    }

    /** A point in the model's space (pixels, Y down) in body space (pixels, Y up from the ground, x flipped). */
    public static double[] toBody(Anatomy a, double[] p) {
        return new double[]{-p[0], a.ground - p[1], p[2]};
    }

    /** Body space back to the model's. */
    public static double[] toModel(Anatomy a, double[] p) {
        return new double[]{-p[0], a.ground - p[1], p[2]};
    }
}
