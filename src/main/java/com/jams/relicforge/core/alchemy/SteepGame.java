package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.List;
import java.util.Map;

/**
 * The crucible (rf113). The brew swirls through the colours of the wheel; each reagent blooms at its own hue. Drop
 * the next reagent in when the brew's colour matches its bloom. Meanwhile the brew foams, faster when it's volatile
 * and when its aspects clash (opposites like mend and rot): keep stirring to beat the foam down, or it boils over,
 * which costs potency (not the brew).
 *
 * Score is potency: the mean timing of the drops, less a fifth for each boil-over. Driven like the forge games:
 * {@link #stir} with the rod's speed, then {@link #tick}, twenty times a second; {@link #drop} on input.
 */
public final class SteepGame {
    /** Most ticks a steep may take: whatever isn't in by then goes in cold (scored nothing). */
    public static final int LIMIT = 900;
    /** Ticks for the colour to go once round the wheel (calm brew). */
    public static final double CYCLE = 150;

    public final List<Double> blooms;
    public final double volatility;
    public final int clashes;
    /** How close (as a share of the wheel) a drop must be to its bloom to count as on it. */
    public final double tolerance;
    private final double speed, wobble, foamRate;
    private final double[] accuracy;
    private double hue, foam;
    private int index, t, boilovers;

    public SteepGame(List<Double> blooms, double volatility, int clashes, double window, long seed) {
        this.blooms = List.copyOf(blooms);
        this.volatility = volatility;
        this.clashes = clashes;
        this.tolerance = Math.min(0.09, 0.035 * window);
        SeededRandom rng = new SeededRandom(seed).fork("steep");
        this.hue = rng.nextDouble();
        this.wobble = rng.nextDouble(0, Math.PI * 2);
        this.speed = (1 + 0.5 * volatility) / CYCLE;
        this.foamRate = 0.0012 + 0.004 * volatility + 0.0025 * clashes;
        this.accuracy = new double[blooms.size()];
    }

    /** Opposed aspect pairs in a brew's weights (both sides at least {@link Brewing#MIN_WEIGHT}). */
    public static int clashes(Map<String, Double> weights) {
        int n = 0;
        for (Map.Entry<String, String> e : Aspects.OPPOSITE.entrySet()) {
            if (e.getKey().compareTo(e.getValue()) >= 0) continue; // each pair once
            if (weights.getOrDefault(e.getKey(), 0.0) >= Brewing.MIN_WEIGHT && weights.getOrDefault(e.getValue(), 0.0) >= Brewing.MIN_WEIGHT) n++;
        }
        return n;
    }

    /** The rod moved {@code speed} radians round the pot this tick. */
    public void stir(double speed) {
        if (done()) return;
        foam = Math.max(0, foam - 0.012 * Math.min(1, Math.abs(speed) / 0.3));
    }

    public void tick() {
        if (done()) return;
        t++;
        hue = (hue + speed * (1 + 0.3 * Math.sin(wobble + t / 31.0))) % 1;
        foam += foamRate * (1 + index * 0.15);
        if (foam >= 1) {
            boilovers++;
            foam = 0.35;
        }
    }

    /** Drops the next reagent in now. */
    public void drop() {
        if (done()) return;
        double d = distance(hue, blooms.get(index));
        accuracy[index] = d <= tolerance ? 1 - 0.2 * d / tolerance : Math.max(0, 0.75 - (d - tolerance) / (tolerance * 3));
        index++;
        foam = Math.min(0.95, foam + 0.06);
    }

    /** Distance round the colour wheel, 0..0.5. */
    public static double distance(double a, double b) {
        double d = Math.abs(a - b) % 1;
        return Math.min(d, 1 - d);
    }

    public boolean done() {
        return index >= blooms.size() || t >= LIMIT;
    }

    public double hue() {
        return hue;
    }

    public double foam() {
        return foam;
    }

    public int boilovers() {
        return boilovers;
    }

    public int index() {
        return index;
    }

    public int ticks() {
        return t;
    }

    public double accuracy(int i) {
        return accuracy[i];
    }

    /** Potency: the drops' mean timing, a fifth less for each boil-over (down to two fifths). */
    public double score() {
        if (blooms.isEmpty()) return 1;
        double sum = 0;
        for (double a : accuracy) sum += a;
        return Math.max(0, Math.min(1, sum / accuracy.length * Math.max(0.4, 1 - 0.2 * boilovers)));
    }

    /** The results card (rf187): drops on their bloom, and boil-overs. */
    public com.jams.relicforge.core.workshop.StageReport report() {
        var b = com.jams.relicforge.core.workshop.StageReport.of(score());
        int good = 0;
        for (double a : accuracy) if (a >= 0.85) good++;
        b.line("steep.drops", good + "/" + accuracy.length, com.jams.relicforge.core.workshop.StageReport.tone(good / (double) Math.max(1, accuracy.length), 0.99, 0.6));
        if (boilovers > 0) b.line("steep.boilovers", boilovers, com.jams.relicforge.core.workshop.StageReport.Tone.POOR);
        return b.build();
    }

    /** Fewest ticks a steep can honestly take: a few per drop. */
    public static int leastTicks(int reagents) {
        return reagents * 4;
    }
}
