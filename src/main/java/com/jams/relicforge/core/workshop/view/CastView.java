package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.CastGame;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Liquid;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

import java.util.ArrayList;
import java.util.List;

/**
 * The Casting Forge's skim and pour (minigame visual pass), as the things themselves.
 *
 * <p><b>Skim:</b> looking down into the crucible: the melt rolls with slow convection, dross floats on it as crusty
 * clumps that bob, and the skimmer (a perforated spoon) follows the mouse on a spring. Taking a fleck lifts it on the
 * spoon, and the smith carries it out over the slag bucket by the kiln to tip it in.
 *
 * <p><b>Pour:</b> rf792: the crucible is carried by its long shank over the mold and tipped by hand: it slides along
 * the bench and leans about its lip on the game's springs ({@link CastGame#x}, {@link CastGame#tilt}), heavy while
 * full. The stream arcs from the lip and throws further the harder it runs; where it lands is where it lands, in the
 * pour cup or splashing on the flask beside it. The mold is a sand mold cut away to show the channel filling from its
 * foot, its rising surface rippled by the stream. Too fast and the cup brims and splashes over; too slow and the front
 * dulls and grows a skin, and a cold shut leaves a dark seam.
 */
public final class CastView {
    private final Particles fx;
    private final Spring tip = Spring.heavy(0), cup = Spring.snappy(0);
    private final Spring skimX = new Spring(0, 0.3, 0.6), skimY = new Spring(0, 0.3, 0.6);
    private final Liquid.Pool surface = new Liquid.Pool(24);
    private final List<Double> seams = new ArrayList<>();
    private int lastShuts;
    /** The lifted fleck riding the spoon, ticks since it was taken (-1 for none). */
    private boolean carrying;
    private int liftAge;
    private final List<double[]> slag = new ArrayList<>();
    private boolean lumen;
    private int tint = -1;

    public CastView(long seed) {
        fx = new Particles(seed);
    }

    /** A relic's lumen pour: violet-white light instead of ember. */
    public CastView lumen(boolean on) {
        lumen = on;
        return this;
    }

    /** The metal's own colour (0xRRGGBB), or -1. */
    public CastView tint(int rgb) {
        tint = rgb;
        return this;
    }

    private int melt(double heat) {
        return lumen ? Px.mix(0xFF4A3A70, 0xFFF4EEFF, heat) : Liquid.molten(heat, tint);
    }

    // --- the skim ----------------------------------------------------------------------------------

    /** Where a fleck at ({@code u, v}) 0..1 floats in the skim's {@code pool} box (the screen's hit test uses this too). */
    public static double[] fleck(int[] pool, double u, double v) {
        double cx = pool[0] + pool[2] / 2.0, cy = pool[1] + pool[3] / 2.0;
        double rx = pool[2] / 2.0 - 10, ry = pool[3] / 2.0 - 8;
        double a = (u - 0.5) * 2, b = (v - 0.5) * 2;
        // Squeeze the square into the crucible's round mouth.
        double k = Math.sqrt(Math.max(0, 1 - 0.5 * b * b)), l = Math.sqrt(Math.max(0, 1 - 0.5 * a * a));
        return new double[] {cx + a * k * rx * 0.85, cy + b * l * ry * 0.85};
    }

    /** The skimmer chases the mouse. */
    public void aim(double x, double y) {
        skimX.to(x);
        skimY.to(y);
    }

    /** The slag bucket beside the crucible (x, y, w, h): carrying a fleck over it tips it in. */
    public static int[] bucket(int[] pool) {
        return new int[] {pool[0] + pool[2] + 16, pool[1] + pool[3] - 40, 36, 40};
    }

    /** A fleck lifted out at ({@code x, y}): it rides the spoon until it's carried over the bucket. */
    public void picked(double x, double y) {
        carrying = true;
        liftAge = 0;
        fx.splash(x, y, melt(0.9), 5, 0.8);
    }

    /** The carried fleck tipped into the bucket at {@code pool}'s side. */
    public void dropped(int[] pool) {
        carrying = false;
        int[] b = bucket(pool);
        slag.add(new double[] {b[0] + 8 + fx.rand() * (b[2] - 16), b[1] + 6 - Math.min(5, slag.size() * 0.6)});
        fx.dust(b[0] + 6, b[1] + 2, b[2] - 12, 0xFF5A4030, 4);
        fx.chips(b[0] + b[2] / 2.0, b[1] + 2, 0xFF3A2A1E, 2, 0.6);
    }

