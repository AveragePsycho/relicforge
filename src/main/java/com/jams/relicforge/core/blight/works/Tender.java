package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.List;

/**
 * Tenders (part 4, the Works, step 3; project file blight/blight-works-design.md section 8): the Hive's hands,
 * creatures half a block across that sleep folded flat in its walls as panels and unfold when there's work. One body,
 * a different tool per kind. Pure: their kinds and numbers, and their bodies as boxes (posed for folding, walking and
 * working), which the game draws and the offline pictures render alike.
 */
public final class Tender {
    private Tender() {}

    /** The kinds (Jams's answer 45A: all five). */
    public enum Kind {
        /** Repairs the Works, scaffold first then the block. */
        MENDER(4, 0.30, 0),
        /** Attacks intruders: darts in, strikes, darts away; a struck player is marked. */
        LANCET(6, 0.36, 2),
        /** Carries: dropped items, things from unguarded chests, the dead, new sleepers. */
        PORTER(6, 0.28, 0),
        /** Watches from ceilings; if it sees you the Hive notices. */
        SEER(3, 0.0, 0),
        /** Closes breaches with resin. */
        SEALER(4, 0.30, 0);

        public final int health;
        public final double speed;
        public final int damage;

        Kind(int health, double speed, int damage) {
            this.health = health;
            this.speed = speed;
            this.damage = damage;
        }

        public static Kind byId(int id) {
            Kind[] v = values();
            return v[Math.floorMod(id, v.length)];
        }
    }

    // --- how many ------------------------------------------------------------------------------------------

    /** The most Tenders a Hive keeps awake at once: 24, one more every 5 strain, up to 48 (sleepers cost nothing). */
    public static int awakeCap(int strain) {
        return Math.min(48, 24 + Math.max(0, strain) / 5);
    }

    /** How many Seers it keeps watching: 2, one more every 40 strain, up to 6. */
    public static int seers(int strain) {
        return Math.min(6, 2 + Math.max(0, strain) / 40);
    }

    /** A Lancet's strike: its damage plus a little with strain. */
    public static float strike(int strain) {
        return Kind.LANCET.damage + Math.max(0, strain) / 25f;
    }

    /** How far a swarm reaches: every sleeper this close to the noticed intruder opens at once. */
    public static final int SWARM = 16;
    /** Assembly takes at least this many Tenders folding into each other (Jams's answer 47A). */
    public static final int ASSEMBLY = 6;
    /** Ticks to unfold out of a wall, or fold back into one. */
    public static final int UNFOLD = 20;
    /** The Hive's beat, ticks: Tenders step, click and open on it. */
    public static final int BEAT = 40;
    /** A Seer must see an intruder this long (ticks) before the Hive notices; half as far if they sneak. */
    public static final int NOTICE = 20, SEE = 16;

