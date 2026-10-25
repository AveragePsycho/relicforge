package com.jams.relicforge.core.facsimile;

import java.util.List;

/**
 * Turns an assembled body plus this frame's animation into where every bone is, in body space
 * (pixels, Y up, facing -Z, before the body's scale). Forward kinematics first, with the body
 * raised, lowered and tilted to sit on its feet ({@link BodyFit}); then each walking limb is bent
 * to reach its foothold (see {@link LimbIK} and {@link LimbRig}). The renderer draws
 * each bone's cubes in these frames.
 */
public final class BodyPose {
    private BodyPose() {}

    /** Each bone's frame relative to its parent, and in body space. */
    public record Frames(Mat4[] local, Mat4[] world) {}

    public static Frames fk(BodyAssembly.Assembled body, double[][] offsets) {
        return fk(body, offsets, null);
    }

    /** As {@link #fk(BodyAssembly.Assembled, double[][])}, with the whole body first moved by {@code adjust} (its fit to its feet). */
    public static Frames fk(BodyAssembly.Assembled body, double[][] offsets, Mat4 adjust) {
        List<BodyAssembly.Placed> bones = body.bones();
        Mat4[] local = new Mat4[bones.size()], world = new Mat4[bones.size()];
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            double[] o = offsets != null && i < offsets.length ? offsets[i] : new double[3];
            local[i] = Mat4.identity().translate(p.pivot()[0], p.pivot()[1], p.pivot()[2])
                    .rotate(p.rot()[0] + o[0], p.rot()[1] + o[1], p.rot()[2] + o[2]);
            world[i] = p.parent() < 0 ? (adjust == null ? local[i] : adjust.mul(local[i])) : world[p.parent()].mul(local[i]);
        }
        return new Frames(local, world);
    }

    /**
     * Everything that pins a body to the world: its walking limbs and their stepping, where it
     * bends between segments, its free hands, and what it reaches for. Built once per body; the
     * rigs keep their state.
     */
    public record Rigging(List<BodyLimbs.Limb> limbs, LimbRig rig, int[] flex, List<BodyLimbs.Limb> arms, HandRig hands,
                          Reach reach) {
        public Rigging(List<BodyLimbs.Limb> limbs, LimbRig rig, int[] flex, List<BodyLimbs.Limb> arms, HandRig hands) {
            this(limbs, rig, flex, arms, hands, null);
        }

        public static Rigging build(BodyAssembly.Assembled body) {
            List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
            int[] flex = BodyLimbs.flexJoints(body);
            boolean bends = false;
            for (int k = 1; k < flex.length; k++) bends |= flex[k] >= 0;
            List<BodyLimbs.Limb> arms = BodyLimbs.reaching(body);
            return new Rigging(limbs, limbs.isEmpty() ? null : new LimbRig(limbs, body.family(), bends), flex, arms,
                    arms.isEmpty() ? null : new HandRig(arms), new Reach(limbs, arms, body.family()));
        }

        /**
         * Whether every bone its limbs, arms and bends name is one this body has. A rigging built for
         * another body (one that changed under it since) doesn't, and posing with it would index bones
         * past the end.
         */
        public boolean fits(BodyAssembly.Assembled body) {
            int bones = body.bones().size();
            return chains(limbs, bones) && chains(arms, bones) && chains(hands == null ? null : hands.arms(), bones)
                    && within(flex, bones);
        }

        private static boolean chains(List<BodyLimbs.Limb> of, int bones) {
            if (of == null) return true;
            for (BodyLimbs.Limb l : of) if (!within(l.chain(), bones)) return false;
            return true;
        }

        private static boolean within(int[] at, int bones) {
            if (at == null) return true;
            for (int i : at) if (i >= bones) return false;
            return true;
        }
    }

    /**
     * The full pose: animation, then the walking limbs pulled to their footholds.
     *
     * @param rig     the stepping state (null: animation only)
     * @param frame   where the body is this frame (interpolated), to bring footholds into body space
     */
    public static Mat4[] pose(BodyAssembly.Assembled body, double[][] offsets, List<BodyLimbs.Limb> limbs,
                              LimbRig rig, BodyFrame frame, float partial) {
        int[] flex = rig != null && rig.flexes() ? BodyLimbs.flexJoints(body) : null;
        return pose(body, offsets, new Rigging(limbs, rig, flex, null, null), frame, partial);
    }

    /**
     * The full pose: animation; the body sat on its feet, each segment of a long body bent to its
     * own, leaning into a blow or rearing up; the walking limbs pulled to their footholds (or up,
     * clawing); the free hands onto whatever they're braced on or reaching for, and never into the
     * ground.
     */
    public static Mat4[] pose(BodyAssembly.Assembled body, double[][] offsets, Rigging r, BodyFrame frame, float partial) {
        return pose(body, offsets, r, frame, partial, null, 0);
    }

    /**
     * As {@link #pose(BodyAssembly.Assembled, double[][], Rigging, BodyFrame, float)}, with the body
     * kept out of the terrain and lying down to crawl.
     *
     * @param shift      the whole body moved by this (body pixels) before the limbs reach for their
     *                   footholds, so the feet stay planted (see {@link BodyClearance}); null for none
     * @param crawlPitch degrees the body tips forward onto its front in a tight squeeze (nose up is +)
     */
    public static Mat4[] pose(BodyAssembly.Assembled body, double[][] offsets, Rigging r, BodyFrame frame, float partial,
                              double[] shift, double crawlPitch) {
        return pose(body, offsets, r, frame, partial, shift, crawlPitch, 0);
    }

    /**
     * As above, with its head ducked {@code duck} degrees out of whatever it would put it into (a low
     * roof): see {@link #duck}.
     */
    public static Mat4[] pose(BodyAssembly.Assembled body, double[][] offsets, Rigging r, BodyFrame frame, float partial,
                              double[] shift, double crawlPitch, double duck) {
        // Rigged for another body: the animation alone this frame, never a bone past the end.
        if (r != null && !r.fits(body)) r = null;
        Reach reach = r == null || frame == null ? null : r.reach();
        double[] aimed = reach == null ? null : reach.at(partial);
        double[] aim = aimed == null ? null : frame.toBody(aimed[0], aimed[1], aimed[2]);
        LimbRig rig = r == null ? null : r.rig();
        List<BodyLimbs.Limb> limbs = r == null ? null : r.limbs();
        double weight = rig == null || limbs == null || frame == null ? 0 : rig.weight(partial);
        int[] parents = new int[body.bones().size()];
        for (int i = 0; i < parents.length; i++) parents[i] = body.bones().get(i).parent();
        Frames f;
        if (weight <= 0.001) {
            f = fk(body, offsets, Math.abs(crawlPitch) < 0.01 ? null : Mat4.identity().rotate(crawlPitch, 0, 0));
            moveAll(f, shift);
        } else {
            // The body sits on its feet first (height and tilt), then the limbs reach for them. The rig's
            // fit is smoothed, so this frame it may lag the feet: move it a little more if a planted foot
            // would otherwise be out of reach (or too close to fold onto). Nothing is left hanging.
            double[][] ankles = new double[limbs.size()][];
            boolean[] lifted = new boolean[limbs.size()];
            boolean[] away = rig.bentAway();
            boolean[] skip = new boolean[limbs.size()];
            for (int i = 0; i < limbs.size() && i < rig.size(); i++) {
                double[] foot = rig.foot(i, partial);
                ankles[i] = frame.toBody(foot[0], foot[1], foot[2]);
                ankles[i][1] += limbs.get(i).drop();
                lifted[i] = rig.stepping(i) || rig.held(i);
                skip[i] = lifted[i] || away[i];
            }
            BodyFit.Fit fit = rig.fit(partial, frame);
            if (reach != null) fit = new BodyFit.Fit(fit.dy(), fit.pitch() + reach.lean(partial) * weight, fit.roll());
            if (crawlPitch != 0) fit = new BodyFit.Fit(fit.dy(), fit.pitch() + crawlPitch * weight, fit.roll());
            double crouch = reach == null ? 0 : reach.crouch(partial);
            if (crouch > 0) {
                // Crouching to leap: down by part of its legs' length (the feet stay put, the knees fold).
                double legs = 0;
                for (BodyLimbs.Limb l : limbs) legs = Math.max(legs, l.length());
                fit = new BodyFit.Fit(fit.dy() - crouch * Reach.CROUCH * legs * weight, fit.pitch(), fit.roll());
            }
            double extra = BodyFit.correction(limbs, ankles, rig.pivot(), fit, skip) * weight;
            if (extra != 0) fit = new BodyFit.Fit(fit.dy() + extra, fit.pitch(), fit.roll());
            f = fk(body, offsets, BodyFit.frame(fit, rig.pivot()));
            if (rig.flexes() && r.flex() != null) {
                bend(f, parents, limbs, rig, r.flex(), ankles, lifted, partial);
                // Where the bends couldn't do it all (a segment can only turn so far), the whole body
                // takes up the rest: the smallest shift that puts every planted foot back in reach.
                double[][] hips = new double[limbs.size()][];
                for (int i = 0; i < limbs.size(); i++) hips[i] = f.world()[limbs.get(i).chain()[0]].origin();
                double take = BodyFit.within(BodyFit.band(limbs, hips, ankles, lifted)) * weight;
                if (Math.abs(take) > 1e-4) {
                    Mat4 up = Mat4.identity().translate(0, take, 0);
                    for (int i = 0; i < f.world().length; i++) f.world()[i] = up.mul(f.world()[i]);
                }
            }
            moveAll(f, shift);
            for (int i = 0; i < limbs.size() && i < rig.size(); i++) {
                BodyLimbs.Limb limb = limbs.get(i);
                double[][] joints = joints(f, limb);
                double[] goal = ankles[i];
                double[] endRot = limb.endRest();
                double up = reach == null || aim == null ? 0 : reach.rear(i, partial);
                if (up > 0.001) {
                    // Reared up: off its foothold and clawing at what it's after, fingers first.
                    double[] claw = reach.handTarget(limb, i, false, aim, joints[0], frame.scale());
                    goal = LimbIK.lerp(goal, claw, up);
                    endRot = pointed(endRot, LimbIK.sub(aim, goal), up);
                }
                double[] to = LimbIK.lerp(joints[joints.length - 1], goal, weight);
                double[][] solved = LimbIK.solve(joints, to, limb.pole());
                LimbIK.apply(f.world(), f.local(), parents, limb.chain(), solved, endRot, weight);
            }
        }
        if (duck > 0.01) duck(body, f, parents, duck);
        if (r != null && r.hands() != null && frame != null) hands(body, f, parents, r.hands(), reach, aim, frame, partial);
        if (reach != null && reach.move() != null) tells(body, f, parents, reach, aim, partial);
        return f.world();
    }

    /**
     * Ducks each head {@code degrees} down out of the way, the way a neck would: the neck swings down
     * and forward from its root while the head tips back up to keep looking ahead, a long neck curving
     * along its links, so the body under it doesn't have to. Only a short neck or none bows its trunk
     * as well (from the lowest segment under the head with no leg hanging from it, so the feet stay put).
     * A leg is any limb it walks on: a centipede's are arms, and bowing the trunk they hang from would
     * tip its whole body over, stiff, after its feet were placed.
     */
    static void duck(BodyAssembly.Assembled body, Frames f, int[] parents, double degrees) {
        List<BodyAssembly.Placed> bones = body.bones();
        boolean[] carriesLegs = new boolean[bones.size()];
        for (BodyLimbs.Limb l : BodyLimbs.walking(body)) {
            for (int at = parents[l.chain()[0]]; at >= 0; at = parents[at]) carriesLegs[at] = true;
        }
        java.util.Set<Integer> bowed = new java.util.HashSet<>();
        for (int i = 0; i < bones.size(); i++) {
            if (!isHead(bones, i)) continue;
            int[] neck = neckLinks(bones, i);
            int root = neck.length == 0 ? i : neck[0];
            int chest = -1;
            for (int at = parents[root]; at >= 0 && bones.get(at).kind() == BodyAssembly.Kind.TORSO && !carriesLegs[at]; at = parents[at]) {
                chest = at;
            }
            double bow = neck.length == 0 ? BOW : neck.length == 1 ? BOW * 0.4 : 0;
            double rest = degrees;
            if (chest >= 0 && bow > 0) {
                if (bowed.add(chest)) turnAbout(f, parents, chest, -degrees * bow);
                rest = degrees * (1 - bow);
            }
            if (neck.length == 0) {
                turnAbout(f, parents, i, -rest);
                continue;
            }
            // Down from the root; a long neck eases back up along its links (a curve, not a hinge).
            double ease = neck.length > 1 ? rest * NECK_CURVE / (neck.length - 1) : 0;
            turnAbout(f, parents, neck[0], -(rest + ease * (neck.length - 1)));
            for (int k = 1; k < neck.length; k++) turnAbout(f, parents, neck[k], ease);
            turnAbout(f, parents, i, rest * HEAD_UP);
        }
    }

    /** The share of a duck a neckless body's trunk takes; the share a long neck gives back along its length; the share its head tips back up. */
    private static final double BOW = 0.6, NECK_CURVE = 0.35, HEAD_UP = 0.7;

    /** A head proper (not a neck link in the head's kind, nor a second head part on one). */
    private static boolean isHead(List<BodyAssembly.Placed> bones, int i) {
        BodyAssembly.Placed p = bones.get(i);
        if (p.kind() != BodyAssembly.Kind.HEAD || p.role().equals("neck")) return false;
        int up = p.parent();
        return up < 0 || !(bones.get(up).kind() == BodyAssembly.Kind.JAW
                || (bones.get(up).kind() == BodyAssembly.Kind.HEAD && !bones.get(up).role().equals("neck")));
    }

    /** The links of the neck a head sits on, root first (a NECK bone, or a HEAD bone in the "neck" role). */
    private static int[] neckLinks(List<BodyAssembly.Placed> bones, int head) {
        List<Integer> out = new java.util.ArrayList<>();
        for (int at = bones.get(head).parent(); at >= 0
                && (bones.get(at).kind() == BodyAssembly.Kind.NECK || bones.get(at).role().equals("neck")); at = bones.get(at).parent()) {
            out.add(0, at);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** The most links on any of its necks (0: its head sits on its trunk). */
    public static int neckLength(BodyAssembly.Assembled body) {
        int most = 0;
        for (int i = 0; i < body.bones().size(); i++) if (isHead(body.bones(), i)) most = Math.max(most, neckLinks(body.bones(), i).length);
        return most;
    }

    /** Every bone moved by {@code by} (body pixels; null or nothing for none). */
    private static void moveAll(Frames f, double[] by) {
        if (by == null || Math.abs(by[0]) + Math.abs(by[1]) + Math.abs(by[2]) < 1e-6) return;
        Mat4 m = Mat4.identity().translate(by[0], by[1], by[2]);
        for (int i = 0; i < f.world().length; i++) f.world()[i] = m.mul(f.world()[i]);
    }

    /**
     * The tells of its fighting moves that aren't arms: a lunge (the head coils back on its neck, then
     * shoots out to where it's biting, the neck stretching to get there, then snaps back), a spit
     * (the head rears back, the gland swelling, then jerks forward), a birth (the sac swells and
     * heaves, the body shuddering with it, then empties).
     */
    private static void tells(BodyAssembly.Assembled body, Frames f, int[] parents, Reach reach, double[] aim, float partial) {
        FacsimileKit.Move move = reach.move();
        FacsimileKit.Phase phase = reach.phase();
        double p = reach.progress(partial);
        List<BodyAssembly.Placed> bones = body.bones();
        int head = body.head();
        switch (move) {
            case LUNGE -> {
                if (head < 0) return;
                int[] neck = neckOf(body, head);
                if (neck.length == 0) return;
                double[] root = f.world()[neck[0]].origin(), end = f.world()[head].origin();
                double[] target;
                if (phase == FacsimileKit.Phase.WINDUP) {
                    // Coiling: drawn in towards its root and back (+Z), the neck bending (never stretching) to do it.
                    double len = LimbIK.len(LimbIK.sub(end, root));
                    target = LimbIK.add(LimbIK.add(root, LimbIK.scale(LimbIK.sub(end, root), 1 - 0.3 * p)),
                            new double[]{0, 0.05 * len * p, 0.2 * len * p});
                } else if (phase == FacsimileKit.Phase.ACTIVE && aim != null) {
                    double t = p * FacsimileKit.Move.LUNGE.active;
                    double e = t < 3 ? t / 3 : t < 5 ? 1 : Math.max(0, 1 - (t - 5) / 3);
                    target = LimbIK.lerp(end, aim, e);
                } else {
                    return;
                }
                stretchTo(f, parents, neck, head, target, 4);
            }
            case SPIT -> {
                if (head >= 0) {
                    // Rearing back for it, then a jerk forward as it lets go.
                    double angle = phase == FacsimileKit.Phase.WINDUP ? 28 * p : phase == FacsimileKit.Phase.ACTIVE ? -18 * (1 - p) : 0;
                    turnAbout(f, parents, head, angle);
                }
                swell(body, f, parents, "gland", phase == FacsimileKit.Phase.WINDUP ? 1 + 0.6 * p
                        : phase == FacsimileKit.Phase.ACTIVE ? 1.6 - 0.8 * p : 1);
            }
            case BROOD -> {
                double heave = phase == FacsimileKit.Phase.WINDUP ? 1 + 0.35 * p + 0.15 * Math.sin(p * 40) : phase == FacsimileKit.Phase.ACTIVE ? 0.75 : 1;
                swell(body, f, parents, "sac", heave);
                if (phase == FacsimileKit.Phase.WINDUP) {
                    // The whole body shudders with it.
                    double j = 0.5 * p * Math.sin(p * 97);
                    Mat4 shake = Mat4.identity().translate(j, 0, -j * 0.6);
                    for (int i = 0; i < bones.size(); i++) f.world()[i] = shake.mul(f.world()[i]);
                }
            }
            case ROAR -> {
                // Head thrown back to roar, the body trembling with it.
                if (head >= 0) {
                    double angle = phase == FacsimileKit.Phase.WINDUP ? 35 * p : phase == FacsimileKit.Phase.ACTIVE ? 40 : phase == FacsimileKit.Phase.RECOVER ? 40 * (1 - p) : 0;
                    turnAbout(f, parents, head, angle);
                }
                if (phase == FacsimileKit.Phase.ACTIVE) {
                    double j = 0.35 * Math.sin(p * 120);
                    Mat4 shake = Mat4.identity().translate(j, 0, j * 0.5);
                    for (int i = 0; i < bones.size(); i++) f.world()[i] = shake.mul(f.world()[i]);
                }
            }
            case TETHER -> {
                // The cord draws back, coiling, then the hand flies out to you on it, stretched thin, holds on
                // while it reels you in, and comes back.
                for (int end = 0; end < bones.size(); end++) {
                    if (!bones.get(end).role().equals("cord_end")) continue;
                    int[] cord = chainOf(body, end, "cord");
                    if (cord.length == 0) continue;
                    double[] root = f.world()[cord[0]].origin(), tip = f.world()[end].origin();
                    double[] target;
                    if (phase == FacsimileKit.Phase.WINDUP) {
                        double len = LimbIK.len(LimbIK.sub(tip, root));
                        target = LimbIK.add(LimbIK.add(root, LimbIK.scale(LimbIK.sub(tip, root), 1 - 0.4 * p)),
                                new double[]{0, 0.15 * len * p, 0.25 * len * p});
                    } else if (phase == FacsimileKit.Phase.ACTIVE && aim != null) {
                        target = LimbIK.lerp(tip, aim, Math.min(1, p * FacsimileKit.Move.TETHER.active / 3.0));
                    } else if (phase == FacsimileKit.Phase.RECOVER && aim != null) {
                        target = LimbIK.lerp(aim, tip, Math.min(1, p * 2.5));
                    } else {
                        continue;
                    }
                    stretchTo(f, parents, cord, end, target, 60);
                }
            }
            case SWOOP -> {
                // Eyes on you all the way down.
                if (head >= 0 && phase == FacsimileKit.Phase.ACTIVE) turnAbout(f, parents, head, -25);
            }
            case SLAM, LEAP -> {
                // Head down, eyes on where it's going to land.
                if (head >= 0) {
                    double angle = phase == FacsimileKit.Phase.WINDUP ? -12 * p : phase == FacsimileKit.Phase.ACTIVE ? -20 : -20 * (1 - p);
                    turnAbout(f, parents, head, angle);
                }
            }
            default -> {}
        }
    }

    /** The neck bones above the head, root first. */
    private static int[] neckOf(BodyAssembly.Assembled body, int head) {
        return chainOf(body, head, "neck");
    }

    /** The bones with {@code role} that {@code end} hangs from, one after another, root first. */
    private static int[] chainOf(BodyAssembly.Assembled body, int end, String role) {
        List<Integer> out = new java.util.ArrayList<>();
        int at = body.bones().get(end).parent();
        while (at >= 0 && body.bones().get(at).role().equals(role)) {
            out.add(0, at);
            at = body.bones().get(at).parent();
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Carries the head to {@code target} (body pixels) on its neck: bent to reach it if it's close, or
     * stretched along a straight line, every link drawn out, if it's further than the neck reaches.
     */
    private static void stretchTo(Frames f, int[] parents, int[] neck, int head, double[] target, double maxStretch) {
        int n = neck.length;
        double[][] joints = new double[n + 1][];
        for (int i = 0; i < n; i++) joints[i] = f.world()[neck[i]].origin();
        joints[n] = f.world()[head].origin();
        double rest = 0;
        for (int i = 0; i < n; i++) rest += LimbIK.len(LimbIK.sub(joints[i + 1], joints[i]));
        double d = LimbIK.len(LimbIK.sub(target, joints[0]));
        double stretch = Math.max(1, Math.min(maxStretch, d / Math.max(1e-6, rest)));
        double[][] solved;
        if (stretch > 1) {
            solved = new double[n + 1][];
            double[] u = LimbIK.norm(LimbIK.sub(target, joints[0]));
            double run = 0;
            solved[0] = joints[0];
            for (int i = 0; i < n; i++) {
                run += LimbIK.len(LimbIK.sub(joints[i + 1], joints[i])) * stretch;
                solved[i + 1] = LimbIK.add(joints[0], LimbIK.scale(u, run));
            }
        } else {
            solved = n + 1 >= 3 ? LimbIK.solve(joints, target, new double[]{0, 1, 0}) : new double[][]{joints[0], target};
        }
        double[] headWas = LimbIK.sub(joints[n], joints[n - 1]);
        for (int i = 0; i < n; i++) {
            Mat4 m = f.world()[neck[i]];
            double[] was = LimbIK.norm(LimbIK.sub(joints[i + 1], joints[i])), now = LimbIK.norm(LimbIK.sub(solved[i + 1], solved[i]));
            f.world()[neck[i]] = Mat4.of(LimbIK.mul3(LimbIK.between(was, now), m.rotation()), solved[i]).scale(1, stretch, 1);
        }
        // The head keeps its turn from the neck, along the neck's new last line.
        double[] last = LimbIK.norm(LimbIK.sub(solved[n], solved[n - 1]));
        double[] q = LimbIK.between(LimbIK.norm(headWas), last);
        f.world()[head] = Mat4.of(LimbIK.mul3(q, f.world()[head].rotation()), solved[n]);
        rehang(f, parents, head);
    }

    /** Pitches a bone (and all hung on it) about the body's width through its own origin, degrees (nose up +). */
    private static void turnAbout(Frames f, int[] parents, int bone, double degrees) {
        if (Math.abs(degrees) < 1e-3) return;
        double a = Math.toRadians(degrees), c = Math.cos(a), sn = Math.sin(a);
        // (z, y) turned so the front (-Z) rises: y' = c y - s z, z' = s y + c z.
        double[] turn = {1, 0, 0, 0, c, -sn, 0, sn, c};
        Mat4 m = f.world()[bone];
        f.world()[bone] = Mat4.of(LimbIK.mul3(turn, m.rotation()), m.origin());
        rehang(f, parents, bone);
    }

    /** Swells (or shrinks) every bone with this role, and what hangs on it, about its own origin. */
    private static void swell(BodyAssembly.Assembled body, Frames f, int[] parents, String role, double scale) {
        if (Math.abs(scale - 1) < 1e-3) return;
        for (int i = 0; i < body.bones().size(); i++) {
            if (!body.bones().get(i).role().equals(role)) continue;
            f.world()[i] = f.world()[i].scale(scale, scale, scale);
            rehang(f, parents, i);
        }
    }

    private static double[][] joints(Frames f, BodyLimbs.Limb limb) {
        double[][] joints = new double[limb.chain().length][];
        for (int k = 0; k < joints.length; k++) joints[k] = f.world()[limb.chain()[k]].origin();
        return joints;
    }

    /** Most a segment turns from the one in front, degrees. */
    private static final double MAX_BEND = 50;

    /**
     * Bends a long body down its length, front to back: each segment turns about its joint with
     * the one in front so its hips rise or fall by what its own feet ask ({@link LimbRig#bend}),
     * as far as keeps them all in reach.
     */
    private static void bend(Frames f, int[] parents, List<BodyLimbs.Limb> limbs, LimbRig rig, int[] flex,
                             double[][] ankles, boolean[] lifted, float partial) {
        int segs = flex.length;
        double[] start = new double[segs];
        for (int k = 1; k < segs; k++) start[k] = centre(f, limbs, k);
        for (int k = 1; k < segs; k++) {
            int joint = flex[k];
            if (joint < 0 || Double.isNaN(start[k])) continue;
            // A turn moves the hips along the body as well as up or down, which changes what's in
            // reach: look again after each turn, a couple of times.
            for (int pass = 0; pass < 3; pass++) {
                double now = centre(f, limbs, k);
                double want = rig.bend(k, partial) - (now - start[k]);
                // Only as far as every planted foot on this segment can still reach.
                double[][] hips = new double[limbs.size()][];
                boolean[] skip = new boolean[limbs.size()];
                for (int i = 0; i < limbs.size(); i++) {
                    hips[i] = f.world()[limbs.get(i).chain()[0]].origin();
                    skip[i] = lifted[i] || limbs.get(i).segment() != k;
                }
                double[] band = BodyFit.band(limbs, hips, ankles, skip);
                if (band != null) want = band[0] <= band[1] ? Math.max(band[0], Math.min(band[1], want)) : (band[0] + band[1]) / 2;
                if (Math.abs(want) < 0.05) break;
                double[] o = f.world()[joint].origin();
                double[] c = hipCentre(f, limbs, k);
                double ry = c[1] - o[1], rz = c[2] - o[2], rho = Math.hypot(ry, rz);
                if (rho < 1) break;
                // (Never past straight up or down from the joint, and never the wrong way to get there.)
                double ty = Math.max(Math.min(ry, -0.95 * rho), Math.min(Math.max(ry, 0.95 * rho), ry + want));
                double tz = (rz < 0 ? -1 : 1) * Math.sqrt(rho * rho - ty * ty);
                double d = Math.atan2(ty, tz) - Math.atan2(ry, rz);
                if (d > Math.PI) d -= 2 * Math.PI;
                if (d < -Math.PI) d += 2 * Math.PI;
                // No more than MAX_BEND from the segment in front, all passes together.
                double bent = bentBy(f, parents, joint);
                double max = Math.toRadians(MAX_BEND);
                d = Math.max(-max - bent, Math.min(max - bent, d));
                if (Math.abs(d) < 1e-4) break;
                double cs = Math.cos(d), sn = Math.sin(d);
                // A turn about the body's width through the joint: (z, y) rotated by d.
                double[] turn = {1, 0, 0, 0, cs, sn, 0, -sn, cs};
                f.world()[joint] = Mat4.of(LimbIK.mul3(turn, f.world()[joint].rotation()), o);
                rehang(f, parents, joint);
            }
        }
    }

    /** How far a joint is already turned (about the body's width) from where its parent alone puts it, radians. */
    private static double bentBy(Frames f, int[] parents, int joint) {
        Mat4 was = f.world()[parents[joint]].mul(f.local()[joint]);
        double[] a = was.rotation(), b = f.world()[joint].rotation();
        // Compare where each sends the bone's own Y axis, in the (z, y) plane.
        double d = Math.atan2(b[4], b[7]) - Math.atan2(a[4], a[7]);
        return Math.atan2(Math.sin(d), Math.cos(d));
    }

    private static double centre(Frames f, List<BodyLimbs.Limb> limbs, int segment) {
        double[] c = hipCentre(f, limbs, segment);
        return c == null ? Double.NaN : c[1];
    }

    private static double[] hipCentre(Frames f, List<BodyLimbs.Limb> limbs, int segment) {
        double[] c = new double[3];
        int n = 0;
        for (BodyLimbs.Limb l : limbs) {
            if (l.segment() != segment) continue;
            double[] h = f.world()[l.chain()[0]].origin();
            for (int k = 0; k < 3; k++) c[k] += h[k];
            n++;
        }
        if (n == 0) return null;
        for (int k = 0; k < 3; k++) c[k] /= n;
        return c;
    }

    /** Recomputes everything hung (however far down) off a bone whose frame changed. */
    private static void rehang(Frames f, int[] parents, int bone) {
        boolean[] moved = new boolean[parents.length];
        moved[bone] = true;
        for (int i = bone + 1; i < parents.length; i++) {
            if (parents[i] < 0 || !moved[parents[i]]) continue;
            f.world()[i] = f.world()[parents[i]].mul(f.local()[i]);
            moved[i] = true;
        }
    }

    /** A hand's rotation turned, {@code amount} of the way, so it points (wrist to fingertips) along {@code way}. */
    private static double[] pointed(double[] rot, double[] way, double amount) {
        if (LimbIK.len(way) < 1e-6) return rot;
        double[] hangs = LimbIK.norm(new double[]{-rot[1], -rot[4], -rot[7]});
        return LimbIK.mul3(LimbIK.turn(hangs, LimbIK.norm(way), amount), rot);
    }

    /**
     * A bone's lowest corner and its furthest one (a fingertip), from its origin, turned by {@code rot},
     * pixels; the origin stands in when nothing is lower or further.
     */
    private static double[][] extremes(BodyAssembly.Placed bone, double[] rot) {
        Mat4 m = Mat4.of(rot, new double[3]).scale(1, bone.stretch(), 1);
        double[] low = new double[3], far = new double[3];
        double reach = 0;
        for (BodyPart.Cube c : bone.cubes()) {
            for (int k = 0; k < 8; k++) {
                double[] p = m.apply((k & 1) == 0 ? c.from()[0] : c.to()[0], (k & 2) == 0 ? c.from()[1] : c.to()[1],
                        (k & 4) == 0 ? c.from()[2] : c.to()[2]);
                if (p[1] < low[1]) low = p;
                double d = LimbIK.dot(p, p);
                if (d > reach) {
                    reach = d;
                    far = p;
                }
            }
        }
        return new double[][]{low, far};
    }

    /** How far above the ground a swinging hand's lowest point is kept, pixels. */
    private static final double HAND_CLEARANCE = 0.3;

    /**
     * Free hands: onto what they're braced on (eased in and out by the brace's weight), turned to
     * point into it; and wherever the animation has them, never down through the ground.
     */
    private static void hands(BodyAssembly.Assembled body, Frames f, int[] parents, HandRig hands, Reach reach, double[] aim,
                              BodyFrame frame, float partial) {
        List<BodyLimbs.Limb> arms = hands.arms();
        for (int i = 0; i < arms.size(); i++) {
            BodyLimbs.Limb arm = arms.get(i);
            double[][] joints = joints(f, arm);
            int last = joints.length - 1;
            double[] target = joints[last].clone();
            double w = hands.weight(i, partial);
            double[] braced = w > 0.001 ? hands.hand(i, partial) : null;
            double[] endRot = f.world()[arm.chain()[last]].rotation();
            double[] pole = arm.pole();
            boolean move = false;
            double reaching = reach == null || aim == null ? 0 : reach.weight(i, partial);
            if (reaching > 0.001) {
                // Going for something: that wins over any brace. Fingers first.
                double[] base = braced != null ? LimbIK.lerp(target, frame.toBody(braced[0], braced[1], braced[2]), w) : target;
                target = LimbIK.lerp(base, reach.handTarget(arm, i, true, aim, joints[0], frame.scale()), reaching);
                endRot = pointed(endRot, LimbIK.sub(aim, target), reaching);
                move = true;
            } else if (braced != null) {
                target = LimbIK.lerp(target, frame.toBody(braced[0], braced[1], braced[2]), w);
                double[] point = hands.pointing(i);
                if (point != null) {
                    // Turn the hand, as far as the brace has say, to point the way it's braced.
                    double[] o = frame.toBody(0, 0, 0), p = frame.toBody(point[0], point[1], point[2]);
                    double[] want = LimbIK.norm(new double[]{p[0] - o[0], p[1] - o[1], p[2] - o[2]});
                    double[] hangs = LimbIK.norm(new double[]{-endRot[1], -endRot[4], -endRot[7]});
                    endRot = LimbIK.mul3(LimbIK.turn(hangs, want, w), endRot);
                }
                move = true;
            } else {
                // Only lifting a swinging hand: keep the elbow the way the animation bent it.
                double[] axis = LimbIK.sub(joints[last], joints[0]);
                if (LimbIK.len(axis) > 1e-6) {
                    axis = LimbIK.norm(axis);
                    double[] off = LimbIK.sub(joints[1], joints[0]);
                    double[] v = LimbIK.sub(off, LimbIK.scale(axis, LimbIK.dot(off, axis)));
                    if (LimbIK.len(v) > 0.3) pole = LimbIK.norm(v);
                }
            }
            // The ground under the hand where it is now, not just where it hangs at rest: its lowest
            // corner and its fingertips (however the hand is turned) each stay above the ground under them.
            double[][] corners = extremes(body.bones().get(arm.chain()[last]), endRot);
            double floorY = Double.NaN;
            for (double[] c : corners) {
                double[] at = frame.toWorld(target[0] + c[0], target[1] + c[1], target[2] + c[2]);
                double y = hands.floorAt(at[0], at[2]);
                if (Double.isNaN(y) || (!Double.isNaN(hands.floor(i)) && hands.floor(i) > y && c == corners[0])) y = hands.floor(i);
                if (Double.isNaN(y)) continue;
                double need = frame.toBody(0, y, 0)[1] + HAND_CLEARANCE - c[1];
                if (Double.isNaN(floorY) || need > floorY) floorY = need;
            }
            if (!Double.isNaN(floorY) && target[1] < floorY) {
                target[1] = floorY;
                move = true;
            }
            if (!move) continue;
            double[][] solved = LimbIK.solve(joints, target, pole);
            LimbIK.apply(f.world(), f.local(), parents, arm.chain(), solved, endRot, 1);
        }
    }
}
