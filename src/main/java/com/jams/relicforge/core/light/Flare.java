package com.jams.relicforge.core.light;

import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.form.MeshSink;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * A flare (rf100): a burning core that pops up from where the power lands, opens a little canopy and
 * hangs, drifting slowly down and swaying, lighting everything around it for real (the server keeps a
 * light block on it). Pure Java and deterministic from its start and seed, so the server (which only
 * needs where it is) and every client (which also draws it) agree on its path.
 *
 * <p>What makes it physical: a cloth canopy on shroud lines that sways with the drift, a metal casing
 * with the flame burning out of its foot, smoke rolling up off it into the canopy, and sparks that drip
 * from the flame, fall, bounce and die on the ground. When it burns out it drops, a spent casing.
 */
public final class Flare {
    /** Height it pops up to over the first ticks, and how fast it then drifts down (blocks per tick). */
    public static final double RISE = 4.0, FALL = 0.022;
    public static final int RISE_TICKS = 14, OPEN_TICKS = 8;
    /** A spent flare (its burning done) falls and lies this long before it's gone. */
    public static final int SPENT_TICKS = 60;
    private static final int MAX_SPARKS = 40, MAX_SMOKE = 24;

    private final Random random;
    private final double phase;
    private final boolean visual;
    private final int burnTicks;
    private double[] pos, last;
    private double vy;
    private int age;
    private boolean landed;
    private final int canopy, casing, flame;
    private final List<Spark> sparks = new ArrayList<>();
    private final List<Smoke> smoke = new ArrayList<>();

    /**
     * @param visual   false on the server: only the path is followed
     * @param flame    the flame's colour (the relic's highlight); canopy and casing are the relic's main and second
     */
    public Flare(double[] start, long seed, int burnTicks, boolean visual, int canopy, int casing, int flame) {
        this.random = new Random(seed);
        this.phase = random.nextDouble() * Math.PI * 2;
        this.pos = start.clone();
        this.last = start.clone();
        this.burnTicks = burnTicks;
        this.visual = visual;
        this.canopy = canopy;
        this.casing = casing;
        this.flame = flame;
    }

