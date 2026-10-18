package com.jams.relicforge.core.archivist.beyond;

import java.util.ArrayList;
import java.util.List;

/**
 * The Archivist reaching into the dark between (Act 2; Jams, 2026-10-17: "intervention from the archivist or agents of it
 * during the beyond the wall phase"; 2026-10-18: "the archivist launches some of its blighted spikes at the players from
 * its actual model above the dome"). Whoever it has noticed (its {@link #regard}: cutting at its knots, cutting an
 * anchor, being stared at by one of its eyes, or just being out here long enough) draws a volley of Blight spikes,
 * shed from one of its taken arms in the sky over the dome ({@link #origin}) and arcing up over the roof and down on them
 * ({@link #arc}; Jams, 2026-10-18: "curve over the dome rather than being shot through it"). Each spike's landing is marked a moment
 * before it comes down; it strikes like a falling pillar and stays driven into the debris, a thorned shaft pointing
 * back up at the arm that threw it ({@link #embed}). An arm whose anchors are all cut throws no more.
 *
 * <p>Its numbers and shapes are pure, here, so the server, the renderer and the offline preview agree.
 */
public final class Reach {
    private Reach() {}

    // ---- regard: what draws a volley -----------------------------------------------------------------------------------

    /** A volley comes for a player whose regard reaches 1. */
    public static final double REGARD_FULL = 1;
    /** Breaking one of its knots (a knot's breaker, and anyone close), cutting an anchor (everyone near it). */
    public static final double REGARD_KNOT = 0.45, REGARD_CUT = 1;
    /** An eye's stare held to the end marks a player outright. */
    public static final double REGARD_STARE = 1;
    /** Just being out here, away from the wall: a volley every few minutes for anyone who lingers. */
    public static final double REGARD_PER_SECOND = 1.0 / 240;
    /** Close to the gallery it doesn't bother; a player is noticed only this far out from the wall's foot. */
    public static final double QUIET_NEAR_WALL = 48;
    /** After a volley, a player has this long (ticks) before the next can come for them. */
    public static final int COOLDOWN = 600;

    /** A player's regard after {@code seconds} out here, from {@code now}, never far over a volley's worth. */
    public static double regard(double now, double seconds, double add) {
        return Math.max(0, Math.min(REGARD_FULL + 0.5, now + seconds * REGARD_PER_SECOND + add));
    }

    // ---- Blight spikes ----------------------------------------------------------------------------------------------

    /** Spikes in a volley, ticks between them, and how long the first landing is marked before the first is thrown. */
    public static final int VOLLEY = 4, VOLLEY_GAP = 8, WARN = 30;
    /** A spike's speed (blocks a tick) once it is down under the world's roof. */
    public static final double SPIKE_SPEED = 3.4;
    /** Each spike after the first lands this far off its mark at most; the first goes where they are headed. */
    public static final double SPIKE_SPREAD = 4.5;
    /** Its strike: who is this close to where it lands is hurt this much and thrown. */
    public static final double SPIKE_HIT_R = 2.6, SPIKE_THROW = 1.0;
    public static final float SPIKE_DAMAGE = 10f;
    /** A spike left standing is this long out of the ground and goes this deep into it. */
    public static final int SPIKE_LEN = 9, SPIKE_DEPTH = 2;
    /** Touching a spike's thorned tip hurts. */
    public static final float THORN_DAMAGE = 3f;

    /** The dome's units to the overworld's blocks (the sky's numbers), and its body's height and arms' spread, in those units. */
    static final double SKY_WALL = 15000, BODY_Y = 13500, HUB_OUT = 6500, HUB_DOWN = 1500;

    /**
     * Where arm {@code arm}'s spikes come from, out here: over the tear's middle ({@code tearX, tearZ}, overworld blocks,
     * in a dome {@code domeRadius} across), out along the arm's hub; arm -1 is the body itself. The dark between draws the
     * dish at {@code BeyondMap.DOME / SKY_WALL} of the sky's size, its rim on the wall's top.
     */
    public static double[] origin(double tearX, double tearZ, int domeRadius, int arm) {
        double k = BeyondMap.DOME / SKY_WALL;
        double cx = tearX * BeyondMap.DOME / Math.max(1, domeRadius), cz = tearZ * BeyondMap.DOME / Math.max(1, domeRadius);
        double yoff = BeyondMap.WALL_TOP + 1 - 2400 * k;
        if (arm < 0) return new double[] {cx, BODY_Y * k + yoff, cz};
        double a = arm * Math.PI / 3 + Math.PI / 6;
        return new double[] {cx + Math.cos(a) * HUB_OUT * k, (BODY_Y - HUB_DOWN) * k + yoff, cz + Math.sin(a) * HUB_OUT * k};
    }

