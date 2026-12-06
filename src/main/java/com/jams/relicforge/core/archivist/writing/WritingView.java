package com.jams.relicforge.core.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingSheet.Form;
import com.jams.relicforge.core.archivist.writing.WritingSheet.Line;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeFrame;

import java.util.ArrayList;
import java.util.List;

/**
 * The writing screen for Original Ink and Vellum, drawn on a {@link Canvas} so the game and offline previews draw the
 * same thing (as the Ledger's book is). Three columns on the walnut window: the lines of the writing on the left (each
 * with what's written on it), what the picked line may take in the middle, and on the right the piece as it now reads,
 * its real tooltip handed in by the screen ({@link #preview}). Lines below an empty required one are greyed: what they
 * may take follows from what's above. A choice moves on to the next empty line by itself. Write is lit once every
 * required line is filled.
 */
public final class WritingView {
    public static final int W = 480, H = 256;
    /** RGB only: the grey a tooltip line falls back to when nothing in it has a colour. */
    public static final int TOOLTIP_GREY = 0xAAAAAA;
    static final int TOP = 30, BOTTOM = H - 34, ROW = 12;
    static final int LINES_X = 10, LINES_W = 150, OPTS_X = 168, OPTS_W = 138, PREV_X = 314, PREV_W = W - 314 - 10;
    static final int WRITE_W = 86, WRITE_H = 18;
    /** How wide the preview column's text may run, for the screen to break the tooltip to. */
    public static final int PREVIEW_WIDTH = PREV_W;
    static final int RED = 0xFFE07A6A, INK_TEAL = 0xFF7FE0D8, DIM = 0xFF4E463C, STAR = 0xFFB7C9FF;

    /** How the view words what it shows (lang keys through the screen, or a table offline). Every result is display text. */
    public interface Words {
        /** A line's label on the left ("Payload 2", "Spirit roll"). */
        String label(Line line);

        /** An option as the player reads it. */
        String option(Line line, String value);

        /** A number line's value as the player reads it ("1.15, the top", "100%"). */
        String number(Line line, double value);

        /** A word to say in plain text, by lang key with arguments. */
        String text(String key, Object... args);
    }

    /** What a click or key asks for. */
    public record Action(Kind kind, String line, String value) {
        public enum Kind { SET, WRITE }
    }

    /** One line of the preview, already worded: its text and colour. */
    public record PreviewLine(String text, int rgb) {}

    private final Words words;
    private final WritingDraft.Kind kind;
    private WritingSheet sheet;
    private String selected = "";
    private int lineScroll, optScroll, previewScroll;
    private List<PreviewLine> preview = List.of();
    private int ink;
    private String signatureName = "", defaultName = "", status = "";
    private boolean dragging;
    private int ticks;
    private String hovered = "";

    public WritingView(WritingDraft.Kind kind, Words words, WritingSheet sheet, int ink) {
        this.kind = kind;
        this.words = words;
        this.ink = ink;
        setSheet(sheet);
    }

    // --- what the screen hands in ---------------------------------------------------------------------------------

    public void setSheet(WritingSheet s) {
        sheet = s;
        if (selected.isEmpty() || s.line(selected) == null || !s.line(selected).open()) selected = firstEmpty("");
        clampScrolls();
    }

    public WritingSheet sheet() {
        return sheet;
    }

    public void preview(List<PreviewLine> lines) {
        preview = List.copyOf(lines);
        previewScroll = Math.min(previewScroll, Math.max(0, preview.size() - previewRows()));
    }

    public void ink(int count) {
        ink = count;
    }

    public void signatureName(String s) {
        signatureName = s == null ? "" : s;
    }

    public void defaultName(String s) {
        defaultName = s == null ? "" : s;
    }

    /** A line under the Write button: why a writing was refused, or "" for none. */
    public void status(String s) {
        status = s == null ? "" : s;
    }

    public String selected() {
        return selected;
    }

    public void select(String id) {
        Line l = sheet.line(id);
        if (l != null && l.open()) {
            selected = id;
            optScroll = 0;
            int i = indexOf(id);
            if (i < lineScroll) lineScroll = i;
            if (i >= lineScroll + lineRows()) lineScroll = i - lineRows() + 1;
        }
    }

    /** The option under the mouse on the selected line ("" for none): the screen previews the piece written with it. */
    public String hovered() {
        return hovered;
    }

    public void tick() {
        ticks++;
    }

    // --- input ----------------------------------------------------------------------------------------------------

