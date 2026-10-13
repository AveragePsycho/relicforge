package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Underbelly (rf320): under a cleared Siphon Head, floor after floor down. Each stretch of five is four Works
 * floors and a Throne hall; every tenth is a Throne standing empty over a Crucible. A beaten hall opens a seal down and
 * an EXIT seal home. A marker sinks through the floors and each one's strain counts up.
 */
public final class UnderbellyShaft extends Anim {
    private static final int FLOORS = 10, ROW = 10;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int top = y + 14, left = x + 20, right = x + 130;
        int at = (int) (t / 24) % (FLOORS + 2) - 1;
        // The Siphon Head and its mouth on the surface.
        BlightArt.ground(c, x + 2, x + 150, top - 2, top);
        Draw.ring(c, (left + right) / 2, top - 6, 4, BlightArt.TEAL, 1);
        c.text("guide.relicforge.ui.underbelly.mouth", right + 6, top - 10, BlightArt.TEAL);
        for (int f = 1; f <= FLOORS; f++) {
            int fy = top + (f - 1) * ROW + 2;
            boolean hall = f % 5 == 0, crucible = f % 10 == 0;
            int col = crucible ? 0xFF2A1238 : hall ? 0xFF241430 : BlightArt.CHITIN;
            c.fill(left, fy, right, fy + ROW - 1, col);
            if (hall) Draw.outline(c, left, fy, right - left, ROW - 1, crucible ? BlightArt.ICHOR : BlightArt.SHEEN);
            else for (int k = 1; k < 6; k++) c.fill(left + k * 18, fy + 2, left + k * 18 + 1, fy + ROW - 1, BlightArt.SHEEN);
            c.text("=" + f, left - 14, fy + 1, f == at ? Draw.WHITE : Draw.MUTED);
            if (hall) {
                String key = crucible ? "guide.relicforge.ui.underbelly.crucible" : "guide.relicforge.ui.underbelly.throne";
                c.text(key, right + 6, fy + 1, crucible ? BlightArt.ICHOR : Draw.WARN);
                c.tip(left, fy, right - left, ROW, key + ".tip");
            } else c.tip(left, fy, right - left, ROW, "guide.relicforge.ui.underbelly.works");
            if (f == at) {
                c.fill(left + 4, fy + 2, left + 8, fy + ROW - 2, Draw.WHITE);
                int sw = c.width("guide.relicforge.ui.underbelly.strain", f);
                c.fill(left + 10, fy, left + 14 + sw, fy + ROW - 1, 0xE0000000);
                c.text("guide.relicforge.ui.underbelly.strain", left + 12, fy + 1, Draw.WARN, f);
            }
        }
        // The beaten hall's two seals.
        int sy = top + 4 * ROW + 2;
        Draw.ring(c, right - 10, sy + 4, 3, BlightArt.TEAL, 1);
        Draw.ring(c, right - 20, sy + 4, 3, Draw.GOOD, 1);
        c.text("guide.relicforge.ui.underbelly.seals", right + 6, sy + 12, Draw.MUTED);
        c.text("guide.relicforge.ui.underbelly.deeper", right + 6, top + 7 * ROW + 2, Draw.MUTED);
    }
}
