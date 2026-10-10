package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The alembic (rf113). The flame lever sets the heat; the still warms towards it and drips into the receiver. What
 * comes over first is the <em>heads</em> (cloudy, toxic), then the clear <em>heart</em>, then the <em>tails</em>
 * (brown, bitter). The run starts into the waste jar: swap to the flask when the drips run clear, and swap off when
 * they turn. Too much flame makes the still bump, spitting cloudy drops into whatever's catching.
 *
 * Score is clarity: how much of the heart was caught, times how pure the catch is (squared, so a dirty catch costs).
 * Driven like the forge games: {@link #flame} on input, {@link #tick} twenty times a second, {@link #swap} on input.
 */
public final class DistilGame {
    public static final int LIMIT = 900;
    /** Volume over per tick: a cold still barely drips, a full flame empties it in about twenty seconds. */
    public static final double DRIP_MIN = 0.0002, DRIP_HEAT = 0.0022;
    /** Above this heat the still bumps. */
    public static final double BUMP = 0.85;
    /** From this heat up to {@link #BUMP} the still runs briskly without bumping: the steady flame (rf209). */
    public static final double STEADY = 0.55;

    /** Where the heads end and the tails start, as shares of the run. */
    public final double heads, tails;
    /** Either side of a cut, drops count half bad. */
    public final double tolerance;
    private double flame = 0.5, heat, volume, good, bad, cutIn = Double.NaN, cutOut = Double.NaN;
    private int receiver, t;

    public DistilGame(double volatility, double window, long seed) {
        SeededRandom rng = new SeededRandom(seed).fork("distil");
        // Volatile brews have more heads and tails: a narrower heart.
        this.heads = rng.nextDouble(0.17, 0.25) + 0.05 * volatility;
        this.tails = rng.nextDouble(0.72, 0.8) - 0.05 * volatility;
        this.tolerance = Math.min(0.05, 0.02 * window);
    }

    public void flame(double f) {
        flame = Math.max(0, Math.min(1, f));
    }

    public double flame() {
        return flame;
    }

    /** Next receiver: waste, then the flask, then the tails jar (which ends the run). */
    public void swap() {
        if (done()) return;
        if (receiver == 0) cutIn = volume;
        else cutOut = volume;
        receiver++;
    }

    /** How far through the run the swap to the flask came (NaN until it does). */
    public double cutIn() {
        return cutIn;
    }

    /** How far through the run the swap off the flask came (NaN until it does, or if the run ran dry first). */
    public double cutOut() {
        return cutOut;
    }

    public void tick() {
        if (done()) return;
        t++;
        heat += (flame - heat) * 0.04;
        double dv = Math.min(1 - volume, DRIP_MIN + DRIP_HEAT * heat);
        if (receiver == 1) {
            double bump = heat > BUMP ? Math.min(0.6, (heat - BUMP) / (1 - BUMP) * 0.6) : 0;
            double mid = volume + dv / 2;
            double badShare;
            if (mid < heads - tolerance || mid > tails + tolerance) badShare = 1;
            else if (mid < heads || mid > tails) badShare = 0.5;
            else if (mid < heads + tolerance || mid > tails - tolerance) badShare = 0.1;
            else badShare = 0;
            badShare = Math.max(badShare, bump);
            good += dv * (1 - badShare);
            bad += dv * badShare;
        }
        volume += dv;
    }

    public boolean done() {
        return receiver >= 2 || volume >= 1 || t >= LIMIT;
    }

    public double heat() {
        return heat;
    }

    public double volume() {
        return volume;
    }

    public int receiver() {
        return receiver;
    }

    public int ticks() {
        return t;
    }

    /** Whether the still is bumping (too hot). */
    public boolean bumping() {
        return heat > BUMP;
    }

    /** How cloudy the drip coming over now is: 0 clear heart, up to 1 deep in the heads or tails. */
    public double cloud() {
        double v = volume;
        if (v < heads) return 0.55 + 0.45 * (heads - v) / heads;
        if (v > tails) return 0.55 + 0.45 * Math.min(1, (v - tails) / (1 - tails));
        double edge = Math.min(v - heads, tails - v);
        return Math.max(0, 0.5 - edge / 0.06 * 0.5);
    }

    /** Whether the drip now is towards the tails (brown) rather than the heads (white). */
    public boolean late() {
        return volume > (heads + tails) / 2;
    }

    public double caught() {
        return good + bad;
    }

    /** Clarity: the share of the heart caught, times the catch's purity squared. */
    public double score() {
        double heart = tails - heads, caught = good + bad;
        if (caught <= 0) return 0;
        double purity = good / caught;
        return Math.max(0, Math.min(1, Math.min(1, good / heart) * purity * purity));
    }

    /** The results card (rf191): how much of the heart was caught, and how clean the catch was. */
    public com.jams.relicforge.core.workshop.StageReport report() {
        double heart = tails - heads, caught = good + bad, purity = caught <= 0 ? 0 : good / caught;
        var b = com.jams.relicforge.core.workshop.StageReport.of(score());
        b.line("distil.heart", com.jams.relicforge.core.workshop.StageReport.pct(Math.min(1, good / heart)), com.jams.relicforge.core.workshop.StageReport.tone(good / heart, 0.9, 0.7));
        b.line("distil.clean", com.jams.relicforge.core.workshop.StageReport.pct(purity), com.jams.relicforge.core.workshop.StageReport.tone(purity, 0.95, 0.85));
        cut(b, "distil.cut_in", cutIn, heads);
        if (!Double.isNaN(cutIn)) cut(b, "distil.cut_out", cutOut, tails);
        return b.build();
    }

    /** A cut's line: on time (within the tolerance), or early or late by how much of the run. */
    private void cut(com.jams.relicforge.core.workshop.StageReport.Builder b, String key, double at, double should) {
        if (Double.isNaN(at)) {
            b.line(key + ".never", "", com.jams.relicforge.core.workshop.StageReport.Tone.POOR);
            return;
        }
        double d = at - should;
        var tone = Math.abs(d) <= tolerance ? com.jams.relicforge.core.workshop.StageReport.Tone.GOOD
                : Math.abs(d) <= tolerance * 3 ? com.jams.relicforge.core.workshop.StageReport.Tone.FAIR : com.jams.relicforge.core.workshop.StageReport.Tone.POOR;
        b.line(key + (Math.abs(d) <= tolerance ? ".on" : d < 0 ? ".early" : ".late"), com.jams.relicforge.core.workshop.StageReport.pct(Math.abs(d)), tone);
    }

    /** Fewest ticks a run can honestly take: the heads drawn off at full heat. */
    public static int leastTicks() {
        return (int) (0.17 / (DRIP_MIN + DRIP_HEAT));
    }
}
