package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.BalanceGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Balance Beam (minigame visual pass): the head hangs on a beam over a knife-edge pivot and tips to its heavy side
 * on a heavy spring, so it rocks and settles like a real balance. A spirit level set in the beam shows it to the eye:
 * its bubble drifts to the light side. Filing rasps a file back and forth at the heavy end and sifts filings onto the
 * bench; lead wedges sit hammered into the light end; counterweights hang below it. The dress unrolls the head's
 * outline: casting flash stands proud in jagged burrs, and the file sweeps along it, biting where it bears down.
 */
public final class BalanceView {
    private final Particles fx;
    private final Spring tip = Spring.heavy(0), rasp = new Spring(0, 0.5, 0.5);
    private int wedgesL, wedgesR, weightsL, weightsR, raspDir = 1;

    public BalanceView(long seed) {
        fx = new Particles(seed);
    }

    /** A wedge tapped into a side (-1 left, 1 right). */
    public void wedged(int side) {
        if (side < 0) wedgesL++;
        else wedgesR++;
        tip.kick(side * 0.02);
    }

    public void weighted(int side) {
        if (side < 0) weightsL++;
        else weightsR++;
        tip.kick(side * 0.06);
    }

    private int cx, by;

    private void layout(int[] s) {
        cx = s[0] + s[2] / 2;
        by = s[1] + 46;
    }

    private double strokeOff = Double.NaN;
    private boolean strokeMoving;

    /** rf799: the file in the hand: how far along its stroke it is (pixels either way of where it was set down) and
     * whether it's moving (only a moving file cuts and sheds filings). NaN leaves it rasping by itself. */
    public void stroke(double off, boolean moving) {
        strokeOff = off;
        strokeMoving = moving;
    }

    /** {@code filing} the file's stroke count (0 when not filing), {@code side} where it files. */
    public void tick(BalanceGame g, double shown, int filing, int side, boolean dressing, boolean bearing, int sweep, int[] s) {
        layout(s);
        tip.to(Math.max(-0.45, Math.min(0.45, shown * 0.6 * g.beam.gain()))).tick();
        fx.floor = s[1] + s[3] - 10;
        if (filing > 0) {
            boolean byHand = !Double.isNaN(strokeOff);
            if (byHand) {
                rasp.pos = Math.max(-2, Math.min(2, strokeOff / 6));
                rasp.vel = 0;
            } else {
                if (filing % 3 == 0) raspDir = -raspDir;
                rasp.to(raspDir).tick();
            }
            double a = tip.pos, ex = cx + Math.cos(a) * side * 68, ey = by + Math.sin(a) * side * 68;
            if ((!byHand || strokeMoving) && fx.rand() < 0.7) fx.dust(ex - 4, ey + 6, 8, 0xFFB8BCC4, 2);
        } else {
            rasp.to(0).tick();
        }
        if (dressing && bearing) {
            double fxp = s[0] + 14 + (sweep / (double) BalanceGame.DRESS_TICKS) * (s[2] - 28);
            fx.dust(fxp - 2, s[1] + 88, 4, 0xFFC8CCD4, 2);
            if (fx.rand() < 0.3) fx.spray(fxp, s[1] + 88, -Math.PI / 2 - 0.4, 2, 1, 0.5);
        }
        fx.tick();
    }

