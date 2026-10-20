package com.jams.relicforge.core.archivist.inside;

import static com.jams.relicforge.core.archivist.inside.Bands.HEART_R;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_X;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_Z;

/**
 * The Heart's chamber as a working room (blight/archivist-inside-design.md P1A, P2A), pure: what moves in it and where it
 * stands. The iris floor's three rings of plate are cut into {@link #PLATES} plates (twelve sectors a ring, the fixed seams
 * between them), each of which rises (cover, high ground) or sinks (a trench) a block at a time after a tell; the pupil
 * opens into a stepped pit over the eye's dark; and between each pair of ribs a ram of plate thrusts into the hall on the
 * beat. {@link HeartPlan} draws the room from this ({@link HeartPlan.View}); the server ({@code archivist.inside.HeartRoom})
 * ticks it, redraws what moved and moves whoever stands on it.
 */
public final class HeartArena {
    // ---- the plates ---------------------------------------------------------------------------------------------------

    /** Rings of plates out from the pupil, sectors per ring (two per rib), plates in all. */
    public static final int RINGS = 3, SECTORS = 12, PLATES = RINGS * SECTORS;
    /** Each ring's plates span whole-block radii [IN, OUT] (the iris's fixed seams at 24, 36 and 48 between them). */
    public static final int[] RING_IN = {15, 25, 37}, RING_OUT = {23, 35, 47};
    /** How high a plate rises (cover), how deep it sinks (a trench). */
    public static final int RISE = 4, SINK = -3;
    /** A tell before a plate moves (ticks), and how many ticks each block of its travel takes: grinding, and heaving. */
    public static final int TELL = 30, GRIND = 4, HEAVE = 1;
    /** A plate within this far of a sector's edge (blocks along the arc) is the seam between two plates (fixed). */
    public static final double SEAM = 0.6;

    // ---- the pupil ----------------------------------------------------------------------------------------------------

    /** The pupil open: its pit's radius, how deep it goes at most, the least it opens to (the glass sliding back from it). */
    public static final int PUPIL_OPEN = 20, PIT_DEEP = 6, PUPIL_FROM = 4;
    /** Its tell, and ticks per block of radius as it opens and as it shuts. */
    public static final int PUPIL_TELL = 40, PUPIL_STEP = 2, PUPIL_SHUT_STEP = 3;

    // ---- the rams -----------------------------------------------------------------------------------------------------

    /** Rams round the wall (one between each pair of ribs), half their width (blocks), their height over the floor. */
    public static final int RAMS = HeartPlan.RIBS, RAM_HALF = 4, RAM_H = 6;
    /** How far a thrust carries it, the furthest it ever stands out, how far further each last-stand step pushes it. */
    public static final int THRUST = 6, RAM_MAX = 24, RAM_STEP = 6;
    /** A thrust: its tell (a beat), held out, ticks per block back. It goes out a block a tick. */
    public static final int RAM_TELL = 30, RAM_HOLD = 10, RAM_BACK = 3;

    // ---- state --------------------------------------------------------------------------------------------------------

    /** Each plate's height now and where it's going, ticks of tell left, ticks to stay once there (-1 for good), ticks a block. */
    public final int[] height = new int[PLATES], target = new int[PLATES], tell = new int[PLATES], stay = new int[PLATES], step = new int[PLATES];
    /** Ticks since a plate last moved a block (its travel clock). */
    private final int[] clock = new int[PLATES];

    /** The pupil's pit radius now (0 shut) and wanted, its tell left, how long it stays open. */
    public int pupil, pupilTarget, pupilTell, pupilStay;
    private int pupilClock;

    /** Each ram's stand-out now, the stand-out it rests at (the last stand pushes this in), its thrust's tell and hold. */
    public final int[] ram = new int[RAMS], ramRest = new int[RAMS], ramTell = new int[RAMS], ramHold = new int[RAMS];
    /** Whether a ram is on its way out (thrusting) rather than back. */
    public final boolean[] ramOut = new boolean[RAMS];
    private final int[] ramClock = new int[RAMS];

    public HeartArena() {
        java.util.Arrays.fill(stay, -1);
        java.util.Arrays.fill(step, GRIND);
    }

