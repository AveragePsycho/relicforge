package com.jams.relicforge.core.form;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The lightning form (rf86): the body's bones traced in jagged arcs that re-strike every other tick,
 * with stray arcs jumping to nearby blocks. What makes it physical is what it leaves: scorched
 * footprints burnt into the ground where it steps, and hot beads of slag that spit off, bounce and
 * cool from white to dull red to black. A zip (sprinting) draws one long bolt and scorches both ends.
 */
public final class ArcBody extends FormBody {
    private static final int RESTRIKE = 2;
    private static final int SCORCH_TICKS = 200;
    private static final int MAX_SCORCH = 40;
    private static final int MAX_BEADS = 60;

    private final List<double[][]> arcs = new ArrayList<>();
    private final List<Scorch> scorches = new ArrayList<>();
    private final List<Bead> beads = new ArrayList<>();
    private double[][] bolt;
    private int boltAge = 99;
    private final double[][] lastFeet = new double[2][];

    ArcBody(long seed, int primary, int secondary, int highlight) {
        super(seed, primary, secondary, highlight);
    }

    @Override
    protected void step(BodyFrame b, FormWorld world) {
        boltAge++;
        if (age % RESTRIKE == 0 || arcs.isEmpty()) restrike(b, world);
        // Footfalls burn in.
        for (int side = 0; side < 2; side++) {
            double[] foot = b.leg(side == 0 ? 1 : -1)[1];
            boolean down = world.solid(foot[0], foot[1] - 0.12, foot[2]);
            if (down && (lastFeet[side] == null || dist2(foot, lastFeet[side]) > 0.45 * 0.45)) {
                scorch(foot, b.bodyYaw, 0.13 + random.nextDouble() * 0.03, world);
                lastFeet[side] = foot;
                if (random.nextDouble() < 0.6) spit(foot, 2);
            }
        }
        if (random.nextDouble() < 0.18 * presence) spit(b.chest(), 1);
        for (Iterator<Scorch> it = scorches.iterator(); it.hasNext(); ) if (++it.next().life > SCORCH_TICKS) it.remove();
        for (Iterator<Bead> it = beads.iterator(); it.hasNext(); ) {
            Bead d = it.next();
            d.last = d.pos.clone();
            d.life++;
            d.vel[1] -= 0.04;
            double[] next = add(d.pos, d.vel);
            if (world.solid(next[0], next[1], next[2])) {
                if (!world.solid(next[0], d.pos[1], next[2])) {
                    d.vel[1] = -d.vel[1] * 0.35;       // bounce off the floor
                    d.vel[0] *= 0.6;
                    d.vel[2] *= 0.6;
                    next[1] = d.pos[1];
                } else {
                    d.vel[0] = -d.vel[0] * 0.3;        // off a wall
                    d.vel[2] = -d.vel[2] * 0.3;
                    next = d.pos.clone();
                }
            }
            d.pos = next;
            if (d.life > d.maxLife) it.remove();
        }
    }