    /** A click at view coordinates, or null when it asks for nothing. */
    public Action click(double mx, double my) {
        int x = (int) Math.floor(mx), y = (int) Math.floor(my);
        if (in(x, y, W - 10 - WRITE_W, H - 26, WRITE_W, WRITE_H)) return sheet.complete() && ink > 0 ? new Action(Action.Kind.WRITE, "", "") : null;
        if (in(x, y, LINES_X, TOP, LINES_W, BOTTOM - TOP)) {
            int i = lineScroll + (y - TOP) / ROW;
            if (i < sheet.lines().size()) select(sheet.lines().get(i).id());
            return null;
        }
        Line l = sheet.line(selected);
        if (l == null || !in(x, y, OPTS_X, TOP, OPTS_W, BOTTOM - TOP)) return null;
        switch (l.form()) {
            case CHOICE -> {
                List<String> opts = choices(l);
                int i = optScroll + (y - optsTop()) / ROW;
                if (y < optsTop() || i < 0 || i >= opts.size()) return null;
                String v = opts.get(i);
                // rf490: clicking what an optional line holds takes it back out (an alloyed material, say).
                if (v.equals(l.chosen())) return l.required() ? null : new Action(Action.Kind.SET, l.id(), "");
                String next = firstEmpty(l.id());
                Action a = new Action(Action.Kind.SET, l.id(), v);
                // On to the next empty line, unless this one was already filled (a change, not a first choice).
                if (!l.filled() && !next.isEmpty()) pending = next;
                return a;
            }
            case NUMBER -> {
                if (in(x, y, sliderX(), sliderY() - 3, sliderW(), 12)) {
                    dragging = true;
                    return new Action(Action.Kind.SET, l.id(), WritingDraft.format(fromSlider(l, mx)));
                }
                if (in(x, y, OPTS_X + 6, sliderY() + 18, OPTS_W - 12, 14)) return new Action(Action.Kind.SET, l.id(), WritingDraft.format(l.max()));
                return null;
            }
            case CYCLE -> {
                int k = (int) Math.round(Double.parseDouble(l.chosen().isEmpty() ? "0" : l.chosen()));
                int step = 1;
                if (in(x, y, OPTS_X + 6, cycleY(), 20, 16)) return cycle(l, k - step);
                if (in(x, y, OPTS_X + OPTS_W - 26, cycleY(), 20, 16)) return cycle(l, k + step);
                if (in(x, y, OPTS_X + 6, cycleY() + 60, OPTS_W - 12, 14)) return cycle(l, 0);
                return null;
            }
            case TEXT -> {
                if (in(x, y, OPTS_X + 6, cycleY() + 30, OPTS_W - 12, 14)) return new Action(Action.Kind.SET, l.id(), "");
                return null;
            }
        }
        return null;
    }

    private String pending = "";

    /** Called once the screen has applied an action and handed in the new sheet: moves on to the next empty line. */
    public void applied() {
        if (!pending.isEmpty()) select(pending);
        pending = "";
        if (selected.isEmpty() || sheet.line(selected) == null) selected = firstEmpty("");
    }

    private Action cycle(Line l, int k) {
        int n = (int) Math.round(l.max()) + 1;
        return new Action(Action.Kind.SET, l.id(), String.valueOf(Math.floorMod(k, n)));
    }

    /** Dragging the selected number line's slider. */
    public Action drag(double mx, double my) {
        Line l = sheet.line(selected);
        if (!dragging || l == null || l.form() != Form.NUMBER) return null;
        return new Action(Action.Kind.SET, l.id(), WritingDraft.format(fromSlider(l, mx)));
    }

    public void release() {
        dragging = false;
    }

    public void scroll(double mx, double my, double delta) {
        int by = delta < 0 ? 1 : -1;
        if (mx < OPTS_X) lineScroll += by * 2;
        else if (mx < PREV_X) optScroll += by * 2;
        else previewScroll += by * 2;
        clampScrolls();
    }

    /** Typing into the name line; returns the new name, or null when the key isn't for it. */
    public Action typed(char c) {
        Line l = sheet.line(selected);
        if (l == null || l.form() != Form.TEXT || c < ' ' || l.chosen().length() >= (int) l.max()) return null;
        return new Action(Action.Kind.SET, l.id(), l.chosen() + c);
    }