    // ---- where things are ---------------------------------------------------------------------------------------------

    /** The ring (0..2) a whole-block radius {@code r} falls in, or -1 (the collar, a seam ring, or the outer floor). */
    public static int ring(double r) {
        int ri = (int) Math.floor(r);
        for (int k = 0; k < RINGS; k++) if (ri >= RING_IN[k] && ri <= RING_OUT[k]) return k;
        return -1;
    }

    /** The angle a sector starts at (sector 0 starts at rib 0). */
    public static double sectorFrom(int s) {
        return HeartPlan.RIB_FROM + s * Math.PI * 2 / SECTORS;
    }

    /** The middle of a sector. */
    public static double sectorMid(int s) {
        return sectorFrom(s) + Math.PI / SECTORS;
    }

    /** The plate (ring * SECTORS + sector) the column at (x, z) belongs to, or -1 (a seam, the pupil, the outer floor). */
    public static int plateAt(double x, double z) {
        double r = HeartPlan.reach(x, z);
        int k = ring(r);
        if (k < 0) return -1;
        double a = Math.atan2(z - HEART_Z - 0.5, x - HEART_X - 0.5) - HeartPlan.RIB_FROM;
        double step = Math.PI * 2 / SECTORS;
        double u = a / step;
        u -= SECTORS * Math.floor(u / SECTORS);
        int s = (int) Math.floor(u) % SECTORS;
        double into = (u - Math.floor(u)) * step * r;
        if (into < SEAM || (step * r - into) < SEAM) return -1;
        return k * SECTORS + s;
    }

    /** A plate's ring and sector. */
    public static int ringOf(int plate) {
        return plate / SECTORS;
    }

    public static int sectorOf(int plate) {
        return plate % SECTORS;
    }

    /** A plate's middle on the floor, world {x, z}. */
    public static double[] middle(int plate) {
        int k = ringOf(plate);
        double a = sectorMid(sectorOf(plate)), r = (RING_IN[k] + RING_OUT[k] + 1) * 0.5;
        return new double[] {HEART_X + 0.5 + Math.cos(a) * r, HEART_Z + 0.5 + Math.sin(a) * r};
    }

