package com.jams.relicforge.core.rune;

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
 * The slate page of a block face (rf90): the lattice with what's carved and what's pencilled in, the array
 * read back in plain words, the focus socket and the charge. Drawing only pencils a rune in (kept in the
 * player's view of the panel, so nothing changes in the world); Carve cuts the pencilled runes into the
 * stone. What touches the world comes back from {@link #apply} as a {@link Change} for the game to do.
 */
public final class SlatePanel {
    private SlatePanel() {}

    public static final String PAGE = "slate";
    public static final String SLATE = "slate", UNDO = "undo", CLEAR = "clear", CARVE = "carve", SCRAPE = "scrape",
            FOCUS = "focus", UNFOCUS = "unfocus", POUR = "pour";
    /** The view key holding the pencilled strokes, "|" between them. */
    public static final String DRAFT = "draft";
    /** Mana a pour moves into the array. */
    public static final double POUR_AMOUNT = 20;
    /** Most charge an array holds, by awl rank. */
    public static final double[] MAX_CHARGE = {200, 300, 400, 600, 800};
    private static final int MUTED = 0x8A8070, BAD = 0xFF6B5E, CHARGE = 0x7FA8D8, BLOOD = 0xB0302A;
    /** Compile problems that stop a carving (the rest only stop the array firing until it's finished). */
    private static final Set<String> STOPS_CARVING = Set.of("stroke_short", "stroke_long", "stroke_gap", "stroke_retraced", "unknown",
            "too_many", "tier", "family");

    /** A relic in the player's pack that could be set as the focus. */
    public record Candidate(int slot, Map<String, Object> name) {}

    /**
     * Everything the page shows.
     *
     * @param block      the face's block registry id (the slate shows its texture)
     * @param carved     strokes already cut, in order
     * @param awl        the awl that would carve now (the one in hand), or the face's own when none is held
     * @param holding    the player holds an awl (drawing and carving need one)
     * @param mine       the player carved this face, or nobody has yet
     * @param focus      the relic set in the array, or null
     * @param focusName  its name, when set
     * @param candidates relics in the pack that could be set
     * @param ground     what it's carved into (armour and flesh have their own runes and limits)
     * @param health     for flesh: the body's health now and its most before the runes' tax (0 elsewhere)
     * @param wild       a wild trap (rf148): the world carved it, so nobody owns it; anyone with an awl may disarm it
     *                   (scrape its runes, pry out its relic) but never carve into it or set a relic of their own
     */
    public record State(String block, List<Stroke> carved, Awl awl, boolean holding, boolean mine, Focus focus, Map<String, Object> focusName,
                        double charge, double mana, List<Candidate> candidates, Ground ground, double health, double maxHealth, boolean wild) {
        public State {
            carved = List.copyOf(carved);
            candidates = List.copyOf(candidates);
        }

        public State(String block, List<Stroke> carved, Awl awl, boolean holding, boolean mine, Focus focus, Map<String, Object> focusName,
                     double charge, double mana, List<Candidate> candidates, Ground ground, double health, double maxHealth) {
            this(block, carved, awl, holding, mine, focus, focusName, charge, mana, candidates, ground, health, maxHealth, false);
        }

        /** A block face's. */
        public State(String block, List<Stroke> carved, Awl awl, boolean holding, boolean mine, Focus focus, Map<String, Object> focusName,
                     double charge, double mana, List<Candidate> candidates) {
            this(block, carved, awl, holding, mine, focus, focusName, charge, mana, candidates, Ground.FACE, 0, 0);
        }

        /** The same face, read as a wild trap's. */
        public State asWild() {
            return new State(block, carved, awl, holding, false, focus, focusName, charge, mana, candidates, ground, health, maxHealth, true);
        }

        /** May take this face apart: its own carver, or anyone with an awl at a wild trap. */
        public boolean mayDisarm() {
            return mine || wild && holding;
        }

        public double maxCharge() {
            return MAX_CHARGE[awl.rank()];
        }

        public int maxRunes() {
            return ground.maxRunes(awl);
        }
    }

    /** What an action asks of the world. {@code what}: crumble (value: why), carve, scrape, focus (value: slot), unfocus, pour. */
    public record Change(String what, String value) {}

    public static List<Stroke> draft(Map<String, String> view) {
        String d = view.get(DRAFT);
        List<Stroke> out = new ArrayList<>();
        if (d == null || d.isEmpty()) return out;
        for (String s : d.split("\\|")) {
            Stroke st = Stroke.decode(s);
            if (st != null) out.add(st);
        }
        return out;
    }

    public static void setDraft(Map<String, String> view, List<Stroke> draft) {
        if (draft.isEmpty()) view.remove(DRAFT);
        else view.put(DRAFT, String.join("|", draft.stream().map(Stroke::encode).toList()));
    }

    public static void clearDraft(Map<String, String> view) {
        view.remove(DRAFT);
    }

    /** Carved then pencilled. */
    static List<Stroke> all(State s, List<Stroke> draft) {
        List<Stroke> out = new ArrayList<>(s.carved());
        out.addAll(draft);
        return out;
    }

    /** Why the pencilled runes can't be carved as they stand (a {@code rune.relicforge.error.*} key), or null. */
    public static String carveProblem(State s, List<Stroke> draft, RuneBook book) {
        if (draft.isEmpty()) return "nothing";
        ArrayCompiler.Result r = ArrayCompiler.compile(all(s, draft), book, s.awl(), s.focus(), s.ground());
        for (ArrayCompiler.Problem p : r.problems()) if (STOPS_CARVING.contains(p.key())) return p.key();
        if (s.ground() == Ground.FLESH) {
            if (!BodyRunes.cutsFlesh(s.awl())) return "flesh_awl";
            if (!BodyRunes.roomFor(s.maxHealth(), s.carved().size() + draft.size())) return "flesh_room";
            if (!BodyRunes.canBleed(s.health(), draft.size() * BodyRunes.CUT_PER_RUNE)) return "flesh_weak";
        }
        return null;
    }

    public static Page page(State s, RuneBook book, Map<String, String> view) {
        List<Stroke> draft = draft(view);
        boolean edit = s.holding() && s.mine();
        List<Widget> col = new ArrayList<>();

        Widget slate = Widgets.slate(SLATE, s.block(), s.carved().stream().map(Stroke::encode).toList(),
                draft.stream().map(Stroke::encode).toList(), 168, edit);

        List<Widget> reads = new ArrayList<>();
        reads.add(Widgets.heading(Txt.of("panel.relicforge.slate.reads", s.carved().size() + draft.size(), s.maxRunes())));
        List<Stroke> strokes = all(s, draft);
        if (strokes.isEmpty()) {
            reads.add(Widgets.text(Txt.colored(Txt.of(edit ? "panel.relicforge.slate.empty" : "panel.relicforge.slate.need_awl"), MUTED)));
        } else {
            ArrayCompiler.Result r = ArrayCompiler.compile(strokes, book, s.awl(), s.focus(), s.ground());
            if (r.program() != null) for (Map<String, Object> line : r.program().lines()) reads.add(Widgets.text(line));
            for (ArrayCompiler.Problem p : r.problems()) {
                Map<String, Object> why = Txt.of("rune.relicforge.error." + p.key(), p.args().toArray());
                reads.add(Widgets.text(Txt.colored(p.stroke() >= 0 ? Txt.of("panel.relicforge.slate.at", p.stroke() + 1, why) : why, BAD)));
            }
        }
        if (!s.mine() && !s.wild()) reads.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.slate.not_yours"), MUTED)));
        String carveWhy = carveProblem(s, draft, book);
        if (carveWhy != null && carveWhy.startsWith("flesh_")) reads.add(Widgets.text(Txt.colored(Txt.of("rune.relicforge.error." + carveWhy), BAD)));
        reads.add(Widgets.row(
                Widgets.button(UNDO, Txt.of("panel.relicforge.slate.undo"), edit && !draft.isEmpty()),
                Widgets.button(CLEAR, Txt.of("panel.relicforge.slate.clear"), edit && !draft.isEmpty())));
        reads.add(Widgets.row(
                Widgets.button(CARVE, Txt.of(s.ground() == Ground.FLESH ? "panel.relicforge.slate.cut" : "panel.relicforge.slate.carve", draft.size()),
                        edit && carveWhy == null).with("style", "primary"),
                Widgets.button(SCRAPE, Txt.of("panel.relicforge.slate.scrape"), s.holding() && s.mayDisarm() && !s.carved().isEmpty())
                        .with("style", "danger").with("confirm", true)));
        col.add(Widgets.row(new double[] {1, 1.1}, slate, Widgets.column(reads)));

        // The focus socket and the charge.
        List<Widget> socket = new ArrayList<>();
        socket.add(Widgets.heading(Txt.of("panel.relicforge.slate.focus")));
        if (s.focus() != null) {
            socket.add(Widgets.text(s.focusName()));
            socket.add(Widgets.button(UNFOCUS, Txt.of("panel.relicforge.slate.unfocus"), s.mayDisarm()));
        } else if (s.candidates().isEmpty()) {
            socket.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.slate.no_relics"), MUTED)));
        } else {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (Candidate c : s.candidates()) opts.add(Widgets.option(Integer.toString(c.slot()), c.name()));
            socket.add(Widgets.choice(FOCUS, Txt.of("panel.relicforge.slate.set_focus"), opts, "", s.mine()));
        }
        List<Widget> charge = new ArrayList<>();
        if (s.ground() == Ground.FLESH) {
            // Flesh holds no charge: it bleeds. Its blood and the tax its runes take.
            charge.add(Widgets.heading(Txt.of("panel.relicforge.slate.blood")));
            charge.add(Widgets.gauge(Txt.of("panel.relicforge.slate.health_of", Math.round(s.health()),
                    Math.round(s.maxHealth() - BodyRunes.tax(s.carved().size()))), s.health(), Math.max(1, s.maxHealth()), BLOOD));
            charge.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.slate.tax", BodyRunes.tax(s.carved().size() + draft.size()) / 2,
                    BodyRunes.CUT_PER_RUNE * draft.size() / 2), MUTED)));
        } else {
            charge.add(Widgets.heading(Txt.of("panel.relicforge.slate.charge")));
            charge.add(Widgets.gauge(Txt.of("panel.relicforge.slate.charge_of", Math.round(s.charge()), Math.round(s.maxCharge())),
                    s.charge(), s.maxCharge(), CHARGE));
            charge.add(Widgets.button(POUR, Txt.of("panel.relicforge.slate.pour", POUR_AMOUNT),
                    !s.wild() && !s.carved().isEmpty() && s.mana() >= 1 && s.charge() < s.maxCharge() - 1e-6));
        }
        col.add(Widgets.row(Widgets.column(socket), Widgets.column(charge)));
        return new Page(PAGE, Txt.of("panel.relicforge.slate"), Widgets.column(col));
    }

    /**
     * What {@code action} (already checked against the page) does: pencil edits happen here, in the view;
     * anything that touches the world comes back as a {@link Change}. Null: nothing for the world to do.
     */
    public static Change apply(State s, RuneBook book, PanelAction action, Map<String, String> view) {
        List<Stroke> draft = draft(view);
        return switch (action.widget()) {
            case SLATE -> {
                Stroke st = Stroke.decode(action.value());
                String why = st == null ? "unknown" : drawProblem(s, draft, st, book);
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
            case CARVE -> s.mine() && carveProblem(s, draft, book) == null ? new Change(CARVE, "") : null;
            case SCRAPE -> s.carved().isEmpty() || !s.holding() || !s.mayDisarm() ? null : new Change(SCRAPE, "");
            case FOCUS -> s.focus() == null && s.mine() ? new Change(FOCUS, action.value()) : null;
            case UNFOCUS -> s.focus() != null && s.mayDisarm() ? new Change(UNFOCUS, "") : null;
            case POUR -> s.ground() == Ground.FLESH || s.wild() ? null : new Change(POUR, "");
            default -> null;
        };
    }

    /** Why one more stroke can't be pencilled in: it doesn't read, isn't on the slate, or this awl can't cut it. */
    static String drawProblem(State s, List<Stroke> draft, Stroke st, RuneBook book) {
        String bad = st.problem();
        if (bad != null) return "stroke_" + bad;
        if (!Slate.fits(st)) return "stroke_long";
        RuneDef r = book.read(st);
        if (r == null) return "unknown";
        String misplaced = ArrayCompiler.misplaced(r, s.ground());
        if (misplaced != null && s.ground().body()) return misplaced;
        if (r.tier() > s.awl().tier()) return "tier";
        if (!s.awl().cuts(r)) return "family";
        if (s.carved().size() + draft.size() >= s.maxRunes()) return "too_many";
        return null;
    }
}
