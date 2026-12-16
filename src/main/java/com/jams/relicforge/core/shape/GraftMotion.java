package com.jams.relicforge.core.shape;

/**
 * How grafted limbs move (rf147, Jams: "more fluid and less floaty, not models pasted onto the player"). Grafts no longer
 * copy the vanilla arm's pose: each limb has its own target pose, worked out here from how the player is moving, and
 * a damped spring per angle ({@link Spring}) chases it, so a heavy hammerfist swings late and overshoots while claws
 * snap; arms lag a turn, fling down on a landing and trail behind a sprint.
 *
 * <ul>
 *   <li><b>Strikes:</b> each arms shape has its own blow, timed by itself rather than the vanilla swing: claws rake
 *   down across, a blade sweeps flat, a hammerfist comes down overhead, a whip cracks overhand, tendrils draw back and
 *   lunge, swollen arms chamber and jab ({@link #strike}).</li>
 *   <li><b>Locomotion:</b> arms hang out by their weight and swing against the stride (less the heavier they are);
 *   sprinting sweeps them back, Prototype-style; in the air they lift and brace, more as you fall; sneaking raises a
 *   guard (the bone shield's arm across the front).</li>
 *   <li><b>Legs:</b> stride from the hip with the knee lifting the foot through the swing; tuck rising, reach for the
 *   ground falling; squat on landing.</li>
 * </ul>
 *
 * All angles are degrees. {@code pitch} turns a limb about the shoulder or hip as the vanilla model's xRot does
 * (negative is forward and up); {@code abd} takes it out from the body; {@code twist} turns it about its own length
 * (positive brings an arm across the chest); {@code bend} folds the elbow or knee (positive folds the forearm forward,
 * the shin back). Pure, so the screen, tests and offline previews move the same way.
 */
public final class GraftMotion {
    private GraftMotion() {}

    public record Limb(double pitch, double abd, double twist, double bend) {
        public static final Limb ZERO = new Limb(0, 0, 0, 0);

        Limb plus(Limb o) {
            return new Limb(pitch + o.pitch, abd + o.abd, twist + o.twist, bend + o.bend);
        }

        static Limb lerp(Limb a, Limb b, double t) {
            return new Limb(a.pitch + (b.pitch - a.pitch) * t, a.abd + (b.abd - a.abd) * t, a.twist + (b.twist - a.twist) * t,
                    a.bend + (b.bend - a.bend) * t);
        }

        double get(int i) {
            return switch (i) {
                case 0 -> pitch;
                case 1 -> abd;
                case 2 -> twist;
                default -> bend;
            };
        }
    }

    /**
     * How the player is moving this tick.
     *
     * @param swing    the walk cycle's position (vanilla limbSwing)
     * @param amount   how hard they're walking, 0..1 (vanilla limbSwingAmount)
     * @param vy       vertical speed, blocks a tick (up is +)
     * @param yawRate  how fast the body is turning, degrees a tick (right is +)
     * @param age      ticks, for breathing
     */
    public record Input(double swing, double amount, boolean sprinting, boolean airborne, double vy, boolean crouching,
                        boolean blocking, double yawRate, double age) {
        public static final Input STILL = new Input(0, 0, false, false, 0, false, false, 0, 0);
    }

    // --- weight ------------------------------------------------------------------------------------------

    /** A shape's spring: {omega (radians a tick), zeta (damping ratio)}. Lower omega is heavier; zeta under 1 overshoots. */
    public static double[] spring(Shape s) {
        if (s == null) return new double[]{0.8, 0.7};
        return switch (s) {
            case CLAWS -> new double[]{1.05, 0.62};
            case BLADE -> new double[]{0.75, 0.55};
            case HAMMERFIST, CLUB_FISTS -> new double[]{0.46, 0.42};
            case WHIPFIST -> new double[]{0.85, 0.5};
            case TENDRILS -> new double[]{0.6, 0.5};
            case MUSCLEMASS -> new double[]{0.62, 0.55};
            case HINDLEGS -> new double[]{1.1, 0.72};
            case PILLARS -> new double[]{0.65, 0.6};
            case CLINGERS -> new double[]{0.95, 0.65};
            default -> new double[]{0.8, 0.7};
        };
    }

