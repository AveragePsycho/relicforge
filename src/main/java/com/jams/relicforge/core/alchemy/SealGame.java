package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The sealing bench (rf113). Two beats: pour the wax (hold, and let go with the cup at the line), then press the
 * seal: the stamp swings over the flask; bring it down as it passes the mark and <em>hold it</em> while the wax sets,
 * lifting when the setting ring reaches its green arc (rf187: lifted too soon the seal smears, held too long the
 * neck cracks). The form (draught, splash, oil) is chosen on the bench before sealing.
 *
 * Score is the seal: half the pour, and half the press (its aim and its set, evenly). A good seal keeps the brew
 * full strength for longer ({@link Brewing#keepDays}). Driven like the forge games: {@link #pour} with whether the
 * button is held, then {@link #tick}, twenty times a second; {@link #pressDown} and {@link #pressUp} on input.
 */
public final class SealGame {
    public static final int LIMIT = 600;
    /** Where the wax should come to, and where the stamp should land. */
    public static final double POUR_TARGET = 0.62, MARK = 0.5;
    static final double POUR_RATE = 0.011;
    /** Ticks the stamp should be held down while the wax sets; held twice as long, it cracks the neck and lifts on its own. */
    public static final int SET = 24;

    public final double pourHalf, pressHalf;
    /** Half the setting window, in ticks. */
    public final double setHalf;
    private final double swing, phase;
    private boolean pouring, poured, pressed, lifted;
    private double wax, pourScore, aimScore, setScore, cursor;
    private int t, held;

    public SealGame(double window, long seed) {
        this.pourHalf = Math.min(0.12, 0.05 * window);
        this.pressHalf = Math.min(0.12, 0.045 * window);
        this.setHalf = Math.min(9, 3.5 * window);
        SeededRandom rng = new SeededRandom(seed).fork("seal");
        this.swing = rng.nextDouble(0.09, 0.13);
        this.phase = rng.nextDouble(0, Math.PI * 2);
        this.cursor = 0.5 + 0.5 * Math.sin(phase);
    }

    /** Whether the pour button is held this tick. Letting go after pouring ends the pour. */
    public void pour(boolean holding) {
        if (poured || done()) return;
        if (holding) {
            pouring = true;
        } else if (pouring) {
            endPour();
        }
    }

    private void endPour() {
        poured = true;
        pouring = false;
        double lo = POUR_TARGET - pourHalf, hi = POUR_TARGET + pourHalf;
        if (wax >= lo && wax <= hi) pourScore = 1 - 0.15 * Math.abs(wax - POUR_TARGET) / pourHalf;
        else if (wax < lo) pourScore = Math.max(0, 0.8 - (lo - wax) * 3);
        else pourScore = Math.max(0.2, 0.7 - (wax - hi) * 3);
    }

    public void tick() {
        if (done()) return;
        t++;
        if (pouring) {
            wax = Math.min(1, wax + POUR_RATE * (1 + 0.35 * Math.sin(t / 5.0)));
            if (wax >= 1) endPour();
        }
        if (poured && !pressed) cursor = 0.5 + 0.5 * Math.sin(phase + t * swing);
        if (pressed && !lifted && ++held >= 2 * SET) pressUp();
        if (t >= LIMIT) {
            if (!poured) endPour();
            if (!pressed) pressed = true;
            if (!lifted) pressUp();
        }
    }

    /** Brings the stamp down now (only once the wax is poured): the aim is how near the mark it is. */
    public void pressDown() {
        if (!poured || pressed) return;
        pressed = true;
        double d = Math.abs(cursor - MARK);
        aimScore = d <= pressHalf ? 1 - 0.15 * d / pressHalf : Math.max(0, 0.8 - (d - pressHalf) * 4);
    }

    /** Lifts the stamp: the set is how near {@link #SET} ticks it was held. */
    public void pressUp() {
        if (!pressed || lifted) return;
        lifted = true;
        double lo = SET - setHalf, hi = SET + setHalf;
        if (held >= lo && held <= hi) setScore = 1 - 0.15 * Math.abs(held - SET) / setHalf;
        else if (held < lo) setScore = Math.max(0, 0.8 - (lo - held) * 0.07);
        else setScore = Math.max(0.2, 0.7 - (held - hi) * 0.05);
    }

    /** A tap: down and straight back up (the seal barely sets). */
    public void press() {
        pressDown();
        pressUp();
    }

    public boolean done() {
        return lifted;
    }

    /** The stamp is down and the wax setting. */
    public boolean setting() {
        return pressed && !lifted;
    }

    /** Ticks the stamp has been held down. */
    public int held() {
        return held;
    }

    public boolean poured() {
        return poured;
    }

    public boolean pouring() {
        return pouring;
    }

    public double wax() {
        return wax;
    }

    public double cursor() {
        return cursor;
    }

    public int ticks() {
        return t;
    }

    public double score() {
        return Math.max(0, Math.min(1, 0.5 * pourScore + 0.25 * aimScore + 0.25 * setScore));
    }

    /** The results card: the pour, the aim and the set. */
    public com.jams.relicforge.core.workshop.StageReport report() {
        var b = com.jams.relicforge.core.workshop.StageReport.of(score());
        b.line("seal.pour", com.jams.relicforge.core.workshop.StageReport.pct(pourScore), com.jams.relicforge.core.workshop.StageReport.tone(pourScore, 0.9, 0.7));
        b.line("seal.aim", com.jams.relicforge.core.workshop.StageReport.pct(aimScore), com.jams.relicforge.core.workshop.StageReport.tone(aimScore, 0.9, 0.7));
        b.line(held < SET - setHalf ? "seal.short" : held > SET + setHalf ? "seal.long" : "seal.set",
                com.jams.relicforge.core.workshop.StageReport.pct(setScore), com.jams.relicforge.core.workshop.StageReport.tone(setScore, 0.9, 0.7));
        return b.build();
    }

    /** Fewest ticks a seal can honestly take: the wax poured to the line at the fastest it flows. */
    public static int leastTicks() {
        return (int) ((POUR_TARGET - 0.12) / (POUR_RATE * 1.35));
    }
}
