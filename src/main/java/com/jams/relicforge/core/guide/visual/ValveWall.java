package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.plenum.ValvePuzzle;

/**
 * A Valve Hall's valve wall (guide pass 2026-10-27, Q5 A; design 3.3), a small one to play: click a wheel to open or
 * shut it, and the needles over the pipes move; push one past its gauge and it vents, the wheel snapping back. Every
 * needle in the green opens the seal in the floor. A different wall from any hall's (its own seed), and no words.
 */
public final class ValveWall extends Anim {
    private static final int VALVES = 3, WHEEL_Y = 66, R = 10;
    private final ValvePuzzle puzzle = ValvePuzzle.of(0x6A11E5L, VALVES);
    private int open, vented = -100, solvedAt = -1;

    private static int wheelX(int w, int i) {
        return w / 2 - (VALVES - 1) * 34 + i * 68;
    }

    @Override
    public boolean click(int x, int y) {
        for (int i = 0; i < VALVES; i++) {
            int cx = wheelX(GuideBook.VISUAL_W, i);
            if (Math.abs(x - cx) > R + 2 || Math.abs(y - WHEEL_Y) > R + 2) continue;
            int next = puzzle.turn(open, i);
            if (next == open) vented = ticks;
            open = next;
            if (puzzle.solved(open) && solvedAt < 0) solvedAt = ticks;
            if (!puzzle.solved(open)) solvedAt = -1;
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        PlenumArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        c.fill(x + 10, y + 6, x + w - 10, y + 92, PlenumArt.STEEL_DARK);
        for (int i = 0; i < VALVES; i++) {
            int cx = x + wheelX(w, i), level = puzzle.level(open, i);
            // The pipe up the wall and its gauge.
            c.fill(cx - 2, y + 30, cx + 3, y + WHEEL_Y - R, PlenumArt.STEEL_LIGHT);
            boolean green = level == ValvePuzzle.GOAL;
            PlenumArt.gauge(c, cx, y + 24, 12, Math.max(0, Math.min(ValvePuzzle.MAX, level)) / (double) ValvePuzzle.MAX,
                    green ? Draw.GOOD : Draw.BAD);
            // The wheel: spokes turned a quarter when open.
            boolean on = (open >> i & 1) == 1, over = c.hovering(cx - R, y + WHEEL_Y - R, 2 * R, 2 * R);
            Draw.ring(c, cx, y + WHEEL_Y, R, over ? Draw.BRASS_LIGHT : Draw.BRASS, 2);
            double a0 = on ? Math.PI / 4 : 0;
            for (int s = 0; s < 4; s++) {
                double a = a0 + s * Math.PI / 2;
                Draw.line(c, cx, y + WHEEL_Y, cx + Math.cos(a) * (R - 1), y + WHEEL_Y + Math.sin(a) * (R - 1), Draw.BRASS, 1);
            }
            Draw.disc(c, cx, y + WHEEL_Y, 2, Draw.BRASS_DARK);
            c.tip(cx - R, y + WHEEL_Y - R, 2 * R, 2 * R, "guide.relicforge.ui.valve.wheel.tip");
        }
        // A vent: steam bursts from the wall for a second.
        if (ticks - vented < 20) {
            double age = (ticks - vented + partial) / 20.0;
            for (int i = 0; i < 6; i++) PlenumArt.puff(c, x + w / 2.0 - 30 + i * 12, y + 46, Math.min(1, age + i * 0.05));
        }
        // The seal in the floor: shut, or sliding open once every needle stands green.
        int sy = y + 98, sw = 60, sx = x + w / 2 - sw / 2;
        c.fill(x + 10, sy, x + w - 10, sy + 6, PlenumArt.STEEL);
        double slide = solvedAt < 0 ? 0 : Math.min(1, (ticks - solvedAt + partial) / 30.0);
        int gap = (int) (sw / 2 * slide);
        c.fill(sx, sy, sx + sw, sy + 6, Draw.DEEP);
        c.fill(sx, sy, sx + sw / 2 - gap, sy + 6, PlenumArt.STEEL_LIGHT);
        c.fill(sx + sw / 2 + gap, sy, sx + sw, sy + 6, PlenumArt.STEEL_LIGHT);
        if (slide > 0) c.fill(sx + sw / 2 - gap, sy + 2, sx + sw / 2 + gap, sy + 4, Draw.alpha(PlenumArt.HEAT, 0.4 + 0.2 * Math.sin(t * 0.2)));
        c.tip(sx, sy - 2, sw, 10, "guide.relicforge.ui.valve.seal.tip");
    }
}
