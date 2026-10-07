package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * How you end up in the Backrooms, three ways side by side: you slip out of reality when a wall smothers you,
 * when you fall into the void, or when a Facsimile drags you down with it. Each ends in the hum of yellow.
 */
public final class BackroomsEntry extends Anim {
    private static final String[] WAYS = {"noclip", "void", "dragged"};
    private static final int PERIOD = 100, YELLOW = 0xFFD9C77A, STONE = 0xFF6E6A70, FOE = 0xFF6A5A70;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), k = (t % PERIOD) / PERIOD;
        int pw = (w - 8) / 3;
        for (int i = 0; i < 3; i++) {
            int px = x + 2 + i * (pw + 2), top = y + 16, bottom = y + h - 22;
            c.fill(px, y + 2, px + pw, y + h - 2, 0x18FFFFFF);
            Draw.centred(c, "guide.relicforge.ui.backrooms.way." + WAYS[i], px + pw / 2, y + 5, Draw.EMBER);
            c.clip(px, top, pw, bottom - top);
            switch (i) {
                case 0 -> noclip(c, px, top, pw, bottom, k);
                case 1 -> voidFall(c, px, top, pw, bottom, k);
                default -> dragged(c, px, top, pw, bottom, k);
            }
            // The hum of yellow at the end.
            if (k > 0.75) {
                double f = (k - 0.75) / 0.25;
                c.fill(px, top, px + pw, bottom, Draw.alpha(YELLOW, Math.min(0.85, f * 1.6)));
                for (int l = 0; l < 3; l++) c.fill(px + 8 + l * (pw - 16) / 2 - 4, top + 6, px + 8 + l * (pw - 16) / 2 + 4, top + 8,
                        Draw.alpha(0xFFFFFFE0, f));
            }
            c.unclip();
            Draw.centred(c, "guide.relicforge.ui.backrooms.odds." + WAYS[i], px + pw / 2, y + h - 16, Draw.MUTED);
        }
    }

    /** Pressed into a wall: the player sinks into the stone. */
    private static void noclip(Canvas c, int px, int top, int pw, int bottom, float k) {
        int wall = px + pw / 2 + 4;
        c.fill(wall, top, px + pw, bottom, STONE);
        for (int r = top + 4; r < bottom; r += 8) c.fill(wall, r, px + pw, r + 1, 0xFF5A565C);
        double into = Math.max(0, Math.min(1, (k - 0.2) / 0.5));
        int me = (int) (wall - 6 + into * 16);
        Draw.player(c, me, bottom - 4, 24);
        c.fill(wall, top, px + pw, bottom, Draw.alpha(STONE, into * 0.8));
        c.fill(px + 2, bottom - 4, px + pw, bottom - 3, 0xFF3A3150);
        if (k > 0.3 && k < 0.75 && ((int) (k * 40)) % 2 == 0) c.fill(me - 4, bottom - 32, me + 4, bottom - 30, Draw.BAD);
    }

    /** Falling past the bottom of the world. */
    private static void voidFall(Canvas c, int px, int top, int pw, int bottom, float k) {
        c.fill(px, top, px + pw, bottom, 0xFF07060A);
        int bedrock = top + 16;
        for (int bx = px; bx < px + pw; bx += 6) c.fill(bx, bedrock - ((bx / 6) % 2) * 2, bx + 6, bedrock + 4, 0xFF3A3A3A);
        int me = px + pw / 2, feet = (int) Math.min(bottom + 20, bedrock - 2 + k * k * 120);
        Draw.player(c, me, feet, 24);
        for (int s = 0; s < 6; s++) {
            int sx = px + 6 + s * (pw - 12) / 5, sy = (int) (bottom - (k * 200 + s * 37) % (bottom - bedrock));
            c.fill(sx, sy, sx + 1, sy + 4, 0x40FFFFFF);
        }
    }

    /** A Facsimile seizes you and pulls you down through the floor. */
    private static void dragged(Canvas c, int px, int top, int pw, int bottom, float k) {
        int floor = bottom - 14;
        c.fill(px, floor, px + pw, bottom, STONE);
        double sink = Math.max(0, Math.min(1, (k - 0.3) / 0.4));
        int me = px + pw / 2 - 6, foe = px + pw / 2 + 8;
        int drop = (int) (sink * 34);
        Draw.player(c, me, floor + drop, 24);
        // Its long arm round you.
        c.fill(foe - 3, floor - 18 + drop, foe + 4, floor + drop, FOE);
        c.fill(foe - 2, floor - 23 + drop, foe + 3, floor - 18 + drop, 0xFF8A7A90);
        c.fill(foe - 1, floor - 21 + drop, foe, floor - 20 + drop, Draw.BAD);
        c.fill(me, floor - 14 + drop, foe - 3, floor - 12 + drop, FOE);
        c.fill(px, floor, px + pw, bottom, Draw.alpha(STONE, 0.9));
        c.fill(px, floor, px + pw, floor + 1, 0xFF8A868C);
    }
}
