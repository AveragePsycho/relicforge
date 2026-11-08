package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Liquid;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

import java.util.List;

/**
 * The relic Anvil (minigame visual pass): the anvil side-on on its stump, the hot work on its face drawing out strike by
 * strike (lumpy where a blow missed), cooling as the strikes add up. Under it the striker's rail: an iron rail with a
 * brass rider running along it, the mark a glowing spot on the rail, gold for the light hammer and red for the sledge. The
 * hammer the mark calls for hangs ready over the work and comes down on each strike, throwing sparks on a true blow and
 * scale on a poor one. Three true blows in a row set the anvil ringing: rings of light off its waist. The golden strike's
 * heart glints white; double time lays a hazard stripe along the rail and the rider leaves a trail.
 */
public final class AnvilView {
    private final Particles fx;
    private final Spring swing = new Spring(0.7, 0.28, 0.6), jolt = new Spring(0, 0.5, 0.4), rider = Spring.snappy(0);
    private int ringAge = 99, flashAge = 99;
    private boolean heavyShown, riderSet;

    public AnvilView(long seed) {
        fx = new Particles(seed);
    }

    private int cx, face;

    private void layout(int[] s) {
        cx = s[0] + s[2] / 2 - 6;
        face = s[1] + 52;
    }

    /** A strike landed: {@code hit} its verdict, {@code heavy} the hammer used, {@code ringing} the anvil sings. */
    public void struck(AnvilGame.Hit hit, boolean heavy, boolean ringing, double heat, int[] s) {
        layout(s);
        swing.pos = 0;
        swing.vel = 0.05;
        jolt.kick(heavy ? 1.2 : 0.7);
        heavyShown = heavy;
        double x = cx, y = face - 6;
        switch (hit) {
            case PERFECT -> {
                fx.sparks(x, y, heavy ? 0.4 : 0.25, heavy ? 12 : 8);
                fx.glint(x + 4, y - 4, 0xFFFFFFFF);
                flashAge = 0;
            }
            case GOOD -> fx.sparks(x, y, 0.15, 4);
            case MISS -> fx.chips(x, y, 0xFF3A2A20, 5, 1.0);
        }
        if (heat < 0.5) fx.chips(x, y, 0xFF2A2420, 2, 0.6);
        if (ringing) ringAge = 0;
    }

    public void tick(AnvilGame g, int[] s) {
        layout(s);
        heavyShown = g.heavy();
        swing.to(0.7).tick();
        jolt.to(0).tick();
        double bx = s[0] + 18, bw = s[2] - 36;
        double target = bx + g.marker() * bw;
        if (!riderSet) {
            rider.set(target);
            riderSet = true;
        }
        rider.pos = target;
        rider.tick();
        ringAge++;
        flashAge++;
        fx.floor = s[1] + s[3] - 6;
        fx.tick();
    }

