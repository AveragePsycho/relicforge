package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The writ page of a module's wall (design automation/inscriptions/writs-design.md): the whole wall's lattice with the
 * writ cut on it, each line shaded by how it reads, and lines pencilled in. As on the slate, drawing only pencils (kept
 * in the player's view of the panel); Carve cuts them. The page never says what's missing: the lines' shading does,
 * and the Smith's Guide shows what a writ looks like. Pure.
 */
public final class WritPanel {
    private WritPanel() {}

    public static final String PAGE = "writ";
    public static final String WRIT = "writ", UNDO = "writ_undo", CLEAR = "writ_clear", CARVE = "writ_carve", SCRAPE = "writ_scrape";
    /** The view key holding the pencilled lines, "|" between them. */
    public static final String DRAFT = "writ_draft";
    /** Most characters one encoded writ line may take (a Resonant girdle is long). */
    public static final int LINE_CHARS = 2400;
    private static final int MUTED = 0x8A8070, BAD = 0xFF6B5E, LIT = 0xE8C46A;

    /**
     * Everything the page shows.
     *
     * @param block   the anchor block's registry id (the wall shows its texture)
     * @param wall    the wall's blocks, as spots from the anchor
     * @param carved  lines cut, in order
     * @param marks   how each cut line reads (Writs.LIT...)
     * @param holding the player holds an awl
     * @param mine    the player carved the module or is on its carver's side (may cut and tend it)
     * @param whole   the writ says all it must
     * @param blots   lines inside it that aren't part of it
     * @param ghosts  a grand rubbing's stencil, laid faintly under the writ to trace
     * @param retrace a grand work's waking rite has a word of this writ guttering: the next line drawn is judged at once,
     *                from memory, as that word ({@link #RETRACE}), not pencilled
     */
    public record State(String block, Set<WritLattice.Spot> wall, List<Stroke> carved, byte[] marks, boolean holding, boolean mine,
                        boolean whole, int blots, List<Stroke> ghosts, boolean retrace) {
        public State {
            wall = Set.copyOf(wall);
            carved = List.copyOf(carved);
            ghosts = List.copyOf(ghosts);
        }

        public State(String block, Set<WritLattice.Spot> wall, List<Stroke> carved, byte[] marks, boolean holding, boolean mine, boolean whole,
                     int blots) {
            this(block, wall, carved, marks, holding, mine, whole, blots, List.of(), false);
        }
    }

    /** What the world does with a retraced line (value: the line, encoded). */
    public static final String RETRACE = "writ_retrace";

    /** What an action asks of the world: crumble (value: why), carve, scrape, retrace. */
    public record Change(String what, String value) {}

    public static List<Stroke> draft(Map<String, String> view) {
        String d = view.get(DRAFT);
        List<Stroke> out = new ArrayList<>();
        if (d == null || d.isEmpty()) return out;
        for (String s : d.split("\\|")) {
            Stroke st = Stroke.decode(s, LINE_CHARS);
            if (st != null) out.add(st);
        }
        return out;
    }

    static void setDraft(Map<String, String> view, List<Stroke> draft) {
        if (draft.isEmpty()) view.remove(DRAFT);
        else view.put(DRAFT, String.join("|", draft.stream().map(Stroke::encode).toList()));
    }

    public static void clearDraft(Map<String, String> view) {
        view.remove(DRAFT);
    }

    public static String spot(WritLattice.Spot s) {
        return s.a() + "," + s.b();
    }

    public static WritLattice.Spot spot(String s) {
        String[] p = s.split(",");
        if (p.length != 2) return null;
        try {
            return new WritLattice.Spot(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Page page(State s, Map<String, String> view) {
        List<Stroke> draft = draft(view);
        boolean edit = s.holding() && s.mine();
        List<String> wall = new ArrayList<>();
        for (WritLattice.Spot sp : s.wall()) wall.add(spot(sp));
        List<Object> marks = new ArrayList<>();
        for (byte b : s.marks()) marks.add((double) b);
        // In the rite the carver's side at the folio may retrace (the work wakes for all of them), awl or no awl.
        Widget writ = Widgets.writ(WRIT, s.block(), wall, s.carved().stream().map(Stroke::encode).toList(), marks,
                draft.stream().map(Stroke::encode).toList(), s.ghosts().stream().map(Stroke::encode).toList(), 220, edit || s.retrace() && s.mine());
        List<Widget> col = new ArrayList<>();
        col.add(writ);
        List<Widget> side = new ArrayList<>();
        if (s.carved().isEmpty() && draft.isEmpty()) {
            side.add(Widgets.text(Txt.colored(Txt.of(edit ? "panel.relicforge.writ.empty" : "panel.relicforge.slate.need_awl"), MUTED)));
        } else if (s.whole()) {
            side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.whole"), LIT)));
        } else {
            side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.sleeps"), MUTED)));
        }
        if (s.blots() > 0) {
            side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.blots", s.blots(),
                    Math.round((Writs.blotCost(s.blots()) - 1) * 100)), BAD)));
        }
        if (!s.mine()) side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.slate.not_yours"), MUTED)));
        col.add(Widgets.row(Widgets.column(side), Widgets.column(
                Widgets.row(
                        Widgets.button(UNDO, Txt.of("panel.relicforge.slate.undo"), edit && !draft.isEmpty()),
                        Widgets.button(CLEAR, Txt.of("panel.relicforge.slate.clear"), edit && !draft.isEmpty())),
                Widgets.row(
                        Widgets.button(CARVE, Txt.of("panel.relicforge.slate.carve", draft.size()), edit && carveProblem(s, draft) == null)
                                .with("style", "primary"),
                        Widgets.button(SCRAPE, Txt.of("panel.relicforge.slate.scrape"), edit && !s.carved().isEmpty())
                                .with("style", "danger").with("confirm", true)))));
        return new Page(PAGE, Txt.of("panel.relicforge.writ"), Widgets.column(col));
    }

    /** Why the pencilled lines can't be cut as they stand, or null. */
    static String carveProblem(State s, List<Stroke> draft) {
        if (draft.isEmpty()) return "nothing";
        if (s.carved().size() + draft.size() > Writs.MAX_STROKES) return "too_many";
        return null;
    }

    /** Why one more line can't be pencilled in: it doesn't read as a line, or leaves the wall. */
    static String drawProblem(State s, List<Stroke> draft, Stroke st) {
        String bad = Writs.problem(st);
        if (bad != null) return "stroke_" + bad;
        for (var h : st.points()) if (!WritLattice.on(s.wall(), h)) return "off_wall";
        if (s.carved().size() + draft.size() >= Writs.MAX_STROKES) return "too_many";
        return null;
    }

    /** What {@code action} (already checked against the page) does; pencil edits happen here, in the view. */
    public static Change apply(State s, PanelAction action, Map<String, String> view) {
        List<Stroke> draft = draft(view);
        return switch (action.widget()) {
            case WRIT -> {
                Stroke st = Stroke.decode(action.value(), LINE_CHARS);
                if (s.retrace() && s.mine() && st != null) yield new Change(RETRACE, st.encode());
                String why = st == null ? "unknown" : drawProblem(s, draft, st);
                if (why != null) yield new Change("crumble", why);
                draft.add(st);
                setDraft(view, draft);
                yield null;
            }
            case UNDO -> {
                if (!draft.isEmpty()) draft.remove(draft.size() - 1);
                setDraft(view, draft);
                yield null;
            }
            case CLEAR -> {
                clearDraft(view);
                yield null;
            }
            case CARVE -> carveProblem(s, draft) == null ? new Change(CARVE, "") : null;
            case SCRAPE -> s.carved().isEmpty() ? null : new Change(SCRAPE, "");
            default -> null;
        };
    }
}