    /** The carried fleck slid back into the melt (the skim ended with it still on the spoon). */
    public void spilled() {
        carrying = false;
    }

    public void tickSkim(int[] pool) {
        skimX.tick();
        skimY.tick();
        if (carrying) liftAge++;
        if (fx.rand() < 0.3) fx.smoke(pool[0] + 20, pool[1] + 4, pool[2] - 40, 1);
        if (fx.rand() < 0.2) fx.embers(pool[0] + 20, pool[1] + pool[3] / 2.0, pool[2] - 40, 1);
        fx.tick();
    }

    /**
     * The skim. {@code dross} are the flecks' (u, v, ...) and {@code skimmed} which are gone; {@code left} 0..1 is how
     * much of the skim's time remains (the melt's surface starts to film over as it runs out).
     */
    public void drawSkim(Canvas c, int[] s, int[] pool, double[][] dross, boolean[] skimmed, double purity, double left, float partial, float time) {
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.KILN, s[0], s[1], s[2], s[3], 17);
            double cx = pool[0] + pool[2] / 2.0, cy = pool[1] + pool[3] / 2.0, rx = pool[2] / 2.0, ry = pool[3] / 2.0;
            // The crucible's rim, seen from above: a thick clay ring, lit on its far side.
            Px.ellipse(c, cx + 2, cy + 4, rx + 6, ry + 6, 0x80000000);
            Px.ellipse(c, cx, cy, rx + 5, ry + 5, 0xFF2A1410);
            Px.ellipse(c, cx, cy, rx + 4, ry + 4, 0xFF8A5A3A);
            Px.ellipse(c, cx, cy - 1, rx, ry, 0xFFB07A50);
            Px.ellipse(c, cx, cy + 1, rx - 1, ry - 1, 0xFF4A2A1A);
            // The melt: a deep orange body, brighter cells rolling over it, dark veins of skin between them.
            double heat = 0.55 + 0.2 * purity;
            Px.ellipse(c, cx, cy + 1, rx - 3, ry - 3, melt(heat - 0.25));
            c.clip((int) (cx - rx + 3), (int) (cy - ry + 3), (int) (rx * 2 - 6), (int) (ry * 2 - 6));
            for (int i = 0; i < 14; i++) {
                double a = time * 0.02 * (i % 2 == 0 ? 1 : -1) + i * 0.9, rr = 0.15 + 0.75 * ((i * 0.37) % 1);
                double bx = cx + Math.cos(a) * rx * rr * 0.8, by = cy + Math.sin(a * 1.3) * ry * rr * 0.75;
                double pulse = 0.5 + 0.5 * Math.sin(time * 0.15 + i);
                Px.ellipse(c, bx, by, 9 + i % 3 * 5, 4 + i % 2 * 3, Px.alpha(melt(heat + 0.05), 0.55 + 0.3 * pulse));
                Px.ellipse(c, bx - 1, by - 1, 4 + i % 3 * 2, 1.5 + i % 2, Px.alpha(melt(1), 0.5 * pulse));
            }
            for (int i = 0; i < 7; i++) {
                double y0 = cy - ry * 0.6 + i * ry * 0.2, ph = time * 0.03 + i * 2.1;
                for (int k = 0; k < 24; k++) {
                    double x = cx - rx + k * rx / 12.0, y = y0 + Math.sin(ph + k * 0.5) * 4 + Math.sin(k * 1.7 + i) * 2;
                    c.fill((int) x, (int) y, (int) x + 3, (int) y + 1, Px.alpha(melt(heat - 0.45), 0.5));
                }
            }
            c.unclip();
            // A skin creeping in from the rim as the time runs out.
            if (left < 0.5) Px.annulus(c, cx, cy + 1, (rx - 3) * (0.6 + left * 0.8), rx - 3, Px.alpha(0xFF3A1A10, (0.5 - left) * 1.2));
            Px.glow(c, cx, cy, rx, ry, Px.alpha(melt(1), 0.25));
            for (int i = 0; i < dross.length; i++) {
                if (skimmed[i]) continue;
                double[] p = fleck(pool, dross[i][0], dross[i][1]);
                double bob = Math.sin(time * 0.25 + i * 1.9) * 0.8;
                drawFleck(c, p[0], p[1] + bob, i);
            }
            drawBucket(c, pool, time);
            fx.draw(c, partial);
            drawSkimmer(c, partial);
            // The time left: the rail at the foot.
            int rx0 = s[0] + 16, ry0 = s[1] + s[3] - 12, rw = s[2] - 32;
            Gauges.rail(c, rx0, ry0, rw, 4);
            c.fill(rx0, ry0 + 1, rx0 + (int) Math.round(rw * Math.max(0, left)), ry0 + 3, 0x80FFB060);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.2, cx, cy, rx * 1.6, Px.alpha(melt(1), 0.2));
        });
    }

    private void drawFleck(Canvas c, double x, double y, int seed) {
        Px.ellipse(c, x, y + 1, 5, 3, 0x60000000);
        Px.ellipse(c, x, y, 5, 3.2, 0xFF2A1A12);
        Px.ellipse(c, x - 1, y - 0.5, 3, 1.8, 0xFF4A3424);
        c.fill((int) x + (seed % 3) - 1, (int) y - 1, (int) x + (seed % 3), (int) y, 0xFF6A5040);
        c.fill((int) x + 2, (int) y + 1, (int) x + 3, (int) y + 2, 0xFF140C08);
    }

    /** The slag bucket: an iron pail with hoops, what's been skimmed heaped in its mouth. */
    private void drawBucket(Canvas c, int[] pool, float time) {
        int[] b = bucket(pool);
        int x = b[0], y = b[1], w = b[2], h = b[3];
        Px.ellipse(c, x + w / 2.0 + 2, y + h, w / 2.0 + 2, 4, 0x70000000);
        Px.poly(c, new double[] {x, x + w, x + w - 4, x + 4}, new double[] {y + 4, y + 4, y + h, y + h}, 0xFF101114);
        Px.poly(c, new double[] {x + 1, x + w - 1, x + w - 5, x + 5}, new double[] {y + 4, y + 4, y + h - 1, y + h - 1}, 0xFF4A4E56);
        Px.poly(c, new double[] {x + 1, x + 6, x + 9, x + 5}, new double[] {y + 4, y + 4, y + h - 1, y + h - 1}, 0xFF6A6E76);
        c.fill(x + 2, y + 12, x + w - 2, y + 14, 0xFF2A2C30);
        c.fill(x + 4, y + h - 9, x + w - 4, y + h - 7, 0xFF2A2C30);
        Px.ellipse(c, x + w / 2.0, y + 4, w / 2.0, 4, 0xFF2A2C30);
        Px.ellipse(c, x + w / 2.0, y + 4, w / 2.0 - 2, 3, 0xFF140C08);
        for (double[] sl : slag) drawFleck(c, sl[0], sl[1], (int) sl[0]);
        // The bail handle, and a glow inviting the spoon when it's loaded.
        Px.arc(c, x + w / 2.0, y + 4, w / 2.0 + 1, w / 2.0 + 2, Math.PI, Math.PI * 2, 0xFF6A6E76);
        if (carrying) Px.glow(c, x + w / 2.0, y + 4, w / 2.0 + 4, 8, Px.alpha(0xFFFFC080, 0.18 + 0.08 * Math.sin(time * 0.4)));
    }

    /** The skimmer: a long iron handle to a perforated bowl, held at the mouse. */
    private void drawSkimmer(Canvas c, float partial) {
        double x = skimX.at(partial), y = skimY.at(partial);
        double lift = carrying ? Math.min(1, liftAge / 6.0) : 0;
        double hx = x + 46, hy = y + 34 - lift * 20;
        double by = y - lift * 4, bx = x;
        Tools.rod(c, bx + 7, by + 3, hx, hy, 1.6, 0xFF5A5E66);
        Px.ellipse(c, bx + 2, by + 4, 10, 5, 0x50000000);
        Px.ellipse(c, bx, by + 1, 10, 6, 0xFF101114);
        Px.ellipse(c, bx, by, 9, 5.2, 0xFF7A7E86);
        Px.ellipse(c, bx, by - 0.5, 7, 3.6, 0xFF3A3C42);
        for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j += 2) if (Math.abs(i) + Math.abs(j) < 3)
            c.fill((int) Math.round(bx + i * 2.5), (int) Math.round(by + j * 1.2), (int) Math.round(bx + i * 2.5) + 1, (int) Math.round(by + j * 1.2) + 1, 0xFF101114);
        c.fill((int) bx - 6, (int) by - 4, (int) bx + 2, (int) by - 3, 0x60FFFFFF);
        if (carrying) {
            drawFleck(c, bx, by - 2, 3);
            // Still hot off the melt: a faint glow under it, a wisp of smoke.
            Px.glow(c, bx, by - 2, 7, 0x30FF8A30);
        }
        Tools.handle(c, hx, hy, Math.atan2(hy - by, hx - bx), 14, 1.4);
    }

    // --- the pour ----------------------------------------------------------------------------------

    /** Positions inside the scene, shared by tick and draw. */
    private double lipX, lipY;
    private int mx, my, mh, mw, cupY;

    /** The bench along which the pot is carried: its left end and length, in scene pixels. */
    private static double trackX0(int[] s) {
        return s[0] + 20;
    }

    private static double trackW(int[] s) {
        return s[2] - 40;
    }

    /** A point on screen as a place along the bench, 0..1 (where the hand holds the pot). */
    public static double along(int[] s, double px) {
        return Math.max(0, Math.min(1, (px - trackX0(s)) / trackW(s)));
    }

    private static double benchX(int[] s, double along) {
        return trackX0(s) + along * trackW(s);
    }

    private double landX;

    private void layout(int[] s, CastGame g) {
        lipX = benchX(s, g.x() + CastGame.LIP * g.tilt());
        lipY = s[1] + 52;
        landX = benchX(s, g.landing());
        mw = 40;
        mx = (int) Math.round(benchX(s, CastGame.CUP));
        my = s[1] + 76;
        mh = s[1] + s[3] - 30 - my;
        cupY = my - 8;
    }

    public void tickPour(CastGame g, double tilt, int[] s) {
        layout(s, g);
        tip.to(tilt).tick();
        double flow = g.flow() / CastGame.MAX_FLOW, ideal = g.ideal() / CastGame.MAX_FLOW;
        // The cup brims when the pour runs faster than the channel can take.
        double brim = ideal <= 0 ? 0 : Math.max(0, Math.min(1, (flow / Math.max(0.05, ideal) - 1.2) * 1.5));
        cup.to(g.done() ? 0 : brim).tick();
        surface.tick();
        if (flow > 0.02 && !g.done()) surface.pouring(0.5, 0.7 + flow);
        if (g.shuts() > lastShuts) {
            seams.add(g.fill());
            lastShuts = g.shuts();
            fx.smoke(mx - 10, levelY(g.fill()) - 2, 20, 6);
        }
        if (g.spill() > 0 && cup.pos > 0.6 && fx.rand() < 0.6) fx.splash(mx + (fx.rand() < 0.5 ? -9 : 9), cupY - 2, melt(1), 2, 1.1);
        if (flow > 0.05 && !g.done() && fx.rand() < 0.5) fx.sparks(mx, levelY(g.fill()), 0.15, 1);
        // A stream that misses the cup splashes where it lands: on the flask's top, or the bench beyond it.
        if (flow > 0.02 && !g.done() && Math.abs(g.landing() - CastGame.CUP) > g.cupHalf()) {
            double ground = Math.abs(landX - mx) < mw + 12 ? cupY - 5 : s[1] + s[3] - 20;
            fx.splash(landX, ground, melt(0.9), 2, 0.9);
            if (fx.rand() < 0.3) fx.sparks(landX, ground, 0.3, 2);
            if (fx.rand() < 0.4) fx.smoke(landX - 3, ground - 2, 6, 1);
        }
        if (fx.rand() < 0.25) fx.smoke(mx - 6, levelY(g.fill()) - 3, 12, 1);
        fx.floor = s[1] + s[3] - 14;
        fx.tick();
    }

    private int levelY(double fill) {
        return my + mh - (int) Math.round(Math.max(0, Math.min(1, fill)) * mh);
    }

    public void drawPour(Canvas c, int[] s, CastGame g, double[] profile, float partial, float time) {
        layout(s, g);
        c.batch(() -> {
            // The wall behind: kiln brick on the left where the kiln stands, the room's dark beyond.
            Surfaces.fill(c, Surfaces.Kind.KILN, s[0], s[1], s[2], s[3] - 20, 23);
            Surfaces.fill(c, Surfaces.Kind.OAK, s[0], s[1] + s[3] - 20, s[2], 20, 5);
            Surfaces.ledge(c, s[0], s[1] + s[3] - 20, s[2], 0xFF7A5A36);
            drawMold(c, g, profile, partial, time);
            drawCrucible(c, g, partial, time);
            fx.draw(c, partial);
            double heat = 0.5 + 0.5 * g.front();
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.3, mx, levelY(g.fill()), 90, Px.alpha(melt(heat), 0.22));
        });
    }

    private void drawCrucible(Canvas c, CastGame g, float partial, float time) {
        double t = Math.max(0, Math.min(1, g.tilt()));
        double angle = t * 1.15;
        double w = 42, h = 36;
        // Pivot at the lip: the pot's base sits where the lip offset, turned, puts it.
        double ox = w / 2 + 3, oy = -h - 1;
        double bx = lipX - (ox * Math.cos(angle) - oy * Math.sin(angle));
        double by = lipY - (ox * Math.sin(angle) + oy * Math.cos(angle));
        // A chain from the hoist overhead takes some of the weight at the lip.
        for (int k = 0; k < 7; k++) {
            double cy0 = lipY - 46 + k * 6.5;
            Px.ellipse(c, lipX + 3, cy0, k % 2 == 0 ? 1.5 : 1, 3, 0xFF5A5C62);
        }
        double fill = Math.max(0.06, g.metal() * 0.9);
        double[] lip = Tools.crucible(c, bx, by, angle, w, h, fill, melt(0.9));
        // The shank the smith leans on, out of the pot's far side.
        double sx = bx - Math.cos(angle) * (w / 2) + Math.sin(angle) * (h * 0.5), sy = by - Math.sin(angle) * (w / 2) - Math.cos(angle) * (h * 0.5);
        Tools.rod(c, sx, sy, sx - Math.cos(angle) * 22, sy - Math.sin(angle) * 22, 1.5, 0xFF4A4E56);
        Tools.handle(c, sx - Math.cos(angle) * 22, sy - Math.sin(angle) * 22, angle + Math.PI, 13, 1.6);
        Px.disc(c, lipX + 3, lipY - 2, 3, 0xFF2A2C30);
        Px.disc(c, lipX + 2.5, lipY - 2.5, 1, 0xFFA0A4AC);
        // The stream from the lip, down into the cup, its strands running down.
        double flow = g.flow() / CastGame.MAX_FLOW;
        if (flow > 0.01 && !g.done()) {
            double ideal = g.ideal() / CastGame.MAX_FLOW;
            double steady = ideal <= 0 ? 1 : Math.min(1, flow / Math.max(0.05, ideal));
            boolean in = Math.abs(g.landing() - CastGame.CUP) <= g.cupHalf();
            double endY = in ? levelCup(g) : Math.abs(landX - mx) < mw + 12 ? cupY - 5 : lipY + 140;
            drawStream(c, lip[0], lip[1], landX, endY, flow, melt(0.55 + 0.45 * steady), time);
        } else if (t > 0.05) {
            Liquid.lip(c, lip[0], lip[1], t * 2, melt(0.8));
        }
    }

    /**
     * The stream thrown from the lip: it leaves sideways at the speed it runs and falls, so it arcs out and down to
     * where it lands, thinning as it falls; a trickle breaks into beads.
     */
    private void drawStream(Canvas c, double x0, double y0, double x1, double y1, double flow, int colour, float time) {
        int n = (int) Math.max(8, (y1 - y0) / 2);
        double px = x0, py = y0;
        for (int i = 1; i <= n; i++) {
            double u = i / (double) n;
            double x = x0 + (x1 - x0) * Math.sqrt(u), y = y0 + (y1 - y0) * u;
            double half = Math.max(0.5, (0.8 + flow * 2.2) / Math.sqrt(1 + u * 3));
            if (flow < 0.25 && u > 0.35 && Math.sin((y - time * 3.5) * 0.4) < 0.1) {
                px = x;
                py = y;
                continue;
            }
            Px.capsule(c, px, py, x, y, half, colour);
            if (half > 1) Px.capsule(c, px - half * 0.4, py, x - half * 0.4, y, 0.4, Px.lighter(colour, 0.4));
            px = x;
            py = y;
        }
    }

    private double levelCup(CastGame g) {
        return cupY + 4 - cup.pos * 4;
    }

    private void drawMold(Canvas c, CastGame g, double[] profile, float partial, float time) {
        int left = mx - mw - 10, right = mx + mw + 10, top = cupY - 4, bottom = my + mh + 8;
        // The flask: a wooden box of packed sand, cut away to show the channel.
        c.fill(left - 3, top - 1, right + 3, bottom + 1, 0xFF1A120C);
        for (int side = 0; side < 2; side++) {
            int fx = side == 0 ? left - 2 : right - 2;
            c.fill(fx, top, fx + 4, bottom, 0xFF5A3E22);
            c.fill(fx, top, fx + 1, bottom, 0xFF8A6A42);
            Surfaces.rivet(c, fx + 1, top + 4);
            Surfaces.rivet(c, fx + 1, bottom - 6);
        }
        c.fill(left + 2, top, right - 2, bottom, 0xFF967E60);
        for (int k = 0; k < (right - left) * (bottom - top) / 14; k++) {
            int sx = left + 2 + (Px.hash(k, 1, 9) & 0x7FFF) % Math.max(1, right - left - 4), sy = top + (Px.hash(k, 2, 9) & 0x7FFF) % Math.max(1, bottom - top);
            c.fill(sx, sy, sx + 1, sy + 1, (k & 1) == 0 ? 0xFF7A6448 : 0xFFB09A78);
        }
        // The cut-away channel, mirrored about the centre, filled from the foot.
        int cols = Mold.COLUMNS, colH = Math.max(1, mh / cols);
        int filledTop = levelY(g.fill());
        double front = g.front();
        for (int i = 0; i < cols; i++) {
            int y0 = my + mh - (i + 1) * colH, y1 = y0 + colH;
            int half = (int) Math.round(profile[i] * mw);
            if (half <= 0) continue;
            c.fill(mx - half - 1, y0, mx + half + 1, y1, 0xFF4A3A28);
            c.fill(mx - half, y0, mx + half, y1, 0xFF1A120C);
            if (y1 <= filledTop) continue;
            int ft = Math.max(y0, filledTop);
            // Below the front the metal has set to a dull glow, darker the further down.
            double depth = (my + mh - ft) / (double) Math.max(1, mh);
            int colour = melt(Math.max(0.1, front * 0.85 - (filledTop < y0 ? (y0 - filledTop) / (double) mh : 0) * 0.9));
            c.fill(mx - half, ft, mx + half, y1, colour);
            if (depth > 1) c.fill(mx - half, ft, mx + half, y1, 0x20000000);
        }
        // The front: a live surface across the channel where it is now.
        if (g.fill() > 0 && g.fill() < 1) {
            int ci = Math.min(cols - 1, (int) (g.fill() * cols));
            int half = (int) Math.round(profile[ci] * mw);
            if (half > 1) {
                c.clip(mx - half, filledTop - 4, half * 2, 10);
                surface.draw(c, mx - half, filledTop, half * 2, filledTop + 5, melt(front), melt(front * 0.7), true);
                c.unclip();
                // A skin grows on a dull front: dark specks across it.
                if (front < 0.7) {
                    for (int k = 0; k < (int) ((0.7 - front) * 20); k++) {
                        int sx = mx - half + (Px.hash(k, ci, 3) & 0x7FFF) % Math.max(1, half * 2);
                        c.fill(sx, filledTop, sx + 2, filledTop + 1, 0xFF2A1410);
                    }
                }
            }
        }
        // Cold shuts: dark seams where a skinned front was met.
        for (double seam : seams) {
            int sy = levelY(seam);
            int ci = Math.min(cols - 1, (int) (seam * cols));
            int half = (int) Math.round(profile[ci] * mw);
            c.fill(mx - half, sy, mx + half, sy + 1, 0xFF1A0A06);
        }
        // The pour cup and its runner down to the channel.
        double brim = cup.pos;
        Px.poly(c, new double[] {mx - 11, mx + 11, mx + 4, mx - 4}, new double[] {cupY - 4, cupY - 4, cupY + 6, cupY + 6}, 0xFF4A3A28);
        Px.poly(c, new double[] {mx - 9, mx + 9, mx + 3, mx - 3}, new double[] {cupY - 3, cupY - 3, cupY + 6, cupY + 6}, 0xFF1A120C);
        c.fill(mx - 2, cupY + 6, mx + 2, my, 0xFF1A120C);
        double flow = g.flow() / CastGame.MAX_FLOW;
        if (flow > 0.01 && !g.done()) {
            c.fill(mx - 2, cupY + 6, mx + 2, Math.max(cupY + 6, filledTop), melt(0.8));
            int lv = (int) Math.round(cupY + 5 - brim * 8);
            Px.poly(c, new double[] {mx - 3 - brim * 6, mx + 3 + brim * 6, mx + 3, mx - 3}, new double[] {lv, lv, cupY + 6, cupY + 6}, melt(0.9));
            if (brim > 0.85) {
                c.fill(mx - 12, cupY - 4, mx - 9, cupY + 2, melt(0.9));
                c.fill(mx + 9, cupY - 4, mx + 12, cupY + 2, melt(0.9));
            }
        }
    }
}
