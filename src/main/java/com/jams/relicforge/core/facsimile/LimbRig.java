package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.random.Seeds;

import java.util.List;

/**
 * Where a body's feet are, in the world, tick by tick. A planted foot stays exactly where it is
 * while the body moves over it; once the body has carried its home spot far enough away, the foot
 * steps: it lifts, swings to a new foothold a little ahead (dropped onto the real ground), and
 * plants again. Limbs are split into two groups that take turns (left and right for two legs,
 * diagonal pairs for four, alternating pairs down a centipede), so the body is never left with
 * nothing on the ground.
 *
 * The gait shapes the stepping: stutter teleports each foot to its new spot, glide never lifts its
 * feet (they slide far behind, then skate to catch up), scuttle takes many quick low steps, limp
 * scrapes its bad leg along the ground, drag hauls the body along on long reaching arm-pulls, and
 * offbeat steps a little wrong every time (too quick, too slow, too high), and hive (the Blight's) steps only on its
 * Hive's beat, one group on each count, quick and high, then stands still till the next count. Shamble (the Bloom's)
 * scuffs: slow, low steps, and never both feet up at once. A centipede doesn't
 * take turns in two groups: a wave of steps runs up its body from the tail to the head.
 *
 * A foot in the air never passes through the ground: stepping up onto a ledge, it rises over the
 * edge instead of through it.
 *
 * A long body that bends between its segments (a centipede) gets a height for each segment as well
 * as for the whole, so each part of it can follow the ground its own feet are on.
 *
 * The ground needn't be the floor: given a surface's up (a wall's face, a ceiling's underside) the
 * feet plant on that instead, stepping across it the way the body moves over it (see
 * {@link SurfaceFrame}). On the floor, up is straight up and everything is as it always was.
 *
 * Client side only: nothing here is synced or saved.
 */
public final class LimbRig {

    /** The height of the ground under (x, z), searching around {@code nearY}; NaN if there's none in reach. */
    public interface Ground {
        double surface(double x, double z, double nearY);

        /**
         * The first solid face on the way from one point to another: {x, y, z, nx, ny, nz} (where it was
         * hit and the face's outward normal), or null if the way is clear. Hands use it to find walls
         * and ceilings to brace on. Without it they only ever find the ground.
         */
        default double[] cast(double x0, double y0, double z0, double x1, double y1, double z1) {
            return null;
        }

        /** Whether a point is inside something solid (the body keeps its trunk and head out: {@link BodyClearance}). */
        default boolean inside(double x, double y, double z) {
            return false;
        }

        /**
         * The surface under {@code p} looking down {@code up} (from a little above it to three blocks
         * below), or null if there's none in reach. Straight up, that's {@link #surface}; any other way
         * (a foot on a wall or a ceiling), a {@link #cast} along it.
         */
        default double[] onto(double[] p, double[] up) {
            if (up[1] > 0.999) {
                double y = surface(p[0], p[2], p[1]);
                return Double.isNaN(y) ? null : new double[]{p[0], y, p[2]};
            }
            double[] hit = cast(p[0] + up[0] * 1.1, p[1] + up[1] * 1.1, p[2] + up[2] * 1.1,
                    p[0] - up[0] * 3, p[1] - up[1] * 3, p[2] - up[2] * 3);
            return hit == null ? null : new double[]{hit[0], hit[1], hit[2]};
        }
    }

    private final List<BodyLimbs.Limb> limbs;
    private final String family;
    private final int[] group;
    private final double[][] planted, from, to, prev, cur;
    private final double[] t;
    private final boolean[] stepping;
    /** Limbs held up off the ground (rearing to claw at something): they don't step, and nothing stands on them. */
    private final boolean[] held;
    /** Gore: limbs that are gone, and limbs dragged (broken). */
    private final boolean[] lost, dragged;
    private final int[] duration;
    private double weight, prevWeight;
    /** The body's fit to its feet, smoothed: height in world blocks (so a step-up snap of the entity doesn't jolt it), tilt in degrees. */
    private final double[] pivot;
    private double height, prevHeight, pitch, prevPitch, roll, prevRoll;
    private boolean fitted;
    private boolean placed;
    private int stillTicks;
    /** A centipede's steps run in a wave: how far round its cycle it is, and where in it each limb steps. */
    private final boolean wave;
    private double cycle, prevCycle, waveTicks = Double.MAX_VALUE;
    private final double[] waveAt;
    /** Bends between segments: each segment's own height on top of the whole body's, body pixels. */
    private final boolean flex;
    private final int segments;
    private final double[] bend, prevBend;
    private final double[] arcScale;
    private long stepCount;
    /** The way off the surface the feet are on (straight up on the floor), in the world. */
    private double[] up = {0, 1, 0};
    /** How far up the body its feet's home spots are drawn, body pixels (a climber's feet tucked up on a wall). */
    private double raise;
    /** How far it presses itself down to what it's on, past where its legs would hold it, body pixels (hugging a wall). */
    private double hug;

