package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Puts a body together: every part's bones hung off the sockets of the parts before it, right
 * limbs mirrored from left ones, each bone's stretch rolled, and the whole thing lifted so its
 * lowest point stands on the ground. The result is the rest pose: the server measures its hitbox
 * from it, the client animates it.
 */
public final class BodyAssembly {
    private BodyAssembly() {}

    /** Socket names with a fixed job; every other socket takes growths. */
    private static final Set<String> STRUCTURAL = Set.of("neck", "shoulder_l", "shoulder_r", "hip_l", "hip_r", "tail");
    /** Sockets only fixtures take (the top of the back, between the shoulders: where a carpet's hung from). */
    private static final Set<String> FIXTURE_ONLY = Set.of("nape");

    public static boolean isGrowthSocket(String name) {
        return !STRUCTURAL.contains(name) && !FIXTURE_ONLY.contains(name);
    }

    /** Sockets a fixture can take: every growth socket, and the fixtures' own. */
    public static boolean isFixtureSocket(String name) {
        return !STRUCTURAL.contains(name);
    }

    /** How a bone moves when animated. */
    public enum Kind { TORSO, NECK, HEAD, JAW, ARM, LEG, GROWTH }

    /**
     * One bone in place.
     *
     * @param parent  index of the parent bone, -1 for the root
     * @param pivot   origin in the parent's space (already scaled by the parent's stretch)
     * @param rot     rest rotation, degrees, Z then Y then X
     * @param stretch how much the bone's own cubes are lengthened along its Y
     * @param kind    which part it came from, for animation
     * @param role    its role within that part (upper, lower, end, twitch...)
     * @param side    -1 left, 1 right, 0 middle
     * @param segment which torso it hangs from (0 is the front or bottom one)
     * @param chain   for limbs: 0 upper, 1 lower, 2 end (so gaits can bend knees and swing hips)
     */
    public record Placed(int parent, double[] pivot, double[] rot, double stretch, Kind kind, String role, int side,
                         int segment, int chain, List<BodyPart.Cube> cubes) {}

    /**
     * @param min, max    bounds at rest, in pixels, before {@code scale}
     * @param eyeY        height of the head's centre, pixels
     * @param head        index of the head's top bone (it turns to look), -1 if none
     */
    public record Assembled(List<Placed> bones, double[] min, double[] max, double eyeY, int head, double scale,
                            String family, double pitch) {
        public double widthBlocks() {
            return Math.max(max[0] - min[0], max[2] - min[2]) * scale / 16.0;
        }

        public double heightBlocks() {
            return (max[1] - min[1]) * scale / 16.0;
        }
    }

    private static final class Builder {
        final BodyGenome g;
        final List<Placed> bones = new ArrayList<>();
        final List<Mat4> world = new ArrayList<>();
        int head = -1;

        Builder(BodyGenome g) {
            this.g = g;
        }

        /** Resolved sockets of a part instance: name to (bone index, position, rotation). */
        record Resolved(int bone, double[] pos, double[] rot) {}