    /** Backspace on the name line, or null when it isn't selected. */
    public Action backspace(boolean word) {
        Line l = sheet.line(selected);
        if (l == null || l.form() != Form.TEXT || l.chosen().isEmpty()) return null;
        String s = l.chosen();
        int cut = s.length() - 1;
        if (word) {
            cut = s.stripTrailing().lastIndexOf(' ');
            cut = Math.max(0, cut);
        }
        return new Action(Action.Kind.SET, l.id(), s.substring(0, cut));
    }

    /** Whether the name line is selected (the screen lets typed keys through to it, not to its own bindings). */
    public boolean typing() {
        Line l = sheet.line(selected);
        return l != null && l.form() == Form.TEXT;
    }

    /** Up and down move through the lines; left and right through a cycle or a slider. */
    public Action arrow(int dx, int dy) {
        if (dy != 0) {
            int i = indexOf(selected) + dy;
            while (i >= 0 && i < sheet.lines().size()) {
                if (sheet.lines().get(i).open()) {
                    select(sheet.lines().get(i).id());
                    break;
                }
                i += dy;
            }
            return null;
        }
        Line l = sheet.line(selected);
        if (l == null || dx == 0) return null;
        if (l.form() == Form.CYCLE) return cycle(l, Integer.parseInt(l.chosen().isEmpty() ? "0" : l.chosen()) + dx);
        if (l.form() == Form.NUMBER) {
            // rf490: units go one at a time.
            double v = Double.parseDouble(l.chosen()) + dx * (l.topic() == WritingSheet.Topic.UNITS ? 1 : (l.max() - l.min()) / 100);
            return new Action(Action.Kind.SET, l.id(), WritingDraft.format(Math.max(l.min(), Math.min(l.max(), v))));
        }
        return null;
    }

    // --- drawing --------------------------------------------------------------------------------------------------

    public void draw(Canvas c, int x, int y, double mouseX, double mouseY) {
        double mx = mouseX - x, my = mouseY - y;
        hovered = "";
        ForgeFrame.window(c::fill, x, y, W, H, kind == WritingDraft.Kind.RELIC ? 0x1A2B3C4DL : 0x5E11A7L);
        // A heading, in the Archivist's own colours: a starry ink rule.
        String title = words.text(kind == WritingDraft.Kind.RELIC ? "writing.relicforge.title.relic" : "writing.relicforge.title.artifact");
        c.text(Canvas.literal(title), x + 10, y + 9, ForgeFrame.BRASS_LIGHT);
        int tw = c.width(Canvas.literal(title));
        ForgeFrame.rule(c::fill, x + 14 + tw, x + W - 90, y + 13);
        for (int i = 0; i < 9; i++) {
            int sx = x + 18 + tw + (int) (((i * 2654435761L + 977) & 0xffff) % Math.max(1, W - 112 - tw));
            boolean lit = (ticks / 6 + i) % 7 == 0;
            c.fill(sx, y + 12, sx + 1, y + 13, lit ? 0xFFFFFFFF : STAR);
        }
        String inkText = words.text(kind == WritingDraft.Kind.RELIC ? "writing.relicforge.ink_left" : "writing.relicforge.vellum_left", ink);
        c.text(Canvas.literal(inkText), x + W - 10 - c.width(Canvas.literal(inkText)), y + 9, ink > 0 ? INK_TEAL : RED);

        drawLines(c, x, y, mx, my);
        drawOptions(c, x, y, mx, my);
        drawPreview(c, x, y);

        // The foot: what's left to write, and Write.
        int left = 0;
        for (Line l : sheet.lines()) if (l.required() && !l.filled()) left++;
        String foot = !status.isEmpty() ? status
                : left > 0 ? words.text("writing.relicforge.left", left)
                : ink > 0 ? words.text("writing.relicforge.ready") : words.text("writing.relicforge.no_ink");
        c.text(Canvas.literal(foot), x + 12, y + H - 21, !status.isEmpty() ? RED : left > 0 ? ForgeFrame.MUTED : INK_TEAL);
        boolean can = sheet.complete() && ink > 0;
        int bx = x + W - 10 - WRITE_W, by = y + H - 26;
        boolean hot = can && in((int) mx, (int) my, W - 10 - WRITE_W, H - 26, WRITE_W, WRITE_H);
        c.fill(bx, by, bx + WRITE_W, by + WRITE_H, ForgeFrame.EDGE);
        c.fill(bx + 1, by + 1, bx + WRITE_W - 1, by + WRITE_H - 1, !can ? 0xFF241A12 : hot ? 0xFF203A44 : 0xFF182C34);
        ForgeFrame.outline(c::fill, bx + 1, by + 1, WRITE_W - 2, WRITE_H - 2, !can ? 0xFF3A2E22 : hot ? INK_TEAL : 0xFF3E8C88);
        String wt = words.text("writing.relicforge.write");
        c.text(Canvas.literal(wt), bx + (WRITE_W - c.width(Canvas.literal(wt))) / 2, by + 5, !can ? 0xFF6A6050 : hot ? 0xFFFFFFFF : INK_TEAL);
    }