    /** The hive gait's count this tick: which group steps now, or -1 between counts (see {@link #beat}). */
    private int count = -1;

    /**
     * For the hive gait: the Hive's count this tick ({@code group}: the group that steps on it, 0 or 1), or -1 between
     * counts. Set before each {@link #tick}. Everything of one Hive gets the same counts, so a herd steps together.
     */
    public void beat(int group) {
        count = group;
    }

    public LimbRig(List<BodyLimbs.Limb> limbs, String family) {
        this(limbs, family, family.equals("many"));
    }

    /** @param flex the body bends between its segments (see {@link BodyLimbs#flexJoints}) */
    public LimbRig(List<BodyLimbs.Limb> limbs, String family, boolean flex) {
        this.limbs = limbs;
        this.family = family;
        this.wave = family.equals("many");
        int segs = 1;
        for (BodyLimbs.Limb l : limbs) segs = Math.max(segs, l.segment() + 1);
        this.segments = segs;
        this.flex = flex && segs > 1;
        bend = new double[segs];
        prevBend = new double[segs];
        int n = limbs.size();
        group = new int[n];
        planted = new double[n][];
        from = new double[n][];
        to = new double[n][];
        prev = new double[n][];
        cur = new double[n][];
        t = new double[n];
        stepping = new boolean[n];
        held = new boolean[n];
        lost = new boolean[n];
        dragged = new boolean[n];
        duration = new int[n];
        waveAt = new double[n];
        arcScale = new double[n];
        for (int i = 0; i < n; i++) {
            group[i] = groupOf(limbs.get(i), family);
            // Tail first: the back segment's feet step before the ones in front, left and right out of step.
            BodyLimbs.Limb l = limbs.get(i);
            waveAt[i] = frac((l.side() > 0 ? 0.5 : 0) - 0.17 * l.segment());
            arcScale[i] = 1;
        }
        pivot = BodyFit.pivot(limbs);
    }

    public BodyLimbs.Limb limb(int i) {
        return limbs.get(i);
    }

    public int size() {
        return limbs.size();
    }

    /** Whether the body bends between its segments to follow its feet. */
    public boolean flexes() {
        return flex;
    }

    /** Which limbs the whole body's reach check leaves to their own segment's bend. */
    public boolean[] bentAway() {
        boolean[] out = new boolean[limbs.size()];
        if (flex) for (int i = 0; i < out.length; i++) out[i] = limbs.get(i).segment() != 0;
        return out;
    }

    /** How far segment {@code k} sits above (+) or below where the whole body's fit puts it, body pixels. */
    public double bend(int k, float partial) {
        if (!flex || k <= 0 || k >= segments || !fitted) return 0;
        return (prevBend[k] + (bend[k] - prevBend[k]) * partial) * weight(partial);
    }

    /** Holds limb {@code i} up off the ground (or lets it back down, when it steps to where it should be). */
    public void hold(int i, boolean up) {
        held[i] = up;
    }

    /**
     * Gore: limb {@code i} is gone (it never steps and holds nothing up; the body sags toward the gap) or broken
     * ({@code dragged}: it shuffles, its foot barely leaving the ground, and slower).
     */
    public void wound(int i, boolean gone, boolean dragged) {
        lost[i] = gone;
        this.dragged[i] = dragged && !gone;
    }

    /** How far a gone leg's side sinks, as a share of the leg's length. */
    static final double SAG = 0.35;

    public boolean held(int i) {
        return held[i];
    }

    public boolean stepping(int i) {
        return stepping[i];
    }

    public int group(int i) {
        return group[i];
    }

