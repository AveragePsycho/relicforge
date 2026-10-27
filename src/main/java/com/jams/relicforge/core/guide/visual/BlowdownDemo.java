package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * A Blowdown (guide pass 2026-10-27, Q5 A; design 3.2): a Main left near full blows at a Junction. Steam jets out of its
 * floor on a rhythm, each jet told by the gauges slamming over first; a figure waits out a jet, steps in, and turns a
 * relief valve shut between them. Hover the jets, the valves and the loose plate for what each is.
 */
public final class BlowdownDemo extends Anim {
    /** The jets' rhythm, as plenum.Blowdowns has it: a cycle, its tell and when it fires. */
    private static final int CYCLE = 80, TELL = 24, FIRE = 26;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        PlenumArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        int floor = y + 96;
        c.fill(x + 2, floor, x + w - 2, y + h - 2, PlenumArt.STEEL_DARK);
        c.fill(x + 2, floor, x + w - 2, floor + 2, PlenumArt.STEEL_LIGHT);
        int phase = ticks % CYCLE;
        boolean tell = phase >= FIRE - TELL && phase < FIRE, firing = phase >= FIRE && phase < FIRE + 24;
        // Gauges over the Junction, slamming over in the tell.
        for (int i = 0; i < 3; i++) {
            double needle = tell ? 0.95 + 0.05 * Math.sin(t * 2 + i) : 0.6 + 0.1 * Math.sin(t * 0.05 + i);
            PlenumArt.gauge(c, x + 70 + i * 54, y + 18, 9, needle, Draw.BAD);
        }
        c.tip(x + 56, y + 6, 136, 26, "guide.relicforge.ui.blowdown.tell.tip");
        // The jets.
        int[] jx = {x + 60, x + 112, x + 164};
        for (int j = 0; j < jx.length; j++) {
            c.fill(jx[j] - 5, floor - 1, jx[j] + 5, floor + 1, Draw.DEEP);
            if (firing) {
                double age = (phase - FIRE + partial) / 24.0;
                for (int k = 0; k < 8; k++) PlenumArt.puff(c, jx[j] + Math.sin(k * 1.7) * 2, floor - k * 7 * (1 - age * 0.3), Math.min(1, age * 0.6 + k * 0.08));
            }
            c.tip(jx[j] - 8, floor - 50, 16, 52, "guide.relicforge.ui.blowdown.jet.tip");
        }
        // A relief valve at the corner; a figure turns it shut between jets (three turns).
        int vx = x + 214;
        c.fill(vx - 2, floor - 14, vx + 3, floor, PlenumArt.STEEL_LIGHT);
        int turns = Math.min(3, (ticks % (CYCLE * 4)) / CYCLE);
        double spin = firing ? 0 : turns * Math.PI / 2 + (phase < FIRE - TELL ? phase / (double) (FIRE - TELL) * Math.PI / 2 : 0);
        Draw.ring(c, vx, floor - 18, 6, turns >= 3 ? Draw.GOOD : Draw.BRASS, 2);
        Draw.line(c, vx - Math.cos(spin) * 5, floor - 18 - Math.sin(spin) * 5, vx + Math.cos(spin) * 5, floor - 18 + Math.sin(spin) * 5, Draw.BRASS, 1);
        c.tip(vx - 8, floor - 26, 16, 26, "guide.relicforge.ui.blowdown.valve.tip");
        // The figure: steps back from the jet in the tell, in again to turn the wheel.
        int px = tell || firing ? vx - 30 : vx - 12;
        Draw.player(c, px, floor, 22);
        // Loose plate and a Pressure Core in the steam.
        c.fill(x + 84, floor - 3, x + 94, floor, PlenumArt.STEEL_LIGHT);
        Draw.disc(c, x + 140, floor - 3, 2.5, Draw.alpha(PlenumArt.HEAT, 0.8 + 0.2 * Math.sin(t * 0.3)));
        c.tip(x + 80, floor - 8, 66, 9, "guide.relicforge.ui.blowdown.loot.tip");
    }
}