    /** How much an arm swings with the stride, and how far it hangs out: heavier arms swing less and hang wider. */
    private static double heft(Shape s) {
        if (s == null) return 1;
        return switch (s) {
            case HAMMERFIST, CLUB_FISTS -> 0.55;
            case MUSCLEMASS -> 0.7;
            case BLADE -> 0.8;
            case TENDRILS -> 0.85;
            default -> 1;
        };
    }

    // --- arms ------------------------------------------------------------------------------------------------

    /** How an arms shape hangs when nothing else is asked of it. */
    private static Limb rest(Shape s) {
        if (s == null) return new Limb(0, 6, 0, 8);
        return switch (s) {
            case CLAWS -> new Limb(5, 14, 0, 70);        // (rf339) elbows in, forearms out front, wrists cocked: ready to rake
            case BLADE -> new Limb(-6, 11, -8, 14);      // blades held off the legs, edges out
            case HAMMERFIST, CLUB_FISTS -> new Limb(4, 17, 0, 8);    // hanging heavy, wide of the hips
            case WHIPFIST -> new Limb(-4, 7, 0, 12);
            case TENDRILS -> new Limb(-8, 11, 4, 20);
            case MUSCLEMASS -> new Limb(-4, 15, 0, 16);
            default -> new Limb(0, 6, 0, 8);
        };
    }

    /**
     * How an arms shape holds its hand (rf339): {wrist, talons}, degrees the hand cocks at the wrist and the talons
     * curl. Claws hold theirs hooked forward (left straight, their talons stood up and splayed across the chest).
     */
    public static double[] hand(Shape s) {
        return s == Shape.CLAWS ? new double[]{-25, 30} : new double[]{0, 0};
    }

    // --- first person ---------------------------------------------------------------------------------------------

    /**
     * Your own grafted arm in first person (rf339, Jams: it hid too much of the view, talons straight up): drawn
     * {@link #VIEW_SCALE} of its size, its shoulder {@link #VIEW_DROP} pixels down and back of the vanilla arm's, and
     * held in this pose (the vanilla swing still carries it through a blow) so it comes in low from the corner, clear
     * of the crosshair, ready to strike.
     */
    public static Limb viewPose(Shape s) {
        if (s == null) return new Limb(-15, 0, 0, 30);
        return switch (s) {
            case BLADE -> new Limb(-25, 0, 15, 40);     // held level under the crosshair, edge forward
            case WHIPFIST -> new Limb(-15, 0, 0, 55);   // forearm folded so the links trail off low
            default -> new Limb(-15, 0, 0, 30);
        };
    }

    /** First person {wrist, talons} ({@link #hand}): hands cocked forward, claws hooked; blades and whips straight on. */
    public static double[] viewHand(Shape s) {
        if (s == Shape.BLADE || s == Shape.WHIPFIST) return new double[]{0, 0};
        return new double[]{35, s == Shape.CLAWS ? 38 : 0};
    }

    public static final double VIEW_SCALE = 0.62;
    /** Pixels: down the arm and back, in the arm's own space (as the vanilla first-person arm is placed). */
    public static final double[] VIEW_DROP = {0, 4, 1.5};

    /** Where an arm wants to be: its strike if it's striking ({@code strikeT} 0..1, else negative), else how you move. */
    public static Limb arm(Shape s, boolean left, boolean striker, double strikeT, Input in) {
        Limb loco = armLocomotion(s, left, in);
        if (strikeT < 0 || strikeT > 1) return loco;
        if (!striker) return loco.plus(new Limb(18 * envelope(strikeT), -4 * envelope(strikeT), -14 * envelope(strikeT), 6 * envelope(strikeT)));
        return keyed(strike(s), strikeT, loco);
    }

