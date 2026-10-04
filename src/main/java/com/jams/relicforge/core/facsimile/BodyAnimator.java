package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.random.Seeds;

import java.util.List;

/**
 * Procedural animation for a Facsimile: how far each bone turns from its rest pose this frame.
 * Nothing is keyframed. The wrongness comes from the rules: arms that swing with the leg on the
 * same side, limbs that jump between poses instead of moving through them, a body that glides
 * without its legs keeping up, a head that tilts as if curious, fingers that twitch, a jaw that
 * hangs, and, when a quirk holds it still, no breathing at all.
 */
public final class BodyAnimator {
    private BodyAnimator() {}

    /**
     * @param limbSwing  how far it has walked (vanilla's walk animation position)
     * @param amount     how fast it is walking, 0 to 1
     * @param age        ticks alive plus partial tick
     * @param headYaw    head turn from the body, degrees
     * @param headPitch  head tilt, degrees
     * @param holding    a quirk is holding it still
     * @param statue     holding still because it is being watched (not even the head moves)
     * @param windup     winding up a relic
     * @param rushing    sprinting at its prey
     * @param attack     the melee swing, 0 to 1
     * @param seed       per-entity, so a crowd doesn't move in step
     * @param steady     how firmly its free arms are held (reaching for something), 0 to 1: they swing that much less
     * @param airborne   off the ground and out of the water (wings open and beat)
     * @param swimming   in water (fins and gills work, limbs paddle)
     * @param move       the fighting move under way, or null; {@code phase} and {@code progress} (0 to 1) within it
     */
    public record Input(float limbSwing, float amount, float age, float headYaw, float headPitch, boolean holding,
                        boolean statue, boolean windup, boolean rushing, float attack, long seed, String gait, boolean owl,
                        double steady, boolean airborne, boolean swimming, FacsimileKit.Move move, FacsimileKit.Phase phase,
                        double progress) {
        public Input(float limbSwing, float amount, float age, float headYaw, float headPitch, boolean holding,
                     boolean statue, boolean windup, boolean rushing, float attack, long seed, String gait, boolean owl) {
            this(limbSwing, amount, age, headYaw, headPitch, holding, statue, windup, rushing, attack, seed, gait, owl, 0);
        }

        public Input(float limbSwing, float amount, float age, float headYaw, float headPitch, boolean holding,
                     boolean statue, boolean windup, boolean rushing, float attack, long seed, String gait, boolean owl,
                     double steady) {
            this(limbSwing, amount, age, headYaw, headPitch, holding, statue, windup, rushing, attack, seed, gait, owl, steady,
                    false, false, null, FacsimileKit.Phase.NONE, 0);
        }

        boolean in(FacsimileKit.Move m) {
            return move == m && phase != FacsimileKit.Phase.NONE;
        }
    }

    /** How far its wings fold away when grounded (degrees about the socket's Y), and its wing fingers along them. */
    public static final double WING_FOLD = 116, FINGER_FOLD = 130;

    private static final double DEG = 180 / Math.PI;