        Map<String, Resolved> add(BodyPart part, int parent, double[] at, double[] turn, boolean mirror, Kind kind,
                                  int side, int segment, String instance) {
            Map<String, Integer> index = new HashMap<>();
            Map<String, Double> stretchOf = new HashMap<>();
            int chain = 0;
            for (BodyPart.Bone b : part.bones()) {
                boolean root = b.parent() == null;
                int parentIndex = root ? parent : index.get(b.parent());
                double parentStretch = root ? 1 : stretchOf.get(b.parent());
                double[] pivot = root
                        ? new double[]{at[0] + b.pivot()[0], at[1] + b.pivot()[1], at[2] + b.pivot()[2]}
                        : new double[]{b.pivot()[0], b.pivot()[1] * parentStretch, b.pivot()[2]};
                double[] rot = root
                        ? new double[]{b.rot()[0] + turn[0], b.rot()[1] + turn[1], b.rot()[2] + turn[2]}
                        : b.rot().clone();
                double s = b.stretch()[0] + (b.stretch()[1] - b.stretch()[0])
                        * unit(Seeds.mix(g.seed() ^ Seeds.ofString(instance + "/" + b.name())));
                List<BodyPart.Cube> cubes = b.cubes();
                if (mirror) {
                    if (!root) pivot[0] = -pivot[0];
                    else pivot[0] = at[0] - b.pivot()[0];
                    if (!root) {
                        rot[1] = -rot[1];
                        rot[2] = -rot[2];
                    } else {
                        rot[1] = -b.rot()[1] + turn[1];
                        rot[2] = -b.rot()[2] + turn[2];
                    }
                    cubes = mirrored(cubes);
                }
                if (root && kind == Kind.GROWTH) {
                    // A growth's bones are written in its socket's frame (+Y out of the surface): where a
                    // root bone sits and how it's turned are carried round by the socket's turn, not added
                    // to it. (Adding them left anything off the socket's centre floating off the body, or
                    // sunk into it, wherever the socket was turned: a fish's flanks, back and belly.)
                    Mat4 socket = Mat4.identity().rotate(turn[0], turn[1], turn[2]);
                    double flipX = mirror ? -1 : 1;
                    double[] off = socket.apply(flipX * b.pivot()[0], b.pivot()[1], b.pivot()[2]);
                    pivot = new double[]{at[0] + off[0], at[1] + off[1], at[2] + off[2]};
                    double[] own = b.rot();
                    rot = own[0] == 0 && own[1] == 0 && own[2] == 0 ? turn.clone()
                            : socket.rotate(own[0], flipX * own[1], flipX * own[2]).euler();
                }
                int limbChain = switch (b.role()) {
                    case "upper" -> 0;
                    case "lower" -> 1;
                    case "end" -> 2;
                    default -> chain;
                };
                Placed p = new Placed(parentIndex, pivot, rot, s, kind, b.role(), side, segment, limbChain, cubes);
                index.put(b.name(), bones.size());
                stretchOf.put(b.name(), s);
                Mat4 base = parentIndex < 0 ? Mat4.identity() : world.get(parentIndex);
                world.add(base.translate(pivot[0], pivot[1], pivot[2]).rotate(rot[0], rot[1], rot[2]));
                bones.add(p);
                if (kind == Kind.HEAD && head < 0 && b.role().equals("head")) head = bones.size() - 1;
                chain++;
            }
            Map<String, Resolved> sockets = new HashMap<>();
            for (Map.Entry<String, BodyPart.Socket> e : part.sockets().entrySet()) {
                BodyPart.Socket s = e.getValue();
                int bone = index.get(s.bone());
                double stretch = stretchOf.get(s.bone());
                double[] pos = {s.pos()[0], s.pos()[1] * stretch, s.pos()[2]};
                double[] rot = s.rot().clone();
                String name = e.getKey();
                if (mirror) {
                    pos[0] = -pos[0];
                    rot[1] = -rot[1];
                    rot[2] = -rot[2];
                    name = name.endsWith("_l") ? name.substring(0, name.length() - 2) + "_r"
                            : name.endsWith("_r") ? name.substring(0, name.length() - 2) + "_l" : name;
                }
                sockets.put(name, new Resolved(bone, pos, rot));
            }
            return sockets;
        }
    }

    /** Cubes mirrored left to right (a right limb from a left one), east and west faces swapped. */
    public static List<BodyPart.Cube> mirrored(List<BodyPart.Cube> cubes) {
        List<BodyPart.Cube> out = new ArrayList<>(cubes.size());
        for (BodyPart.Cube c : cubes) {
            out.add(new BodyPart.Cube(new double[]{-c.to()[0], c.from()[1], c.from()[2]},
                    new double[]{-c.from()[0], c.to()[1], c.to()[2]}, c.mat(), swapSides(c.faces()), c.tex(), swapSides(c.texFaces()),
                    swapSides(c.fit()), swapSides(c.glow())));
        }
        return out;
    }

