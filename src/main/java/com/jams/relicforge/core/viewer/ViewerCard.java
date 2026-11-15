package com.jams.relicforge.core.viewer;

import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.ui.StackCellArt;

import java.util.List;

/**
 * How a recipe viewer category looks (create-tier plan 02): the Forge Kit's walnut panel, slots cut into it as dark
 * fields, and the thing that does the work drawn small between them. Plain filled rectangles and a few words, so the
 * JEI category and the offline preview (tools/ui_preview/ViewerPreview.java) draw the very same picture.
 *
 * <p>No sentences: a chance under its slot, a mark for a Rich working. The picture explains itself.
 */
public final class ViewerCard {
    private ViewerCard() {}

    /** Fills, and the few words a card prints (in the game's font). */
    public interface Painter extends StackCellArt.Filler {
        void text(String s, int x, int y, int argb);

        int width(String s);
    }

    /** A Works card's height, and its width with room for the most outputs a Works row has. */
    public static final int H = 46, W = width(ViewerRecipes.MAX_OUTPUTS);
    /** Where JEI puts the input's item (its 16 x 16 top left), and the outputs'. */
    public static final int IN_X = 11, IN_Y = 13, OUT_X = 76, OUT_STEP = 20, OUT_Y = 13;
    /** The groove's run, from the input's slot to the outputs', and its middle row. */
    public static final int GROOVE_X0 = 33, GROOVE_X1 = 64, GROOVE_Y = IN_Y + 8;
    /** The Rich mark under the groove, and its hover box. */
    public static final int RICH_X = 45, RICH_Y = 31, RICH_W = 7, RICH_H = 9;
    /** One turn of the groove's light, in ticks. */
    public static final int LOOP = 40;

    public static int outX(int i) {
        return OUT_X + OUT_STEP * i;
    }

    /** A Works card's width for a category whose rows have at most {@code outputs} outputs (never under 120). */
    public static int width(int outputs) {
        return Math.max(120, outX(Math.max(1, outputs) - 1) + 26);
    }

    /**
     * A Works category's recipe: the panel, the input's slot, the rune-cut groove lighting from left to right over
     * {@link #LOOP} ticks, a slot per output with its chance under it, and the Rich mark when it is one.
     *
     * @param w       the card's width ({@link #width})
     * @param chances one label per output ("" for a sure thing)
     * @param tick    the viewer's tick, any number (taken modulo {@link #LOOP})
     */
    public static void works(Painter p, int w, List<String> chances, boolean rich, int tick) {
        ForgeFrame.inset(p, 0, 0, w, H, 0x52554E4BL);
        slot(p, IN_X, IN_Y);
        groove(p, GROOVE_X0, GROOVE_X1, GROOVE_Y, Math.floorMod(tick, LOOP));
        for (int i = 0; i < chances.size(); i++) {
            int x = outX(i);
            slot(p, x, OUT_Y);
            String c = chances.get(i);
            if (!c.isEmpty()) p.text(c, x + 8 - p.width(c) / 2, OUT_Y + 19, ForgeKit.MUTED);
        }
        if (rich) richMark(p, RICH_X, RICH_Y);
    }

    /** Whether the mouse is over the Rich mark (its tooltip). */
    public static boolean overRich(double mx, double my) {
        return mx >= RICH_X - 1 && mx < RICH_X + RICH_W + 1 && my >= RICH_Y - 1 && my < RICH_Y + RICH_H + 1;
    }

    /**
     * A slot cut into the wood round an item at ({@code x}, {@code y}): a brass-dark rim, a dark field, its top and left
     * inner walls in shadow and its lower wall catching the light (light comes from the top left).
     */
    public static void slot(StackCellArt.Filler g, int x, int y) {
        ForgeFrame.outline(g, x - 1, y - 1, 18, 18, ForgeKit.BRASS_DARK);
        g.fill(x, y, x + 16, y + 16, ForgeFrame.FIELD);
        g.fill(x, y, x + 16, y + 1, ForgeKit.EDGE);
        g.fill(x, y + 1, x + 1, y + 16, ForgeKit.EDGE);
        g.fill(x + 1, y + 15, x + 16, y + 16, ForgeFrame.PLATE);
        g.fill(x + 15, y + 1, x + 16, y + 15, ForgeFrame.PLATE);
    }

    /** How lit the groove is at {@code t} (0 to LOOP-1): its front (0 to 1), and how much the light has faded (0 to 1). */
    static double[] light(int t) {
        int run = LOOP * 7 / 10, hold = LOOP * 9 / 10;
        if (t < run) return new double[] {(t + 1) / (double) run, 0};
        if (t < hold) return new double[] {1, 0};
        return new double[] {1, (t - hold + 1) / (double) (LOOP - hold)};
    }

