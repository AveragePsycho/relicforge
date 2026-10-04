package com.jams.relicforge.core.signature;

/**
 * One signature's stacks on one creature (an affliction on a target, or a blessing on its bearer).
 * Pure arithmetic, so the rules can be unit tested:
 * <ul>
 *   <li>a gain adds stacks up to the cap and restarts the timer; gains closer together than
 *       {@link #GAIN_GAP} ticks count once (a beam's pulses or a swarm's blows don't flood it);</li>
 *   <li>fade: when the timer runs out every stack goes at once;</li>
 *   <li>drip: when the timer runs out one stack goes, then another every {@link SignatureParts#DRIP_TICKS};</li>
 *   <li>a consume spends them (a linger twist keeps half).</li>
 * </ul>
 */
public final class SignatureState {
    /** Fewest ticks between two gains that both count. */
    public static final int GAIN_GAP = 8;

    private int stacks;
    private int ticksLeft;
    private long lastGain = Long.MIN_VALUE;

    public int stacks() {
        return stacks;
    }

    public int ticksLeft() {
        return ticksLeft;
    }

    public boolean expired() {
        return stacks <= 0;
    }

    public boolean full(Signature s) {
        return stacks >= s.maxStacks();
    }

    /**
     * A trigger at game time {@code now} earns {@code amount} stacks (already including the surge twist).
     * @return stacks before, or -1 if it came too soon after the last gain and didn't count
     */
    public int gain(Signature s, int amount, long now) {
        if (lastGain != Long.MIN_VALUE && now >= lastGain && now - lastGain < GAIN_GAP) return -1;
        lastGain = now;
        return add(s, amount);
    }

    /** Adds stacks with no gap check (contagion and spread hand them over). @return stacks before */
    public int add(Signature s, int amount) {
        int before = stacks;
        stacks = Math.min(s.maxStacks(), stacks + Math.max(0, amount));
        if (stacks > 0) ticksLeft = s.durationTicks();
        return before;
    }

    /** Spends the stacks. @return how many were spent */
    public int consume(Signature s) {
        int spent = stacks;
        stacks = s.keptAfterConsume(stacks);
        if (stacks > 0) ticksLeft = s.durationTicks();
        return spent - stacks;
    }

    /** One tick of decay. @return true if stacks were lost this tick */
    public boolean tick(Signature s) {
        if (stacks <= 0) return false;
        if (--ticksLeft > 0) return false;
        if (s.decay().equals(SignatureParts.DRIP)) {
            stacks--;
            ticksLeft = SignatureParts.DRIP_TICKS;
        } else {
            stacks = 0;
        }
        return true;
    }
}