    private static String otherSide(String face) {
        return face.equals("east") ? "west" : face.equals("west") ? "east" : face;
    }

    private static Map<String, String> swapSides(Map<String, String> faces) {
        if (faces.isEmpty()) return faces;
        Map<String, String> out = new HashMap<>();
        faces.forEach((face, v) -> out.put(otherSide(face), v));
        return Map.copyOf(out);
    }

    private static Set<String> swapSides(Set<String> faces) {
        if (faces.isEmpty()) return faces;
        Set<String> out = new java.util.HashSet<>();
        for (String f : faces) out.add(otherSide(f));
        return Set.copyOf(out);
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Builds the rest pose. Parts missing from the pool are skipped (a datapack removed them). */
    public static Assembled assemble(BodyPool pool, BodyGenome g) {
        Builder b = new Builder(g);
        BodyPart plan = pool.get(BodyPart.Slot.PLAN, g.plan()).orElseThrow(() -> new IllegalStateException("unknown plan " + g.plan()));
        BodyPart torso = pool.get(BodyPart.Slot.TORSO, g.torso()).orElseThrow(() -> new IllegalStateException("unknown torso " + g.torso()));
        BodyPart.Plan layout = plan.plan();
        double pitch = layout.pitch();

        List<Map<String, Builder.Resolved>> torsos = new ArrayList<>();
        Map<String, Builder.Resolved> previous = null;
        for (int seg = 0; seg < Math.max(1, g.segments()); seg++) {
            Map<String, Builder.Resolved> here;
            if (previous == null) {
                here = b.add(torso, -1, new double[3], new double[]{-pitch, 0, 0}, false, Kind.TORSO, 0, seg, "torso0");
            } else {
                // A line carries on backwards from the first torso's tail, turned half round about the
                // body's length (belly still down); each torso after that grows on from the far end
                // (the neck) of the one before. A stack grows up from each torso's neck.
                boolean flip = layout.chain().equals("line") && seg == 1;
                Builder.Resolved joint = previous.get(flip ? "tail" : "neck");
                if (joint == null) break;
                double[] turn = flip ? new double[]{joint.rot()[0], joint.rot()[1], joint.rot()[2] + 180} : joint.rot();
                here = b.add(torso, joint.bone(), joint.pos(), turn, false, Kind.TORSO, 0, seg, "torso" + seg);
            }
            torsos.add(here);
            previous = here;
        }

        // Limbs on every torso.
        for (int seg = 0; seg < torsos.size(); seg++) {
            Map<String, BodyPart.Limb> limbs = seg == 0 ? layout.limbs() : layout.extraLimbs();
            for (Map.Entry<String, BodyPart.Limb> e : limbs.entrySet()) {
                BodyPart.Limb limb = e.getValue();
                if (limb.kind().equals("none")) continue;
                boolean arm = limb.kind().equals("arm");
                for (int side : new int[]{-1, 1}) {
                    String socketName = e.getKey() + (side < 0 ? "_l" : "_r");
                    Builder.Resolved s = torsos.get(seg).get(socketName);
                    if (s == null) continue;
                    String id = arm ? (side < 0 ? g.armL() : g.armR()) : (side < 0 ? g.legL() : g.legR());
                    if (id == null) continue;
                    BodyPart part = pool.get(arm ? BodyPart.Slot.ARM : BodyPart.Slot.LEG, id).orElse(null);
                    if (part == null) continue;
                    // Counter the lean (in the torso's own frame) so the limb hangs to the ground. The plan's
                    // turn is written for the left limb; the right one gets its mirror image.
                    double counter = limb.upright() ? pitch : 0;
                    double[] turn = {s.rot()[0] + counter + limb.rot()[0], s.rot()[1] - side * limb.rot()[1], s.rot()[2] - side * limb.rot()[2]};
                    b.add(part, s.bone(), s.pos(), turn, side > 0, arm ? Kind.ARM : Kind.LEG, side, seg, socketName + seg);
                }
            }
        }

        // The head, on the neck of the front torso (a line) or the top one (a stack).
        BodyPart head = pool.get(BodyPart.Slot.HEAD, g.head()).orElse(null);
        Map<String, Builder.Resolved> headSockets = Map.of();
        if (head != null) {
            Map<String, Builder.Resolved> carrier = layout.chain().equals("line") ? torsos.get(0) : torsos.get(torsos.size() - 1);
            Builder.Resolved neck = carrier.get("neck");
            if (neck != null) {
                // Lift the face to look ahead again, however far the body leans.
                double[] turn = {neck.rot()[0] + pitch, neck.rot()[1], neck.rot()[2]};
                headSockets = b.add(head, neck.bone(), neck.pos(), turn, false, Kind.HEAD, 0, 0, "head");
            }
        }

        // Growths, then fixtures: both grow out of their sockets the same way (and animate alike).
        for (int pass = 0; pass < 2; pass++) {
            boolean fixture = pass == 1;
            for (BodyGenome.Growth gr : fixture ? g.fixtures() : g.growths()) {
                BodyPart part = pool.get(fixture ? BodyPart.Slot.FIXTURE : BodyPart.Slot.GROWTH, gr.part()).orElse(null);
                if (part == null) continue;
                Map<String, Builder.Resolved> on = gr.segment() < 0 ? headSockets
                        : gr.segment() < torsos.size() ? torsos.get(gr.segment()) : Map.of();
                Builder.Resolved s = on.get(gr.socket());
                if (s == null) continue;
                boolean mirror = gr.socket().endsWith("_r");
                b.add(part, s.bone(), s.pos(), s.rot(), mirror, Kind.GROWTH, mirror ? 1 : gr.socket().endsWith("_l") ? -1 : 0,
                        Math.max(0, gr.segment()), (fixture ? "fixture" : "growth") + gr.segment() + gr.socket());
            }
        }

        // Bounds at rest, then lift the root so the lowest point touches the ground.
        double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < b.bones.size(); i++) {
            Placed p = b.bones.get(i);
            Mat4 m = b.world.get(i).scale(1, p.stretch(), 1);
            for (BodyPart.Cube c : p.cubes()) {
                for (int corner = 0; corner < 8; corner++) {
                    double[] w = m.apply((corner & 1) == 0 ? c.from()[0] : c.to()[0],
                            (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]);
                    for (int k = 0; k < 3; k++) {
                        min[k] = Math.min(min[k], w[k]);
                        max[k] = Math.max(max[k], w[k]);
                    }
                }
            }
        }
        if (min[0] == Double.MAX_VALUE) {
            min = new double[]{-4, 0, -4};
            max = new double[]{4, 24, 4};
        }
        double lift = -min[1];
        List<Placed> bones = new ArrayList<>(b.bones);
        Placed root = bones.get(0);
        double[] rootPivot = {root.pivot()[0], root.pivot()[1] + lift, root.pivot()[2]};
        bones.set(0, new Placed(root.parent(), rootPivot, root.rot(), root.stretch(), root.kind(), root.role(), root.side(),
                root.segment(), root.chain(), root.cubes()));
        double eyeY = max[1] + lift;
        if (b.head >= 0) {
            double[] c = b.world.get(b.head).apply(0, 3, 0);
            eyeY = c[1] + lift;
        }
        return new Assembled(List.copyOf(bones), new double[]{min[0], 0, min[2]},
                new double[]{max[0], max[1] + lift, max[2]}, eyeY, b.head, g.scale(), layout.family(), pitch);
    }
}
