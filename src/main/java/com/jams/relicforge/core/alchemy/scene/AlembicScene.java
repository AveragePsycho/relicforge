package com.jams.relicforge.core.alchemy.scene;

import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;

/**
 * The Alembic's panel (rf113, polished rf207): a glass-bellied still over a brick furnace, its arm running through a
 * water cooler (beads of distillate creeping along it) to the spout and a sight glass, three jars on a sliding rack,
 * a thermometer marked with the steady flame, and the flame lever. A strip of the last drips' colours shows the
 * heads clearing into the heart and turning to the tails, with a tick where each swap came; the three steps tick off
 * as they're done, and the flask glints while it catches clean heart.
 */
public final class AlembicScene extends LabScene<AlembicScene.Cue> {
    public enum Cue { DRIP, BUMP, FIRE, SWAP, DONE }

    public static final int H = 230;
    /** The Swap jar button: x, y, w, h. */
    public static final int[] SWAP = {112, 26, 74, 16};
    /** The flame lever: its x, and the top and bottom of its slot. */
    public static final int LEVER_X = W - 26, LEVER_TOP = 52, LEVER_BOTTOM = 182;
    public static final int HEADS = 0xFFE4E6EE, TAILS = 0xFF8A5A2A;
    private static final int BX = 58, BY = 134, SPOUT_X = 150, SPOUT_Y = 104, STRIP = 37;

    private final DistilGame game;
    private final List<double[]> drips = new ArrayList<>(); // x, y, colour
    private final double[] fill = new double[3];
    private final int[] jarColour = {0xFF808088, 0xFF808088, 0xFF808088};
    private final int[] history = new int[STRIP];
    private final boolean[] cutMark = new boolean[STRIP];
    private int historySize, dripClock, swapAt = -100;
    private double shownReceiver;
    private boolean cutPending;

    public AlembicScene(double volatility, double window, long seed, int brewColour) {
        super(List.of(), List.of(), brewColour);
        game = new DistilGame(volatility, window, seed);
    }

    public DistilGame game() {
        return game;
    }

    @Override
    public int height() {
        return H;
    }

    @Override
    public double score() {
        return game.score();
    }

    @Override
    public boolean done() {
        return game.done();
    }

    @Override
    public com.jams.relicforge.core.workshop.StageReport report() {
        return game.report();
    }

    private int dripColour() {
        double cl = game.cloud();
        int heart = lerp(brew, WHITE, 0.25);
        return lerp(heart, game.late() ? TAILS : HEADS, Math.min(1, cl * 1.4));
    }

    /** Moves the rack on to the next jar. */
    public void swap() {
        if (game.done()) return;
        game.swap();
        swapAt = t;
        cutPending = true;
        cue(Cue.SWAP);
        if (game.done()) cue(Cue.DONE);
    }

    /** Sets the flame from where the lever was dragged to (panel y). */
    public void lever(double y) {
        if (!game.done()) game.flame((LEVER_BOTTOM - y) / (LEVER_BOTTOM - LEVER_TOP));
    }

