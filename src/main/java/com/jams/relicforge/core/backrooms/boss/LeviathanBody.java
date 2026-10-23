package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Leviathan's body (Abyss step 5, backrooms/abyss/abyss-design.md section 5): a Sunken Facsimile that never stopped
 * growing. An eel plan {@link #MIN_LINKS} to {@link #MAX_LINKS} links long, each link a Sunken torso grown huge
 * ({@code leviathan_link}), thinning towards the tail; one of the sea heads at boss size; rows of what's left of people
 * down its flanks, mismatched and torn fins; and the building lodged in it (fixtures): a lit EXIT sign on a stalk over
 * its head (always), a lift car in its throat, a chandelier hooked through a fin, pipes down its spine, a filter screen
 * grown into its side like a gill.
 *
 * <p>The body is one ordinary genome, assembled as any Facsimile's is; the entity lays each link along its own path
 * ({@link LeviathanChain}) and the renderer moves each link's bones there ({@link Shape}).
 */
public final class LeviathanBody {
    private LeviathanBody() {}

    public static final int MIN_LINKS = 16, MAX_LINKS = 24;
    public static final String PLAN = "eel", TORSO = "leviathan_link";
    /** Its heads (design 5): a gulper, a lamprey's disc, an angler, a face in the maw. */
    public static final List<String> HEADS = List.of("gulper", "lamprey_disc", "angler", "face_in_maw");
    public static final List<String> SKINS = List.of("abyss", "pallid", "shark_hide", "torn_hide", "patchwork", "drowned_flesh");
    /** Blocks per pixel at its head, over 16 (a link's twelve pixels make five blocks). */
    public static final double SCALE = 6.6;
    /** How thick its last link is, next to its first. */
    public static final double TAPER = 0.45;
    /** Pixels from one link's middle to the next, at the head's scale. */
    public static final double LINK_PX = 12;
    /** How often each flank socket down its length carries a remnant, and each back socket a fin. */
    static final double REMNANT_CHANCE = 0.5, FIN_CHANCE = 0.4, BELLY_CHANCE = 0.3;
    static final List<String> PECS = List.of("pec_fin", "frill_fin", "arm_fin", "hand_fin", "lobe_fin", "stump");
    static final List<String> FLUKES = List.of("crescent_tail", "fan_tail", "whip_tail");
    static final List<String> DORSALS = List.of("dorsal_fin", "sail_fin", "spine_row", "second_dorsal", "barnacles", "hooks");
    static final List<String> FLANK_REMNANTS = List.of("flank_face", "rib_breach", "sunken_head", "eye_crust", "flayed_flaps",
            "belly_mouth");
    static final List<String> BACK_REMNANTS = List.of("reaching_arms", "spine_breach", "flank_face");
    static final List<String> BELLY = List.of("pelvic_fins", "trailing_legs", "belly_mouth", "photophores");
    static final String[] FLANKS = {"side_l", "side_r", "side2_l", "side2_r"};

    /** How thick link {@code i} of {@code links} is next to the first: the front stays thick, the tail thins away. */
    public static double girth(int i, int links) {
        if (links <= 1) return 1;
        return 1 - (1 - TAPER) * Math.pow(i / (double) (links - 1), 1.5);
    }

    /** Blocks per pixel on link {@code i}. */
    public static double blocksPerPx(int i, int links) {
        return SCALE * girth(i, links) / 16.0;
    }

    /** The Leviathan grown from {@code seed}: always the same one for a seed (its lair's). */
    public static BodyGenome roll(BodyPool pool, long seed) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("leviathan_body")));
        int links = r.nextInt(MIN_LINKS, MAX_LINKS);
        String head = r.pick(have(pool, BodyPart.Slot.HEAD, HEADS));
        List<BodyGenome.Growth> growths = new ArrayList<>(), fixtures = new ArrayList<>();
        Set<String> used = new HashSet<>();
        // Its fins up front: hardly ever a matched pair (one torn to a stump, or someone's arm).
        List<String> pecs = have(pool, BodyPart.Slot.GROWTH, PECS);
        String pecL = r.pick(pecs), pecR = r.chance(0.2) ? pecL : r.pick(pecs);
        put(growths, used, pecL, 0, "pec_l");
        put(growths, used, pecR, 0, "pec_r");
        put(growths, used, r.pick(have(pool, BodyPart.Slot.GROWTH, FLUKES)), links - 1, "fluke");
        // The building in it. The lure over its head always (on its crown, or its back if its head has none).
        boolean crown = pool.get(BodyPart.Slot.HEAD, head).map(h -> h.sockets().containsKey("crown")).orElse(false);
        if (crown) fixtures.add(new BodyGenome.Growth("exit_lure", -1, "crown"));
        else put(fixtures, used, "exit_lure", 0, "back");
        if (r.chance(0.75)) put(fixtures, used, "throat_lift", 0, "throat");
        int gill = r.nextInt(1, 2);
        put(fixtures, used, "screen_gill", gill, "side_l");
        put(fixtures, used, "screen_gill", gill, "side_r");
        for (int n = r.nextInt(1, 2), k = 0; k < 8 && n > 0; k++) {
            int s = r.nextInt(2, Math.max(2, links - 4));
            String socket = r.chance(0.5) ? "back" : "back2";
            if (used.contains(s + "/" + socket)) continue;
            put(fixtures, used, "fin_chandelier", s, socket);
            n--;
        }
        int pipesFrom = r.nextInt(1, 3), pipesTo = Math.min(links - 3, pipesFrom + r.nextInt(2, 5));
        for (int s = pipesFrom; s <= pipesTo; s++) if (!used.contains(s + "/back2")) put(fixtures, used, "spine_pipes", s, "back2");
        // Down its flanks, what's left of the people it took; fins and worse along its back and belly.
        List<String> flank = have(pool, BodyPart.Slot.GROWTH, FLANK_REMNANTS), back = have(pool, BodyPart.Slot.GROWTH, BACK_REMNANTS),
                dorsal = have(pool, BodyPart.Slot.GROWTH, DORSALS), belly = have(pool, BodyPart.Slot.GROWTH, BELLY);
        for (int s = 0; s < links; s++) {
            for (String socket : FLANKS) {
                if (!used.contains(s + "/" + socket) && r.chance(REMNANT_CHANCE * (s == 0 ? 0.5 : 1))) put(growths, used, r.pick(flank), s, socket);
            }
            for (String socket : new String[] {"back", "back2"}) {
                if (used.contains(s + "/" + socket) || !r.chance(FIN_CHANCE)) continue;
                put(growths, used, r.chance(0.3) ? r.pick(back) : r.pick(dorsal), s, socket);
            }
            if (!used.contains(s + "/belly") && r.chance(BELLY_CHANCE)) put(growths, used, r.pick(belly), s, "belly");
        }
        String skin = r.pick(have(pool, BodyPart.Slot.SKIN, SKINS));
        List<Integer> tints = pool.get(BodyPart.Slot.SKIN, skin).map(p -> p.skin().tints()).orElse(List.of(0xFFFFFF));
        int tint = tints.get(r.nextInt(tints.size()));
        return new BodyGenome(seed, PLAN, TORSO, links, head, null, null, null, null, List.copyOf(growths), skin, "swim",
                List.of(), SCALE, tint, List.copyOf(fixtures));
    }

    /** A small Leviathan's links and scale (Abyss step 6: a Leviathan relic's sea Behemoth, about a Mutant's size). */
    public static final int SMALL_LINKS = 8;
    public static final double SMALL_SCALE = 2.3;

    /**
     * A small Leviathan (Q104 A): its body as {@link #roll} grows it, cut to {@link #SMALL_LINKS} links at
     * {@link #SMALL_SCALE}, its lure kept (on its crown, or moved onto its first link's back), with what grew past its
     * last link left off and its fluke on its new last link.
     */
    public static BodyGenome small(BodyPool pool, long seed) {
        BodyGenome g = roll(pool, seed);
        int n = SMALL_LINKS;
        List<BodyGenome.Growth> growths = new ArrayList<>(), fixtures = new ArrayList<>();
        for (BodyGenome.Growth gr : g.growths()) {
            if (gr.socket().equals("fluke")) growths.add(new BodyGenome.Growth(gr.part(), n - 1, "fluke"));
            else if (gr.segment() < n) growths.add(gr);
        }
        for (BodyGenome.Growth f : g.fixtures()) if (f.segment() < n) fixtures.add(f);
        return new BodyGenome(g.seed(), g.plan(), g.torso(), n, g.head(), null, null, null, null, List.copyOf(growths), g.skin(), g.gait(),
                List.of(), SMALL_SCALE, g.tint(), List.copyOf(fixtures));
    }

    private static void put(List<BodyGenome.Growth> out, Set<String> used, String part, int segment, String socket) {
        out.add(new BodyGenome.Growth(part, segment, socket));
        used.add(segment + "/" + socket);
    }

    /** The ids that are in the pool (a datapack may have taken some away); all of them if none are, so a pick never fails. */
    private static List<String> have(BodyPool pool, BodyPart.Slot slot, List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) if (pool.get(slot, id).isPresent()) out.add(id);
        return out.isEmpty() ? ids : out;
    }

    /**
     * Where each link's bones sit in the straight body at rest (assembled, pixels), so each can be moved onto its own
     * place on the path: every link's middle, the bones that go with it, and how far its head reaches past the first.
     *
     * @param middle  each link's middle in body space (pixels; the straight body runs along z, its head towards -z)
     * @param link    which link each bone goes with (its head with the first)
     * @param rest    every bone's world frame at rest (pixels)
     * @param jaw     its jaw's bone, or -1 (a lamprey's disc has none)
     * @param headPx  how far forward of the first link's middle its head reaches, pixels
     */
    public record Shape(double[][] middle, int[] link, Mat4[] rest, int jaw, double headPx) {
        public int links() {
            return middle.length;
        }
    }

    /** How much bigger than the rest of it its head is drawn (a boss's head on a sea head's bones), about its neck. */
    public static final double HEAD_GROW = 1.8;

    /** Its head (and its jaw, and what grows on them) grown {@link #HEAD_GROW} about where it meets its neck. */
    static Mat4[] growHead(BodyAssembly.Assembled body, Mat4[] world) {
        List<BodyAssembly.Placed> bones = body.bones();
        int root = -1;
        for (int i = 0; i < bones.size() && root < 0; i++) if (bones.get(i).kind() == BodyAssembly.Kind.HEAD) root = i;
        if (root < 0) return world;
        boolean[] in = new boolean[bones.size()];
        Mat4[] out = world.clone();
        double[] o = world[root].origin();
        Mat4 grow = Mat4.identity().translate(o[0], o[1], o[2]).scale(HEAD_GROW, HEAD_GROW, HEAD_GROW).translate(-o[0], -o[1], -o[2]);
        for (int i = 0; i < bones.size(); i++) {
            int up = bones.get(i).parent();
            in[i] = i == root || (up >= 0 && in[up]);
            if (in[i]) out[i] = grow.mul(world[i]);
        }
        return out;
    }

    public static Shape shape(BodyAssembly.Assembled body, int links) {
        List<BodyAssembly.Placed> bones = body.bones();
        BodyPose.Frames fr = BodyPose.fk(body, null);
        double[][] middle = new double[links][];
        int[] link = new int[bones.size()];
        int jaw = -1;
        double front = Double.MAX_VALUE;
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            int s = Math.max(0, Math.min(links - 1, p.segment()));
            link[i] = s;
            boolean root = p.kind() == BodyAssembly.Kind.TORSO && (p.parent() < 0 || bones.get(p.parent()).segment() != p.segment());
            if (root && middle[s] == null) middle[s] = fr.world()[i].apply(0, LINK_PX / 2, 0);
            if (p.kind() == BodyAssembly.Kind.JAW && jaw < 0) jaw = i;
            if (p.kind() == BodyAssembly.Kind.HEAD || p.kind() == BodyAssembly.Kind.JAW) {
                for (var c : p.cubes()) {
                    double[] w = fr.world()[i].apply((c.from()[0] + c.to()[0]) / 2, (c.from()[1] + c.to()[1]) / 2, Math.min(c.from()[2], c.to()[2]));
                    front = Math.min(front, w[2]);
                }
            }
        }
        for (int s = 0; s < links; s++) if (middle[s] == null) middle[s] = new double[] {0, 0, s * LINK_PX};
        double headPx = front == Double.MAX_VALUE ? LINK_PX : Math.max(LINK_PX / 2, middle[0][2] - front);
        Mat4[] rest = growHead(body, fr.world());
        return new Shape(middle, link, rest, jaw, headPx * HEAD_GROW);
    }

    /** How far its links swing side to side as it swims, blocks (at the tail; the head hardly at all). */
    public static final double SWAY = 1.4;
    /** How far its jaw drops, fully open, degrees. */
    public static final double JAW_OPEN = 38;

    /**
     * Each link's frame on its path, from the straight body at rest (pixels) to blocks round wherever {@code points}
     * are measured from: moved so its middle sits on its point, turned to face the way the link before it is, scaled to
     * its own girth. A bone of link {@code s} is drawn in {@code frames[s] * rest[bone]}.
     *
     * @param points each link's middle, flat x, y, z
     * @param phase  the swim wave's phase, radians (how far it has swum)
     * @param sway   how far the wave swings its tail, blocks (0 for none: the hitboxes' pose)
     */
    public static Mat4[] linkFrames(Shape shape, double[] points, double phase, double sway) {
        int n = shape.links();
        Mat4[] out = new Mat4[n];
        for (int s = 0; s < n; s++) {
            int a = s == 0 ? 0 : s - 1, b = s == 0 ? 1 : s;
            double fx = 0, fy = 0, fz = -1;
            if (n > 1) {
                double dx = points[a * 3] - points[b * 3], dy = points[a * 3 + 1] - points[b * 3 + 1], dz = points[a * 3 + 2] - points[b * 3 + 2];
                double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d > 1e-9) {
                    fx = dx / d;
                    fy = dy / d;
                    fz = dz / d;
                }
            }
            // Its back stays up: Z runs tail-wards, X to its left... as the body's own axes (front -Z, Y up).
            double zx = -fx, zy = -fy, zz = -fz;
            double xx = zz, xy = 0, xz = -zx; // up x Z
            double xl = Math.sqrt(xx * xx + xz * xz);
            if (xl < 1e-6) {
                xx = 1;
                xz = 0;
                xl = 1;
            }
            xx /= xl;
            xz /= xl;
            double yx = zy * xz - zz * xy, yy = zz * xx - zx * xz, yz = zx * xy - zy * xx;
            double wave = wave(s, n, phase, sway);
            double k = blocksPerPx(s, n);
            double[] rot = {xx * k, yx * k, zx * k, xy * k, yy * k, zy * k, xz * k, yz * k, zz * k};
            double[] at = {points[s * 3] + xx * wave, points[s * 3 + 1] + xy * wave, points[s * 3 + 2] + xz * wave};
            double[] m = shape.middle()[s];
            out[s] = Mat4.of(rot, at).translate(-m[0], -m[1], -m[2]);
        }
        return out;
    }

    /** How far the swim wave swings link {@code s} of {@code n} aside, blocks (along its left). */
    static double wave(int s, int n, double phase, double sway) {
        return sway * Math.sin(phase - s * 0.55) * (0.15 + 0.85 * s / Math.max(1.0, n - 1));
    }

    /**
     * Where the swim wave puts link {@code s} of {@code n}, from its middle on the path, blocks: aside along its left as
     * {@link #linkFrames} draws it ({@code facing} the way the link before it is, as LeviathanChain.facing gives it), so
     * its hitbox can sit over the link you see.
     */
    public static double[] swayAt(double[] facing, int s, int n, double phase, double sway) {
        double xx = -facing[2], xz = facing[0];
        double xl = Math.sqrt(xx * xx + xz * xz);
        if (n < 2 || xl < 1e-6) {
            xx = 1;
            xz = 0;
            xl = 1;
        }
        double w = wave(s, n, phase, sway);
        return new double[] {xx / xl * w, 0, xz / xl * w};
    }

    /** Every bone's frame at rest with its jaw dropped {@code open} (0 to 1) of the way. */
    public static Mat4[] jawFrames(BodyAssembly.Assembled body, Shape shape, double open) {
        if (shape.jaw() < 0 || open < 0.01) return shape.rest();
        double[][] off = new double[body.bones().size()][3];
        off[shape.jaw()][0] = -JAW_OPEN * open;
        return growHead(body, BodyPose.fk(body, off).world());
    }

    /** The gaps between link middles along its path, in blocks (each link at its own girth). */
    public static double[] gaps(int links) {
        double[] out = new double[Math.max(0, links - 1)];
        for (int i = 0; i + 1 < links; i++) out[i] = LINK_PX / 2 * (blocksPerPx(i, links) + blocksPerPx(i + 1, links));
        return out;
    }

    /** How far a link's hitbox reaches from its middle each way, blocks (its body's half thickness). */
    public static double reach(int i, int links) {
        return 5.4 * blocksPerPx(i, links);
    }
}
