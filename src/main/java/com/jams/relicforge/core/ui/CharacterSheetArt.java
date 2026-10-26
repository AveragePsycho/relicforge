package com.jams.relicforge.core.ui;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The character sheet (J), drawn on a {@link Canvas} so the screen and the offline preview
 * ({@code tools/ui_preview/CharacterPreview}) draw the same thing. Left: level and XP, the points to spend
 * on their own plaque, and the six attributes (total, with what was spent and what gear adds under the name).
 * Right: the derived stats in groups, the pools as what they really are (Mana 56, 2.4/s); hovering an
 * attribute marks the stats it feeds with what one more point (five with shift) would add.
 */
public final class CharacterSheetArt {
    private CharacterSheetArt() {}

    public static final int W = 360, H = 224;
    public static final int ROW = 18, STAT_ROW = 11, PLUS = 14;
    /** Left column (level, points, attributes) and right column (stats), from the window's left edge. */
    public static final int LEFT = 10, LEFT_W = 146, RIGHT = 170, RIGHT_W = W - RIGHT - 12;
    private static final int LEVEL_Y = 24, BAR_Y = 36, XP_Y = 44, POINTS_Y = 54, POINTS_H = 16, ATTR_HEAD_Y = 76, ATTR_TOP = 88;
    private static final int STAT_TOP = 40;
    private static final int XP_TOP = 0xFFC9A0FF, XP_BOTTOM = 0xFF7A4CC8, STAT_INK = 0xFFD0C6B0, FAINT = 0xFF6A6050;
    private static final float SMALL = 0.75f;

    /** One attribute: points spent on it and its total (gear and effects make up the rest). */
    public record Attr(Attribute attribute, String name, int spent, double total) {}

    /** One derived stat line with its shown name, and its real value where it has one (pool size, per second), else NaN. */
    public record Line(StatSheet.Line line, String name, double actual) {}

    /**
     * Everything the sheet shows.
     *
     * @param xpInto XP into this level; {@code xpNeed} what the level takes (0 when fully assimilated)
     */
    /** {@code leaves}: New Leaf pages turned, shown by the level in their Path's {@code ink} with the XP they cost. */
    public record Sheet(int level, long xpInto, long xpNeed, double progress, int unspent, List<Attr> attrs, List<Line> lines, int leaves, int ink) {
        public Sheet(int level, long xpInto, long xpNeed, double progress, int unspent, List<Attr> attrs, List<Line> lines) {
            this(level, xpInto, xpNeed, progress, unspent, attrs, lines, 0, 0);
        }
    }

    /** What the mouse is over after a draw. */
    public record Hover(Attribute attr, Attribute plus, StatSheet.Line line, boolean core, int maxScroll, boolean crew) {}

    /**
     * Crews: someone else's sheet, read only (Inspect): {@code title} replaces the sheet's heading (a literal, their
     * name), no + plates, and the button opens their Spatial Core view. Null for the player's own sheet.
     */
    public record Other(String title) {}

    // --- layout, shared with the screen's clicks ---------------------------------------------

    /** The + beside an attribute, as {x, y}. */
    public static int[] plusAt(int x, int y, Attribute a) {
        return new int[] {x + LEFT + LEFT_W - PLUS - 2, y + ATTR_TOP + a.ordinal() * ROW + 2};
    }

    /** The Spatial Core button, as {x, y, w, h}. */
    public static int[] coreButton(Canvas c, int x, int y) {
        return new int[] {x + LEFT, y + H - 22, Math.max(80, c.width("screen.relicforge.core.open") + 16), 14};
    }

    /** Crews: the Crew page button, beside the Spatial Core button, as {x, y, w, h}. */
    public static int[] crewButton(Canvas c, int x, int y) {
        int[] core = coreButton(c, x, y);
        return new int[] {core[0] + core[2] + 6, core[1], Math.max(50, c.width("screen.relicforge.crew") + 16), core[3]};
    }

    public static int statRows() {
        return (H - STAT_TOP - 12) / STAT_ROW;
    }

    // --- the stat list: lines under group headings ------------------------------------------

    /** A row of the stat list: a group heading (lang key) or a line. */
    private record Entry(String heading, Line line) {}

    private static String group(String stat) {
        int i = Stats.all().indexOf(Stats.def(stat));
        if (i < 0) return "elements";
        if (i <= Stats.all().indexOf(Stats.def(Stats.ATTACK_SPEED))) return "offence";
        if (i <= Stats.all().indexOf(Stats.def(Stats.STAMINA_REGEN))) return "recovery";
        if (i <= Stats.all().indexOf(Stats.def(Stats.MOVE_SPEED))) return "defence";
        return "elements";
    }

