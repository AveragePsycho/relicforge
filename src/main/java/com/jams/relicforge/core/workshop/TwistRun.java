package com.jams.relicforge.core.workshop;

/**
 * rf516: how a {@link Twist} is going in a minigame. A game counts the twist's live ticks (or strikes) and the good
 * ones; it is won once enough are good, and lost once too few can be ({@link #need} of {@link #length}). A hazard can
 * also be won outright ({@link #win}). Anything still open when the game ends is settled then ({@link #finish}): a
 * twist never reached, or cut short by sealing, is lost. A lucky break is won from the start.
 */
public final class TwistRun {
    public enum State { WAITING, LIVE, WON, LOST }

    public final Twist twist;
    /** When the twist comes (a tick, or a strike for the anvil) and how long it runs. */
    public final int start, length;
    /** Good ticks it takes to win. */
    public final int need;
    private int seen, good;
    private State state;

    public TwistRun(Twist twist, int start, int length, int need) {
        this.twist = twist;
        this.start = start;
        this.length = Math.max(1, length);
        this.need = Math.max(1, Math.min(this.length, need));
        this.state = twist == Twist.LUCKY ? State.WON : State.WAITING;
    }

    public static TwistRun none() {
        return new TwistRun(Twist.NONE, 0, 1, 1);
    }

    public boolean any() {
        return twist.any();
    }

    /** Whether {@code t} falls in the twist's run. */
    public boolean during(double t) {
        return twist.any() && t >= start && t < start + length;
    }

    public boolean open() {
        return state == State.WAITING || state == State.LIVE;
    }

    public boolean resolved() {
        return state == State.WON || state == State.LOST;
    }

    public State state() {
        return state;
    }

    /** One tick (or strike) of the run: good or not. Wins as soon as enough are good, loses as soon as too few can be. */
    public void count(boolean ok) {
        if (!open() || twist.kind == Twist.Kind.LUCKY || twist == Twist.NONE) return;
        state = State.LIVE;
        seen++;
        if (ok) good++;
        if (good >= need) state = State.WON;
        else if (good + (length - seen) < need) state = State.LOST;
    }

    public void win() {
        if (open()) state = State.WON;
    }

    public void lose() {
        if (open()) state = State.LOST;
    }

    /** The game is over: an open twist is lost. */
    public void finish() {
        if (twist.any() && open()) state = State.LOST;
    }

    /** How far through its run, 0..1. */
    public double progress() {
        return Math.min(1, seen / (double) length);
    }

    /** Good share so far against what it takes, 0..1. */
    public double toward() {
        return Math.min(1, good / (double) need);
    }

    /** What the stage's score moves by: nothing until it is settled. */
    public double delta() {
        return switch (state) {
            case WON -> twist.delta(true);
            case LOST -> twist.delta(false);
            default -> 0;
        };
    }

    /** {@code score} moved by the twist, kept within 0..1 (a disaster stays at 0). */
    public double apply(double score) {
        return Math.max(0, Math.min(1, score + delta()));
    }

    /** The results card's line: the twist, won or lost, and what it did to the score. */
    public void report(StageReport.Builder b) {
        if (!twist.any()) return;
        double d = delta();
        String sign = d >= 0 ? "+" : "-";
        String arg = twist.id() + "|" + (state == State.WON ? "won" : "lost") + "|" + sign + Math.round(Math.abs(d) * 100) + "%";
        b.line("twist", arg, state == State.WON ? StageReport.Tone.GOOD : StageReport.Tone.POOR);
    }
}