    public void tick(FormWorld world) {
        age++;
        last = pos.clone();
        boolean burning = burning();
        double dy;
        if (!burning) {
            // Spent: the canopy is gone and the casing drops.
            vy = Math.max(vy - 0.04, -0.6);
            dy = vy;
        } else if (age <= RISE_TICKS) {
            double k = age / (double) RISE_TICKS;
            dy = RISE * 2.0 / RISE_TICKS * (1 - k);
        } else {
            dy = -FALL;
        }
        double sway = burning && age > RISE_TICKS ? 0.012 * open() : 0;
        double dx = Math.cos(phase + age * 0.05) * sway, dz = Math.sin(phase + age * 0.043) * sway;
        if (!landed) {
            double[] next = {pos[0] + dx, pos[1] + dy, pos[2] + dz};
            if (world.solid(next[0], next[1] - 0.3, next[2]) && dy < 0) {
                landed = true;
                vy = 0;
            } else if (world.solid(next[0], next[1] + 0.5, next[2]) && dy > 0) {
                // Under a roof: it hangs where it hit.
                next[1] = pos[1];
            } else if (world.solid(next[0], next[1], next[2])) {
                next[0] = pos[0];
                next[2] = pos[2];
            }
            if (!landed) pos = next;
        }
        if (!visual) return;
        if (burning) {
            double[] tip = flameTip();
            if (sparks.size() < MAX_SPARKS && random.nextDouble() < 0.5) {
                sparks.add(new Spark(tip.clone(), new double[]{(random.nextDouble() - 0.5) * 0.05, -0.02 - random.nextDouble() * 0.04,
                        (random.nextDouble() - 0.5) * 0.05}, 18 + random.nextInt(20)));
            }
            if (smoke.size() < MAX_SMOKE && age % 2 == 0) smoke.add(new Smoke(tip.clone(), (random.nextDouble() - 0.5) * 0.01));
        }
        for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) if (!it.next().step(world)) it.remove();
        for (Iterator<Smoke> it = smoke.iterator(); it.hasNext(); ) {
            Smoke s = it.next();
            s.last = s.pos.clone();
            s.age++;
            s.pos[0] += s.drift;
            s.pos[1] += 0.035;
            if (s.age > Smoke.LIFE) it.remove();
        }
    }

    public boolean burning() {
        return age < burnTicks;
    }

    /** Whether it's done: burnt out, fallen, lain a while, and nothing it threw off is left. */
    public boolean gone() {
        return age > burnTicks + SPENT_TICKS && sparks.isEmpty() && smoke.isEmpty();
    }

    /** Where the flame is (the light follows it). */
    public double[] position() {
        return pos.clone();
    }

    public int age() {
        return age;
    }

    /** How far the canopy is open, 0..1. */
    public double open() {
        if (!burning()) return 0;
        return Math.max(0, Math.min(1, (age - RISE_TICKS) / (double) OPEN_TICKS));
    }

    private double[] flameTip() {
        return new double[]{pos[0], pos[1] - 0.16, pos[2]};
    }

    // --- drawing -------------------------------------------------------------------------------

    public void draw(MeshSink sink, double partial) {
        double[] c = lerp(last, pos, partial);
        double t = age - 1 + partial;
        double open = burning() ? Math.max(0, Math.min(1, (t - RISE_TICKS) / OPEN_TICKS)) : 0;
        // The casing: a short dark tube, two crossed quads, turning slowly as it hangs.
        double turn = phase + t * 0.03;
        double[] ax = {Math.cos(turn) * 0.04, 0, Math.sin(turn) * 0.04}, az = {-Math.sin(turn) * 0.04, 0, Math.cos(turn) * 0.04};
        double[] top = add(c, new double[]{0, 0.1, 0}), foot = add(c, new double[]{0, -0.12, 0});
        if (!burning() && landed) {
            // Lying on its side once spent.
            top = add(c, new double[]{Math.cos(turn) * 0.11, -0.25, Math.sin(turn) * 0.11});
            foot = add(c, new double[]{-Math.cos(turn) * 0.11, -0.25, -Math.sin(turn) * 0.11});
            ax = new double[]{0, 0.04, 0};
        }
        sink.quad(sub(top, ax), add(top, ax), add(foot, ax), sub(foot, ax), casing, 1f);
        sink.quad(sub(top, az), add(top, az), add(foot, az), sub(foot, az), casing, 1f);
        if (burning()) {
            // The flame out of its foot, flickering; brighter at the heart.
            double flick = 0.85 + 0.15 * Math.sin(t * 1.7 + phase) + 0.1 * Math.sin(t * 3.1);
            double[] f0 = foot, f1 = add(foot, new double[]{0, -0.16 * flick, 0});
            double w = 0.07 * flick;
            double[] wx = {Math.cos(turn) * w, 0, Math.sin(turn) * w}, wz = {-Math.sin(turn) * w, 0, Math.cos(turn) * w};
            sink.glow(sub(f0, wx), add(f0, wx), f1, f1, flame, 1f);
            sink.glow(sub(f0, wz), add(f0, wz), f1, f1, flame, 1f);
            sink.glow(sub(f0, scale(wx, 0.4)), add(f0, scale(wx, 0.4)), lerp(f0, f1, 0.6), lerp(f0, f1, 0.6), 0xFFFFFF, 0.9f);
            if (open > 0.02) canopy(sink, c, open, t);
        }
        for (Spark s : sparks) s.draw(sink, partial);
        for (Smoke s : smoke) {
            double k = (s.age + partial) / Smoke.LIFE;
            if (k < 1) sink.puff(lerp(s.last, s.pos, partial), 0.06 + 0.16 * k, 0xB8B4AC, (float) (0.45 * (1 - k)));
        }
    }

    /** A small dome of cloth panels over the flare on shroud lines, swaying with the drift. */
    private void canopy(MeshSink sink, double[] c, double open, double t) {
        int n = 8;
        double lean = 0.12 * Math.sin(t * 0.05 + phase);
        double[] apex = add(c, new double[]{lean * 0.5, 0.75 * open + 0.15, lean * 0.3});
        double r = 0.42 * open;
        double[][] rim = new double[n][];
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + phase;
            // The rim breathes a little, as cloth does in moving air.
            double rr = r * (1 + 0.06 * Math.sin(t * 0.2 + i));
            rim[i] = add(apex, new double[]{Math.cos(a) * rr, -0.22 * open, Math.sin(a) * rr});
        }
        for (int i = 0; i < n; i++) {
            double[] a = rim[i], b = rim[(i + 1) % n];
            int rgb = (i & 1) == 0 ? canopy : mix(canopy, 0xFFFFFF, 0.25);
            sink.quad(apex, a, lerp(a, b, 0.5), b, rgb, 0.95f);
        }
        // Shroud lines from every other rim point down to the casing's top.
        double[] tie = add(c, new double[]{0, 0.1, 0});
        for (int i = 0; i < n; i += 2) {
            double[] a = rim[i];
            double[] side = scale(normalize(cross(sub(a, tie), new double[]{0, 1, 0})), 0.006);
            sink.quad(sub(a, side), add(a, side), add(tie, side), sub(tie, side), 0x2A2622, 1f);
        }
    }

    // --- what it throws off ---------------------------------------------------------------------------

    private final class Spark {
        double[] pos, last, vel;
        int life;
        final int maxLife;

        Spark(double[] pos, double[] vel, int maxLife) {
            this.pos = pos;
            this.last = pos.clone();
            this.vel = vel;
            this.maxLife = maxLife;
        }

        boolean step(FormWorld world) {
            last = pos.clone();
            if (++life > maxLife) return false;
            vel[1] -= 0.012;
            double[] next = add(pos, vel);
            if (world.solid(next[0], next[1], next[2])) {
                if (Math.abs(vel[1]) < 0.05) return false;
                vel[1] = -vel[1] * 0.3;
                vel[0] *= 0.5;
                vel[2] *= 0.5;
                next = new double[]{next[0], pos[1], next[2]};
            }
            pos = next;
            return true;
        }

        void draw(MeshSink sink, double partial) {
            double[] a = lerp(last, pos, partial);
            double[] b = sub(a, scale(vel, 1.5));
            double heat = 1 - life / (double) maxLife;
            double[] w = {0.012, 0, 0.012};
            sink.glow(sub(a, w), add(a, w), add(b, w), sub(b, w), mix(0xC03000, flame, heat), (float) (0.4 + 0.6 * heat));
        }
    }

    private static final class Smoke {
        static final int LIFE = 30;
        double[] pos, last;
        final double drift;
        int age;

        Smoke(double[] pos, double drift) {
            this.pos = pos;
            this.last = pos.clone();
            this.drift = drift;
        }
    }

    // --- small maths ----------------------------------------------------------------------------------

    private static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static double[] lerp(double[] a, double[] b, double t) {
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-9 ? new double[]{1, 0, 0} : scale(a, 1 / l);
    }
}
