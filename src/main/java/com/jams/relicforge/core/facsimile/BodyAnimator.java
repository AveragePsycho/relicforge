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
     * @param move     the fighting move under way, or null; {@code phase} and {@code progress} (0 to 1) within it
     * @param flight   how it is flying (a winged one in the air), or null: then its wings keep their own steady clock
     */
    public record Input(float limbSwing, float amount, float age, float headYaw, float headPitch, boolean holding,
                        boolean statue, boolean windup, boolean rushing, float attack, long seed, String gait, boolean owl,
                        double steady, boolean airborne, boolean swimming, FacsimileKit.Move move, FacsimileKit.Phase phase,
                        double progress, Flight flight) {
        public Input(float limbSwing, float amount, float age, float headYaw, float headPitch, boolean holding,
                     boolean statue, boolean windup, boolean rushing, float attack, long seed, String gait, boolean owl,
                     double steady, boolean airborne, boolean swimming, FacsimileKit.Move move, FacsimileKit.Phase phase,
                     double progress) {
            this(limbSwing, amount, age, headYaw, headPitch, holding, statue, windup, rushing, attack, seed, gait, owl, steady,
                    airborne, swimming, move, phase, progress, null);
        }

        public Input withFlight(Flight f) {
            return new Input(limbSwing, amount, age, headYaw, headPitch, holding, statue, windup, rushing, attack, seed, gait, owl,
                    steady, airborne, swimming, move, phase, progress, f);
        }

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

    /**
     * How a flier is flying this frame, from how it is moving (worked out tick by tick on the client, see
     * {@link #effort}).
     *
     * @param phase  its wingbeat's clock, radians (it only ever adds up, faster or slower with the effort, so
     *               the beat never jumps)
     * @param power  how hard it's working its wings, 0 (gliding, wings held out) to 1 (beating hard to hover or climb)
     * @param lean   how far its body is tipped nose down into its flight, degrees (the renderer's lean)
     * @param bank   how far it's rolled into a turn, degrees, right wing down +
     * @param turn   how fast it's turning, degrees a tick (right +)
     * @param speed  how fast it's going, blocks a tick
     * @param climb  how fast it's rising (+) or sinking, blocks a tick
     */
    public record Flight(double phase, double power, double lean, double bank, double turn, double speed, double climb) {}

    /**
     * How hard a flier works its wings for how it's moving: hard to hang in the air or to climb, steadily
     * to cruise, not at all to glide down or dive; and every so often, cruising level, it rests them and
     * soars a while ({@code drift}, a slow wander between -1 and 1).
     *
     * @param cruise its usual speed, blocks a tick
     */
    public static double effort(double speed, double climb, double cruise, double drift) {
        cruise = Math.max(0.06, cruise);
        double hover = clamp01(1 - speed / (cruise * 0.55));
        double lift = clamp01(climb / (cruise * 0.35));
        double glide = clamp01(-climb / (cruise * 0.22));
        double soar = clamp01((drift - 0.45) / 0.3) * (1 - lift) * (1 - hover);
        double e = Math.max(0.5 + 0.5 * lift, hover) - 0.95 * glide - 0.85 * soar;
        return clamp01(e);
    }

    /** How fast the wingbeat's clock runs at an effort, radians a tick (before the body's tempo). */
    public static double flapRate(double power) {
        return FLAP_RATE * (0.6 + 0.7 * power);
    }

    /**
     * How far the body heaves up (+) with its wingbeat this frame, blocks: lifted on each downstroke,
     * settling as the wings come up, as much as it's working them.
     */
    public static double heave(Flight f, double scale) {
        if (f == null) return 0;
        return -flap(f.phase() - 0.5) * 0.045 * f.power() * Math.max(0.6, Math.min(2.5, scale));
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** How far its wings fold away when grounded (degrees about the socket's Y), and its wing fingers along them. */
    public static final double WING_FOLD = 116, FINGER_FOLD = 130;

    private static final double DEG = 180 / Math.PI;
    /** The most a running body leans forward, its build's own hunch included, degrees. */
    public static final double SPRINT_LEAN = 20;

    public static double[][] pose(BodyAssembly.Assembled body, Input in) {
        List<BodyAssembly.Placed> bones = body.bones();
        double[][] out = new double[bones.size()][3];
        if (in.statue()) return out; // perfectly, unnaturally still
        if (body.family().equals("fish")) {
            fish(body, in, out);
            return out;
        }
        if (body.family().equals("bell")) {
            bell(body, in, out);
            return out;
        }

        String gait = in.gait();
        String family = body.family();
        boolean stutter = gait.equals("stutter");
        // A machine (the Research Floor's defenders, rf700): smooth, even travel that stops dead at each end of its swing
        // and holds, never a wobble or a breath. (The old stutter read as lag on a robot, Jams 2026-11-02.)
        boolean servo = gait.equals("servo");
        // The Bloom's run: its feet let go of their footholds (LimbRig) and the legs swing through like a runner's.
        boolean sprint = gait.equals("sprint");
        // Legs gone (gore), down on its front (Facsimile#crawlPitch tips it): it hauls itself along hand over hand.
        boolean goreCrawl = gait.equals("gore_crawl");
        // How far the trunk turns for the run (nose up +), its legs turned back by as much so they still hang down.
        double sprintTurn = sprint ? (body.pitch() - Math.min(body.pitch() + 16, SPRINT_LEAN)) * Math.min(1, in.amount() * 1.5) : 0;
        double tempo = tempo(body.scale());
        double age = (stutter ? Math.floor(in.age() / 3) * 3 : in.age()) * tempo;
        double swing = in.limbSwing() * tempo;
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
        if (in.airborne()) amp = 0;   // gliding: legs trailing still, arms held to its sides, not walking on air
        // A crab off its footing swims as a crab does: its walking stride stops, its legs paddle and its claws fold in.
        boolean crabSwim = in.swimming() && crab(body);
        if (crabSwim) amp = 0;
        // A neck turns with the head: a share of the look goes down it, so a long neck sweeps round
        // after you instead of the head swivelling on a stiff post.
        int necks = 0;
        for (BodyAssembly.Placed b : bones) if (isNeck(b)) necks++;
        double yawLook = in.owl() ? in.headYaw() : Math.max(-80, Math.min(80, in.headYaw()));
        double neckShare = necks == 0 ? 0 : Math.min(0.6, 0.25 * necks);
        // Flying: how fast and how hard, the beat's clock, and how the body is tipped and rolled.
        Flight fl = in.airborne() ? in.flight() : null;
        boolean flying = fl != null;   // (only a winged body in the air; anything else falling or jumping keeps its own pose)
        double fast = fl == null ? (flying ? 1 : 0) : clamp01(fl.speed() / 0.3);
        double power = fl == null ? (flying ? 0.7 : 0) : fl.power();
        double beat = fl == null ? age * FLAP_RATE + (in.seed() & 15) * 0.4 : fl.phase();
        // Lying along the ground already (a crawler), its limbs hang straight down in flight and fold back
        // more to trail; an upright body laid flat by its lean has them trailing already.
        double lies = clamp01(body.pitch() / 80);
        boolean swooping = in.in(FacsimileKit.Move.SWOOP);
        double talons = swooping && in.phase() == FacsimileKit.Phase.ACTIVE ? clamp01((in.progress() - 0.35) / 0.4) : 0;
        if (fl != null) {
            // The head leads into a turn.
            yawLook += Math.max(-25, Math.min(25, fl.turn() * 3));
        }

        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed b = bones.get(i);
            double[] o = out[i];
            int s = b.side();
            switch (b.kind()) {
                case LEG -> {
                    double phi = phase + (s < 0 ? 0 : Math.PI);
                    double a = amp * (gait.equals("limp") && s < 0 ? 0.35 : 1);
                    if (sprint) {
                        // Running (the Bloom's sprint): long strides with the knee driven up and the heel kicked back.
                        if (b.chain() == 0) o[0] += a * 1.15 * Math.cos(phi) * DEG - (b.parent() >= 0 && body.bones().get(b.parent()).kind() == BodyAssembly.Kind.TORSO ? sprintTurn : 0);
                        else if (b.chain() == 1) o[0] -= a * (0.35 + 1.1 * Math.max(0, Math.sin(phi))) * DEG;
                    } else if (b.chain() == 0) o[0] += a * wave(servo, Math.cos(phi)) * DEG;
                    else if (b.chain() == 1) o[0] -= a * Math.max(0, wave(servo, Math.sin(phi))) * 0.9 * DEG;
                    if (in.swimming() && !crabSwim && b.chain() == 0) o[0] += Math.sin(age * 0.28 + (s < 0 ? 0 : Math.PI)) * 22;   // kicking
                    if (flying) flyLeg(o, b, s, beat, fast, power, lies, talons, swooping ? in.phase() : null);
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
                        o[0] += a * wave(servo, Math.cos(phi)) * DEG;
                        if (!walksOnIt) {
                            if (in.rushing()) o[0] += 75;                        // reaching for you
                            o[0] += Math.sin(in.attack() * Math.PI) * 95;        // the blow
                            if (in.windup()) {
                                o[0] += 20;
                                o[2] += s * 65;                                  // arms flung wide
                            }
                        }
                    } else if (b.chain() == 1) {
                        o[0] += a * Math.max(0, wave(servo, Math.sin(phi))) * (walksOnIt ? -0.9 : 0.6) * DEG;
                        if (sprint && !walksOnIt) o[0] += 55 * Math.min(1, in.amount() * 1.5);   // elbows bent, pumping
                    }
                    if (goreCrawl && !walksOnIt) {
                        // Reached out past its head and dragged back under it, one arm then the other.
                        double pull = Math.sin(phase * 0.8 + (s < 0 ? 0 : Math.PI));
                        double go = Math.min(1, in.amount() * 2);
                        if (b.chain() == 0) {
                            // (Its own: no reaching up for you from down there, only a swipe.)
                            o[0] = 140 + pull * 35 * go + Math.sin(in.attack() * Math.PI) * 30;
                            o[2] = -s * 12;
                        } else if (b.chain() == 1) {
                            o[0] += 20 + Math.max(0, -pull) * 45 * go;
                        }
                    }
                    if (flying) {
                        if (walksOnIt) {
                            // Forelegs in flight: reached forward a little and folded, swaying with the beat.
                            flyLeg(o, b, s, beat, fast, power, lies, talons, swooping ? in.phase() : null);
                            if (b.chain() == 0) o[0] += 30 * fast * lies;
                        } else if (!in.rushing() && in.attack() <= 0 && !in.windup()) {
                            // Held back along its sides, trailing in the wind and jolted by each stroke.
                            if (b.chain() == 0) {
                                o[0] -= 22 * fast + flap(beat - 1.6) * 7 * power;
                                o[2] -= s * (8 + 6 * fast);
                            } else if (b.chain() == 1) {
                                o[0] += 18 + 10 * (1 - fast) + flap(beat - 2.2) * 6 * power;
                            }
                        }
                    }
                    if (in.swimming() && !crabSwim && b.chain() == 0) {
                        // A stroke: both arms sweep round together, wrongly slow.
                        double st = Math.sin(age * 0.3);
                        o[0] += 60 + st * 50;
                        o[2] += s * (25 + st * 20);
                    }
                }
                case TORSO -> {
                    if (!in.holding() && !servo) o[0] += Math.sin(age * 0.08 + (in.seed() & 7)) * 1.2;   // breathing
                    if (family.equals("many")) o[1] += Math.sin(phase * 0.5 + b.segment()) * 7 * Math.min(1, in.amount() * 2);
                    if (gait.equals("limp") && b.parent() < 0) o[2] += Math.sin(phase) * 7 * Math.min(1, in.amount() * 2);
                    // A shamble rolls side to side over each foot; a sprint pitches forward into the run.
                    if (gait.equals("shamble") && b.parent() < 0) o[2] += Math.sin(phase) * 5 * Math.min(1, in.amount() * 2);
                    if (sprint && b.parent() < 0) {
                        // Leaning into the run, its own hunch and all, never past SPRINT_LEAN (Jams 2026-12-16: hunched
                        // ones ran near flat): a deeply hunched body straightens up to run.
                        o[0] += sprintTurn;
                    }
                    if (goreCrawl && b.parent() < 0) o[1] += Math.sin(phase * 0.8) * 8 * Math.min(1, in.amount() * 2);   // writhing on
                    if (gait.equals("drag") && b.parent() < 0) o[0] += Math.sin(phase * 2) * 4 * Math.min(1, in.amount() * 2);
                    // Swimming, an upright body lies down along its way, and undulates.
                    if (in.swimming() && b.parent() < 0 && family.equals("biped")) o[0] -= 65 * Math.min(1, in.amount() * 3);
                    if (in.swimming()) o[1] += Math.sin(age * 0.4 + b.segment()) * 6;
                    if (flying) {
                        // Each stroke rocks the body: nose up as the wings come down, a ripple running back
                        // down a long one.
                        o[0] += flap(beat - 0.6 - b.segment() * 0.5) * (b.parent() < 0 ? 3 : 2.2) * power;
                        if (fl != null && b.parent() >= 0) o[1] -= Math.max(-6, Math.min(6, fl.turn() * 0.8));   // a long body curves into its turn
                    }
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
                        if (goreCrawl) o[0] += 55;   // down on its front, it cranes up to see you
                        // A slow tilt, as if puzzling over you.
                        double tilt = Math.sin(age * 0.013 + (in.seed() & 63));
                        o[2] += tilt * tilt * tilt * 16;
                        if (fl != null) {
                            // Held level in flight (as a bird's is): back against the body's tip as far as a neck
                            // lets it, against its roll, and steady against each stroke's rock.
                            double hold = necks > 0 ? 0.8 : 0.55;
                            o[0] += Math.min(60, Math.max(-30, fl.lean())) * hold * (1 - neckShare) - flap(beat - 0.6) * 3 * power;
                            o[2] += Math.max(-40, Math.min(40, fl.bank())) * hold;
                        }
                    } else if (isNeck(b)) {
                        o[1] -= yawLook * neckShare / necks;
                        o[0] -= in.headPitch() * 0.15 / necks;
                        if (fl != null) o[0] += Math.min(60, Math.max(-30, fl.lean())) * 0.8 * neckShare / necks;
                    } else if (b.role().equals("jaw")) {
                        o[0] += jaw(age, in);
                    } else if (b.role().equals("split_l") || b.role().equals("split_r")) {
                        // A head split down the middle: its halves part sideways, like jaws.
                        o[2] += (b.role().equals("split_l") ? 1 : -1) * jaw(age, in) * 0.6;
                    } else if (b.role().equals("mandible_l") || b.role().equals("mandible_r")) {
                        // Mandibles: two jaws either side of the mouth that scissor apart to bite.
                        o[1] += (b.role().equals("mandible_l") ? 1 : -1) * jaw(age, in) * 0.6;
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
                        // Grown into the body (the Bloom's growths, worn things): held still, since a growth turning
                        // on a pivot off its middle swung in and out of the skin (Jams 2026-12-16).
                        case "rooted" -> { }
                        case "twitch", "cord_end" -> twitch(o, age, in.seed(), i);
                        case "sway" -> {
                            o[0] += Math.sin(age * 0.12 + i) * 12;
                            o[2] += Math.cos(age * 0.09 + i) * 10;
                            if (flying) {
                                // Streaming in the wind: a quick flutter, jolted by each stroke.
                                o[0] += Math.sin(age * 0.9 + i * 1.3) * 7 * fast + flap(beat - 1.0 - i * 0.2) * 6 * power;
                                o[2] += Math.sin(age * 0.7 + i) * 5 * fast;
                            }
                        }
                        case "cord" -> {
                            // Hangs and swings, a little behind the link before it.
                            o[0] += Math.sin(age * 0.1 - b.chain() * 0.7 + i) * 9;
                            o[2] += Math.cos(age * 0.08 - b.chain() * 0.6 + i) * 7;
                            if (flying) {
                                // A wave down it as it whips along behind.
                                o[0] += Math.sin(age * 0.6 - b.chain() * 0.9 + i) * 8 * fast + flap(beat - 1.2 - b.chain() * 0.6) * 5 * power;
                            }
                        }
                        case "wing_l", "wing_r", "wingf_l", "wingf_r" -> wing(o, b.role(), age, in);
                        case "fin" -> o[2] += Math.sin(age * 0.3 + i) * (in.swimming() ? 14 : 3);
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
            if (crabSwim) crabSwim(o, b, i, age, in);
            if ((b.kind() == BodyAssembly.Kind.ARM || b.kind() == BodyAssembly.Kind.LEG) && b.role().equals("twitch") && !crabSwim) {
                twitch(o, age, in.seed(), i);
            }
            // rf122: a whipfist's links sway behind one another, wider towards the tip.
            if (b.kind() == BodyAssembly.Kind.ARM && (b.role().equals("link") || b.role().equals("link_end"))) {
                double reach = 6 + Math.max(0, b.chain() - 2) * 2.5;
                o[0] += Math.sin(age * 0.17 - b.chain() * 0.8 + i) * reach;
                o[2] += Math.cos(age * 0.12 - b.chain() * 0.7 + i) * reach * 0.5;
            }
        }
        return out;
    }

    /**
     * A limb in flight: tucked up and trailing behind as it picks up speed, the knee folded, hanging down
     * and kicking loosely when it hovers, each stroke jolting it a moment after the wings (it's carried, not
     * walked). Winding up a swoop it draws them in tight; at the bottom of the dive it throws them out
     * forward, talons first, at what it's diving on.
     */
    private static void flyLeg(double[] o, BodyAssembly.Placed b, int s, double beat, double fast, double power, double lies,
                               double talons, FacsimileKit.Phase swoop) {
        double tuck = swoop == FacsimileKit.Phase.WINDUP ? 1 : fast;
        double lag = flap(beat - 1.3 + (s < 0 ? 0 : 0.35));
        if (b.chain() == 0) {
            o[0] -= (12 + 48 * lies) * tuck;                     // swept back
            o[0] += (1 - fast) * 14 + lag * 9 * power;           // dangling forward when it hangs in the air, jolted by each stroke
            o[2] -= s * 5 * (1 - tuck);                          // a loose splay, hovering
            o[0] += talons * (75 + 48 * lies * tuck);            // thrown forward at its prey
        } else if (b.chain() == 1) {
            o[0] -= (25 + 30 * lies) * tuck + lag * 7 * power;   // knee folded up
            o[0] += talons * (25 + 30 * lies) * tuck;            // straightened to strike
        } else {
            o[0] += 20 * tuck * (1 - talons) - talons * 25;      // toes curled in; spread to grab
        }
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
        // Besides the beat (about the socket's Y: tips up and down) a real wing also sweeps forward and
        // back (about its Z) and twists along its length (about its X), so the tip draws a loop.
        double open, beat, sweep = 0, twist = 0;
        if (in.in(FacsimileKit.Move.SWOOP)) {
            double p = in.progress();
            open = switch (in.phase()) {
                case WINDUP -> Math.min(1, p * 3);
                case ACTIVE -> 0.85;
                default -> 1 - p;
            };
            beat = in.phase() == FacsimileKit.Phase.WINDUP ? Math.sin(age * 0.7) * 40 * Math.min(1, p * 2) : 0;
            if (in.phase() == FacsimileKit.Phase.ACTIVE) {
                beat = 25;      // swept down and back to dive, like a stooping hawk
                sweep = -38;
                twist = 12;
            }
        } else if (in.airborne()) {
            // Flying: full, heavy wingbeats, a hard downstroke and a slower recovery, the wings half
            // folding in on the upstroke and the fingers trailing the arm. Every so often it stops
            // beating and soars a while on its wings held out.
            Flight fl = in.flight();
            double ph, soar, arc = FLAP_ARC, dive = 0, bank = 0;
            if (fl == null) {
                ph = age * FLAP_RATE + (in.seed() & 15) * 0.4;
                double g = Math.sin(age * 0.018 + (in.seed() & 63));
                soar = Math.max(0, Math.min(1, (g - 0.35) / 0.3));
            } else {
                // Its own clock and effort: beating hard and wide to hover or climb, easy to cruise, held out
                // to glide; swept half back as it drops into a dive.
                ph = fl.phase();
                soar = 1 - fl.power();
                arc = FLAP_ARC * (0.75 + 0.4 * fl.power());
                dive = clamp01((-fl.climb() - 0.12) / 0.3) * (1 - fl.power());
                bank = Math.max(-1, Math.min(1, fl.bank() / 50));
            }
            // In a turn the outside wing works harder and the inside one draws in a little.
            double outside = bank * side;   // (+ for the outside wing: the left in a right-wing-down turn)
            arc *= 1 + 0.3 * outside;
            double flapping = -flap(ph) * arc - 18;   // (beat turns the tips down; centred a little above level)
            // Held out to soar, the tips flex up a little and give to the air.
            double held = -6 + Math.sin(age * 0.09) * 4 - 6 * outside + Math.sin(age * 0.37 + side) * 1.5;
            beat = flapping * (1 - soar) + held * soar;
            open = (0.82 + 0.18 * Math.max(soar, Math.max(0, -flap(ph - 0.6)))) * (1 - 0.1 * Math.max(0, -outside)) * (1 - 0.35 * dive);
            sweep = (-flap(ph - 1.4) * 16 + 4) * (1 - soar) - 28 * dive;    // forward through the downstroke, back on the way up
            twist = flap(ph - 0.4) * 14 * (1 - soar) + Math.sin(age * 0.05) * 4 * soar + 6 * dive;
            if (finger) beat = -flap(ph - 0.9) * arc * 0.55 * (1 - soar) + 8 * dive;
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
            o[2] += side * sweep * 0.4 * open;
        } else {
            o[1] -= side * (WING_FOLD * open + 12 * open);   // and a little above level when open
            o[1] += side * beat * open;
            o[2] += side * sweep * open;
            o[0] += twist * open;
        }
    }

    /** A flying wingbeat: radians per tick, and the swing either side of level, degrees. */
    public static final double FLAP_RATE = 0.36, FLAP_ARC = 46;

    /** How much of a swim beat each block swum adds, radians. */
    public static final double SWIM_STRIDE = 0.3;

    /**
     * How fast a body this size moves through its animations: 1 at a person's size and below, slower
     * the bigger it is (a whale's tail doesn't beat like a minnow's), never under 0.4.
     */
    public static double tempo(double scale) {
        return Math.max(0.4, Math.min(1, 1 / Math.sqrt(Math.max(0.1, scale))));
    }

    /**
     * One wingbeat, -1 (tips down) to 1 (tips up), by phase: the downstroke takes a third of the beat,
     * the upstroke the rest.
     */
    static double flap(double phase) {
        double t = phase / (2 * Math.PI);
        t -= Math.floor(t);
        return t < 1 / 3.0 ? Math.cos(t * 3 * Math.PI) : -Math.cos((t - 1 / 3.0) * 1.5 * Math.PI);
    }

    /**
     * A fish (or eel) swims with its whole body: a wave runs from the head down to the tail, small at
     * the front and widest at the tail, quicker and bigger the faster it goes; its fins scull and its
     * gills work, and its body tilts with the way it's heading, nose up to rise. Out of the water it
     * lies on its side and flops, curling and slapping its tail, its jaw gasping. A ram winds up with
     * the body bent like a spring and drives with the tail beating hard; clamped on, it thrashes.
     *
     * Turning a bone side to side: the root (pitched over to lie along the ground) turns about the
     * world's up through its Y; every bone below it about its own Z (the body's up).
     */
    private static void fish(BodyAssembly.Assembled body, Input in, double[][] out) {
        List<BodyAssembly.Placed> bones = body.bones();
        double tempo = tempo(body.scale());
        double age = in.age() * tempo;
        double pace = Math.min(1, in.amount() * 2);
        boolean water = in.swimming();
        boolean ramming = in.in(FacsimileKit.Move.RAM), thrashing = in.in(FacsimileKit.Move.THRASH);
        boolean coiled = ramming && in.phase() == FacsimileKit.Phase.WINDUP;
        boolean driving = ramming && in.phase() == FacsimileKit.Phase.ACTIVE;
        double amp = water ? 6 + 12 * pace : 16;
        if (driving) amp = 20;
        if (in.holding()) amp = 2.5;
        // The wave's clock: a slow idle beat plus however far it has swum (vanilla's walk position, which
        // only ever adds up), so going faster beats it faster without the phase ever jumping, and a
        // bigger body beats slower. (Multiplying the age by a rate that changed with its pace sent the
        // whole wave spinning whenever it sped up or slowed down.)
        double w = age * 0.16 + in.limbSwing() * tempo * SWIM_STRIDE + (in.seed() & 31) * 0.7;
        // On land: on its side, curling one way and the other as it flops.
        double flop = water ? 0 : 1;
        double curl = flop * (Math.sin(age * 0.4 + (in.seed() & 7)) * 0.6 + Math.sin(age * 0.9) * 0.4);
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed b = bones.get(i);
            double[] o = out[i];
            int seg = b.segment();
            switch (b.kind()) {
                case TORSO -> {
                    boolean root = b.parent() < 0;
                    // How far down the body: a fish's own bones (fore, mid, aft, aft2) or an eel's links.
                    double along = switch (b.role()) {
                        case "flex1" -> 1;
                        case "flex2" -> 2;
                        default -> b.role().equals("torso") && !root ? (seg > 0 ? seg * 0.7 : -0.6) : 0;
                    };
                    if (root && seg == 0 && b.parent() < 0) along = 0;
                    double gain = along <= 0 ? 0.25 : 0.55 + along * 0.4;
                    double turn = Math.sin(w - along * 1.0) * amp * gain;
                    if (coiled) turn = Math.sin(age * 1.3) * 2 + (along > 0 ? 28 : -10) * Math.min(1, in.progress() * 2);
                    if (thrashing) turn += Math.sin(age * 1.2) * 22 * (along <= 0 ? 1.2 : 0.6);
                    turn += curl * 24 * gain;
                    if (root) {
                        o[1] += turn;
                        // Nose up to climb, down to dive (Minecraft pitch is down-positive); on land, on its side.
                        o[0] += water ? Math.max(-55, Math.min(55, -in.headPitch() * 0.85)) : 0;
                        o[2] += flop * 78;
                        o[0] += Math.sin(age * 0.07) * (water ? 1.5 : 0.5);   // breathing
                    } else {
                        o[2] += turn;
                    }
                }
                case HEAD -> {
                    if (i == body.head()) {
                        // The body steers; the head only glances.
                        o[1] -= Math.max(-25, Math.min(25, in.headYaw() * 0.2));
                        o[2] += Math.sin(w + 0.8) * amp * 0.12;
                    } else if (b.role().equals("jaw")) {
                        o[0] -= fishJaw(age, in, water);   // (a turn down opens it)
                    } else if (b.role().equals("sway")) {
                        o[0] += Math.sin(age * 0.11 + i) * 9 + (water ? Math.sin(w - 1.5) * 6 : -10);
                        o[2] += Math.cos(age * 0.09 + i) * 7;
                    } else if (b.role().equals("teeth") || b.role().equals("twitch")) {
                        twitch(o, age, in.seed(), i);
                    }
                }
                case GROWTH -> {
                    switch (b.role()) {
                        case "tail" -> {
                            double t = Math.sin(w - 3.0) * amp * 1.5 + curl * 34;
                            if (coiled) t = 30 * Math.min(1, in.progress() * 2) + Math.sin(age * 1.4) * 6;
                            if (thrashing) t += Math.sin(age * 1.2 + 1) * 25;
                            o[2] += t;
                        }
                        case "pec" -> {
                            // Sculling, a little out of step with each other; tucked back when it drives; flapping on land.
                            double scull = water ? Math.sin(w * 0.6 + (b.side() < 0 ? 0 : 1.1)) * (10 + 8 * pace)
                                    : Math.sin(age * 0.8 + b.side()) * 22;
                            if (driving) scull = -25;
                            o[2] += -b.side() * scull;
                            o[0] += water ? Math.sin(age * 0.13 + b.side()) * 6 : 0;
                        }
                        case "dorsal" -> o[2] += Math.sin(w - 1.2) * amp * 0.25;
                        case "gill" -> {
                            double breath = water ? 0.5 + 0.5 * Math.sin(age * 0.3 + i) : Math.max(0, Math.sin(age * 0.5 + i));
                            o[0] -= breath * (water ? 28 : 40);   // gasping, out of the water
                        }
                        case "sway" -> {
                            o[0] += Math.sin(age * 0.11 + i) * 10 + (water ? Math.sin(w - 1.5) * 8 : 0);
                            o[2] += Math.cos(age * 0.09 + i) * 8;
                        }
                        case "lure" -> {
                            o[0] += Math.sin(age * 0.17 + i) * 12;
                            o[2] += Math.sin(age * 0.23 + i * 2) * 10;
                        }
                        // What's left of the people in it: fingers that clench and open, limbs that
                        // trail and now and then jerk.
                        case "grasp" -> o[0] += (Math.sin(age * 0.09 + i * 1.7) * 0.5 + 0.5) * 55;
                        case "limp" -> {
                            o[0] += Math.sin(w - 2.0 - i * 0.3) * (water ? 14 : 4) + (water ? 0 : 20);
                            o[2] += Math.cos(age * 0.07 + i) * 6;
                            twitch(o, age, in.seed(), i);
                        }
                        case "twitch" -> twitch(o, age, in.seed(), i);
                        default -> {}
                    }
                }
                default -> {}
            }
        }
    }

    /** A bell's beat, 0 (open) to 1 (drawn in tight): a quick squeeze, then a slow opening (Abyss step 3). */
    public static double bellBeat(double age, long seed) {
        double phase = (age * BELL_RATE + (seed & 15) * 0.4) % (Math.PI * 2);
        // (The first third of each beat it pulls in; the rest it opens out again, slowly.)
        double t = phase / (Math.PI * 2);
        return t < 0.3 ? Math.sin(t / 0.3 * Math.PI / 2) : Math.cos((t - 0.3) / 0.7 * Math.PI / 2);
    }

    /** How fast a bell beats, radians a tick (a big one slower, by its tempo). */
    public static final double BELL_RATE = 0.11;

    /**
     * A bell (a jellyfish): its rim drawn in and opened out again with each beat, the beat rippling down what hangs from
     * it, tendrils and what's left of the people it took trailing and drifting; the face under it turning slowly.
     */
    private static void bell(BodyAssembly.Assembled body, Input in, double[][] out) {
        List<BodyAssembly.Placed> bones = body.bones();
        double age = in.age() * tempo(body.scale());
        double beat = bellBeat(age, in.seed());
        boolean water = in.swimming();
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed b = bones.get(i);
            double[] o = out[i];
            switch (b.kind()) {
                case TORSO -> {
                    if (b.role().equals("rim")) {
                        o[0] += water ? 16 - 34 * beat : -20;   // (out of the water it slumps)
                    } else if (b.parent() < 0) {
                        o[0] += Math.sin(age * 0.05 + (in.seed() & 7)) * 4;
                        o[2] += Math.cos(age * 0.04) * 4;
                        if (!water) o[2] += 70;   // beached, on its side
                    }
                }
                case HEAD, NECK -> {
                    if (i == body.head()) o[1] += Math.sin(age * 0.03) * 25 - in.headYaw() * 0.3;
                    else if (b.role().equals("sway")) o[0] += Math.sin(age * 0.09 + i) * 10;
                    o[0] += Math.sin(age * 0.05 + i * 0.3) * 5 + beat * 6;
                }
                case GROWTH -> {
                    // Everything hanging from it trails: the beat's pull reaches further down the further down it is.
                    double lag = beat * 14 * (water ? 1 : 0.2);
                    switch (b.role()) {
                        case "sway" -> {
                            o[0] += Math.sin(age * 0.08 + i * 0.6) * 9 + lag;
                            o[2] += Math.cos(age * 0.06 + i * 0.9) * 8;
                        }
                        case "grasp" -> o[0] += (Math.sin(age * 0.07 + i * 1.7) * 0.5 + 0.5) * 50;
                        case "limp", "dorsal" -> {
                            o[0] += Math.sin(age * 0.06 + i) * 10 + lag;
                            o[2] += Math.cos(age * 0.05 + i) * 6;
                            twitch(o, age, in.seed(), i);
                        }
                        case "twitch" -> twitch(o, age, in.seed(), i);
                        default -> {}
                    }
                }
                default -> {}
            }
        }
    }

    /** A swing as a servo drives it: clipped flat at both ends (a hold), evenly across the middle. */
    static double wave(boolean servo, double v) {
        return servo ? Math.max(-1, Math.min(1, v * 1.8)) : v;
    }

    /** A fish's jaw: working slowly as it breathes, wide for the bite it winds up to, snapping on it; gaping on land. */
    private static double fishJaw(double age, Input in, boolean water) {
        double j = water ? (Math.sin(age * 0.12) + 1) * 4 : Math.max(0, Math.sin(age * 0.25)) * 26;
        if (in.move() != null && in.phase() == FacsimileKit.Phase.WINDUP) j = Math.max(j, 40 * Math.min(1, in.progress() * 1.6));
        if (in.move() != null && in.phase() == FacsimileKit.Phase.ACTIVE) j = in.in(FacsimileKit.Move.RAM) ? 18 : Math.max(0, 40 - in.progress() * 400);
        if (in.in(FacsimileKit.Move.THRASH) && in.phase() == FacsimileKit.Phase.ACTIVE) j = 4 + Math.abs(Math.sin(age * 0.6)) * 4;
        return j + Math.sin(in.attack() * Math.PI) * 40;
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
    /** Whether a body is a crab (Abyss step 3's Crawlers): a crawler with claws for hands. */
    static boolean crab(BodyAssembly.Assembled body) {
        if (!body.family().equals("crawler")) return false;
        for (BodyAssembly.Placed b : body.bones()) if (b.kind() == BodyAssembly.Kind.ARM && b.role().equals("claw")) return true;
        return false;
    }

    /** How fast a swimming crab's legs paddle, radians a tick, and how far round each pair lags the one before. */
    public static final double CRAB_PADDLE = 0.32, CRAB_LAG = 0.9;

    /**
     * A crab swimming: its claws folded in close before its face, rising and falling a little with the stroke and pinching
     * now and then; its legs paddling in a wave from the front pair to the back (each a beat behind the one before), a
     * short sweep and a fold, the way a swimming crab rows. Replaces the walking and the stroke the other limbs take.
     */
    private static void crabSwim(double[] o, BodyAssembly.Placed b, int i, double age, Input in) {
        double t = age * CRAB_PADDLE + (in.seed() & 7) * 0.3;
        int s = b.side();
        switch (b.kind()) {
            case ARM -> {
                double bob = Math.sin(t * 0.5) * 5;
                switch (b.role()) {
                    case "upper" -> {
                        o[0] = 0;
                        o[1] = 0;
                        o[2] = s * 22 + bob * s;   // drawn in before its face
                    }
                    case "lower" -> o[0] = 70 + bob;   // folded back up at the elbow
                    case "claw" -> {
                        // A slow working pinch, now and then a snap.
                        double pinch = Math.max(0, Math.sin(age * 0.07 + i)) * 10 + Math.max(0, Math.sin(age * 0.5 + i * 3)) * 8;
                        o[2] = 0;
                        o[2] += (b.pivot()[0] < 0 ? 1 : -1) * pinch;
                    }
                    default -> { }
                }
            }
            case LEG -> {
                double ph = t - b.segment() * CRAB_LAG;
                if (b.chain() == 0) {
                    o[0] = Math.sin(ph) * 22;
                    o[2] = s * (Math.cos(ph) * 10 - 6);
                } else if (b.chain() == 1) o[0] = Math.max(0, Math.cos(ph)) * 24;
            }
            case GROWTH -> {
                if (!b.role().equals("twitch")) return;
                // A crab's flank legs (leg0, shin0, leg1...): pairs down its side, each a beat behind the last.
                // (A flank leg's bones come in pairs down its chain: the leg, then its shin.)
                boolean shin = (b.chain() & 1) == 1;
                double ph = t - (b.chain() / 2 + 1) * CRAB_LAG;
                if (!shin) {
                    o[0] = Math.sin(ph) * 20;
                    o[2] = (Math.cos(ph) * 9 - 4) * (s == 0 ? 1 : s);
                } else o[0] = Math.max(0, Math.cos(ph)) * 22;
            }
            default -> { }
        }
    }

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
