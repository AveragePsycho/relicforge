package com.jams.relicforge.core.ui.panel;

/**
 * How many panel actions one player may send (rf389): every action rebuilds the panel and sends it back whole, so a
 * client spamming them costs the server. A bucket of {@link #BURST} actions, refilled at {@link #PER_SECOND} a second;
 * a drag or a run of quick clicks fits, a flood is dropped. Time is in server ticks.
 */
public final class ActionBudget {
    /** Actions a player can send at once. */
    public static final int BURST = 20;
    /** Actions a second they can keep up. */
    public static final int PER_SECOND = 10;

    private double tokens = BURST;
    private long last = Long.MIN_VALUE;

    /** Spends one action at {@code tick}: false if the budget is empty (drop the action). */
    public boolean spend(long tick) {
        if (last != Long.MIN_VALUE && tick > last) tokens = Math.min(BURST, tokens + (tick - last) * PER_SECOND / 20.0);
        last = Math.max(last, tick);
        if (tokens < 1) return false;
        tokens -= 1;
        return true;
    }
}
