package com.jams.relicforge.core.blight.annex;

/**
 * A Breach's Attention (part 5, project file blight/blight-annex-design.md section 5.1, answer 59A; step 3): 0 to 100,
 * rising with time, noise and what you take, never falling. Stealth (everyone sneaking) and cut conduits slow it; a lit
 * Ward Lantern's bubble stops it for whoever shelters there. At 25 the Annex has noticed you, at 50 it hunts you, at
 * 75 it purges the region, and at 100 the region collapses. Pure: the runtime keeps one per region and calls
 * {@link #second} once a second while anyone is there.
 */
public final class Attention {
    /** What the Annex does at each step of Attention. */
    public enum Stage {
        QUIET(0), NOTICED(25), HUNTED(50), PURGE(75), COLLAPSE(100);

        public final int at;

        Stage(int at) {
            this.at = at;
        }

        public static Stage of(double value) {
            Stage s = QUIET;
            for (Stage x : values()) if (value >= x.at) s = x;
            return s;
        }
    }

    /** What makes noise, and how much Attention each instance adds. */
    public enum Noise {
        /** A blow traded with a blighted creature (either way). */
        HIT(0.12),
        /** A blighted creature killed. */
        KILL(0.3),
        /** A block of the Works broken (not one you placed). */
        BREAK(0.35),
        /** An explosion. */
        EXPLOSION(1.5),
        /** A lens turret locked on to you (step 4). */
        SIGHT(0.25);

        public final double amount;

        Noise(double amount) {
            this.amount = amount;
        }
    }

    /** Time alone: about forty minutes to 100 for a quiet party. */
    public static final double PER_MINUTE = 2.5;
    /** The most noise that counts in one second (a big fight is loud, but it can't jump a stage at once). */
    public static final double NOISE_CAP = 1.5;
    /** How long cutting a conduit slows Attention (ticks). */
    public static final int CUT_TICKS = 30 * 20;
    /** At most this much strain is added to the region's creatures as Attention climbs. */
    public static final int MAX_STRAIN = 20;

    private double value;
    private double pending, step;
    private long cutUntil;

    public Attention() {}

    public Attention(double value, long cutUntil) {
        this(value, cutUntil, 0);
    }

    /** As saved: with a step still waiting to be taken (a site cleared while nobody was in the region). */
    public Attention(double value, long cutUntil, double step) {
        this.value = Math.max(0, Math.min(100, value));
        this.cutUntil = cutUntil;
        this.step = Math.max(0, step);
    }

    /** A step waiting for the next {@link #second} (saved with the region). */
    public double step() {
        return step;
    }

    public double value() {
        return value;
    }

    public long cutUntil() {
        return cutUntil;
    }

    public Stage stage() {
        return Stage.of(value);
    }

    /** Extra strain on the region's creatures: up to {@link #MAX_STRAIN} at 100. */
    public int strain() {
        return (int) Math.round(value / 100 * MAX_STRAIN);
    }

    /** Something made noise (counted at the next {@link #second}). */
    public void noise(Noise n) {
        noise(n, 1);
    }

    /** Something made noise, counting {@code scale} times over (the Index Cloisters hear everything: step 4). */
    public void noise(Noise n, double scale) {
        pending += n.amount * Math.max(0, scale);
    }

    /**
     * A conduit was cut: Attention rises at half the rate for a while. Not again until as long again has passed after it
     * (cutting pipe after pipe doesn't keep it halved); false then.
     */
    public boolean cut(long now) {
        if (cutUntil > 0 && now < cutUntil + CUT_TICKS) return false;
        cutUntil = now + CUT_TICKS;
        return true;
    }

    /** A site cleared (step 4b): Attention takes a step at the next {@link #second}, whatever else is going on. */
    public void add(double amount) {
        step += Math.max(0, amount);
    }

    /** What clearing a site adds (design section 5.1: "what you take: each site cleared adds a step"). */
    public static final double SITE_STEP = 10;

    /** Sets it (a debug command, or a region reopened for a cache); never above 100. */
    public void set(double v) {
        value = Math.max(0, Math.min(100, v));
        pending = 0;
        step = 0;
    }

    /**
     * One second passes with someone in the region. {@code sneaking}: everyone there is sneaking; {@code sheltered}:
     * everyone there is in a lit Lantern's bubble (nothing rises, noise included); {@code rate} multiplies it all (key
     * risks, touched relics). Returns the stage it reached if this second crossed into a new one, else null.
     */
    public Stage second(long now, boolean sneaking, boolean sheltered, double rate) {
        Stage before = stage();
        value = Math.min(100, value + step);
        step = 0;
        if (sheltered) {
            pending = 0;
            Stage now0 = stage();
            return now0.ordinal() > before.ordinal() ? now0 : null;
        }
        double time = PER_MINUTE / 60 * (sneaking ? 0.5 : 1) * (now < cutUntil ? 0.5 : 1);
        double noise = Math.min(pending, NOISE_CAP) * (now < cutUntil ? 0.75 : 1);
        pending = 0;
        value = Math.min(100, value + (time + noise) * Math.max(0, rate));
        Stage after = stage();
        return after.ordinal() > before.ordinal() ? after : null;
    }

    // --- the Purge (75) -----------------------------------------------------------------------------------------

    /** A Purge's wall: how fast it crosses (blocks a second), how thick it is, and the pause before the next. */
    public static final double PURGE_SPEED = 4, PURGE_HALF = 3;
    public static final int PURGE_GAP = 90 * 20;

    /** How long one Purge takes to cross a region of radius {@code r} (ticks). */
    public static int purgeTicks(int r) {
        return (int) Math.ceil((2.0 * r + 2 * PURGE_HALF) / PURGE_SPEED * 20);
    }

    /** The way the {@code n}th Purge sweeps (radians): from the caged light's side, each a quarter turn from the last. */
    public static double purgeAngle(double heart, int n) {
        return heart + Math.PI + n * Math.PI / 2;
    }

    /** Where the {@code n}th Purge's wall stands along its way, {@code t} ticks after it set off (from -r to +r). */
    public static double purgeAt(int r, long t) {
        return -r - PURGE_HALF + PURGE_SPEED * t / 20.0;
    }

    /** Whether a point (offset from the region's middle) is in the wall. */
    public static boolean inWall(double x, double z, double angle, double wallAt) {
        double along = x * Math.cos(angle) + z * Math.sin(angle);
        return Math.abs(along - wallAt) <= PURGE_HALF;
    }

    // --- the Collapse (100) -------------------------------------------------------------------------------------

    /** How long the region takes to close from the Ward to nothing (ticks). */
    public static final int COLLAPSE_TICKS = 180 * 20;

    /** The Collapse's edge, {@code t} ticks in: the radius past which the region is falling. */
    public static double edge(int r, long t) {
        return Math.max(0, r * (1 - (double) t / COLLAPSE_TICKS));
    }
}
