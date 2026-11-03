package com.jams.relicforge.core.facsimile;

/**
 * How a Facsimile closes the distance on prey that runs (2026-11-03, Jams: "oftentimes facsimiles pose little
 * threat solely because they can't close the distance"). Server side, ticked once a tick with what it can sense.
 *
 * <p>A mob's ground speed goes with the <i>square</i> of its movement speed (vanilla feeds the speed in as both the
 * walk input and the acceleration), about {@link #blocksPerSecond}. So a body at the base 0.24 walks about 2.5 blocks
 * a second, and even rushing (+45%) makes 5.2, while a sprinting player does 5.6 and a sprint-jumping one about 7.
 * Walking off was enough to lose every Facsimile but the fastest.
 *
 * <ul>
 *   <li><b>hunting</b>, it never goes slower than a walking player ({@link #HUNT_PACE}); a faster body keeps its
 *       own speed;</li>
 *   <li><b>burst</b>: its prey is {@link #BURST_NEAR} to {@link #BURST_FAR} off, in sight, and the gap hasn't shrunk
 *       by {@link #GAP_CLOSE} over the last second: it breaks into a bounding run faster than a sprint-jump
 *       ({@link #BURST_PACE}) for up to {@link #BURST_MAX} ticks;</li>
 *   <li><b>pounce</b>: in a burst, {@link #POUNCE_NEAR} to {@link #POUNCE_FAR} off with nothing in the way, it
 *       crouches for a moment (the tell: it stops dead, low), then leaps at where its prey is going;</li>
 *   <li><b>winded</b>: after a burst it can't keep up even its hunting pace for {@link #WINDED} ticks (panting, head
 *       low), and can't burst again for {@link #COOLDOWN} more. That's the window to get away, or turn and fight.</li>
 * </ul>
 * Each change of state is an event, so every one of them can have a sound (the run has a tell as much as a blow).
 */
public final class Chase {

    /** Blocks a second: hunting at least a walking player's pace; a burst outruns a sprint-jump. */
    public static final double HUNT_PACE = 4.2, BURST_PACE = 7.8;
    public static final int BURST_MAX = 100, WINDED = 70, COOLDOWN = 120, POUNCE_TELL = 7, POUNCE_COOLDOWN = 60;
    public static final double BURST_NEAR = 5, BURST_FAR = 28, POUNCE_NEAR = 3.5, POUNCE_FAR = 8, CAUGHT = 2.2;
    /** Over this many ticks, the gap must have shrunk by this many blocks, or it bursts. */
    public static final int GAP_WINDOW = 20;
    public static final double GAP_CLOSE = 1.2;

    /** About how many blocks a second a mob walks on level ground at {@code speed} (its movement speed times the goal's). */
    public static double blocksPerSecond(double speed) {
        return 43.2 * speed * speed;
    }

    /** The movement speed that walks {@code bps} blocks a second. */
    public static double speedFor(double bps) {
        return Math.sqrt(Math.max(0, bps) / 43.2);
    }

    public enum State { HUNT, BURST, CROUCH, WINDED }

    public enum Event { NONE, BURST, CROUCH, POUNCE, WINDED, RECOVER }

    /**
     * @param hunting   it has prey it means to reach (not holding still, not stalking at a distance)
     * @param distance  to its prey, blocks
     * @param sight     it can see its prey
     * @param clearLeap nothing solid between it and its prey (a leap would get there)
     * @param onGround  its feet are on something
     * @param lag       its prey's ping in ticks (the crouch lasts that much longer, as every tell does)
     */
    public record Sense(boolean hunting, double distance, boolean sight, boolean clearLeap, boolean onGround, int lag) {}

    /**
     * This tick's decision.
     *
     * @param pace   the least it walks, blocks a second (0: its own speed, no floor; {@link #crouching} it stops)
     * @param pounce leap now
     */
    public record Result(State state, double pace, boolean pounce, Event event) {
        public boolean crouching() {
            return state == State.CROUCH;
        }
    }