    // ---- a spike's flight: up off its arm, over the dome, down on its mark ----------------------------------------------

    /** The dome's crown and rim, in the sky's units (as {@code DomeTear}): the roof a spike's arc must clear. */
    static final double SKY_CROWN = 5200, SKY_RIM = 2400;
    /** How far over its arm a spike's arc is pulled (blocks out here), and how far past its mark it leans in from (of its drop). */
    public static final double ARC_LIFT = 900, ARC_LEAN = 0.3;
    /** A spike flies this fast high in the sky (blocks a tick), slowing to {@link #SPIKE_SPEED} over this far above the world's roof. */
    public static final double SKY_SPEED = 60, SLOW_OVER = 400;

    /** The dome's roof out here, {@code r} blocks from its middle (0, 0): its paraboloid in the sky's numbers, shrunk. */
    public static double roofY(double r) {
        double k = BeyondMap.DOME / SKY_WALL, d = r / k;
        double curve = SKY_WALL * SKY_WALL / (2 * (SKY_CROWN - SKY_RIM));
        return (SKY_CROWN - d * d / (2 * curve)) * k + BeyondMap.WALL_TOP + 1 - SKY_RIM * k;
    }

    /**
     * What pulls a spike's arc thrown from {@code from} at {@code to}: high over its arm, and over its mark, a little out
     * from the dome, so it goes up off the arm, over the roof, and comes down on the mark leaning in from the dark.
     */
    public static double[] pull(double[] from, double[] to) {
        double y = Math.max(from[1], to[1]) + ARC_LIFT, l = Math.hypot(to[0], to[2]);
        double lean = (y - to[1]) * ARC_LEAN / Math.max(1e-6, l);
        return new double[] {to[0] + to[0] * lean, y, to[2] + to[2] * lean};
    }

    /** The point {@code t} (0 to 1) along the arc from {@code a}, pulled by {@code c}, to {@code b}. */
    public static double[] arc(double[] a, double[] c, double[] b, double t) {
        double u = 1 - t;
        return new double[] {u * u * a[0] + 2 * u * t * c[0] + t * t * b[0], u * u * a[1] + 2 * u * t * c[1] + t * t * b[1], u * u * a[2] + 2 * u * t * c[2] + t * t * b[2]};
    }

    /** The arc's way at {@code t} (not unit: its length is how fast {@code t} runs along it). */
    public static double[] heading(double[] a, double[] c, double[] b, double t) {
        double u = 1 - t;
        return new double[] {2 * u * (c[0] - a[0]) + 2 * t * (b[0] - c[0]), 2 * u * (c[1] - a[1]) + 2 * t * (b[1] - c[1]), 2 * u * (c[2] - a[2]) + 2 * t * (b[2] - c[2])};
    }

    /** Where along its arc ({@code t}) a spike comes down under the world's roof, and is a thing in the world from there on. */
    public static double under(double[] a, double[] c, double[] b, int roof) {
        double den = a[1] - 2 * c[1] + b[1];
        double lo = den == 0 ? 0 : Math.max(0, Math.min(1, (a[1] - c[1]) / den)), hi = 1, y = roof - 4;
        if (arc(a, c, b, lo)[1] <= y) return lo;
        for (int i = 0; i < 48; i++) {
            double mid = (lo + hi) / 2;
            if (arc(a, c, b, mid)[1] > y) lo = mid;
            else hi = mid;
        }
        return hi;
    }

