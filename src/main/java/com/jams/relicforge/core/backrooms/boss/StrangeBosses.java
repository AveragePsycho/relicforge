package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Strange side step 4b (design SB1-SB9, Jams X7 A): the bosses that break the Department Head mould. Each holds Off-Plan
 * boss floors of one stratum and deeper, in place of the floor's Acting Head {@link #CHANCE} of the time; the rest stay
 * Acting Heads. They are built one at a time: {@link Kind#built} says which may spawn yet. Pure; the entity side is
 * {@code entity.DepartmentHead} (each one is a Department Head with a strange part to play, so it keeps the frame: its
 * room, its bar, its stages, its loot and the floor's lift).
 */
public final class StrangeBosses {
    private StrangeBosses() {}

    public enum Kind {
        /** SB3: a bare mannequin that copies the relic of whoever hurts it most, and late on the whole Crew's. */
        UNDERSTUDY(OffPlanLevel.MISFILED, true);

        /** The shallowest Off-Plan floor it holds. */
        public final int from;
        /** Whether it is built yet (only built ones spawn). */
        public final boolean built;

        Kind(int from, boolean built) {
            this.from = from;
            this.built = built;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Nullable
        public static Kind of(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return k;
            return null;
        }
    }

    /** How often a boss floor that one could hold has a strange boss in place of its Acting Head. */
    public static final double CHANCE = 0.4;

    /** The strange boss holding boss floor {@code depth} rolled from {@code seed}, or null for its Acting Head. */
    @Nullable
    public static Kind pick(long seed, int depth) {
        List<Kind> can = new ArrayList<>();
        for (Kind k : Kind.values()) if (k.built && depth >= k.from) can.add(k);
        if (can.isEmpty()) return null;
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("strange_boss")));
        return r.chance(CHANCE) ? can.get(r.nextInt(can.size())) : null;
    }

    // --- SB3, the Understudy --------------------------------------------------------------------------

    /** How long it watches before it takes a part, ticks. */
    public static final int LEARN_TICKS = 600;
    /** From this stage on it wears everyone's part at once. */
    public static final int ENSEMBLE_STAGE = 2;
    /** At most this many parts at once. */
    public static final int MAX_PARTS = 4;
}