    private State state = State.HUNT;
    private int ticks, burstTicks, cooldown, pounceCooldown, tell;
    private boolean pounced;
    private final double[] gaps = new double[GAP_WINDOW];
    private int gapAt, gapCount;

    public State state() {
        return state;
    }

    public Result tick(Sense s) {
        if (cooldown > 0) cooldown--;
        if (pounceCooldown > 0) pounceCooldown--;
        Event event = Event.NONE;
        boolean pounce = false;
        double closing = Double.NaN;
        if (s.hunting() && s.sight()) {
            gaps[gapAt] = s.distance();
            gapAt = (gapAt + 1) % GAP_WINDOW;
            if (gapCount < GAP_WINDOW) gapCount++;
            // (the oldest is the next to be written over)
            if (gapCount == GAP_WINDOW) closing = gaps[gapAt] - s.distance();
        } else {
            gapCount = 0;
        }
        ticks++;
        switch (state) {
            case HUNT -> {
                if (s.hunting() && s.sight() && cooldown == 0 && s.distance() >= BURST_NEAR && s.distance() <= BURST_FAR
                        && !Double.isNaN(closing) && closing < GAP_CLOSE) {
                    state = State.BURST;
                    ticks = 0;
                    burstTicks = 0;
                    pounced = false;
                    event = Event.BURST;
                }
            }
            case BURST -> {
                burstTicks++;
                if (!s.hunting() || burstTicks >= BURST_MAX || s.distance() < CAUGHT) {
                    state = State.WINDED;
                    ticks = 0;
                    event = Event.WINDED;
                } else if (!pounced && pounceCooldown == 0 && s.onGround() && s.clearLeap()
                        && s.distance() >= POUNCE_NEAR && s.distance() <= POUNCE_FAR) {
                    state = State.CROUCH;
                    ticks = 0;
                    tell = POUNCE_TELL + Math.max(0, Math.min(3, s.lag()));
                    event = Event.CROUCH;
                }
            }
            case CROUCH -> {
                burstTicks++;
                if (!s.hunting()) {
                    state = State.WINDED;
                    ticks = 0;
                    event = Event.WINDED;
                } else if (ticks >= tell) {
                    pounce = true;
                    pounced = true;
                    pounceCooldown = POUNCE_COOLDOWN;
                    state = State.BURST;
                    ticks = 0;
                    event = Event.POUNCE;
                }
            }
            case WINDED -> {
                if (ticks >= WINDED) {
                    state = State.HUNT;
                    ticks = 0;
                    cooldown = COOLDOWN;
                    event = Event.RECOVER;
                }
            }
        }
        double pace = switch (state) {
            case BURST -> BURST_PACE;
            case CROUCH, WINDED -> 0;
            case HUNT -> s.hunting() ? HUNT_PACE : 0;
        };
        return new Result(state, pace, pounce, event);
    }

    /**
     * Where to leap so as to land on prey moving at {@code vx, vz} blocks a tick, {@code dx, dz} away: the velocity
     * (blocks a tick, sideways and up) of a jump that lands where it will be after the flight. Capped so a leap
     * never carries further than {@link #POUNCE_FAR} and a bit.
     */
    public static double[] leap(double dx, double dz, double vx, double vz) {
        int flight = 12;
        double tx = dx + vx * flight, tz = dz + vz * flight;
        double len = Math.sqrt(tx * tx + tz * tz);
        double reach = Math.min(len, POUNCE_FAR + 1.5);
        // (In the air it keeps 91% of its sideways speed a tick: over the flight that carries it about 7.3 ticks' worth.)
        double v = Math.min(1.2, reach / 7.3);
        double sx = len < 1e-6 ? 0 : tx / len * v, sz = len < 1e-6 ? 0 : tz / len * v;
        return new double[]{sx, 0.42, sz};
    }
}