    private void drawLines(Canvas c, int x, int y, double mx, double my) {
        int x0 = x + LINES_X, y0 = y + TOP;
        well(c, x0 - 2, y0 - 2, LINES_W + 4, BOTTOM - TOP + 4);
        List<Line> lines = sheet.lines();
        for (int r = 0; r < lineRows() && lineScroll + r < lines.size(); r++) {
            Line l = lines.get(lineScroll + r);
            int ry = y0 + r * ROW;
            boolean sel = l.id().equals(selected), hot = l.open() && in((int) mx, (int) my, LINES_X, TOP + r * ROW, LINES_W, ROW);
            if (sel) c.fill(x0, ry, x0 + LINES_W, ry + ROW, 0xFF3A2C1F);
            else if (hot) c.fill(x0, ry, x0 + LINES_W, ry + ROW, 0x30FFE6A0);
            if (sel) c.fill(x0, ry, x0 + 2, ry + ROW, ForgeFrame.BRASS_LIGHT);
            String label = words.label(l);
            int labelColour = !l.open() ? DIM : sel ? ForgeFrame.BRASS_LIGHT : ForgeFrame.MUTED;
            c.text(Canvas.literal(fit(c, label, 62)), x0 + 4, ry + 2, labelColour);
            String value = valueText(l);
            int valueColour = !l.open() ? DIM : l.filled() || l.form() != Form.CHOICE ? ForgeFrame.INK : l.required() ? RED : ForgeFrame.MUTED;
            c.text(Canvas.literal(fit(c, value, LINES_W - 70)), x0 + 68, ry + 2, valueColour);
        }
        scrollbar(c, x0 + LINES_W - 2, y0, BOTTOM - TOP, lineScroll, lineRows(), lines.size());
    }

    private String valueText(Line l) {
        return switch (l.form()) {
            case CHOICE -> l.filled() ? words.option(l, l.chosen()) : l.required() ? words.text("writing.relicforge.choose") : words.text("writing.relicforge.none");
            case NUMBER -> words.number(l, Double.parseDouble(l.chosen()));
            case CYCLE -> signatureName.isEmpty() ? "#" + (Integer.parseInt(l.chosen()) + 1) : signatureName;
            case TEXT -> l.chosen().isBlank() ? defaultName : l.chosen();
        };
    }

