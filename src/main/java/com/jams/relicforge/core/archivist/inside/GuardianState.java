package com.jams.relicforge.core.archivist.inside;

/**
 * A ring's guardian (blight/archivist-inside-design.md G5A-G7A), pure: asleep until the ring's last unlit battery before
 * the spoke is poured into, then awake there (that battery, and every other on the ring, takes no Font while it lives),
 * then beaten for good. Beating it lights the guarded battery and the ring's cells hold back for {@link #CALM} ticks.
 * The batteries lit when it woke are held lit while it fights, so the fight never costs the ring its progress.
 */
public final class GuardianState {
    public static final int ASLEEP = 0, AWAKE = 1, BEATEN = 2;
    /** How long the ring's cells hold back once it falls (G7A), in ring ticks. */
    public static final int CALM = 20 * 120;

    public int state = ASLEEP;
    /** The battery it guards (district * BATTERIES + index), or -1 while asleep. */
    public int guarded = -1;
    /** The batteries that were lit when it woke (held lit while it fights). */
    public boolean[] litAtWake;
    /** Until when (ring tick) the cells hold back. */
    public long calmUntil = -1;

    public GuardianState(int batteries) {
        litAtWake = new boolean[batteries];
    }

    public boolean asleep() { return state == ASLEEP; }
    public boolean awake() { return state == AWAKE; }
    public boolean beaten() { return state == BEATEN; }

    /** What a pour into battery {@code k} of {@code g} meets: let it through, refuse it, or wake the guardian. */
    public enum Meets { POUR, HELD, EYES_FIRST, WAKE }

    /**
     * A pour into battery {@code k}, with {@code inside} people on the ring. The battery that would light the spoke (all
     * but one lit already) wakes the guardian; on a ring that wants every eye open too, it waits for those first.
     */
    public Meets pour(RingProgress g, int k, int inside) {
        if (beaten()) return Meets.POUR;
        if (awake()) return Meets.HELD;
        if (g.battery[k] >= InsideRules.LIT) return Meets.POUR;
        if (g.lit() < InsideRules.spokeNeeds(inside, g.battery.length) - 1) return Meets.POUR;
        if (g.eyesToo && g.eyesOpen() < RingProgress.D) return Meets.EYES_FIRST;
        return Meets.WAKE;
    }

    /** It wakes guarding battery {@code k}: note which batteries are lit. */
    public void wake(RingProgress g, int k) {
        state = AWAKE;
        guarded = k;
        for (int i = 0; i < litAtWake.length; i++) litAtWake[i] = g.battery[i] >= InsideRules.LIT;
        g.held = true;
    }

    /** A held battery is kept this far over lit, so the drain between holds never dims it. */
    static final double HOLD_OVER = 0.05;

    /** While it fights: the batteries lit at its waking stay lit. */
    public void hold(RingProgress g) {
        if (!awake()) return;
        for (int i = 0; i < litAtWake.length; i++) if (litAtWake[i]) g.battery[i] = Math.max(g.battery[i], InsideRules.LIT + HOLD_OVER);
    }

    /** It falls at ring tick {@code now}: its battery lights at once and the cells hold back. */
    public void beat(RingProgress g, long now) {
        hold(g);
        state = BEATEN;
        if (guarded >= 0 && guarded < g.battery.length) g.battery[guarded] = 1;
        calmUntil = now + CALM;
        g.held = false;
    }

    /** Whether the ring's cells hold back at ring tick {@code now}. */
    public boolean calm(long now) {
        return beaten() && now < calmUntil;
    }

    /** The spoke can't open past it: a ring whose guardian hasn't fallen stays held. */
    public void apply(RingProgress g) {
        g.held = !beaten();
    }

    public void reset() {
        state = ASLEEP;
        guarded = -1;
        java.util.Arrays.fill(litAtWake, false);
        calmUntil = -1;
    }
}
