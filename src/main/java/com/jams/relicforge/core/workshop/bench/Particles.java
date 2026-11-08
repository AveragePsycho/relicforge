package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;

import java.util.ArrayList;
import java.util.List;

/**
 * The bench's loose matter (minigame visual pass): sparks off a blow, embers over a kiln, steam off a quench, drops of
 * metal, chips off a grindstone, dust, glints. Each kind falls, floats or bounces by its own simple physics, and fades
 * through its own colours; a floor line (the bench top, the anvil face) catches what falls. Seeded, so a preview plays
 * the same every run.
 */
public final class Particles {
    public enum Kind {
        /** A bright streak that falls and bounces off the floor, white to orange to dark red. */
        SPARK,
        /** A slow glowing mote that drifts up and wavers. */
        EMBER,
        /** Grey smoke that rises, spreads and thins. */
        SMOKE,
        /** White steam that bursts up fast and fades quickly. */
        STEAM,
        /** A drop of liquid (its colour given) that falls and splashes. */
        DROP,
        /** A chip or flake (its colour given) that tumbles and settles on the floor. */
        CHIP,
        /** Fine dust (its colour given) that hangs and sinks. */
        DUST,
        /** A star-shaped glint that stays put and twinkles out. */
        GLINT,
        /** A bubble in a liquid: rises, wobbles, and bursts at {@link #surface}. */
        BUBBLE
    }

    private static final class P {
        Kind kind;
        double x, y, vx, vy, size;
        int life, age, colour;
        boolean resting;
    }

    private final List<P> live = new ArrayList<>();
    private long seed;
    /** The floor's height (screen y) for falling kinds, or NaN for none. */
    public double floor = Double.NaN;
    /** The floor's left and right ends: past them things fall on through. */
    public double floorX0 = -1e9, floorX1 = 1e9;
    /** A liquid's surface (screen y) where bubbles burst, or NaN. */
    public double surface = Double.NaN;
    private static final int CAP = 400;

    public Particles(long seed) {
        this.seed = seed;
    }

    /** A random number 0 to 1. */
    public double rand() {
        seed = seed * 6364136223846793005L + 1442695040888963407L;
        return (seed >>> 11) / (double) (1L << 53);
    }

    private double spread(double s) {
        return (rand() * 2 - 1) * s;
    }

    /** One particle. {@code colour} is used by DROP, CHIP and DUST (and tints the rest when not 0). */
    public void add(Kind kind, double x, double y, double vx, double vy, int life, double size, int colour) {
        if (live.size() >= CAP) live.remove(0);
        P p = new P();
        p.kind = kind;
        p.x = x;
        p.y = y;
        p.vx = vx;
        p.vy = vy;
        p.life = Math.max(1, life);
        p.size = size;
        p.colour = colour;
        live.add(p);
    }

    /** A burst of sparks from a blow at ({@code x, y}) flung mostly upward; {@code power} 0 to 1.5. */
    public void sparks(double x, double y, double power, int count) {
        for (int i = 0; i < count; i++) {
            double a = -Math.PI / 2 + spread(1.25), sp = (1.5 + rand() * 3.5) * (0.5 + power);
            add(Kind.SPARK, x + spread(2), y, Math.cos(a) * sp, Math.sin(a) * sp, 10 + (int) (rand() * 16), 1, 0);
        }
    }

    /** Sparks thrown sideways along {@code dir} (radians), as off a grindstone or wheel. */
    public void spray(double x, double y, double dir, double speed, int count, double fan) {
        for (int i = 0; i < count; i++) {
            double a = dir + spread(fan), sp = speed * (0.6 + rand() * 0.8);
            add(Kind.SPARK, x, y, Math.cos(a) * sp, Math.sin(a) * sp, 8 + (int) (rand() * 12), 1, 0);
        }
    }

    public void embers(double x, double y, double w, int count) {
        for (int i = 0; i < count; i++) add(Kind.EMBER, x + rand() * w, y, spread(0.2), -0.3 - rand() * 0.5, 30 + (int) (rand() * 30), 1, 0);
    }