    private void drawOptions(Canvas c, int x, int y, double mx, double my) {
        int x0 = x + OPTS_X, y0 = y + TOP;
        well(c, x0 - 2, y0 - 2, OPTS_W + 4, BOTTOM - TOP + 4);
        Line l = sheet.line(selected);
        if (l == null) return;
        c.text(Canvas.literal(fit(c, words.label(l), OPTS_W - 8)), x0 + 4, y0 + 2, ForgeFrame.BRASS_LIGHT);
        ForgeFrame.rule(c::fill, x0 + 4, x0 + OPTS_W - 4, y0 + 12);
        switch (l.form()) {
            case CHOICE -> {
                List<String> opts = choices(l);
                int top = y + optsTop();
                for (int r = 0; r < optRows() && optScroll + r < opts.size(); r++) {
                    String v = opts.get(optScroll + r);
                    int ry = top + r * ROW;
                    boolean chosen = v.equals(l.chosen());
                    boolean hot = in((int) mx, (int) my, OPTS_X, optsTop() + r * ROW, OPTS_W, ROW);
                    if (hot) {
                        hovered = v;
                        c.fill(x0, ry, x0 + OPTS_W, ry + ROW, 0x30FFE6A0);
                    }
                    if (chosen) {
                        c.fill(x0, ry, x0 + OPTS_W, ry + ROW, 0x40397A78);
                        c.fill(x0, ry, x0 + 2, ry + ROW, INK_TEAL);
                    }
                    String name = v.isEmpty() ? words.text("writing.relicforge.none") : words.option(l, v);
                    c.text(Canvas.literal(fit(c, name, OPTS_W - 10)), x0 + 5, ry + 2, chosen ? 0xFFFFFFFF : hot ? 0xFFFFE6A0 : ForgeFrame.INK);
                }
                scrollbar(c, x0 + OPTS_W - 2, top, BOTTOM - optsTop(), optScroll, optRows(), opts.size());
                if (opts.isEmpty()) c.paragraph(Canvas.literal(words.text("writing.relicforge.nothing_fits")), x0 + 4, top, OPTS_W - 8, ForgeFrame.MUTED);
            }
            case NUMBER -> {
                double v = Double.parseDouble(l.chosen());
                c.paragraph(Canvas.literal(words.text(l.topic() == WritingSheet.Topic.POTENCY ? "writing.relicforge.potency_help" : "writing.relicforge.roll_help")),
                        x0 + 4, y0 + 18, OPTS_W - 8, ForgeFrame.MUTED);
                String val = words.number(l, v);
                c.scaled(Canvas.literal(val), x0 + 6, y + sliderY() - 22, 1.5f, ForgeFrame.VALUE);
                double share = (v - l.min()) / Math.max(1e-9, l.max() - l.min());
                ForgeFrame.bar(c::fill, x + sliderX(), y + sliderY(), sliderW(), 6, share, 0xFF8FF0E8, 0xFF2E8C88);
                int kx = x + sliderX() + (int) Math.round(sliderW() * share);
                c.fill(kx - 2, y + sliderY() - 3, kx + 2, y + sliderY() + 9, ForgeFrame.BRASS_LIGHT);
                c.fill(kx - 1, y + sliderY() - 2, kx + 1, y + sliderY() + 8, ForgeFrame.BRASS_DARK);
                button(c, x0 + 6, y + sliderY() + 18, OPTS_W - 12, words.text("writing.relicforge.top"), mx, my, v < l.max());
            }
            case CYCLE -> {
                int k = Integer.parseInt(l.chosen());
                c.paragraph(Canvas.literal(words.text("writing.relicforge.signature_help")), x0 + 4, y0 + 18, OPTS_W - 8, ForgeFrame.MUTED);
                int cy = y + cycleY();
                button(c, x0 + 6, cy, 20, "<", mx, my, true);
                button(c, x0 + OPTS_W - 26, cy, 20, ">", mx, my, true);
                String n = words.text("writing.relicforge.candidate", k + 1, (int) l.max() + 1);
                c.text(Canvas.literal(n), x0 + (OPTS_W - c.width(Canvas.literal(n))) / 2, cy + 4, ForgeFrame.INK);
                c.paragraph(Canvas.literal(signatureName), x0 + 8, cy + 24, OPTS_W - 16, 0xFFF0A8E0);
                button(c, x0 + 6, cy + 60, OPTS_W - 12, words.text("writing.relicforge.first"), mx, my, k != 0);
            }
            case TEXT -> {
                c.paragraph(Canvas.literal(words.text("writing.relicforge.name_help")), x0 + 4, y0 + 18, OPTS_W - 8, ForgeFrame.MUTED);
                int cy = y + cycleY();
                c.fill(x0 + 6, cy, x0 + OPTS_W - 6, cy + 16, ForgeFrame.EDGE);
                c.fill(x0 + 7, cy + 1, x0 + OPTS_W - 7, cy + 15, ForgeFrame.FIELD);
                boolean empty = l.chosen().isEmpty();
                String shown = empty ? defaultName : l.chosen();
                String cut = fitTail(c, shown, OPTS_W - 18);
                c.text(Canvas.literal(cut), x0 + 9, cy + 4, empty ? ForgeFrame.MUTED : ForgeFrame.INK);
                if (!empty && ticks / 6 % 2 == 0) {
                    int cx = x0 + 9 + c.width(Canvas.literal(cut));
                    c.fill(cx, cy + 3, cx + 1, cy + 13, ForgeFrame.INK);
                }
                button(c, x0 + 6, cy + 30, OPTS_W - 12, words.text("writing.relicforge.own_name"), mx, my, !empty);
            }
        }
    }

    private void drawPreview(Canvas c, int x, int y) {
        int x0 = x + PREV_X, y0 = y + TOP;
        well(c, x0 - 2, y0 - 2, PREV_W + 4, BOTTOM - TOP + 4);
        if (preview.isEmpty()) {
            c.paragraph(Canvas.literal(words.text("writing.relicforge.preview_empty")), x0 + 4, y0 + 4, PREV_W - 8, ForgeFrame.MUTED);
            return;
        }
        for (int r = 0; r < previewRows() && previewScroll + r < preview.size(); r++) {
            PreviewLine p = preview.get(previewScroll + r);
            c.text(Canvas.literal(p.text()), x0 + 3, y0 + 2 + r * 10, 0xFF000000 | p.rgb());
        }
        scrollbar(c, x0 + PREV_W - 2, y0, BOTTOM - TOP, previewScroll, previewRows(), preview.size());
    }