    /** Where a spike at {@code t} on its arc is a tick later: fast up in the sky, slowing as it comes down to the world. */
    public static double step(double[] a, double[] c, double[] b, double t, int roof) {
        double y = arc(a, c, b, t)[1];
        double v = SPIKE_SPEED + (SKY_SPEED - SPIKE_SPEED) * Math.max(0, Math.min(1, (y - roof) / SLOW_OVER));
        double[] h = heading(a, c, b, t);
        return Math.min(1, t + v / Math.max(1e-6, Math.sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2])));
    }

    /** Ticks a spike takes from its arm to its mark. */
    public static int flight(double[] a, double[] c, double[] b, int roof) {
        int n = 0;
        for (double t = 0; t < 1 && n < 1000; n++) t = step(a, c, b, t, roof);
        return n;
    }

    /** Where spike {@code k} of a volley lands: the first where its mark is headed, the rest round it ({@code seed} fixes them). */
    public static double[] landing(double[] at, double[] heading, int k, long seed) {
        if (k == 0) return new double[] {at[0] + heading[0], at[1], at[2] + heading[2]};
        double a = BeyondPlan.hash(seed, k, 1) * 2 * Math.PI, r = SPIKE_SPREAD * (0.4 + 0.6 * BeyondPlan.hash(seed, k, 2));
        return new double[] {at[0] + heading[0] + Math.cos(a) * r, at[1], at[2] + heading[2] + Math.sin(a) * r};
    }

    /** One block of a spike left standing: its place, and what it is (0 its chitin, 1 its lit seam, 2 its thorned tip). */
    public record Part(int x, int y, int z, int kind) {}

    /**
     * The blocks of a spike driven in at {@code at} along {@code dir} (the way it was flying, unit): {@link #SPIKE_DEPTH}
     * into the ground, {@link #SPIKE_LEN} standing out of it back up the line, thick at the ground and narrowing to its
     * tip. The lit seam runs up its middle.
     */
    public static List<Part> embed(double[] at, double[] dir) {
        java.util.Map<Long, Part> parts = new java.util.LinkedHashMap<>();
        double[] d = norm(dir);
        for (double t = -SPIKE_DEPTH; t <= SPIKE_LEN; t += 0.35) {
            double[] c = {at[0] - d[0] * t, at[1] - d[1] * t, at[2] - d[2] * t};
            double u = Math.max(0, t) / SPIKE_LEN, r = 1.8 * (1 - u) + 0.3;
            boolean tip = t > SPIKE_LEN - 1.4;
            int ri = (int) Math.ceil(r);
            for (int x = -ri; x <= ri; x++)
                for (int y = -ri; y <= ri; y++)
                    for (int z = -ri; z <= ri; z++) {
                        int bx = (int) Math.floor(c[0]) + x, by = (int) Math.floor(c[1]) + y, bz = (int) Math.floor(c[2]) + z;
                        // the block's distance from the line
                        double px = bx + 0.5 - c[0], py = by + 0.5 - c[1], pz = bz + 0.5 - c[2];
                        double along = px * d[0] + py * d[1] + pz * d[2];
                        double qx = px - along * d[0], qy = py - along * d[1], qz = pz - along * d[2];
                        double off = Math.sqrt(qx * qx + qy * qy + qz * qz);
                        if (off > r || Math.abs(along) > 0.6) continue;
                        int kind = tip ? 2 : off < 0.5 && t > 0 ? 1 : 0;
                        long key = ((long) bx & 0x3FFFFFF) << 38 | ((long) bz & 0x3FFFFFF) << 12 | (by & 0xFFF);
                        Part was = parts.get(key);
                        if (was == null || kind > was.kind() && !(was.kind() == 1 && kind == 2)) parts.put(key, new Part(bx, by, bz, kind));
                    }
        }
        return new ArrayList<>(parts.values());
    }

    /** How a spike in flight looks, along +z (its tip at the front, z 0), a trail of the Blight's light behind it. */
    public static List<Box> spike(double beat) {
        List<Box> out = new ArrayList<>();
        double[][] ring = {{0, 0, 0}, {0, 0, -1.2}, {0, 0, -3.2}, {0, 0, -5.6}};
        double[] r = {0.12, 0.42, 0.62, 0.5};
        for (int i = 0; i + 1 < ring.length; i++) out.add(seg(ring[i + 1], ring[i], r[i + 1], i == 0 ? Mat.EDGE : Mat.CHITIN));
        out.add(seg(new double[] {0, 0, -5.4}, new double[] {0, 0, -0.9}, 0.18 + 0.06 * beat, Mat.LIT));
        // barbs back along it
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2 + 0.4;
            double[] base = {Math.cos(a) * 0.5, Math.sin(a) * 0.5, -3.6};
            out.add(seg(base, new double[] {Math.cos(a) * 1.1, Math.sin(a) * 1.1, -4.9}, 0.12, Mat.EDGE));
        }
        // the light it drags down out of the sky
        for (int k = 0; k < 5; k++) out.add(seg(new double[] {0, 0, -6 - k * 7}, new double[] {0, 0, -6 - (k + 1) * 7}, 0.22 * (1 - k * 0.18), Mat.LIT));
        return out;
    }

    /** What a box of it is: the Blight's chitin, its plates' edges, the Archivist's own gold, the Blight's lit seams, an eye's parts. */
    public enum Mat { CHITIN, EDGE, GOLD, LIT, SCLERA, IRIS, PUPIL }

    /** A box: its middle, its three unit axes, half its size along each. */
    public record Box(double[] c, double[] ax, double[] ay, double[] az, double hx, double hy, double hz, Mat mat) {}

    // ---- the eyes it sends --------------------------------------------------------------------------------------------

    /**
     * Its eyes drift out of the dark to find players for it: at most this many round a player, one turning up each second
     * with this chance (only away from the wall). One that holds a player in its stare this long marks them.
     */
    public static final int EYES_PER_PLAYER = 2, STARE_TICKS = 100;
    public static final double EYE_CHANCE = 1.0 / 45;
    /** It sees this far, keeps between these distances from whoever it watches, and turns up this far off. */
    public static final double EYE_SIGHT = 28, EYE_NEAR = 6, EYE_FAR = 13, EYE_ARRIVE = 18;
    /** A stare broken off (line of sight lost, or hurt) drains back this fast (stare ticks a tick). */
    public static final int STARE_DRAIN = 3;

    /** How close an eye wants to hover to whoever it watches at {@code t} ticks: it swings in and out, so it can be struck. */
    public static double eyeDistance(double t, long seed) {
        double w = 0.5 + 0.5 * Math.sin(t * 0.035 + (seed & 63));
        return EYE_NEAR + (EYE_FAR - EYE_NEAR) * w;
    }

    // ---- how an eye looks ----------------------------------------------------------------------------------------------

    /**
     * An eye of the Witness at a point of its ball, {@code n} the unit way out from its middle in its own frame (looking
     * along +z): its lids (chitin) cover top and bottom, opening as it stares and shut by a {@code blink} (0 to 1); then the
     * pupil, the iris, and the white. {@code stare}: 0 to 1 how far through a stare it is (the pupil narrows).
     */
    public static Mat eyeAt(double[] n, double stare, double blink) {
        double lid = 0.42 - 0.22 * stare;
        double shut = lid + (1.05 - lid) * blink;
        // the lids meet along the eye's middle as they close: above |y| > 1 - shut they cover
        if (n[2] < 0.15 || Math.abs(n[1]) > 1 - shut) return Mat.CHITIN;
        double ax = Math.sqrt(n[0] * n[0] + n[1] * n[1]);
        double pupil = 0.2 - 0.1 * stare;
        // a slit pupil, taller than wide
        if (Math.abs(n[0]) < pupil * 0.4 && Math.abs(n[1]) < pupil * 1.8 && n[2] > 0) return Mat.PUPIL;
        if (ax < 0.44) return Mat.IRIS;
        if (ax < 0.5) return Mat.EDGE;
        return Mat.SCLERA;
    }

    // ---- small maths ---------------------------------------------------------------------------------------------------

    public static Box box(double x, double y, double z, double hx, double hy, double hz, Mat m) {
        return new Box(new double[] {x, y, z}, new double[] {1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, hx, hy, hz, m);
    }

    /** A limb from {@code a} to {@code b}, {@code r} thick. */
    public static Box seg(double[] a, double[] b, double r, Mat m) {
        double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        double[] az = len < 1e-6 ? new double[] {0, 1, 0} : scale(d, 1 / len);
        double[] up = Math.abs(az[1]) > 0.95 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] ax = norm(cross(up, az));
        double[] ay = cross(az, ax);
        return new Box(new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2}, ax, ay, az, r, r, len / 2, m);
    }

    /** {@code v} turned by {@code a} radians about the unit axis {@code k}. */
    static double[] rot(double[] v, double[] k, double a) {
        double c = Math.cos(a), s = Math.sin(a), dot = v[0] * k[0] + v[1] * k[1] + v[2] * k[2];
        double[] kv = cross(k, v);
        return new double[] {v[0] * c + kv[0] * s + k[0] * dot * (1 - c), v[1] * c + kv[1] * s + k[1] * dot * (1 - c),
                v[2] * c + kv[2] * s + k[2] * dot * (1 - c)};
    }

    static double[] lerp(double[] a, double[] b, double t) {
        return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static double[] scale(double[] a, double k) {
        return new double[] {a[0] * k, a[1] * k, a[2] * k};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-9 ? a : scale(a, 1 / l);
    }
}
