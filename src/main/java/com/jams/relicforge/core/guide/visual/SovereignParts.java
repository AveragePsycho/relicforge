package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Where to hit a Sovereign (rf314): the great body on the left with its legs, trunk and heart picked out in turn (or
 * under the mouse), and on the right what a blow there does: legs take it all and bring it to its knees, the trunk
 * takes half, the heart double, triple while it Listens; heart nodes in the walls shield it until they're broken.
 */
public final class SovereignParts extends Anim {
    private static final String[] PARTS = {"legs", "trunk", "heart", "nodes"};
    private static final int EACH = 60;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, 146, h - 4);
        float t = time(partial);
        int lit = (int) (t / EACH) % PARTS.length;
        int bx = x + 70, ground = y + h - 8;
        int[][] boxes = {{bx - 46, ground - 34, 92, 34}, {bx - 34, ground - 74, 68, 40}, {bx - 10, ground - 64, 20, 20}, {x + 4, y + 6, 18, h - 14}};
        for (int i = 0; i < PARTS.length; i++) if (c.hovering(boxes[i][0], boxes[i][1], boxes[i][2], boxes[i][3])) lit = i;
        boolean listening = lit == 2 && (t % EACH) > EACH / 2f;
        double sway = Math.sin(t * 0.06) * 2;
        // Walls with heart nodes, linked to the heart while they stand.
        for (int i = 0; i < 3; i++) {
            int ny = y + 18 + i * 32;
            c.fill(x + 4, ny - 6, x + 22, ny + 6, BlightArt.CHITIN);
            Draw.disc(c, x + 13, ny, 4, lit == 3 ? Draw.WHITE : BlightArt.TEAL);
            Draw.line(c, x + 17, ny, bx, ground - 54 + sway, Draw.alpha(BlightArt.TEAL, lit == 3 ? 0.8 : 0.3), 1);
        }
        // Legs.
        int legC = lit == 0 ? 0xFF6A4E88 : BlightArt.CHITIN;
        for (int i = 0; i < 4; i++) {
            int lx = bx - 40 + i * 24, kneel = lit == 0 && i < 2 && (t % EACH) > EACH / 2f ? 8 : 0;
            Draw.line(c, lx + 6, ground - 34 + kneel, lx, ground - 16 + kneel / 2, legC, 4);
            Draw.line(c, lx, ground - 16 + kneel / 2, lx + 3, ground, legC, 3);
        }
        // Trunk.
        int ty = (int) (ground - 74 + sway);
        int hull = lit == 1 ? 0xFF3A2C50 : BlightArt.CHITIN;
        for (int dy = 0; dy < 40; dy++) {
            int half = 34 - (int) (Math.max(0, 8 - dy) * 1.6) - Math.max(0, dy - 30) * 2;
            c.fill(bx - half, ty + dy, bx + half, ty + dy + 1, dy % 10 == 0 ? BlightArt.SHEEN : hull);
        }
        for (int i = 0; i < 5; i++) c.fill(bx - 30 + i * 14, ty - 6 - i % 2 * 4, bx - 27 + i * 14, ty, BlightArt.TEAL);
        // Heart, flaring while it Listens.
        double beat = 0.5 + 0.5 * Math.sin(t * 0.3);
        Draw.disc(c, bx, ty + 18, 7 + beat, lit == 2 ? Draw.WHITE : Draw.alpha(BlightArt.TEAL, 0.9));
        Draw.disc(c, bx, ty + 18, 4, BlightArt.ICHOR);
        if (listening) {
            Draw.ring(c, bx, ty + 18, 14 + (t % 10), Draw.alpha(Draw.WARN, 0.7), 1);
            Draw.player(c, bx + 74, ground, 12);
            BlightArt.tag(c, "guide.relicforge.ui.sovereign.listening", bx, y + 4, Draw.WARN, null);
        }
        // What a blow there does.
        int rx = x + 154;
        for (int i = 0; i < PARTS.length; i++) {
            int ry = y + 8 + i * 29;
            boolean on = i == lit;
            if (on) c.fill(rx - 3, ry - 3, x + w - 2, ry + 23, Draw.alpha(BlightArt.TEAL, 0.14));
            c.text("guide.relicforge.ui.sovereign." + PARTS[i], rx, ry, on ? Draw.WHITE : BlightArt.TEAL);
            c.text("guide.relicforge.ui.sovereign." + PARTS[i] + ".mult", rx, ry + 10, on ? Draw.WARN : Draw.MUTED);
            c.tip(rx - 3, ry - 3, x + w - rx, 26, "guide.relicforge.ui.sovereign." + PARTS[i] + ".tip");
        }
        for (int i = 0; i < 3; i++) c.tip(boxes[i][0], boxes[i][1], boxes[i][2], boxes[i][3], "guide.relicforge.ui.sovereign." + PARTS[i] + ".tip");
    }
}