    /** Which of the two turns a limb steps in. */
    static int groupOf(BodyLimbs.Limb l, String family) {
        int side = l.side() < 0 ? 0 : 1;
        return switch (family) {
            case "crawler" -> l.kind() == BodyAssembly.Kind.ARM ? side : 1 - side;   // diagonal pairs
            case "many" -> (l.segment() + side) % 2;                                // alternating down the body
            default -> side;
        };
    }

    /** The limb's home spot on the ground under the body now, in the world. */
    private double[] home(int i, BodyFrame f, Ground g) {
        double[] h = limbs.get(i).home();
        double[] w = f.toWorld(h[0], raise, h[2]);
        double[] on = g.onto(w, up);
        return on == null ? w : on;
    }

    /** How high a point stands off the surface's plane through the world origin, along its up. */
    private double height(double[] p) {
        return p[0] * up[0] + p[1] * up[1] + p[2] * up[2];
    }

    /** {@code p} moved along up to stand at height {@code h}. */
    private double[] atHeight(double[] p, double h) {
        double d = h - height(p);
        return new double[]{p[0] + up[0] * d, p[1] + up[1] * d, p[2] + up[2] * d};
    }

    /**
     * How a climber holds itself on what it's on, body pixels: its feet's home spots drawn up the body by
     * {@code raise} (a standing climber's knees), and the body pressed in to the surface by {@code hug}
     * (a crawler flattening itself to a wall). Both 0 on the floor.
     */
    public void hold(double raise, double hug) {
        this.raise = raise;
        this.hug = hug;
    }

    /** The way off the surface the feet are on, in the world. */
    public double[] up() {
        return up.clone();
    }

    private double stride(int i, BodyFrame f) {
        double reach = limbs.get(i).length() * f.scale() / 16.0;
        return Math.max(0.2, Math.min(1.4, reach * 0.45));
    }

    /**
     * One tick.
     *
     * @param vx, vz    how far the body moved this tick (blocks)
     * @param grounded  standing on something (feet come off the ground in the air, in water, and while dying)
     * @param frozen    a quirk holds it still: no new steps (a step under way still lands)
     */
    public void tick(BodyFrame f, double vx, double vz, boolean grounded, boolean frozen, String gait, Ground g) {
        tick(f, new double[]{vx, 0, vz}, null, grounded, frozen, gait, g);
    }

