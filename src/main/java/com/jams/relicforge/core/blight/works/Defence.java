package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.core.blight.works.Tender.add;
import static com.jams.relicforge.core.blight.works.Tender.box;
import static com.jams.relicforge.core.blight.works.Tender.mul;
import static com.jams.relicforge.core.blight.works.Tender.plate;
import static com.jams.relicforge.core.blight.works.Tender.v;

/**
 * A Hive's defences (rf214; part 4, the Works, step 4; project file blight/blight-works-design.md section 7, Jams's
 * answers 40A to 43A): the numbers every one of them keeps, and the bodies of the ones that move. Each has a fixed tell
 * and a fixed answer; strain adds damage, count and health, never a shorter tell than the floor here. They fire only at
 * players the Hive has noticed, in its territory; a Crown that sees you, or a mark a Lancet or a sentry left on you,
 * makes them lead their shots.
 */
public final class Defence {
    private Defence() {}

    // --- the lens turret: locks on, an aiming line brightening for a second, then a beam ---------------------------

    /** How far a turret sees (blocks). */
    public static final int TURRET_RANGE = 40;
    /** The charge: from locking on to the beam (ticks); the tell, never shorter. */
    public static final int TURRET_CHARGE = 24;
    /** The aim holds still this long before the beam (ticks): the moment to step out of its line. */
    public static final int TURRET_HOLD = 8;
    /** Between one beam and the next lock (ticks). */
    public static final int TURRET_REST = 50;
    /** The beam's flash (ticks), drawn after it fires. */
    public static final int TURRET_FLASH = 6;

    public static float turretDamage(int strain) {
        return (float) Math.min(14, 5 + Math.max(0, strain) / 12.0);
    }

    // --- the mortar: a shard lobbed in an arc, a ring of light where it lands -------------------------------------

    /** How often a mortar lobs a shard (ticks), and how far it reaches (blocks, level). */
    public static final int MORTAR_EVERY = 110, MORTAR_RANGE = 44;
    /** The shard's flight (ticks): the ring is on the ground all this time. */
    public static final int MORTAR_FLIGHT = 44;
    /** The burst's radius. */
    public static final double MORTAR_RING = 2.6;

    public static float mortarDamage(int strain) {
        return (float) Math.min(16, 6 + Math.max(0, strain) / 10.0);
    }

    /** Where a shard is at {@code t} (0 to 1) of its flight from {@code a} to {@code b}: a lob, its top well over both. */
    public static double[] arc(double[] a, double[] b, double t) {
        double rise = 6 + 0.25 * Math.hypot(b[0] - a[0], b[2] - a[2]) + Math.max(0, b[1] - a[1]);
        return v(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t + 4 * rise * t * (1 - t), a[2] + (b[2] - a[2]) * t);
    }

    // --- the thorn field -----------------------------------------------------------------------------------------

    /** A thorn cell flares this long before it spikes (ticks), stays spiked this long, then rests this long. */
    public static final int THORN_FLARE = 14, THORN_SPIKED = 16, THORN_REST = 30;

    public static float thornDamage(int strain) {
        return (float) Math.min(10, 4 + Math.max(0, strain) / 15.0);
    }

    // --- the tether post -----------------------------------------------------------------------------------------

    /** How near a tether post must be to cast at you (blocks); its spin-up (ticks); its rest after. */
    public static final int TETHER_RANGE = 12, TETHER_SPIN = 30, TETHER_REST = 160;

    /** How long a filament holds you (ticks): three seconds, a little longer for a strong Hive. */
    public static int tetherHold(int strain) {
        return Math.min(100, 60 + Math.max(0, strain) / 5);
    }

    // --- sentries --------------------------------------------------------------------------------------------------

    /** A port prints a sentry this long after its last went (ticks), while the Hive has noticed someone. */
    public static final int SENTRY_EVERY = 400;
    /** A sentry's zap: this often (ticks), from this far (blocks). */
    public static final int SENTRY_ZAP_EVERY = 40, SENTRY_REACH = 18;

