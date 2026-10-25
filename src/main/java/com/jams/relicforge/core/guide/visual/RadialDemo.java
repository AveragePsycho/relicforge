package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;

/**
 * The radial menu, drawn with the menu's own ring ({@link RadialArt}: walnut wedges round a brass hub): the
 * pointer sweeps to a relic, its wedge pushes out in its rank's colour and the hub shows it; a click selects it
 * (gold rim) and the plaque names it; then a cast flies off from the player.
 */
public final class RadialDemo extends Anim {
    /** What sits in the ten core slots (null: empty). */
    private static final String[] RANKS = {"rare", "common", "fabled", "uncommon", null, "rare", "mythic", null, "common", null};
    private static final int[] PICKS = {2, 6, 0, 5};
    private static final int EACH = 70, SLOTS = RANKS.length;
    private final float[] push = new float[SLOTS];
    private int lastTick = -1;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), into = t % EACH;
        int round = (int) (t / EACH), pick = PICKS[round % PICKS.length], before = PICKS[(round + PICKS.length - 1) % PICKS.length];
        RadialArt.Layout l = new RadialArt.Layout(x + 62, y + 62, 20, 40, y + 118);
        float aim = Math.min(1, into / 18f);
        int hovered = aim >= 1 ? pick : -1;
        // Ease the pointed-at wedge out, once a tick.
        if (ticks != lastTick) {
            lastTick = ticks;
            for (int i = 0; i < SLOTS; i++) push[i] += ((i == hovered ? 1 : 0) - push[i]) * 0.5f;
        }
        int selected = into > 26 ? pick : before;
        RadialArt.Slot[] slots = new RadialArt.Slot[SLOTS];
        for (int i = 0; i < SLOTS; i++) {
            slots[i] = RANKS[i] == null ? new RadialArt.Slot(false, 0xFFFFFF, i == selected, false, false, 0)
                    : new RadialArt.Slot(true, Draw.rank(RANKS[i]) & 0xFFFFFF, i == selected, false, false, i == 3 ? 0.4 : 0);
        }
        RadialArt.draw(c::fill, l, slots, hovered, push);
        for (int i = 0; i < SLOTS; i++) {
            int[] p = RadialArt.at(l, i, SLOTS, l.iconRadius() + RadialArt.PUSH * push[i]);
            if (RANKS[i] != null) c.icon(Icon.relic(RANKS[i]), p[0] - 6, p[1] - 6, 0.75f);
            int[] q = RadialArt.at(l, i, SLOTS, l.rOut() + 7 + RadialArt.PUSH * push[i]);
            String num = Canvas.literal(String.valueOf((i + 1) % 10));
            c.text(num, q[0] - c.width(num) / 2 + 1, q[1] - 4, i == selected ? 0xFFFFD24A : i == hovered ? Draw.WHITE : 0xFF8A8070);
        }
        // The hub shows the pointed-at (or selected) relic large.
        int shown = hovered >= 0 ? hovered : selected;
        if (RANKS[shown] != null) c.icon(Icon.relic(RANKS[shown]), l.cx() - 10, l.cy() - 10, 1.25f);
        // The pointer, from the middle out to the wedge.
        int[] tip = RadialArt.at(l, pick, SLOTS, l.iconRadius() * aim);
        Draw.cursor(c, tip[0] + 2, tip[1] + 2, into > 22 && into < 28);
        // The plaque names it.
        int px = x + 124, py = y + 10, pw = w - 128;
        int accent = Draw.rank(RANKS[shown] == null ? "common" : RANKS[shown]) & 0xFFFFFF;
        ForgeFrame.plaque(c::fill, px, py, pw, 30, accent);
        c.text("rarity.relicforge." + (RANKS[shown] == null ? "common" : RANKS[shown]), px + 6, py + 5, 0xFF000000 | accent);
        c.text("guide.relicforge.ui.radial.pick", px + 6, py + 17, 0xFFB8AE9C);
        // The pick, cast.
        int sx = x + 150, sy = y + 104;
        Draw.player(c, sx, sy, 32);
        if (into > 30 && into < 60) {
            float f = (into - 30) / 30f;
            int bx = sx + 8 + (int) (f * 72), by = sy - 20 - (int) (Math.sin(f * Math.PI) * 10);
            int col = Draw.rank(RANKS[pick]);
            for (int k = 0; k < 6; k++) c.fill(bx - k * 4, by + (k % 2), bx - k * 4 + 3, by + 3 + (k % 2), Draw.alpha(col, 1 - k / 6.0));
            Draw.disc(c, bx + 2, by + 1, 3, col);
            Draw.key(c, "guide.relicforge.ui.key.cast", sx - 7, sy - 52, into < 36);
        }
        c.text("guide.relicforge.ui.cast", sx + 14, y + h - 12, Draw.MUTED);
    }
}
