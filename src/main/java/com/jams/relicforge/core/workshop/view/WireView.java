package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.WireGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Wire Bench (minigame visual pass): an iron draw plate bolted upright at the bench's end, its holes stepping down in
 * size, the live one rimmed bright. The wire runs from it to a banded oak drum that winds it on as the crank turns. The
 * wire hangs in a loose curve until it's drawn taut, then hums (it trembles as the strain climbs), runs once it bites,
 * and whips back in two loose ends when it snaps. A flaw shows as a dark bead travelling toward the plate. The
 * annealing furnace glows under the run, and the wire glows with it. A spring balance on the wall reads the pull.
 */
public final class WireView {
    private final Particles fx;
    private final Spring hum = new Spring(0, 0.5, 0.3), whip = new Spring(0, 0.18, 0.75), dieKnock = new Spring(0, 0.4, 0.5),
            needle = Spring.snappy(0);
    private double drum, lastDrum, drawnBefore = -1;
    private int lastSnaps, lastDie, t;

    public WireView(long seed) {
        fx = new Particles(seed);
    }

    private int left, right, wy, dr;

    private void layout(int[] s) {
        left = s[0] + 40;
        dr = 22;
        right = s[0] + s[2] - 58;
        wy = s[1] + 70;
    }

    private double hand = Double.NaN;

    /** rf799: the crank in the hand, at {@code angle} (radians) round the drum's hub; NaN when it's let go. */
    public void crank(double angle) {
        hand = angle;
    }

    /** The drum's hub on the bench, for the screen to read the hand's angle round it. */
    public double[] hub(int[] s) {
        layout(s);
        return new double[] {right, wy};
    }

    public void tick(WireGame g, boolean pull, int[] s) {
        layout(s);
        t++;
        lastDrum = drum;
        if (!Double.isNaN(hand)) drum = hand; // let go, it carries on from where the hand left it
        else if (drawnBefore >= 0 && g.drawn() > drawnBefore) drum += (g.drawn() - drawnBefore) * 40;
        drawnBefore = g.drawn();
        // The strain trembles the wire: a jitter that grows past the sweet band.
        double strain = Math.max(0, g.tension() - WireGame.SWEET_LO);
        if (pull && strain > 0) hum.kick((t % 2 == 0 ? 1 : -1) * strain * 1.4);
        hum.to(0).tick();
        whip.to(0).tick();
        dieKnock.to(0).tick();
        needle.to(Math.min(1.1, g.tension())).tick();
        fx.floor = s[1] + s[3] - 10;
        if (g.snaps() > lastSnaps) {
            whip.pos = 1;
            fx.sparks(left + 8, wy, 0.3, 6);
            fx.chips((left + right) / 2.0, wy, 0xFF8A8E96, 4, 1.2);
        }
        if (g.die() > lastDie) {
            dieKnock.pos = 1;
            fx.glint(left - 7, wy, 0xFFFFFFFF);
        }
        lastSnaps = g.snaps();
        lastDie = g.die();
        if (pull && g.tension() > WireGame.BITE && fx.rand() < 0.35) fx.dust(left + 2, wy - 1, 3, 0xFFB8BCC4, 1);
        if (g.annealing()) {
            if (fx.rand() < 0.5) fx.embers((left + right) / 2.0 - 16, wy + 30, 32, 1);
            if (fx.rand() < 0.2) fx.smoke((left + right) / 2.0 - 10, wy + 4, 20, 1);
        }
        fx.tick();
    }