    public void tick() {
        tickBits();
        drips.removeIf(d -> (d[1] += 3.2) > 168);
        shownReceiver += (game.receiver() - shownReceiver) * 0.25;
        if (game.done()) return;
        double before = game.volume();
        int receiver = game.receiver();
        game.tick();
        double dv = game.volume() - before;
        if (receiver < 3) {
            int colour = game.bumping() ? HEADS : dripColour();
            if (fill[receiver] + dv > 0) jarColour[receiver] = lerp(jarColour[receiver], colour, dv / (fill[receiver] + dv));
            fill[receiver] += dv;
        }
        // Drips fall from the spout, as often as the still runs.
        int every = Math.max(2, (int) (16 - game.heat() * 13));
        if (++dripClock >= every && dv > 0) {
            dripClock = 0;
            int colour = game.bumping() && t % 3 == 0 ? HEADS : dripColour();
            drips.add(new double[]{SPOUT_X, SPOUT_Y + 6, colour});
            System.arraycopy(history, 0, history, 1, STRIP - 1);
            System.arraycopy(cutMark, 0, cutMark, 1, STRIP - 1);
            history[0] = colour;
            cutMark[0] = cutPending;
            cutPending = false;
            historySize = Math.min(STRIP, historySize + 1);
            if (drips.size() % 3 == 0) cue(Cue.DRIP);
        }
        if (game.bumping()) {
            if (t % 6 == 0) cue(Cue.BUMP);
            if (t % 2 == 0) {
                double vx = (hash(t, 1) - 0.5) * 1.2;
                bit(BX - 10 + hash(t, 2) * 20, BY - 4, vx, -1.6 - hash(t, 3) * 1.4, 12, lerp(brew, WHITE, 0.3), 2, 0.18);
            }
            if (t % 5 == 0) bit(BX + 4, 46, 0.3 + hash(t, 4) * 0.4, -0.5, 24, 0x70E8E8F0, 4, -0.01);
        }
        if (t % 30 == 0 && game.heat() > 0.2) cue(Cue.FIRE);
        if (game.heat() > 0.35 && t % 7 == 0) bit(56 - 10 + hash(t, 6) * 20, 166, (hash(t, 7) - 0.5) * 0.3, -0.7, 10, 0xC0FFB040, 1, -0.02);
        if (game.done()) cue(Cue.DONE);
    }

