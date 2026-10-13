package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Utility artifacts (rf324, of rf322): the Staff Key, the Sodium Lantern and the Dowsing Compass side by side, each
 * used in turn. A use spends a charge (the pips) and charges come back one at a time. The key turns in a wooden door and
 * the door is no longer quite the same door; the lantern shows a creature through a wall; the compass needle swings
 * round and settles on a Hive. Where the key's door leads is left for the player to find.
 */
public final class UtilityDemo extends Anim {
    private static final int EACH = 70;
    private static final String[] KINDS = {"key", "lantern", "compass"};
    private static final String[] MATERIALS = {"iron", "copper", "gold"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int lit = (int) (t / EACH) % KINDS.length;
        float p = (t % EACH) / EACH;
        int col = (w - 8) / KINDS.length;
        for (int i = 0; i < KINDS.length; i++) if (c.hovering(x + 4 + i * col, y + 2, col - 4, h - 4)) lit = i;
        for (int i = 0; i < KINDS.length; i++) {
            int px = x + 4 + i * col, cx = px + col / 2;
            boolean on = i == lit;
            float q = on ? p : 0;
            Draw.box(c, px + 1, y + 3, col - 6, h - 6, on ? 0xFF2E2216 : Draw.CARD, on ? Draw.EMBER : Draw.FRAME);
            c.icon(Icon.artifact(KINDS[i], MATERIALS[i], i == 0 ? "rare" : "uncommon"), px + 5, y + 7, 1);
            String name = "item.relicforge.artifact_" + KINDS[i];
            float s = Math.min(1, (col - 34) / (float) c.width(name));
            c.scaled(name, px + 24, y + 11, s, on ? Draw.WHITE : Draw.TEXT);
            // Charges: one spent on use, back a while later.
            int charges = on && q > 0.25f && q < 0.85f ? 2 : 3;
            for (int k = 0; k < 3; k++) c.fill(px + 6 + k * 7, y + 27, px + 11 + k * 7, y + 30, k < charges ? Draw.GOOD : Draw.TRACK);
            c.tip(px + 4, y + 25, 24, 8, "guide.relicforge.ui.utility.charges");
            int sy = y + 36, sh = h - 58;
            c.fill(px + 5, sy, px + col - 9, sy + sh, Draw.STAGE);
            switch (i) {
                case 0 -> door(c, cx - 2, sy + sh, q, t);
                case 1 -> lantern(c, px + 5, sy, col - 14, sh, q, t);
                default -> compass(c, cx - 2, sy + sh / 2, q, t);
            }
            Draw.centred(c, "guide.relicforge.ui.utility." + KINDS[i], cx - 2, y + h - 18, on ? Draw.WARN : Draw.MUTED);
            c.tip(px + 1, y + 3, col - 6, h - 6, "guide.relicforge.ui.utility." + KINDS[i] + ".tip");
        }
    }

    /** A wooden door; the key turns and it becomes a plain office door under a humming strip light. */
    private static void door(Canvas c, int cx, int floor, float q, float t) {
        boolean turned = q > 0.3f;
        int dw = 14, dh = 26;
        c.fill(cx - dw / 2 - 1, floor - dh - 1, cx + dw / 2 + 1, floor, 0xFF3A2C1F);
        c.fill(cx - dw / 2, floor - dh, cx + dw / 2, floor, turned ? 0xFFC8B98A : 0xFF8A6A40);
        if (!turned) {
            c.fill(cx - dw / 2 + 2, floor - dh + 3, cx + dw / 2 - 2, floor - dh / 2 - 1, 0xFF6B4A2B);
            c.fill(cx - dw / 2 + 2, floor - dh / 2 + 1, cx + dw / 2 - 2, floor - 3, 0xFF6B4A2B);
        } else {
            c.fill(cx - 3, floor - dh + 4, cx + 3, floor - dh + 9, 0xFFB0A070);
            boolean flicker = ((int) (t / 3)) % 11 != 0;
            c.fill(cx - 9, floor - dh - 5, cx + 9, floor - dh - 3, flicker ? 0xFFFFF2B0 : 0xFF8A8060);
        }
        c.fill(cx + dw / 2 - 4, floor - dh / 2, cx + dw / 2 - 2, floor - dh / 2 + 2, Draw.WARN);
        if (q > 0.1f && q < 0.4f) Draw.sparkle(c, cx + dw / 2 + 3, floor - dh / 2, 2, Draw.WARN);
    }

    /** A wall; with the lantern lit, the creature behind it shows as a glowing outline. */
    private static void lantern(Canvas c, int x, int y, int w, int h, float q, float t) {
        int wx = x + w / 2 - 3, floor = y + h;
        c.fill(wx, y + 4, wx + 6, floor, 0xFF5A5048);
        for (int by = y + 6; by < floor; by += 5) c.fill(wx, by, wx + 6, by + 1, 0xFF3A322C);
        boolean lit = q > 0.25f;
        Draw.player(c, x + 10, floor, 20);
        if (lit) Draw.disc(c, x + 16, floor - 12, 5 + Math.sin(t * 0.3), Draw.alpha(0xFFFFB040, 0.35));
        c.fill(x + 15, floor - 14, x + 18, floor - 10, lit ? 0xFFFFC040 : 0xFF6A5A3A);
        int mx = wx + 16;
        if (lit) {
            int glow = Draw.alpha(0xFFFFFFFF, 0.6 + 0.4 * Math.sin(t * 0.25));
            Draw.outline(c, mx - 4, floor - 18, 8, 7, glow);
            Draw.outline(c, mx - 3, floor - 11, 6, 11, glow);
        }
    }

    /** A compass face whose needle swings, then settles on a Hive. */
    private static void compass(Canvas c, int cx, int cy, float q, float t) {
        Draw.disc(c, cx, cy, 13, 0xFF3A2C1F);
        Draw.ring(c, cx, cy, 13, Draw.BRASS, 1);
        double target = -Math.PI / 4;
        double a = q < 0.25f ? t * 0.2 : q < 0.6f ? target + Math.sin(t * 0.5) * (0.6f - q) * 4 : target;
        Draw.line(c, cx, cy, cx + Math.cos(a) * 10, cy + Math.sin(a) * 10, Draw.BAD, 1);
        Draw.line(c, cx, cy, cx - Math.cos(a) * 6, cy - Math.sin(a) * 6, Draw.TEXT, 1);
        Draw.disc(c, cx, cy, 1.5, Draw.BRASS_LIGHT);
        int hx = cx + 20, hy = cy - 14;
        Draw.disc(c, hx, hy, 3, BlightArt.CHITIN);
        Draw.disc(c, hx, hy, 1.5, BlightArt.TEAL);
    }
}