    public void draw(Canvas c, int[] s, BalanceGame g, boolean dressing, boolean bearing, int sweep, String presses, int filing, int side,
                     float partial, float time) {
        layout(s);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.OAK, s[0], s[1], s[2], s[3], 91);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.4, cx, s[1], 150, 0x30FFF0D0);
            if (!dressing) drawBeam(c, s, g, filing, side, partial);
            else drawDress(c, s, g, bearing, sweep, presses, partial);
            fx.draw(c, partial);
            Gauges.plate(c, "=" + Math.round(g.balance() * 100) + "%", s[0] + 28, s[1] + s[3] - 16, ForgeKit.GOOD);
        });
    }

    private void drawBeam(Canvas c, int[] s, BalanceGame g, int filing, int side, float partial) {
        double a = tip.at(partial);
        double cos = Math.cos(a), sin = Math.sin(a);
        int half = 74;
        // The post and its foot, the knife edge on top.
        c.fill(cx - 4, by, cx + 4, s[1] + s[3] - 6, 0xFF4A3420);
        c.fill(cx - 4, by, cx - 3, s[1] + s[3] - 6, 0xFF7A5A36);
        c.fill(cx - 30, s[1] + s[3] - 8, cx + 30, s[1] + s[3] - 2, 0xFF3A2614);
        Px.poly(c, new double[] {cx - 6, cx + 6, cx}, new double[] {by + 8, by + 8, by}, ForgeKit.BRASS_DARK);
        // The level marks either end: where the beam should hang.
        c.fill(cx - half - 12, by, cx - half - 4, by + 1, ForgeKit.MUTED);
        c.fill(cx + half + 4, by, cx + half + 12, by + 1, ForgeKit.MUTED);
        // The beam (oak, bound in brass), turned about the pivot.
        Px.bar(c, cx, by, a, -half, half, -3, 3, 0xFF1A120C);
        Px.bar(c, cx, by, a, -half, half, -2, 2, 0xFF7A5A36);
        Px.bar(c, cx, by, a, -half, half, -2, -1, 0xFFA07A4A);
        // The spirit level in the beam: its bubble drifts to the light (high) side.
        Px.bar(c, cx, by, a, -14, 14, -5, -2, ForgeKit.EDGE);
        Px.bar(c, cx, by, a, -13, 13, -4.5, -2.5, 0xFF8AB070);
        double bub = Math.max(-10, Math.min(10, -a * 60));
        Px.disc(c, cx + cos * bub + sin * 3.5, by + sin * bub - cos * 3.5, 1.6, 0xFFF0FFE0);
        Px.disc(c, cx, by, 3, ForgeKit.BRASS);
        // The head at each end of the beam: steel blocks bound to it.
        for (int sd = -1; sd <= 1; sd += 2) {
            double ex = cx + cos * sd * (half - 12), ey = by + sin * sd * (half - 12);
            Px.bar(c, ex, ey, a, -13, 13, -9, 9, 0xFF101114);
            Px.bar(c, ex, ey, a, -12, 12, -8, 8, 0xFF7A7E86);
            Px.bar(c, ex, ey, a, -12, 12, -8, -6, 0xFFB8BCC4);
            Px.bar(c, ex, ey, a, -12, 12, 6, 8, 0xFF4A4E56);
            // Wedges driven into this end, and counterweights hung under it.
            int wedges = sd < 0 ? wedgesL : wedgesR, weights = sd < 0 ? weightsL : weightsR;
            for (int k = 0; k < wedges; k++) {
                double wx = ex + cos * sd * (8 - k * 4) - sin * -8, wy = ey + sin * sd * (8 - k * 4) + cos * -8;
                Px.poly(c, new double[] {wx - 1.5, wx + 1.5, wx}, new double[] {wy, wy, wy + 4}, 0xFF5A5E70);
            }
            for (int k = 0; k < weights; k++) {
                double wx = ex + cos * sd * (k * 6 - 4), wy = ey + 12;
                c.fill((int) wx, (int) wy, (int) wx + 1, (int) wy + 8, 0xFF2A2C30);
                Px.raised(c, (int) wx - 3, (int) wy + 8, 7, 8, 0xFF3A3C42);
            }
        }
        if (filing > 0) {
            // The file at the heavy end: its blade rasping across the steel.
            double ex = cx + cos * side * (half - 12), ey = by + sin * side * (half - 12);
            double r = rasp.at(partial) * 6;
            double fxp = ex + cos * r, fyp = ey + sin * r - 11;
            Px.bar(c, fxp, fyp, a, -12, 12, -1.5, 1.5, 0xFF101114);
            Px.bar(c, fxp, fyp, a, -11, 11, -1, 1, 0xFFC8CCD4);
            for (int k = -10; k < 10; k += 2) Px.bar(c, fxp, fyp, a, k, k + 1, -1, 1, 0xFF8A8E96);
            Px.bar(c, fxp, fyp, a, 11, 20, -1.5, 1.5, 0xFF5A3A22);
        }
        // Wedges and weights still to hand, on the bench.
        int[] wedgeMarks = new int[BalanceGame.MAX_WEDGES];
        for (int i = 0; i < wedgeMarks.length; i++) wedgeMarks[i] = i < BalanceGame.MAX_WEDGES - g.wedges() ? 0xFF6A6E7A : 0;
        Gauges.tally(c, s[0] + s[2] - 8 - wedgeMarks.length * 9, s[1] + s[3] - 16, wedgeMarks, 7, 2);
        for (int i = 0; i < g.weightsLeft(); i++) Px.raised(c, s[0] + s[2] - 16 - i * 10, s[1] + s[3] - 30, 8, 8, 0xFF3A3C42);
    }

    /** The dress: the head's outline unrolled as a strip, flash standing proud, the file's sweep along it. */
    private void drawDress(Canvas c, int[] s, BalanceGame g, boolean bearing, int sweep, String presses, float partial) {
        int x0 = s[0] + 14, w = s[2] - 28, y0 = s[1] + 90;
        double cw = w / (double) BalanceGame.CELLS;
        c.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + 24, 0xFF101114);
        c.fill(x0, y0, x0 + w, y0 + 22, 0xFF7A7E86);
        c.fill(x0, y0, x0 + w, y0 + 2, 0xFFB8BCC4);
        c.fill(x0, y0 + 20, x0 + w, y0 + 22, 0xFF4A4E56);
        for (int k = 0; k < BalanceGame.CELLS; k++) {
            int a = x0 + (int) Math.round(k * cw), b = x0 + (int) Math.round((k + 1) * cw);
            if (g.flash(k)) {
                // A burr: a jagged lip standing proud, glinting in the lantern's light.
                int hgt = 3 + (Px.hash(k, 1, 7) & 3);
                int col = g.beam.lantern() ? 0xFFF4F0DC : 0xFFB8BCC4;
                for (int x = a; x < b; x++) {
                    int hh = hgt - Math.abs((x - a) - (b - a) / 2);
                    if (hh > 0) c.fill(x, y0 - hh, x + 1, y0, col);
                }
            }
        }
        for (int k = 0; k < presses.length(); k++) {
            if (presses.charAt(k) != '1') continue;
            int cell = k * BalanceGame.CELLS / BalanceGame.DRESS_TICKS;
            int a = x0 + (int) Math.round(cell * cw), b = x0 + (int) Math.round((cell + 1) * cw);
            c.fill(a, y0, b, y0 + 2, 0xFFF0F2F6);
        }
        // The file: a long rasp, its tip on the strip; it bites down while borne on.
        double fxp = x0 + (sweep + partial) / BalanceGame.DRESS_TICKS * w;
        double fy = y0 - (bearing ? 1 : 6);
        Px.bar(c, fxp, fy, -0.5, 0, 46, -2, 2, 0xFF101114);
        Px.bar(c, fxp, fy, -0.5, 0, 34, -1.5, 1.5, 0xFFC8CCD4);
        for (int k = 2; k < 34; k += 3) Px.bar(c, fxp, fy, -0.5, k, k + 1, -1.5, 1.5, 0xFF8A8E96);
        Px.bar(c, fxp, fy, -0.5, 34, 50, -2.5, 2.5, 0xFF5A3A22);
        if (bearing) Px.glow(c, fxp, y0, 6, 4, 0x50FFFFFF);
    }
}
