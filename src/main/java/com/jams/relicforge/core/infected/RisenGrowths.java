package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mat4;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The growths a risen copy wears (outbreak thread A): its strain's Rooted growths, taken from the same Facsimile parts the
 * Bloomed are built from, put on a player model's parts instead. Only the fungus comes across: the clothes, the helmet and
 * the painted mould stay with the Bloomed (the copy wears its player's own skin and armour, and a mould overlay).
 *
 * <p>A piece's matrix takes the cube from its part's frame (pixels, Y up, facing -Z, its left on -X) to the model part's
 * own space (Y down, facing -Z, its right on -X): the body from the neck, the head from the neck, an arm from its shoulder.
 */
public final class RisenGrowths {
    private RisenGrowths() {}

    public static final int BODY = 0, HEAD = 1, LEFT_ARM = 2, RIGHT_ARM = 3;

    /** @param m row-major 4x4, part frame to model part space */
    public record Piece(int host, double[] m, BodyPart.Cube cube) {}

    private static final Map<String, List<Piece>> CACHE = new HashMap<>();

    public static synchronized List<Piece> of(BodyPool pool, BloomKind kind) {
        BloomKind rooted = new BloomKind(kind.strain(), 2, kind.biome());
        return CACHE.computeIfAbsent(rooted.key() + "@" + System.identityHashCode(pool), k -> build(pool, rooted));
    }

    private static List<Piece> build(BodyPool pool, BloomKind kind) {
        List<Piece> out = new ArrayList<>();
        BloomRecipes.Recipe r = BloomRecipes.ALL.get(kind.key());
        if (r == null) return out;
        String biome = "_" + kind.biomeId();
        for (String[] g : r.growths()) {
            if (!BloomGrowths.breakable(g[0])) continue;
            boolean head = g[1].startsWith("inf_h");
            pool.get(BodyPart.Slot.GROWTH, g[0]).ifPresent(p -> add(out, p, head ? HEAD : BODY, head ? HEAD_TO_MODEL : BODY_TO_MODEL, biome));
        }
        // (Any cut carries the same growths: the long sleeve's is taken, and only its fungus kept.)
        if (!r.armL().isEmpty()) pool.get(BodyPart.Slot.ARM, "inf_arm_long" + r.armL()).ifPresent(p -> add(out, p, LEFT_ARM, LEFT_ARM_TO_MODEL, biome));
        if (!r.armR().isEmpty()) pool.get(BodyPart.Slot.ARM, "inf_arm_long" + r.armR()).ifPresent(p -> add(out, p, RIGHT_ARM, RIGHT_ARM_TO_MODEL, biome));
        return List.copyOf(out);
    }

    private static void add(List<Piece> out, BodyPart part, int host, Mat4 toModel, String biome) {
        Map<String, Mat4> world = new HashMap<>();
        for (BodyPart.Bone b : part.bones()) {
            Mat4 parent = b.parent() == null ? Mat4.identity() : world.getOrDefault(b.parent(), Mat4.identity());
            Mat4 w = parent.translate(b.pivot()[0], b.pivot()[1], b.pivot()[2]).rotate(b.rot()[0], b.rot()[1], b.rot()[2]);
            world.put(b.name(), w);
            for (BodyPart.Cube c : b.cubes()) {
                if (!c.mat().endsWith(biome)) continue;   // fungus only
                // (A wrapped forearm's whole fibre sleeve would lie in the arm's own faces: the rings carry the look.)
                if (host >= LEFT_ARM && b.parent() != null && c.from()[0] >= -2.001 && c.to()[0] <= 2.001
                        && c.from()[2] >= -2.001 && c.to()[2] <= 2.001) continue;
                Mat4 m = toModel.mul(w);
                double[] rows = new double[16];
                for (int i = 0; i < 16; i++) rows[i] = m.get(i / 4, i % 4);
                out.add(new Piece(host, rows, c));
            }
        }
    }

    private static Mat4 flip(double sx, double tx, double ty) {
        return Mat4.identity().translate(tx, ty, 0).scale(sx, -1, 1);
    }

    private static final Mat4 BODY_TO_MODEL = flip(-1, 0, 12);
    private static final Mat4 HEAD_TO_MODEL = flip(-1, 0, 0);
    private static final Mat4 LEFT_ARM_TO_MODEL = flip(-1, 1, 0);
    /** (A right arm is the left arm's part mirrored.) */
    private static final Mat4 RIGHT_ARM_TO_MODEL = flip(1, -1, 0);
}
