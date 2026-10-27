package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The Backrooms' doors (guide pass 2026-10-27, Q5 A: getting out is a control, not a secret). Three doors side by side:
 * an EXIT door, which takes you back where you came in; a locked office door with a Staff Key turned in it, which lets
 * you out further off the more of the Backrooms you walked; and, outside, a wooden door with a key, which opens the way
 * in. Each asks Leave or Stay first. Hover each.
 */
public final class DoorsDemo extends Anim {
    private static final int WALL = 0xFFC8B878, WALL_DARK = 0xFFA89858, CARPET = 0xFF8A7A48, DOOR = 0xFF6A5A40,
            OFFICE = 0xFF8C8C88, WOOD = 0xFF7A5230, EXIT = 0xFFE0524D, LIGHT = 0xFFFFF8D0;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int floor = y + 92, third = (w - 4) / 3;
        // The Lobby's wall, carpet and a buzzing light, behind the first two doors; outdoors behind the third.
        c.fill(x + 2, y + 2, x + 2 + 2 * third, floor, WALL);
        for (int sx = x + 6; sx < x + 2 * third; sx += 10) c.fill(sx, y + 2, sx + 1, floor, WALL_DARK);
        c.fill(x + 2, floor, x + 2 + 2 * third, y + h - 2, CARPET);
        boolean flick = ((int) t / 7) % 9 != 0;
        c.fill(x + 30, y + 6, x + 2 * third - 30, y + 9, flick ? LIGHT : WALL_DARK);
        c.fill(x + 2 + 2 * third, y + 2, x + w - 2, floor, 0xFF7FB2E8);
        c.fill(x + 2 + 2 * third, floor, x + w - 2, y + h - 2, 0xFF5A8A3A);
        int[] dx = {x + 2 + third / 2, x + 2 + third + third / 2, x + 2 + 2 * third + third / 2};
        // An EXIT door: its sign lit over it.
        door(c, dx[0], floor, DOOR);
        int ew = c.width("=EXIT");
        c.fill(dx[0] - ew / 2 - 2, floor - 52, dx[0] + ew / 2 + 3, floor - 41, EXIT);
        c.text("=EXIT", dx[0] - ew / 2, floor - 50, Draw.WHITE);
        c.tip(dx[0] - 12, floor - 48, 24, 48, "guide.relicforge.ui.doors.exit.tip");
        // A locked office door, a key turned in it.
        door(c, dx[1], floor, OFFICE);
        c.fill(dx[1] + 5, floor - 18, dx[1] + 7, floor - 15, Draw.BRASS);
        c.icon(Icon.of("artifact_key"), dx[1] + 8, floor - 26, 0.75f);
        c.tip(dx[1] - 12, floor - 40, 24, 40, "guide.relicforge.ui.doors.office.tip");
        // Outside: a wooden door in a frame on the grass, the key in it, the Lobby's light inside.
        c.fill(dx[2] - 11, floor - 40, dx[2] + 11, floor, 0xFF5A3A20);
        double open = 0.5 + 0.5 * Math.sin(t * 0.04);
        c.fill(dx[2] - 9, floor - 38, dx[2] + 9, floor, WALL);
        c.fill(dx[2] - 9, floor - 38, dx[2] - 9 + (int) (18 * (1 - open * 0.7)), floor, WOOD);
        c.icon(Icon.of("artifact_key"), dx[2] + 8, floor - 26, 0.75f);
        c.tip(dx[2] - 12, floor - 40, 24, 40, "guide.relicforge.ui.doors.wooden.tip");
        // The choice every door out asks first.
        int py = floor + 6;
        int lw = c.width("guide.relicforge.ui.doors.leave"), sw = c.width("guide.relicforge.ui.doors.stay"), mid = (dx[0] + dx[1]) / 2;
        Draw.pill(c, "guide.relicforge.ui.doors.leave", mid - 6 - lw / 2, py, Draw.TEXT);
        Draw.pill(c, "guide.relicforge.ui.doors.stay", mid + 6 + sw / 2, py, Draw.MUTED);
        c.tip(mid - 12 - lw, py - 2, lw + sw + 24, 12, "guide.relicforge.ui.doors.ask.tip");
    }

    private static void door(Canvas c, int cx, int floor, int colour) {
        c.fill(cx - 11, floor - 40, cx + 11, floor, 0xFF4A4030);
        c.fill(cx - 9, floor - 38, cx + 9, floor, colour);
        c.fill(cx - 7, floor - 34, cx + 7, floor - 22, Draw.alpha(0xFF000000, 0.15));
        c.fill(cx + 5, floor - 20, cx + 7, floor - 18, Draw.BRASS_LIGHT);
    }
}
