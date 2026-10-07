package com.jams.relicforge.core.support;

/**
 * Support powers (barriers, healing, buffs) and who they land on. Pure numbers; the runtime is
 * {@code support/SupportService}. Amounts are in variant health (see {@code VariantHealth}).
 *
 * <p><b>Who gets it.</b> A support power is aimed: cast while looking at an ally within
 * {@link #FOCUS_RANGE} blocks and the parts of it that would land on you (heal, barrier, haste) land on
 * them instead. Its "allies" effects spread from them. Centred and zone powers (auras, domains, rain)
 * also reach allies within {@link #AREA_ALLY_RADIUS} of the caster.
 *
 * <p><b>Barriers.</b> A barrier is a shell of plates that soaks damage after armour. Barriers don't
 * stack: a stronger one replaces a weaker one, a weaker one changes nothing (so a cheap toggle can't
 * keep a strong cast barrier up forever). A shell that has taken hits grows its plates back when
 * renewed by one at least as strong as what's left of it.
 */
public final class SupportRules {
    private SupportRules() {}

    /** How far an ally can be and still be handed a support power by looking at them. */
    public static final double FOCUS_RANGE = 24;
    /** How generously the look ray is widened around an ally's hitbox. */
    public static final double FOCUS_SLACK = 0.6;
    /** Centred and zone support powers also reach allies this close to the caster. */
    public static final double AREA_ALLY_RADIUS = 8;

    /** A barrier lasts this long when cast (ticks); a toggled one is renewed by its pulses. */
    public static final int BARRIER_TICKS = 200, SUSTAINED_BARRIER_TICKS = 60;
    /** Flat part of a barrier, then a share of the relic's damage. */
    public static final double BARRIER_BASE = 30, BARRIER_SHARE = 1.0;
    /** A sustained barrier holds this share of what a cast one would. */
    public static final double SUSTAINED_SHARE = 0.5;
    /** No barrier soaks more than this share of its bearer's own health pool. */
    public static final double BARRIER_CAP = 0.6;

    /** Healing a cast heal payload gives, as a share of the relic's damage. */
    public static final double HEAL_SHARE = 0.4;

    /**
     * Variant health a barrier soaks. {@code damage} is the relic's damage, {@code intensity} the cast's
     * power, {@code healing} the caster's healing multiplier, {@code bearerMax} the bearer's variant pool.
     */
    public static double barrierPoints(double damage, double intensity, double healing, boolean sustained, double bearerMax) {
        double base = (BARRIER_BASE + BARRIER_SHARE * Math.max(0, damage)) * Math.max(0, healing);
        double points = sustained ? base * SUSTAINED_SHARE : base * Math.max(0, intensity);
        if (bearerMax > 0) points = Math.min(points, bearerMax * BARRIER_CAP);
        return Math.max(0, points);
    }

    /** {@code points} held to the cap for a bearer with a variant pool of {@code bearerMax}. */
    public static double capped(double points, double bearerMax) {
        return bearerMax > 0 ? Math.min(points, bearerMax * BARRIER_CAP) : points;
    }

    /** A barrier: what it can still soak, what it held when full, and the game tick it ends. */
    public record Barrier(double points, double capacity, long until) {
        public double fraction() {
            return capacity <= 0 ? 0 : Math.max(0, Math.min(1, points / capacity));
        }

        public boolean up(long now) {
            return points > 1e-6 && now < until;
        }
    }

    /**
     * A new barrier of {@code points} lasting until {@code until}, laid over {@code old} (null for none).
     * The stronger one stays: a damaged shell renewed
     * grows back toward full and lasts until the later end; a weaker new one changes nothing.
     */
    public static Barrier raise(Barrier old, double points, long until, long now) {
        if (old == null || !old.up(now)) return new Barrier(points, points, until);
        if (points >= old.points()) {
            // A renewal regrows lost plates, and never shortens the shell.
            return new Barrier(points, Math.max(points, old.capacity()), Math.max(old.until(), until));
        }
        return old; // a weaker barrier can't keep a stronger one standing
    }

    /** What's left of an {@code amount} of damage after the barrier soaks it, and the barrier after. */
    public record Soak(double through, Barrier after, boolean broke) {}

    public static Soak soak(Barrier b, double amount) {
        if (b == null || b.points() <= 0 || amount <= 0) return new Soak(Math.max(0, amount), b, false);
        double taken = Math.min(b.points(), amount);
        double left = b.points() - taken;
        boolean broke = left <= 1e-6;
        return new Soak(amount - taken, new Barrier(broke ? 0 : left, b.capacity(), b.until()), broke);
    }
}
