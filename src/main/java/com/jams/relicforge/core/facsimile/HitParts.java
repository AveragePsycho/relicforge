package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a body can be hit: a box round each piece of it (each trunk segment, each head on its
 * neck, each arm, each leg), from the body at rest, so a blow lands where the body is drawn and
 * not on a box round all of it. The entity moves a hitbox of its own round its trunk; these go
 * with it, turned with its body. Growths go with whatever they grow on.
 */
public final class HitParts {
    private HitParts() {}

    /** The most pieces a body is split into (an entity sets aside this many hitboxes when it's made). */
    public static final int SLOTS = 8;   // (kept low: every entity query in a level looks at every one)

    public enum Piece { TORSO, HEAD, ARM, LEG }

    /** How many of each piece a body keeps a box of its own for before any of them is folded away (by {@link Piece} order). */
    private static final int[] KEEP = {1, 1, 0, 2};

    /** One piece's box at rest, body pixels (Y up from its soles, facing -Z, before its scale). */
    public record Part(Piece piece, double[] min, double[] max) {
        double volume() {
            return (max[0] - min[0]) * (max[1] - min[1]) * (max[2] - min[2]);
        }

        /** Its eight corners, body pixels. */
        public double[][] corners() {
            double[][] out = new double[8][];
            for (int c = 0; c < 8; c++) {
                out[c] = new double[]{(c & 1) == 0 ? min[0] : max[0], (c & 2) == 0 ? min[1] : max[1], (c & 4) == 0 ? min[2] : max[2]};
            }
            return out;
        }
    }

    /** The body's pieces, at most {@link #SLOTS} (the smallest folded into what they hang from when there are more). */
    public static List<Part> of(BodyAssembly.Assembled body) {
        return build(body, null);
    }

    /**
     * Which piece (index into {@link #of}) each bone of the body is drawn in, -1 for a bone with no cubes under a piece
     * (gore: a limb that's gone hides every bone in its piece).
     */
    public static int[] boneSlots(BodyAssembly.Assembled body) {
        int[] out = new int[body.bones().size()];
        build(body, out);
        return out;
    }

    private static List<Part> build(BodyAssembly.Assembled body, int[] boneSlot) {
        List<BodyAssembly.Placed> bones = body.bones();
        Mat4[] world = BodyPose.fk(body, null).world();
        int n = bones.size();
        int[] root = new int[n];
        for (int i = 0; i < n; i++) root[i] = rootOf(bones, i);
        // One group per root bone, with the box of every cube under it.
        List<Integer> roots = new ArrayList<>();
        List<double[]> mins = new ArrayList<>(), maxs = new ArrayList<>();
        int[] group = new int[n];
        for (int i = 0; i < n; i++) {
            int g = roots.indexOf(root[i]);
            if (g < 0) {
                g = roots.size();
                roots.add(root[i]);
                mins.add(new double[]{Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE});
                maxs.add(new double[]{-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE});
            }
            group[i] = g;
            Mat4 m = world[i].scale(1, bones.get(i).stretch(), 1);
            for (BodyPart.Cube c : bones.get(i).cubes()) {
                for (int corner = 0; corner < 8; corner++) {
                    double[] p = m.apply((corner & 1) == 0 ? c.from()[0] : c.to()[0], (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]);
                    for (int k = 0; k < 3; k++) {
                        mins.get(g)[k] = Math.min(mins.get(g)[k], p[k]);
                        maxs.get(g)[k] = Math.max(maxs.get(g)[k], p[k]);
                    }
                }
            }
        }
        // What each group hangs from (the group of its root's parent), and whether it has anything in it.
        int[] up = new int[roots.size()];
        boolean[] gone = new boolean[roots.size()];
        for (int g = 0; g < roots.size(); g++) {
            int parent = bones.get(roots.get(g)).parent();
            up[g] = parent < 0 ? -1 : group[parent];
            gone[g] = mins.get(g)[0] > maxs.get(g)[0];
        }
        int[] fold = new int[roots.size()];
        java.util.Arrays.fill(fold, -1);
        int live = 0;
        int[] kinds = new int[Piece.values().length];
        for (int g = 0; g < roots.size(); g++) {
            if (gone[g]) continue;
            live++;
            kinds[piece(bones.get(roots.get(g)).kind()).ordinal()]++;
        }
        while (live > SLOTS) {
            // The smallest piece that hangs from another goes into it: one a body has to spare first
            // (it keeps a head and two legs of their own while it has them, to be hit where it's drawn).
            int smallest = -1;
            for (int pass = 0; pass < 2 && smallest < 0; pass++) {
                double least = Double.MAX_VALUE;
                for (int g = 0; g < roots.size(); g++) {
                    if (gone[g] || up[g] < 0) continue;
                    Piece kind = piece(bones.get(roots.get(g)).kind());
                    if (pass == 0 && kinds[kind.ordinal()] <= KEEP[kind.ordinal()]) continue;
                    double v = new Part(null, mins.get(g), maxs.get(g)).volume();
                    if (v < least) {
                        least = v;
                        smallest = g;
                    }
                }
            }
            if (smallest < 0) break;
            kinds[piece(bones.get(roots.get(smallest)).kind()).ordinal()]--;
            int into = up[smallest];
            while (gone[into] && up[into] >= 0) into = up[into];
            for (int k = 0; k < 3; k++) {
                mins.get(into)[k] = Math.min(mins.get(into)[k], mins.get(smallest)[k]);
                maxs.get(into)[k] = Math.max(maxs.get(into)[k], maxs.get(smallest)[k]);
            }
            gone[smallest] = true;
            fold[smallest] = into;
            for (int g = 0; g < roots.size(); g++) if (up[g] == smallest) up[g] = into;
            live--;
        }
        List<Part> out = new ArrayList<>();
        int[] slotOf = new int[roots.size()];
        for (int g = 0; g < roots.size(); g++) {
            slotOf[g] = -1;
            if (gone[g]) continue;
            slotOf[g] = out.size();
            out.add(new Part(piece(bones.get(roots.get(g)).kind()), mins.get(g), maxs.get(g)));
        }
        if (boneSlot != null) {
            for (int i = 0; i < n; i++) {
                int g = group[i];
                for (int guard = 0; gone[g] && fold[g] >= 0 && guard < roots.size(); guard++) g = fold[g];
                boneSlot[i] = gone[g] ? -1 : slotOf[g];
            }
        }
        return out;
    }

    /** The bone a bone's piece starts at: a trunk segment is its own; a limb, neck or head goes up to where it joins on. */
    private static int rootOf(List<BodyAssembly.Placed> bones, int i) {
        BodyAssembly.Placed p = bones.get(i);
        switch (p.kind()) {
            case TORSO:
                return i;
            case GROWTH:
                return p.parent() < 0 ? i : rootOf(bones, p.parent());
            default:
                int at = i;
                while (true) {
                    int parent = bones.get(at).parent();
                    if (parent < 0 || piece(bones.get(parent).kind()) != piece(p.kind()) || bones.get(parent).kind() == BodyAssembly.Kind.GROWTH) {
                        return at;
                    }
                    at = parent;
                }
        }
    }

    private static Piece piece(BodyAssembly.Kind kind) {
        return switch (kind) {
            case NECK, HEAD, JAW -> Piece.HEAD;
            case ARM -> Piece.ARM;
            case LEG -> Piece.LEG;
            default -> Piece.TORSO;
        };
    }
}