    /**
     * One tick, on any surface.
     *
     * @param v         how far the body moved this tick (blocks, world): what of it runs along the surface counts
     * @param surfaceUp the way off the surface its feet are on (a wall's face, down from a ceiling), or null
     *                  for the floor. A new surface puts the feet down afresh on it.
     */
    public void tick(BodyFrame f, double[] v, double[] surfaceUp, boolean grounded, boolean frozen, String gait, Ground g) {
        double[] wantUp = surfaceUp == null ? new double[]{0, 1, 0} : LimbIK.norm(surfaceUp);
        if (LimbIK.dot(wantUp, up) < 0.98) {
            up = wantUp;
            placed = false;
            fitted = false;
        }
        double along = LimbIK.dot(v, up);
        double vx = v[0] - up[0] * along, vy = v[1] - up[1] * along, vz = v[2] - up[2] * along;
        double[] origin = f.toWorld(0, 0, 0);
        int n = limbs.size();
        prevWeight = weight;
        prevHeight = height;
        prevPitch = pitch;
        prevRoll = roll;
        System.arraycopy(bend, 0, prevBend, 0, segments);
        prevCycle = cycle;
        weight = Math.max(0, Math.min(1, weight + (grounded ? 0.25 : -0.25)));
        if (!grounded || !placed) {
            if (weight <= 0 || !placed) {
                // Off the ground (or just arrived): the feet come down where they naturally fall.
                for (int i = 0; i < n; i++) {
                    planted[i] = home(i, f, g);
                    stepping[i] = false;
                    cur[i] = planted[i].clone();
                    prev[i] = planted[i].clone();
                }
                placed = true;
            }
            if (!grounded) {
                settle(height(origin), 0, 0, f);
                return;
            }
        }
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        stillTicks = speed < 0.01 ? stillTicks + 1 : 0;

        // First move the steps already under way, and measure how far every planted foot has been left behind.
        double[] strides = new double[n], offs = new double[n];
        double[][] homes = new double[n][];
        for (int i = 0; i < n; i++) {
            prev[i] = cur[i];
            strides[i] = stride(i, f) * switch (gait) {
                case "glide" -> 2.2;
                case "scuttle" -> 0.55;
                case "drag" -> limbs.get(i).kind() == BodyAssembly.Kind.ARM ? 1.4 : 1.0;
                default -> 1.0;
            };
            // However the gait drags its feet, a foot is never left so far behind its hip can't reach it.
            strides[i] = Math.min(strides[i], 0.55 * limbs.get(i).length() * f.scale() / 16.0);
            homes[i] = home(i, f, g);
            if (stepping[i]) {
                // Keep aiming at where the foot should land as the body keeps moving.
                to[i] = lead(homes[i], vx, vy, vz, duration[i], strides[i] * 0.6, g, origin);
                t[i] += 1.0 / duration[i];
                if (t[i] >= 1) {
                    stepping[i] = false;
                    planted[i] = to[i];
                    cur[i] = planted[i].clone();
                } else {
                    double[] p = LimbIK.lerp(from[i], to[i], t[i]);
                    p = LimbIK.add(p, LimbIK.scale(up, arc(gait, strides[i], limbs.get(i)) * arcScale[i] * Math.sin(Math.PI * t[i])));
                    // Never through the ground on the way: over the lip of a step, along it when sliding.
                    double[] under = g.onto(atHeight(p, Math.max(height(from[i]), height(to[i]))), up);
                    if (under != null && height(p) < height(under)) p = atHeight(p, height(under));
                    cur[i] = p;
                }
                continue;
            }
            offs[i] = flat(planted[i], homes[i]);
            if (offs[i] > strides[i] * 3 + 1) {
                // Teleported, knocked flying: no step, just put the foot down.
                planted[i] = homes[i];
                prev[i] = homes[i].clone();
                offs[i] = 0;
            }
            cur[i] = planted[i].clone();
        }

        // Then decide who steps. A group steps together: once one of its feet has been left a full
        // stride behind (and the other group is mostly down), all of its feet that have drifted at
        // all go with it. A foot left far behind steps whatever its turn.
        if (!frozen) {
            boolean[] trigger = new boolean[2];
            boolean[] go = new boolean[n];
            if (wave) {
                // The wave goes round once for every few tenths of a stride the body travels (short, quick
                // steps, so a long body is never left far behind its feet); each foot steps as it passes.
                double mean = 0;
                for (int i = 0; i < n; i++) mean += strides[i] / n;
                double advance = Math.min(0.2, speed / Math.max(0.05, 0.6 * mean));
                waveTicks = advance > 0 ? 1 / advance : Double.MAX_VALUE;
                cycle = frac(cycle + advance);
                boolean anyStepping = false;
                for (int i = 0; i < n; i++) anyStepping |= stepping[i];
                for (int i = 0; i < n; i++) {
                    if (stepping[i]) continue;
                    boolean passes = frac(waveAt[i] - prevCycle) < advance && offs[i] > strides[i] * 0.1;
                    boolean settle = stillTicks > 8 && offs[i] > strides[i] * 0.25 && !anyStepping;
                    go[i] = passes || settle;
                    anyStepping |= settle;
                }
            } else if (gait.equals("hive")) {
                // Only on a count: that count's group, and any foot left a stride behind whatever its group.
                for (int i = 0; i < n; i++) {
                    if (stepping[i] || count < 0) continue;
                    go[i] = (group[i] == count && offs[i] > strides[i] * 0.15) || offs[i] > strides[i];
                }
            } else {
                for (int i = 0; i < n; i++) {
                    if (stepping[i]) continue;
                    boolean settle = stillTicks > 8 && offs[i] > strides[i] * 0.25;
                    if ((offs[i] > strides[i] || settle) && !otherGroupStepping(i)) trigger[group[i]] = true;
                }
                for (int i = 0; i < n; i++) go[i] = trigger[group[i]] && offs[i] > strides[i] * 0.3;
            }
            for (int i = 0; i < n; i++) {
                if (lost[i]) {
                    // Nothing there to step: the stump goes along with the body.
                    planted[i] = homes[i];
                    cur[i] = planted[i].clone();
                    stepping[i] = false;
                    continue;
                }
                if (stepping[i] || held[i]) continue;
                boolean urgent = offs[i] > strides[i] * 1.5 && (!gait.equals("hive") || count >= 0)
                        // A shamble never has both feet off the ground at once (that read as hopping, Jams 2026-12-16).
                        && !(gait.equals("shamble") && otherGroupStepping(i));
                if (!urgent && !go[i]) continue;
                stepping[i] = true;
                t[i] = 0;
                long roll = Seeds.mix(++stepCount * 0x9E3779B97F4A7C15L + i);
                duration[i] = duration(gait, strides[i], speed, limbs.get(i), roll);
                // In a wave, a foot is down again well before the wave comes round: most feet stay down.
                if (wave && speed > 0.01 && duration[i] > 2) duration[i] = Math.max(2, Math.min(duration[i], (int) (0.4 * waveTicks)));
                arcScale[i] = gait.equals("offbeat") ? 0.5 + 1.1 * unit(Seeds.mix(roll)) : 1;
                if (dragged[i]) {
                    // Broken: shuffled along, the foot scraping, taking longer over it.
                    arcScale[i] = 0.12;
                    duration[i] = Math.max(duration[i], (int) Math.ceil(duration[i] * 1.6));
                }
                from[i] = planted[i];
                to[i] = lead(homes[i], vx, vy, vz, duration[i], strides[i] * 0.6, g, origin);
                if (duration[i] <= 1) {
                    // Stutter: the foot is simply somewhere else now.
                    stepping[i] = false;
                    planted[i] = to[i];
                    cur[i] = planted[i].clone();
                }
            }
        }

        // Sit the body on its footholds (where each foot is, or is about to land).
        double[][] ankles = new double[n][];
        for (int i = 0; i < n; i++) {
            double[] hold = stepping[i] ? to[i] : planted[i];
            ankles[i] = f.toBody(hold[0], hold[1], hold[2]);
            ankles[i][1] += limbs.get(i).drop();
            if (lost[i]) ankles[i][1] -= limbs.get(i).length() * SAG;
        }
        BodyFit.Fit fit = BodyFit.fit(limbs, ankles, pivot, flex ? bentAway() : null);
        settle(height(origin) + (fit.dy() - hug) * f.scale() / 16.0, fit.pitch(), fit.roll(), f);
        if (flex) bendSegments(fit, ankles);
    }

