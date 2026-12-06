package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Slate;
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
 * The Writ page of a writ-language writ (design automation/writ-language): the wall's cells with the glyph cut in each,
 * the path the quill took last cycle, and a slate for the picked cell. A glyph is cut by drawing it on the slate: the
 * stroke is cut as soon as it's drawn, and if its shape is no glyph it stays a scratch. Scrape takes one cell's glyph
 * back. Step walks last cycle's trace a beat at a time, with the hand and the ink at each. Pure.
 */
public final class WritPage {
    private WritPage() {}

    public static final String GRID = "writ_grid", CELL = "writ_cell", SCRAPE = "writ_scrape_cell", BACK = "writ_back", NEXT = "writ_next",
            GREAT = "writ_great", STAMP = "writ_stamp", REFILL = "writ_refill", STENCIL_MORE = "writ_stencil_more";
    /** View keys: the picked cell ("c,r"), the trace step shown, and whether the slate is the picked cell's whole block face. */
    public static final String PICKED = "writ_picked", STEP = "writ_step", WHOLE_FACE = "writ_whole_face", STENCIL_PAGE = "writ_stencil_page";
    /**
     * The wall's least height on the page: it grows to fill what the screen has left (the panel's "fill"), so the page never
     * scrolls, and a wall bigger than that is panned by dragging with the middle mouse button.
     */
    public static final int GRID_MIN = 120;
    /** Stencil palette rows shown at once (More turns to the next). */
    public static final int STENCIL_ROWS = 2;
    private static final int MUTED = 0x8A8070, BAD = 0xFF6B5E, LIT = 0xE8C46A;

    /**
     * Everything the page shows.
     *
     * @param block    the keystone block's registry id (the wall's texture)
     * @param wall     the wall's blocks, as spots from the keystone
     * @param cut      each cell's stroke
     * @param glyphs   what each cell's stroke reads as (scratches are missing)
     * @param seal     the quill's starting cell, or null
     * @param tier     the frame's tier
     * @param beats    beats a cycle
     * @param holding  the player holds an awl
     * @param mine     the player may cut and tend it
     * @param trace    last cycle as read (Quill.Trace.NONE before the first)
     * @param gutter   the cell whose glyph gutters in a grand work's waking rite (gone from the page, to be drawn again), or null
     * @param verdict  a grand writ's state as a line (whole, or what it lacks), or null
     * @param great    the top-left cells of the faces a great glyph is drawn across (its stroke is in {@code cut} there)
     * @param stencil  the Writ Stencil in the player's off hand, or null
     * @param vessels  the number each Vessel cell keeps
     */
    public record State(String block, Set<WritLattice.Spot> wall, Map<Long, Stroke> cut, Map<Long, Glyph> glyphs, Long seal, int tier, int beats,
                        boolean holding, boolean mine, Quill.Trace trace, Long gutter, Map<String, Object> verdict, Set<Long> great, Stencil stencil,
                        Map<Long, Integer> vessels, Map<Long, Stroke> ghosts) {
        public State {
            wall = Set.copyOf(wall);
            cut = Map.copyOf(cut);
            glyphs = Map.copyOf(glyphs);
            great = Set.copyOf(great);
            vessels = Map.copyOf(vessels);
            ghosts = Map.copyOf(ghosts);
        }

        public State(String block, Set<WritLattice.Spot> wall, Map<Long, Stroke> cut, Map<Long, Glyph> glyphs, Long seal, int tier, int beats,
                     boolean holding, boolean mine, Quill.Trace trace, Long gutter, Map<String, Object> verdict, Set<Long> great, Stencil stencil,
                     Map<Long, Integer> vessels) {
            this(block, wall, cut, glyphs, seal, tier, beats, holding, mine, trace, gutter, verdict, great, stencil, vessels, Map.of());
        }

        public State(String block, Set<WritLattice.Spot> wall, Map<Long, Stroke> cut, Map<Long, Glyph> glyphs, Long seal, int tier, int beats,
                     boolean holding, boolean mine, Quill.Trace trace, Long gutter, Map<String, Object> verdict, Set<Long> great, Stencil stencil) {
            this(block, wall, cut, glyphs, seal, tier, beats, holding, mine, trace, gutter, verdict, great, stencil, Map.of());
        }

        public State(String block, Set<WritLattice.Spot> wall, Map<Long, Stroke> cut, Map<Long, Glyph> glyphs, Long seal, int tier, int beats,
                     boolean holding, boolean mine, Quill.Trace trace, Long gutter, Map<String, Object> verdict) {
            this(block, wall, cut, glyphs, seal, tier, beats, holding, mine, trace, gutter, verdict, Set.of(), null);
        }

        public State(String block, Set<WritLattice.Spot> wall, Map<Long, Stroke> cut, Map<Long, Glyph> glyphs, Long seal, int tier, int beats,
                     boolean holding, boolean mine, Quill.Trace trace) {
            this(block, wall, cut, glyphs, seal, tier, beats, holding, mine, trace, null, null);
        }

        /** What the page shows cut: everything but a guttering glyph. */
        Map<Long, Stroke> shown() {
            if (gutter == null || !cut.containsKey(gutter)) return cut;
            Map<Long, Stroke> out = new java.util.LinkedHashMap<>(cut);
            out.remove(gutter);
            return out;
        }
    }