    /**
     * A Works module's arrow: a groove cut along the wood with rune strokes branching off it, above and below in turn,
     * ending in a cut chevron. The light runs along it from the input to the outputs, as Mana runs through a carved
     * keystone, holds, and fades.
     */
    public static void groove(StackCellArt.Filler g, int x0, int x1, int cy, int t) {
        int lip = ForgeFrame.mix(ForgeFrame.PLATE, ForgeKit.BRASS, 0.35), cut = ForgeKit.EDGE, dark = ForgeFrame.FIELD;
        // The channel: a shadowed top wall, three dark rows, a lit lower lip.
        g.fill(x0, cy - 2, x1, cy - 1, cut);
        g.fill(x0, cy - 1, x1, cy + 2, dark);
        g.fill(x0, cy + 2, x1, cy + 3, lip);
        // Rune strokes: one every six pixels, up then down, each a 1 px cut with its lit right edge.
        for (int x = x0 + 3, i = 0; x < x1 - 2; x += 6, i++) {
            int y0 = i % 2 == 0 ? cy - 5 : cy + 3, y1 = i % 2 == 0 ? cy - 2 : cy + 6;
            g.fill(x, y0, x + 1, y1, cut);
            g.fill(x + 1, y0, x + 2, y1, lip);
        }
        // The chevron: rows narrowing to its point, cut like the channel.
        for (int dy = -4; dy <= 4; dy++) {
            int w = 5 - Math.abs(dy);
            int col = dy < -1 ? cut : dy > 1 ? lip : dark;
            if (Math.abs(dy) == 4) col = dy < 0 ? cut : lip;
            g.fill(x1, cy + dy, x1 + w, cy + dy + 1, col);
        }

        double[] l = light(t);
        int total = x1 + 4 - x0, front = x0 + (int) Math.round(l[0] * total);
        double fade = l[1];
        int ember = ForgeFrame.mix(ForgeKit.ACCENT, dark, fade), core = ForgeFrame.mix(ForgeKit.COUNTS, dark, fade),
                head = ForgeFrame.mix(ForgeKit.BRASS_LIGHT, dark, fade);
        int litEnd = Math.min(front, x1);
        if (litEnd > x0) {
            g.fill(x0, cy - 1, litEnd, cy + 2, ember);
            g.fill(x0, cy, litEnd, cy + 1, core);
        }
        for (int x = x0 + 3, i = 0; x < x1 - 2; x += 6, i++) {
            if (x >= front) break;
            int y0 = i % 2 == 0 ? cy - 5 : cy + 3, y1 = i % 2 == 0 ? cy - 2 : cy + 6;
            g.fill(x, y0, x + 1, y1, ember);
        }
        if (front > x1) {
            for (int dy = -2; dy <= 2; dy++) {
                int w = Math.min(5 - Math.abs(dy), front - x1);
                if (w > 0) g.fill(x1, cy + dy, x1 + w, cy + dy + 1, dy == 0 ? core : ember);
            }
        }
        // The running front: two bright pixels while the light travels.
        if (fade == 0 && l[0] < 1 && front > x0 + 1) {
            int fx = Math.min(front, x1 + 3);
            g.fill(fx - 2, cy - 1, fx, cy + 2, head);
        }
    }

    /**
     * The Rich mark: a small stoppered flask of condensed Mana, brass-rimmed, for the module's Deed III craft (worked
     * only with a flask pressed Rich).
     */
    public static void richMark(StackCellArt.Filler g, int x, int y) {
        g.fill(x + 2, y, x + 5, y + 1, ForgeKit.BRASS_LIGHT);
        g.fill(x + 2, y + 1, x + 5, y + 2, ForgeKit.BRASS_DARK);
        g.fill(x, y + 2, x + 7, y + 3, ForgeKit.BRASS_DARK);
        g.fill(x, y + 3, x + 1, y + 8, ForgeKit.BRASS_DARK);
        g.fill(x + 6, y + 3, x + 7, y + 8, ForgeKit.BRASS_DARK);
        g.fill(x, y + 8, x + 7, y + 9, ForgeKit.BRASS_DARK);
        g.fill(x + 1, y + 3, x + 6, y + 8, ForgeFrame.mix(Draw.MANA, ForgeFrame.FIELD, 0.35));
        g.fill(x + 1, y + 5, x + 6, y + 8, Draw.MANA);
        g.fill(x + 1, y + 3, x + 2, y + 5, ForgeKit.BRASS_LIGHT);
    }
}
