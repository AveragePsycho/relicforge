package com.jams.relicforge.core.ui;

import com.jams.relicforge.core.guide.Canvas;

import java.util.List;
import java.util.Locale;

/**
 * The settings screen (plan 08, part 2), drawn on a {@link Canvas} so the screen ({@code client/ui/SettingsScreen}) and
 * the offline preview ({@code tools/ui_preview/SettingsPreview}) draw the same thing. Instrument family: a walnut
 * window with brass trim. Left, a rail of five tabs with a small pixel icon each; right, one 20 px row per option with
 * its label on the left and its control on the right (a brass lever, a slider, or a plaque that cycles); under the rows
 * a footer strip says what the hovered option does.
 *
 * <p>Everything here is geometry and drawing. What the options are, and setting them, is the client's job
 * ({@code ClientConfig.OPTIONS}); the screen hands each tab over as a list of {@link Row}s.
 */
public final class SettingsArt {
    private SettingsArt() {}

    // --- layout, shared with the screen's clicks (all from the window's top left) -------------------

    public static final int W = 380, H = 240;
    /** The tab rail. */
    public static final int RAIL_X = 10, RAIL_W = 90, TAB_Y = 28, TAB_H = 22, TAB_STEP = 25;
    /** The rule between the rail and the rows. */
    public static final int DIVIDER_X = 106;
    /** The rows: their column, height, and how many show before the list scrolls. */
    public static final int PANEL_X = 114, PANEL_W = W - PANEL_X - 10, ROWS_Y = 28, ROW_H = 20, VISIBLE = 8;
    /** The footer strip under the rows. */
    public static final int FOOT_Y = ROWS_Y + ROW_H * VISIBLE + 7;
    /** The Defaults plaque, at the foot of the rail. */
    public static final int DEFAULTS_Y = H - 28, DEFAULTS_H = 16;
    /** Controls, right-aligned at {@link #CONTROL_RIGHT}: a slider's track and value, a lever, a cycling plaque. */
    public static final int CONTROL_RIGHT = PANEL_X + PANEL_W - 9, VALUE_W = 48, TRACK_W = 64, LEVER_W = 26, LEVER_H = 10,
            KNOB_W = 9, CYCLE_W = 74, CONTROL_W = VALUE_W + 6 + TRACK_W;
    /** The confirm plaque for Defaults. */
    public static final int CONFIRM_W = 210, CONFIRM_H = 60;

    // --- lang keys --------------------------------------------------------------------------------

    public static final String TITLE = "screen.relicforge.settings", HINT = "screen.relicforge.settings.hint",
            DEFAULTS = "screen.relicforge.settings.defaults", ON = "screen.relicforge.settings.on",
            OFF = "screen.relicforge.settings.off", RESET_LINE = "screen.relicforge.settings.reset.line",
            RESET_GO = "screen.relicforge.settings.reset.go", RESET_KEEP = "screen.relicforge.settings.reset.keep";

    /** The tooltip of an option, shown in the footer: its label's key plus this. */
    public static final String TOOLTIP = ".tooltip";

    // --- what is drawn ----------------------------------------------------------------------------

    /** The five tabs, in rail order. */
    public enum Tab {
        EFFECTS, SOUND, SKY, HUD, FORGING;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The tab's name on the rail. */
        public String key() {
            return "screen.relicforge.settings.tab." + id();
        }

        /** The confirm plaque's question for resetting this tab. */
        public String resetKey() {
            return "screen.relicforge.settings.reset." + id();
        }
    }

    /** How an option is changed: a lever (on or off), a slider (a number in a range), a plaque that cycles choices. */
    public enum Kind { TOGGLE, SLIDER, CYCLE }

    /**
     * How a slider's value reads. TIMES "x1.5" (0 reads Off), PERCENT "50%" (0 reads Off), SHARE "40%" (a place on
     * screen, so 0 is a place, not Off), BLOCKS "24 blocks", PIXELS "12 px".
     */
    public enum Unit {
        TIMES, PERCENT, SHARE, BLOCKS, PIXELS;