    /** A plate's box on the floor, whole blocks {x0, z0, x1, z1} (inclusive), for redrawing it. */
    public static int[] box(int plate) {
        int k = ringOf(plate), s = sectorOf(plate);
        double a0 = sectorFrom(s), a1 = a0 + Math.PI * 2 / SECTORS;
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i <= 8; i++) {
            double a = a0 + (a1 - a0) * i / 8;
            for (double r : new double[] {RING_IN[k], RING_OUT[k] + 1}) {
                double x = HEART_X + 0.5 + Math.cos(a) * r, z = HEART_Z + 0.5 + Math.sin(a) * r;
                minX = Math.min(minX, x);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxZ = Math.max(maxZ, z);
            }
        }
        return new int[] {(int) Math.floor(minX) - 1, (int) Math.floor(minZ) - 1, (int) Math.floor(maxX) + 1, (int) Math.floor(maxZ) + 1};
    }

    /** The plates in a ring, nearest first to the angle {@code a}. */
    public static int nearestInRing(int ring, double a) {
        double step = Math.PI * 2 / SECTORS;
        int s = (int) Math.floorMod(Math.round((a - HeartPlan.RIB_FROM - step / 2) / step), (long) SECTORS);
        return ring * SECTORS + s;
    }

    /** How deep the open pupil's pit is at radius {@code r} (0 outside it): a stepped bowl, flat at the bottom. */
    public static int pitDepth(int open, double r) {
        if (open <= 0 || r >= open) return 0;
        return Math.max(1, Math.min(PIT_DEEP, (int) Math.ceil(open - r)));
    }

    /** Ram i's angle: halfway between rib i and rib i + 1. */
    public static double ramAngle(int i) {
        return HeartPlan.ribAngle(i) + Math.PI / HeartPlan.RIBS;
    }

    /**
     * Where (x, z) lies against ram i's axis: {along, across}, along measured from the chamber's middle out (the ram's
     * face at {@code HEART_R - stand-out}), across from its middle line.
     */
    public static double[] ramFrame(int i, double x, double z) {
        double a = ramAngle(i), dx = x - HEART_X - 0.5, dz = z - HEART_Z - 0.5;
        double c = Math.cos(a), s = Math.sin(a);
        return new double[] {dx * c + dz * s, -dx * s + dz * c};
    }

    /** Whether (x, z) is under ram i standing {@code out} from the wall. */
    public static boolean underRam(int i, int out, double x, double z) {
        if (out <= 0) return false;
        double[] f = ramFrame(i, x, z);
        return Math.abs(f[1]) <= RAM_HALF + 0.5 && f[0] > HEART_R - out && f[0] <= HEART_R + 1.5;
    }

    /** The ram (or -1) whose path (out to {@code reach}) covers (x, z). */
    public static int ramOver(double x, double z, int reach) {
        for (int i = 0; i < RAMS; i++) if (underRam(i, reach, x, z)) return i;
        return -1;
    }

    /** Ram i's face middle at stand-out {@code out}, on the floor, world {x, z}. */
    public static double[] ramFace(int i, int out) {
        double a = ramAngle(i), r = HEART_R - out;
        return new double[] {HEART_X + 0.5 + Math.cos(a) * r, HEART_Z + 0.5 + Math.sin(a) * r};
    }

    /** Ram i's box (whole blocks {x0, z0, x1, z1}) out to {@code out}, for redrawing it. */
    public static int[] ramBox(int i, int out) {
        double a = ramAngle(i), c = Math.cos(a), s = Math.sin(a);
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (double al : new double[] {HEART_R - out - 1, HEART_R + 2}) {
            for (double ac : new double[] {-RAM_HALF - 1, RAM_HALF + 1}) {
                double x = HEART_X + 0.5 + al * c - ac * s, z = HEART_Z + 0.5 + al * s + ac * c;
                minX = Math.min(minX, x);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxZ = Math.max(maxZ, z);
            }
        }
        return new int[] {(int) Math.floor(minX), (int) Math.floor(minZ), (int) Math.ceil(maxX), (int) Math.ceil(maxZ)};
    }

    // ---- what moves -------------------------------------------------------------------------------------------------

    /** Whether a plate is moving or about to (told). */
    public boolean busy(int plate) {
        return tell[plate] > 0 || height[plate] != target[plate];
    }

    /** Whether a plate is told and not yet moving: its tell is showing. */
    public boolean telling(int plate) {
        return tell[plate] > 0;
    }

    /**
     * Sends a plate to {@code h} after a tell of {@code tellTicks}, taking {@code ticksPerBlock} a block, to stay there
     * {@code stayTicks} (-1 for good) before it settles back flush. False if it's already moving.
     */
    public boolean move(int plate, int h, int tellTicks, int ticksPerBlock, int stayTicks) {
        if (plate < 0 || plate >= PLATES || busy(plate)) return false;
        h = Math.max(SINK, Math.min(RISE, h));
        if (h == height[plate]) {
            stay[plate] = stayTicks;
            return true;
        }
        target[plate] = h;
        tell[plate] = Math.max(0, tellTicks);
        step[plate] = Math.max(1, ticksPerBlock);
        stay[plate] = stayTicks;
        clock[plate] = 0;
        return true;
    }

    /** A plate knocked back flush at once (no tell): a tendril or the Fallen smashing it down. */
    public void flatten(int plate) {
        if (plate < 0 || plate >= PLATES) return;
        tell[plate] = 0;
        target[plate] = 0;
        step[plate] = HEAVE;
        stay[plate] = -1;
        clock[plate] = 0;
    }

    /** Opens the pupil after its tell, for {@code stayTicks} before it shuts. False if it's open or opening already. */
    public boolean openPupil(int stayTicks) {
        if (pupilTarget > 0 || pupil > 0) return false;
        pupilTarget = PUPIL_OPEN;
        pupilTell = PUPIL_TELL;
        pupilStay = stayTicks;
        pupilClock = 0;
        return true;
    }

    /** Shuts the pupil now (it closes over its pit a step at a time). */
    public void shutPupil() {
        pupilTarget = 0;
        pupilTell = 0;
        pupilStay = -1;
    }

    public boolean pupilTelling() {
        return pupilTell > 0;
    }

    /** Thrusts ram i after its tell. False if it's busy. */
    public boolean thrust(int i) {
        if (i < 0 || i >= RAMS || ramBusy(i)) return false;
        ramTell[i] = RAM_TELL;
        ramOut[i] = true;
        ramClock[i] = 0;
        return true;
    }

    public boolean ramBusy(int i) {
        return ramTell[i] > 0 || ramOut[i] || ram[i] != ramRest[i];
    }

    public boolean ramTelling(int i) {
        return ramTell[i] > 0;
    }

    /** The last stand: ram i's rest pushed {@link #RAM_STEP} further in (it creeps out to it). False at its furthest. */
    public boolean creep(int i) {
        if (ramRest[i] + RAM_STEP > RAM_MAX - THRUST) return false;
        ramRest[i] += RAM_STEP;
        return true;
    }

    /** Where a thrusting ram stops: its rest plus a thrust. */
    public int thrustTo(int i) {
        return Math.min(RAM_MAX, ramRest[i] + THRUST);
    }

    /** What moved in a tick: bit i a plate, the pupil, and bit i a ram; and which ones just began their tell. */
    public static final class Moved {
        public long plates;
        public boolean pupil;
        public int rams;
        /** Rams that reached their thrust this tick (where they strike). */
        public int struck;

        public boolean any() {
            return plates != 0 || pupil || rams != 0;
        }
    }

    /** A tick: tells count down, plates, the pupil and the rams move a block when their clocks come round. */
    public Moved tick() {
        Moved m = new Moved();
        for (int p = 0; p < PLATES; p++) {
            if (tell[p] > 0) {
                tell[p]--;
                continue;
            }
            if (height[p] != target[p]) {
                if (++clock[p] >= step[p]) {
                    clock[p] = 0;
                    height[p] += Integer.signum(target[p] - height[p]);
                    m.plates |= 1L << p;
                }
            } else if (stay[p] > 0) {
                if (--stay[p] == 0 && height[p] != 0) {
                    target[p] = 0;
                    step[p] = GRIND;
                    stay[p] = -1;
                    clock[p] = 0;
                }
            }
        }
        if (pupilTell > 0) {
            pupilTell--;
        } else if (pupil != pupilTarget) {
            int every = pupilTarget > pupil ? PUPIL_STEP : PUPIL_SHUT_STEP;
            if (++pupilClock >= every) {
                pupilClock = 0;
                if (pupilTarget > pupil) pupil = pupil == 0 ? PUPIL_FROM : Math.min(pupilTarget, pupil + 1);
                else pupil = pupil <= PUPIL_FROM ? 0 : pupil - 1;
                m.pupil = true;
            }
        } else if (pupilStay > 0 && pupil > 0) {
            if (--pupilStay == 0) shutPupil();
        }
        for (int i = 0; i < RAMS; i++) {
            if (ramTell[i] > 0) {
                ramTell[i]--;
                continue;
            }
            if (ramOut[i]) {
                int to = thrustTo(i);
                if (ram[i] < to) {
                    ram[i]++;
                    m.rams |= 1 << i;
                    if (ram[i] == to) {
                        m.struck |= 1 << i;
                        ramHold[i] = RAM_HOLD;
                    }
                } else if (ramHold[i] > 0) {
                    ramHold[i]--;
                } else {
                    ramOut[i] = false;
                    ramClock[i] = 0;
                }
            } else if (ram[i] != ramRest[i]) {
                // back toward its rest (or out to a crept-in rest, a block a tick)
                boolean back = ram[i] > ramRest[i];
                if (!back || ++ramClock[i] >= RAM_BACK) {
                    ramClock[i] = 0;
                    ram[i] += back ? -1 : 1;
                    m.rams |= 1 << i;
                }
            }
        }
        return m;
    }

    /** Everything back flush, shut and home at once (the fight reset, or won). */
    public void reset() {
        java.util.Arrays.fill(height, 0);
        java.util.Arrays.fill(target, 0);
        java.util.Arrays.fill(tell, 0);
        java.util.Arrays.fill(stay, -1);
        java.util.Arrays.fill(step, GRIND);
        java.util.Arrays.fill(clock, 0);
        pupil = pupilTarget = pupilTell = pupilClock = 0;
        pupilStay = -1;
        java.util.Arrays.fill(ram, 0);
        java.util.Arrays.fill(ramRest, 0);
        java.util.Arrays.fill(ramTell, 0);
        java.util.Arrays.fill(ramHold, 0);
        java.util.Arrays.fill(ramOut, false);
        java.util.Arrays.fill(ramClock, 0);
    }

    /** Settles everything back at its own pace (the fight over, but not torn down at once). */
    public void settle() {
        for (int p = 0; p < PLATES; p++) {
            tell[p] = 0;
            target[p] = 0;
            step[p] = GRIND;
            stay[p] = -1;
        }
        shutPupil();
        for (int i = 0; i < RAMS; i++) {
            ramTell[i] = 0;
            ramOut[i] = false;
            ramRest[i] = 0;
        }
    }

    /** Whether anything stands out of place (the room needs settling). */
    public boolean unsettled() {
        for (int p = 0; p < PLATES; p++) if (height[p] != 0 || target[p] != 0) return true;
        for (int i = 0; i < RAMS; i++) if (ram[i] != 0 || ramRest[i] != 0) return true;
        return pupil != 0 || pupilTarget != 0;
    }

    /** A copy for the generator's snapshot (positions only matter there, but everything comes along). */
    public HeartArena copy() {
        HeartArena a = new HeartArena();
        copyInto(a);
        return a;
    }

    /** Everything of this written over {@code a}. */
    public void copyInto(HeartArena a) {
        System.arraycopy(height, 0, a.height, 0, PLATES);
        System.arraycopy(target, 0, a.target, 0, PLATES);
        System.arraycopy(tell, 0, a.tell, 0, PLATES);
        System.arraycopy(stay, 0, a.stay, 0, PLATES);
        System.arraycopy(step, 0, a.step, 0, PLATES);
        System.arraycopy(clock, 0, a.clock, 0, PLATES);
        a.pupil = pupil;
        a.pupilTarget = pupilTarget;
        a.pupilTell = pupilTell;
        a.pupilStay = pupilStay;
        a.pupilClock = pupilClock;
        System.arraycopy(ram, 0, a.ram, 0, RAMS);
        System.arraycopy(ramRest, 0, a.ramRest, 0, RAMS);
        System.arraycopy(ramTell, 0, a.ramTell, 0, RAMS);
        System.arraycopy(ramHold, 0, a.ramHold, 0, RAMS);
        System.arraycopy(ramOut, 0, a.ramOut, 0, RAMS);
        System.arraycopy(ramClock, 0, a.ramClock, 0, RAMS);
    }

    /** Saved as it stands (everything comes back where it was, at rest: no tells, no thrusts mid-way). */
    public int[] save() {
        int[] out = new int[PLATES + 1 + RAMS * 2];
        System.arraycopy(height, 0, out, 0, PLATES);
        out[PLATES] = pupil;
        for (int i = 0; i < RAMS; i++) {
            out[PLATES + 1 + i] = ram[i];
            out[PLATES + 1 + RAMS + i] = ramRest[i];
        }
        return out;
    }

    public void load(int[] in) {
        reset();
        if (in == null || in.length < PLATES + 1 + RAMS * 2) return;
        for (int p = 0; p < PLATES; p++) height[p] = target[p] = Math.max(SINK, Math.min(RISE, in[p]));
        pupil = pupilTarget = Math.max(0, Math.min(PUPIL_OPEN, in[PLATES]));
        for (int i = 0; i < RAMS; i++) {
            ram[i] = Math.max(0, Math.min(RAM_MAX, in[PLATES + 1 + i]));
            ramRest[i] = Math.max(0, Math.min(RAM_MAX - THRUST, in[PLATES + 1 + RAMS + i]));
        }
    }
}