    public static float sentryHealth(int strain) {
        return (float) Math.min(24, 8 + Math.max(0, strain) / 10.0);
    }

    public static float sentryDamage(int strain) {
        return (float) Math.min(5, 2 + Math.max(0, strain) / 40.0);
    }

    // --- the Pulse -------------------------------------------------------------------------------------------------

    /** The Pulse comes on every 8th beat while the Hive has noticed someone; the counts up to it are the last three. */
    public static final int PULSE_BEATS = 8, PULSE_COUNTS = 3;
    /** How fast the ring runs out (blocks a tick) and how far beyond the apron it goes. */
    public static final double PULSE_SPEED = 1.1;
    public static final int PULSE_BEYOND = 22;
    /** How far off the ground you must be (blocks) for the ring to pass under you. */
    public static final double PULSE_JUMP = 0.4;

    public static float pulseDamage(int strain) {
        return (float) Math.min(12, 4 + Math.max(0, strain) / 12.0);
    }

    /** Where in its count of eight the Pulse is at a beat (0 is the Pulse, 5 to 7 the counts up to it). */
    public static int pulseCount(long beat) {
        return (int) Math.floorMod(beat, PULSE_BEATS);
    }

    /** Whether a beat is one of the counts up to the Pulse (the Apex brightens, the heartbeat sounds). */
    public static boolean counting(long beat) {
        return pulseCount(beat) >= PULSE_BEATS - PULSE_COUNTS;
    }

    // --- the Static ------------------------------------------------------------------------------------------------

    /** How far the Crown's Static reaches (blocks), and how long one look leaves it on you (ticks). */
    public static final int STATIC_REACH = 48, STATIC_HOLD = 50;

    /** Leading a shot: where something at {@code at} moving {@code vel} a tick will be in {@code ticks}. */
    public static double[] lead(double[] at, double[] vel, int ticks) {
        // Its fall is left out: a player in the air lands, and a lead along it overshoots into the ground.
        return v(at[0] + vel[0] * ticks, at[1] + Math.max(0, vel[1]) * ticks * 0.5, at[2] + vel[2] * ticks);
    }

    // --- bodies ----------------------------------------------------------------------------------------------------