    /**
     * Whether a Work's plating cell is laid as a sleeper (about one in thirteen, seeded by the Hive), so its walls hold
     * Tenders from the start (Jams's answer 48A: any Blight wall can hold them).
     */
    public static boolean sleeper(long seed, int x, int y, int z) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 73856093L + y * 19349663L + z * 83492791L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return Math.floorMod(h, 13) == 0;
    }

    /** What a swarm wakes: Lancets first and most, some Sealers to shut you in, a Mender or two. */
    public static Kind swarmKind(int index) {
        int k = Math.floorMod(index, 10);
        return k < 7 ? Kind.LANCET : k < 9 ? Kind.SEALER : Kind.MENDER;
    }

    // --- the body ------------------------------------------------------------------------------------------

    /** What a box of the body is made of: the block set's three tones, the Hive's light, nacre (tools), membrane. */
    public enum Mat { DARK, MID, LIGHT, LIT, NACRE, MEMBRANE }

    /**
     * A box of the body: its middle, its three axes (unit vectors: its own x, y, z), half its size along each, and
     * what it is. Blocks; the body's origin is between its feet, y up, facing +z.
     */
    public record Box(double[] c, double[] ax, double[] ay, double[] az, double hx, double hy, double hz, Mat mat) {}

    /** How a body is posed. */
    public record Pose(int arms, double unfold, double walk, double beat, double act, double moving) {
        /** Striding fully ({@code moving} 1). */
        public Pose(int arms, double unfold, double walk, double beat, double act) {
            this(arms, unfold, walk, beat, act, 1);
        }

        public static Pose standing(int arms) {
            return new Pose(arms, 1, 0, 0, 0);
        }
    }

    /**
     * How far the body has turned from lying in its wall to standing (0 in the wall, 1 upright): it swings out over
     * the first two thirds of the unfold, the legs straightening after.
     */
    public static double tilt(double unfold) {
        return smooth(Math.min(1, unfold * 1.5));
    }

    /** The body's boxes (for a kind, posed). Folded (unfold 0) it is a flat star panel in the plane y = 0. */
    public static List<Box> body(Kind kind, Pose p) {
        List<Box> out = new ArrayList<>();
        int n = Math.max(3, Math.min(7, p.arms()));
        double stand = smooth(Math.max(0, (p.unfold() - 0.33) / 0.67));
        double pulse = 1 + 0.25 * Math.max(0, Math.cos(p.beat() * 2 * Math.PI)) * stand;
        double coreY = 0.13 * stand + 0.02;
        // The core in the Hive's light, under a carapace of wedge plates (one per arm).
        out.add(box(v(0, coreY, 0), 0, 0.055 * pulse, 0.045 * pulse, 0.055 * pulse, Mat.LIT));
        for (int i = 0; i < n; i++) {
            double a = (i + 0.5) * 2 * Math.PI / n;
            double[] dir = v(Math.sin(a), 0, Math.cos(a));
            double[] in = v(0, coreY + 0.05 * stand + 0.012, 0), at = add(in, mul(dir, 0.13 - 0.03 * stand));
            plate(out, add(in, mul(dir, 0.01)), at, 0.085, 0.02, i % 2 == 0 ? Mat.DARK : Mat.MID);
        }
        // The legs: the panel's petals, hinged at hip and knee, in the Hive's symmetry; a lit seam down each, as in the
        // wall (folded, the seams make the panel's star). rf329 (Jams: they slid about): each leg steps on its own
        // through a cycle of TENDER_CYCLE walked ({@code walk} radians into it), alternate legs half a cycle apart and
        // each a little off its neighbours; a planted foot slides back under the body as fast as it walks, so it keeps
        // still on the ground, and the knee follows the foot by two-bone IK.
        double m = Math.max(0, Math.min(1, p.moving())) * stand;
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            double[] dir = v(Math.sin(a), 0, Math.cos(a));
            double click = stand * 0.025 * Math.max(0, Math.cos(p.beat() * 2 * Math.PI) - 0.6) * 2.5;
            double u = p.walk() / (2 * Math.PI) + (i % 2) * 0.5 + 0.08 * ((i * 3) % n) / n;
            u -= Math.floor(u);
            double sweep, lift;
            if (u < 0.5) {
                sweep = TENDER_STRIDE * (1 - 4 * u);
                lift = 0;
            } else {
                double t = (u - 0.5) * 2, e = t * t * (3 - 2 * t);
                sweep = TENDER_STRIDE * (2 * e - 1);
                lift = 0.07 * Math.sin(Math.PI * t);
            }
            double[] hip = add(mul(dir, lerp1(0.06, 0.07, stand)), v(0, coreY, 0));
            double[] rest = mul(dir, 0.33), stood = add(rest, v(0, lift * m, sweep * m));
            double[] foot = lerp(add(mul(dir, 0.44), v(0, 0.01, 0)), stood, stand);
            double[] restKnee = add(mul(dir, 0.23), v(0, coreY + 0.07, 0));
            double[] kneeStood = add(knee(hip, stood, dist(hip, restKnee), dist(restKnee, rest), add(dir, v(0, 1.2, 0))),
                    v(0, click, 0));
            double[] knee = lerp(add(mul(dir, 0.25), v(0, 0.01, 0)), kneeStood, stand);
            double w = lerp1(Math.min(0.17, 0.9 / n), 0.12, stand);
            plate(out, hip, knee, w, 0.022, i % 3 == 0 ? Mat.MID : Mat.DARK);
            plate(out, knee, foot, w * 0.7, 0.02, i % 3 == 1 ? Mat.MID : Mat.DARK);
            plate(out, hip, knee, 0.016, 0.03, Mat.LIT);
            plate(out, knee, lerp(knee, foot, 0.6), 0.012, 0.028, Mat.LIT);
        }
        tool(out, kind, coreY, stand, p.act());
        return out;
    }

    private static void tool(List<Box> out, Kind kind, double coreY, double stand, double act) {
        if (stand <= 0.01) return;
        double s = stand;
        switch (kind) {
            case MENDER -> {
                // A nacre needle forward and down, threading light at its tip while it mends.
                double[] a = v(0, coreY + 0.02, 0.07), b = v(0, coreY - 0.06 + 0.04 * Math.sin(act * 12), 0.07 + 0.22 * s);
                plate(out, a, b, 0.018, 0.018, Mat.NACRE);
                if (act > 0) out.add(box(b, 0, 0.025, 0.025, 0.025, Mat.LIT));
            }
            case LANCET -> {
                // Three blade plates swept back, a long nacre lance that drives out when it strikes.
                for (int k = -1; k <= 1; k++) {
                    double side = k * 0.06;
                    double[] a = v(side, coreY + 0.07, 0.03), b = v(side * 2.8, coreY + 0.13 * s, -0.26 * s);
                    plate(out, a, b, 0.055, 0.014, Mat.DARK);
                    plate(out, a, lerp(a, b, 0.8), 0.01, 0.02, Mat.LIT);
                }
                double reach = (0.38 + 0.22 * act) * s;
                plate(out, v(0, coreY, 0.05), v(0, coreY + 0.02, 0.05 + reach), 0.016, 0.016, Mat.NACRE);
            }
            case PORTER -> {
                // A cradle of plates on its back (what it carries sits in it).
                for (int k = 0; k < 4; k++) {
                    double a = k * Math.PI / 2 + Math.PI / 4;
                    double[] d = v(Math.sin(a), 0, Math.cos(a));
                    plate(out, add(v(0, coreY + 0.09, 0), mul(d, 0.05)), add(v(0, coreY + 0.16 * s, 0), mul(d, 0.12)), 0.05, 0.012, Mat.MID);
                }
            }
            case SEER -> {
                // A stalk of rings, a lens on top that turns to look.
                for (int k = 0; k < 4; k++) {
                    double y = coreY + 0.08 + k * 0.05 * s;
                    out.add(box(v(0, y, 0), k * 0.4 + act, 0.035 - k * 0.004, 0.012, 0.035 - k * 0.004, k % 2 == 0 ? Mat.DARK : Mat.MID));
                }
                out.add(box(v(0, coreY + 0.32 * s, 0), act, 0.07, 0.055, 0.07, Mat.LIT));
            }
            case SEALER -> {
                // A membrane tank of resin on its back, a nacre nozzle forward.
                out.add(box(v(0, coreY + 0.14 * s, -0.03), 0, 0.08, 0.065, 0.08, Mat.MEMBRANE));
                out.add(box(v(0, coreY + 0.22 * s, -0.03), 0, 0.05, 0.012, 0.05, Mat.DARK));
                plate(out, v(0, coreY + 0.03, 0.06), v(0, coreY - 0.02, 0.06 + 0.16 * s), 0.024, 0.024, Mat.NACRE);
            }
        }
    }

    /**
     * The construct six or more Lancets fold into (Jams's answer 47A): Warden-sized, about 2.9 blocks tall, built of
     * the same petal plates with their lit seams. Two legs, a ribcage of wedge plates round a lit core, two long arms
     * ending in lances, a head that is the sleeper's star opened out. {@code attack} 0 to 1 swings the arms down.
     */
    public static List<Box> construct(int arms, double walk, double beat, double attack) {
        return construct(arms, walk, 1, beat, attack);
    }

    /** Half a Tender's stride (blocks), and how far it walks in one whole cycle of a leg. */
    public static final double TENDER_STRIDE = 0.09, TENDER_CYCLE = 4 * TENDER_STRIDE;

    /** Half a construct's stride (blocks): a planted foot sweeps from this far ahead of its hip to this far behind. */
    public static final double CONSTRUCT_STRIDE = 0.3;
    /** How far a construct walks in one whole cycle of its legs (each foot planted for half of it). */
    public static final double CONSTRUCT_CYCLE = 4 * CONSTRUCT_STRIDE;

    /**
     * As {@link #construct(int, double, double, double)}, its legs at {@code walk} radians into their cycle and
     * {@code moving} (0 to 1) of their full stride (rf328, Jams: the walk didn't keep pace). A planted foot slides back
     * under it at an even rate, two strides a half cycle, so with {@code walk} at 2 pi a {@link #CONSTRUCT_CYCLE} walked
     * the foot keeps still on the ground; the other swings forward lifted, and the knee is found by two-bone IK.
     */
    public static List<Box> construct(int arms, double walk, double moving, double beat, double attack) {
        List<Box> out = new ArrayList<>();
        int n = Math.max(3, Math.min(7, arms));
        double m = Math.max(0, Math.min(1, moving));
        double pulse = 1 + 0.2 * Math.max(0, Math.cos(beat * 2 * Math.PI));
        // Arms swing against the legs: a leg is furthest forward at the top of its cosine.
        double sway = Math.cos(walk) * 0.35 * m;
        // Legs: thigh and shin plates stacked as Tender petals, lit seams, splayed star feet.
        for (int side = -1; side <= 1; side += 2) {
            double u = (walk / (2 * Math.PI) + (side > 0 ? 0 : 0.5)) % 1;
            if (u < 0) u += 1;
            double z, lift;
            if (u < 0.5) {
                z = CONSTRUCT_STRIDE * (1 - 4 * u); // planted: back under it at an even rate
                lift = 0;
            } else {
                double t = (u - 0.5) * 2, e = t * t * (3 - 2 * t);
                z = CONSTRUCT_STRIDE * (2 * e - 1); // swinging forward, lifted
                lift = 0.16 * Math.sin(Math.PI * t);
            }
            double[] hip = v(0.22 * side, 1.25, 0);
            double[] foot = v(0.24 * side, 0.08 + lift * m, z * m);
            double[] knee = knee(hip, foot, 0.62, 0.64);
            plate(out, hip, knee, 0.24, 0.16, Mat.DARK);
            plate(out, knee, foot, 0.18, 0.14, Mat.MID);
            plate(out, add(hip, v(0, 0, 0.085)), add(knee, v(0, 0, 0.075)), 0.04, 0.03, Mat.LIT);
            plate(out, add(knee, v(0, 0, 0.075)), add(foot, v(0, 0.05, 0.075)), 0.03, 0.03, Mat.LIT);
            for (int k = 0; k < 3; k++) {
                double a = (k - 1) * 0.7;
                plate(out, foot, add(foot, v(Math.sin(a) * 0.22, -0.05, Math.cos(a) * 0.22)), 0.1, 0.05, Mat.DARK);
            }
        }
        // Pelvis and spine.
        out.add(box(v(0, 1.3, 0), 0, 0.3, 0.1, 0.18, Mat.MID));
        plate(out, v(0, 1.3, -0.08), v(0, 2.2, -0.1), 0.12, 0.12, Mat.DARK);
        // The ribcage: a ring of n wedge plates per tier round a lit core that beats.
        out.add(box(v(0, 1.85, 0.02), 0, 0.15 * pulse, 0.15 * pulse, 0.15 * pulse, Mat.LIT));
        for (int tier = 0; tier < 3; tier++) {
            double y = 1.55 + tier * 0.27, r = 0.3 + 0.06 * Math.sin(Math.PI * (tier + 0.5) / 3);
            for (int i = 0; i < n + 2; i++) {
                double a = (i + 0.5 * (tier % 2)) * 2 * Math.PI / (n + 2);
                if (Math.cos(a) > 0.82 && tier == 1) continue; // a gap over the core, where its light shows
                double[] d = v(Math.sin(a), 0, Math.cos(a));
                double[] at = add(v(0, y, 0), mul(d, r));
                double yaw = Math.atan2(d[0], d[2]);
                out.add(box(at, yaw, 0.12, 0.12, 0.03, (i + tier) % 2 == 0 ? Mat.DARK : Mat.MID));
            }
        }
        // Shoulders and arms: long, the forearms the Lancets' lances bundled, swinging down when it strikes.
        double lift = 1 - attack;
        for (int side = -1; side <= 1; side += 2) {
            double[] sh = v(0.48 * side, 2.2, 0);
            out.add(box(sh, 0, 0.16, 0.12, 0.16, Mat.DARK));
            double swing = -sway * side * 0.6;
            double[] el = add(sh, v(0.12 * side, -0.55 + 0.3 * attack, 0.2 * Math.sin(swing) + 0.25 * attack));
            double reachUp = attack * 0.9;
            double[] hand = add(el, v(0.02 * side, -0.6 + reachUp * 0.4 + 0.3 * (1 - lift), 0.25 + 0.7 * attack));
            plate(out, sh, el, 0.16, 0.12, Mat.MID);
            plate(out, add(sh, v(0, 0, 0.065)), add(el, v(0, 0, 0.065)), 0.035, 0.03, Mat.LIT);
            for (int k = -1; k <= 1; k++) {
                plate(out, add(el, v(k * 0.05, 0, 0)), add(hand, v(k * 0.07, 0, 0)), 0.05, 0.05, k == 0 ? Mat.NACRE : Mat.DARK);
            }
            double[] tip = add(hand, mul(sub(hand, el), 0.6));
            plate(out, hand, tip, 0.03, 0.03, Mat.NACRE);
            plate(out, hand, lerp(hand, tip, 0.5), 0.012, 0.04, Mat.LIT);
        }
        // The head: the sleeper's star opened out, petals cupped forward round a lit eye.
        double[] head = v(0, 2.55, 0.04);
        out.add(box(head, 0, 0.1 * pulse, 0.1 * pulse, 0.07, Mat.LIT));
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            double[] d = v(Math.sin(a), Math.cos(a), 0);
            double[] in = add(head, mul(d, 0.08)), tip = add(head, add(mul(d, 0.3), v(0, 0, 0.12)));
            panel(out, in, tip, 0.16, 0.035, v(0, 0, 1), i % 2 == 0 ? Mat.DARK : Mat.MID);
            panel(out, add(in, v(0, 0, 0.022)), add(lerp(in, tip, 0.85), v(0, 0, 0.022)), 0.025, 0.02, v(0, 0, 1), Mat.LIT);
        }
        // Over each shoulder, a Lancet's swept blades, the sign of what it is made of.
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k < 3; k++) {
                double[] a = v(0.45 * side, 2.32, -0.05 + k * 0.08), b = v((0.75 + 0.06 * k) * side, 2.62 - 0.08 * k, -0.25 + k * 0.08);
                plate(out, a, b, 0.09, 0.025, k == 1 ? Mat.MID : Mat.DARK);
                plate(out, a, lerp(a, b, 0.8), 0.015, 0.035, Mat.LIT);
            }
        }
        return out;
    }

    // --- geometry helpers ------------------------------------------------------------------------------------

    /** An upright box turned by {@code yaw} about y. */
    static Box box(double[] c, double yaw, double hx, double hy, double hz, Mat m) {
        double cs = Math.cos(yaw), sn = Math.sin(yaw);
        return new Box(c, v(cs, 0, -sn), v(0, 1, 0), v(sn, 0, cs), hx, hy, hz, m);
    }

    /** A flat plate from a to b: {@code w} wide, {@code t} thick, lying as level as its run lets it. */
    static void plate(List<Box> out, double[] a, double[] b, double w, double t, Mat m) {
        double[] d = sub(b, a);
        double len = norm(d);
        if (len < 1e-6) return;
        double[] az = mul(d, 1 / len);
        double[] up = Math.abs(az[1]) > 0.95 ? v(1, 0, 0) : v(0, 1, 0);
        double[] ax = cross(up, az);
        ax = mul(ax, 1 / norm(ax));
        double[] ay = cross(az, ax);
        out.add(new Box(mul(add(a, b), 0.5), ax, ay, az, w / 2, t / 2, len / 2, m));
    }

    /** A flat panel from a to b, {@code w} wide, its face toward {@code normal} (a unit vector at right angles to a-b). */
    static void panel(List<Box> out, double[] a, double[] b, double w, double t, double[] normal, Mat m) {
        double[] d = sub(b, a);
        double len = norm(d);
        if (len < 1e-6) return;
        double[] az = mul(d, 1 / len);
        double[] ax = cross(normal, az);
        ax = mul(ax, 1 / norm(ax));
        double[] ay = cross(az, ax);
        out.add(new Box(mul(add(a, b), 0.5), ax, ay, az, w / 2, t / 2, len / 2, m));
    }

    static double lerp1(double a, double b, double t) {
        return a + (b - a) * t;
    }

    static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** A knee between {@code hip} and {@code foot} for a thigh {@code a} and shin {@code b} long, bent forward (+z). */
    static double[] knee(double[] hip, double[] foot, double a, double b) {
        return knee(hip, foot, a, b, v(0, 0, 1));
    }

    /** As {@link #knee(double[], double[], double, double)}, bent toward {@code pole}. */
    static double[] knee(double[] hip, double[] foot, double a, double b, double[] pole) {
        double dx = foot[0] - hip[0], dy = foot[1] - hip[1], dz = foot[2] - hip[2];
        double len = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy + dz * dz));
        double d = Math.max(Math.abs(a - b) + 1e-3, Math.min(a + b - 1e-3, len));
        double ux = dx / len, uy = dy / len, uz = dz / len;
        // The pole, square to the leg.
        double k = pole[0] * ux + pole[1] * uy + pole[2] * uz;
        double px = pole[0] - ux * k, py = pole[1] - uy * k, pz = pole[2] - uz * k;
        double pl = Math.max(1e-6, Math.sqrt(px * px + py * py + pz * pz));
        double along = (a * a - b * b + d * d) / (2 * d), h = Math.sqrt(Math.max(0, a * a - along * along));
        return v(hip[0] + ux * along + px / pl * h, hip[1] + uy * along + py / pl * h, hip[2] + uz * along + pz / pl * h);
    }

    static double dist(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    static double[] add(double[] a, double[] b) {
        return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]);
    }

    static double[] sub(double[] a, double[] b) {
        return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
    }

    static double[] mul(double[] a, double k) {
        return v(a[0] * k, a[1] * k, a[2] * k);
    }

    static double[] lerp(double[] a, double[] b, double t) {
        return add(a, mul(sub(b, a), t));
    }

    static double norm(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    static double[] cross(double[] a, double[] b) {
        return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }
}
