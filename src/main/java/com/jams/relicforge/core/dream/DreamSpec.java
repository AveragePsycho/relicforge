package com.jams.relicforge.core.dream;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Dreamwalker rite's numbers, read from its {@link Rite} (core.rite.DreamwalkerRite composes them).
 *
 * @param lullSeconds  how long a lulled creature sleeps (a boss only grows drowsy that long)
 * @param dreamSeconds how long a dream lasts before it fades and the walkers wake with nothing
 * @param waves        how many waves of the dreamer's fears come at the walkers
 * @param fears        fears in each wave, for one walker
 * @param fearHealth   the fears' health, as a share of their own
 * @param reward       how strong what the walkers take out is (more loot rolls, a longer weakness, longer loyalty)
 * @param bosses       a boss's dream can be walked (a fight against its memory) (Fabled)
 * @param shared       allies standing close walk into the dream too (Mythic)
 * @param lucid        the lucid modifier: longer dreams, weaker fears, a stronger shove, more taken out
 */
public record DreamSpec(int lullSeconds, int dreamSeconds, int waves, int fears, double fearHealth, double reward, boolean bosses,
                        boolean shared, boolean lucid) {
    /** A dream is cast into from this far, and a sleeper visited from this far. */
    public static final double REACH = 16;
    /** Allies this close come along into a shared dream. */
    public static final double PARTY_REACH = 6;
    /** A shared dream holds at most this many walkers. */
    public static final int MAX_WALKERS = 4;
    /** The shove in a dream: this far round the walker, this share of the relic's damage. */
    public static final double SHOVE_RADIUS = 4, SHOVE_SHARE = 0.6;
    /** A drowsed creature this low (a share of its health) falls asleep at once. */
    public static final double DROWSE_SLEEPS_BELOW = 0.5;
    /** Each trophy of a creature's kind weakens its fears this much, to at most {@link #KNOWN_FEARS_MAX}. */
    public static final double KNOWN_FEARS = 0.1, KNOWN_FEARS_MAX = 0.3;
    /** Each kind of trophy kept strengthens what's taken out this much, to at most {@link #LORE_MAX}. */
    public static final double LORE = 0.01, LORE_MAX = 0.25;
    /** A weakness taken out lasts this many seconds (times the reward; a boss's this many). */
    public static final int WEAKNESS_SECONDS = 60, BOSS_WEAKNESS_SECONDS = 30;
    /** Loyalty taken from a creature that can't be tamed lasts this many seconds (times the reward). */
    public static final int LOYALTY_SECONDS = 300;
    /** Visiting a sleeper: the buffs' seconds, once a sleeper a night. */
    public static final int VISIT_SECONDS = 120;
    /** The nightmare motif reaches sleepers this far from the caster. */
    public static final double NIGHTMARE_REACH = 12;

    public static DreamSpec of(Rite rite) {
        return new DreamSpec(rite.integer("lull_seconds", 6), rite.integer("dream_seconds", 45), rite.integer("waves", 2),
                rite.integer("fears", 3), rite.num("fear_health", 1), rite.num("reward", 1), rite.flag("bosses"), rite.flag("shared"),
                rite.flag("lucid"));
    }

    /** Fears in a wave for {@code walkers} walkers: half again for each one past the first. */
    public int fearsFor(int walkers) {
        return (int) Math.round(fears * (1 + 0.5 * Math.max(0, walkers - 1)));
    }

    /** The fears' health share once {@code known} trophies of the dreamer's kind are kept. */
    public double fearHealthKnowing(int known) {
        return fearHealth * (1 - Math.min(KNOWN_FEARS_MAX, KNOWN_FEARS * Math.max(0, known)));
    }

    /** What's taken out, its strength with {@code kinds} different trophies kept. */
    public double rewardWith(int kinds) {
        return reward * (1 + Math.min(LORE_MAX, LORE * Math.max(0, kinds)));
    }

    /** Loot rolls a memory gives at this strength. */
    public static int memoryRolls(double reward) {
        return Math.max(1, (int) Math.round(reward));
    }
}