    /**
     * A sentry: a lit core in two rings, the outer turning on its own and the inner tilting toward what it watches
     * ({@code look}, 0 idle to 1 locked on), the core swelling on the beat. About two thirds of a block across, centred
     * on the origin.
     */
    public static List<Tender.Box> sentry(double spin, double look, double beat) {
        List<Tender.Box> out = new ArrayList<>();
        double pulse = 1 + 0.2 * Math.max(0, Math.cos(beat * 2 * Math.PI));
        out.add(box(v(0, 0, 0), spin * 0.5, 0.09 * pulse, 0.09 * pulse, 0.09 * pulse, Tender.Mat.LIT));
        // Six caps round the core (a hex shell, open between).
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + spin * 0.5;
            double[] d = v(Math.cos(a), 0, Math.sin(a));
            out.add(box(mul(d, 0.12), -a, 0.02, 0.07, 0.04, i % 2 == 0 ? Tender.Mat.DARK : Tender.Mat.MID));
        }
        ring(out, 0.3, spin, 0, Tender.Mat.DARK, 8);
        // The inner ring stands up, turning to face its target as it locks on.
        ring(out, 0.21, -spin * 1.6, Math.PI / 2 * (0.25 + 0.75 * look), Tender.Mat.MID, 6);
        return out;
    }

    /** A ring of {@code k} plates of radius r in the xz plane, turned by spin about y, tipped by tilt about x; a lit seam on each. */
    private static void ring(List<Tender.Box> out, double r, double spin, double tilt, Tender.Mat m, int k) {
        double ct = Math.cos(tilt), st = Math.sin(tilt);
        for (int i = 0; i < k; i++) {
            double a0 = spin + i * 2 * Math.PI / k, a1 = spin + (i + 1) * 2 * Math.PI / k;
            double[] p0 = tip(Math.cos(a0) * r, Math.sin(a0) * r, ct, st), p1 = tip(Math.cos(a1) * r, Math.sin(a1) * r, ct, st);
            plate(out, p0, p1, 0.06, 0.03, m);
            if (i % 2 == 0) plate(out, Tender.lerp(p0, p1, 0.2), Tender.lerp(p0, p1, 0.8), 0.015, 0.04, Tender.Mat.LIT);
        }
    }

    private static double[] tip(double x, double z, double ct, double st) {
        return v(x, -z * st, z * ct);
    }

    /**
     * A turret's head (it turns on its base, drawn by the block): a cradle on a yoke, the lens in it along +z, tilted
     * by {@code pitch} (up is positive) about its trunnions; {@code charge} 0 to 1 opens the cradle's petals back.
     * Centred on its trunnions.
     */
    public static List<Tender.Box> turretHead(double pitch, double charge) {
        List<Tender.Box> out = new ArrayList<>();
        // The yoke (turns with the head, not with the pitch).
        out.add(box(v(-0.3, 0, 0), 0, 0.035, 0.16, 0.08, Tender.Mat.MID));
        out.add(box(v(0.3, 0, 0), 0, 0.035, 0.16, 0.08, Tender.Mat.MID));
        out.add(box(v(0, -0.17, 0), 0, 0.3, 0.03, 0.09, Tender.Mat.DARK));
        // The cradle and lens, pitched.
        double c = Math.cos(pitch), s = Math.sin(pitch);
        java.util.function.UnaryOperator<double[]> pt = q -> v(q[0], q[1] * c + q[2] * s, -q[1] * s + q[2] * c);
        out.add(turned(box(v(0, 0, 0), 0, 0.2, 0.2, 0.17, Tender.Mat.DARK), pt));
        out.add(turned(box(v(0, 0, 0.18), 0, 0.09, 0.09, 0.12, Tender.Mat.LIT), pt));
        out.add(turned(box(v(0, 0, -0.2), 0, 0.12, 0.12, 0.05, Tender.Mat.MID), pt));
        // Four petals round the lens, swinging back as it charges.
        double open = 0.2 + 0.9 * charge;
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4;
            double[] rim = v(Math.cos(a) * 0.14, Math.sin(a) * 0.14, 0.2);
            double[] end = add(rim, v(Math.cos(a) * 0.18 * Math.sin(open), Math.sin(a) * 0.18 * Math.sin(open), 0.18 * Math.cos(open)));
            List<Tender.Box> petal = new ArrayList<>();
            plate(petal, rim, end, 0.07, 0.025, i % 2 == 0 ? Tender.Mat.MID : Tender.Mat.LIGHT);
            for (Tender.Box b : petal) out.add(turned(b, pt));
        }
        out.add(turned(box(v(0, 0.21, 0.0), 0, 0.05, 0.015, 0.12, Tender.Mat.NACRE), pt));
        return out;
    }

    /** A box turned whole by a linear map. */
    private static Tender.Box turned(Tender.Box b, java.util.function.UnaryOperator<double[]> m) {
        return new Tender.Box(m.apply(b.c()), m.apply(b.ax()), m.apply(b.ay()), m.apply(b.az()), b.hx(), b.hy(), b.hz(), b.mat());
    }

    /** A mortar's shard: a lit crystal in three dark splints, spinning as it flies (about half a block long). */
    public static List<Tender.Box> shard(double spin) {
        List<Tender.Box> out = new ArrayList<>();
        out.add(new Tender.Box(v(0, 0, 0), v(Math.cos(spin), 0, -Math.sin(spin)), v(0, 1, 0), v(Math.sin(spin), 0, Math.cos(spin)),
                0.08, 0.24, 0.08, Tender.Mat.LIT));
        for (int i = 0; i < 3; i++) {
            double a = spin + i * 2 * Math.PI / 3;
            double[] d = v(Math.cos(a) * 0.1, 0, Math.sin(a) * 0.1);
            plate(out, add(d, v(0, -0.2, 0)), add(mul(d, 1.4), v(0, 0.12, 0)), 0.05, 0.02, Tender.Mat.DARK);
        }
        return out;
    }
}