    /**
     * What each segment's own feet ask of it beyond what the whole body's fit gives: the mean of
     * their height votes against that fit, eased like the fit itself. The front segment carries the
     * body, so it never bends.
     */
    private void bendSegments(BodyFit.Fit fit, double[][] ankles) {
        Mat4 adjust = BodyFit.frame(fit, pivot);
        double[] sum = new double[segments];
        int[] count = new int[segments];
        for (int i = 0; i < limbs.size(); i++) {
            BodyLimbs.Limb l = limbs.get(i);
            double[] hip = adjust.apply(l.hip()[0], l.hip()[1], l.hip()[2]);
            double rest = hip[1] - (l.hip()[1] - l.ankleY());
            sum[l.segment()] += ankles[i][1] - rest;
            count[l.segment()]++;
        }
        for (int k = 1; k < segments; k++) {
            double want = count[k] == 0 ? 0 : sum[k] / count[k];
            bend[k] += (want - bend[k]) * 0.35;
        }
    }

    /** Eases the body towards a height (world) and tilt; the first time, it simply takes them. */
    private void settle(double toHeight, double toPitch, double toRoll, BodyFrame f) {
        if (!fitted) {
            height = prevHeight = toHeight;
            pitch = prevPitch = toPitch;
            roll = prevRoll = toRoll;
            fitted = true;
            return;
        }
        if (Math.abs(toHeight - height) > 3) height = toHeight; // teleported
        height += (toHeight - height) * 0.4;
        pitch += (toPitch - pitch) * 0.3;
        roll += (toRoll - roll) * 0.3;
    }

    /**
     * The body's fit this frame, in body pixels and degrees, scaled by how much say the feet have.
     *
     * @param f where the renderer has the entity this frame
     */
    public BodyFit.Fit fit(float partial, BodyFrame f) {
        if (!fitted) return BodyFit.Fit.NONE;
        double w = weight(partial);
        double h = prevHeight + (height - prevHeight) * partial;
        double dy = (h - height(f.toWorld(0, 0, 0))) / (f.scale() / 16.0);
        return new BodyFit.Fit(dy * w, (prevPitch + (pitch - prevPitch) * partial) * w, (prevRoll + (roll - prevRoll) * partial) * w);
    }