    private static Limb armLocomotion(Shape s, boolean left, Input in) {
        Limb r = rest(s);
        double heft = heft(s);
        double breathe = Math.sin(in.age * 0.09) * 2.2;
        double phase = in.swing * 0.6662 + (left ? 0 : Math.PI);
        double stride = Math.cos(phase) * in.amount * 52 * heft;
        double pitch = r.pitch + stride, abd = r.abd + breathe + in.amount * 3, twist = r.twist, bend = r.bend + Math.max(0, -Math.cos(phase)) * in.amount * 14;
        if (in.sprinting && !in.airborne) {
            // Arms swept back and out as you lean into a run; the stride shows only a little.
            pitch = r.pitch + 48 + stride * 0.35;
            abd += 14;
            bend += 22;
            twist -= 6;
        }
        if (in.airborne) {
            // Rising: arms lift; falling: they spread and brace for the ground, more the faster you drop.
            double fall = Math.max(0, Math.min(1, -in.vy / 0.9));
            double rise = Math.max(0, Math.min(1, in.vy / 0.4));
            pitch += -22 * rise - 58 * fall;
            abd += 22 * rise + 42 * fall;
            bend += 10 * rise + 28 * fall;
        }
        if (in.crouching) {
            pitch -= 22;
            bend += 26;
        }
        if (in.blocking && left) {
            // The bone shield's arm comes across the front.
            pitch = -78;
            abd = -6;
            twist = 38;
            bend = 64;
        }
        // Turning: arms swing out on the outside of the turn (the springs carry the rest).
        double turn = Math.max(-30, Math.min(30, in.yawRate * 0.8));
        abd += left ? -turn * 0.4 : turn * 0.4;
        return new Limb(pitch, abd, twist, bend);
    }

    /** How long a shape's own strike takes, ticks. */
    public static int strikeTicks(Shape s) {
        if (s == null) return 9;
        return switch (s) {
            case CLAWS -> 8;
            case BLADE -> 11;
            case HAMMERFIST, CLUB_FISTS -> 14;
            case WHIPFIST -> 11;
            case TENDRILS -> 10;
            default -> 9;
        };
    }

    /** A strike's keys: {t, pitch, abd, twist, bend}, between the arm's locomotion before and after. */
    static double[][] strike(Shape s) {
        if (s == null) s = Shape.MUSCLEMASS;
        return switch (s) {
            // A rake: up and out, then down across the body, the talons dragging through.
            case CLAWS -> new double[][]{{0.28, -152, 34, -22, 34}, {0.52, -38, -12, 46, 4}, {0.62, -30, -14, 50, 10}};
            // A flat sweep: the blade out to the side behind, then across at chest height.
            case BLADE -> new double[][]{{0.34, -92, 22, -82, 12}, {0.58, -96, 2, 72, 0}, {0.66, -90, 0, 78, 6}};
            // Overhead and down: a long windup, a fast fall, a moment held where it lands.
            case HAMMERFIST, CLUB_FISTS -> new double[][]{{0.4, -176, 10, 0, 62}, {0.56, -24, 6, 4, -6}, {0.74, -28, 6, 4, 0}};
            // Overhand crack: the arm high and bent, then snapped forward straight (the links lash after it).
            case WHIPFIST -> new double[][]{{0.34, -168, 12, -6, 46}, {0.52, -72, 4, 6, -4}, {0.6, -78, 4, 6, 0}};
            // Draw back, then lunge out to grab.
            case TENDRILS -> new double[][]{{0.3, -48, 18, -10, 52}, {0.54, -104, 0, 10, -8}, {0.66, -100, 0, 10, 4}};
            // Chamber and jab.
            default -> new double[][]{{0.3, -68, 16, -30, 74}, {0.5, -96, 2, 16, -2}, {0.6, -94, 2, 14, 4}};
        };
    }