    private static List<Entry> entries(List<Line> lines) {
        List<Entry> out = new ArrayList<>();
        String last = null;
        for (Line l : lines) {
            String gr = group(l.line().stat());
            if (!gr.equals(last)) out.add(new Entry("screen.relicforge.character.group." + gr, null));
            last = gr;
            out.add(new Entry(null, l));
        }
        return out;
    }

    // --- drawing ---------------------------------------------------------------------------

    /**
     * Draws the sheet with its top-left at (x, y).
     *
     * @param scroll stat list rows scrolled past (clamped by the caller to {@link Hover#maxScroll})
     * @param shift  shift is held (the + spends five)
     * @param millis a clock for the lit points plaque's slow pulse
     */
    public static Hover draw(Canvas c, Sheet s, int x, int y, long seed, int scroll, boolean shift, long millis) {
        return draw(c, s, x, y, seed, scroll, shift, millis, null);
    }

    /** As above; with {@code other} set, someone else's sheet, read only (Crews' Inspect). */
    public static Hover draw(Canvas c, Sheet s, int x, int y, long seed, int scroll, boolean shift, long millis, Other other) {
        ForgeFrame.window(c::fill, x, y, W, H, seed);
        boolean own = other == null;
        if (!own) s = new Sheet(s.level(), s.xpInto(), s.xpNeed(), s.progress(), 0, s.attrs(), s.lines(), s.leaves(), s.ink());
        // Title between two rules, and the line between the columns.
        String title = own ? "screen.relicforge.character" : Canvas.literal(other.title());
        int tw = c.width(title);
        shadowed(c, title, x + W / 2 - tw / 2, y + 9, ForgeFrame.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, x + 10, x + W / 2 - tw / 2 - 8, y + 13);
        ForgeFrame.rule(c::fill, x + W / 2 + tw / 2 + 8, x + W - 10, y + 13);
        c.fill(x + RIGHT - 8, y + 26, x + RIGHT - 7, y + H - 10, ForgeFrame.BRASS_DARK);
        c.fill(x + RIGHT - 7, y + 26, x + RIGHT - 6, y + H - 10, 0x14FFFFFF);

        // Level, the XP bar, and the XP numbers under it.
        int lx = x + LEFT;
        shadowed(c, "screen.relicforge.character.level", lx, y + LEVEL_Y, XP_TOP, s.level());
        if (s.leaves() > 0) {
            // New Leaf: the page this run is on, and what every level costs for it.
            String page = Canvas.literal(com.jams.relicforge.core.leaf.Leaves.roman(s.leaves()) + "  +"
                    + com.jams.relicforge.core.leaf.Leaves.penaltyPercent(s.leaves()) + "% XP");
            small(c, page, lx + LEFT_W - smallWidth(c, page), y + LEVEL_Y + 1, s.ink() == 0 ? ForgeFrame.MUTED : s.ink());
        }
        ForgeFrame.bar(c::fill, lx + 1, y + BAR_Y, LEFT_W - 2, 5, s.progress(), XP_TOP, XP_BOTTOM);
        if (s.xpNeed() <= 0) {
            small(c, "screen.relicforge.character.max", lx + 1, y + XP_Y, ForgeFrame.MUTED);
        } else {
            String xp = Canvas.literal(String.format(Locale.ROOT, "%,d / %,d", s.xpInto(), s.xpNeed()));
            small(c, xp, lx + LEFT_W - smallWidth(c, xp), y + XP_Y, ForgeFrame.MUTED);
            small(c, Canvas.literal(num(100.0 * s.xpInto() / s.xpNeed()) + "%"), lx + 1, y + XP_Y, 0xFF9A80C8);
        }

        if (own) points(c, lx, y + POINTS_Y, s.unspent(), millis);

        // Attributes: a plate each, the total before its +, and under the name what was spent and what gear adds.
        heading(c, "screen.relicforge.character.attributes", lx, y + ATTR_HEAD_Y, LEFT_W);
        Attribute hoverAttr = null, hoverPlus = null;
        for (Attr at : s.attrs()) {
            Attribute a = at.attribute();
            int row = y + ATTR_TOP + a.ordinal() * ROW;
            boolean over = c.hovering(lx, row, LEFT_W, ROW - 1);
            if (over) hoverAttr = a;
            c.fill(lx, row, lx + LEFT_W, row + ROW - 1, over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            c.fill(lx, row, lx + LEFT_W, row + 1, 0x18FFFFFF);
            c.fill(lx, row + ROW - 2, lx + LEFT_W, row + ROW - 1, 0x40000000);
            double gear = at.total() - at.spent();
            boolean split = Math.abs(gear) > 1e-6;
            shadowed(c, Canvas.literal(at.name()), lx + 5, row + (split ? 2 : 5), ForgeFrame.INK);
            if (split) {
                String spent = "screen.relicforge.character.spent", g = "screen.relicforge.character.gear";
                small(c, spent, lx + 5, row + 11, ForgeFrame.MUTED, at.spent());
                small(c, g, lx + 5 + smallWidth(c, spent, at.spent()) + 4, row + 11, gear > 0 ? ForgeFrame.GOOD : 0xFFE07060,
                        (gear > 0 ? "+" : "") + num(gear));
            }
            int[] p = plusAt(x, y, a);
            boolean overPlus = c.hovering(p[0], p[1], PLUS, PLUS);
            if (overPlus && s.unspent() > 0) hoverPlus = a;
            String total = num(at.total());
            if (overPlus && s.unspent() > 0) { // what the click will make it
                String next = "+" + Math.min(s.unspent(), shift ? 5 : 1);
                int nw = c.width(Canvas.literal(next));
                c.text(Canvas.literal(next), p[0] - 4 - nw, row + 5, ForgeFrame.GOOD);
                shadowed(c, Canvas.literal(total), p[0] - 7 - nw - c.width(Canvas.literal(total)), row + 5, ForgeFrame.VALUE);
            } else {
                shadowed(c, Canvas.literal(total), p[0] - 4 - c.width(Canvas.literal(total)), row + 5, ForgeFrame.VALUE);
            }
            if (own) plus(c, p[0], p[1], s.unspent() > 0, overPlus);
        }

        // Derived stats: a scrolling list in groups, values right-aligned, long names trimmed.
        int sx = x + RIGHT, sw = RIGHT_W - 6, sy = y + STAT_TOP, rows = statRows();
        heading(c, "screen.relicforge.character.stats_title", sx, y + 26, RIGHT_W);
        List<Entry> list = entries(s.lines());
        int maxScroll = Math.max(0, list.size() - rows);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        Attribute feeding = hoverPlus != null ? hoverPlus : hoverAttr;
        int per = hoverPlus != null && shift ? Math.min(5, s.unspent()) : 1;
        StatSheet.Line hoverLine = null;
        for (int i = 0; i < rows && i + scroll < list.size(); i++) {
            Entry e = list.get(i + scroll);
            int ly = sy + i * STAT_ROW;
            if (e.heading() != null) {
                small(c, e.heading(), sx, ly + 2, ForgeFrame.BRASS);
                ForgeFrame.rule(c::fill, sx + smallWidth(c, e.heading()) + 4, sx + sw + 2, ly + 4);
                continue;
            }
            StatSheet.Line l = e.line().line();
            StatRules.Feed feed = feeding == null ? null : StatRules.feedOf(feeding, l.stat());
            boolean over = c.hovering(sx - 2, ly - 1, sw + 4, STAT_ROW);
            if (over) hoverLine = l;
            if (over) c.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, ForgeFrame.PLATE_HOVER);
            else if (feed != null) c.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, 0x22E8C77A);
            else if (i % 2 == 0) c.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, 0x10FFFFFF);
            if (feed != null) c.fill(sx - 2, ly - 1, sx - 1, ly + STAT_ROW - 1, ForgeFrame.BRASS_LIGHT);