    public void smoke(double x, double y, double w, int count) {
        for (int i = 0; i < count; i++) add(Kind.SMOKE, x + rand() * w, y, spread(0.15), -0.25 - rand() * 0.35, 30 + (int) (rand() * 25), 2 + rand() * 2, 0);
    }

    public void steam(double x, double y, double w, int count) {
        for (int i = 0; i < count; i++) add(Kind.STEAM, x + rand() * w, y, spread(0.5), -0.8 - rand() * 1.4, 12 + (int) (rand() * 14), 2 + rand() * 3, 0);
    }

    /** Drops thrown up from a splash of {@code colour}. */
    public void splash(double x, double y, int colour, int count, double power) {
        for (int i = 0; i < count; i++) {
            double a = -Math.PI / 2 + spread(1.0), sp = (0.8 + rand() * 1.8) * power;
            add(Kind.DROP, x + spread(2), y, Math.cos(a) * sp, Math.sin(a) * sp, 20 + (int) (rand() * 10), 1, colour);
        }
    }

    public void chips(double x, double y, int colour, int count, double power) {
        for (int i = 0; i < count; i++) {
            double a = -Math.PI / 2 + spread(1.4), sp = (0.6 + rand() * 1.6) * power;
            add(Kind.CHIP, x, y, Math.cos(a) * sp, Math.sin(a) * sp, 40 + (int) (rand() * 30), 1 + (rand() < 0.3 ? 1 : 0), colour);
        }
    }

    public void dust(double x, double y, double w, int colour, int count) {
        for (int i = 0; i < count; i++) add(Kind.DUST, x + rand() * w, y + spread(2), spread(0.3), -0.1 - rand() * 0.2, 20 + (int) (rand() * 25), 1, colour);
    }

    /** Bubbles rising from ({@code x, y}) across {@code w}. */
    public void bubbles(double x, double y, double w, int count) {
        for (int i = 0; i < count; i++) add(Kind.BUBBLE, x + rand() * w, y, spread(0.2), -0.6 - rand() * 0.9, 40, rand() < 0.3 ? 2 : 1, 0);
    }

    public void glint(double x, double y, int colour) {
        add(Kind.GLINT, x, y, 0, 0, 10, 3, colour == 0 ? 0xFFFFFFFF : colour);
    }

    public boolean empty() {
        return live.isEmpty();
    }

    public void clear() {
        live.clear();
    }

    public void tick() {
        for (int i = live.size() - 1; i >= 0; i--) {
            P p = live.get(i);
            if (++p.age >= p.life) {
                live.remove(i);
                continue;
            }
            if (p.resting) continue;
            switch (p.kind) {
                case SPARK -> {
                    p.vy += 0.28;
                    p.vx *= 0.97;
                }
                case DROP, CHIP -> {
                    p.vy += 0.3;
                    p.vx *= 0.98;
                }
                case EMBER -> {
                    p.vx += spread(0.08);
                    p.vy = Math.max(-0.9, p.vy - 0.005);
                }
                case SMOKE -> {
                    p.vx = p.vx * 0.95 + spread(0.05);
                    p.vy *= 0.98;
                    p.size += 0.08;
                }
                case STEAM -> {
                    p.vx = p.vx * 0.9 + spread(0.15);
                    p.vy *= 0.9;
                    p.size += 0.2;
                }
                case DUST -> {
                    p.vx *= 0.92;
                    p.vy = p.vy * 0.9 + 0.03;
                }
                case GLINT -> {}
                case BUBBLE -> {
                    p.vx = p.vx * 0.8 + spread(0.25);
                    p.vy = Math.max(-2, p.vy - 0.05);
                    if (!Double.isNaN(surface) && p.y + p.vy <= surface) p.life = p.age + 1;
                }
            }
            p.x += p.vx;
            p.y += p.vy;
            if (!Double.isNaN(floor) && p.y >= floor && p.vy > 0 && p.x >= floorX0 && p.x <= floorX1) {
                p.y = floor;
                switch (p.kind) {
                    case SPARK -> {
                        if (Math.abs(p.vy) > 1.2) {
                            p.vy *= -0.35;
                            p.vx *= 0.7;
                        } else {
                            p.vy = 0;
                            p.vx *= 0.5;
                            p.life = Math.min(p.life, p.age + 4);
                        }
                    }
                    case DROP -> p.life = Math.min(p.life, p.age + 3);
                    case CHIP -> {
                        if (Math.abs(p.vy) > 1.5) {
                            p.vy *= -0.3;
                            p.vx *= 0.6;
                        } else {
                            p.resting = true;
                        }
                    }
                    default -> {}
                }
            }
        }
    }

