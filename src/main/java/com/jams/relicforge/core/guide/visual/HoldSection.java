package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * A Hold in cross-section (rf320): the Heart on the surface, the spiral stair down to the first floor, then floors
 * further down past the world's floor, each with its rooms and the Knot in the middle, and the Throne at the bottom.
 * A climber goes down floor by floor: cutting each Knot darkens the floor and lights its seal, which takes them lower.
 */
public final class HoldSection extends Anim {
    private static final int FLOORS = 3, PER = 70;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, 16);
        float t = time(partial);
        int period = PER * (FLOORS + 1), ph = (int) (t % period);
        int at = ph / PER;
        float step = (ph % PER) / (float) PER;
        int surface = y + 18, left = x + 30, right = x + w - 70;
        BlightArt.ground(c, x + 2, x + w - 2, surface, surface + 3);
        c.fill(x + 2, surface + 3, x + w - 2, y + h - 2, 0xFF1E1610);
        BlightArt.heart(c, left + 10, surface, t);
        c.tip(left, surface - 12, 20, 12, "guide.relicforge.ui.hive.heart");
        // The spiral stair.
        for (int i = 0; i < 6; i++) {
            int sy = surface + 3 + i * 2;
            c.fill(left + 6 + (i % 2) * 6, sy, left + 14 + (i % 2) * 6, sy + 2, BlightArt.SHEEN);
        }
        c.tip(left + 4, surface + 2, 20, 12, "guide.relicforge.ui.hold.stair");
        for (int f = 0; f < FLOORS; f++) {
            int fy = surface + 16 + f * 24;
            if (f == 1) {
                // Below here is the pocket, not the world.
                for (int dx = x + 4; dx < x + w - 4; dx += 6) c.fill(dx, fy - 3, dx + 3, fy - 2, Draw.alpha(Draw.MUTED, 0.6));
                c.text("guide.relicforge.ui.hold.pocket", right + 6, fy + 5, Draw.MUTED);
            }
            boolean cut = f < at || (f == at && step > 0.55f);
            int wall = cut ? 0xFF120C16 : BlightArt.CHITIN;
            c.fill(left, fy, right, fy + 18, wall);
            Draw.outline(c, left, fy, right - left, 18, BlightArt.SHEEN);
            for (int r = 1; r < 5; r++) c.fill(left + r * (right - left) / 5, fy + 3, left + r * (right - left) / 5 + 1, fy + 18, BlightArt.SHEEN);
            int kx = (left + right) / 2;
            Draw.disc(c, kx, fy + 9, 4, cut ? 0xFF2A1830 : BlightArt.TEAL);
            if (!cut) Draw.disc(c, kx, fy + 9, 2, Draw.WHITE);
            c.tip(kx - 6, fy + 2, 12, 14, "guide.relicforge.ui.hold.knot");
            // The seal at the far end: lit once the Knot is cut.
            int seal = right - 10;
            Draw.ring(c, seal, fy + 14, 4, cut ? BlightArt.TEAL : Draw.FRAME, 1);
            c.tip(seal - 6, fy + 8, 12, 10, "guide.relicforge.ui.hold.seal");
            c.text("=" + (f + 1), left - 10, fy + 5, Draw.MUTED);
            if (f == at) {
                int px = (int) (left + 10 + Math.min(1, step / 0.5f) * (kx - left - 14));
                if (step > 0.55f) px = (int) (kx + (step - 0.55f) / 0.45f * (seal - kx));
                Draw.player(c, px, fy + 17, 16);
            }
        }
        // The Throne.
        int ty = surface + 16 + FLOORS * 24 - 4;
        c.fill(left + 20, ty, right - 20, y + h - 4, 0xFF140C18);
        Draw.outline(c, left + 20, ty, right - left - 40, y + h - 4 - ty, BlightArt.SHEEN);
        Draw.centred(c, "guide.relicforge.ui.hold.throne", (left + right) / 2, ty + 3, at == FLOORS ? Draw.WARN : Draw.MUTED);
        c.tip(left + 20, ty, right - left - 40, y + h - 4 - ty, "guide.relicforge.ui.hold.throne.tip");
        if (at == FLOORS) Draw.player(c, left + 40 + (int) (step * 30), y + h - 5, 10);
        // A key down the right side.
        int kx = right + 6;
        Draw.disc(c, kx + 3, y + 30, 3, BlightArt.TEAL);
        c.text("guide.relicforge.ui.hold.knot.short", kx + 10, y + 26, Draw.TEXT);
        Draw.ring(c, kx + 3, y + 44, 3, BlightArt.TEAL, 1);
        c.text("guide.relicforge.ui.hold.seal.short", kx + 10, y + 40, Draw.TEXT);
    }
}
