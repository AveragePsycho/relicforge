package com.jams.relicforge.core.form;

import java.util.ArrayList;
import java.util.List;

/**
 * The shade form (rf87): a hooded shape of tattered black cloth with no one inside. Strips hang from a
 * ring at the shoulders (the cloak), round the crown (the hood) and from the hands (the sleeves). Each
 * strip is a chain of points under verlet physics: it swings with the body, trails when it runs, drapes
 * over the body instead of through it, drags on the ground and snags on corners. A blow through it
 * throws the cloth aside. Its colour is the relic's, nearly black.
 */
public final class ShadeCloth extends FormBody {
    private static final int SEGMENTS = 8;
    private static final double GRAVITY = 0.055;
    private static final double DAMPING = 0.85;
    private static final int ITERATIONS = 4;
    /** The body the cloth hangs over: a column this wide around the spine. */
    private static final double BODY_RADIUS = 0.2;

    private final List<Strip> strips = new ArrayList<>();
    private final int cloth, lining;

    ShadeCloth(long seed, int primary, int secondary, int highlight) {
        super(seed, primary, secondary, highlight);
        // Nearly black, keeping a little of the relic's hue: the dark is the point.
        this.cloth = shade(mix(0x101014, primary, 0.18), 1.0);
        this.lining = shade(mix(0x050507, secondary, 0.3), 1.0);
        // The cloak: nine strips round the shoulders, open at the front.
        int cloak = 9;
        for (int i = 0; i < cloak; i++) {
            double a = Math.toRadians(35 + 290.0 * i / (cloak - 1));   // 0 = straight ahead
            double length = 1.45 + random.nextDouble() * 0.35 - (Math.cos(a) > 0.3 ? 0.25 : 0);
            strips.add(new Strip(Strip.Kind.CLOAK, a, length, 0.27 + random.nextDouble() * 0.06));
        }
        // The hood: short strips from the crown that fall round the head.
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(70 + 220.0 * i / 5);
            strips.add(new Strip(Strip.Kind.HOOD, a, 0.42 + random.nextDouble() * 0.12, 0.17));
        }
        // Sleeves: two rags from each hand.
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 2; i++) {
                Strip s = new Strip(Strip.Kind.SLEEVE, side, 0.45 + random.nextDouble() * 0.25, 0.09);
                s.offset = i;
                strips.add(s);
            }
        }
        for (Strip s : strips) s.tatter(random);
    }

    // --- simulation ----------------------------------------------------------------------------

    @Override
    protected void step(BodyFrame body, FormWorld world) {
        double[] spineLow = body.pelvis(), spineHigh = body.local(0, BodyFrame.SHOULDER, 0);
        double flutter = age * 0.21;
        for (Strip s : strips) {
            s.snapshot();
            double[] root = s.anchor(body);
            if (s.points == null || dist2(root, s.points[0]) > 9) s.reset(root, body);
            double[] centre = s.kind == Strip.Kind.SLEEVE ? body.chest() : body.local(0, s.kind == Strip.Kind.HOOD ? BodyFrame.CROWN : BodyFrame.SHOULDER, 0);
            s.out = v(root[0] - centre[0], 0, root[2] - centre[2]);
            double seg = s.length * body.scale / SEGMENTS;
            for (int i = 1; i <= SEGMENTS; i++) {
                double[] p = s.points[i], q = s.prev[i];
                double vx = (p[0] - q[0]) * DAMPING, vy = (p[1] - q[1]) * DAMPING, vz = (p[2] - q[2]) * DAMPING;
                // A slow ripple through the cloth, stronger towards the tips.
                double w = 0.004 * i / SEGMENTS;
                vx += w * Math.sin(flutter + s.phase + i * 0.7);
                vz += w * Math.cos(flutter * 0.8 + s.phase * 1.3 + i * 0.5);
                q[0] = p[0];
                q[1] = p[1];
                q[2] = p[2];
                p[0] += vx;
                p[1] += vy - GRAVITY * (s.kind == Strip.Kind.HOOD ? 0.8 : 1.0);
                p[2] += vz;
            }
            s.points[0] = root;
            for (int it = 0; it < ITERATIONS; it++) {
                for (int i = 1; i <= SEGMENTS; i++) {
                    double[] a = s.points[i - 1], b = s.points[i];
                    double[] d = sub(b, a);
                    double l = len(d);
                    if (l < 1e-9) continue;
                    double excess = (l - seg) / l;
                    if (i == 1) {
                        b[0] -= d[0] * excess;
                        b[1] -= d[1] * excess;
                        b[2] -= d[2] * excess;
                    } else {
                        a[0] += d[0] * excess * 0.5;
                        a[1] += d[1] * excess * 0.5;
                        a[2] += d[2] * excess * 0.5;
                        b[0] -= d[0] * excess * 0.5;
                        b[1] -= d[1] * excess * 0.5;
                        b[2] -= d[2] * excess * 0.5;
                    }
                }
                for (int i = 1; i <= SEGMENTS; i++) {
                    double[] p = s.points[i];
                    if (s.kind != Strip.Kind.SLEEVE) keepOutOfBody(p, spineLow, spineHigh, body.scale, s.kind == Strip.Kind.HOOD ? body.head() : null);
                    unstick(world, p, s.prev[i]);
                }
            }
        }
    }

    /** Cloth drapes over the body: no point inside the column round the spine, or inside the head. */
    private static void keepOutOfBody(double[] p, double[] low, double[] high, double scale, double[] head) {
        double r = BODY_RADIUS * scale;
        if (p[1] > low[1] - 0.1 * scale && p[1] < high[1] + 0.1 * scale) {
            double t = (p[1] - low[1]) / Math.max(1e-6, high[1] - low[1]);
            double cx = low[0] + (high[0] - low[0]) * t, cz = low[2] + (high[2] - low[2]) * t;
            double dx = p[0] - cx, dz = p[2] - cz, d = Math.sqrt(dx * dx + dz * dz);
            if (d < r) {
                if (d < 1e-6) {
                    dx = 1;
                    d = 1;
                }
                p[0] = cx + dx / d * r;
                p[2] = cz + dz / d * r;
            }
        }
        if (head != null) {
            double hr = 0.24 * scale;
            double[] d = sub(p, head);
            double l = len(d);
            if (l < hr && l > 1e-6) {
                p[0] = head[0] + d[0] / l * hr;
                p[1] = head[1] + d[1] / l * hr;
                p[2] = head[2] + d[2] / l * hr;
            }
        }
    }

    @Override
    public void impulse(double[] at, double strength) {
        for (Strip s : strips) {
            if (s.points == null) continue;
            for (int i = 1; i <= SEGMENTS; i++) {
                double[] p = s.points[i];
                double[] d = sub(p, at);
                double l = len(d);
                double k = strength * 0.35 * Math.max(0, 1 - l / 1.4);
                if (k <= 0) continue;
                double[] push = scale(norm(d), k);
                // Moving the previous position gives the point that velocity: it flies, then settles.
                s.prev[i][0] -= push[0];
                s.prev[i][1] -= push[1] * 0.5;
                s.prev[i][2] -= push[2];
            }
        }
    }

    // --- drawing -------------------------------------------------------------------------------

    @Override
    public void draw(MeshSink sink, double partial) {
        float alpha = (float) (0.94 * presence);
        if (alpha <= 0.02) return;
        for (Strip s : strips) {
            if (s.points == null) continue;
            double[][] pts = new double[SEGMENTS + 1][];
            for (int i = 0; i <= SEGMENTS; i++) pts[i] = lerp(s.last[i], s.points[i], partial);
            // Leaving: the cloth unravels from the tips up.
            int shown = SEGMENTS;
            if (leaving >= 0) shown = (int) Math.ceil(SEGMENTS * presence);
            for (int i = 0; i < shown; i++) {
                double[] a = pts[i], b = pts[i + 1];
                double[] dir = norm(sub(b, a));
                // Hanging, a strip faces out from the body; trailing or lying flat it turns its face up,
                // so it lies on the ground instead of standing on its edge through it.
                double[] side = Math.abs(dir[1]) < 0.8 ? norm(cross(dir, v(0, 1, 0))) : norm(cross(dir, s.outward(a, pts)));
                double wa = s.width(i), wb = s.width(i + 1);
                double[] a0 = add(a, scale(side, -wa / 2)), a1 = add(a, scale(side, wa / 2));
                double[] b0 = add(b, scale(side, -wb / 2 + s.notch[i + 1])), b1 = add(b, scale(side, wb / 2 - s.notch[i + 1]));
                double depth = (double) i / SEGMENTS;
                int c = mix(cloth, lining, depth * 0.6);
                sink.quad(a0, a1, b1, b0, c, alpha * (float) (1 - 0.25 * depth * depth));
            }
        }
    }

    /** One strip of cloth. */
    private static final class Strip {
        enum Kind { CLOAK, HOOD, SLEEVE }

        final Kind kind;
        /** Angle round the ring (cloak, hood; 0 = ahead), or the side (sleeve, +1 right). */
        final double where;
        final double length, baseWidth;
        final double phase;
        int offset;
        double[][] points, prev, last;
        /** Away from the body at the root, set each tick. */
        double[] out = v(0, 0, 1);
        /** How much each point's edges are torn in (ragged edges). */
        final double[] notch = new double[SEGMENTS + 1];

        Strip(Kind kind, double where, double length, double width) {
            this.kind = kind;
            this.where = where;
            this.length = length;
            this.baseWidth = width;
            this.phase = where * 3.1 + length * 7;
        }

        void tatter(java.util.Random r) {
            for (int i = 1; i <= SEGMENTS; i++) {
                double t = i / (double) SEGMENTS;
                notch[i] = r.nextDouble() < 0.25 + 0.5 * t ? r.nextDouble() * baseWidth * 0.35 * t : 0;
            }
        }

        double width(int i) {
            double t = i / (double) SEGMENTS;
            double flare = kind == Kind.CLOAK ? 1 + 0.45 * t : 1;
            double tip = t > 0.8 ? 1 - (t - 0.8) * 3.5 : 1;     // the tip tears to a point
            return baseWidth * flare * Math.max(0.15, tip);
        }

        double[] anchor(BodyFrame b) {
            return switch (kind) {
                case CLOAK -> b.local(Math.sin(where) * 0.31, BodyFrame.SHOULDER + 0.05, Math.cos(where) * 0.19);
                case HOOD -> b.local(Math.sin(where) * 0.17, BodyFrame.CROWN - 0.02, Math.cos(where) * 0.17 - 0.02);
                case SLEEVE -> {
                    double[][] arm = b.arm((int) where);
                    double[] mid = lerp(arm[0], arm[1], 0.55 + 0.4 * offset);
                    yield mid;
                }
            };
        }

        /** Which way this strip's face points away from the body at {@code p}. */
        double[] outward(double[] p, double[][] pts) {
            double[] root = pts[0];
            double[] o = v(p[0] - root[0], 0, p[2] - root[2]);
            // Near the root (and all along a sleeve) the face points the way the root does.
            return kind == Kind.SLEEVE || len(o) < 0.12 ? out : o;
        }

        void reset(double[] root, BodyFrame b) {
            points = new double[SEGMENTS + 1][];
            prev = new double[SEGMENTS + 1][];
            last = new double[SEGMENTS + 1][];
            double seg = length * b.scale / SEGMENTS;
            for (int i = 0; i <= SEGMENTS; i++) {
                points[i] = v(root[0], root[1] - seg * i, root[2]);
                prev[i] = points[i].clone();
                last[i] = points[i].clone();
            }
        }

        void snapshot() {
            if (points == null) return;
            for (int i = 0; i <= SEGMENTS; i++) last[i] = points[i].clone();
        }
    }
}
