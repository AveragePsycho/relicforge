package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 step 2 (forging rework): the Armourer's Stand (Jams, Q6 A). The anvil left hammer marks: dents that catch the
 * light, more the poorer the shaping. A metronome ticks every {@link #BEAT} ticks; a tap on a dent on the beat flattens
 * it, a tap off the beat leaves a new dent beside it. Then the {@link #RIVETS} rivets are peened, three strikes each,
 * each on the beat or the rivet goes in skewed. The client sends each tap ("tick,target") and the server replays them.
 */
public final class PlanishGame {
    public static final int BEAT = 16, RIVETS = 4, STRIKES = 3, MAX_TICKS = 1200, MAX_DENTS = 24;
    /** A target at or past this is a rivet ({@code RIVET + index}); below it, a dent. */
    public static final int RIVET = 100;

    /** A dent: where it sits on the plate (0..1 each way) and whether it's been flattened. */
    public static final class Dent {
        public final double x, y;
        boolean flat;

        Dent(double x, double y) {
            this.x = x;
            this.y = y;
        }

        public boolean flat() {
            return flat;
        }
    }

    public final double window;
    private final List<Dent> dents = new ArrayList<>();
    private final int[] strikes = new int[RIVETS], skew = new int[RIVETS];
    private final SeededRandom r;
    private int last = -BEAT, onBeat, offBeat;

    /** @param form the anvil's form score: a poorer shaping leaves more dents */
    public PlanishGame(long seed, double form, double window) {
        this.window = Math.max(0.5, window);
        r = new SeededRandom(seed).fork("planish");
        int n = 6 + (int) Math.round((1 - Math.max(0, Math.min(1, form))) * 8);
        for (int i = 0; i < n; i++) dents.add(new Dent(0.1 + 0.8 * r.nextDouble(), 0.1 + 0.8 * r.nextDouble()));
    }

    /** How many ticks either side of a beat still count as on it. */
    public int slack() {
        return (int) Math.round(2.5 * window);
    }

    /** Whether {@code tick} falls on the beat. */
    public boolean onBeat(int tick) {
        int m = Math.floorMod(tick, BEAT);
        return Math.min(m, BEAT - m) <= slack();
    }

    /** A tap at {@code tick} on {@code target}: true if it counted (on the beat). Taps come in order. */
    public boolean tap(int tick, int target) {
        if (done() || tick < last || tick > MAX_TICKS) return false;
        last = tick;
        boolean beat = onBeat(tick);
        if (beat) onBeat++;
        else offBeat++;
        if (target >= RIVET) {
            int i = target - RIVET;
            if (i < 0 || i >= RIVETS || strikes[i] >= STRIKES) return false;
            strikes[i]++;
            if (!beat) skew[i]++;
            return beat;
        }
        if (target < 0 || target >= dents.size() || dents.get(target).flat) return false;
        Dent d = dents.get(target);
        if (beat) {
            d.flat = true;
        } else if (dents.size() < MAX_DENTS) {
            dents.add(new Dent(clamp(d.x + (r.nextDouble() - 0.5) * 0.2), clamp(d.y + (r.nextDouble() - 0.5) * 0.2)));
        }
        return beat;
    }

    private static double clamp(double v) {
        return Math.max(0.05, Math.min(0.95, v));
    }

    public boolean done() {
        for (int s : strikes) if (s < STRIKES) return false;
        return true;
    }

    public List<Dent> dents() {
        return dents;
    }

    public int strikes(int rivet) {
        return strikes[rivet];
    }

    public int skew(int rivet) {
        return skew[rivet];
    }

    public double planish() {
        int flat = 0;
        for (Dent d : dents) if (d.flat) flat++;
        return dents.isEmpty() ? 1 : flat / (double) dents.size();
    }

    public double rivets() {
        double s = 0;
        for (int i = 0; i < RIVETS; i++) s += strikes[i] / (double) STRIKES * (1 - 0.3 * skew[i]);
        return Math.max(0, s / RIVETS);
    }

    /** The finish, 0..1: three parts smooth plate to two parts true rivets. */
    public double score() {
        return Math.max(0, Math.min(1, 0.6 * planish() + 0.4 * rivets()));
    }

    public StageReport report() {
        double s = score();
        return StageReport.of(s)
                .line("report.relicforge.planish.dents", StageReport.pct(planish()), StageReport.tone(planish(), 0.9, 0.6))
                .line("report.relicforge.planish.rivets", StageReport.pct(rivets()), StageReport.tone(rivets(), 0.9, 0.6))
                .line("report.relicforge.planish.offbeat", offBeat, offBeat == 0 ? StageReport.Tone.GOOD : StageReport.Tone.FAIR)
                .build();
    }

    public static String encode(int tick, int target) {
        return tick + "," + target;
    }

    /** Replays the taps; the log is "tick,target" entries, several to a line separated by ';'. */
    public static PlanishGame replay(long seed, double form, double window, List<String> lines) {
        PlanishGame g = new PlanishGame(seed, form, window);
        for (String line : lines) {
            for (String e : line.split(";")) {
                if (e.isEmpty()) continue;
                try {
                    String[] p = e.split(",");
                    g.tap(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                } catch (RuntimeException ex) {
                    return g;
                }
            }
        }
        return g;
    }
}
