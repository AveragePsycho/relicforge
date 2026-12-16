package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;

import java.util.ArrayList;
import java.util.List;

/**
 * A Bloomed's growths as things that can be broken off (approved sheet: "each growth is its own gore part: shoot off the
 * sacs, plates or stalks"). Each growth on the body has a box at rest and a share of health by its size; a blow that
 * lands in a box wears it down, and when it is gone the growth comes off the body (the genome loses it). The mould
 * painted over the clothes isn't a growth that breaks.
 */
public final class BloomGrowths {
    private BloomGrowths() {}

    /** A growth's box at rest (body pixels: Y up from the soles, facing -Z, before scale) and which growth it is. */
    public record Box(int growth, double[] min, double[] max) {
        public double volume() {
            return (max[0] - min[0]) * (max[1] - min[1]) * (max[2] - min[2]);
        }
    }

    /** Blows aimed this many pixels off a growth still catch it. */
    public static final double SLACK = 1.0;

    /** Fungus can be broken off; the painted mould and what the body wore (inf_wear_*: hair, hats, a bag) can't. */
    public static boolean breakable(String part) {
        return !part.endsWith("_mould") && !part.startsWith("inf_wear_");
    }

    /**
     * The box of each breakable growth on an assembled body. Growth bones come in the genome's growth order, each part's
     * root first (every Bloomed growth part is a single bone).
     */
    public static List<Box> boxes(BodyGenome g, BodyAssembly.Assembled body) {
        List<Box> out = new ArrayList<>();
        Mat4[] world = BodyPose.fk(body, null).world();
        int growth = -1;
        List<BodyAssembly.Placed> bones = body.bones();
        double[] min = null, max = null;
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            if (p.kind() != BodyAssembly.Kind.GROWTH) continue;
            boolean root = p.parent() < 0 || bones.get(p.parent()).kind() != BodyAssembly.Kind.GROWTH;
            if (root) {
                if (min != null && breakable(g.growths().get(growth).part())) out.add(new Box(growth, min, max));
                growth++;
                min = new double[]{Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
                max = new double[]{-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            }
            if (growth < 0 || growth >= g.growths().size()) continue;
            Mat4 m = world[i].scale(1, p.stretch(), 1);
            for (BodyPart.Cube c : p.cubes())
                for (int corner = 0; corner < 8; corner++) {
                    double[] w = m.apply((corner & 1) == 0 ? c.from()[0] : c.to()[0], (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]);
                    for (int k = 0; k < 3; k++) {
                        min[k] = Math.min(min[k], w[k]);
                        max[k] = Math.max(max[k], w[k]);
                    }
                }
        }
        if (min != null && growth >= 0 && growth < g.growths().size() && min[0] != Double.MAX_VALUE
                && breakable(g.growths().get(growth).part())) out.add(new Box(growth, min, max));
        return out;
    }

    /** The first growth box a ray (body pixels) meets within {@code reach} pixels, or null. */
    public static Box struck(List<Box> boxes, double[] from, double[] dir, double reach) {
        Box best = null;
        double bestT = reach;
        for (Box b : boxes) {
            double t = enter(b, from, dir);
            if (t >= 0 && t < bestT) {
                bestT = t;
                best = b;
            }
        }
        return best;
    }

    /** Where along the ray it enters the box (with {@link #SLACK}), -1 if it misses. */
    static double enter(Box b, double[] o, double[] d) {
        double t0 = 0, t1 = Double.MAX_VALUE;
        for (int k = 0; k < 3; k++) {
            double lo = b.min()[k] - SLACK, hi = b.max()[k] + SLACK;
            if (Math.abs(d[k]) < 1e-9) {
                if (o[k] < lo || o[k] > hi) return -1;
                continue;
            }
            double a = (lo - o[k]) / d[k], c = (hi - o[k]) / d[k];
            t0 = Math.max(t0, Math.min(a, c));
            t1 = Math.min(t1, Math.max(a, c));
            if (t0 > t1) return -1;
        }
        return t0;
    }

    /** How much a growth takes before it breaks off: more for a big one, never more than half the body's own. */
    public static float health(Box b, float bodyMax) {
        return (float) Math.min(bodyMax * 0.5, 2 + Math.cbrt(b.volume()) * 1.2);
    }

    /** The same body without growth {@code index}. */
    public static BodyGenome without(BodyGenome g, int index) {
        List<BodyGenome.Growth> gs = new ArrayList<>(g.growths());
        if (index >= 0 && index < gs.size()) gs.remove(index);
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                List.copyOf(gs), g.skin(), g.gait(), g.quirks(), g.scale(), g.tint(), g.fixtures());
    }

    // --- what the moves need (outbreak thread E, core.bloom.BloomMoves) ---------------------------------------------

    /** Breakable growths on the torso and on the head of a genome: {torso, head}. */
    public static int[] count(BodyGenome g) {
        int[] n = new int[2];
        for (BodyGenome.Growth gr : g.growths()) {
            if (!breakable(gr.part())) continue;
            if (gr.socket().startsWith("inf_h")) n[1]++;
            else n[0]++;
        }
        return n;
    }

    /** Breakable growths a body of {@code kind} grows with: {torso, head}. */
    public static int[] grown(BloomKind kind) {
        BloomRecipes.Recipe r = BloomRecipes.ALL.get(kind.key());
        int[] n = new int[2];
        if (r == null) return n;
        for (String[] g : r.growths()) {
            if (!breakable(g[0])) continue;
            if (g[1].startsWith("inf_h")) n[1]++;
            else n[0]++;
        }
        return n;
    }

    /** Whether an arm part is one the strain grew (a club, a barrel, quills, a sac, a stalk), not a plain arm. */
    public static boolean grownArm(String part) {
        return part != null && (part.endsWith("_overgrown") || part.endsWith("_ashen")) && !part.contains("_wrapped");
    }
}
