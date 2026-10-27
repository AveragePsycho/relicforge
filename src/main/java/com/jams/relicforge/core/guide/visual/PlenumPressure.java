package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.plenum.Pressure;

/**
 * A Main's pressure (guide pass 2026-10-27, Q5 A; design 3.2): one length of Main with its gauge, shared by everyone. It
 * regrows on its own; each Plenum Tap draws Mana from it at a rate that follows the pressure, so one Tap keeps it high and
 * more Taps split about the same Mana between them at a lower needle. The page runs one, two and three Taps in turn,
 * from {@link Pressure}'s own numbers.
 */
public final class PlenumPressure extends Anim {
    private static final int EACH = 160;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        PlenumArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        int taps = 1 + (ticks / EACH) % 3;
        // Where the needle settles with this many Taps: regrowth = taps x flow(p) x PER_MANA, a second at a time.
        double regrow = Pressure.REGROW_PER_TICK * 20, k = Pressure.PER_MANA * Pressure.TAP_FLOW / Pressure.FULL;
        int before = taps == 1 ? 3 : taps - 1;
        double settle = Math.min(Pressure.FULL, regrow / (taps * k)), was = Math.min(Pressure.FULL, regrow / (before * k));
        double into = Math.min(1, (ticks % EACH + partial) / (EACH * 0.4));
        double p = was + (settle - was) * into;
        int my = y + 64, mx0 = x + 54, mx1 = x + w - 8;
        PlenumArt.main(c, mx0, mx1, my, 22, t);
        c.tip(mx0, my, mx1 - mx0, 22, "guide.relicforge.ui.plenum.main.tip");
        // The gauge, on the left, and its band.
        PlenumArt.gauge(c, x + 28, y + 64, 18, p / Pressure.FULL, Draw.BAD);
        c.tip(x + 8, y + 44, 40, 24, "guide.relicforge.ui.plenum.gauge.tip");
        Draw.centred(c, "guide.relicforge.ui.plenum.band." + Pressure.band(p), x + 28, y + 70, Draw.TEXT);
        // Taps along the top of the Main, each pulling a stream of Mana up.
        double flow = Pressure.tapFlow(p);
        for (int i = 0; i < taps; i++) {
            int tx = mx0 + 26 + i * 54;
            c.fill(tx - 4, my - 10, tx + 5, my, PlenumArt.STEEL_LIGHT);
            c.fill(tx - 6, my - 14, tx + 7, my - 10, Draw.BRASS);
            c.tip(tx - 6, my - 14, 13, 14, "guide.relicforge.ui.plenum.tap.tip");
            int motes = 3;
            for (int m = 0; m < motes; m++) {
                double f = ((t * flow * 0.02) + m / (double) motes) % 1;
                Draw.disc(c, tx + Math.sin(f * 6 + i) * 2, my - 16 - f * 34, 1.5, Draw.alpha(Draw.MANA, 1 - f));
            }
        }
        c.text("guide.relicforge.ui.plenum.taps", x + 8, y + 8, Draw.TEXT, taps);
        c.text("guide.relicforge.ui.plenum.each", x + 8, y + 20, Draw.MUTED, String.format(java.util.Locale.ROOT, "%.1f", flow),
                String.format(java.util.Locale.ROOT, "%.1f", flow * taps));
        c.text("guide.relicforge.ui.plenum.regrows", x + 8, y + h - 14, Draw.MUTED);
    }
}
