package com.jams.relicforge.core.ui.panel;

import java.util.ArrayList;
import java.util.List;

/**
 * Where every widget of a page goes (rf83), worked out once for a width: columns stack, rows split
 * the width by weight, and each kind has its own height (text wraps through the {@link Sizer}, which
 * the client backs with its font). Pure, so tests can check nothing overlaps or spills.
 */
public final class PanelLayout {
    private PanelLayout() {}

    public static final int GAP = 4, ROW_GAP = 8, HEADING = 14, BUTTON = 18, OPTION = 16, LABEL = 11, TOGGLE = 16, FIELD = 16, SLATE = 168,
            GAUGE = 16, STRIP = 24, CARD_TOP = 14, CARD_PAD = 5, ICON = 18, PIP = 5, PIP_GAP = 2;

    /** Measures wrapped text: the client's font, or a fixed-width stand-in in tests. */
    public interface Sizer {
        int textHeight(Object text, int width);
    }

    /** A widget and its box. */
    public record Placed(Widget widget, int x, int y, int w, int h) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** Every widget under {@code root} placed from (x, y) at this width, parents before children. */
    public static List<Placed> layout(Widget root, int x, int y, int width, Sizer sizer) {
        List<Placed> out = new ArrayList<>();
        place(root, x, y, width, sizer, out);
        return out;
    }

    /** How tall {@code w} is at this width. */
    public static int height(Widget w, int width, Sizer sizer) {
        return switch (w.kind()) {
            case Widgets.COLUMN -> {
                boolean card = w.bool("card", false);
                int inner = card ? width - CARD_PAD * 2 : width;
                int h = 0, gap = (int) w.num("gap", GAP);
                for (int i = 0; i < w.children().size(); i++) h += (i > 0 ? gap : 0) + height(w.children().get(i), inner, sizer);
                yield card ? h + CARD_TOP + CARD_PAD : h;
            }
            case Widgets.ROW -> {
                int[] ws = widths(w, width);
                int h = 0;
                for (int i = 0; i < w.children().size(); i++) h = Math.max(h, height(w.children().get(i), ws[i], sizer));
                yield h;
            }
            case Widgets.HEADING -> HEADING;
            case Widgets.TEXT -> w.prop("item") != null ? Math.max(ICON, sizer.textHeight(w.prop("text"), width - ICON - 4))
                    : sizer.textHeight(w.prop("text"), width);
            case Widgets.PIPS -> {
                int per = Math.max(1, (width + PIP_GAP) / (PIP + PIP_GAP)), n = (int) w.num("count", 0);
                yield ((Math.max(1, n) + per - 1) / per) * (PIP + PIP_GAP);
            }
            case Widgets.BUTTON -> BUTTON;
            case Widgets.CHOICE -> "cycle".equals(w.str("style", "list")) ? BUTTON
                    : (w.prop("label") != null ? LABEL : 0) + OPTION * w.options().size();
            case Widgets.TOGGLE -> TOGGLE;
            case Widgets.SLIDER, Widgets.INPUT -> LABEL + FIELD;
            case Widgets.GAUGE -> GAUGE;
            case Widgets.PREVIEW, Widgets.SPACER -> (int) w.num("height", 0);
            case Widgets.SLATE, Widgets.WRIT, Widgets.WRIT_GRID -> (int) w.num("height", SLATE);
            case Widgets.STRIP -> (int) w.num("height", STRIP);
            default -> 0;
        };
    }

    /**
     * {@code body} with a widget marked "fill" (a writ's wall) grown to take whatever of {@code room} is left over, so the
     * page fits without scrolling; its own height is the least it takes.
     */
    public static Widget filled(Widget body, int width, int room, Sizer sizer) {
        Widget fill = null;
        for (Widget w : body.flatten()) if (w.bool("fill", false)) fill = w;
        if (fill == null) return body;
        // Twice: what fills may sit beside something taller, which a first grow only catches up with.
        double h = fill.num("height", 0);
        Widget out = body;
        for (int pass = 0; pass < 2; pass++) {
            int extra = room - height(out, width, sizer);
            if (extra <= 0) break;
            h += extra;
            out = grown(body, fill, h);
        }
        // And down to the foot of whatever stands beside it, when that runs taller than the room anyway.
        int slack = slack(out, fill.id(), width, sizer);
        if (slack > 0) out = grown(body, fill, h + slack);
        return out;
    }

    /**
     * How much the widget with id {@code id} could grow without making the row it stands in any taller: that row's height less
     * the height of its child holding it (0 when it isn't in a row).
     */
    private static int slack(Widget w, String id, int width, Sizer sizer) {
        if (w.kind().equals(Widgets.ROW)) {
            int[] ws = widths(w, width);
            for (int i = 0; i < w.children().size(); i++) {
                Widget c = w.children().get(i);
                if (c.find(id) == null) continue;
                int inner = slack(c, id, ws[i], sizer);
                return inner > 0 ? inner : height(w, width, sizer) - height(c, ws[i], sizer);
            }
        } else if (w.kind().equals(Widgets.COLUMN)) {
            int inner = w.bool("card", false) ? width - CARD_PAD * 2 : width;
            for (Widget c : w.children()) if (c.find(id) != null) return slack(c, id, inner, sizer);
        }
        return 0;
    }

    private static Widget grown(Widget w, Widget target, double height) {
        if (w == target) return w.with("height", height);
        if (w.children().isEmpty()) return w;
        List<Widget> kids = new java.util.ArrayList<>();
        for (Widget c : w.children()) kids.add(grown(c, target, height));
        return new Widget(w.kind(), w.id(), w.props(), kids);
    }

    /** A row's children widths: the width less the gaps, split by weight. */
    public static int[] widths(Widget row, int width) {
        int n = row.children().size();
        int[] out = new int[n];
        if (n == 0) return out;
        int gap = (int) row.num("gap", ROW_GAP);
        double[] weights = new double[n];
        double total = 0;
        List<?> given = row.prop("weights") instanceof List<?> l ? l : List.of();
        for (int i = 0; i < n; i++) {
            weights[i] = i < given.size() && given.get(i) instanceof Number num ? Math.max(0, num.doubleValue()) : 1;
            total += weights[i];
        }
        int free = Math.max(0, width - gap * (n - 1)), used = 0;
        for (int i = 0; i < n; i++) {
            out[i] = i == n - 1 ? free - used : (int) Math.floor(free * weights[i] / (total <= 0 ? n : total));
            used += out[i];
        }
        return out;
    }

    private static void place(Widget w, int x, int y, int width, Sizer sizer, List<Placed> out) {
        int h = height(w, width, sizer);
        out.add(new Placed(w, x, y, width, h));
        if (w.kind().equals(Widgets.COLUMN)) {
            boolean card = w.bool("card", false);
            int cx = card ? x + CARD_PAD : x, cw = card ? width - CARD_PAD * 2 : width;
            int cy = card ? y + CARD_TOP : y, gap = (int) w.num("gap", GAP);
            for (Widget c : w.children()) {
                place(c, cx, cy, cw, sizer, out);
                cy += height(c, cw, sizer) + gap;
            }
        } else if (w.kind().equals(Widgets.ROW)) {
            int[] ws = widths(w, width);
            int cx = x, gap = (int) w.num("gap", ROW_GAP);
            for (int i = 0; i < w.children().size(); i++) {
                place(w.children().get(i), cx, y, ws[i], sizer, out);
                cx += ws[i] + gap;
            }
        }
    }
}
