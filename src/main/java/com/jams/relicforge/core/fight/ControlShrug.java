package com.jams.relicforge.core.fight;

/**
 * rf485: a creature that has been held down twice in quick succession while it's losing too fast shakes the next hold
 * off and stays free a while (build-aware difficulty, answer D5A: bosses answer control chains). Pure; three longs of
 * state so a Facsimile can keep it in its persistent data.
 */
public final class ControlShrug {
    /** Holds landing within this many ticks of each other count as a chain. */
    public static final int WINDOW = 160;
    /** How long it stays free once it shrugs, ticks. */
    public static final int FREE = 120;

    public enum Answer { LAND, DENY, SHRUG }

    private long prev = Long.MIN_VALUE / 2, last = Long.MIN_VALUE / 2, until = Long.MIN_VALUE / 2;

    public ControlShrug() {}

    public ControlShrug(long prev, long last, long until) {
        this.prev = prev;
        this.last = last;
        this.until = until;
    }

    /**
     * A fresh hold arriving at {@code now}. {@code armed}: whether it is allowed to shrug at all (it's losing faster than
     * its pace, or the player it was made for is). DENY while it's free; SHRUG (deny, and play the cue) when this is the
     * third hold of a chain; otherwise LAND.
     */
    public Answer hold(long now, boolean armed) {
        if (now < until) return Answer.DENY;
        boolean chain = now - prev <= WINDOW;   // two already landed in the window: this is the third
        prev = last;
        last = now;
        if (armed && chain) {
            until = now + FREE;
            prev = last = Long.MIN_VALUE / 2;
            return Answer.SHRUG;
        }
        return Answer.LAND;
    }

    /** Its saved state back. */
    public void restore(long prev, long last, long until) {
        this.prev = prev;
        this.last = last;
        this.until = until;
    }

    public boolean free(long now) {
        return now < until;
    }

    public long prev() {
        return prev;
    }

    public long last() {
        return last;
    }

    public long until() {
        return until;
    }
}