    public double[] pivot() {
        return pivot;
    }

    private boolean otherGroupStepping(int i) {
        for (int j = 0; j < limbs.size(); j++) {
            if (j != i && stepping[j] && group[j] != group[i] && t[j] < 0.7) return true;
        }
        return false;
    }

    /** How many ticks a step takes. {@code roll} is a fresh random number for this step. */
    private int duration(String gait, double stride, double speed, BodyLimbs.Limb limb, long roll) {
        if (gait.equals("stutter")) return 1;
        int d = (int) Math.round(Math.max(2, Math.min(7, stride / Math.max(speed, 0.03) * 0.4)));
        switch (gait) {
            case "scuttle" -> d = Math.min(d, 2);                                   // quick and twitchy
            case "glide" -> d = Math.min(9, d + 2);                                 // a long skate
            case "drag" -> d += limb.kind() == BodyAssembly.Kind.ARM ? 2 : 0;
            case "limp" -> d = limb.kind() == BodyAssembly.Kind.LEG && limb.side() < 0 ? d * 2 + 1 : d;
            case "offbeat" -> d = Math.max(2, d - 1 + (int) (unit(roll) * 4));     // never quite the same twice
            case "hive" -> d = 2;                                                   // snapped, never strolled
            case "servo" -> d = 4;                                                  // every step the same, to the tick
            case "shamble" -> d = Math.min(8, d + 2);                              // heavy, dragged steps
            default -> {}
        }
        return d;
    }

    private static double arc(String gait, double stride, BodyLimbs.Limb limb) {
        double a = stride * 0.35;
        return switch (gait) {
            case "glide" -> 0;                                                       // the feet never leave the ground
            case "servo" -> a * 0.5;                                                 // lifted just clear, set down square
            case "scuttle" -> a * 0.6;
            case "limp" -> limb.kind() == BodyAssembly.Kind.LEG && limb.side() < 0 ? 0 : a;   // scraped along
            case "drag" -> limb.kind() == BodyAssembly.Kind.ARM ? a * 1.4 : a;
            case "hive" -> a * 1.5;                                                 // lifted high, like on a string
            case "shamble" -> a * 0.35;                                             // the feet barely clear the ground
            default -> a;
        };
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    /**
     * Where to step to: the home spot carried on by the body's motion for the step's length (but
     * never more than {@code maxLead}, so short legs don't overreach), on the ground.
     */
    private double[] lead(double[] home, double vx, double vy, double vz, int duration, double maxLead, Ground g, double[] origin) {
        double k = duration + 2;
        double lx = vx * k, ly = vy * k, lz = vz * k, l = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (l > maxLead) {
            lx *= maxLead / l;
            ly *= maxLead / l;
            lz *= maxLead / l;
        }
        double[] spot = {home[0] + lx, home[1] + ly, home[2] + lz};
        double[] on = g.onto(atHeight(spot, height(origin)), up);
        return on != null ? on : atHeight(spot, height(home));
    }

    /** How far apart two spots are across the surface, with half of any height between them. */
    private double flat(double[] a, double[] b) {
        double[] d = LimbIK.sub(a, b);
        double h = LimbIK.dot(d, up);
        double[] across = LimbIK.sub(d, LimbIK.scale(up, h));
        return Math.sqrt(LimbIK.dot(across, across) + h * h * 0.25);
    }

    /** The foot's position this frame, between the last tick and this one. */
    public double[] foot(int i, float partial) {
        if (cur[i] == null) return new double[]{0, 0, 0};
        double[] p = prev[i] == null ? cur[i] : prev[i];
        double[] out = LimbIK.lerp(p, cur[i], partial);
        // Between ticks a moving foot keeps to the higher of its two heights (up first, down last), so it
        // can't cut through the lip of a step on the way.
        if (partial > 0 && partial < 1) out = atHeight(out, Math.max(height(p), height(cur[i])));
        return out;
    }

    /** How much say the footholds have over the animation this frame (0 in the air). */
    public double weight(float partial) {
        return placed ? prevWeight + (weight - prevWeight) * partial : 0;
    }

    /** Whether the feet have been put down yet. */
    public boolean placed() {
        return placed;
    }
}