    private void restrike(BodyFrame b, FormWorld world) {
        arcs.clear();
        if (presence <= 0.05) return;
        double jag = 0.07 * b.scale;
        double[] neck = b.local(0, BodyFrame.NECK, 0), head = b.head();
        bone(b.pelvis(), neck, 5, jag);
        bone(b.local(-BodyFrame.SHOULDER_HALF, BodyFrame.SHOULDER, 0), b.local(BodyFrame.SHOULDER_HALF, BodyFrame.SHOULDER, 0), 4, jag);
        bone(b.local(-BodyFrame.HIP_HALF, BodyFrame.HIP, 0), b.local(BodyFrame.HIP_HALF, BodyFrame.HIP, 0), 2, jag);
        for (int side = -1; side <= 1; side += 2) {
            double[][] arm = b.arm(side), leg = b.leg(side);
            bone(arm[0], arm[1], 4, jag);
            bone(leg[0], leg[1], 4, jag);
        }
        // The head: a loop round where the skull is.
        int n = 7;
        double[] prev = null, first = null;
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n + random.nextDouble() * 0.4;
            double[] p = add(head, v(Math.cos(a) * 0.17 * b.scale, Math.sin(a * 2) * 0.06 + (random.nextDouble() - 0.5) * 0.05,
                    Math.sin(a) * 0.17 * b.scale));
            if (i == n) p = first;
            if (prev != null) arcs.add(new double[][]{prev, p});
            else first = p;
            prev = p;
        }
        // Stray arcs: to a block within reach, now and then.
        if (random.nextDouble() < 0.5) {
            double[] from = random.nextBoolean() ? b.arm(random.nextBoolean() ? 1 : -1)[1] : b.leg(random.nextBoolean() ? 1 : -1)[1];
            for (int tries = 0; tries < 6; tries++) {
                double[] dir = norm(v(random.nextGaussian(), random.nextGaussian() - 0.6, random.nextGaussian()));
                for (double d = 0.3; d < 1.6; d += 0.15) {
                    double[] p = add(from, scale(dir, d));
                    if (world.solid(p[0], p[1], p[2])) {
                        bone(from, p, 5, 0.09);
                        tries = 99;
                        break;
                    }
                }
            }
        }
    }

    /** A jagged arc from {@code a} to {@code b} in {@code parts} pieces, kinked up to {@code jag} aside. */
    private void bone(double[] a, double[] b, int parts, double jag) {
        double[] prev = a;
        for (int i = 1; i <= parts; i++) {
            double[] p = lerp(a, b, i / (double) parts);
            if (i < parts) p = add(p, v((random.nextDouble() - 0.5) * 2 * jag, (random.nextDouble() - 0.5) * 2 * jag,
                    (random.nextDouble() - 0.5) * 2 * jag));
            arcs.add(new double[][]{prev, p});
            prev = p;
        }
    }

    private void scorch(double[] at, double yaw, double size, FormWorld world) {
        double floor = Math.floor(at[1] - 0.12) + 1;
        if (world.solid(at[0], floor + 0.05, at[2])) return;
        if (scorches.size() >= MAX_SCORCH) scorches.remove(0);
        scorches.add(new Scorch(v(at[0], floor + 0.01, at[2]), Math.toRadians(yaw + random.nextGaussian() * 15), size, random.nextLong()));
    }

    private void spit(double[] at, int count) {
        for (int i = 0; i < count; i++) {
            if (beads.size() >= MAX_BEADS) beads.remove(0);
            Bead d = new Bead();
            d.pos = at.clone();
            d.last = at.clone();
            d.vel = v((random.nextDouble() - 0.5) * 0.18, 0.08 + random.nextDouble() * 0.14, (random.nextDouble() - 0.5) * 0.18);
            d.maxLife = 50 + random.nextInt(40);
            d.size = 0.018 + random.nextDouble() * 0.02;
            beads.add(d);
        }
    }

    /** A zip from {@code from} to {@code to}: a long bolt between them, both ends scorched. */
    public void zip(double[] from, double[] to, FormWorld world) {
        int parts = Math.max(4, (int) (Math.sqrt(dist2(from, to)) * 2.5));
        double[][] pts = new double[parts + 1][];
        for (int i = 0; i <= parts; i++) {
            double[] p = lerp(from, to, i / (double) parts);
            if (i > 0 && i < parts) p = add(p, v(random.nextGaussian() * 0.14, random.nextGaussian() * 0.14, random.nextGaussian() * 0.14));
            pts[i] = p;
        }
        bolt = pts;
        boltAge = 0;
        scorch(from, random.nextDouble() * 360, 0.35, world);
        scorch(to, random.nextDouble() * 360, 0.35, world);
        spit(to, 6);
    }

    /** Burns and beads outlast the form itself. */
    @Override
    public boolean gone() {
        return super.gone() && scorches.isEmpty() && beads.isEmpty();
    }

    @Override
    public void impulse(double[] at, double strength) {
        // The arcs flare and spit where the blow went through.
        spit(at, 4 + (int) (strength * 4));
    }

    @Override
    public void draw(MeshSink sink, double partial) {
        for (Scorch s : scorches) s.draw(sink);
        for (Bead d : beads) {
            double[] c = lerp(d.last, d.pos, partial);
            double heat = 1 - d.life / (double) d.maxLife;
            double r = d.size;
            if (heat > 0.35) {
                int col = mix(0x8A1E05, 0xFFF2C0, (heat - 0.35) / 0.65);
                cube(sink, c, r, col, true);
            } else {
                cube(sink, c, r, mix(0x141210, 0x5A1A08, heat / 0.35), false);
            }
        }
        float a = (float) presence;
        if (a > 0.02) {
            for (double[][] seg : arcs) ribbon(sink, seg[0], seg[1], 0.035, a);
        }
        if (bolt != null && boltAge < 4) {
            float ba = (float) (1 - boltAge / 4.0);
            for (int i = 1; i < bolt.length; i++) ribbon(sink, bolt[i - 1], bolt[i], 0.06, ba);
        }
    }

    /** One arc piece: a hot white core in two crossed planes inside a wider sleeve of the relic's colour. */
    private void ribbon(MeshSink sink, double[] a, double[] b, double w, float alpha) {
        double[] d = norm(sub(b, a));
        double[] s1 = norm(cross(d, Math.abs(d[1]) > 0.9 ? v(1, 0, 0) : v(0, 1, 0)));
        double[] s2 = norm(cross(d, s1));
        for (double[] s : new double[][]{s1, s2}) {
            double[] o = scale(s, w * 2.2), i = scale(s, w * 0.5);
            sink.glow(sub(a, o), add(a, o), add(b, o), sub(b, o), primary, alpha * 0.35f);
            sink.glow(sub(a, i), add(a, i), add(b, i), sub(b, i), mix(highlight, 0xFFFFFF, 0.7), alpha);
        }
    }

    private static void cube(MeshSink sink, double[] c, double r, int rgb, boolean hot) {
        double[][] p = new double[8][];
        for (int i = 0; i < 8; i++) p[i] = v(c[0] + ((i & 1) == 0 ? -r : r), c[1] + ((i & 2) == 0 ? -r : r), c[2] + ((i & 4) == 0 ? -r : r));
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        for (int[] f : faces) {
            if (hot) sink.glow(p[f[0]], p[f[1]], p[f[2]], p[f[3]], rgb, 1f);
            else sink.quad(p[f[0]], p[f[1]], p[f[2]], p[f[3]], rgb, 1f);
        }
    }

    /** A burn on the ground: a ragged dark star of soot with a still-hot middle that cools. */
    private static final class Scorch {
        final double[] at;
        final double turn, size;
        final double[] rays = new double[9];
        int life;

        Scorch(double[] at, double turn, double size, long seed) {
            this.at = at;
            this.turn = turn;
            this.size = size;
            java.util.Random r = new java.util.Random(seed);
            for (int i = 0; i < rays.length; i++) rays[i] = 0.55 + r.nextDouble() * 0.7;
        }

        void draw(MeshSink sink) {
            double fade = 1 - Math.max(0, (life - SCORCH_TICKS * 0.6) / (SCORCH_TICKS * 0.4));
            float a = (float) (0.85 * fade);
            int n = rays.length;
            for (int i = 0; i < n; i++) {
                double a0 = turn + i * Math.PI * 2 / n, a1 = turn + (i + 1) * Math.PI * 2 / n;
                double r0 = size * rays[i], r1 = size * rays[(i + 1) % n];
                double[] p0 = v(at[0] + Math.cos(a0) * r0, at[1], at[2] + Math.sin(a0) * r0);
                double[] p1 = v(at[0] + Math.cos(a1) * r1, at[1], at[2] + Math.sin(a1) * r1);
                sink.quad(at, p0, p1, p1, 0x16120F, a);
            }
            if (life < 30) {
                double s = size * 0.3 * (1 - life / 30.0);
                double[] up = v(at[0], at[1] + 0.002, at[2]);
                sink.glow(add(up, v(-s, 0, -s)), add(up, v(s, 0, -s)), add(up, v(s, 0, s)), add(up, v(-s, 0, s)), 0xFF7A20,
                        (float) (1 - life / 30.0));
            }
        }
    }

    private static final class Bead {
        double[] pos, last, vel;
        double size;
        int life, maxLife;
    }
}