    /**
     * A Writ Stencil held on the page (WritStencil): its ink left, the glyphs it can stamp here, and whether the player has a
     * Common shard to fill it.
     */
    public record Stencil(int ink, List<WritStencil.Entry> palette, boolean refill) {
        public Stencil {
            palette = List.copyOf(palette);
        }
    }

    /** What an action asks of the world: cut or retrace (value: "key|stroke"), scrape (value: key), crumble (value: why). */
    public record Change(String what, String value) {}

    public static String cell(long key) {
        return WritGrid.col(key) + "," + WritGrid.row(key);
    }

    public static Long cell(String s) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length != 2) return null;
        try {
            return WritGrid.key(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Where a cell's glyph is drawn in its cell: {u0, v0, scale}, so a point at slate (u, v) sits at (u0 + u * scale,
     * v0 + v * scale) of the cell (0 to 1 each way). Drawn small on its slate, a glyph is grown to fill the cell's middle,
     * {@code margin} clear of its edges, so a wall reads from across the room.
     */
    public static double[] fit(Stroke st, double margin) {
        double lu = Double.MAX_VALUE, hu = -Double.MAX_VALUE, lv = Double.MAX_VALUE, hv = -Double.MAX_VALUE;
        for (com.jams.relicforge.core.rune.Hex h : st.points()) {
            double[] uv = Slate.uv(h);
            lu = Math.min(lu, uv[0]);
            hu = Math.max(hu, uv[0]);
            lv = Math.min(lv, uv[1]);
            hv = Math.max(hv, uv[1]);
        }
        if (lu > hu) return new double[] {0, 0, 1};
        double size = Math.max(Math.max(hu - lu, hv - lv), 0.2), scale = (1 - 2 * margin) / size;
        return new double[] {0.5 - (lu + hu) / 2 * scale, 0.5 - (lv + hv) / 2 * scale, scale};
    }

    /** How a cell's cartouche is drawn: s seal, v a verb, m a mark, n a numeral, x a scratch, d a glyph the frame can't read. */
    public static char look(Glyph g, int tier) {
        if (g == null) return 'x';
        if (g.tier() > tier) return 'd';
        return switch (g.op()) {
            case SEAL -> 's';
            case MARK -> 'm';
            case NUM -> 'n';
            default -> 'v';
        };
    }

    /** A glyph's name, as a lang key. */
    /** Thread colours: a flask fresh from a Draw or a Press runs hot, cools to white, and is blue once ready to Press again. */
    private static final int HOT = 0xFF6A3C, WHITE = 0xFFF4E6, COLD = 0x6CB8FF;

    /**
     * The colour of the quill's thread at a beat: the frame's own ({@code accent}) with no flask, else hot red to white to blue
     * as the flask cools toward its next Press ({@code cool} 0 to 1), each grade a little brighter.
     */
    public static int thread(int grade, double cool, int accent) {
        if (grade < 0) return accent & 0xFFFFFF;
        double t = Math.max(0, Math.min(1, cool));
        int c = t < 0.5 ? mix(HOT, WHITE, t * 2) : mix(WHITE, COLD, (t - 0.5) * 2);
        return mix(c, 0xFFFFFF, Math.min(0.45, grade * 0.12));
    }

    /** How much wider the thread runs for a flask of {@code grade}. */
    public static double threadWidth(int grade) {
        return grade < 0 ? 1 : 1 + 0.3 * (grade + 1);
    }

    private static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    public static String name(Glyph.Op op, String word) {
        if (op == null || word == null) return "glyph.relicforge.blank";
        return switch (op) {
            case SEAL, DEED, TAKE, GIVE -> "rune.relicforge.name." + word;
            case MARK -> word.startsWith("el_") ? "writ.relicforge.mark." + word : "glyph.relicforge." + word;
            case WORD -> word.startsWith("el_") || word.startsWith("rank_") || word.startsWith("matter_")
                    ? "writ.relicforge.mark." + word : "rune.relicforge.name." + word;
            default -> "glyph.relicforge." + word;
        };
    }

    /** Whether the writ uses numbers at all (its trace shows the tally only then). */
    static boolean counts(State s) {
        for (Glyph g : s.glyphs().values()) {
            switch (g.op()) {
                case TALLY, ADD, LESS, OVER, WEIGH, VESSEL, SKIP, RING, BELL -> {
                    return true;
                }
                default -> {}
            }
        }
        return false;
    }

    static Long picked(State s, Map<String, String> view) {
        Long k = cell(view.get(PICKED));
        return k != null && WritGrid.cells(s.wall()).contains(k) ? k : null;
    }

    /** The cell holding what's cut at {@code k}: the face's top-left cell under a great glyph, else {@code k}. */
    static Long holder(State s, Long k) {
        if (k == null) return null;
        long face = WritJoins.face(k);
        return s.great().contains(face) ? face : k;
    }

    /**
     * Whether a great glyph can be drawn across {@code k}'s block face: the whole face is on the wall and bare, and it isn't
     * the keystone's (the seal's) face.
     */
    static boolean faceFree(State s, Long k) {
        if (k == null) return false;
        long face = WritJoins.face(k);
        if (WritGrid.spot(face).equals(new WritLattice.Spot(0, 0)) && s.seal() != null && WritGrid.spot(s.seal()).equals(WritGrid.spot(face))) return false;
        Set<Long> cells = WritGrid.cells(s.wall());
        for (long c : WritJoins.cellsOf(face)) if (!cells.contains(c) || s.shown().containsKey(c)) return false;
        return true;
    }

    /** The trace step shown: the one asked for, else where it went wrong, else the last. */
    static int step(State s, Map<String, String> view) {
        int n = s.trace().steps().size();
        if (n == 0) return -1;
        try {
            if (view.containsKey(STEP)) return Math.max(0, Math.min(n - 1, Integer.parseInt(view.get(STEP))));
        } catch (NumberFormatException ignored) {
        }
        return s.trace().errorStep() >= 0 ? s.trace().errorStep() : n - 1;
    }

    public static Page page(State s, Map<String, String> view) {
        boolean edit = s.holding() && s.mine();
        Long picked = picked(s, view);
        int at = step(s, view);
        List<Quill.Step> steps = s.trace().steps();
        List<String> wall = new ArrayList<>(), cells = new ArrayList<>(), path = new ArrayList<>();
        for (WritLattice.Spot sp : s.wall()) wall.add(sp.a() + "," + sp.b());
        // A great glyph's cartouche letter is upper case: it's drawn across its whole face.
        s.shown().forEach((k, st) -> {
            char l = look(s.glyphs().get(k), s.tier());
            cells.add(cell(k) + "," + (s.great().contains(k) ? Character.toUpperCase(l) : l) + "," + st.encode());
        });
        // A grand rubbing's glyphs, faint in the cells still bare, to trace by hand.
        s.ghosts().forEach((k, st) -> {
            if (!s.shown().containsKey(k) && !s.cut().containsKey(k)) cells.add(cell(k) + ",g," + st.encode());
        });
        int quill = at >= 0 ? steps.get(at).quill() : 0;
        // Each beat's cell, and its flask's grade and cooling, which colour its thread.
        for (int i = 0; i <= at; i++) {
            Quill.Step st = steps.get(i);
            if (st.quill() == quill) path.add(st.col() + "," + st.row() + "," + st.grade() + "," + String.format(java.util.Locale.ROOT, "%.2f", st.cool()));
        }
        String error = s.trace().errorStep() >= 0 ? steps.get(s.trace().errorStep()).col() + "," + steps.get(s.trace().errorStep()).row() : "";
        Widget grid = Widgets.writGrid(GRID, s.block(), wall, cells, path, picked == null ? "" : cell(picked), error,
                s.seal() == null ? "" : cell(s.seal()), GRID_MIN, true).with("fill", true);
        // Beside the wall: the slate for the picked cell, its buttons, and what the quill did there.
        List<Widget> side = new ArrayList<>();
        Long holder = holder(s, picked);
        Stroke there = holder == null ? null : s.shown().get(holder);
        boolean whole = there == null && "1".equals(view.get(WHOLE_FACE)) && faceFree(s, picked);
        // A Stencil with ink shows a guttering glyph's shape faintly, to trace.
        Stroke ghost = picked != null && picked.equals(s.gutter()) && s.stencil() != null && s.stencil().ink() > 0 ? s.cut().get(picked) : null;
        if (ghost == null && picked != null && there == null) ghost = s.ghosts().get(picked);
        side.add(Widgets.slate(CELL, s.block(), there == null ? List.of() : List.of(there.encode()), ghost == null ? List.of() : List.of(ghost.encode()),
                whole || holder != null && s.great().contains(holder) ? 88 : 76, edit && picked != null && there == null)
                .with("writ", true).with("look", there == null ? "" : String.valueOf(look(s.glyphs().get(holder), s.tier()))));
        side.add(Widgets.row(
                Widgets.button(BACK, Txt.lit("<"), at > 0),
                Widgets.button(NEXT, Txt.lit(">"), at >= 0 && at < steps.size() - 1),
                Widgets.button(SCRAPE, Txt.of("panel.relicforge.writ.scrape"), edit && there != null).with("style", "danger")));
        if (edit && there == null && faceFree(s, picked))
            side.add(Widgets.button(GREAT, Txt.of(whole ? "panel.relicforge.writ.one_cell" : "panel.relicforge.writ.whole_face"), true));
        if (s.verdict() != null) side.add(Widgets.text(s.verdict()));
        if (s.gutter() != null) side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.guttering"), 0xFFB060)));
        side.addAll(status(s));
        if (at >= 0) side.addAll(cards(s, at));
        if (picked != null) {
            Glyph g = holder == null ? null : s.glyphs().get(holder);
            Map<String, Object> what = there == null ? Txt.of("panel.relicforge.writ.cell_empty")
                    : g == null ? Txt.of("panel.relicforge.writ.cell_scratch") : Txt.of(name(g.op(), g.word()));
            side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.cell", what), g != null && g.tier() > s.tier() ? BAD : MUTED)));
            if (g != null && g.tier() > s.tier()) side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.note.tier"), BAD)));
            if (g != null && g.op() == Glyph.Op.VESSEL) side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.keeps", s.vessels().getOrDefault(holder, 0)), MUTED)));
        }
        if (!s.mine()) side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.slate.not_yours"), MUTED)));
        else if (!s.holding()) side.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.slate.need_awl"), MUTED)));
        // The wall over the Stencil's palette, and beside them the slate: the page never needs scrolling.
        List<Widget> wallSide = new ArrayList<>();
        wallSide.add(grid);
        if (s.stencil() != null) wallSide.addAll(stencil(s, edit && picked != null && there == null && !whole, view));
        return new Page(WritPanel.PAGE, Txt.of("panel.relicforge.writ"), Widgets.row(new double[] {3, 2}, Widgets.column(wallSide), Widgets.column(side)));
    }

    /** Most beats the Quill card's pips show; a longer trace is shown to scale. */
    static final int PIPS = 32;
    /** Lines the Trace card shows, ending at the beat stepped to. */
    static final int TRACE_LINES = 3;

    /**
     * The beat stepped to as the preview's cards (p2): the Quill (which beat, pips for the cycle, its flask, tally and
     * note), the Hand (what it holds, its icon), the ink this cycle so far against the whole cycle's, and the Trace (the
     * last few beats).
     */
    static List<Widget> cards(State s, int at) {
        List<Quill.Step> steps = s.trace().steps();
        Quill.Step st = steps.get(at);
        List<Widget> out = new ArrayList<>();
        List<Widget> quill = new ArrayList<>();
        quill.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.beat", at + 1, steps.size(), Txt.of(name(st.op(), st.word()))), LIT)));
        int n = Math.min(PIPS, steps.size());
        quill.add(Widgets.pips(n, (int) Math.ceil((at + 1) * n / (double) steps.size()), LIT));
        if (st.grade() >= 0) quill.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.flask", st.grade(),
                Math.round(st.cool() * 100) + "%"), thread(st.grade(), st.cool(), LIT))));
        if (counts(s)) quill.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.tally", st.tally()), MUTED)));
        if (st.note() != null) quill.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.note." + st.note()), at == s.trace().errorStep() ? BAD : MUTED)));
        out.add(Widgets.card(Txt.of("panel.relicforge.writ.card.quill"), quill));
        Widget hand = Widgets.text(st.hand() == null ? Txt.colored(Txt.of("panel.relicforge.writ.hand_empty"), MUTED) : Txt.lit(st.hand()));
        if (st.item() != null) hand = hand.with("item", st.item());
        double whole = Math.max(steps.get(steps.size() - 1).ink(), 1e-6);
        // The Hand and the Ink side by side, so the page still fits without scrolling.
        out.add(Widgets.row(Widgets.card(Txt.of("panel.relicforge.writ.card.hand"), List.of(hand)),
                Widgets.card(Txt.of("panel.relicforge.writ.card.ink"), List.of(Widgets.gauge(Txt.of("panel.relicforge.writ.ink_of",
                        String.format(java.util.Locale.ROOT, "%.2f", st.ink()), String.format(java.util.Locale.ROOT, "%.2f", whole)), st.ink(), whole, 0x6CB8FF))))
                .with("gap", 4.0));
        List<Widget> trace = new ArrayList<>();
        for (int i = Math.max(0, at - TRACE_LINES + 1); i <= at; i++) {
            Quill.Step t = steps.get(i);
            Map<String, Object> line = Txt.of("panel.relicforge.writ.trace_line", i + 1, Txt.of(name(t.op(), t.word())));
            trace.add(Widgets.text(Txt.colored(line, i == at ? LIT : i == s.trace().errorStep() ? BAD : MUTED)));
        }
        out.add(Widgets.card(Txt.of("panel.relicforge.writ.card.trace"), trace).with("gap", 0.0));
        return out;
    }

    /**
     * The Stencil's palette, {@link #STENCIL_ROWS} rows at a time with More turning on (stamping only into a bare picked
     * cell), its ink, and Refill once it's dry.
     */
    static List<Widget> stencil(State s, boolean stamp, Map<String, String> view) {
        List<Widget> out = new ArrayList<>();
        WritPage.Stencil st = s.stencil();
        Widget ink = Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.stencil_ink", st.ink(), WritStencil.INK), st.ink() > 0 ? MUTED : BAD));
        if (st.ink() <= 0) {
            out.add(Widgets.row(ink, Widgets.button(REFILL, Txt.of("panel.relicforge.writ.stencil_refill"), st.refill())));
            return out;
        }
        List<WritStencil.Entry> p = st.palette();
        int pages = stencilPages(s), page = Math.floorMod(stencilPage(view), Math.max(1, pages));
        if (!stamp || pages <= 1) out.add(ink);
        else out.add(Widgets.row(ink, Widgets.button(STENCIL_MORE, Txt.of("panel.relicforge.writ.stencil_more", page + 1, pages), true)));
        if (!stamp) return out;
        int per = WritStencil.PER_ROW * STENCIL_ROWS;
        for (int i = page * per; i < Math.min(p.size(), (page + 1) * per); i += WritStencil.PER_ROW) {
            List<Map<String, Object>> tiles = new ArrayList<>();
            for (int j = i; j < Math.min(p.size(), i + WritStencil.PER_ROW); j++)
                tiles.add(Map.of("value", p.get(j).word(), "stroke", p.get(j).stroke().encode(), "text", Txt.lit("")));
            // Short rows keep the tiles square-ish.
            while (tiles.size() < WritStencil.PER_ROW) tiles.add(Map.of("value", "", "text", Txt.lit("")));
            out.add(Widgets.strip(STAMP + (i / WritStencil.PER_ROW), tiles, "", 20));
        }
        return out;
    }

    static int stencilPages(State s) {
        int per = WritStencil.PER_ROW * STENCIL_ROWS;
        return s.stencil() == null ? 0 : (s.stencil().palette().size() + per - 1) / per;
    }

    static int stencilPage(Map<String, String> view) {
        try {
            return Integer.parseInt(view.getOrDefault(STENCIL_PAGE, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The writ's state in a line or two: no seal, the first error, or how it ended. */
    static List<Widget> status(State s) {
        List<Widget> out = new ArrayList<>();
        Quill.Trace t = s.trace();
        if (s.seal() == null) {
            out.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.no_seal"), MUTED)));
            return out;
        }
        if (t.steps().isEmpty()) {
            out.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.not_run"), MUTED)));
            return out;
        }
        if (t.error() != null) {
            Quill.Step st = t.steps().get(t.errorStep());
            out.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.writ.error", t.errorStep() + 1, Txt.of(name(st.op(), st.word())),
                    Txt.of("panel.relicforge.writ.note." + t.error())), BAD)));
        }
        Map<String, Object> ended = t.holding() != null ? Txt.of("panel.relicforge.writ.ended_holding", Txt.lit(t.holding()))
                : Txt.of("panel.relicforge.writ.ended." + t.ended());
        out.add(Widgets.text(Txt.colored(ended, MUTED)));
        return out;
    }

    /** What {@code action} does; picking a cell and stepping the trace happen here, in the view. */
    public static Change apply(State s, PanelAction action, Map<String, String> view) {
        boolean edit = s.holding() && s.mine();
        Long picked = picked(s, view);
        switch (action.widget()) {
            case GRID -> {
                Long k = cell(action.value());
                if (k != null && WritGrid.cells(s.wall()).contains(k)) view.put(PICKED, cell(k));
                return null;
            }
            case BACK, NEXT -> {
                int at = step(s, view);
                if (at < 0) return null;
                view.put(STEP, Integer.toString(Math.max(0, Math.min(s.trace().steps().size() - 1, at + (action.widget().equals(BACK) ? -1 : 1)))));
                return null;
            }
            case GREAT -> {
                view.put(WHOLE_FACE, "1".equals(view.get(WHOLE_FACE)) ? "0" : "1");
                return null;
            }
            case STENCIL_MORE -> {
                view.put(STENCIL_PAGE, Integer.toString((stencilPage(view) + 1) % Math.max(1, stencilPages(s))));
                return null;
            }
            case REFILL -> {
                return s.stencil() != null && s.stencil().ink() <= 0 && s.stencil().refill() ? new Change("refill", "") : null;
            }
            case CELL -> {
                boolean retrace = picked != null && picked.equals(s.gutter());
                Long holder = holder(s, picked);
                if (!edit || picked == null || s.shown().containsKey(holder)) return null;
                Stroke st = Stroke.decode(action.value(), WritPanel.LINE_CHARS);
                if (!retrace && (st == null || st.problem() != null)) return new Change("crumble", st == null ? "unknown" : st.problem());
                if (st == null || !Slate.fits(st)) return retrace ? new Change("retrace", picked + "|") : new Change("crumble", "off_slate");
                if (!retrace && "1".equals(view.get(WHOLE_FACE)) && faceFree(s, picked)) return new Change("great", WritJoins.face(picked) + "|" + st.encode());
                return new Change(retrace ? "retrace" : "cut", picked + "|" + st.encode());
            }
            case SCRAPE -> {
                Long holder = holder(s, picked);
                return edit && holder != null && s.shown().containsKey(holder) ? new Change("scrape", Long.toString(holder)) : null;
            }
            default -> {
                // A Stencil palette row: stamp the glyph into the picked cell.
                if (!action.widget().startsWith(STAMP) || s.stencil() == null || s.stencil().ink() <= 0) return null;
                Long holder = holder(s, picked);
                if (!edit || picked == null || s.shown().containsKey(holder) || picked.equals(s.gutter())) return null;
                for (WritStencil.Entry e : s.stencil().palette())
                    if (e.word().equals(action.value())) return new Change("stamp", picked + "|" + e.stroke().encode());
                return null;
            }
        }
    }
}
