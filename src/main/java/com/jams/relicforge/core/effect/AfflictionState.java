package com.jams.relicforge.core.effect;

/**
 * Stack bookkeeping for one relic's affliction on one creature. Pure arithmetic, no Minecraft,
 * so the rules can be unit tested:
 *  - each contact adds a stack;
 *  - continuous exposure (beams) adds a stack every {@code exposureTicksPerStack} ticks;
 *  - stacks expire together when the duration runs out, and every new stack refreshes it.
 */
public final class AfflictionState {
    private int stacks;
    private int ticksLeft;
    private int exposureTicks;
    private long lastContact = NEVER;

    public int stacks() { return stacks; }

    public int ticksLeft() { return ticksLeft; }

    public boolean expired() { return stacks <= 0 || ticksLeft <= 0; }

    /**
     * Adds stacks, capped at {@code max}, and refreshes the duration.
     * @return true if this call took the stacks from below {@code threshold} to at or above it
     */
    public boolean add(int amount, int max, int threshold, int duration) {
        int before = stacks;
        stacks = Math.min(max, stacks + Math.max(0, amount));
        ticksLeft = Math.max(ticksLeft, duration);
        return before < threshold && stacks >= threshold;
    }

    /**
     * Records {@code ticks} of continuous exposure and converts every full
     * {@code ticksPerStack} into a stack.
     * @return stacks earned by this exposure
     */
    public int expose(int ticks, int ticksPerStack) {
        if (ticksPerStack <= 0) return 0;
        exposureTicks += ticks;
        int earned = exposureTicks / ticksPerStack;
        exposureTicks %= ticksPerStack;
        return earned;
    }

    /** "Never touched" marker for {@link #continuous}. */
    public static final long NEVER = Long.MIN_VALUE;

    /**
     * Whether a contact at {@code now} continues an unbroken exposure that last touched at
     * {@code lastContact}. Pulses arrive every {@code pulseTicks}; a little slack covers lag.
     * The first contact ever is never continuous (so it always earns the opening stack).
     */
    public static boolean continuous(long lastContact, long now, int pulseTicks) {
        return lastContact != NEVER && now >= lastContact && now - lastContact <= pulseTicks + 2;
    }

    /**
     * One pulse of continuous contact (beams, auras, zones) at game time {@code now}. The first
     * contact of an exposure earns a stack straight away; after that, one more every
     * {@code ticksPerStack} of unbroken contact (the Pressure Washer rule).
     * @return stacks earned by this pulse
     */
    public int contact(long now, int pulseTicks, int ticksPerStack) {
        boolean wasContinuous = continuous(lastContact, now, pulseTicks);
        lastContact = now;
        if (!wasContinuous) {
            exposureTicks = 0;
            return 1;
        }
        return expose(pulseTicks, ticksPerStack);
    }

    /** Exposure only counts while it's continuous. */
    public void resetExposure() {
        exposureTicks = 0;
    }

    public void consume() {
        stacks = 0;
        exposureTicks = 0;
    }

    public void tick() {
        if (ticksLeft > 0) ticksLeft--;
    }

    /** The book's rule: at the threshold nothing extra, then damage triples per further stack. */
    public static double cascadeMultiplier(int stacks, int threshold) {
        return cascadeMultiplier(stacks, threshold, 3);
    }

    /** As above with any base (a pack's or an affix's cascade). */
    public static double cascadeMultiplier(int stacks, int threshold, double base) {
        return stacks <= threshold ? 1.0 : Math.pow(base, stacks - threshold);
    }

    /** Adds stacks like {@link #add} and returns how many there were before (for stack triggers). */
    public int addFrom(int amount, int max, int duration) {
        int before = stacks;
        stacks = Math.min(max, stacks + Math.max(0, amount));
        ticksLeft = Math.max(ticksLeft, duration);
        return before;
    }
}