    public void draw(Canvas c, float partial) {
        for (P p : live) {
            double t = p.age / (double) p.life;
            double x = p.x + (p.resting ? 0 : p.vx * partial), y = p.y + (p.resting ? 0 : p.vy * partial);
            int ix = (int) Math.round(x), iy = (int) Math.round(y);
            switch (p.kind) {
                case SPARK -> {
                    int col = Px.ramp(t, 0xFFFFFFE0, 0xFFFFD070, 0xFFFF8A2A, 0xC0A02810, 0x00601008);
                    // A streak along its motion, longer the faster it goes.
                    double sp = Math.hypot(p.vx, p.vy);
                    int len = (int) Math.min(5, sp);
                    for (int k = 0; k <= len; k++) {
                        int sx = (int) Math.round(x - p.vx / Math.max(0.01, sp) * k), sy = (int) Math.round(y - p.vy / Math.max(0.01, sp) * k);
                        c.fill(sx, sy, sx + 1, sy + 1, k == 0 ? col : Px.alpha(col, (col >>> 24) / 255.0 * (1 - k / (len + 1.0))));
                    }
                }
                case EMBER -> {
                    int col = Px.ramp(t, 0xFFFFC060, 0xFFFF7A20, 0x80A02810, 0x00000000);
                    c.fill(ix, iy, ix + 1, iy + 1, col);
                    if (t < 0.5) c.fill(ix - 1, iy, ix + 2, iy + 1, Px.alpha(col, 0.25));
                }
                case SMOKE -> Px.disc(c, x, y, p.size, Px.ramp(t, 0x50605A55, 0x38504A45, 0x00403A35));
                case STEAM -> Px.disc(c, x, y, p.size, Px.ramp(t, 0x90F4F4F4, 0x50E0E4E8, 0x00D0D4D8));
                case DROP -> {
                    int col = Px.alpha(p.colour, Math.min(1, 1.6 - t * 1.2));
                    c.fill(ix, iy, ix + 1, iy + 2, col);
                    c.fill(ix, iy, ix + 1, iy + 1, Px.lighter(col, 0.4));
                }
                case CHIP -> {
                    int col = Px.alpha(p.colour, Math.min(1, 2.0 - t * 2.0));
                    int s = (int) p.size;
                    c.fill(ix, iy, ix + s, iy + s, col);
                }
                case DUST -> c.fill(ix, iy, ix + 1, iy + 1, Px.alpha(p.colour, 0.6 * (1 - t)));
                case BUBBLE -> {
                    int r = (int) p.size;
                    c.fill(ix - r, iy - r, ix + r + 1, iy + r + 1, 0x70E8F4FF);
                    c.fill(ix - r, iy - r, ix - r + 1, iy - r + 1, 0xC0FFFFFF);
                }
                case GLINT -> {
                    double s = p.size * Math.sin(Math.PI * t);
                    int col = Px.alpha(p.colour, 1 - t * 0.5), r = (int) Math.round(s);
                    c.fill(ix - r, iy, ix + r + 1, iy + 1, col);
                    c.fill(ix, iy - r, ix + 1, iy + r + 1, col);
                }
            }
        }
    }
}
