package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The seal page of the Sealing Bench (rf114): the flasks in the off hand, their wax drawn as a slate. Runes are
 * pencilled in as on a carved face ({@link SlatePanel}); Press stamps the whole seal into every flask held, Break
 * scrapes it off. What touches the world comes back from {@link #apply} as a {@link SlatePanel.Change}.
 */
public final class SealPanel {
    private SealPanel() {}

    public static final String PAGE = "seal";
    public static final String SLATE = "slate", UNDO = "undo", CLEAR = "clear", PRESS = "press", BREAK = "break";
    /** The block the wax is drawn with. */
    public static final String WAX = "minecraft:honeycomb_block";
    private static final int MUTED = 0x8A8070, BAD = 0xFF6B5E, GOOD = 0x9BD68A;

    /**
     * @param carved  the seal's runes already pressed in, in order
     * @param awl     the awl in hand
     * @param name    the flasks' name
     * @param form    their form (what going off means)
     * @param count   how many are held (all take the seal)
     */
    public record State(List<Stroke> carved, Awl awl, Map<String, Object> name, Form form, int count) {
        public State {
            carved = List.copyOf(carved);
        }
    }

    static List<Stroke> all(State s, List<Stroke> draft) {
        List<Stroke> out = new ArrayList<>(s.carved());
        out.addAll(draft);
        return out;
    }

    public static Page page(State s, RuneBook book, Map<String, String> view) {
        List<Stroke> draft = SlatePanel.draft(view);
        Widget slate = Widgets.slate(SLATE, WAX, s.carved().stream().map(Stroke::encode).toList(),
                draft.stream().map(Stroke::encode).toList(), 150, true);

        List<Widget> reads = new ArrayList<>();
        reads.add(Widgets.heading(Txt.of("panel.relicforge.seal.flasks", s.name(), (double) s.count())));
        reads.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seal.room", (double) (s.carved().size() + draft.size()),
                (double) SealRunes.max(s.awl())), MUTED)));
        List<Stroke> strokes = all(s, draft);
        SealRunes.Result r = strokes.isEmpty() ? null : SealRunes.compile(strokes, book, s.awl());
        if (r == null) {
            reads.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seal.empty"), MUTED)));
        } else if (r.seal() != null) {
            reads.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seal.goes." + s.form().id()), GOOD)));
            for (Map<String, Object> line : r.seal().lines()) reads.add(Widgets.text(line));
        } else {
            for (ArrayCompiler.Problem p : r.problems()) {
                Map<String, Object> why = Txt.of("rune.relicforge.error." + p.key(), p.args().toArray());
                reads.add(Widgets.text(Txt.colored(p.stroke() >= 0 ? Txt.of("panel.relicforge.slate.at", p.stroke() + 1, why) : why, BAD)));
            }
        }
        reads.add(Widgets.row(
                Widgets.button(UNDO, Txt.of("panel.relicforge.slate.undo"), !draft.isEmpty()),
                Widgets.button(CLEAR, Txt.of("panel.relicforge.slate.clear"), !draft.isEmpty())));
        reads.add(Widgets.row(
                Widgets.button(PRESS, Txt.of("panel.relicforge.seal.press", (double) s.count()), pressable(s, draft, book))
                        .with("style", "primary"),
                Widgets.button(BREAK, Txt.of("panel.relicforge.seal.break"), !s.carved().isEmpty()).with("style", "danger").with("confirm", true)));
        reads.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.seal.hint"), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.seal"), Widgets.row(new double[] {1, 1.15}, slate, Widgets.column(reads)));
    }

    /** Something new is pencilled in and the whole seal reads. */
    public static boolean pressable(State s, List<Stroke> draft, RuneBook book) {
        return !draft.isEmpty() && SealRunes.compile(all(s, draft), book, s.awl()).ok();
    }

    public static SlatePanel.Change apply(State s, RuneBook book, PanelAction action, Map<String, String> view) {
        List<Stroke> draft = SlatePanel.draft(view);
        return switch (action.widget()) {
            case SLATE -> {
                Stroke st = Stroke.decode(action.value());
                String why = st == null ? "unknown" : drawProblem(s, draft, st, book);
                if (why != null) yield new SlatePanel.Change("crumble", why);
                draft.add(st);
                SlatePanel.setDraft(view, draft);
                yield null;
            }
            case UNDO -> {
                if (!draft.isEmpty()) draft.remove(draft.size() - 1);
                SlatePanel.setDraft(view, draft);
                yield null;
            }
            case CLEAR -> {
                SlatePanel.clearDraft(view);
                yield null;
            }
            case PRESS -> pressable(s, draft, book) ? new SlatePanel.Change(PRESS, "") : null;
            case BREAK -> s.carved().isEmpty() ? null : new SlatePanel.Change(BREAK, "");
            default -> null;
        };
    }

    /** Why one more stroke can't be pencilled in: it doesn't read, this awl can't cut it, or the wax is full. */
    static String drawProblem(State s, List<Stroke> draft, Stroke st, RuneBook book) {
        String bad = st.problem();
        if (bad != null) return "stroke_" + bad;
        if (!Slate.fits(st)) return "stroke_long";
        RuneDef r = book.read(st);
        if (r == null) return "unknown";
        if (r.tier() > s.awl().tier()) return "tier";
        if (!s.awl().cuts(r)) return "family";
        if (s.carved().size() + draft.size() >= SealRunes.max(s.awl())) return "seal_too_many";
        return null;
    }
}
