package com.jams.relicforge.core.guide;

/** A picture that keeps its own clock: {@link #ticks} counts up from zero while its page is open. */
public abstract class Anim implements Visual {
    protected int ticks;

    @Override
    public void tick() {
        ticks++;
    }

    /** Ticks plus the frame's part tick. */
    protected float time(float partial) {
        return ticks + partial;
    }

    /** Where in a cycle of {@code period} ticks the clock is, 0..1. */
    protected float cycle(float partial, int period) {
        return (time(partial) % period) / period;
    }
}
