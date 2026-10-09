package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The Bellows Furnace. Each pump of the bellows pushes the temperature up; the fire cools by
 * itself, faster the hotter it is. The band the work wants isn't still: it wanders up and down the
 * gauge (two slow swells, seeded per work), so the smith has to follow it, not just hold a rhythm.
 * Each pump is a coarse push, the fire flares on its own (more with volatile elements, which also
 * narrow the band), and a flare can't be undone, only waited out.
 *
 * Every flare gives a second's warning ({@link #TELL}: the embers flicker and crackle), so a smith
 * who reads it eases off the bellows before it lands (rf187).
 *
 * Time spent in the band is the work's purity, and time in its white-hot core (the middle third)
 * counts extra: in the band for 80% of the run gives 90%, and the last tenth is the core's
 * ({@link #BAND_SHARE}, {@link #CORE_SHARE}). A second and a half past melting is a disaster: the
 * work is lost. The screen and the tests drive it the same way: {@link #pump} on input,
 * {@link #tick} twenty times a second.
 */
public final class HeatGame {
    public static final int DURATION = 300;
    public static final double CENTRE = 0.6;
    public static final double MELT = 1.0;
    public static final int MELTDOWN_TICKS = 30;
    /** How far the band wanders either side of {@link #CENTRE}. */
    public static final double DRIFT = 0.17;
    static final double PUMP = 0.055;
    static final double DAMPING = 0.86;
    static final double FULL_PURITY = 0.8;
    /** What time in the band and time in its core are worth, against {@link #FULL_PURITY} of the run (rf187). */
    static final double BAND_SHARE = 0.9, CORE_SHARE = 0.25;
    /** Ticks of warning before a flare lands (rf187). */
    public static final int TELL = 20;

    /** Half the band's width. */
    public final double half;
    public final double volatility;
    private final SeededRandom flares;
    private final double phaseA, phaseB, periodA, periodB;
    private double temp = 0.1, velocity;
    private int tick, inBand, inCore, overheat, flareIn = -1, flaresSeen, peakOverheat;
    private double flareSize;
    private boolean disaster;

    /**
     * @param volatility 0..1, from {@link Volatility}
     * @param window     the workshop tier's window, times any aids and the accessibility setting
     */
    public HeatGame(double volatility, double window, long seed) {
        this.volatility = volatility;
        this.half = Math.min(0.16, 0.06 * (1 - 0.45 * volatility) * window);
        SeededRandom rng = new SeededRandom(seed);
        this.flares = rng.fork("flares");
        SeededRandom drift = rng.fork("drift");
        this.phaseA = drift.nextDouble(0, Math.PI * 2);
        this.phaseB = drift.nextDouble(0, Math.PI * 2);
        this.periodA = drift.nextDouble(150, 210);
        this.periodB = drift.nextDouble(70, 100);
    }

    public void pump() {
        if (!done()) velocity += PUMP * (1 - DAMPING);
    }

    public void tick() {
        if (done()) return;
        if (flareIn < 0 && flares.chance(0.008 + 0.03 * volatility)) {
            flareIn = TELL;
            flareSize = flares.nextDouble(0.008, 0.016 + 0.016 * volatility);
        }
        if (flareIn >= 0 && flareIn-- == 0) {
            velocity += flareSize;
            flaresSeen++;
        }
        temp += velocity;
        velocity *= DAMPING;
        temp -= cooling(temp);
        if (temp < 0) temp = 0;
        if (inBand()) inBand++;
        if (inCore()) inCore++;
        if (temp > MELT) {
            if (++overheat >= MELTDOWN_TICKS) disaster = true;
            peakOverheat = Math.max(peakOverheat, overheat);
        } else {
            overheat = Math.max(0, overheat - 1);
        }
        tick++;
    }

    static double cooling(double t) {
        return 0.002 + 0.006 * t;
    }

    /** Where the band is centred at tick {@code t}: it starts still and swells after the first second. */
    public double centreAt(double t) {
        double ramp = Math.min(1, t / 40.0);
        double wave = 0.65 * Math.sin(phaseA + t * 2 * Math.PI / periodA) + 0.35 * Math.sin(phaseB + t * 2 * Math.PI / periodB);
        return CENTRE + DRIFT * ramp * wave;
    }

    public double centre() {
        return centreAt(tick);
    }

    public double low() {
        return centre() - half;
    }

    public double high() {
        return centre() + half;
    }

    public boolean inBand() {
        return temp >= low() && temp <= high();
    }

    /** In the band's white-hot middle third. */
    public boolean inCore() {
        return Math.abs(temp - centre()) <= half / 3;
    }

    /** Ticks until the next flare lands, or -1 if none is coming. */
    public int flareIn() {
        return flareIn;
    }

    public boolean done() {
        return tick >= DURATION || disaster;
    }

    public boolean disaster() {
        return disaster;
    }

    /** 0..1: in the band for {@link #FULL_PURITY} of the run is 90% purity; the rest is time in the core. */
    public double purity() {
        return Math.min(1, (BAND_SHARE * inBand + CORE_SHARE * inCore) / (DURATION * FULL_PURITY));
    }

    /** The results card: time in the band and in its core, flares weathered, any brush with melting. */
    public StageReport report() {
        StageReport.Builder b = StageReport.of(disaster ? 0 : purity());
        double band = tick == 0 ? 0 : inBand / (double) tick, core = tick == 0 ? 0 : inCore / (double) tick;
        b.line("heat.band", StageReport.pct(band), StageReport.tone(band, 0.8, 0.55));
        b.line("heat.core", StageReport.pct(core), StageReport.tone(core, 0.3, 0.15));
        if (flaresSeen > 0) b.line("heat.flares", flaresSeen, StageReport.Tone.PLAIN);
        if (peakOverheat > 0) b.line("heat.melting", StageReport.pct(peakOverheat / (double) MELTDOWN_TICKS), StageReport.Tone.POOR);
        return b.build();
    }

    public double temperature() {
        return temp;
    }

    /** 0..1 of the way to a meltdown. */
    public double meltdown() {
        return overheat / (double) MELTDOWN_TICKS;
    }

    public double progress() {
        return tick / (double) DURATION;
    }

    public int ticks() {
        return tick;
    }
}