        public String key() {
            return "screen.relicforge.settings.unit." + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One option as it is now. {@code label} is its lang key ({@code relicforge.configgui.client.<name>}; the footer reads
     * {@code label + ".tooltip"}). For a slider: {@code value} in {@code min..max}, moving by {@code step}, with
     * {@code fallback} its default (marked under the track). For a toggle: {@code value} 1 or 0, and {@code lever} where
     * the lever is drawn now, 0 (off, left) to 1 (on, right), so it can slide. For a cycle: {@code value} is the index into
     * {@code choices} (lang keys).
     */
    public record Row(String name, String label, Kind kind, double value, double min, double max, double step,
                      double fallback, Unit unit, List<String> choices, float lever) {
        public Row {
            choices = choices == null ? List.of() : List.copyOf(choices);
        }

        public boolean on() {
            return value >= 0.5;
        }
    }

    /**
     * One frame of the screen: the open tab, its rows, how far they are scrolled, the row the keyboard has (-1 for none),
     * whether the Defaults confirm is up, and the mouse (in the same space as the window).
     */
    public record View(Tab tab, List<Row> rows, int scroll, int focus, boolean confirm, int mouseX, int mouseY) {
        public View {
            rows = List.copyOf(rows);
        }
    }

    /** What the mouse is over. */
    public enum Part { NONE, TAB, ROW, CONTROL, DEFAULTS, RESET, KEEP, WINDOW }

    /** {@code tab} for TAB, {@code row} (index into the rows) for ROW and CONTROL; -1 otherwise. */
    public record Hover(Part part, int tab, int row) {
        public static final Hover NONE = new Hover(Part.NONE, -1, -1);

        public boolean pressable() {
            return part == Part.TAB || part == Part.CONTROL || part == Part.DEFAULTS || part == Part.RESET || part == Part.KEEP
                    || part == Part.ROW;
        }
    }

    // --- geometry ---------------------------------------------------------------------------------

    /** The furthest the rows can scroll. */
    public static int maxScroll(int rows) {
        return Math.max(0, rows - VISIBLE);
    }

    /** A tab's box on the rail: {x, y, w, h}. */
    public static int[] tabBox(int x, int y, int tab) {
        return new int[] {x + RAIL_X, y + TAB_Y + tab * TAB_STEP, RAIL_W, TAB_H};
    }

    public static int[] defaultsBox(int x, int y) {
        return new int[] {x + RAIL_X, y + DEFAULTS_Y, RAIL_W, DEFAULTS_H};
    }

    /** The row's band, or null when it is scrolled out of sight: {x, y, w, h}. */
    public static int[] rowBox(int x, int y, int row, int scroll) {
        int v = row - scroll;
        if (v < 0 || v >= VISIBLE) return null;
        return new int[] {x + PANEL_X, y + ROWS_Y + v * ROW_H, PANEL_W - 6, ROW_H};
    }

    /** Where a row's control takes presses: the slider's track (with room to grab the ends), the lever, the plaque. */
    public static int[] controlBox(int x, int y, Row r, int row, int scroll) {
        int[] b = rowBox(x, y, row, scroll);
        if (b == null) return null;
        int right = x + CONTROL_RIGHT;
        return switch (r.kind()) {
            case SLIDER -> new int[] {right - CONTROL_W - 3, b[1], TRACK_W + 6, ROW_H};
            case TOGGLE -> new int[] {right - LEVER_W - 32, b[1] + 2, LEVER_W + 32, ROW_H - 4};
            case CYCLE -> new int[] {right - CYCLE_W, b[1] + 3, CYCLE_W, 14};
        };
    }

    /** The slider track's left edge. */
    public static int trackX(int x) {
        return x + CONTROL_RIGHT - CONTROL_W;
    }

    /** The confirm plaque: {x, y, w, h}, and its two buttons (Reset, Keep) as {x, y, w, h} each. */
    public static int[][] confirmBoxes(int x, int y) {
        int cx = x + (W - CONFIRM_W) / 2, cy = y + (H - CONFIRM_H) / 2;
        int bw = (CONFIRM_W - 30) / 2, by = cy + CONFIRM_H - 20;
        return new int[][] {{cx, cy, CONFIRM_W, CONFIRM_H}, {cx + 10, by, bw, 13}, {cx + 20 + bw, by, bw, 13}};
    }

    static boolean in(int mx, int my, int[] b) {
        return b != null && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    /** What is under the mouse, with the window at {@code x, y}. */
    public static Hover hit(View v, int x, int y) {
        int mx = v.mouseX(), my = v.mouseY();
        if (v.confirm()) {
            int[][] c = confirmBoxes(x, y);
            if (in(mx, my, c[1])) return new Hover(Part.RESET, -1, -1);
            if (in(mx, my, c[2])) return new Hover(Part.KEEP, -1, -1);
            return in(mx, my, new int[] {x, y, W, H}) ? new Hover(Part.WINDOW, -1, -1) : Hover.NONE;
        }
        for (Tab t : Tab.values()) if (in(mx, my, tabBox(x, y, t.ordinal()))) return new Hover(Part.TAB, t.ordinal(), -1);
        if (in(mx, my, defaultsBox(x, y))) return new Hover(Part.DEFAULTS, -1, -1);
        for (int i = 0; i < v.rows().size(); i++) {
            int[] b = rowBox(x, y, i, v.scroll());
            if (!in(mx, my, b)) continue;
            Row r = v.rows().get(i);
            // A lever or a plaque takes a press anywhere on its row; a slider only on its track.
            boolean control = r.kind() != Kind.SLIDER || in(mx, my, controlBox(x, y, r, i, v.scroll()));
            return new Hover(control ? Part.CONTROL : Part.ROW, -1, i);
        }
        return in(mx, my, new int[] {x, y, W, H}) ? new Hover(Part.WINDOW, -1, -1) : Hover.NONE;
    }

    // --- values -----------------------------------------------------------------------------------

    /** {@code v} kept inside the row's range and on its step (counted from the minimum). */
    public static double snap(Row r, double v) {
        double c = Math.max(r.min(), Math.min(r.max(), v));
        if (r.step() > 0) c = r.min() + Math.round((c - r.min()) / r.step()) * r.step();
        c = Math.max(r.min(), Math.min(r.max(), c));
        return Math.round(c * 1e6) / 1e6;
    }

    /** One step up ({@code dir} 1) or down (-1). */
    public static double nudge(Row r, int dir) {
        return snap(r, r.value() + dir * r.step());
    }

    /** The value a slider takes with the mouse at {@code mx} over its track. */
    public static double sliderValue(Row r, int x, int mx) {
        double t = (mx - trackX(x) - 2) / (double) (TRACK_W - 5);
        return snap(r, r.min() + Math.max(0, Math.min(1, t)) * (r.max() - r.min()));
    }

    /** A slider's share of its range, 0 to 1. */
    public static double share(Row r, double v) {
        return r.max() > r.min() ? Math.max(0, Math.min(1, (v - r.min()) / (r.max() - r.min()))) : 0;
    }

    /** A number as it reads: no trailing zeros, at most two decimals ("1", "1.5", "0.25"). */
    public static String number(double v) {
        double r = Math.round(v * 100) / 100.0;
        if (r == Math.rint(r)) return Long.toString((long) r);
        String s = String.format(Locale.ROOT, "%.2f", r);
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }

    /** A slider value's text: a lang key and its one argument (or none). */
    public record Text(String key, Object... args) {}

    public static Text valueText(Row r) {
        double v = r.value();
        return switch (r.unit()) {
            case TIMES -> v == 0 ? new Text(OFF) : new Text(Unit.TIMES.key(), number(v));
            case PERCENT -> v == 0 ? new Text(OFF) : new Text(Unit.PERCENT.key(), Math.round(v * 100));
            case SHARE -> new Text(Unit.SHARE.key(), Math.round(v * 100));
            case BLOCKS -> new Text(Unit.BLOCKS.key(), number(v));
            case PIXELS -> new Text(Unit.PIXELS.key(), number(v));
        };
    }

    // --- drawing ----------------------------------------------------------------------------------

    /** Draws the screen with the window's top left at {@code x, y}; returns what the mouse is over. */
    public static Hover draw(Canvas c, View v, int x, int y, long seed) {
        Hover hover = hit(v, x, y);
        Hover live = v.confirm() ? Hover.NONE : hover;
        ForgeFrame.window(c::fill, x, y, W, H, seed);

        // Title between two rules, as the Spatial Core and the character sheet have it.
        int tw = c.width(TITLE);
        c.text(TITLE, x + (W - tw) / 2, y + 8, ForgeKit.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, x + 10, x + (W - tw) / 2 - 8, y + 12);
        ForgeFrame.rule(c::fill, x + (W + tw) / 2 + 8, x + W - 10, y + 12);

        // The rule between the rail and the rows.
        c.fill(x + DIVIDER_X, y + 24, x + DIVIDER_X + 1, y + H - 10, ForgeKit.BRASS_DARK);
        c.fill(x + DIVIDER_X + 1, y + 24, x + DIVIDER_X + 2, y + H - 10, 0x14FFFFFF);

        for (Tab t : Tab.values()) {
            boolean hot = live.part() == Part.TAB && live.tab() == t.ordinal();
            tab(c, tabBox(x, y, t.ordinal()), t, t == v.tab(), hot, x + DIVIDER_X);
        }
        int[] d = defaultsBox(x, y);
        boolean dHot = live.part() == Part.DEFAULTS;
        ForgeFrame.plaque(c::fill, d[0], d[1], d[2], d[3], dHot ? ForgeKit.ACCENT : ForgeKit.BRASS_DARK);
        int dw = c.width(DEFAULTS);
        c.text(DEFAULTS, d[0] + (d[2] - dw) / 2, d[1] + 5, dHot ? ForgeKit.TEXT : ForgeKit.MUTED);

        int lit = live.row() >= 0 ? live.row() : v.focus();
        for (int i = 0; i < v.rows().size(); i++) {
            int[] b = rowBox(x, y, i, v.scroll());
            if (b == null) continue;
            row(c, v.rows().get(i), i, b, x, y, v.scroll(), i == lit, live.row() == i && live.part() == Part.CONTROL);
        }
        scrollbar(c, x, y, v.rows().size(), v.scroll());

        // The footer: what the hovered (or focused) option does, else how the screen works.
        int fy = y + FOOT_Y;
        ForgeFrame.rule(c::fill, x + PANEL_X, x + PANEL_X + PANEL_W, fy - 5);
        if (lit >= 0 && lit < v.rows().size()) c.paragraph(v.rows().get(lit).label() + TOOLTIP, x + PANEL_X + 2, fy, PANEL_W - 4, ForgeKit.MUTED);
        else c.paragraph(HINT, x + PANEL_X + 2, fy, PANEL_W - 4, ForgeKit.EDGE_HINT);

        if (v.confirm()) confirm(c, v.tab(), x, y, hover);
        return hover;
    }

    private static void tab(Canvas c, int[] b, Tab t, boolean open, boolean hot, int divider) {
        int x = b[0], y = b[1], w = b[2], h = b[3];
        c.fill(x - 1, y - 1, x + w + 1, y + h + 1, ForgeFrame.EDGE);
        c.fill(x, y, x + w, y + h, open ? ForgeFrame.PLATE_HOVER : hot ? ForgeFrame.mix(ForgeFrame.PLATE, ForgeFrame.PLATE_HOVER, 0.5) : ForgeFrame.PLATE);
        ForgeFrame.outline(c::fill, x, y, w, h, open ? ForgeKit.BRASS : hot ? ForgeFrame.mix(ForgeKit.BRASS_DARK, ForgeKit.BRASS, 0.5) : ForgeKit.BRASS_DARK);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, open ? 0x50FFE6A0 : 0x18FFFFFF);
        if (open) {
            // The open tab runs on into the divider, as a page's tab joins its page.
            c.fill(x + w, y + 4, divider, y + h - 4, ForgeFrame.PLATE_HOVER);
            c.fill(x + w, y + 3, divider, y + 4, ForgeKit.BRASS);
            c.fill(x + w, y + h - 4, divider, y + h - 3, ForgeKit.BRASS_DARK);
        }
        int main = open ? ForgeKit.BRASS_LIGHT : hot ? ForgeKit.BRASS : ForgeFrame.mix(ForgeKit.BRASS_DARK, ForgeKit.BRASS, 0.35);
        int light = open ? ForgeKit.ACCENT : hot ? ForgeKit.BRASS_LIGHT : ForgeKit.BRASS;
        pixels(c, ICONS[t.ordinal()], x + 6, y + (h - 9) / 2, main, light);
        fitText(c, t.key(), x + 19, y + 7, w - 22, open || hot ? ForgeKit.TEXT : ForgeKit.MUTED);
    }

    private static void row(Canvas c, Row r, int i, int[] b, int x, int y, int scroll, boolean lit, boolean controlHot) {
        int rx = b[0], ry = b[1], rw = b[2];
        if (lit) {
            c.fill(rx, ry, rx + rw, ry + ROW_H, ForgeKit.ghost(ForgeFrame.PLATE_HOVER, 0.85));
            c.fill(rx, ry, rx + 2, ry + ROW_H, ForgeKit.BRASS);
        } else if (i % 2 == 0) {
            c.fill(rx, ry, rx + rw, ry + ROW_H, 0x0CFFFFFF);
        }
        int right = x + CONTROL_RIGHT;
        int labelRoom = (r.kind() == Kind.SLIDER ? right - CONTROL_W : r.kind() == Kind.CYCLE ? right - CYCLE_W : right - LEVER_W - 32) - (rx + 6) - 6;
        fitText(c, r.label(), rx + 6, ry + 6, labelRoom, lit ? ForgeKit.TEXT : ForgeFrame.mix(ForgeKit.TEXT, ForgeKit.MUTED, 0.3));
        switch (r.kind()) {
            case TOGGLE -> lever(c, r, right - LEVER_W, ry + (ROW_H - LEVER_H) / 2, controlHot);
            case SLIDER -> slider(c, r, trackX(x), ry, right, controlHot);
            case CYCLE -> cycle(c, r, right - CYCLE_W, ry + 3, controlHot);
        }
    }

    /** A brass lever in a dark slot: left and grey is off, right and green is on; {@code lever} slides it between. */
    private static void lever(Canvas c, Row r, int lx, int ly, boolean hot) {
        float t = Math.max(0, Math.min(1, r.lever()));
        c.fill(lx - 1, ly - 1, lx + LEVER_W + 1, ly + LEVER_H + 1, ForgeFrame.EDGE);
        c.fill(lx, ly, lx + LEVER_W, ly + LEVER_H, ForgeFrame.FIELD);
        int glow = ForgeFrame.mix(ForgeFrame.mix(ForgeFrame.FIELD, ForgeKit.MUTED, 0.22), ForgeFrame.mix(ForgeFrame.FIELD, ForgeKit.GOOD, 0.45), t);
        c.fill(lx + 1, ly + 2, lx + LEVER_W - 1, ly + LEVER_H - 2, glow);
        c.fill(lx, ly, lx + LEVER_W, ly + 1, 0xFF000000);
        int kx = lx + Math.round(t * (LEVER_W - KNOB_W));
        c.fill(kx - 1, ly - 2, kx + KNOB_W + 1, ly + LEVER_H + 2, ForgeFrame.EDGE);
        c.fill(kx, ly - 1, kx + KNOB_W, ly + LEVER_H + 1, hot ? ForgeKit.BRASS_LIGHT : ForgeKit.BRASS);
        c.fill(kx, ly - 1, kx + KNOB_W, ly, hot ? 0xFFFFF0C0 : ForgeKit.BRASS_LIGHT);
        c.fill(kx, ly + LEVER_H, kx + KNOB_W, ly + LEVER_H + 1, ForgeKit.BRASS_DARK);
        c.fill(kx + KNOB_W - 1, ly, kx + KNOB_W, ly + LEVER_H + 1, ForgeKit.BRASS_DARK);
        // Grip lines down the knob's middle.
        c.fill(kx + 3, ly + 2, kx + 4, ly + LEVER_H - 2, ForgeKit.BRASS_DARK);
        c.fill(kx + 5, ly + 2, kx + 6, ly + LEVER_H - 2, ForgeKit.BRASS_DARK);
        String word = t >= 0.5f ? ON : OFF;
        int ww = c.width(word);
        c.text(word, lx - 6 - ww, ly + 1, t >= 0.5f ? ForgeKit.GOOD : ForgeKit.MUTED);
    }

    /** A dark track with a brass rider, its default marked by a notch under it, and the value to its right. */
    private static void slider(Canvas c, Row r, int tx, int ry, int right, boolean hot) {
        int ty = ry + 8;
        double s = share(r, r.value());
        c.fill(tx - 1, ty - 1, tx + TRACK_W + 1, ty + 5, ForgeKit.BRASS_DARK);
        c.fill(tx, ty, tx + TRACK_W, ty + 4, ForgeFrame.FIELD);
        int fx = tx + (int) Math.round(s * (TRACK_W - 5));
        if (fx > tx) c.fill(tx, ty + 1, fx + 2, ty + 3, ForgeFrame.mix(ForgeKit.BRASS_DARK, ForgeKit.BRASS, 0.45));
        int nx = tx + 2 + (int) Math.round(share(r, r.fallback()) * (TRACK_W - 5));
        c.fill(nx, ty + 5, nx + 1, ty + 7, ForgeKit.BRASS_DARK);
        c.fill(fx - 1, ry + 3, fx + 6, ry + ROW_H - 4, ForgeFrame.EDGE);
        c.fill(fx, ry + 4, fx + 5, ry + ROW_H - 5, hot ? ForgeKit.BRASS_LIGHT : ForgeKit.BRASS);
        c.fill(fx, ry + 4, fx + 5, ry + 5, hot ? 0xFFFFF0C0 : ForgeKit.BRASS_LIGHT);
        c.fill(fx + 4, ry + 5, fx + 5, ry + ROW_H - 5, ForgeKit.BRASS_DARK);
        c.fill(fx + 2, ry + 7, fx + 3, ry + ROW_H - 8, ForgeKit.BRASS_DARK);
        Text t = valueText(r);
        int vw = c.width(t.key(), t.args());
        c.text(t.key(), right - vw, ry + 6, r.value() == 0 && t.key().equals(OFF) ? ForgeKit.MUTED : ForgeFrame.VALUE, t.args());
    }

    /** A plaque showing the current choice between two small arrows. */
    private static void cycle(Canvas c, Row r, int px, int py, boolean hot) {
        ForgeFrame.plaque(c::fill, px, py, CYCLE_W, 14, hot ? ForgeKit.BRASS_LIGHT : ForgeKit.BRASS_DARK);
        int i = (int) Math.round(r.value());
        String key = i >= 0 && i < r.choices().size() ? r.choices().get(i) : "=?";
        int w = c.width(key);
        c.text(key, px + (CYCLE_W - w) / 2, py + 4, hot ? ForgeKit.TEXT : ForgeFrame.VALUE);
        int a = hot ? ForgeKit.BRASS_LIGHT : ForgeKit.BRASS;
        for (int k = 0; k < 3; k++) {
            c.fill(px + 5 + k, py + 7 - k, px + 6 + k, py + 8 + k, a);
            c.fill(px + CYCLE_W - 6 - k, py + 7 - k, px + CYCLE_W - 5 - k, py + 8 + k, a);
        }
    }

    private static void scrollbar(Canvas c, int x, int y, int rows, int scroll) {
        if (rows <= VISIBLE) return;
        int sx = x + PANEL_X + PANEL_W - 3, top = y + ROWS_Y, h = VISIBLE * ROW_H;
        c.fill(sx, top, sx + 2, top + h, ForgeFrame.FIELD);
        int th = Math.max(12, h * VISIBLE / rows);
        int ty = top + (int) Math.round((h - th) * scroll / (double) maxScroll(rows));
        c.fill(sx, ty, sx + 2, ty + th, ForgeKit.BRASS);
        c.fill(sx, ty, sx + 1, ty + th, ForgeKit.BRASS_LIGHT);
    }

    private static void confirm(Canvas c, Tab tab, int x, int y, Hover hover) {
        c.fill(x, y, x + W, y + H, 0x900A0705);
        int[][] b = confirmBoxes(x, y);
        int[] p = b[0];
        ForgeFrame.window(c::fill, p[0], p[1], p[2], p[3], 7);
        fitText(c, tab.resetKey(), p[0] + 10, p[1] + 9, p[2] - 20, ForgeKit.WARN);
        fitText(c, RESET_LINE, p[0] + 10, p[1] + 21, p[2] - 20, ForgeKit.MUTED);
        button(c, b[1], RESET_GO, hover.part() == Part.RESET, ForgeKit.BAD);
        button(c, b[2], RESET_KEEP, hover.part() == Part.KEEP, ForgeKit.GOOD);
    }

    private static void button(Canvas c, int[] b, String key, boolean hot, int accent) {
        ForgeFrame.plaque(c::fill, b[0], b[1], b[2], b[3], hot ? accent : ForgeKit.BRASS_DARK);
        int w = c.width(key);
        c.text(key, b[0] + (b[2] - w) / 2, b[1] + 3, hot ? 0xFFFFFFFF : ForgeKit.TEXT);
    }

    /** Text that shrinks (to three quarters at most) rather than run past {@code room}. */
    static void fitText(Canvas c, String key, int x, int y, int room, int argb) {
        int w = c.width(key);
        if (w <= room) {
            c.text(key, x, y, argb);
            return;
        }
        float s = Math.max(0.75f, room / (float) w);
        c.scaled(key, x, y + (1 - s) * 4, s, argb);
    }

    // --- the small pictures ----------------------------------------------------------------------

    /** Tab icons, 9 by 9, in rail order: a spark, a bell, a sun, an eye, a hammer. '#' main colour, '+' the light one. */
    static final String[][] ICONS = {
            {"....#....", "....#....", "...#+#...", "..#+++#..", "##+++++##", "..#+++#..", "...#+#...", "....#....", "....#...."},
            {"....#....", "...###...", "..#+++#..", "..#+++#..", "..#+++#..", ".#+++++#.", "#########", "....#....", "...###..."},
            {"....#....", ".#.....#.", "...###...", "..#+++#..", "#.#+++#.#", "..#+++#..", "...###...", ".#.....#.", "....#...."},
            {".........", "..#####..", ".#.....#.", "#..+++..#", "#..+#+..#", "#..+++..#", ".#.....#.", "..#####..", "........."},
            {"#######..", "#+++++##.", "#######..", "...#.....", "...#.....", "...#.....", "...#.....", "..###....", "........."}};

    /** The cog for opening the settings from another screen (the Spatial Core), 9 by 9. */
    static final String[] COG = {"...#.#...", ".#######.", ".##+++##.", "###...###", ".#+...+#.", "###...###", ".##+++##.", ".#######.", "...#.#..."};

    /** The cog plate's side. */
    public static final int COG_SIZE = 13;

    /** A small brass cog plate (13 by 13) at {@code x, y}, lit while hovered. */
    public static void cog(Canvas c, int x, int y, boolean hot) {
        c.fill(x, y, x + COG_SIZE, y + COG_SIZE, ForgeFrame.EDGE);
        c.fill(x + 1, y + 1, x + COG_SIZE - 1, y + COG_SIZE - 1, hot ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        ForgeFrame.outline(c::fill, x + 1, y + 1, COG_SIZE - 2, COG_SIZE - 2, hot ? ForgeKit.BRASS : ForgeKit.BRASS_DARK);
        pixels(c, COG, x + 2, y + 2, hot ? ForgeKit.BRASS_LIGHT : ForgeKit.BRASS, hot ? 0xFFFFF0C0 : ForgeKit.BRASS_LIGHT);
    }

    static void pixels(Canvas c, String[] map, int x, int y, int main, int light) {
        for (int r = 0; r < map.length; r++) {
            String line = map[r];
            for (int k = 0; k < line.length(); k++) {
                char ch = line.charAt(k);
                if (ch == '#') c.fill(x + k, y + r, x + k + 1, y + r + 1, main);
                else if (ch == '+') c.fill(x + k, y + r, x + k + 1, y + r + 1, light);
            }
        }
    }
}