    /** {@code keys} at {@code t}, eased in from {@code base} before the first key and back to it after the last. */
    static Limb keyed(double[][] keys, double t, Limb base) {
        Limb first = limb(keys[0]);
        if (t <= keys[0][0]) return Limb.lerp(base, first, ease(t / keys[0][0]));
        for (int i = 1; i < keys.length; i++) {
            if (t <= keys[i][0]) return Limb.lerp(limb(keys[i - 1]), limb(keys[i]), ease((t - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0])));
        }
        double[] last = keys[keys.length - 1];
        return Limb.lerp(limb(last), base, ease((t - last[0]) / (1 - last[0])));
    }

    private static Limb limb(double[] k) {
        return new Limb(k[1], k[2], k[3], k[4]);
    }

    /** 0 to 1 and back over a strike: how much of it the other arm and the body feel. */
    static double envelope(double t) {
        return Math.sin(Math.PI * Math.max(0, Math.min(1, t)));
    }

    private static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // --- legs -----------------------------------------------------------------------------------------------

    /** Where a grafted leg wants to be. */
    public static Limb leg(Shape s, boolean left, Input in) {
        double phase = in.swing * 0.6662 + (left ? Math.PI : 0);
        double reach = s == Shape.PILLARS ? 34 : s == Shape.HINDLEGS ? 50 : 44;
        if (in.sprinting) reach *= 1.25;
        double pitch = Math.cos(phase) * in.amount * reach;
        // The knee folds as the leg swings forward (lifting the foot clear), and straightens as it plants.
        // (Hindlegs' knees are bent at rest already: they lift less on top.)
        double lift = Math.max(0, Math.sin(phase)) * in.amount * (in.sprinting ? 66 : 52) * (s == Shape.HINDLEGS ? 0.55 : s == Shape.PILLARS ? 0.8 : 1);
        double bend = 4 + lift;
        if (in.crouching) {
            pitch -= 18;
            bend += 34;
        }
        if (in.airborne) {
            double fall = Math.max(0, Math.min(1, -in.vy / 0.9));
            double rise = Math.max(0, Math.min(1, in.vy / 0.4));
            // Tucked as you rise, reaching down for the ground as you fall; one leg a little ahead.
            pitch = pitch * 0.3 + (left ? -1 : 1) * 8 - 34 * rise - 10 * fall;
            bend = bend * 0.3 + 62 * rise + 14 * fall;
        }
        return new Limb(pitch, 2, 0, bend);
    }

    // --- springs --------------------------------------------------------------------------------------------

    /** Four damped springs (pitch, abd, twist, bend) chasing a target limb, stepped once a tick; read between ticks. */
    public static final class Spring {
        private final double[] x = new double[4], v = new double[4], xo = new double[4];
        private boolean started;

        /** Moves one tick towards {@code target} with this weight ({@link #spring}). */
        public void step(Limb target, double[] weight) {
            if (!started) {
                for (int i = 0; i < 4; i++) x[i] = xo[i] = target.get(i);
                started = true;
                return;
            }
            double w = weight[0], z = weight[1];
            for (int i = 0; i < 4; i++) {
                xo[i] = x[i];
                // A few small steps a tick keep a stiff spring stable.
                for (int k = 0; k < SUBSTEPS; k++) {
                    double dt = 1.0 / SUBSTEPS;
                    double a = w * w * (target.get(i) - x[i]) - 2 * z * w * v[i];
                    v[i] += a * dt;
                    x[i] += v[i] * dt;
                }
            }
        }

        /** A shove (degrees a tick on each angle): a landing flinging the arms down, a blow's recoil. */
        public void kick(Limb by) {
            for (int i = 0; i < 4; i++) v[i] += by.get(i);
        }

        /** Where the limb is drawn at {@code partial} between the last two ticks. */
        public Limb at(float partial) {
            double[] o = new double[4];
            for (int i = 0; i < 4; i++) o[i] = xo[i] + (x[i] - xo[i]) * partial;
            return new Limb(o[0], o[1], o[2], o[3]);
        }

        /** How fast it is moving now, degrees a tick (whips and tendrils trail by it). */
        public double speed(int i) {
            return v[i];
        }

        public boolean started() {
            return started;
        }
    }

    private static final int SUBSTEPS = 6;
}
