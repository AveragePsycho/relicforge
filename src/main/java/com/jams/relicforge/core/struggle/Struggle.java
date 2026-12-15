package com.jams.relicforge.core.struggle;

/**
 * Breaking free by mashing a key (Jams, outbreak E6 B, 2026-12-15): one shared quicktime for every grab in the mod. The
 * held player's presses fill a ring; a lull lets it drain back; full means free. Whatever holds them can feed it too (a
 * hit of theirs on the thing that holds them counts as presses), so the old ways out show on the same ring.
 * <p>Pure state, ticked by the server's {@code struggle.Struggles}. Numbers in {@link StruggleRules}.
 */
public final class Struggle {
    private final double need;
    private double progress;
    private int sincePress;
    private boolean free;

    public Struggle(double need) {
        this.need = Math.max(1, need);
    }

    /** One press of the struggle key. True the moment it breaks free. */
    public boolean press() {
        return add(1);
    }

    /** {@code presses} worth of struggling (a hit from inside, a sneak); true the moment it breaks free. */
    public boolean add(double presses) {
        if (free || presses <= 0) return false;
        progress = Math.min(need, progress + presses);
        sincePress = 0;
        if (progress >= need - 1e-9) free = true;
        return free;
    }

    /** One tick: after a lull of {@link StruggleRules#LULL_TICKS} the ring drains. */
    public void tick() {
        if (free) return;
        if (++sincePress > StruggleRules.LULL_TICKS) progress = Math.max(0, progress - need * StruggleRules.DRAIN_PER_TICK);
    }

    /** How full the ring is, 0 to 1. */
    public double share() {
        return progress / need;
    }

    public double need() {
        return need;
    }

    public boolean free() {
        return free;
    }
}
