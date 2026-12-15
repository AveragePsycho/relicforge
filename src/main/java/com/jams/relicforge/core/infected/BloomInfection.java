package com.jams.relicforge.core.infected;

/**
 * A player's Bloom (outbreak core rules, "Infection"; Jams 2026-12-15 Q2 B, H2 A, H3 A): a hidden value from 0 to
 * {@link #MAX} that bites and spores fill. It never kills and never turns anyone; it passes through three levels, each
 * with its own cost, and it shows only as tells (coughs, threads, growths), never as a bar or a number.
 *
 * <p>Outside a city it falls slowly; inside one it holds. Antifungal capsules lower it for a while wherever you are,
 * the serum clears it at once, antiseptic clears it only while it is still Exposed, and charcoal tablets or water stop
 * the coughing for a while without lowering it. A season turn clears it.
 *
 * <p>Pure state and arithmetic (tested in core); the game side is {@code bloom.BloomPlayers}.
 */
public final class BloomInfection {
    public static final float MAX = 100;
    /** Where each level starts. Anything above zero is Exposed. */
    public static final float TAKING_FROM = 35, ROOTING_FROM = 70;

    /** Per minute, outside a city. Rooting back to clear in a little over an hour of plain living. */
    public static final float FALL_OUTSIDE = 1.0f;
    /** Per minute while an antifungal works, anywhere (city or not); stacks with the fall outside. */
    public static final float FALL_ANTIFUNGAL = 3.0f;
    /** While an antifungal works, new Bloom takes this share. */
    public static final float ANTIFUNGAL_GAIN = 0.5f;
    /** What one spore-filled second adds (a cloud's own strength scales it). */
    public static final float SPORE_SECOND = 1.5f;
    /** Least a dirty rag or the first touch leaves. */
    public static final float EXPOSE = 5;

    public enum Level {
        CLEAR, EXPOSED, TAKING, ROOTING;

        /** Stamina and Mana regeneration, as a share of normal. */
        public double regen() {
            return switch (this) {
                case CLEAR -> 1;
                case EXPOSED -> 0.85;
                case TAKING, ROOTING -> 0.70;
            };
        }

        /** Healing received, as a share of normal. */
        public float healing() {
            return this == TAKING || this == ROOTING ? 0.75f : 1f;
        }

        /** Maximum health, as a share of normal. */
        public double maxHealth() {
            return this == ROOTING ? 0.8 : 1;
        }

        /** How far a cough carries to the Bloomed (blocks; 0: no noise). */
        public int coughRadius() {
            return switch (this) {
                case TAKING -> 12;
                case ROOTING -> 24;
                default -> 0;
            };
        }

        /** Mean ticks between coughs (0: none). A rare cough when Exposed, every minute or so Taking, often Rooting. */
        public int coughEvery() {
            return switch (this) {
                case CLEAR -> 0;
                case EXPOSED -> 6000;
                case TAKING -> 1200;
                case ROOTING -> 500;
            };
        }

        /** Whether the risen copy follows a death at this level. */
        public boolean risesOnDeath() {
            return this == TAKING || this == ROOTING;
        }

        public static Level of(int ordinal) {
            Level[] all = values();
            return all[Math.max(0, Math.min(all.length - 1, ordinal))];
        }
    }

    /** A bite's worth, by the biter's stage (1 Turned, 2 Rooted, 3 Fruiting; 0 a turned creature). */
    public static float bite(int stage) {
        return switch (stage) {
            case 0 -> 5;
            case 1 -> 7;
            case 2 -> 10;
            default -> 14;
        };
    }

    public float value;
    /** Game time an antifungal stops working. */
    public long antifungalUntil;
    /** Game time the cough may come back. */
    public long quietUntil;
    /** Game time of the next cough (0: not yet drawn). */
    public long nextCough;

    public static Level levelOf(float value) {
        if (value <= 0) return Level.CLEAR;
        if (value < TAKING_FROM) return Level.EXPOSED;
        if (value < ROOTING_FROM) return Level.TAKING;
        return Level.ROOTING;
    }

    public Level level() {
        return levelOf(value);
    }

    public boolean treated(long now) {
        return now < antifungalUntil;
    }

    /** Adds Bloom (a bite, a spore second); an antifungal at work halves it. Returns the level after. */
    public Level gain(float amount, long now) {
        if (amount <= 0) return level();
        if (treated(now)) amount *= ANTIFUNGAL_GAIN;
        value = Math.min(MAX, value + amount);
        return level();
    }

    /** A dirty rag in a city: Exposed at least, no further. */
    public void expose() {
        if (value < EXPOSE) value = EXPOSE;
    }

    /** Antiseptic: clears it only while it is Exposed. */
    public boolean clean() {
        if (level() != Level.EXPOSED) return false;
        value = 0;
        return true;
    }

    /** Antifungal capsules: lower it for {@code ticks} (a second dose runs on from the first, it doesn't add rate). */
    public void antifungal(long now, int ticks) {
        antifungalUntil = Math.max(antifungalUntil, now) + ticks;
    }

    /** The serum (or killing your own risen copy, or a season turn): all of it gone. */
    public void cure() {
        value = 0;
        antifungalUntil = 0;
        nextCough = 0;
    }

    /** Charcoal tablets, clean water: no coughing for {@code ticks}. */
    public void quiet(long now, int ticks) {
        quietUntil = Math.max(quietUntil, now + ticks);
    }

    /** {@code ticks} of time pass ({@code inCity}: where the player is). It falls outside cities and under treatment. */
    public void pass(long now, int ticks, boolean inCity) {
        if (value <= 0) return;
        float perMinute = (inCity ? 0 : FALL_OUTSIDE) + (treated(now) ? FALL_ANTIFUNGAL : 0);
        value = Math.max(0, value - perMinute * ticks / 1200f);
        if (value < 0.01f) value = 0;
    }

    /**
     * Whether a cough is due at {@code now}; {@code roll} in [0, 1) spaces the next one between half and one and a half
     * of the level's mean. A quieted cough is skipped, not saved up.
     */
    public boolean coughDue(long now, double roll) {
        int every = level().coughEvery();
        if (every <= 0) {
            nextCough = 0;
            return false;
        }
        if (nextCough == 0 || nextCough - now > every * 2L) {
            nextCough = now + (long) (every * (0.5 + roll));
            return false;
        }
        if (now < nextCough) return false;
        nextCough = now + (long) (every * (0.5 + roll));
        return now >= quietUntil;
    }

    public long[] save() {
        return new long[]{Float.floatToIntBits(value), antifungalUntil, quietUntil, nextCough};
    }

    public static BloomInfection load(long[] a) {
        BloomInfection b = new BloomInfection();
        if (a == null || a.length < 4) return b;
        b.value = Math.max(0, Math.min(MAX, Float.intBitsToFloat((int) a[0])));
        b.antifungalUntil = a[1];
        b.quietUntil = a[2];
        b.nextCough = a[3];
        return b;
    }
}