    public static double[][] pose(BodyAssembly.Assembled body, Input in) {
        List<BodyAssembly.Placed> bones = body.bones();
        double[][] out = new double[bones.size()][3];
        if (in.statue()) return out; // perfectly, unnaturally still

        String gait = in.gait();
        String family = body.family();
        boolean stutter = gait.equals("stutter");
        double age = stutter ? Math.floor(in.age() / 3) * 3 : in.age();
        double swing = in.limbSwing();
        if (stutter) {
            // Poses snap from one to the next, and now and then hold a beat too long.
            swing = Math.floor(swing * 1.5) / 1.5;
            if (unit(Seeds.mix(in.seed() ^ (long) Math.floor(in.age() / 23))) < 0.25) swing = Math.floor(swing);
        }
        double speed = switch (gait) {
            case "scuttle" -> 1.9;
            case "drag" -> 0.55;
            default -> 1.0;
        };
        double phase = swing * 0.6662 * speed;
        double amp = Math.min(1, in.amount() * 1.4) * 0.9 * switch (gait) {
            case "glide" -> 0.12;      // it moves; its legs barely do
            case "scuttle" -> 0.55;
            case "drag" -> 1.3;
            default -> 1.0;
        };
        if (in.holding()) amp = 0;
        // A neck turns with the head: a share of the look goes down it, so a long neck sweeps round
        // after you instead of the head swivelling on a stiff post.
        int necks = 0;
        for (BodyAssembly.Placed b : bones) if (isNeck(b)) necks++;
        double yawLook = in.owl() ? in.headYaw() : Math.max(-80, Math.min(80, in.headYaw()));
        double neckShare = necks == 0 ? 0 : Math.min(0.6, 0.25 * necks);

        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed b = bones.get(i);
            double[] o = out[i];
            int s = b.side();
            switch (b.kind()) {
                case LEG -> {
                    double phi = phase + (s < 0 ? 0 : Math.PI);
                    double a = amp * (gait.equals("limp") && s < 0 ? 0.35 : 1);
                    if (b.chain() == 0) o[0] += a * Math.cos(phi) * DEG;
                    else if (b.chain() == 1) o[0] -= a * Math.max(0, Math.sin(phi)) * 0.9 * DEG;
                    if (in.swimming() && b.chain() == 0) o[0] += Math.sin(age * 0.45 + (s < 0 ? 0 : Math.PI)) * 22;   // kicking
                }
                case ARM -> {
                    double phi = switch (family) {
                        case "crawler" -> phase + (s < 0 ? Math.PI : 0);
                        case "many" -> phase + (s < 0 ? 0 : Math.PI) + b.segment() * Math.PI / 2;
                        case "dragger" -> phase + (s < 0 ? 0 : Math.PI);
                        default -> gait.equals("offbeat") ? phase + (s < 0 ? 0 : Math.PI)   // same side as the leg: wrong
                                : phase + (s < 0 ? Math.PI : 0);
                    };
                    boolean walksOnIt = !family.equals("biped");
                    double a = amp * (walksOnIt ? 1 : 0.6 * (1 - Math.max(0, Math.min(1, in.steady()))));
                    if (b.chain() == 0) {
                        o[0] += a * Math.cos(phi) * DEG;
                        if (!walksOnIt) {
                            if (in.rushing()) o[0] += 75;                        // reaching for you
                            o[0] += Math.sin(in.attack() * Math.PI) * 95;        // the blow
                            if (in.windup()) {
                                o[0] += 20;
                                o[2] += s * 65;                                  // arms flung wide
                            }
                        }
                    } else if (b.chain() == 1) {
                        o[0] += a * Math.max(0, Math.sin(phi)) * (walksOnIt ? -0.9 : 0.6) * DEG;
                    }
                    if (in.swimming() && b.chain() == 0) {
                        // A stroke: both arms sweep round together, wrongly slow.
                        double st = Math.sin(age * 0.3);
                        o[0] += 60 + st * 50;
                        o[2] += s * (25 + st * 20);
                    }
                }
                case TORSO -> {
                    if (!in.holding()) o[0] += Math.sin(age * 0.08 + (in.seed() & 7)) * 1.2;   // breathing
                    if (family.equals("many")) o[1] += Math.sin(phase * 0.5 + b.segment()) * 7 * Math.min(1, in.amount() * 2);
                    if (gait.equals("limp") && b.parent() < 0) o[2] += Math.sin(phase) * 7 * Math.min(1, in.amount() * 2);
                    if (gait.equals("drag") && b.parent() < 0) o[0] += Math.sin(phase * 2) * 4 * Math.min(1, in.amount() * 2);
                    // Swimming, an upright body lies down along its way, and undulates.
                    if (in.swimming() && b.parent() < 0 && family.equals("biped")) o[0] -= 65 * Math.min(1, in.amount() * 3);
                    if (in.swimming()) o[1] += Math.sin(age * 0.4 + b.segment()) * 6;
                }
                case NECK -> {
                    o[0] -= in.headPitch() * 0.15;
                    if (!in.holding()) o[2] += Math.sin(age * 0.05 + i) * 3;
                }
                case HEAD -> {
                    if (i == body.head()) {
                        // Minecraft's pitch is positive looking down and its model space is upside down
                        // from ours, so both turns change sign here.
                        o[1] -= yawLook * (1 - neckShare);
                        o[0] += -in.headPitch() * 0.85 + (in.windup() ? 25 : 0);
                        // A slow tilt, as if puzzling over you.
                        double tilt = Math.sin(age * 0.013 + (in.seed() & 63));
                        o[2] += tilt * tilt * tilt * 16;
                    } else if (isNeck(b)) {
                        o[1] -= yawLook * neckShare / necks;
                        o[0] -= in.headPitch() * 0.15 / necks;
                    } else if (b.role().equals("jaw")) {
                        o[0] += jaw(age, in);
                    } else if (b.role().equals("split_l") || b.role().equals("split_r")) {
                        // A head split down the middle: its halves part sideways, like jaws.
                        o[2] += (b.role().equals("split_l") ? 1 : -1) * jaw(age, in) * 0.6;
                    } else if (b.role().equals("hinge")) {
                        // A head split on the slant: its top lifts away from the cut.
                        o[2] -= jaw(age, in) * 0.7;
                    } else if (b.role().equals("twitch")) {
                        twitch(o, age, in.seed(), i);
                    }
                }
                case JAW -> o[0] += jaw(age, in);
                case GROWTH -> {
                    switch (b.role()) {
                        case "jaw" -> o[0] += jaw(age, in) * 0.5;
                        case "twitch", "cord_end" -> twitch(o, age, in.seed(), i);
                        case "sway" -> {
                            o[0] += Math.sin(age * 0.12 + i) * 12;
                            o[2] += Math.cos(age * 0.09 + i) * 10;
                        }
                        case "cord" -> {
                            // Hangs and swings, a little behind the link before it.
                            o[0] += Math.sin(age * 0.1 - b.chain() * 0.7 + i) * 9;
                            o[2] += Math.cos(age * 0.08 - b.chain() * 0.6 + i) * 7;
                        }
                        case "wing_l", "wing_r", "wingf_l", "wingf_r" -> wing(o, b.role(), age, in);
                        case "fin" -> o[2] += Math.sin(age * (in.swimming() ? 0.55 : 0.08) + i) * (in.swimming() ? 14 : 3);
                        case "gill" -> {
                            // The flaps lift as it breathes: deep and quick in water, a slow gasp out of it.
                            double breath = in.swimming() ? 0.5 + 0.5 * Math.sin(age * 0.35 + i) : Math.max(0, Math.sin(age * 0.06 + i));
                            o[0] -= breath * (in.swimming() ? 32 : 20);
                        }
                        case "rib_l", "rib_r" -> o[2] += (b.role().equals("rib_l") ? 1 : -1) * maw(age, in);
                        default -> o[0] += Math.sin(age * 0.05 + i) * 2;
                    }
                }
            }
            if ((b.kind() == BodyAssembly.Kind.ARM || b.kind() == BodyAssembly.Kind.LEG) && b.role().equals("twitch")) {
                twitch(o, age, in.seed(), i);
            }
        }
        return out;
    }

    /**
     * Wings: folded down its back on the ground (now and then half opening, as if stretching); open in
     * the air, flapping steadily (a quick downstroke, a slower upstroke); spread wide and beating as it winds
     * up a swoop, swept back as it dives. The arm turns about the socket's Y (out of its back), which
     * for the left wing (along -X) brings the tip down; the right mirrors it.
     */
    private static void wing(double[] o, String role, double age, Input in) {
        double side = role.endsWith("_l") ? 1 : -1;
        boolean finger = role.startsWith("wingf");
        double open, beat;
        if (in.in(FacsimileKit.Move.SWOOP)) {
            double p = in.progress();
            open = switch (in.phase()) {
                case WINDUP -> Math.min(1, p * 3);
                case ACTIVE -> 0.85;
                default -> 1 - p;
            };
            beat = in.phase() == FacsimileKit.Phase.WINDUP ? Math.sin(age * 1.3) * 40 * Math.min(1, p * 2) : 0;
            if (in.phase() == FacsimileKit.Phase.ACTIVE) beat = 25;   // swept down and back to dive
        } else if (in.airborne()) {
            // Flying: full, heavy wingbeats, a hard downstroke and a slower recovery, the wings half
            // folding in on the upstroke and the fingers trailing the arm.
            double ph = age * FLAP_RATE + (in.seed() & 15) * 0.4;
            beat = -flap(ph) * FLAP_ARC - 18;   // (beat turns the tips down; centred a little above level)
            open = 0.82 + 0.18 * Math.max(0, -flap(ph - 0.6));
            if (finger) beat = -flap(ph - 0.9) * FLAP_ARC * 0.55;
        } else {
            // Every so often it half opens them, holds a moment, and folds them back.
            double w = Math.sin(age * 0.021 + (in.seed() & 31));
            open = w > 0.93 ? (w - 0.93) / 0.07 * 0.55 : 0;
            beat = 0;
        }
        if (in.swimming()) open *= 0.3;   // swept back in the water
        if (finger) {
            o[1] -= side * FINGER_FOLD * open;
            if (in.airborne() && !in.in(FacsimileKit.Move.SWOOP)) o[1] += side * beat * open;
        } else {
            o[1] -= side * (WING_FOLD * open + 12 * open);   // and a little above level when open
            o[1] += side * beat * open;
        }
    }

    /** A flying wingbeat: radians per tick, and the swing either side of level, degrees. */
    public static final double FLAP_RATE = 0.62, FLAP_ARC = 46;

    /**
     * One wingbeat, -1 (tips down) to 1 (tips up), by phase: the downstroke takes a third of the beat,
     * the upstroke the rest.
     */
    static double flap(double phase) {
        double t = phase / (2 * Math.PI);
        t -= Math.floor(t);
        return t < 1 / 3.0 ? Math.cos(t * 3 * Math.PI) : -Math.cos((t - 1 / 3.0) * 1.5 * Math.PI);
    }

    /** How far a rib maw's ribs stand open, degrees: a slow working gape, wide as it winds up to feed, snapping shut. */
    private static double maw(double age, Input in) {
        double idle = (Math.sin(age * 0.07) + 1) * 4;
        if (!in.in(FacsimileKit.Move.DEVOUR)) return idle;
        double p = in.progress();
        return switch (in.phase()) {
            case WINDUP -> idle + (70 - idle) * Math.min(1, p * 1.5) + Math.sin(age * 2.1) * 4;
            case ACTIVE -> 70 * Math.max(0, 1 - p * 3);
            default -> idle * p;
        };
    }

    /** A neck bone of a head part (a long neck's links). */
    private static boolean isNeck(BodyAssembly.Placed b) {
        return (b.kind() == BodyAssembly.Kind.HEAD || b.kind() == BodyAssembly.Kind.NECK) && b.role().equals("neck");
    }

    private static double jaw(double age, Input in) {
        return (Math.sin(age * 0.21) + 1) * 5 + Math.sin(in.attack() * Math.PI) * 35 + (in.windup() ? 22 : 0);
    }

    /** Every so often a bone jerks to one side and eases back. */
    private static void twitch(double[] o, double age, long seed, int bone) {
        long window = (long) Math.floor((age + bone * 3) / 7);
        double h = unit(Seeds.mix(seed ^ window * 31 ^ bone));
        if (h >= 0.14) return;
        double frac = ((age + bone * 3) / 7) - window;
        double ease = 1 - frac * frac;
        double angle = (unit(Seeds.mix(seed + window + bone)) - 0.5) * 50 * ease;
        o[(int) (h * 100) % 3] += angle;
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }
}
