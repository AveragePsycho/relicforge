package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Reaching for prey. With something to go for, a body's hands go for it:
 * <ul>
 *   <li>just out of its reach, a biped's free hands go up towards you, fingers first, held there
 *       (inside its reach it strikes instead);</li>
 *   <li>rushing, both arms are thrown out at you, held straight while you're out of reach;</li>
 *   <li>winding up a relic, they spread wide either side of you, as if to take you in;</li>
 *   <li>striking, one hand (each blow the next one) drives straight at you and the body
 *       leans in behind it, its feet planted.</li>
 * </ul>
 * A body that walks on its arms rears up instead: a crawler lifts its arms off the ground, a
 * centipede its front pair, and claws at you while its other limbs hold it up; the body tips
 * back onto them. Held still by a quirk, a reach freezes where it is.
 *
 * Its fighting moves ({@link FacsimileKit}) show here too, as tells you can learn: a blade arm
 * goes up and back, then sweeps across in front; grasping hands spread either side of you, then
 * close on you and hold; (the neck's lunge, the head's spit and the sacs' swelling are in
 * {@link BodyPose}).
 * A mutant's own moves use every arm it can spare: a slam raises them overhead and brings them
 * down in front, a roar flings them wide and back, a leap sweeps them back as it crouches (lower:
 * {@link #crouch}) and throws them forward in the air, a throw closes like a grab and flings up.
 *
 * Client side only, like {@link LimbRig} and {@link HandRig}.
 */
public final class Reach {

    /**
     * What it's going for this tick.
     *
     * @param at       the point to reach for (the target's chest, world), or null for nothing
     * @param windup   winding up a relic
     * @param rushing  sprinting at it
     * @param striking a melee swing is under way
     * @param frozen   held still by a quirk
     */
    public record Aim(double[] at, boolean windup, boolean rushing, boolean striking, boolean frozen,
                      FacsimileKit.Move move, FacsimileKit.Phase phase, double progress) {
        public static final Aim NONE = new Aim(null, false, false, false, false);

        public Aim(double[] at, boolean windup, boolean rushing, boolean striking, boolean frozen) {
            this(at, windup, rushing, striking, frozen, null, FacsimileKit.Phase.NONE, 0);
        }
    }

    private final List<BodyLimbs.Limb> free;
    private final List<BodyLimbs.Limb> walking;
    /** Indices into {@code walking} of the limbs that rear up to claw. */
    private final int[] rearing;
    private final boolean biped;
    private final double[] w, prevW, rear, prevRear;
    private double lean, prevLean;
    private double[] at, prevAt;
    private int strikes, striker = -1;
    private boolean wasStriking;
    private boolean windup, rushing;
    /** The fighting move under way, its phase, and how far through that phase (now and last tick). */
    private FacsimileKit.Move move;
    private FacsimileKit.Phase phase = FacsimileKit.Phase.NONE;
    private double progress, prevProgress;
    /** Which arms make which moves (a blade on the left, grasping hands on the right...), by limb. */
    private final boolean[] freeBlade, freeGrab, walkBlade, walkGrab;

    public Reach(List<BodyLimbs.Limb> walking, List<BodyLimbs.Limb> free, String family) {
        this.walking = walking;
        this.free = free;
        this.biped = family.equals("biped");
        List<Integer> r = new ArrayList<>();
        for (int i = 0; i < walking.size(); i++) {
            BodyLimbs.Limb l = walking.get(i);
            boolean rears = switch (family) {
                case "crawler" -> l.kind() == BodyAssembly.Kind.ARM;
                case "many" -> l.kind() == BodyAssembly.Kind.ARM && l.segment() == 0;
                default -> false; // a dragger hauls itself on its arms: it can't spare them
            };
            if (rears) r.add(i);
        }
        rearing = r.stream().mapToInt(Integer::intValue).toArray();
        w = new double[free.size()];
        prevW = new double[free.size()];
        rear = new double[walking.size()];
        prevRear = new double[walking.size()];
        freeBlade = new boolean[free.size()];
        freeGrab = new boolean[free.size()];
        walkBlade = new boolean[walking.size()];
        walkGrab = new boolean[walking.size()];
    }

    /** Tells it which moves each side's arms make (from the arm parts it's built from). */
    public void armMoves(java.util.Set<FacsimileKit.Move> left, java.util.Set<FacsimileKit.Move> right) {
        for (int i = 0; i < free.size(); i++) {
            java.util.Set<FacsimileKit.Move> m = free.get(i).side() < 0 ? left : right;
            freeBlade[i] = m.contains(FacsimileKit.Move.BLADE);
            freeGrab[i] = m.contains(FacsimileKit.Move.GRAB);
        }
        for (int i = 0; i < walking.size(); i++) {
            BodyLimbs.Limb l = walking.get(i);
            java.util.Set<FacsimileKit.Move> m = l.kind() != BodyAssembly.Kind.ARM ? java.util.Set.of() : l.side() < 0 ? left : right;
            walkBlade[i] = m.contains(FacsimileKit.Move.BLADE);
            walkGrab[i] = m.contains(FacsimileKit.Move.GRAB);
        }
    }

    /** Whether free arm {@code i} (or walking limb {@code i}) takes part in the move under way. */
    private boolean inMove(int i, boolean freeArm) {
        if (move != null && FacsimileKit.BOSS.contains(move)) {
            // Every free arm, and the limbs it rears up on.
            if (freeArm) return true;
            for (int j : rearing) if (j == i) return true;
            return false;
        }
        if (move != FacsimileKit.Move.BLADE && move != FacsimileKit.Move.GRAB) return false;
        boolean[] tagged = freeArm ? (move == FacsimileKit.Move.BLADE ? freeBlade : freeGrab)
                : (move == FacsimileKit.Move.BLADE ? walkBlade : walkGrab);
        if (tagged[i]) return true;
        // No arm tagged for it (it came from elsewhere): every free arm joins in.
        if (!freeArm) return false;
        for (boolean b : tagged) if (b) return false;
        return true;
    }

    /**
     * One tick.
     *
     * @param lift how far the body sits above {@code f}'s feet position, blocks (its fit to its legs)
     * @param rig  the stepping, told which limbs are up off the ground (may be null)
     */
    /** How far a straining hand creeps out each tick held (of the whole reach): about eight seconds to full stretch. */
    public static final double STRAIN_STEP = 0.006;
    private boolean strain;

    /** Whether it's held still but straining towards its prey (see {@link #tick}). */
    public void strain(boolean on) {
        strain = on;
    }

    public void tick(BodyFrame f, double lift, Aim aim, LimbRig rig) {
        System.arraycopy(w, 0, prevW, 0, w.length);
        System.arraycopy(rear, 0, prevRear, 0, rear.length);
        prevLean = lean;
        prevAt = at;
        prevProgress = progress;
        if (aim.frozen()) {
            // Caught mid-reach, it stays caught; unless it's straining at someone who isn't looking (2026-11-03): then
            // its free hands creep out at them, a hair a tick, and never draw back while it's held.
            if (!strain || aim.at() == null) return;
            at = aim.at().clone();
            if (prevAt == null) prevAt = at;
            for (int i = 0; i < free.size() && i < w.length; i++) w[i] = Math.min(1, w[i] + STRAIN_STEP);
            return;
        }
        if (aim.move() != move || aim.phase() != phase) prevProgress = 0;
        move = aim.move();
        phase = aim.move() == null ? FacsimileKit.Phase.NONE : aim.phase();
        progress = aim.progress();
        double k = f.scale() / 16.0;
        if (aim.at() != null) at = aim.at().clone();
        if (prevAt == null) prevAt = at;
        windup = aim.windup();
        rushing = aim.rushing();
        if (aim.striking() && !wasStriking) {
            strikes++;
            striker = free.isEmpty() ? -1 : strikes % free.size();
        }
        wasStriking = aim.striking();
        boolean has = aim.at() != null;

        double strikeW = 0;
        for (int i = 0; i < free.size(); i++) {
            BodyLimbs.Limb arm = free.get(i);
            double want = 0;
            if (has) {
                double[] shoulder = f.toWorld(arm.hip()[0], arm.hip()[1], arm.hip()[2]);
                shoulder[1] += lift;
                double d = LimbIK.len(LimbIK.sub(at, shoulder));
                double reach = arm.length() * k;
                boolean outOfReach = d > reach * 1.05;
                if (outOfReach && d < reach * 2.3) want = 1;            // groping for you, just out of reach
                if (rushing && outOfReach) want = 1;
                if (windup) want = 0.9;
                if (aim.striking() && i == striker) want = 1;
            }
            if (inMove(i, true)) want = phase == FacsimileKit.Phase.RECOVER ? 1 - progress : 1;
            // In fast (a blow lands in a couple of ticks), out slower.
            w[i] += Math.max(-0.2, Math.min(aim.striking() && i == striker ? 0.5 : 0.3, want - w[i]));
            if (aim.striking() && i == striker) strikeW = w[i];
        }

        double rearW = 0;
        for (int j : rearing) {
            BodyLimbs.Limb l = walking.get(j);
            double want = 0;
            if (has) {
                double[] shoulder = f.toWorld(l.hip()[0], l.hip()[1], l.hip()[2]);
                shoulder[1] += lift;
                double d = LimbIK.len(LimbIK.sub(at, shoulder));
                if (windup || (aim.striking() && d < l.length() * k * 2.2) || d < l.length() * k * 1.3) want = 1;
            }
            if (inMove(j, false)) want = phase == FacsimileKit.Phase.RECOVER ? 1 - progress : 1;
            rear[j] += Math.max(-0.2, Math.min(0.3, want - rear[j]));
            rearW = Math.max(rearW, rear[j]);
            if (rig != null) rig.hold(j, rear[j] > 0.02);
        }

        double rushW = 0;
        for (int i = 0; i < free.size(); i++) if (rushing) rushW = Math.max(rushW, w[i]);
        // Leaning into a blow (nose down, degrees), or tipping back onto the hind limbs to rear up.
        double wantLean = (biped ? -(14 * strikeW + 7 * rushW) : 18 * rearW) + bossLean();
        lean += (wantLean - lean) * 0.4;
    }

    /** A mutant's moves throw its weight about: back to raise a slam, down into it; chest out to roar. */
    private double bossLean() {
        if (move == null || !FacsimileKit.BOSS.contains(move)) return 0;
        double p = progress;
        return switch (move) {
            case SLAM -> phase == FacsimileKit.Phase.WINDUP ? 12 * p : phase == FacsimileKit.Phase.ACTIVE ? 12 - 34 * p
                    : phase == FacsimileKit.Phase.RECOVER ? -22 * (1 - p) : 0;
            case ROAR -> phase == FacsimileKit.Phase.WINDUP ? 10 * p : phase == FacsimileKit.Phase.ACTIVE ? 16 : phase == FacsimileKit.Phase.RECOVER ? 16 * (1 - p) : 0;
            case LEAP -> phase == FacsimileKit.Phase.WINDUP ? -10 * p : phase == FacsimileKit.Phase.ACTIVE ? -16 : 0;
            default -> 0;
        };
    }

    /**
     * How far a leap's crouch sinks the body, 0 to 1 of its {@link #CROUCH} (the pose turns it into
     * pixels from the legs' length): down through the wind-up, springing up as it goes.
     */
    public double crouch(float partial) {
        if (move != FacsimileKit.Move.LEAP) return 0;
        double p = progress(partial);
        return phase == FacsimileKit.Phase.WINDUP ? Math.min(1, p * 1.4) : 0;
    }

    /** The deepest a crouch sinks, as a share of the walking limbs' length. */
    public static final double CROUCH = 0.3;

    /** How far the most-reaching free hand is reaching, 0 to 1 (the animation swings the arms that much less). */
    public double steady(float partial) {
        double most = 0;
        for (int i = 0; i < w.length; i++) most = Math.max(most, weight(i, partial));
        return most;
    }

    /** How far free hand {@code i} is reaching, 0 to 1. */
    public double weight(int i, float partial) {
        return i < w.length ? prevW[i] + (w[i] - prevW[i]) * partial : 0;
    }

    /** How far walking limb {@code i} is reared up off the ground, 0 to 1. */
    public double rear(int i, float partial) {
        return i < rear.length ? prevRear[i] + (rear[i] - prevRear[i]) * partial : 0;
    }

    /** The fighting move under way, or null. */
    public FacsimileKit.Move move() {
        return move;
    }

    public FacsimileKit.Phase phase() {
        return phase;
    }

    /** How far through the current phase of its move, 0 to 1, this frame. */
    public double progress(float partial) {
        return Math.max(0, Math.min(1, prevProgress + (progress - prevProgress) * partial));
    }

    /** Extra pitch for the body, degrees (nose up +). */
    public double lean(float partial) {
        return prevLean + (lean - prevLean) * partial;
    }

    /** What it's reaching for this frame (world), or null. */
    public double[] at(float partial) {
        if (at == null) return null;
        return prevAt == null ? at : LimbIK.lerp(prevAt, at, partial);
    }

    /**
     * Where a reaching hand goes (body pixels): at what it's reaching for, spread to either side
     * when winding up, a little apart when rushing, dead on when striking; and if that's out of
     * reach, as far towards it as the arm goes, held straight.
     *
     * @param target what it's reaching for, body pixels
     * @param free   whether {@code limb} is a free hand (index {@code i} among them) or a rearing walking limb
     */
    /** Which way an arm points for a mutant's move, body space (unnormalized), for the arm on {@code side}. */
    private double[] bossArm(int side) {
        double p = progress;
        FacsimileKit.Phase ph = phase;
        return switch (move) {
            case SLAM -> {
                double[] up = {side * 0.25, 1, 0.12}, mid = {side * 0.3, 0.25, -0.9}, down = {side * 0.25, -0.75, -0.6};
                if (ph == FacsimileKit.Phase.WINDUP) yield up;
                if (ph == FacsimileKit.Phase.ACTIVE) {
                    double[] d = new double[3];
                    for (int c = 0; c < 3; c++) d[c] = (1 - p) * (1 - p) * up[c] + 2 * p * (1 - p) * mid[c] + p * p * down[c];
                    yield d;
                }
                yield down;
            }
            case ROAR -> new double[]{side * 0.9, 0.35, 0.35};
            case LEAP -> ph == FacsimileKit.Phase.WINDUP ? new double[]{side * 0.35, -0.5, 0.75} : new double[]{side * 0.3, 0.55, -0.75};
            case THROW -> new double[]{side * 0.1, 0.85, -0.55};   // flung up and over
            default -> new double[]{0, -1, 0};
        };
    }

    public double[] handTarget(BodyLimbs.Limb limb, int i, boolean free, double[] target, double[] shoulder, double scale) {
        double px = 16 / scale;
        int side = limb.side() >= 0 ? 1 : -1;
        double[] t = target.clone();
        boolean strikingHand = free && i == striker && wasStriking;
        double length = limb.length();
        if (inMove(i, free) && move == FacsimileKit.Move.BLADE) {
            // Up and back for the tell; then a sweep across the front, from its own side to the other.
            double[] dir;
            if (phase == FacsimileKit.Phase.WINDUP) {
                dir = new double[]{side * 0.3, 0.85, 0.3};
            } else {
                double e = phase == FacsimileKit.Phase.ACTIVE ? progress : 1;
                double[] p0 = {side * 0.55, 0.45, -0.55}, p1 = {0, 0.1, -0.95}, p2 = {-side * 0.45, -0.25, -0.6};
                dir = new double[3];
                for (int c = 0; c < 3; c++) dir[c] = (1 - e) * (1 - e) * p0[c] + 2 * e * (1 - e) * p1[c] + e * e * p2[c];
            }
            return LimbIK.add(shoulder, LimbIK.scale(LimbIK.norm(dir), length * 0.95));
        }
        if (inMove(i, free) && move != null && FacsimileKit.BOSS.contains(move)
                && !(move == FacsimileKit.Move.THROW && phase != FacsimileKit.Phase.RECOVER)) {
            double[] dir = bossArm(side);
            return LimbIK.add(shoulder, LimbIK.scale(LimbIK.norm(dir), length * 0.95));
        }
        if (inMove(i, free) && (move == FacsimileKit.Move.GRAB || move == FacsimileKit.Move.THROW)) {
            // Spread either side of you, then closing on you.
            t[0] += side * (phase == FacsimileKit.Phase.WINDUP ? 0.75 : 0.15) * px;
            t[1] += (phase == FacsimileKit.Phase.WINDUP ? 0.3 : 0) * px;
            strikingHand = true;
        }
        if (!strikingHand) {
            if (windup) {
                t[0] += side * 0.8 * px;
                t[1] += 0.5 * px;
            } else {
                t[0] += side * (rushing ? 0.2 : 0.3) * px;
            }
        }
        double[] d = LimbIK.sub(t, shoulder);
        double len = LimbIK.len(d), most = length * 0.97;
        if (len > most) t = LimbIK.add(shoulder, LimbIK.scale(d, most / len));
        return t;
    }
}
