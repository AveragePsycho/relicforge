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
    public static final int IN_X = 11, IN_Y = 13, OUT_X = 76, OUT_STEP = 23, OUT_Y = 13;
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

    // --- shared pieces (phase B) ---------------------------------------------------------------------

    /** The panel every card sits on. */
    public static void card(StackCellArt.Filler g, int w, int h) {
        ForgeFrame.inset(g, 0, 0, w, h, 0x52554E4BL);
    }

    /** A cut chevron pointing right, its middle row at {@code cy}, lit by {@code lit} (0 dark to 1 full). */
    public static void chevron(StackCellArt.Filler g, int x, int cy, double lit) {
        int lip = ForgeFrame.mix(ForgeFrame.PLATE, ForgeKit.BRASS, 0.35), cut = ForgeKit.EDGE;
        int fill = ForgeFrame.mix(ForgeFrame.FIELD, ForgeKit.ACCENT, lit);
        for (int dy = -4; dy <= 4; dy++) {
            int w = 5 - Math.abs(dy);
            int col = Math.abs(dy) == 4 ? (dy < 0 ? cut : lip) : dy < -1 ? cut : dy > 1 ? lip : fill;
            g.fill(x, cy + dy, x + w, cy + dy + 1, col);
        }
    }

    /** A small hash of a tick and a column, 0 to 1, for flicker that looks random and repeats with the loop. */
    static double flick(int t, int i) {
        int h = (t / 3) * 73856093 ^ i * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return (h & 0xFFFF) / 65535.0;
    }

    /**
     * The kiln's fire, the arrow of every kiln and furnace card: an iron grate with three tongues of flame on it that
     * flicker (ember at the root, gold at the tips), and a chevron lit by the fire after it.
     */
    public static void flame(StackCellArt.Filler g, int x0, int x1, int cy, int t) {
        int grate = cy + 6;
        g.fill(x0, grate, x1, grate + 2, ForgeKit.EDGE);
        g.fill(x0, grate, x1, grate + 1, ForgeFrame.mix(ForgeFrame.PLATE, ForgeKit.BRASS_DARK, 0.5));
        for (int x = x0 + 1; x < x1; x += 3) g.fill(x, grate + 1, x + 1, grate + 2, ForgeFrame.FIELD);
        int mid = (x0 + x1) / 2;
        int[] xs = {mid - 6, mid - 1, mid + 4};
        int[] tall = {7, 10, 6};
        for (int i = 0; i < 3; i++) {
            int h = tall[i] - (int) Math.round(flick(t, i) * 3);
            int x = xs[i], base = grate;
            g.fill(x, base - h, x + 3, base, ForgeKit.ACCENT);
            g.fill(x + 1, base - h - 1, x + 2, base - h, ForgeKit.ACCENT);
            g.fill(x + 1, base - h + 2, x + 2, base, ForgeKit.COUNTS);
            g.fill(x, base - 2, x + 3, base, ForgeFrame.mix(ForgeKit.ACCENT, ForgeKit.BAD, 0.4));
        }
        chevron(g, x1 + 1, cy, 0.55 + 0.25 * flick(t, 7));
    }

    /**
     * A pool of melt in a brass-dark rim: its colour, a lighter skin on top with a glint that drifts across it over the
     * loop, and a darker bottom.
     */
    public static void swatch(StackCellArt.Filler g, int x, int y, int w, int h, int rgb, int t) {
        int c = 0xFF000000 | rgb;
        ForgeFrame.outline(g, x - 1, y - 1, w + 2, h + 2, ForgeKit.BRASS_DARK);
        g.fill(x, y, x + w, y + h, c);
        g.fill(x, y + h - Math.max(1, h / 4), x + w, y + h, ForgeFrame.mix(c, ForgeKit.EDGE, 0.35));
        g.fill(x, y, x + w, y + 1, ForgeFrame.mix(c, ForgeKit.TEXT, 0.45));
        g.fill(x, y + 1, x + w, y + 2, ForgeFrame.mix(c, ForgeKit.TEXT, 0.2));
        int gx = x + Math.floorMod(t / 2, w + 3) - 3;
        int a = Math.max(x, gx), b = Math.min(x + w, gx + 3);
        if (b > a) g.fill(a, y, b, y + 1, ForgeFrame.mix(c, ForgeKit.TEXT, 0.8));
    }

    /** The heat a melt needs: {@code max} pips, the first {@code heat} lit from dull ember to gold; the top one is lava's. */
    public static void heatPips(StackCellArt.Filler g, int x, int y, int heat, int max) {
        for (int i = 0; i < max; i++) {
            int px = x + i * 6;
            ForgeFrame.outline(g, px - 1, y - 1, 7, 5, ForgeKit.BRASS_DARK);
            if (i < heat) {
                boolean lava = i == max - 1;
                int col = lava ? ForgeFrame.mix(ForgeKit.BAD, ForgeKit.ACCENT, 0.45)
                        : ForgeFrame.mix(ForgeFrame.mix(ForgeKit.ACCENT, ForgeKit.EDGE, 0.35), ForgeKit.COUNTS, i / (double) Math.max(1, max - 2));
                g.fill(px, y, px + 5, y + 3, col);
                g.fill(px, y, px + 5, y + 1, ForgeFrame.mix(col, ForgeKit.TEXT, 0.35));
                if (lava) g.fill(px + 2, y + 1, px + 3, y + 2, ForgeKit.COUNTS);
            } else {
                g.fill(px, y, px + 5, y + 3, ForgeFrame.FIELD);
            }
        }
    }

    // --- the kiln: melting ---------------------------------------------------------------------------

    public static final int MELT_W = 120, MELT_H = 46, MELT_SWATCH_X = 74, MELT_PIPS_X = 67, MELT_PIPS_Y = 35;

    /** An item melting: its slot, the fire, the pool of melt it makes, and the heat it needs under the pool. */
    public static void melt(StackCellArt.Filler g, int rgb, int heat, int max, int tick) {
        int t = Math.floorMod(tick, LOOP);
        card(g, MELT_W, MELT_H);
        slot(g, IN_X, IN_Y);
        flame(g, 34, 58, GROOVE_Y, t);
        swatch(g, MELT_SWATCH_X, IN_Y, 16, 16, rgb, t);
        heatPips(g, MELT_PIPS_X, MELT_PIPS_Y, heat, max);
    }

    public static boolean overHeat(double mx, double my, int max) {
        return mx >= MELT_PIPS_X - 1 && mx < MELT_PIPS_X + max * 6 && my >= MELT_PIPS_Y - 1 && my < MELT_PIPS_Y + 4;
    }

    // --- the kiln: named alloys ----------------------------------------------------------------------

    public static final int ALLOY_H = 56, ALLOY_SLOT_Y = 17, ALLOY_STEP = 44, ALLOY_X = 22, ALLOY_SHARE_Y = 41;

    public static int alloyX(int i) {
        return ALLOY_X + i * ALLOY_STEP;
    }

    /** Where the alloy's own pool sits, for {@code parts} parts. */
    public static int alloyOutX(int parts) {
        return alloyX(parts - 1) + 16 + 16;
    }

    public static int alloyWidth(int parts) {
        return Math.max(120, alloyOutX(parts) + 16 + 10);
    }

    /**
     * A named alloy: its name in its colour across the top, a slot per part with that part's melt under it and its
     * share of the clutch below, every melt running along one channel into the alloy's own pool on the right.
     */
    public static void alloy(Painter p, String name, int rgb, List<Integer> partColours, List<String> shares, int tick) {
        int t = Math.floorMod(tick, LOOP), n = partColours.size(), w = alloyWidth(n), out = alloyOutX(n);
        card(p, w, ALLOY_H);
        p.text(name, 8, 5, 0xFF000000 | rgb);
        int chan = ALLOY_SLOT_Y + 20;
        // The channel under the parts, running into the pool from below.
        int x0 = alloyX(0) + 7, x1 = out + 8;
        p.fill(x0, chan - 1, x1 + 1, chan + 2, ForgeKit.EDGE);
        p.fill(x0, chan, x1, chan + 1, ForgeFrame.FIELD);
        p.fill(x1 - 1, ALLOY_SLOT_Y + 16, x1 + 1, chan + 1, ForgeKit.EDGE);
        double[] l = light(t);
        int front = x0 + (int) Math.round(l[0] * (x1 - x0));
        for (int i = 0; i < n; i++) {
            int sx = alloyX(i), c = 0xFF000000 | partColours.get(i);
            slot(p, sx, ALLOY_SLOT_Y);
            // This part's melt: a drip from the slot into the channel, in its own colour.
            p.fill(sx + 7, ALLOY_SLOT_Y + 17, sx + 9, chan, c);
            String sh = shares.get(i);
            p.text(sh, sx + 8 - p.width(sh) / 2, ALLOY_SHARE_Y, ForgeKit.MUTED);
            if (i < n - 1) {
                int px = sx + 16 + (ALLOY_STEP - 16) / 2 - 2, py = ALLOY_SLOT_Y + 6;
                p.fill(px, py + 2, px + 5, py + 3, ForgeKit.BRASS);
                p.fill(px + 2, py, px + 3, py + 5, ForgeKit.BRASS);
            }
        }
        int lit = ForgeFrame.mix(0xFF000000 | rgb, ForgeFrame.FIELD, l[1]);
        if (Math.min(front, x1) > x0) p.fill(x0, chan, Math.min(front, x1), chan + 1, lit);
        if (front >= x1) p.fill(x1 - 1, ALLOY_SLOT_Y + 16, x1 + 1, chan, lit);
        swatch(p, out, ALLOY_SLOT_Y, 16, 16, rgb, t);
    }

    public static boolean overShare(double mx, double my, int parts) {
        if (my < ALLOY_SHARE_Y - 1 || my >= ALLOY_SHARE_Y + 9) return false;
        for (int i = 0; i < parts; i++) if (mx >= alloyX(i) - 4 && mx < alloyX(i) + 20) return true;
        return false;
    }

    // --- casting -------------------------------------------------------------------------------------

    public static final int CAST_W = 120, CAST_H = 46, CAST_MELT_X = 11, CAST_MOLD_X = 48, CAST_OUT_X = 86;

    /**
     * A cast: the kiln's melt with the units it takes, a spout over the mold that pours in time with the loop, the mold
     * in its slot, a chevron, and the piece.
     */
    public static void cast(Painter p, int rgb, int units, int tick) {
        int t = Math.floorMod(tick, LOOP);
        card(p, CAST_W, CAST_H);
        swatch(p, CAST_MELT_X, IN_Y, 16, 16, rgb, t);
        String u = "x" + units;
        p.text(u, CAST_MELT_X + 8 - p.width(u) / 2, IN_Y + 20, ForgeKit.TEXT);
        // The spout: a brass-lipped channel from the melt over the mold.
        int sy = IN_Y - 5, sx1 = CAST_MOLD_X + 9;
        p.fill(CAST_MELT_X + 17, sy - 1, sx1 + 1, sy + 2, ForgeKit.EDGE);
        p.fill(CAST_MELT_X + 17, sy, sx1, sy + 1, ForgeFrame.FIELD);
        p.fill(CAST_MELT_X + 17, sy + 2, sx1 + 1, sy + 3, ForgeKit.BRASS_DARK);
        slot(p, CAST_MOLD_X, IN_Y);
        // The pour: the channel fills, then a stream drops into the mold and holds while the mold fills.
        double[] l = light(t);
        int c = 0xFF000000 | rgb, front = CAST_MELT_X + 17 + (int) Math.round(Math.min(1, l[0] * 2) * (sx1 - CAST_MELT_X - 17));
        int lit = ForgeFrame.mix(c, ForgeFrame.FIELD, l[1]);
        p.fill(CAST_MELT_X + 17, sy, front, sy + 1, lit);
        if (l[0] >= 0.5 && l[1] < 1) {
            p.fill(sx1 - 1, sy + 1, sx1 + 1, IN_Y, lit);
            int fill = (int) Math.round(Math.min(1, (l[0] - 0.5) * 2) * 14);
            if (fill > 0) p.fill(CAST_MOLD_X + 1, IN_Y + 15 - fill, CAST_MOLD_X + 15, IN_Y + 15, ForgeFrame.mix(lit, ForgeFrame.FIELD, 0.4));
        }
        chevron(p, CAST_MOLD_X + 24, IN_Y + 8, l[0] >= 1 ? 0.25 + 0.6 * (1 - l[1]) : 0.25);
        slot(p, CAST_OUT_X, IN_Y);
    }

    public static boolean overUnits(double mx, double my) {
        return mx >= CAST_MELT_X - 1 && mx < CAST_MELT_X + 17 && my >= IN_Y - 1 && my < IN_Y + 29;
    }

    // --- the lab: reagents ---------------------------------------------------------------------------

    public static final int REAGENT_W = 150, REAGENT_H = 46, ASPECT_X = 58, ASPECT_BAR_X = 104, ASPECT_BAR_W = 38,
            ASPECT_Y = 5, ASPECT_STEP = 10, CHIP_X = 11, CHIP_Y = 33, TOX_X = 21, TOX_Y = 35;

    /** One aspect row as the card draws it: its name and its strength 0 to 1, or a name of "?" for one not yet known. */
    public record AspectRow(String name, double share) {}

    /**
     * A reagent: its slot, a pestle working in a stone bowl, a bar per aspect, its element's chip and its toxicity as a
     * row of pips. A reagent this player hasn't used yet shows "?" in every place but its item.
     *
     * @param element the element's colour, or -1 when unknown or none
     */
    public static void reagent(Painter p, List<AspectRow> rows, boolean known, int element, int toxicity, int maxToxicity, int tick) {
        int t = Math.floorMod(tick, LOOP);
        card(p, REAGENT_W, REAGENT_H);
        slot(p, IN_X, IN_Y);
        pestle(p, 32, IN_Y, t);
        if (!known) {
            p.text("?", ASPECT_X, ASPECT_Y + ASPECT_STEP, ForgeKit.MUTED);
            ForgeFrame.bar(p, ASPECT_BAR_X, ASPECT_Y + ASPECT_STEP + 3, ASPECT_BAR_W, 3, 0, ForgeKit.COUNTS, ForgeKit.ACCENT);
            chip(p, -1);
            p.text("?", TOX_X, TOX_Y - 2, ForgeKit.MUTED);
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            int y = ASPECT_Y + i * ASPECT_STEP;
            p.text(rows.get(i).name(), ASPECT_X, y, ForgeKit.TEXT);
            ForgeFrame.bar(p, ASPECT_BAR_X, y + 3, ASPECT_BAR_W, 3, rows.get(i).share(), ForgeKit.COUNTS, ForgeKit.ACCENT);
        }
        chip(p, element);
        for (int i = 0; i < maxToxicity; i++) {
            int x = TOX_X + i * 3;
            p.fill(x, TOX_Y, x + 2, TOX_Y + 3, i < toxicity ? ForgeKit.BAD : ForgeFrame.mix(ForgeFrame.FIELD, ForgeKit.BRASS_DARK, 0.4));
        }
    }

    static void chip(StackCellArt.Filler g, int element) {
        ForgeFrame.outline(g, CHIP_X - 1, CHIP_Y - 1, 9, 9, ForgeKit.BRASS_DARK);
        if (element < 0) {
            g.fill(CHIP_X, CHIP_Y, CHIP_X + 7, CHIP_Y + 7, ForgeFrame.FIELD);
            return;
        }
        int c = 0xFF000000 | element;
        g.fill(CHIP_X, CHIP_Y, CHIP_X + 7, CHIP_Y + 7, c);
        g.fill(CHIP_X, CHIP_Y, CHIP_X + 7, CHIP_Y + 1, ForgeFrame.mix(c, ForgeKit.TEXT, 0.4));
        g.fill(CHIP_X, CHIP_Y + 6, CHIP_X + 7, CHIP_Y + 7, ForgeFrame.mix(c, ForgeKit.EDGE, 0.4));
    }

    public static boolean overChip(double mx, double my) {
        return mx >= CHIP_X - 1 && mx < CHIP_X + 8 && my >= CHIP_Y - 1 && my < CHIP_Y + 8;
    }

    public static boolean overToxicity(double mx, double my, int max) {
        return mx >= TOX_X - 1 && mx < TOX_X + max * 3 + 1 && my >= TOX_Y - 2 && my < TOX_Y + 5;
    }

    public static boolean overAspects(double mx, double my) {
        return mx >= ASPECT_X - 1 && mx < REAGENT_W - 4 && my >= ASPECT_Y - 1 && my < ASPECT_Y + 4 * ASPECT_STEP;
    }

    /** A stone bowl with a pestle rocking in it, grinding in time with the loop. */
    public static void pestle(StackCellArt.Filler g, int x, int y, int t) {
        int stone = ForgeFrame.mix(ForgeKit.MUTED, ForgeFrame.FIELD, 0.35), dark = ForgeFrame.mix(stone, ForgeKit.EDGE, 0.5);
        int light = ForgeFrame.mix(stone, ForgeKit.TEXT, 0.3);
        // The bowl: a wide rim, a body narrowing to a foot.
        g.fill(x, y + 8, x + 14, y + 9, light);
        g.fill(x, y + 9, x + 14, y + 11, stone);
        g.fill(x + 1, y + 11, x + 13, y + 13, stone);
        g.fill(x + 3, y + 13, x + 11, y + 14, dark);
        g.fill(x + 4, y + 14, x + 10, y + 16, dark);
        g.fill(x + 2, y + 9, x + 12, y + 10, ForgeFrame.FIELD);
        // The pestle: a wooden handle with a stone head, leaning one way then the other.
        int lean = (int) Math.round(2 * Math.sin(2 * Math.PI * t / (double) LOOP));
        int hx = x + 6 + lean;
        int wood = ForgeFrame.mix(ForgeKit.BRASS_DARK, ForgeKit.ACCENT, 0.25);
        for (int i = 0; i < 8; i++) {
            int px = hx + (lean * (7 - i)) / 7;
            g.fill(px, y + i, px + 2, y + i + 1, i < 2 ? ForgeKit.BRASS : wood);
        }
        g.fill(x + 5 + lean / 2, y + 8, x + 9 + lean / 2, y + 10, light);
        chevron(g, x + 17, y + 8, 0.5 + 0.3 * Math.abs(Math.sin(2 * Math.PI * t / (double) LOOP)));
    }

    // --- grit in a furnace ---------------------------------------------------------------------------

    public static final int GRIT_W = 120, GRIT_H = 46, GRIT_OUT_X = 76;

    /** Grit smelting back to its metal: its slot, the fire, and the metal's slot. */
    public static void grit(StackCellArt.Filler g, int tick) {
        int t = Math.floorMod(tick, LOOP);
        card(g, GRIT_W, GRIT_H);
        slot(g, IN_X, IN_Y);
        flame(g, 34, 58, GROOVE_Y, t);
        slot(g, GRIT_OUT_X, IN_Y);
    }
}