    /** {@code hits} the strikes so far, {@code heat} the work's heat 0..1, {@code choosing} the pattern isn't picked yet. */
    public void draw(Canvas c, int[] s, AnvilGame g, List<AnvilGame.Hit> hits, double heat, boolean choosing, int[] twistColours,
                     float partial, float time) {
        layout(s);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.STONE, s[0], s[1], s[2], s[3], 161);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.45, cx - 40, s[1], 170, 0x30FFE0B0);
            // The forge's glow off to the left.
            Px.glow(c, s[0], face, 70, 50, Px.alpha(0xFFFF7A2A, 0.18 + 0.04 * Math.sin(time * 0.3)));
            drawAnvil(c, s, partial);
            if (choosing) {
                c.fill(s[0], s[1], s[0] + s[2], s[1] + s[3], 0x70000000);
                return;
            }
            drawWork(c, hits, heat);
            if (ringAge < 30) {
                for (int k = 0; k < 3; k++) {
                    double r = 8 + (ringAge + k * 6) * 1.6;
                    Px.annulus(c, cx, face + 22, r, r + 1, Px.alpha(0xFFFFF2C8, Math.max(0, 0.6 - (ringAge + k * 6) / 40.0)));
                }
            }
            drawHammer(c, g.heavy(), heat, partial);
            fx.draw(c, partial);
            drawRail(c, s, g, partial, time);
            int[] marks = new int[AnvilGame.STRIKES];
            for (int i = 0; i < marks.length; i++) {
                marks[i] = i >= hits.size() ? (g.twisted(i) ? Px.alpha(twistColours[0], 0.5) : 0)
                        : switch (hits.get(i)) {
                            case PERFECT -> ForgeKit.GOOD;
                            case GOOD -> ForgeKit.WARN;
                            case MISS -> ForgeKit.BAD;
                        };
            }
            Gauges.tally(c, s[0] + s[2] / 2 - AnvilGame.STRIKES * 6, s[1] + 124, marks, 10, 2);
        });
    }

    /** The anvil side-on: face, horn to the right, waist and feet, on an oak stump. */
    private void drawAnvil(Canvas c, int[] s, float partial) {
        double j = jolt.at(partial);
        int dy = (int) Math.round(j);
        int x0 = cx - 60, x1 = cx + 40, top = face + dy, bot = face + 15 + dy;
        int stumpTop = face + 38;
        c.fill(cx - 44, stumpTop, cx + 34, s[1] + 98, 0xFF4A3420);
        for (int i = 0; i < 6; i++) c.fill(cx - 44 + i * 14, stumpTop, cx - 43 + i * 14, s[1] + 98, 0xFF2A1C10);
        c.fill(cx - 44, stumpTop, cx + 34, stumpTop + 2, 0xFF7A5A36);
        // Waist and feet.
        Px.poly(c, new double[] {x0 + 14, x1 - 14, x1 - 30, x0 + 30}, new double[] {bot, bot, bot + 11, bot + 11}, 0xFF26282C);
        c.fill(cx - 26, bot + 11, cx + 6, bot + 17, 0xFF26282C);
        Px.poly(c, new double[] {cx - 26, cx + 6, cx + 22, cx - 42}, new double[] {bot + 17, bot + 17, stumpTop, stumpTop}, 0xFF303238);
        c.fill(cx - 26, bot + 11, cx - 25, bot + 17, 0xFF4A4E56);
        // The horn.
        Px.poly(c, new double[] {x1, x1 + 40, x1}, new double[] {top, top + 3, bot - 2}, 0xFF3A3C42);
        Px.poly(c, new double[] {x1, x1 + 40, x1}, new double[] {top, top + 3, top + 4}, 0xFF7A7E86);
        // The heel and its hardy hole.
        c.fill(x0 - 12, top, x0, top + 9, 0xFF3A3C42);
        c.fill(x0 - 12, top, x0, top + 1, 0xFF7A7E86);
        // Body and face.
        c.fill(x0 - 1, top - 1, x1 + 1, bot + 1, 0xFF101114);
        c.fill(x0, top, x1, bot, 0xFF4A4E56);
        c.fill(x0, top, x1, top + 2, 0xFF9A9EA6);
        c.fill(x0, bot - 2, x1, bot, 0xFF2E3036);
        Px.sunk(c, x0 + 4, top + 1, 3, 3, 0xFF0A0A0C);
    }

    /**
     * The work on the face: a rough lump that's squared up strike by strike into a cube (true blows square it, misses
     * leave it lumpy and bulged), glowing with its heat. As it squares, its top and side faces come out in three-quarter view.
     */
    private void drawWork(Canvas c, List<AnvilGame.Hit> hits, double heat) {
        double shaped = 0;
        int lumps = 0;
        for (AnvilGame.Hit h : hits) {
            shaped += h == AnvilGame.Hit.PERFECT ? 1 : h == AnvilGame.Hit.GOOD ? 0.6 : 0.1;
            if (h == AnvilGame.Hit.MISS) lumps++;
        }
        double f = Math.min(1, shaped / AnvilGame.STRIKES);
        int hot = Liquid.molten(Math.max(0, heat * 0.8)), body = heat > 0.15 ? Px.mix(0xFF3A3632, hot, Math.min(1, heat * 1.4)) : 0xFF3A3632;
        // From a squat round lump to a square block: half width and height, and how square its outline is.
        double a = 15 - 4 * f, b = 8 + 3 * f, n = 2 + 10 * f * f, rough = (1 - f) * 0.22 + lumps * 0.05;
        double depth = 7 * f;
        double ox = cx - 6, oy = face - b;
        if (heat > 0.3) Px.glow(c, ox, oy, a + 12, b + 10, Px.alpha(hot, 0.3 * heat));
        int k = 40;
        double[] xs = new double[k], ys = new double[k];
        for (int i = 0; i < k; i++) {
            double t = i * Math.PI * 2 / k, ct = Math.cos(t), st = Math.sin(t);
            double r = 1 + rough * (0.6 * Math.sin(3 * t + lumps * 1.7) + 0.4 * Math.sin(5 * t + 0.9 + lumps));
            xs[i] = ox + a * r * Math.signum(ct) * Math.pow(Math.abs(ct), 2 / n);
            ys[i] = Math.min(face, oy + b * r * Math.signum(st) * Math.pow(Math.abs(st), 2 / n));
        }
        // The top and right faces, coming out as it squares (back and up by depth).
        if (f > 0.35) {
            int top = Px.lighter(body, 0.3), side = Px.darker(body, 0.3);
            Px.poly(c, new double[] {ox - a, ox + a, ox + a + depth, ox - a + depth}, new double[] {oy - b, oy - b, oy - b - depth * 0.6, oy - b - depth * 0.6},
                    Px.mix(body, top, f));
            Px.poly(c, new double[] {ox + a, ox + a + depth, ox + a + depth, ox + a}, new double[] {oy - b, oy - b - depth * 0.6, face - depth * 0.6, face},
                    Px.mix(body, side, f));
        }
        Px.poly(c, xs, ys, Px.darker(body, 0.5));
        for (int i = 0; i < k; i++) {
            xs[i] = ox + (xs[i] - ox) * 0.94;
            ys[i] = oy + (ys[i] - oy) * 0.94;
        }
        Px.poly(c, xs, ys, body);
        // A lit edge along the top, scale specks as it cools.
        c.fill((int) (ox - a * 0.7), (int) (oy - b * 0.94) + 1, (int) (ox + a * 0.7), (int) (oy - b * 0.94) + 2, Px.lighter(body, 0.35));
        int specks = (int) ((1 - heat) * 8);
        for (int i = 0; i < specks; i++) {
            int sx = (int) (ox - a * 0.8 + (Px.hash(i, 1, 93) & 0xFF) / 255.0 * a * 1.6), sy = (int) (oy - b * 0.8 + (Px.hash(i, 2, 93) & 0xFF) / 255.0 * b * 1.6);
            c.fill(sx, sy, sx + 1, sy + 1, 0x90201810);
        }
    }

    /** The hammer the mark calls for, raised over the work, coming down on a strike. */
    private void drawHammer(Canvas c, boolean heavy, double heat, float partial) {
        double theta = Math.max(0, swing.at(partial));
        double len = heavy ? 70 : 58, hw = heavy ? 11 : 7, hd = heavy ? 7 : 4;
        double angle = Math.PI + theta;
        double hx = cx - 4, gripY = face - 6 - hw;
        double gripX = hx - Math.cos(angle) * len;
        double headY = gripY + Math.sin(angle) * len;
        double lift = Math.max(0, face - headY);
        Px.ellipse(c, hx, face - 4, hd + 3 + lift * 0.06, 1.5, Px.alpha(0xFF000000, Math.max(0.1, 0.45 - lift * 0.006)));
        Tools.hammer(c, gripX, gripY, angle, len, hw, hd, -1, theta < 0.05 ? Math.max(0, heat - 0.4) : 0, heavy);
    }

    /** The striker's rail: iron, the mark glowing on it, the brass rider running along. */
    private void drawRail(Canvas c, int[] s, AnvilGame g, float partial, float time) {
        int bx = s[0] + 18, bw = s[2] - 36, by = s[1] + 102, bh = 12;
        c.fill(bx - 3, by - 3, bx + bw + 3, by + bh + 3, 0xFF101114);
        c.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, 0xFF3A3C42);
        c.fill(bx, by, bx + bw, by + bh, 0xFF1A1C20);
        c.fill(bx, by, bx + bw, by + 1, 0x40000000);
        for (int k = 0; k <= 10; k++) c.fill(bx + bw * k / 10, by + bh - 3, bx + bw * k / 10 + 1, by + bh, 0xFF4A4E56);
        Surfaces.rivet(c, bx - 1, by + bh / 2 - 1);
        Surfaces.rivet(c, bx + bw - 1, by + bh / 2 - 1);
        double w = g.window;
        boolean heavy = g.heavy();
        int m0 = bx + (int) ((g.mark() - w) * bw), m1 = bx + (int) ((g.mark() + w) * bw);
        int p0 = bx + (int) ((g.mark() - w / 3) * bw), p1 = bx + (int) ((g.mark() + w / 3) * bw);
        int spot = heavy ? 0xFFE0522E : 0xFFF2C14E;
        Px.glow(c, (m0 + m1) / 2.0, by + bh / 2.0, (m1 - m0) / 2.0 + 6, bh, Px.alpha(spot, 0.3));
        c.fill(Math.max(bx, m0), by + 2, Math.min(bx + bw, m1), by + bh - 2, Px.alpha(Px.darker(spot, 0.3), 0.7));
        c.fill(Math.max(bx, p0), by + 1, Math.min(bx + bw, p1), by + bh - 1, flashAge < 6 ? 0xFFFFFFFF : spot);
        if (g.golden()) {
            int g0 = bx + (int) ((g.mark() - w / 6) * bw), g1 = bx + (int) ((g.mark() + w / 6) * bw);
            c.fill(Math.max(bx, g0), by - 2, Math.min(bx + bw, Math.max(g0 + 1, g1)), by + bh + 2, ((int) time / 3) % 2 == 0 ? 0xFFFFFFFF : 0xFFFFD86B);
            Px.glow(c, (g0 + g1) / 2.0, by + bh / 2.0, 8, Px.alpha(0xFFFFF4B0, 0.4 + 0.3 * Math.sin(time)));
        }
        if (g.doubleTime()) {
            for (int x = bx - 2; x < bx + bw + 2; x += 6) {
                int col = ((x - bx) / 6 + (int) time / 2) % 2 == 0 ? 0xFFE0A040 : 0xFF1A1C20;
                c.fill(x, by + bh + 2, Math.min(bx + bw + 2, x + 6), by + bh + 3, col);
            }
        }
        // The rider: a brass shoe on the rail, a pointer down into it.
        double rx = rider.at(partial);
        if (g.doubleTime()) for (int k = 1; k <= 4; k++) {
            double tx = rx - (rider.vel >= 0 ? 1 : -1) * k * 3;
            c.fill((int) tx, by - 1, (int) tx + 1, by + bh + 1, Px.alpha(0xFFFFC090, 0.5 - k * 0.1));
        }
        Px.raised(c, (int) rx - 4, by - 7, 9, 6, ForgeKit.BRASS);
        Px.poly(c, new double[] {rx - 2, rx + 3, rx + 0.5}, new double[] {by - 1, by - 1, by + bh}, 0xFFF0F0F0);
        // The hammer the mark wants, as a little badge over the spot.
        int hx = bx + (int) (g.mark() * bw);
        c.fill(hx, by - 16, hx + 1, by - 9, 0xFF8A6238);
        if (heavy) c.fill(hx - 4, by - 19, hx + 5, by - 15, 0xFFE0522E);
        else c.fill(hx - 2, by - 18, hx + 3, by - 16, 0xFFF2C14E);
    }
}