    // --- pieces -----------------------------------------------------------------------------------------------------

    private static void well(Canvas c, int x, int y, int w, int h) {
        c.fill(x, y, x + w, y + h, ForgeFrame.EDGE);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xC0100B08);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF000000);
    }

    private static void scrollbar(Canvas c, int x, int y, int h, int scroll, int rows, int total) {
        if (total <= rows) return;
        int th = Math.max(8, h * rows / total);
        int ty = y + (h - th) * scroll / Math.max(1, total - rows);
        c.fill(x, y, x + 2, y + h, 0x40000000);
        c.fill(x, ty, x + 2, ty + th, ForgeFrame.BRASS_DARK);
    }

    private static void button(Canvas c, int x, int y, int w, String text, double mx, double my, boolean active) {
        boolean hot = active && c.hovering(x, y, w, 14);
        c.fill(x, y, x + w, y + 14, ForgeFrame.EDGE);
        c.fill(x + 1, y + 1, x + w - 1, y + 13, !active ? 0xFF241A12 : hot ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        ForgeFrame.outline(c::fill, x + 1, y + 1, w - 2, 12, !active ? 0xFF3A2E22 : hot ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        String t = Canvas.literal(text);
        c.text(t, x + (w - c.width(t)) / 2, y + 3, !active ? 0xFF6A6050 : hot ? 0xFFFFE6A0 : ForgeFrame.INK);
    }

    private static String fit(Canvas c, String s, int w) {
        if (c.width(Canvas.literal(s)) <= w) return s;
        String out = s;
        while (!out.isEmpty() && c.width(Canvas.literal(out + "...")) > w) out = out.substring(0, out.length() - 1);
        return out.stripTrailing() + "...";
    }

    /** The end of a long text, so the caret stays in sight while typing. */
    private static String fitTail(Canvas c, String s, int w) {
        String out = s;
        while (!out.isEmpty() && c.width(Canvas.literal(out)) > w) out = out.substring(1);
        return out;
    }

    /** A choice line's options, with "none" first when it may be left empty. */
    private static List<String> choices(Line l) {
        if (l.required()) return l.options();
        List<String> out = new ArrayList<>();
        out.add("");
        out.addAll(l.options());
        return out;
    }

    private String firstEmpty(String after) {
        boolean past = after.isEmpty();
        for (Line l : sheet.lines()) {
            if (!past) {
                past = l.id().equals(after);
                continue;
            }
            if (l.open() && l.required() && !l.filled()) return l.id();
        }
        if (!after.isEmpty()) return "";
        return sheet.lines().isEmpty() ? "" : sheet.lines().get(0).id();
    }

    private int indexOf(String id) {
        for (int i = 0; i < sheet.lines().size(); i++) if (sheet.lines().get(i).id().equals(id)) return i;
        return -1;
    }

    private void clampScrolls() {
        lineScroll = Math.max(0, Math.min(lineScroll, Math.max(0, sheet.lines().size() - lineRows())));
        Line l = sheet.line(selected);
        int opts = l == null ? 0 : choices(l).size();
        optScroll = Math.max(0, Math.min(optScroll, Math.max(0, opts - optRows())));
        previewScroll = Math.max(0, Math.min(previewScroll, Math.max(0, preview.size() - previewRows())));
    }

    private static int lineRows() {
        return (BOTTOM - TOP) / ROW;
    }

    private static int optsTop() {
        return TOP + 16;
    }

    private static int optRows() {
        return (BOTTOM - optsTop()) / ROW;
    }

    private static int previewRows() {
        return (BOTTOM - TOP - 4) / 10;
    }

    private static int sliderX() {
        return OPTS_X + 8;
    }

    private static int sliderW() {
        return OPTS_W - 16;
    }

    private static int sliderY() {
        return TOP + 108;
    }

    private static int cycleY() {
        return TOP + 74;
    }

    private static double fromSlider(Line l, double mx) {
        double share = Math.max(0, Math.min(1, (mx - sliderX()) / sliderW()));
        return l.min() + share * (l.max() - l.min());
    }

    private static boolean in(int x, int y, int bx, int by, int bw, int bh) {
        return x >= bx && y >= by && x < bx + bw && y < by + bh;
    }
}
