package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 step 2 (forging rework): the Grindstone Mill (Jams, Q3 A). The blade's edge is a row of {@link #SEGMENTS}
 * segments, each as keen as its shine.
 *
 * <ul>
 *   <li><b>Spin.</b> At level 1 the smith cranks the wheel (the crank input, 0..15 a tick); it slows the moment they
 *       stop. From level 2 a treadle held keeps it turning; from level 4 the wheel is powered and runs by itself.</li>
 *   <li><b>Press.</b> Pressing the blade to the wheel grinds the segment at the contact point (and a little of its
 *       neighbours). A slow wheel grinds poorly.</li>
 *   <li><b>Angle.</b> The bevel wants one angle (seeded); too flat grinds little, too steep rolls the edge over.</li>
 *   <li><b>Heat.</b> Holding one spot heats it: straw, then blue. A blued segment has lost the quench's hardness for
 *       good. From level 3 a drip cooler slows the heating.</li>
 * </ul>
 *
 * Every tick's input is logged ({@link Input#encode}, three characters) and the server replays it ({@link #replay}).
 */
public final class GrindGame {
    public static final int SEGMENTS = 16, MAX_TICKS = 600, X_STEPS = 32, ANGLE_STEPS = 16;
    public static final double RATE = 0.014, HEAT = 0.03, BLUE = 1.0;

    /** One tick's input: the crank's motion (0..15), the treadle held, the blade pressed, where (0..31) and at what angle (0..15). */
    public record Input(int crank, boolean treadle, boolean press, int x, int angle) {
        public Input {
            crank = clamp(crank, 15);
            x = clamp(x, X_STEPS - 1);
            angle = clamp(angle, ANGLE_STEPS - 1);
        }

        public String encode() {
            return "" + (char) ('@' + crank + (treadle ? 16 : 0)) + (char) ('@' + angle + (press ? 16 : 0)) + (char) ('@' + x);
        }

        public static Input decode(String s, int i) {
            int a = s.charAt(i) - '@', b = s.charAt(i + 1) - '@', c = s.charAt(i + 2) - '@';
            return new Input(a & 15, (a & 16) != 0, (b & 16) != 0, c, b & 15);
        }

        private static int clamp(int v, int max) {
            return Math.max(0, Math.min(max, v));
        }
    }

    public final int level;
    public final double window;
    /** The angle the bevel wants, 0..1 of the scroll. */
    public final double bevel;
    private final double[] keen = new double[SEGMENTS], heat = new double[SEGMENTS];
    private final boolean[] blued = new boolean[SEGMENTS];
    private double speed;
    private int ticks;
    private final List<Input> log = new ArrayList<>();

    public GrindGame(long seed, int level, double window) {
        this.level = Math.max(1, level);
        this.window = Math.max(0.5, window);
        SeededRandom r = new SeededRandom(seed).fork("grind");
        bevel = 0.3 + 0.4 * r.nextDouble();
        for (int i = 0; i < SEGMENTS; i++) keen[i] = 0.1 + 0.15 * r.nextDouble();
    }

    public void tick(Input in) {
        if (done()) return;
        ticks++;
        log.add(in);
        if (level >= 4) {
            speed = 1;
        } else {
            if (level >= 2 && in.treadle()) speed += (0.75 - speed) * 0.15;
            speed += in.crank() / 15.0 * 0.12;
            speed = Math.min(1.2, speed * 0.94);
        }
        double cool = level >= 3 ? 0.94 : 0.965;
        for (int i = 0; i < SEGMENTS; i++) heat[i] *= cool;
        if (in.press() && speed > 0.05) {
            int seg = Math.min(SEGMENTS - 1, in.x() * SEGMENTS / X_STEPS);
            double off = in.angle() / (double) (ANGLE_STEPS - 1) - bevel, tol = 0.1 * window;
            double q = Math.abs(off) <= tol ? 1 : off < 0 ? 0.3 : -0.6;
            double rate = RATE * Math.min(1, speed) * q;
            grind(seg, rate);
            grind(seg - 1, rate * 0.4);
            grind(seg + 1, rate * 0.4);
            heat[seg] += HEAT * Math.min(1.2, speed) * (level >= 3 ? 0.65 : 1);
            if (heat[seg] >= BLUE) blued[seg] = true;
        }
    }

    private void grind(int seg, double rate) {
        if (seg < 0 || seg >= SEGMENTS) return;
        keen[seg] = Math.max(0, Math.min(1, keen[seg] + rate));
    }

    public boolean done() {
        return ticks >= MAX_TICKS;
    }

    public double keen(int i) {
        return keen[i];
    }

    public double heat(int i) {
        return heat[i];
    }

    public boolean blued(int i) {
        return blued[i];
    }

    public double speed() {
        return speed;
    }

    public int ticks() {
        return ticks;
    }

    /** The share of the edge blued. */
    public double blue() {
        int n = 0;
        for (boolean b : blued) if (b) n++;
        return n / (double) SEGMENTS;
    }

    public double mean() {
        double s = 0;
        for (double k : keen) s += k;
        return s / SEGMENTS;
    }

    /** How uneven the edge is (its standard deviation). */
    public double spread() {
        double m = mean(), s = 0;
        for (double k : keen) s += (k - m) * (k - m);
        return Math.sqrt(s / SEGMENTS);
    }

    /** The edge, 0..1: keen end to end, less any blued steel. */
    public double score() {
        return Math.max(0, Math.min(1, mean() - 0.6 * spread() - 0.5 * blue()));
    }

    public StageReport report() {
        double s = score();
        return StageReport.of(s)
                .line("report.relicforge.grind.keen", StageReport.pct(mean()), StageReport.tone(mean(), 0.85, 0.6))
                .line("report.relicforge.grind.even", StageReport.pct(Math.max(0, 1 - spread() * 3)), StageReport.tone(1 - spread() * 3, 0.8, 0.5))
                .line("report.relicforge.grind.blued", StageReport.pct(blue()), blue() == 0 ? StageReport.Tone.GOOD : StageReport.Tone.POOR)
                .build();
    }

    /** The log as text lines (500 characters each). */
    public List<String> encode() {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (Input in : log) {
            b.append(in.encode());
            if (b.length() >= 498) {
                out.add(b.toString());
                b.setLength(0);
            }
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    public static GrindGame replay(long seed, int level, double window, List<String> lines) {
        GrindGame g = new GrindGame(seed, level, window);
        for (String s : lines) {
            for (int i = 0; i + 2 < s.length() && !g.done(); i += 3) {
                try {
                    g.tick(Input.decode(s, i));
                } catch (RuntimeException e) {
                    return g;
                }
            }
        }
        return g;
    }
}
