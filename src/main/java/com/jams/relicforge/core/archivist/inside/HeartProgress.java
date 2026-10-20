package com.jams.relicforge.core.archivist.inside;

/**
 * Where the Heart's fight inside the sun-eye stands (blight/archivist-inside-design.md H4 again, three forms), pure. The
 * six ledge batteries take poured Font; a full one's Font lance fires (at the cage while the Heart hangs in it, at the
 * Fallen after). Form 1, the Root: the cage cracks after {@link #cageNeeds} lances, or all six tendrils are cut, and the
 * Heart falls. Form 2, the Fallen: fought at player size down to {@link #RECALL_AT} of its health, where the Recall goes
 * off. Form 3, the last stand (a weak Recall): the ledges drain, and all six full at once fire together and end it.
 */
public final class HeartProgress {
    /** Not begun (nobody has come into the chamber yet), the three forms, and won. */
    public static final int NONE = -1, ROOT = 0, FALLEN = 1, LAST = 2, WON = 3;
    public static final int RIBS = HeartPlan.RIBS;

    /** Font share to fill a ledge battery from empty (four pours of {@link InsideRules#POUR}). */
    public static final double LEDGE = 0.12;
    /** A tendril's slam on its rib's ledge spills this much of its charge. */
    public static final double SLAM_SPILL = 0.5;
    /** In the last stand a full ledge drains to nothing in this many ticks. */
    public static final int LAST_DRAIN = 20 * 45;
    /** At this share of the Fallen's health the Recall goes off. */
    public static final float RECALL_AT = 0.25f;
    /** A lance's hurt to the Fallen (as a share of its full health), and how long it stuns it (ticks). */
    public static final float LANCE_HURT = 0.06f;
    public static final int LANCE_STUN = 60;
    /** A tendril bloom's health. */
    public static final float BLOOM = 40;
    /** Help: every this many ticks a gold spawner may send a gold cell in, and at most this many gold cells at once. */
    public static final int HELP_EVERY = 20 * 20, HELP_CAP = 6;
    /** Blighted cells the vault drips in: every this many ticks, at most this many at once (more with more people). */
    public static final int DRIP_EVERY = 20 * 12;

    public int form = NONE;
    public final double[] ledge = new double[RIBS];
    public int cracks;
    public int cutMask;
    public int recallStrength;
    /** When the current form began (the rings' clock). */
    public long formAt;
    /** The cage's bars still standing (they snap one by one as the Root breaks). */
    public int bars = HeartPlan.BARS;
    /** The room's moving floor, pupil and rams (P1A, P2A). */
    public final HeartArena arena = new HeartArena();

    /** Lances that crack the cage: four, one more for every two more people in the chamber. */
    public static int cageNeeds(int players) {
        return 4 + Math.max(0, players - 1) / 2;
    }

    /** A tendril bloom's health with {@code players} in the chamber. */
    public static float bloom(int players) {
        return BLOOM + 20 * Math.max(0, players - 1);
    }

    /** The Fallen's health: sized for people at their own size, and fatter for every anchor beyond the wall still uncut. */
    public static float fallenHealth(int players, int anchorsLeft) {
        float base = 360 + 180 * Math.max(0, players - 1);
        return base * (1 + 0.1f * Math.max(0, anchorsLeft));
    }

    /** Blighted cells the vault keeps in the chamber at most. */
    public static int dripCap(int players) {
        return 3 + 2 * Math.max(0, players - 1);
    }

    public boolean running() {
        return form >= ROOT && form < WON;
    }

    public boolean caged() {
        return form <= ROOT;
    }

    public boolean cut(int rib) {
        return (cutMask >> rib & 1) != 0;
    }

    public int cutCount() {
        return Integer.bitCount(cutMask & ((1 << RIBS) - 1));
    }

    /** Rib i's ledge as its blocks show it, 0..3 (3 full: its lance is ready). */
    public int ledgeLevel(int i) {
        double c = ledge[i];
        return c >= 1 - 1e-9 ? 3 : c >= 0.5 ? 2 : c > 0.05 ? 1 : 0;
    }

    public boolean full(int i) {
        return ledge[i] >= 1 - 1e-9;
    }

    public boolean allFull() {
        for (int i = 0; i < RIBS; i++) if (!full(i)) return false;
        return true;
    }

    public int fullCount() {
        int n = 0;
        for (int i = 0; i < RIBS; i++) if (full(i)) n++;
        return n;
    }

    /** Pours up to {@code share} of Font into rib i's ledge; how much it took. */
    public double pour(int i, double share) {
        if (!running() || share <= 0) return 0;
        double room = (1 - ledge[i]) * LEDGE;
        double used = Math.max(0, Math.min(room, share));
        ledge[i] = Math.min(1, ledge[i] + used / LEDGE);
        return used;
    }

    /** A tendril slams rib i's ledge: some of its charge spills. */
    public void spill(int i) {
        ledge[i] = Math.max(0, ledge[i] - SLAM_SPILL);
    }

    /** A tick: the ledges drain in the last stand. */
    public void tick() {
        if (form != LAST) return;
        for (int i = 0; i < RIBS; i++) ledge[i] = Math.max(0, ledge[i] - 1.0 / LAST_DRAIN);
    }

    /** Rib i's lance fires: its ledge is spent. */
    public void fire(int i) {
        ledge[i] = 0;
    }

    /** Form 1 is over: the cage is cracked, or all six tendrils are cut. */
    public boolean rootBroken(int players) {
        return cracks >= cageNeeds(players) || cutCount() >= RIBS;
    }

    /** Moves on to {@code next} at {@code now}. */
    public void enter(int next, long now) {
        form = next;
        formAt = now;
    }

    /** How far the whole fight has come, 0..1: the Root its first third, the Fallen to nine tenths, the last stand the rest. */
    public float progress(int players, float fallenLeft) {
        return switch (form) {
            case NONE -> 0;
            case ROOT -> 0.33f * (float) Math.max(Math.min(1.0, cracks / (double) cageNeeds(players)), cutCount() / (double) RIBS);
            case FALLEN -> 0.33f + 0.57f * Math.max(0, Math.min(1, (1 - fallenLeft) / (1 - RECALL_AT)));
            case LAST -> 0.9f + 0.1f * fullCount() / RIBS;
            default -> 1;
        };
    }

    public void reset() {
        form = NONE;
        java.util.Arrays.fill(ledge, 0);
        cracks = 0;
        cutMask = 0;
        recallStrength = 0;
        formAt = 0;
        bars = HeartPlan.BARS;
        arena.reset();
    }

    public HeartProgress copy() {
        HeartProgress h = new HeartProgress();
        h.form = form;
        System.arraycopy(ledge, 0, h.ledge, 0, RIBS);
        h.cracks = cracks;
        h.cutMask = cutMask;
        h.recallStrength = recallStrength;
        h.formAt = formAt;
        h.bars = bars;
        arena.copyInto(h.arena);
        return h;
    }

    /** The chamber's blocks as this shows them. */
    public HeartPlan.View view() {
        HeartProgress h = this;
        return new HeartPlan.View() {
            public int ledge(int i) { return h.ledgeLevel(i); }
            public boolean caged() { return h.caged(); }
            public int bars() { return h.caged() ? h.bars : 0; }
            public int plate(int p) { return h.arena.height[p]; }
            public int pupil() { return h.arena.pupil; }
            public int ram(int i) { return h.arena.ram[i]; }
        };
    }
}