    @Override
    public void draw(Canvas c, int x, int y, float partial) {
        double heat = game.heat();
        float time = t + partial;
        int shake = game.bumping() ? (int) Math.round(Math.sin(time * 3.1)) : 0;
        int bx = x + BX + shake, by = y + BY;

        // The furnace: bricks, the fire in its mouth.
        int fx0 = x + 28, fx1 = x + 88, fy0 = y + 156, fy1 = y + 184;
        c.fill(fx0, fy0, fx1, fy1, 0xFF4A2A22);
        for (int row = 0; row < 4; row++) {
            int ry = fy0 + row * 7, off = row % 2 == 0 ? 0 : 6;
            for (int bxk = fx0 - off; bxk < fx1; bxk += 12) {
                int l = Math.max(fx0, bxk + 1), rr = Math.min(fx1, bxk + 11);
                if (rr > l) c.fill(l, ry + 1, rr, ry + 6, (row + bxk / 12) % 3 == 0 ? 0xFF8A4632 : 0xFF7A3C2A);
            }
        }
        int mx0 = x + 44, mx1 = x + 72, my0 = y + 166, my1 = y + 184;
        c.fill(mx0, my0, mx1, my1, 0xFF140C0A);
        c.fill(mx0, my0, mx1, my0 + 1, 0xFF2A1A16);
        for (int i = 0; i < 13; i++) {
            double fh = (3 + heat * 14) * (0.6 + 0.4 * Math.sin(time * 0.7 + i * 1.9));
            int fx = mx0 + 1 + i * 2;
            c.fill(fx, my1 - (int) fh, fx + 2, my1, lerp(0xFFFFD27A, 0xFFE0602A, i % 3 / 2.0));
            if (fh > 6) c.fill(fx, my1 - (int) (fh * 0.5), fx + 2, my1, 0xFFFFF0C0);
        }
        c.fill(mx0, my1 - 2, mx1, my1, 0xFF3A2A26);
        // The glow of the fire on the boiler's underside.
        oval(c, bx, by + 22, 18, 4, alpha(0xFFFF8A3A, 0.15 + heat * 0.35));

        // The boiler: a round glass belly in a copper collar, the brew in it falling as the run goes on.
        disc(c, bx, by, 26, 0xFF6A4A2A);
        disc(c, bx, by, 24, 0xFF1C2228);
        double level = 1 - game.volume();
        int top = by + 22 - (int) (44 * Math.max(0, level));
        for (int yy = Math.max(top, by - 22); yy <= by + 22; yy++) {
            int w = (int) Math.sqrt(Math.max(0, 22 * 22 - (yy - by) * (yy - by)));
            c.fill(bx - w, yy, bx + w + 1, yy + 1, yy < top + 2 ? lerp(brew, WHITE, 0.3) : lerp(brew, 0xFF000000, (yy - by + 22) / 44.0 * 0.35));
        }
        if (heat > 0.3) {
            for (int i = 0; i < (int) (heat * 10); i++) {
                int px = bx - 14 + (int) ((i * 37 + t * 3) % 28);
                int py = by + 18 - (int) ((i * 13 + t * (2 + heat * 3)) % Math.max(4, 36 * level + 2));
                if (py > top) disc(c, px, py, 1.2 + (game.bumping() ? 1 : 0), 0xC0FFFFFF);
            }
        }
        disc(c, bx - 9, by - 9, 4, 0x40FFFFFF);
        c.fill(bx - 11, by - 12, bx - 9, by - 10, 0x90FFFFFF);
        c.fill(bx - 26, by - 3, bx + 27, by + 1, 0xFFB87A3A);
        c.fill(bx - 26, by - 3, bx + 27, by - 2, 0xFFE0A060);
        // Neck, head and the arm to the cooler.
        int hx = bx, hy = y + 54;
        c.fill(hx - 4, hy + 4, hx + 4, by - 24, 0xFF7A4A22);
        c.fill(hx - 2, hy + 4, hx + 2, by - 24, 0xFFC8844A);
        disc(c, hx, hy, 12, 0xFF7A4A22);
        disc(c, hx, hy, 10, 0xFFC8844A);
        disc(c, hx - 3, hy - 3, 3, 0xFFE8B070);
        if (heat > 0.2) disc(c, hx, hy, 6, alpha(WHITE, heat * 0.55));
        int sx = x + SPOUT_X, sy = y + SPOUT_Y;
        double ax0 = hx + 10, ay0 = hy - 2;
        line(c, ax0, ay0, sx, sy - 2, 0xFF7A4A22, 5);
        line(c, ax0, ay0, sx, sy - 2, 0xFFC8844A, 3);
        line(c, ax0, ay0 - 1, sx, sy - 3, 0xFFE8B070, 1);
        // The cooler: a tank of water the arm coils through.
        int tx0 = x + 100, tx1 = x + 126, ty0 = y + 62, ty1 = y + 100;
        c.fill(tx0 - 1, ty0 - 1, tx1 + 1, ty1 + 1, 0xFF5A5660);
        c.fill(tx0, ty0, tx1, ty1, 0xFF2A4A5E);
        c.fill(tx0, ty0, tx1, ty0 + 3, 0xFF3A6A82);
        for (int k = 0; k < 5; k++) {
            int cy0 = ty0 + 6 + k * 7;
            line(c, tx0 + 3, cy0, tx1 - 3, cy0 + 3, 0xFFC8844A, 2);
            line(c, tx1 - 3, cy0 + 3, tx0 + 3, cy0 + 7, 0xFF8A5A30, 1);
        }
        c.fill(tx0 + 2, ty0 + 2, tx0 + 3, ty1 - 2, 0x50FFFFFF);
        c.fill(tx0 - 3, ty0 - 3, tx1 + 3, ty0, 0xFF6A6670);
        // Beads of distillate creeping along the arm, as fast as the still runs.
        if (game.volume() < 1 && heat > 0.08) {
            for (int k = 0; k < 4; k++) {
                double u = ((time * (0.01 + heat * 0.03)) + k / 4.0) % 1;
                double px = ax0 + (sx - ax0) * u, py = ay0 + (sy - 2 - ay0) * u;
                if (px > tx0 - 2 && px < tx1 + 2) continue;
                c.fill((int) px, (int) py - 1, (int) px + 2, (int) py + 1, lerp(dripColour(), WHITE, 0.4));
            }
        }
        // The spout and its sight glass, showing the drip coming over now.
        disc(c, sx, sy + 3, 5, 0xFFA0B0C0);
        disc(c, sx, sy + 3, 4, game.done() ? 0xFF20242C : dripColour());
        c.fill(sx - 2, sy + 1, sx - 1, sy + 2, 0xB0FFFFFF);
        // Drips.
        for (double[] d : drips) c.fill(x + (int) d[0] - 1, y + (int) d[1], x + (int) d[0] + 2, y + (int) d[1] + 3, (int) (long) d[2]);

        // The three receivers on a sliding rack: waste, the flask, tails.
        c.fill(x + 94, y + 182, x + 208, y + 186, 0xFF5A3A22);
        c.fill(x + 94, y + 182, x + 208, y + 183, 0xFF8A603A);
        boolean clean = game.receiver() == 1 && !game.done() && game.cloud() < 0.12 && !game.bumping();
        for (int i = 0; i < 3; i++) {
            int jx = x + SPOUT_X + (int) Math.round((i - shownReceiver) * 34);
            if (jx < x + 98 || jx > x + 204) continue;
            boolean flask = i == 1;
            int w = flask ? 11 : 9, h = flask ? 22 : 18, jy = y + 182 - h;
            int glass = flask && clean ? lerp(0xFFA0B0C0, GOLD, 0.5 + 0.5 * Math.sin(time * 0.5)) : 0xFFA0B0C0;
            c.fill(jx - w - 1, jy - 1, jx + w + 1, y + 182, glass);
            c.fill(jx - w, jy, jx + w, y + 182, 0xFF20242C);
            int lvl = (int) Math.min(h - 2, fill[i] * (flask ? 60 : 50));
            if (lvl > 0) {
                c.fill(jx - w, y + 182 - lvl, jx + w, y + 182, jarColour[i]);
                c.fill(jx - w, y + 182 - lvl, jx + w, y + 183 - lvl, lerp(jarColour[i], WHITE, 0.35));
            }
            c.fill(jx - w + 2, jy + 2, jx - w + 3, y + 180, 0x60FFFFFF);
            if (flask) {
                c.fill(jx - 4, jy - 6, jx + 4, jy, glass);
                c.fill(jx - 3, jy - 6, jx + 3, jy, 0xFF20242C);
            }
            if (game.receiver() == i && !game.done()) {
                c.fill(jx - 2, y + 188, jx + 3, y + 189, EMBER);
                c.fill(jx - 1, y + 189, jx + 2, y + 190, EMBER);
            }
            c.text("screen.relicforge.alchemy.receiver." + i, jx - c.width("screen.relicforge.alchemy.receiver." + i) / 2, y + 191,
                    game.receiver() == i ? WHITE : MUTED);
        }
        if (clean && t % 9 == 0) {
            int jx = x + SPOUT_X + (int) Math.round((1 - shownReceiver) * 34);
            bit(jx - x - 8 + hash(t, 21) * 16, 164 + hash(t, 22) * 10, 0, -0.3, 10, GOLD, 1, 0);
        }

        // The steps, ticked off as they're done.
        String[] steps = {"screen.relicforge.alchemy.step.heads", "screen.relicforge.alchemy.step.heart", "screen.relicforge.alchemy.step.tails"};
        int at = game.done() ? 3 : game.receiver();
        for (int i = 0; i < 3; i++) {
            int ty = y + 46 + i * 10;
            boolean done = i < at, now = i == at;
            c.text(done ? "=✔" : "=" + (i + 1), x + 132, ty, done ? GOOD : now ? EMBER : MUTED);
            text(c, steps[i], x + 141, ty, LEVER_X - 10 - 141, done ? GOOD : now ? WHITE : MUTED);
        }
        // The drips so far, newest on the right, a white tick where each swap came.
        int stx = x + 132, sty = y + 80;
        c.fill(stx - 1, sty - 1, stx + STRIP * 2 + 1, sty + 7, 0xFF3A3448);
        c.fill(stx, sty, stx + STRIP * 2, sty + 6, DEEP);
        for (int k = 0; k < historySize; k++) {
            int px = stx + (STRIP - 1 - k) * 2;
            c.fill(px, sty, px + 2, sty + 6, history[k]);
            if (cutMark[k]) c.fill(px, sty - 3, px + 1, sty + 9, WHITE);
        }

        // The thermometer: a bulb and a column, the steady flame green, bumping red.
        int gx = x + 14, g0 = y + 60, g1 = y + 160;
        c.text("screen.relicforge.alchemy.heat", gx - 6, g0 - 12, MUTED);
        c.fill(gx - 1, g0 - 1, gx + 5, g1 + 1, 0xFF5A5660);
        c.fill(gx, g0, gx + 4, g1, DEEP);
        int steadyY = g1 - (int) (100 * DistilGame.STEADY), bumpY = g1 - (int) (100 * DistilGame.BUMP);
        c.fill(gx + 5, bumpY, gx + 7, steadyY, GOOD);
        c.fill(gx + 5, g0, gx + 7, bumpY, BAD);
        int hy2 = g1 - (int) (100 * heat);
        c.fill(gx, hy2, gx + 4, g1, heat > DistilGame.BUMP ? BAD : heat >= DistilGame.STEADY ? GOOD : EMBER);
        disc(c, gx + 2, g1 + 5, 5, 0xFF5A5660);
        disc(c, gx + 2, g1 + 5, 4, heat > DistilGame.BUMP ? BAD : heat >= DistilGame.STEADY ? GOOD : EMBER);
        for (int k = 1; k < 10; k++) c.fill(gx - 3, g1 - k * 10, gx - 1, g1 - k * 10 + 1, MUTED);

        // The flame lever: a brass handle in a slot, its top past the bump mark red.
        int lx = x + LEVER_X, lt = y + LEVER_TOP, lb = y + LEVER_BOTTOM;
        c.text("screen.relicforge.alchemy.flame", lx - c.width("screen.relicforge.alchemy.flame") / 2, lt - 12, MUTED);
        c.fill(lx - 3, lt - 1, lx + 3, lb + 1, 0xFF3A3448);
        c.fill(lx - 2, lt, lx + 2, lb, DEEP);
        int bump = lb - (int) ((lb - lt) * DistilGame.BUMP), steady = lb - (int) ((lb - lt) * DistilGame.STEADY);
        c.fill(lx - 2, lt, lx + 2, bump, 0xFF6A2A2A);
        c.fill(lx - 2, bump, lx + 2, steady, 0xFF24482E);
        for (int k = 0; k <= 10; k++) c.fill(lx + 4, lb - k * (lb - lt) / 10, lx + 6, lb - k * (lb - lt) / 10 + 1, MUTED);
        int ky = lb - (int) ((lb - lt) * game.flame());
        c.fill(lx - 8, ky - 4, lx + 8, ky + 4, 0xFF8A6A3A);
        c.fill(lx - 7, ky - 3, lx + 7, ky + 3, EMBER);
        c.fill(lx - 6, ky - 2, lx + 6, ky - 1, 0xFFFFD27A);
        drawBits(c, x, y);
        drawPops(c, x, y, partial);
        if (game.bumping()) centred(c, "screen.relicforge.alchemy.bumping", bx, y + 28, t / 5 % 2 == 0 ? BAD : 0xFFFF8A80, x);
        meter(c, x + 10, y + 216, 120, 1 - (double) game.ticks() / DistilGame.LIMIT, MUTED, "screen.relicforge.workshop.time");
        meter(c, x + 150, y + 216, 96, game.volume(), MUTED, "screen.relicforge.alchemy.run");
        // The run's meter marked where the heart truly lies, once the run has passed it (a lesson for next time).
        if (game.volume() > game.heads) c.fill(x + 150 + (int) (96 * game.heads), y + 215, x + 151 + (int) (96 * game.heads), y + 223, alpha(WHITE, 0.6));
        if (game.volume() > game.tails) c.fill(x + 150 + (int) (96 * game.tails), y + 215, x + 151 + (int) (96 * game.tails), y + 223, alpha(WHITE, 0.6));
    }
}
