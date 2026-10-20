package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartArena;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The Heart's fight's own visual cues, server side (blight/archivist-inside-design.md P6A; ids from
 * {@link InsideCues#HEART_CUES}, thirty of them), sent through {@link InsideCues#near} and drawn by
 * client.archivist.inside.HeartVfx: the moving room's tells and grinding, every attack's mark on the floor before it
 * lands, the weak points, the form changes, the finale. Nothing here changes play.
 */
public final class HeartCues {
    private HeartCues() {}

    static final int BASE = InsideCues.HEART_CUES;
    /** The room: a plate's tell (c the plate, a its look: {@link #SINKS}...), its grinding (c, a its height), a heave that throws people up. */
    public static final int PLATE_TELL = BASE, PLATE_GRIND = BASE + 1, PLATE_HEAVE = BASE + 2;
    /** The pupil's tell (lens cracking), its opening (a the pit's radius), the Blight washing in its pit (a radius). */
    public static final int PUPIL_TELL = BASE + 3, PUPIL_OPEN = BASE + 4, PIT_WASH = BASE + 5;
    /** A ram's tell (c the ram, a how far out it will go), and its blow (at its face). */
    public static final int RAM_TELL = BASE + 6, RAM_STRIKE = BASE + 7;
    /** Marks on the floor before a blow: a charge's line, a slam's ring (a radius, b how far through its wind-up), a leap's landing, a lash's ring, a throw's landing. */
    public static final int CHARGE_LINE = BASE + 8, SLAM_TELL = BASE + 9, LEAP_TELL = BASE + 10, LASH_TELL = BASE + 11, THROW_TELL = BASE + 12;
    /** A thrown slab's trail and its shatter; the lash's whip going round (a radius). */
    public static final int SLAB_TRAIL = BASE + 13, SLAB_SHATTER = BASE + 14, LASH = BASE + 15;
    /** The caged stare: its eye fixing (b how far through), its beam from the eye to its spot on the floor. */
    public static final int STARE_UP = BASE + 16, STARE_BEAM = BASE + 17;
    /** Weak points: a hit on its open eye, a lance's lingering scar, a ledge battery humming near full (a its level). */
    public static final int EYE_HIT = BASE + 18, LANCE_SCAR = BASE + 19, LEDGE_HUM = BASE + 20;
    /** Form changes: a cage bar snapping, the root tearing, its drag to the pupil, the finale (more: the six lances). */
    public static final int BAR_SNAP = BASE + 21, ROOT_TEAR = BASE + 22, DRAG = BASE + 23, FINALE = BASE + 24;
    /** A cut tendril's stump thrashing; a camera shake for everyone near (a power, b range). */
    public static final int THRASH = BASE + 25, SHAKE = BASE + 26;

    /** Its chamber is big: its cues carry across it. */
    static final double SEE = 140;

    private static Vec3 floor(double[] xz) {
        return new Vec3(xz[0], RingPlan.FLOOR + 1, xz[1]);
    }

    /** Plate tells' looks: sinking, rising against you (the Blight's violet), rising as cover (the Font's gold). */
    public static final int SINKS = 0, RISES = 1, COVERS = 2;

    public static void plateTell(ServerLevel level, int plate, int look) {
        InsideCues.near(level, PLATE_TELL, floor(HeartArena.middle(plate)), SEE, look, 0, plate);
    }

    public static void plateGrind(ServerLevel level, int plate, int height) {
        InsideCues.near(level, PLATE_GRIND, floor(HeartArena.middle(plate)), SEE, height, 0, plate);
    }

    public static void plateHeave(ServerLevel level, int plate) {
        InsideCues.near(level, PLATE_HEAVE, floor(HeartArena.middle(plate)), SEE, 0, 0, plate);
    }

    public static void pupilTell(ServerLevel level, float k) {
        InsideCues.near(level, PUPIL_TELL, centre(), SEE, k, 0, 0);
    }

    public static void pupilOpen(ServerLevel level, int radius, boolean opening) {
        InsideCues.near(level, PUPIL_OPEN, centre(), SEE, radius, 0, opening ? 1 : 0);
    }

    public static void pitWash(ServerLevel level, int radius) {
        InsideCues.near(level, PIT_WASH, centre().add(0, -HeartArena.PIT_DEEP, 0), SEE, radius, 0, 0);
    }

    public static void ramTell(ServerLevel level, int ram, int out, float k) {
        InsideCues.near(level, RAM_TELL, floor(HeartArena.ramFace(ram, 0)), SEE, out, k, ram);
    }

    public static void ramStrike(ServerLevel level, int ram, int out) {
        InsideCues.near(level, RAM_STRIKE, floor(HeartArena.ramFace(ram, out)), SEE, out, 0, ram);
    }

    public static void chargeLine(ServerLevel level, Vec3 from, Vec3 to, float k) {
        InsideCues.near(level, CHARGE_LINE, from, SEE, k, 0, 0, to);
    }

    public static void slamTell(ServerLevel level, Vec3 at, double radius, float k) {
        InsideCues.near(level, SLAM_TELL, at, SEE, (float) radius, k, 0);
    }

    public static void leapTell(ServerLevel level, Vec3 at, float k) {
        InsideCues.near(level, LEAP_TELL, at, SEE, (float) com.jams.relicforge.core.archivist.inside.heart.HeartMoves.LEDGE_SWIPE_R, k, 0);
    }

    public static void lashTell(ServerLevel level, Vec3 at, double radius, float k) {
        InsideCues.near(level, LASH_TELL, at, SEE, (float) radius, k, 0);
    }

    public static void throwTell(ServerLevel level, Vec3 at, double radius, float k) {
        InsideCues.near(level, THROW_TELL, at, SEE, (float) radius, k, 0);
    }

    public static void slabTrail(ServerLevel level, Vec3 at) {
        InsideCues.near(level, SLAB_TRAIL, at, SEE, 0, 0, 0);
    }

    public static void slabShatter(ServerLevel level, Vec3 at, double radius) {
        InsideCues.near(level, SLAB_SHATTER, at, SEE, (float) radius, 0, 0);
    }

    public static void lash(ServerLevel level, Vec3 at, double radius) {
        InsideCues.near(level, LASH, at, SEE, (float) radius, 0, 0);
    }

    public static void stareUp(ServerLevel level, Vec3 eye, float k) {
        InsideCues.near(level, STARE_UP, eye, SEE, 0, k, 0);
    }

    public static void stareBeam(ServerLevel level, Vec3 eye, Vec3 spot) {
        InsideCues.near(level, STARE_BEAM, eye, SEE, 0, 0, 0, spot);
    }

    public static void eyeHit(ServerLevel level, Vec3 eye, boolean pit) {
        InsideCues.near(level, EYE_HIT, eye, SEE, 0, 0, pit ? 1 : 0);
    }

    public static void lanceScar(ServerLevel level, Vec3 from, Vec3 to) {
        InsideCues.near(level, LANCE_SCAR, from, SEE, 0, 0, 0, to);
    }

    public static void ledgeHum(ServerLevel level, int rib, int charge) {
        double[] c = HeartPlan.cell(rib);
        InsideCues.near(level, LEDGE_HUM, new Vec3(c[0], HeartPlan.LEDGE_STAND + 4, c[1]), SEE, charge, 0, rib);
    }

    /** A bar of the cage snaps at {@code at}; {@code state} the block it was (its chips fly). */
    public static void barSnap(ServerLevel level, Vec3 at, int state) {
        InsideCues.near(level, BAR_SNAP, at, SEE, 0, 0, state);
    }

    public static void rootTear(ServerLevel level, Vec3 at) {
        InsideCues.near(level, ROOT_TEAR, at, SEE, 0, 0, 0);
    }

    public static void drag(ServerLevel level, Vec3 at, Vec3 toward) {
        InsideCues.near(level, DRAG, at, SEE, 0, 0, 0, toward);
    }

    public static void finale(ServerLevel level, Vec3 c, Vec3[] lances) {
        InsideCues.near(level, FINALE, c, SEE, 0, 0, 0, lances);
    }

    public static void thrash(ServerLevel level, Vec3 at) {
        InsideCues.near(level, THRASH, at, SEE, 0, 0, 0);
    }

    /** Everyone within {@code range} of {@code at} feels it: a shake of {@code power} (0..1), falling off with distance. */
    public static void shake(ServerLevel level, Vec3 at, float power, double range) {
        InsideCues.near(level, SHAKE, at, range, power, (float) range, 0);
    }

    static Vec3 centre() {
        return new Vec3(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
    }
}