            String value = value(e.line());
            int vw = c.width(Canvas.literal(value));
            int vx = sx + sw - vw;
            boolean capped = Stats.def(l.stat()).cap() > 0 && Math.abs(l.raw() - l.effective()) > 1e-4;
            c.text(Canvas.literal(value), vx, ly + 1, capped ? ForgeFrame.VALUE : ForgeFrame.GOOD);
            // Beside it: what a point of the hovered attribute adds, or for the pools the bonus behind the real number.
            String side = feed != null ? amount(l.stat(), feed.perPoint() * per) : Double.isNaN(e.line().actual()) ? "" : amount(l.stat(), bonus(l));
            int sideW = side.isEmpty() ? 0 : smallWidth(c, Canvas.literal(side)) + 4;
            if (!side.isEmpty()) small(c, Canvas.literal(side), vx - sideW, ly + 2, feed != null ? ForgeFrame.BRASS_LIGHT : ForgeFrame.MUTED);
            String name = e.line().name();
            int room = sw - vw - sideW - 4;
            if (c.width(Canvas.literal(name)) > room) {
                while (name.length() > 1 && c.width(Canvas.literal(name + "…")) > room) name = name.substring(0, name.length() - 1);
                name = name.trim() + "…";
            }
            c.text(Canvas.literal(name), sx, ly + 1, over || feed != null ? ForgeFrame.INK : STAT_INK);
        }
        if (list.isEmpty()) c.paragraph("screen.relicforge.character.no_stats", sx, sy, sw, ForgeFrame.MUTED);
        if (maxScroll > 0) { // the scrollbar
            int bx = x + W - 9, view = rows * STAT_ROW, h = Math.max(10, view * rows / list.size());
            int by = sy - 1 + (view - h) * scroll / maxScroll;
            c.fill(bx, sy - 1, bx + 2, sy - 1 + view, 0x40000000);
            c.fill(bx, by, bx + 2, by + h, ForgeFrame.BRASS);
        }

        // The way back to the Spatial Core.
        int[] b = coreButton(c, x, y);
        boolean overCore = c.hovering(b[0], b[1], b[2], b[3]);
        c.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], overCore ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        ForgeFrame.outline(c::fill, b[0], b[1], b[2], b[3], overCore ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        c.fill(b[0] + 1, b[1] + 1, b[0] + b[2] - 1, b[1] + 2, 0x30FFFFFF);
        String core = own ? "screen.relicforge.core.open" : "screen.relicforge.crew.inspect.core";
        c.text(core, b[0] + b[2] / 2 - c.width(core) / 2, b[1] + 3, overCore ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);
        boolean overCrew = false;
        if (own) { // Crews: the way to the Crew page
            int[] cb = crewButton(c, x, y);
            overCrew = c.hovering(cb[0], cb[1], cb[2], cb[3]);
            c.fill(cb[0], cb[1], cb[0] + cb[2], cb[1] + cb[3], overCrew ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            ForgeFrame.outline(c::fill, cb[0], cb[1], cb[2], cb[3], overCrew ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
            c.fill(cb[0] + 1, cb[1] + 1, cb[0] + cb[2] - 1, cb[1] + 2, 0x30FFFFFF);
            String crew = "screen.relicforge.crew";
            c.text(crew, cb[0] + cb[2] / 2 - c.width(crew) / 2, cb[1] + 3, overCrew ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);
        }
        return new Hover(hoverAttr, own ? hoverPlus : null, hoverLine, overCore, maxScroll, overCrew);
    }

    /**
     * The points to spend, on a plaque of their own so a big number never runs into anything: a gem, the label,
     * the count. Lit (and slowly breathing) while there are points; dim at none.
     */
    private static void points(Canvas c, int x, int y, int unspent, long millis) {
        boolean lit = unspent > 0;
        double pulse = lit ? 0.5 + 0.5 * Math.sin(millis / 1000.0 * Math.PI * 0.8) : 0;
        int edge = lit ? ForgeFrame.mix(ForgeFrame.BRASS, ForgeFrame.BRASS_LIGHT, pulse) : ForgeFrame.BRASS_DARK;
        c.fill(x - 1, y - 1, x + LEFT_W + 1, y + POINTS_H + 1, edge);
        c.fill(x, y, x + LEFT_W, y + POINTS_H, lit ? 0xFF2C2016 : ForgeFrame.FIELD);
        c.fill(x, y, x + LEFT_W, y + 1, lit ? 0x30FFFFFF : 0x10FFFFFF);
        // The gem: a small cut stone, violet when there is something to spend.
        int gx = x + 5, gy = y + 4, top = lit ? 0xFFE0C8FF : 0xFF4A4038, mid = lit ? 0xFF9A70E8 : 0xFF3A322C, low = lit ? 0xFF5A38A8 : 0xFF2A241F;
        c.fill(gx + 3, gy, gx + 5, gy + 1, top);
        c.fill(gx + 1, gy + 1, gx + 7, gy + 3, top);
        c.fill(gx, gy + 3, gx + 8, gy + 5, mid);
        c.fill(gx + 1, gy + 5, gx + 7, gy + 7, low);
        c.fill(gx + 3, gy + 7, gx + 5, gy + 8, low);
        if (lit) c.fill(gx + 2, gy + 1, gx + 3, gy + 2, 0xFFFFFFFF);
        c.text("screen.relicforge.character.unspent", x + 17, y + 4, lit ? ForgeFrame.INK : ForgeFrame.MUTED);
        String n = String.format(Locale.ROOT, "%,d", unspent);
        int room = LEFT_W - 22 - c.width("screen.relicforge.character.unspent") - 6;
        float scale = Math.min(1, room / (float) Math.max(1, c.width(Canvas.literal(n))));
        int nw = (int) Math.ceil(c.width(Canvas.literal(n)) * scale);
        if (scale >= 1) shadowed(c, Canvas.literal(n), x + LEFT_W - 5 - nw, y + 4, lit ? ForgeFrame.VALUE : ForgeFrame.MUTED);
        else c.scaled(Canvas.literal(n), x + LEFT_W - 5 - nw, y + 4 + (9 - 9 * scale) / 2, scale, lit ? ForgeFrame.VALUE : ForgeFrame.MUTED);
    }

    /** A brass heading with a rule running to the column's edge. */
    private static void heading(Canvas c, String key, int x, int y, int w) {
        shadowed(c, key, x, y, ForgeFrame.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, x + c.width(key) + 4, x + w, y + 4);
    }

    /** The + plate: lit while there are points to spend. */
    private static void plus(Canvas c, int x, int y, boolean enabled, boolean over) {
        c.fill(x, y, x + PLUS, y + PLUS, enabled && over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.EDGE);
        c.fill(x + 1, y + 1, x + PLUS - 1, y + PLUS - 1, !enabled ? 0xFF241A12 : over ? 0xFF5A4630 : 0xFF3A2C1F);
        int col = !enabled ? 0xFF4A4038 : over ? 0xFFFFE6A0 : ForgeFrame.BRASS_LIGHT;
        int m = PLUS / 2;
        c.fill(x + 3, y + m - 1, x + PLUS - 3, y + m + 1, col);
        c.fill(x + m - 1, y + 3, x + m + 1, y + PLUS - 3, col);
        if (enabled) c.fill(x + 1, y + 1, x + PLUS - 1, y + 2, 0x30FFFFFF);
    }

    /** Text with the game's drop shadow (a quarter as bright, one pixel down and right), which the canvas doesn't draw itself. */
    private static void shadowed(Canvas c, String key, int x, int y, int argb, Object... args) {
        int sh = (argb & 0xFF000000) | (argb & 0xFCFCFC) >> 2;
        c.text(key, x + 1, y + 1, sh, args);
        c.text(key, x, y, argb, args);
    }

    /** Three-quarter size text (a lang key, or a literal), as the Sub-space Pocket uses for its fine print. */
    private static void small(Canvas c, String key, int x, int y, int argb, Object... args) {
        c.scaled(key, x, y, SMALL, argb, args);
    }

    private static int smallWidth(Canvas c, String key, Object... args) {
        return (int) Math.ceil(c.width(key, args) * SMALL);
    }

    // --- numbers ---------------------------------------------------------------------------

    /** What a line's value column says: the real number for pools and regen, else the stat as a bonus. */
    static String value(Line l) {
        String stat = l.line().stat();
        if (!Double.isNaN(l.actual())) {
            boolean perSecond = stat.equals(Stats.MANA_REGEN) || stat.equals(Stats.STAMINA_REGEN);
            return num(l.actual()) + (perSecond ? "/s" : "");
        }
        if (stat.equals(Stats.HEALTH_REGEN)) return amount(stat, l.line().effective()) + "/s";
        return amount(stat, l.line().effective());
    }

    /** The bonus behind a pool's real number: everything over its base. */
    private static double bonus(StatSheet.Line l) {
        return l.raw() - Stats.def(l.stat()).base();
    }

    /** A stat amount: shares and multipliers as percentages, flat stats as numbers (knockback resistance, a 0-1 share, as a percentage). */
    public static String amount(String stat, double v) {
        String sign = v >= 0 ? "+" : "";
        boolean flat = Stats.def(stat).kind() == Stats.Kind.FLAT && !stat.equals(Stats.KNOCKBACK_RES);
        return flat ? sign + num(v) : sign + num(v * 100) + "%";
    }

    /** What a stat is with nothing behind it, where the stat itself doesn't say (the pools start at 20). */
    public static double base(String stat) {
        return switch (stat) {
            case Stats.MAX_MANA -> StatRules.BASE_MAX_MANA;
            case Stats.MAX_STAMINA -> StatRules.BASE_MAX_STAMINA;
            case Stats.MANA_REGEN -> StatRules.BASE_MANA_REGEN;
            case Stats.STAMINA_REGEN -> StatRules.BASE_STAMINA_REGEN;
            default -> Stats.def(stat).base();
        };
    }

    /** A number to the precision that matters: two places under 10 (0.15), one under 100 (28.4), none above; no trailing zeros. */
    public static String num(double v) {
        double a = Math.abs(v);
        int places = a < 10 ? 2 : a < 100 ? 1 : 0;
        String s = String.format(Locale.ROOT, "%." + places + "f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.equals("-0") ? "0" : s;
    }
}
