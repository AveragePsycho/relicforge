package com.jams.relicforge.core.shape;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.Mat4;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One Facsimile part laid out on its own, to be grafted onto a player: its bones in the part's space (Facsimile
 * space: Y up, front -Z, left on -X; pixels), rooted where the part attaches. Arms are written for the left side;
 * {@code mirror} gives the right one, as {@link BodyAssembly} does. Each bone keeps the low end of its stretch, so a
 * graft is the same on everyone.
 */
public final class Graft {
    private Graft() {}

    /**
     * @param parent index of the parent bone, -1 for a root
     * @param pivot  where it hangs in its parent's space (in the part's space for a root), already stretched
     * @param rot    rest turn, degrees (Z, then Y, then X)
     * @param chain  0 upper, 1 lower, 2 end for limb bones; later bones count on
     */
    public record Bone(String name, int parent, double[] pivot, double[] rot, double stretch, String role, int chain,
                       List<BodyPart.Cube> cubes) {}

    public static List<Bone> of(BodyPart part, boolean mirror) {
        List<Bone> out = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        int chain = 0;
        for (BodyPart.Bone b : part.bones()) {
            boolean root = b.parent() == null;
            int parent = root ? -1 : index.getOrDefault(b.parent(), -1);
            double parentStretch = parent < 0 ? 1 : out.get(parent).stretch();
            double[] pivot = {b.pivot()[0], b.pivot()[1] * parentStretch, b.pivot()[2]};
            double[] rot = b.rot().clone();
            double stretch = b.stretch() == null || b.stretch().length == 0 ? 1 : b.stretch()[0];
            List<BodyPart.Cube> cubes = b.cubes();
            if (mirror) {
                pivot[0] = -pivot[0];
                rot[1] = -rot[1];
                rot[2] = -rot[2];
                cubes = BodyAssembly.mirrored(cubes);
            }
            int c = switch (b.role()) {
                case "upper" -> 0;
                case "lower" -> 1;
                case "end" -> 2;
                default -> chain;
            };
            index.put(b.name(), out.size());
            out.add(new Bone(b.name(), parent, pivot, rot, stretch, b.role(), c, cubes));
            chain++;
        }
        return out;
    }

    /**
     * Every bone's frame: {@code root} times the chain of pivots and turns down to it, each turn plus that bone's
     * entry in {@code extra} (degrees about X, Y, Z; may be null), and each bone's cubes lengthened along Y by
     * {@code lengthen} as well as its own stretch (a whip paying out).
     */
    public static Mat4[] frames(List<Bone> bones, Mat4 root, double[][] extra, double[] lengthen) {
        return frames(bones, root, extra, lengthen, null);
    }

    /**
     * As above, each bone also grown to its share in {@code grow} (from {@link #knit}; null for fully grown): a bone
     * part-grown is drawn that much smaller about its pivot, and what hangs from it with it.
     */
    public static Mat4[] frames(List<Bone> bones, Mat4 root, double[][] extra, double[] lengthen, double[] grow) {
        Mat4[] f = new Mat4[bones.size()];
        for (int i = 0; i < bones.size(); i++) {
            Bone b = bones.get(i);
            Mat4 base = b.parent() < 0 ? root : f[b.parent()];
            double pay = b.parent() < 0 || lengthen == null ? 1 : lengthen[b.parent()];
            double[] e = extra == null ? null : extra[i];
            double rx = b.rot()[0] + (e == null ? 0 : e[0]), ry = b.rot()[1] + (e == null ? 0 : e[1]), rz = b.rot()[2] + (e == null ? 0 : e[2]);
            f[i] = base.translate(b.pivot()[0], b.pivot()[1] * pay, b.pivot()[2]).rotate(rx, ry, rz);
            if (grow != null && grow[i] < 1) {
                double g = Math.max(KNIT_MIN, grow[i]);
                f[i] = f[i].scale(g, g, g);
            }
        }
        return f;
    }

    /** How small a bone not yet begun is drawn (a speck rather than a matrix with no size). */
    public static final double KNIT_MIN = 0.02;

    /** How many bones' worth of knitting overlap: each bone starts growing before the one above it has finished. */
    private static final double KNIT_OVERLAP = 1.5;

    /**
     * How far each bone has grown when the whole graft is {@code k} (0..1) knit: the root first and each bone after its
     * parent, so sinew pours out of the shoulder and down to the claws rather than the whole arm swelling at once.
     * All 0 at k 0, all 1 at k 1; never more grown than its parent.
     */
    public static double[] knit(List<Bone> bones, double k) {
        int[] depth = new int[bones.size()];
        int deepest = 0;
        for (int i = 0; i < bones.size(); i++) {
            int p = bones.get(i).parent();
            depth[i] = p < 0 ? 0 : depth[p] + 1;
            deepest = Math.max(deepest, depth[i]);
        }
        double t = Math.max(0, Math.min(1, k)) * (deepest + KNIT_OVERLAP);
        double[] out = new double[bones.size()];
        for (int i = 0; i < out.length; i++) out[i] = Math.max(0, Math.min(1, (t - depth[i]) / KNIT_OVERLAP));
        return out;
    }

    /** Whether a bone is still too small to be worth drawing. */
    public static boolean unborn(double[] grow, int i) {
        return grow != null && grow[i] <= KNIT_MIN;
    }

    /** How long the part hangs, pixels: from its root to the far end of its lowest cube at rest. */
    public static double length(List<Bone> bones) {
        Mat4[] f = frames(bones, Mat4.identity(), null, null);
        double low = 0;
        for (int i = 0; i < bones.size(); i++) {
            Bone b = bones.get(i);
            for (BodyPart.Cube c : b.cubes()) {
                for (int k = 0; k < 8; k++) {
                    double x = (k & 1) == 0 ? c.from()[0] : c.to()[0];
                    double y = ((k & 2) == 0 ? c.from()[1] : c.to()[1]) * b.stretch();
                    double z = (k & 4) == 0 ? c.from()[2] : c.to()[2];
                    low = Math.min(low, f[i].apply(x, y, z)[1]);
                }
            }
        }
        return -low;
    }
}