    public void draw(Canvas c, int[] s, WireGame g, int metal, float partial, float time) {
        layout(s);
        double turn = Double.isNaN(hand) ? lastDrum + (drum - lastDrum) * partial : hand;
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.STONE, s[0], s[1], s[2], s[3], 121);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.35, s[0] + s[2] * 0.4, s[1], 160, 0x30FFF0D0);
            // The bench top under the run.
            int bench = wy + 44;
            Surfaces.planks(c, s[0], bench, s[2], s[1] + s[3] - bench, 7, 0xFF7A5A36, 0xFF3A2614);
            c.fill(s[0], bench, s[0] + s[2], bench + 1, 0xFFA07A4A);
            if (g.bench.furnace()) drawFurnace(c, g, bench, time);
            if (g.bench.tallow()) {
                // The tallow pot by the plate: the wire runs through a greasy rag.
                Px.raised(c, left + 6, bench - 12, 12, 12, 0xFF4A4E56);
                c.fill(left + 7, bench - 11, left + 17, bench - 9, 0xFFE8DCA8);
            }
            drawPlate(c, g, bench, metal, partial);
            drawWire(c, g, metal, partial, time);
            drawDrum(c, g, bench, metal, turn);
            fx.draw(c, partial);
            drawReadouts(c, s, g, partial);
        });
    }

    /** The draw plate: an iron slab on a post, one hole a die, the live one rimmed in the wire's colour. */
    private void drawPlate(Canvas c, WireGame g, int bench, int metal, float partial) {
        double knock = dieKnock.at(partial) * 2;
        int x = left - 16, top = wy - 42, h = 78;
        c.fill(x + 4, wy + 30, x + 12, bench, 0xFF2E3036);
        Px.raised(c, x, top, 16, h, 0xFF4A4E56);
        Surfaces.rivet(c, x + 3, top + 3);
        Surfaces.rivet(c, x + 12, top + 3);
        Surfaces.rivet(c, x + 3, top + h - 4);
        Surfaces.rivet(c, x + 12, top + h - 4);
        int dies = Math.max(1, g.dies);
        for (int d = 0; d < dies; d++) {
            double hy = holeY(g, d) + (d == g.die() ? knock : 0);
            double r = Math.max(1, 3.5 - d * 2.5 / dies);
            boolean live = d == g.die();
            Px.disc(c, left - 8, hy, r + 1, 0xFF2A2C30);
            Px.disc(c, left - 8, hy, r, d < g.die() ? 0xFF1A1C20 : 0xFF0E0F12);
            if (live) Px.annulus(c, left - 8, hy, r, r + 1, Px.lighter(metal, 0.2));
        }
    }

    private double holeY(WireGame g, int d) {
        int dies = Math.max(1, g.dies);
        return dies == 1 ? wy : wy - 28 + Math.min(d, dies - 1) * (56.0 / (dies - 1));
    }

    /** The wire: a hanging curve pulled straight as it's drawn, trembling under strain, whipping loose on a snap. */
    private void drawWire(Canvas c, WireGame g, int metal, float partial, float time) {
        int dies = Math.max(1, g.dies);
        double thick = Math.max(0.5, 1.6 - g.die() * 1.0 / dies);
        int col = g.annealing() ? Px.mix(0xFFFF7A2A, 0xFFFFD080, 0.5 + 0.5 * Math.sin(time * 0.6)) : metal;
        double ten = Math.min(1, g.tension());
        if (ten > 0.85) col = Px.mix(col, 0xFFFFFFFF, Math.min(1, (ten - 0.85) * 4));
        double x0 = left - 8, x1 = right, y0 = holeY(g, g.die()), y1 = wy - dr + 2;
        double sag = (1 - ten) * 16;
        double jit = hum.at(partial) * 2;
        double w = whip.at(partial);
        // The stock coil, waiting in a loose spiral on the bench before the plate.
        for (int k = 0; k < 3; k++) Px.annulus(c, left - 28, wy + 30 - k, 7 - k, 8 - k, Px.darker(metal, 0.2 + k * 0.1));
        Px.capsule(c, left - 28, wy + 22, x0 - 8, y0, thick + 0.4, Px.darker(metal, 0.15));
        double px = x0, py = y0;
        for (int k = 1; k <= 24; k++) {
            double u = k / 24.0;
            double x = x0 + (x1 - x0) * u;
            double y = y0 + (y1 - y0) * u + Math.sin(Math.PI * u) * sag + Math.sin(Math.PI * u * 3) * jit;
            if (w > 0.05) {
                // A snap: the two halves fly back to their ends and droop.
                double mid = 0.5, d = Math.abs(u - mid);
                if (d < 0.08 * w + 0.02) {
                    px = x;
                    py = y;
                    continue;
                }
                y += w * (14 * (1 - d * 2)) + Math.sin(u * 20 + w * 10) * w * 3;
            }
            double flaw = g.flawNear();
            int seg = col;
            if (!g.annealing() && flaw > 0) {
                // The flaw: a dark bead riding in toward the plate as it nears.
                double at = 0.15 + (1 - flaw) * 0.7;
                seg = Px.mix(col, 0xFF1E1A18, Math.max(0, 1 - Math.abs(u - at) * 8) * flaw);
            }
            Px.capsule(c, px, py, x, y, thick, seg);
            px = x;
            py = y;
        }
        if (ten > WireGame.BITE && !g.annealing()) Px.glow(c, x0 + 2, y0, 4, 0x60FFFFFF);
    }

    /** The drum: banded oak, wire wound on in rings that thicken as it fills; the crank on its hub. */
    private void drawDrum(Canvas c, WireGame g, int bench, int metal, double turn) {
        int dx = right, dy = wy;
        // Its stand.
        c.fill(dx - 3, dy, dx + 3, bench, 0xFF4A3420);
        c.fill(dx - 3, dy, dx - 2, bench, 0xFF7A5A36);
        c.fill(dx - 14, bench - 4, dx + 14, bench, 0xFF3A2614);
        Px.disc(c, dx + 2, dy + 2, dr + 1, 0x60000000);
        Px.disc(c, dx, dy, dr + 1, 0xFF1A120C);
        Px.disc(c, dx, dy, dr, 0xFF7A5A36);
        // Wound wire: rings in the wire's colour from the core outward, as far as it's drawn.
        double wound = 6 + (dr - 8) * Math.min(1, g.progress());
        for (double r = 6; r < wound; r += 1.5) Px.annulus(c, dx, dy, r, r + 0.8, Px.mix(metal, 0xFF3A2A1A, 0.15 + 0.2 * ((int) r % 2)));
        Px.annulus(c, dx, dy, dr - 2, dr, ForgeKit.BRASS_DARK);
        Px.annulus(c, dx, dy, dr - 1.5, dr - 0.5, ForgeKit.BRASS);
        // Spokes turning with it.
        for (int k = 0; k < 4; k++) {
            double a = turn + k * Math.PI / 2;
            Px.bar(c, dx, dy, a, wound, dr - 2, 0.8, 0xFF4A3420);
        }
        if (g.bench.ratchet()) {
            // The ratchet: teeth on the rim, the pawl dropping into them.
            for (int k = 0; k < 12; k++) {
                double a = turn + k * Math.PI / 6;
                Px.bar(c, dx, dy, a, dr, dr + 2, 0.7, 0xFF6A6E76);
            }
            Px.bar(c, dx + dr + 6, dy - dr, Math.PI * 0.75, 0, 8, 1, 0xFF9A9EA6);
        }
        // The crank: an iron arm with an oak grip.
        double hx = dx + Math.cos(turn) * (dr + 6), hy = dy + Math.sin(turn) * (dr + 6);
        Px.capsule(c, dx, dy, hx, hy, 1.4, 0xFF4A4E56);
        Px.capsule(c, hx, hy - 1, hx + 6, hy - 1, 2, 0xFF6A4628);
        Px.disc(c, dx, dy, 3.5, 0xFF2A2C30);
        Px.disc(c, dx - 0.8, dy - 0.8, 1.5, 0xFFB0B4BC);
    }

    /** The annealing furnace under the run: a brick mouth, coals, its glow on the wire when lit. */
    private void drawFurnace(Canvas c, WireGame g, int bench, float time) {
        int fx0 = (left + right) / 2 - 20, fw = 40, ft = wy + 14;
        Surfaces.bricks(c, fx0, ft, fw, bench - ft, 9, 0xFF7A4A34, 0xFF2A1A12, 8, 4);
        c.fill(fx0 + 8, ft + 6, fx0 + fw - 8, bench - 2, 0xFF140C08);
        boolean hot = g.annealing();
        for (int k = 0; k < 6; k++) {
            double x = fx0 + 10 + k * 4, y = bench - 5 - (Px.hash(k, 1, 9) & 1);
            double flick = 0.5 + 0.5 * Math.sin(time * 0.7 + k * 1.7);
            Px.disc(c, x, y, 1.8, hot ? Px.mix(0xFFB03A10, 0xFFFFC060, flick) : Px.mix(0xFF2A1A12, 0xFF6A2A12, flick * 0.4));
        }
        if (hot) Px.glow(c, (left + right) / 2.0, wy + 6, 26, 0x50FF8A30);
    }

    /** The spring balance on the wall (its sweet band green, the bite marked, red past the snap), time, drawn, quality. */
    private void drawReadouts(Canvas c, int[] s, WireGame g, float partial) {
        double gx = s[0] + s[2] / 2.0 + 10, gy = s[1] + 18;
        Gauges.dial(c, gx, gy, 13, Math.PI * 0.75, Math.PI * 2.25, Math.max(0, Math.min(1, needle.at(partial))),
                new double[][] {{0, WireGame.BITE, 0xFF3A3430}, {WireGame.SWEET_LO, WireGame.SWEET_HI, 0xFF3A6A3A}, {WireGame.SWEET_HI, 1, 0xFF6A2A1A}});
        int rx = s[0] + 70, ry = s[1] + s[3] - 10, rw = s[2] - 150;
        Gauges.rail(c, rx, ry, rw, 4);
        c.fill(rx, ry + 1, rx + (int) Math.round(rw * (1 - g.ticks() / (double) WireGame.MAX_TICKS)), ry + 3, 0x80E8D8A0);
        int[] marks = new int[Math.max(1, g.dies)];
        for (int i = 0; i < marks.length; i++) marks[i] = i < g.die() ? ForgeKit.GOOD : i == g.die() ? 0xFFE8D8A0 : 0;
        Gauges.tally(c, s[0] + 10, s[1] + 8, marks, 7, 2);
        for (int i = 0; i < g.snaps(); i++) c.fill(s[0] + 10 + i * 5, s[1] + 18, s[0] + 13 + i * 5, s[1] + 19, ForgeKit.BAD);
        Gauges.plate(c, "=" + Math.round(g.score() * 100) + "%", s[0] + 28, s[1] + s[3] - 16, ForgeKit.GOOD);
    }
}
