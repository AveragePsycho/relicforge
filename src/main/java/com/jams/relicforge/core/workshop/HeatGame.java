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
 * who reads it eases off the bellows before it lands (rf191).
 *
 * Time spent in the band is the work's purity, and time in its white-hot core (the middle third)
 * counts extra: in the band for 80% of the run gives 90%, and the last tenth is the core's
 * ({@link #BAND_SHARE}, {@link #CORE_SHARE}). A second and a half past melting is a disaster: the
 * work is lost. The screen and the tests drive it the same way: {@link #pump} on input,
 * {@link #tick} twenty times a second.
 *
 * <p>rf490, alloys: a clutch of two or three materials melts one at a time, lowest melting point first ({@link #alloy}).
 * The run is longer by {@link #PHASE_EXTRA} a material and split into phases, one per material; each phase's band sits
 * higher up the gauge than the last and wanders less, and the band climbs to it over {@link #CLIMB} ticks that don't
 * count. Each phase's own purity is that material's melt ({@link #melts}); the stage's purity is their mean.
 *
 * <p>rf516, twists ({@link #twist}): a golden ember to hold the needle on, or a backdraft that throws the band up or
 * down the gauge after a roar ({@link #TELL} ticks). The band's preview shows the lurch coming.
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
    /** What time in the band and time in its core are worth, against {@link #FULL_PURITY} of the run (rf191). */
    static final double BAND_SHARE = 0.9, CORE_SHARE = 0.25;
    /** Ticks of warning before a flare lands (rf191). */
    public static final int TELL = 20;

    /** rf490: an alloy's run is this much longer for each material past the first. */
    public static final int PHASE_EXTRA = 120;
    /** rf490: ticks at the start of a later phase while the band climbs, not counted either way. */
    public static final int CLIMB = 30;

    /** Half the band's width. */
    public final double half;
    public final double volatility;
    private final SeededRandom flares;
    private final double phaseA, phaseB, periodA, periodB;
    private double temp = 0.1, velocity;
    private int tick, inBand, inCore, overheat, flareIn = -1, flaresSeen, peakOverheat;
    private double flareSize;
    private boolean disaster;
    /** rf490: how many materials melt in turn (1 for a plain work), and each phase's time in its band and core. */
    private final int phases;
    private final int duration;
    private final int[] phaseBand, phaseCore, phaseTicks;
    private final long seed;
    /** rf516: the twist this run meets, and which way a backdraft throws the band. */
    private TwistRun twist = TwistRun.none();
    private double lurchSign;
    /** rf516: how long a golden ember glows and a backdraft holds, and how far a backdraft throws the band. */
    public static final int EMBER_TICKS = 60, BACKDRAFT_TICKS = 80, LURCH_EASE = 16;
    public static final double LURCH = 0.08;

    /**
     * @param volatility 0..1, from {@link Volatility}
     * @param window     the workshop tier's window, times any aids and the accessibility setting
     */
    public HeatGame(double volatility, double window, long seed) {
        this(volatility, window, seed, 1);
    }

    /** rf490: an alloy's furnace, its materials melting one after another. */
    public static HeatGame alloy(double volatility, double window, long seed, int materials) {
        return new HeatGame(volatility, window, seed, Math.max(1, materials));
    }

    /** How long a furnace run with this many materials lasts, in ticks. */
    public static int duration(int materials) {
        return DURATION + PHASE_EXTRA * Math.max(0, materials - 1);
    }

    private HeatGame(double volatility, double window, long seed, int phases) {
        this.phases = phases;
        this.duration = duration(phases);
        this.phaseBand = new int[phases];
        this.phaseCore = new int[phases];
        this.phaseTicks = new int[phases];
        this.volatility = volatility;
        this.seed = seed;
        this.half = Math.min(0.16, 0.06 * (1 - 0.45 * volatility) * window);
        SeededRandom rng = new SeededRandom(seed);
        this.flares = rng.fork("flares");
        SeededRandom drift = rng.fork("drift");
        this.phaseA = drift.nextDouble(0, Math.PI * 2);
        this.phaseB = drift.nextDouble(0, Math.PI * 2);
        this.periodA = drift.nextDouble(150, 210);
        this.periodB = drift.nextDouble(70, 100);
    }

    /**
     * rf516: sets the twist this run meets (before the first tick). It comes between 30% and 60% of the way through:
     * a golden ember is held for 25 of its 60 ticks, a backdraft ridden in the band for half its hold.
     */
    public HeatGame twist(Twist t) {
        if (t == null || !t.any() || tick > 0) return this;
        int start = t.startTick(seed, (int) (duration * 0.3), (int) (duration * 0.6));
        twist = switch (t) {
            case GOLDEN_EMBER -> new TwistRun(t, start, EMBER_TICKS, 25);
            case BACKDRAFT -> new TwistRun(t, start, BACKDRAFT_TICKS, BACKDRAFT_TICKS / 2);
            default -> new TwistRun(t, start, 1, 1);
        };
        // Thrown away from where the band will be: down from the upper half, up from the lower.
        lurchSign = baseCentre(start) >= phaseCentre(phaseAt(start)) ? -1 : 1;
        return this;
    }

    public TwistRun twistRun() {
        return twist;
    }

    /** rf516: ticks until a backdraft throws the band (the roar), or -1 if none is coming within {@link #TELL}. */
    public int backdraftIn() {
        if (twist.twist != Twist.BACKDRAFT) return -1;
        int in = twist.start - tick;
        return in >= 0 && in <= TELL ? in : -1;
    }

    /** rf516: whether the golden ember glows now. */
    public boolean ember() {
        return twist.twist == Twist.GOLDEN_EMBER && twist.during(tick);
    }

    /** rf516: where the golden ember sits on the gauge at tick {@code t}: off the band's middle, inside it. */
    public double emberCentre(double t) {
        double side = twist.twist.pick(seed, 2) == 0 ? -1 : 1;
        return centreAt(t) + side * half * 0.55;
    }

    public double emberHalf() {
        return Math.max(0.015, half / 2);
    }

    public boolean onEmber() {
        return Math.abs(temp - emberCentre(tick)) <= emberHalf();
    }

    /** rf516: how far a backdraft has thrown the band at tick {@code t}. */
    double lurch(double t) {
        if (twist.twist != Twist.BACKDRAFT) return 0;
        double s = twist.start, e = s + twist.length;
        double k;
        if (t < s || t >= e + LURCH_EASE) k = 0;
        else if (t < s + LURCH_EASE) k = (t - s) / LURCH_EASE;
        else if (t < e) k = 1;
        else k = 1 - (t - e) / LURCH_EASE;
        return lurchSign * LURCH * k * k * (3 - 2 * k);
    }

    private double pumpScale = 1;

    /** Expandable stations: the kiln's bellows (1 to 3): each past the first pushes harder, quicker but coarser. */
    public HeatGame bellows(int n) {
        pumpScale = StationBody.pump(n);
        return this;
    }

    public void pump() {
        if (!done()) velocity += PUMP * pumpScale * (1 - DAMPING);
    }

    /** rf799: the bellows' lung. Squeezed, it empties {@link #SQUEEZE} of itself a tick; let go, it draws {@link #REFILL} back. */
    public static final double SQUEEZE = 0.25, REFILL = 0.12;
    /** A whole lungful is worth this many of the old pumps. */
    static final double BREATH = 3;
    private double air = 1;

    /**
     * rf799: one tick of the hand on the bellows, before {@link #tick}. Held down, the boards close and what air is left
     * in them blows into the fire (a full stroke is a roar, a short press a puff, and an empty bellows gives nothing);
     * let go, they breathe back open. So the fire is fed in strokes, sized by how long each is held.
     */
    public void squeeze(boolean held) {
        if (done()) return;
        if (held) {
            double out = Math.min(air, SQUEEZE);
            air -= out;
            velocity += PUMP * pumpScale * (1 - DAMPING) * BREATH * out;
        } else {
            air = Math.min(1, air + REFILL);
        }
    }

    /** How full the bellows are, 0 (boards shut) to 1. */
    public double air() {
        return air;
    }

    public void tick() {
        if (done()) return;
        if (flareIn < 0 && flares.chance(0.008 + 0.03 * volatility)) {
            flareIn = TELL;
            flareSize = flares.nextDouble(0.008, 0.016 + 0.016 * volatility);
        } else if (flareIn >= 0 && flareIn-- == 0) {
            velocity += flareSize;
            flaresSeen++;
        }
        temp += velocity;
        velocity *= DAMPING;
        temp -= cooling(temp);
        if (temp < 0) temp = 0;
        if (inBand()) inBand++;
        if (inCore()) inCore++;
        int ph = phase();
        if (ph == 0 || tick - phaseStart(ph) >= CLIMB) {
            phaseTicks[ph]++;
            if (inBand()) phaseBand[ph]++;
            if (inCore()) phaseCore[ph]++;
        }
        if (twist.during(tick)) twist.count(twist.twist == Twist.GOLDEN_EMBER ? onEmber() : inBand());
        if (temp > MELT) {
            if (++overheat >= MELTDOWN_TICKS) disaster = true;
            peakOverheat = Math.max(peakOverheat, overheat);
        } else {
            overheat = Math.max(0, overheat - 1);
        }
        tick++;
        if (done()) twist.finish();
    }

    static double cooling(double t) {
        return 0.002 + 0.006 * t;
    }

    /** Where the band is centred at tick {@code t}: it starts still and swells after the first second. */
    public double centreAt(double t) {
        return baseCentre(t) + lurch(t);
    }

    private double baseCentre(double t) {
        double ramp = Math.min(1, t / 40.0);
        double wave = 0.65 * Math.sin(phaseA + t * 2 * Math.PI / periodA) + 0.35 * Math.sin(phaseB + t * 2 * Math.PI / periodB);
        if (phases <= 1) return CENTRE + DRIFT * ramp * wave;
        // rf490: each material's band higher than the last, wandering less; the band climbs between them.
        int ph = phaseAt(t);
        double c = phaseCentre(ph);
        double since = t - phaseStart(ph);
        if (ph > 0 && since < CLIMB) {
            double k = since / CLIMB;
            k = k * k * (3 - 2 * k);
            c = phaseCentre(ph - 1) + (c - phaseCentre(ph - 1)) * k;
        }
        return c + DRIFT * 0.55 * ramp * wave;
    }

    /** rf490: where phase {@code i}'s band sits, before it wanders: 0.45 for the first, up to 0.75 for the last. */
    public double phaseCentre(int i) {
        return phases <= 1 ? CENTRE : 0.45 + 0.3 * i / (phases - 1.0);
    }

    /** rf490: the phase (the material melting) at tick {@code t}. */
    public int phaseAt(double t) {
        return Math.max(0, Math.min(phases - 1, (int) (t * phases / duration)));
    }

    public int phase() {
        return phaseAt(tick);
    }

    public int phases() {
        return phases;
    }

    /** How many of phase {@code i}'s ticks count toward its melt: all of it but a later phase's climb. */
    int counted(int i) {
        int end = i + 1 >= phases ? duration : phaseStart(i + 1);
        return Math.max(1, end - phaseStart(i) - (i == 0 ? 0 : CLIMB));
    }

    private int phaseStart(int i) {
        return (int) Math.ceil(i * duration / (double) phases);
    }

    /**
     * rf490: how well each material melted, in melt order: its phase's time in the band and core against
     * {@link #FULL_PURITY} of the whole phase, so it fills as the phase runs. A meltdown melts nothing.
     */
    public java.util.List<Double> melts() {
        java.util.List<Double> out = new java.util.ArrayList<>();
        for (int i = 0; i < phases; i++) {
            // Against the whole phase, not the ticks so far: a phase's first tick in the band isn't a perfect melt
            // (Jams: the purity jumped to 100% as each new material started), as the plain game counts against DURATION.
            double m = Math.min(1, (BAND_SHARE * phaseBand[i] + CORE_SHARE * phaseCore[i]) / (counted(i) * FULL_PURITY));
            out.add(disaster ? 0 : Math.round(m * 1000) / 1000.0);
        }
        return out;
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
        return tick >= duration || disaster;
    }

    public boolean disaster() {
        return disaster;
    }

    /** 0..1: in the band for {@link #FULL_PURITY} of the run is 90% purity; the rest is time in the core. */
    public double purity() {
        if (phases > 1) {
            double sum = 0;
            for (double m : melts()) sum += m;
            return twist.apply(sum / phases);
        }
        return twist.apply(Math.min(1, (BAND_SHARE * inBand + CORE_SHARE * inCore) / (DURATION * FULL_PURITY)));
    }

    /** The results card: time in the band and in its core, flares weathered, any brush with melting. */
    public StageReport report() {
        StageReport.Builder b = StageReport.of(disaster ? 0 : purity());
        double band = tick == 0 ? 0 : inBand / (double) tick, core = tick == 0 ? 0 : inCore / (double) tick;
        b.line("heat.band", StageReport.pct(band), StageReport.tone(band, 0.8, 0.55));
        b.line("heat.core", StageReport.pct(core), StageReport.tone(core, 0.3, 0.15));
        if (flaresSeen > 0) b.line("heat.flares", flaresSeen, StageReport.Tone.PLAIN);
        if (phases > 1) {
            int clean = 0;
            for (double m : melts()) if (m >= com.jams.relicforge.core.artifact.Alloying.INCLUSION) clean++;
            b.line("heat.clean", clean + "/" + phases, clean == phases ? StageReport.Tone.GOOD : StageReport.Tone.POOR);
        }
        twist.report(b);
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
        return tick / (double) duration;
    }

    public int ticks() {
        return tick;
    }
}
