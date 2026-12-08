package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.GlyphArt;
import com.jams.relicforge.core.rune.works.GrandLang;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritPage;
import com.jams.relicforge.core.rune.works.Writs;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writs in the writ language (design automation/writ-language), as the Smith's Guide shows them. Every writ drawn is a grid
 * of cells, two to a block face, each glyph in its cartouche as the Writ page draws it, read from the shipped glyphs and
 * run by the real {@link Quill}. {@link #FIRST}: a Crude Crusher's writ cut glyph by glyph, then run beat by beat.
 * {@link #GLYPHS}: every glyph an ordinary frame can read, by tier, the one under the pointer named and told. {@link #RUN}:
 * a Tempered sorter, ore and stone in turn, the quill's beat, note and hand beside it. {@link #MODULES}: any module's own
 * glyphs (seal, deeds, Take, Give), picked with arrows. {@link #GRAND}: a crown calling its folio and coming back.
 */
public final class QuillDemo extends Anim {
    public static final int FIRST = 0, GLYPHS = 1, RUN = 2, MODULES = 3, GRAND = 4, JOINS = 5, COMPOUND = 6, NUMBERS = 7, COUNT = 8, COIL = 9, MEMORY = 10,
            SIGNALS = 11, CONDENSER = 12;
    private static final int CUT = 18, BEAT = 14, HOLD = 60, PER_GLYPH = 50;
    /** The wall's stone, and the cartouche colours of a glyph the frame can't read and of a scratch. */
    private static final int DOT_LIT = 0xFFFFF6E0, DULL = 0xFF8E3A2A, SCRATCH = 0xFF8A8070;

    private final int mode;
    private int kindAt;
    private int originX, originY;
    private final List<int[]> buttons = new ArrayList<>();

    public QuillDemo(int mode) {
        this.mode = mode;
    }

    /** Picks the module the {@link #MODULES} page shows (the preview's way in; a reader clicks the arrows). */
    public QuillDemo showing(String kind) {
        List<ModuleKind> kinds = ModuleKind.ordinary();
        for (int i = 0; i < kinds.size(); i++) if (kinds.get(i).id.equals(kind)) kindAt = i;
        return this;
    }

    @Override
    public boolean click(int x, int y) {
        for (int[] b : buttons) {
            if (x < b[0] || y < b[1] || x >= b[0] + b[2] || y >= b[1] + b[3]) continue;
            kindAt = Math.floorMod(kindAt + (b[4] == 0 ? -1 : 1), ModuleKind.ordinary().size());
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        buttons.clear();
        originX = x;
        originY = y;
        RuneBook rb = WritDemo.runes();
        WritBook wb = WritDemo.writs();
        if (wb.glyphs().isEmpty()) return;
        switch (mode) {
            case FIRST -> first(c, x, y, w, h, partial, rb, wb);
            case GLYPHS -> glyphs(c, x, y, w, h, partial, rb, wb, false);
            case NUMBERS -> glyphs(c, x, y, w, h, partial, rb, wb, true);
            case COUNT -> count(c, x, y, w, h, partial, rb, wb);
            case COIL -> coil(c, x, y, w, h, partial, rb, wb);
            case MEMORY -> memory(c, x, y, w, h, partial, rb, wb);
            case SIGNALS -> signals(c, x, y, w, h, partial, rb, wb);
            case CONDENSER -> grand(c, x, y, w, h, partial, rb, wb, true);
            case RUN -> run(c, x, y, w, h, partial, rb, wb);
            case MODULES -> modules(c, x, y, w, h, rb, wb);
            case JOINS -> joins(c, x, y, w, h, partial, rb, wb);
            case COMPOUND -> compound(c, x, y, w, h, partial, rb, wb);
            default -> grand(c, x, y, w, h, partial, rb, wb, false);
        }
    }

    // --- a first writ, cut then run ---------------------------------------------------------------------------

    /** The Crude Crusher's writ: up from the seal, Take, Deed I, a Right turn, Give, End. Columns and rows from the seal. */
    private static final String[][] FIRST_WRIT = {{"seal", "0", "1"}, {"take", "0", "0"}, {"deed0", "0", "-1"}, {"right", "0", "-2"},
            {"give", "1", "-2"}, {"end", "2", "-2"}};

    private void first(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writ writ = new Writ(ModuleKind.CRUSH, square(3), new WritLattice.Spot(0, 0));
        for (String[] g : FIRST_WRIT) writ.cut(Integer.parseInt(g[1]), Integer.parseInt(g[2]), own(g[0], ModuleKind.CRUSH, rb, wb), rb, wb);
        writ.read(rb, wb);
        Mill mill = new Mill();
        mill.feed("raw_iron", "ore", 8);
        Quill.Trace trace = Quill.run(writ.grid, mill, Glyph.CRUDE, Quill.BEATS[0], null);
        int cutting = FIRST_WRIT.length * CUT, running = trace.steps().size() * BEAT;
        float t = time(partial) % (cutting + running + HOLD);
        int cut = Math.min(FIRST_WRIT.length, (int) (t / CUT));
        float stroke = t < cutting ? (t % CUT) / (CUT * 0.7f) : 1;
        int step = t < cutting ? -1 : Math.min(trace.steps().size() - 1, (int) ((t - cutting) / BEAT));
        int cs = 20, gx = x + 2, gy = y + 2;
        writ.wall(c, gx, gy, cs);
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        if (step >= 0) writ.path(c, gx, gy, cs, trace, step, 0, colour);
        for (int i = 0; i < FIRST_WRIT.length; i++) {
            if (i > cut) break;
            long k = WritGrid.key(Integer.parseInt(FIRST_WRIT[i][1]), Integer.parseInt(FIRST_WRIT[i][2]));
            writ.glyph(c, gx, gy, cs, k, Glyph.CRUDE, colour, i == cut ? Math.min(1, stroke) : 1, i == cut && t < cutting);
        }
        if (step >= 0) writ.quill(c, gx, gy, cs, trace.steps().get(step), time(partial));
        // Beside it: the glyphs in the order cut, the one going in or stepped on bright.
        int lx = gx + cs * 6 + 8, row = (h - 16) / FIRST_WRIT.length;
        Quill.Step at = step >= 0 ? trace.steps().get(step) : null;
        for (int i = 0; i < FIRST_WRIT.length; i++) {
            int ry = y + i * row;
            int col = Integer.parseInt(FIRST_WRIT[i][1]), r = Integer.parseInt(FIRST_WRIT[i][2]);
            boolean on = at != null ? at.col() == col && at.row() == r : i == cut, done = at != null || i < cut;
            if (on) c.fill(lx - 2, ry, x + w - 1, ry + row, 0x30E8C77A);
            c.text("guide.relicforge.quill.first." + (i + 1), lx, ry + 1, on || done ? Draw.TEXT : Draw.MUTED);
            c.text("guide.relicforge.quill.first." + (i + 1) + ".how", lx + 4, ry + 10, Draw.MUTED);
        }
        hand(c, lx, y + h - 13, at, trace, colour);
    }

    /** The hand at a step, and what the step did (the ink spent so far is on the {@link #RUN} page). */
    private static void hand(Canvas c, int x, int y, Quill.Step at, Quill.Trace trace, int colour) {
        if (at == null) return;
        Icon held = Mill.icon(at.hand());
        int tx = x;
        if (held != null) {
            c.iconQuiet(held, x, y, 0.75f);
            tx += 14;
        }
        if (at.note() != null) c.text("panel.relicforge.writ.note." + at.note(), tx, y + 3, 0xFF000000 | colour);
    }

    // --- every glyph, by tier ---------------------------------------------------------------------------------

    /** The glyphs of numbers, memory and signals (their own page): Tally and what it counts, and the glyphs that use a tally. */
    static boolean numbers(WritBook.GlyphDef g) {
        return switch (g.op()) {
            case TALLY, ADD, LESS, OVER, WEIGH, VESSEL, SKIP, STOW, FETCH, RING, BELL -> true;
            case MARK -> Glyph.SOURCES.contains(g.of());
            default -> false;
        };
    }

    /** Every module's own glyphs, first among the Crude ones: its seal, its two deeds, Take and Give (the Crusher's shown). */
    private static final String[][] OWN = {{"seal", "SEAL", "0"}, {"deed0", "DEED", "0"}, {"deed1", "DEED", "1"}, {"take", "TAKE", "0"}, {"give", "GIVE", "0"}};

    private void glyphs(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb, boolean numbers) {
        List<List<WritBook.GlyphDef>> tiers = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (WritBook.GlyphDef g : wb.glyphs().values()) if (g.tier() < Glyph.GRAND && numbers(g) == numbers) tiers.get(g.tier()).add(g);
        List<WritBook.GlyphDef> resonant = tiers.get(Glyph.RESONANT);
        for (WritBook.Mark m : wb.marks().values()) {
            if (!numbers && m.mark().equals("element")) resonant.add(new WritBook.GlyphDef(m.id(), m.shape(), Glyph.Op.MARK, 0, m.of(), Glyph.RESONANT));
        }
        for (List<WritBook.GlyphDef> l : tiers) l.sort(java.util.Comparator.comparing((WritBook.GlyphDef g) -> g.op().ordinal()).thenComparing(WritBook.GlyphDef::arg).thenComparing(WritBook.GlyphDef::id));
        // A module's own glyphs are runes that change from module to module (the Modules page names each's); the Crusher's stand for them.
        if (!numbers) {
            List<WritBook.GlyphDef> own = new ArrayList<>();
            for (String[] o : OWN) {
                String shape = own(o[0], ModuleKind.CRUSH, rb, wb);
                if (shape != null) own.add(new WritBook.GlyphDef(o[0], shape, Glyph.Op.valueOf(o[1]), Integer.parseInt(o[2]), "own", Glyph.CRUDE));
            }
            tiers.get(Glyph.CRUDE).addAll(0, own);
        }
        int cs = 15, per = 9, lx = x + 2;
        List<WritBook.GlyphDef> all = new ArrayList<>();
        List<int[]> spots = new ArrayList<>();
        int ry = y + 1;
        for (int t = 0; t < 3; t++) {
            if (tiers.get(t).isEmpty()) continue;
            c.text("guide.relicforge.quill.tier." + t, lx, ry, Draw.tier(t));
            ry += 9;
            List<WritBook.GlyphDef> l = tiers.get(t);
            for (int i = 0; i < l.size(); i++) {
                all.add(l.get(i));
                spots.add(new int[] {lx + (i % per) * cs, ry + (i / per) * cs});
            }
            ry += ((l.size() + per - 1) / per) * cs + 2;
        }
        // The one under the pointer, else each in turn.
        int shown = all.isEmpty() ? -1 : (int) (time(partial) / PER_GLYPH) % all.size();
        for (int i = 0; i < all.size(); i++) if (c.hovering(spots.get(i)[0], spots.get(i)[1], cs, cs)) shown = i;
        for (int i = 0; i < all.size(); i++) {
            WritBook.GlyphDef g = all.get(i);
            int[] s = spots.get(i);
            if (i == shown) c.fill(s[0], s[1], s[0] + cs, s[1] + cs, 0x40E8C77A);
            cartouche(c, centred(g.shape()), look(g.op()), s[0], s[1], cs, 0xFF000000 | 0xE8C77A);
        }
        if (shown < 0) return;
        WritBook.GlyphDef g = all.get(shown);
        int px = lx + per * cs + 8, pw = x + w - px - 2;
        Draw.box(c, px, y + 1, 40, 40, Draw.STAGE, Draw.EDGE);
        cartouche(c, centred(g.shape()), look(g.op()), px + 2, y + 3, 36, 0xFF000000 | 0xE8C77A);
        boolean own = "own".equals(g.of());
        c.text(own ? "guide.relicforge.quill.role." + (g.id().equals("seal") ? "seal_short" : g.id()) : WritPage.name(g.op(), g.id()), px + 44, y + 4, Draw.TEXT);
        c.text(own ? "guide.relicforge.quill.own" : "guide.relicforge.quill.tier." + g.tier(), px + 44, y + 14, Draw.tier(g.tier()));
        String about = own ? "guide.relicforge.quill.own." + g.id()
                : g.op() == Glyph.Op.MARK && Glyph.SOURCES.contains(g.of()) ? "guide.relicforge.quill.counts." + g.of()
                : "guide.relicforge.quill.op." + g.op().name().toLowerCase(java.util.Locale.ROOT);
        c.paragraph(about, px, y + 46, pw, Draw.MUTED);
    }

    // --- the sorter, run --------------------------------------------------------------------------------------

    /** The doc's Tempered sorter: ore turns right at Is to Deed I, out through Outflow I; stone runs on to Deed II, out II. */
    private static final String[] SORTER = {
            ".  .  E  .  .  .  .  .",
            ".  .  II .  .  .  .  .",
            ".  .  G  .  .  .  .  .",
            ".  .  2  .  .  .  .  .",
            ".  .  o  1  G  I  E  .",
            ".  .  ?  .  .  .  .  .",
            ".  .  T  .  .  .  .  .",
            ".  .  S  .  .  .  .  ."};
    private static final Map<String, String> SORTER_WORDS = Map.of("T", "take", "G", "give", "1", "deed0", "2", "deed1", "?", "is", "o", "ore",
            "I", "num_1", "II", "num_2", "E", "end", "S", "seal");

    private void run(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writ writ = rows(ModuleKind.CRUSH, SORTER, SORTER_WORDS, 2, 6, rb, wb);
        Quill.Trace[] traces = new Quill.Trace[2];
        String[][] feeds = {{"raw_iron", "ore", "8"}, {"cobblestone", "stone", "4"}};
        for (int i = 0; i < 2; i++) {
            Mill mill = new Mill();
            mill.feed(feeds[i][0], feeds[i][1], Integer.parseInt(feeds[i][2]));
            traces[i] = Quill.run(writ.grid, mill, Glyph.TEMPERED, Quill.BEATS[1], null);
        }
        int[] lengths = {traces[0].steps().size() * BEAT + HOLD, traces[1].steps().size() * BEAT + HOLD};
        float t = time(partial) % (lengths[0] + lengths[1]);
        int which = t < lengths[0] ? 0 : 1;
        float in = which == 0 ? t : t - lengths[0];
        Quill.Trace trace = traces[which];
        int step = Math.min(trace.steps().size() - 1, (int) (in / BEAT));
        int cs = 15, gx = x + 2, gy = y + 2;
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        writ.wall(c, gx, gy, cs);
        writ.path(c, gx, gy, cs, trace, step, 0, colour);
        for (long k : writ.cut.keySet()) writ.glyph(c, gx, gy, cs, k, Glyph.TEMPERED, colour, 1, false);
        Quill.Step at = trace.steps().get(step);
        writ.quill(c, gx, gy, cs, at, time(partial));
        // Beside it: what came in, the beat, the glyph stepped on and what it did.
        int lx = gx + cs * 8 + 8;
        c.text("guide.relicforge.quill.feed", lx, y + 4, Draw.MUTED);
        c.iconQuiet(Mill.icon(feeds[which][0] + "|" + feeds[which][2]), lx + c.width("guide.relicforge.quill.feed") + 3, y + 1, 0.75f);
        c.text("guide.relicforge.quill.beat", lx, y + 18, Draw.BRASS_LIGHT, step + 1, Quill.BEATS[1]);
        c.text(at.op() == null ? "glyph.relicforge.blank" : WritPage.name(at.op(), at.word()), lx, y + 30, Draw.TEXT);
        c.text("guide.relicforge.quill.ink", lx, y + 44, Draw.MUTED, String.format("%.2f", at.ink()));
        hand(c, lx, y + 54, at, trace, colour);
        if (in >= trace.steps().size() * BEAT) {
            c.text("panel.relicforge.writ.ended." + trace.ended(), lx, y + 72, Draw.GOOD);
            c.text("guide.relicforge.quill.cycle", lx, y + 82, Draw.MUTED, trace.steps().size(), String.format("%.2f", trace.ink()));
        }
    }

    // --- numbers: a writ that counts what waits ------------------------------------------------------------------

    /**
     * A Tempered Crusher that waits for a batch: it counts the stacks waiting, rings a lamp with the count, and only when more
     * than III wait turns to Take, crush and Give; otherwise it Ends, the stacks left to gather.
     */
    private static final String[] COUNTER = {
            ".  .  .  .  .  .",
            ".  .  .  .  .  .",
            ".  .  E  .  .  .",
            ".  .  III T  1  G",
            ".  .  OV .  .  .",
            ".  .  R  .  .  .",
            ".  .  mw .  .  .",
            ".  .  TL .  .  .",
            ".  .  S  .  .  ."};
    private static final Map<String, String> COUNTER_WORDS = Map.ofEntries(Map.entry("T", "take"), Map.entry("G", "give"), Map.entry("1", "deed0"),
            Map.entry("TL", "tally"), Map.entry("mw", "wait"), Map.entry("R", "ring"), Map.entry("OV", "over"), Map.entry("III", "num_3"),
            Map.entry("E", "end"), Map.entry("S", "seal"));
    /** How many stacks wait each cycle the page plays. */
    private static final int[] WAITING = {2, 5};

    private void count(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writ writ = rows(ModuleKind.CRUSH, COUNTER, COUNTER_WORDS, 2, 8, rb, wb);
        Quill.Trace[] traces = new Quill.Trace[WAITING.length];
        Mill[] mills = new Mill[WAITING.length];
        int total = 0;
        int[] lengths = new int[WAITING.length];
        for (int i = 0; i < WAITING.length; i++) {
            mills[i] = new Mill();
            for (int k = 0; k < WAITING[i]; k++) mills[i].feed("raw_iron", "ore", 8);
            traces[i] = Quill.run(writ.grid, mills[i], Glyph.TEMPERED, Quill.BEATS[1], null);
            lengths[i] = traces[i].steps().size() * BEAT + HOLD;
            total += lengths[i];
        }
        float t = time(partial) % total;
        int which = 0;
        while (t >= lengths[which]) t -= lengths[which++];
        Quill.Trace trace = traces[which];
        int step = Math.min(trace.steps().size() - 1, (int) (t / BEAT));
        int cs = 14, gx = x + 2, gy = y + 2;
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        writ.wall(c, gx, gy, cs);
        writ.path(c, gx, gy, cs, trace, step, 0, colour);
        for (long k : writ.cut.keySet()) writ.glyph(c, gx, gy, cs, k, Glyph.TEMPERED, colour, 1, false);
        Quill.Step at = trace.steps().get(step);
        writ.quill(c, gx, gy, cs, at, time(partial));
        // Beside it: the stacks waiting, the beat and glyph, the tally, and the lamp the Ring lights.
        int lx = gx + cs * 6 + 10;
        c.text("guide.relicforge.quill.waiting", lx, y + 4, Draw.MUTED, WAITING[which]);
        c.text("guide.relicforge.quill.beat", lx, y + 16, Draw.BRASS_LIGHT, step + 1, Quill.BEATS[1]);
        c.text(at.op() == null ? "glyph.relicforge.blank" : WritPage.name(at.op(), at.word()), lx, y + 28, Draw.TEXT);
        c.text("panel.relicforge.writ.tally", lx, y + 40, 0xFFF2C14E, at.tally());
        if (at.note() != null) c.text("panel.relicforge.writ.note." + at.note(), lx, y + 52, 0xFF000000 | colour);
        // The lamp: lit as brightly as the Ring last rang it.
        int lit = 0;
        for (int i = 0; i <= step; i++) if (trace.steps().get(i).op() == Glyph.Op.RING) lit = Math.min(15, trace.steps().get(i).tally());
        int ly = y + 66;
        Draw.box(c, lx, ly, 16, 16, Draw.STAGE, Draw.EDGE);
        int glow = 0x30 + lit * 13;
        c.fill(lx + 2, ly + 2, lx + 14, ly + 14, 0xFF000000 | glow << 16 | (glow * 3 / 4) << 8 | glow / 4);
        c.text("guide.relicforge.quill.lamp", lx + 20, ly + 4, Draw.MUTED, lit);
        if (t >= trace.steps().size() * BEAT) c.text("panel.relicforge.writ.ended." + trace.ended(), lx, ly + 22, Draw.GOOD);
    }

    // --- the world's look, for the offline writ preview --------------------------------------------------------------

    /**
     * One of the book's writs as the world would draw it after a cycle (tools/writ_preview, core.rune.works.WritScene):
     * "sorter" (feed 0 ore, 1 stone), "coil", or "counter" ({@code feed} stacks waiting). {cells, path, colour}, the cells and
     * path encoded as rune.WritService.encodedLang sends them, the seal's block the anchor.
     */
    public static String[] scene(String name, int feed) {
        RuneBook rb = WritDemo.runes();
        WritBook wb = WritDemo.writs();
        Mill mill = new Mill();
        int runs = 1;
        Writ writ = switch (name) {
            case "wheel_coil" -> {
                mill.feed("raw_iron", "ore", 1);
                yield rows(ModuleKind.CRUSH, WHEEL_COIL, COILED_WORDS, 2, 6, rb, wb);
            }
            case "memory" -> {
                runs = Math.max(1, feed);
                yield rows(ModuleKind.CRUSH, THIRD_RUN, THIRD_RUN_WORDS, 2, 6, rb, wb);
            }
            case "signal" -> {
                mill.signal = feed;
                mill.feed("raw_iron", "ore", 8);
                yield rows(ModuleKind.CRUSH, LEVERED, SIGNAL_WORDS, 0, 6, rb, wb);
            }
            case "coil" -> {
                mill.feed("raw_iron", "ore", 1);
                yield rows(ModuleKind.CRUSH, COILED, COILED_WORDS, 2, 8, rb, wb);
            }
            case "counter" -> {
                for (int k = 0; k < feed; k++) mill.feed("raw_iron", "ore", 8);
                yield rows(ModuleKind.CRUSH, COUNTER, COUNTER_WORDS, 2, 8, rb, wb);
            }
            default -> {
                if (feed == 0) mill.feed("raw_iron", "ore", 8);
                else mill.feed("cobblestone", "stone", 4);
                yield rows(ModuleKind.CRUSH, SORTER, SORTER_WORDS, 2, 6, rb, wb);
            }
        };
        int tier = Glyph.TEMPERED;
        Quill.Trace t = Quill.run(writ.grid, mill, tier, Quill.BEATS[1], null);
        for (int i = 1; i < runs; i++) t = Quill.run(writ.grid, mill, tier, Quill.BEATS[1], null);
        Set<Long> went = new java.util.HashSet<>();
        List<String> path = new ArrayList<>();
        for (Quill.Step st : t.steps()) {
            went.add(WritGrid.key(st.col(), st.row()));
            if (st.quill() == 0) path.add(com.jams.relicforge.core.rune.works.WritScene.encode(st.col(), st.row(), st.grade(), st.cool(), st.note(), st.item()));
        }
        Long bad = t.errorStep() >= 0 ? WritGrid.key(t.steps().get(t.errorStep()).col(), t.steps().get(t.errorStep()).row()) : null;
        List<String> cells = new ArrayList<>();
        writ.cut.forEach((k, st) -> {
            Glyph g = writ.glyphs.get(k);
            int mark = g == null ? Writs.DARK : g.tier() > tier || k.equals(bad) ? Writs.CRACKED : went.contains(k) ? Writs.LIT : Writs.DIM;
            cells.add(com.jams.relicforge.core.rune.works.WritScene.encode(WritGrid.col(k), WritGrid.row(k), mark, WritPage.look(g, tier), st));
        });
        return new String[] {String.join("|", cells), String.join(";", path), String.valueOf(FrameGlyphs.colour(ModuleKind.CRUSH))};
    }

    // --- rf803: a machine frame's own first writ, fitted to its wall -----------------------------------------------

    /** The glyphs of {@code kind}'s plainest working writ, after its seal, or null for one that runs on its seal alone. */
    public static List<String> frameRoles(ModuleKind kind) {
        return switch (kind) {
            // A Still's and a Concord's loops run whole on the seal.
            case STILL, CONCORD, GOVERNOR -> null;
            // A Tender's Take finds a fault and Deed I mends it; nothing to give.
            case TENDER -> List.of("take", "deed0", "end");
            // A Ticker works nothing: it reads the redstone at the mark's block and rings it out.
            case TICKER -> List.of("tally", "redstone", "ring", "end");
            default -> List.of("take", "deed0", "give", "end");
        };
    }

    /**
     * {@code kind}'s plainest working writ fitted to {@code wall} (its frame's own, the keystone at spot 0, 0), as the
     * world draws it: the seal in one of the keystone's cells and the glyphs along the shortest path the quill can walk
     * from it, turning with Left and Right where the wall makes it. {@code ran}: after a cycle of the real quill. {cells in
     * the order cut, path, colour}, or null when the kind has no writ of its own or the wall can't hold it.
     */
    public static String[] frame(ModuleKind kind, Set<WritLattice.Spot> wall, int tier, boolean ran) {
        RuneBook rb = WritDemo.runes();
        WritBook wb = WritDemo.writs();
        List<String[]> best = framePlan(kind, wall);
        if (best == null) return null;
        for (String[] g : best) if (own(g[0], kind, rb, wb) == null) return null;
        Writ writ = new Writ(kind, wall, new WritLattice.Spot(0, 0));
        for (String[] g : best) writ.cut(Integer.parseInt(g[1]), Integer.parseInt(g[2]), own(g[0], kind, rb, wb), rb, wb);
        writ.read(rb, wb);
        Quill.Trace t = Quill.Trace.NONE;
        if (ran) {
            // Any machine: something always waits, Deed I always works it, and the page shows no item for it.
            Mill any = new Mill() {
                @Override
                public String[] take(int port) {
                    return new String[] {"stone", "any", "1"};
                }

                @Override
                public String deed(String[] h, int which, Quill.Bend bend) {
                    return null;
                }

                @Override
                public String item(String[] h) {
                    return null;
                }
            };
            any.signal = 15;
            t = Quill.run(writ.grid, any, tier, Quill.BEATS[Math.max(0, Math.min(Quill.BEATS.length - 1, tier))], null);
        }
        Set<Long> went = new java.util.HashSet<>();
        List<String> path = new ArrayList<>();
        for (Quill.Step st : t.steps()) {
            went.add(WritGrid.key(st.col(), st.row()));
            if (st.quill() == 0) path.add(com.jams.relicforge.core.rune.works.WritScene.encode(st.col(), st.row(), st.grade(), st.cool(), st.note(), st.item()));
        }
        Long bad = t.errorStep() >= 0 ? WritGrid.key(t.steps().get(t.errorStep()).col(), t.steps().get(t.errorStep()).row()) : null;
        List<String> out = new ArrayList<>();
        writ.cut.forEach((k, st) -> {
            Glyph g = writ.glyphs.get(k);
            int mark = g == null ? Writs.DARK : g.tier() > tier || k.equals(bad) ? Writs.CRACKED : went.contains(k) ? Writs.LIT : Writs.DIM;
            out.add(com.jams.relicforge.core.rune.works.WritScene.encode(WritGrid.col(k), WritGrid.row(k), mark, WritPage.look(g, tier), st));
        });
        return new String[] {String.join("|", out), String.join(";", path), String.valueOf(FrameGlyphs.colour(kind))};
    }

    /**
     * Where {@link #frame}'s glyphs go on {@code wall}: {role, column, row} each, the seal first, then in the order the
     * quill meets them. The shortest path that holds them all; on a wall with no room for End the writ goes without (the
     * quill running off the wall ends the cycle as well). Null when the kind has no writ or the wall is too small.
     */
    public static List<String[]> framePlan(ModuleKind kind, Set<WritLattice.Spot> wall) {
        List<String> all = frameRoles(kind);
        if (all == null) return null;
        Set<Long> cells = WritGrid.cells(wall);
        for (List<String> roles : List.of(all, all.subList(0, all.size() - 1))) {
            for (int len = roles.size(); len <= roles.size() + 6; len++) {
                for (int[] seal : new int[][] {{0, 1}, {1, 1}, {0, 0}, {1, 0}}) {
                    List<String[]> plan = new ArrayList<>();
                    plan.add(new String[] {"seal", "" + seal[0], "" + seal[1]});
                    Set<Long> used = new java.util.HashSet<>(Set.of(WritGrid.key(seal[0], seal[1])));
                    if (fit(cells, used, seal[0], seal[1], Quill.UP, roles, 0, len, plan)) return plan;
                }
            }
        }
        return null;
    }

    /**
     * Walks the quill on from (c, r) heading {@code dir}, laying {@code roles} from {@code next} on in exactly {@code left}
     * more cells: each cell takes the next glyph, a turn, or nothing. A mark comes straight after its Tally.
     */
    private static boolean fit(Set<Long> cells, Set<Long> used, int c, int r, int dir, List<String> roles, int next, int left, List<String[]> plan) {
        if (next == roles.size()) return left == 0;
        if (left < roles.size() - next) return false;
        int[] dc = {0, 1, 0, -1}, dr = {-1, 0, 1, 0};
        int nc = c + dc[dir], nr = r + dr[dir];
        long k = WritGrid.key(nc, nr);
        if (!cells.contains(k) || !used.add(k)) return false;
        plan.add(new String[] {roles.get(next), "" + nc, "" + nr});
        if (fit(cells, used, nc, nr, dir, roles, next + 1, left - 1, plan)) return true;
        plan.remove(plan.size() - 1);
        boolean marked = next > 0 && roles.get(next - 1).equals("tally");
        if (!marked) {
            for (int turn : new int[] {1, 3}) {
                plan.add(new String[] {turn == 1 ? "right" : "left", "" + nc, "" + nr});
                if (fit(cells, used, nc, nr, (dir + turn) % 4, roles, next, left - 1, plan)) return true;
                plan.remove(plan.size() - 1);
            }
            if (fit(cells, used, nc, nr, dir, roles, next, left - 1, plan)) return true;
        }
        used.remove(k);
        return false;
    }

    // --- rf801: the Ponder scenes' writs for condensing, memory and signals, laid out to fit a 7-wide wheel -------------

    /**
     * {@link #COILED}'s coil on a wheel: Draw, three blank cells and the first Press, then three right turns round and
     * across its own path to the second, Rich; left and down through Take, Deed III and Give to End.
     */
    private static final String[] WHEEL_COIL = {
            ".  .  >  .  >",
            ".  .  PR .  .",
            "<  PR .  .  >",
            "T  .  .  .  .",
            "3D .  .  .  .",
            "G  .  DR .  .",
            "E  .  S  .  ."};

    /**
     * A writ that rings on its third run. Up from the seal: the Vessel trades its kept count into the tally, Add I, Over II.
     * Over: right to Ring, round and back across the Vessel from the right. Not over: round the left and back across it
     * from the left. Either way the Vessel keeps the new count, and the quill runs on to the far corner, which turns it
     * down to an End.
     */
    private static final String[] THIRD_RUN = {
            "<  .  <  .  .",
            ".  .  II R  >",
            ".  .  OV .  .",
            ".  .  I  .  .",
            ".  .  AD .  .",
            "<  .  VS .  >",
            "E  .  S  .  E"};
    private static final Map<String, String> THIRD_RUN_WORDS = Map.ofEntries(Map.entry(">", "right"), Map.entry("<", "left"),
            Map.entry("VS", "vessel"), Map.entry("AD", "add"), Map.entry("I", "num_1"), Map.entry("II", "num_2"), Map.entry("OV", "over"),
            Map.entry("R", "ring"), Map.entry("E", "end"), Map.entry("S", "seal"));

    /**
     * A writ that works only while its top block is powered: Tally the Signal mark (cut on the wheel's top block), Right,
     * and Over (more than none) turns down through Take, Deed I, Give and End. With no signal the quill runs on to End.
     */
    private static final String[] LEVERED = {
            ">  OV E",
            "ms T  .",
            "TL 1  .",
            ".  G  .",
            ".  E  .",
            ".  .  .",
            "S  .  ."};

    /** rf791: the glyph a Crude wheel's first writ gets wrong in the Ponder scene (a Tempered verb), and a stroke that's no glyph. */
    public static final String WRONG = "hush", STRAY = "qwqw";

    /**
     * rf791 (Runic Awling in Ponder: a first machine): the Crude Crusher's first writ ({@link #FIRST}'s) as the world draws
     * it, for compat.PonderScenes. {@code wrong}: Deed I cut as a Tempered glyph the frame can't read and a scratch beside
     * it. {@code ran}: as it reads after a cycle with ore waiting, run by the real {@link Quill}; otherwise as just cut. {cells,
     * path, colour}, the cells in the order they're cut and encoded as rune.WritService.encodedLang sends them, the keystone
     * the anchor.
     */
    public static String[] machine(boolean wrong, boolean ran) {
        RuneBook rb = WritDemo.runes();
        WritBook wb = WritDemo.writs();
        Writ writ = new Writ(ModuleKind.CRUSH, square(3), new WritLattice.Spot(0, 0));
        for (String[] g : FIRST_WRIT) {
            String shape = wrong && g[0].equals("deed0") ? wb.shape(WRONG, rb) : own(g[0], ModuleKind.CRUSH, rb, wb);
            writ.cut(Integer.parseInt(g[1]), Integer.parseInt(g[2]), shape, rb, wb);
        }
        if (wrong) writ.cut(1, 0, STRAY, rb, wb);
        writ.read(rb, wb);
        int tier = Glyph.CRUDE;
        Quill.Trace t = Quill.Trace.NONE;
        if (ran) {
            Mill mill = new Mill();
            mill.feed("raw_iron", "ore", 8);
            t = Quill.run(writ.grid, mill, tier, Quill.BEATS[0], null);
        }
        java.util.Set<Long> went = new java.util.HashSet<>();
        List<String> path = new ArrayList<>();
        for (Quill.Step st : t.steps()) {
            went.add(WritGrid.key(st.col(), st.row()));
            // The mill's grit is drawn as iron on the page; in the world the bead carries the grit itself.
            String item = "minecraft:iron_ingot".equals(st.item()) ? "relicforge:grit" : st.item();
            if (st.quill() == 0) path.add(com.jams.relicforge.core.rune.works.WritScene.encode(st.col(), st.row(), st.grade(), st.cool(), st.note(), item));
        }
        Long bad = t.errorStep() >= 0 ? WritGrid.key(t.steps().get(t.errorStep()).col(), t.steps().get(t.errorStep()).row()) : null;
        List<String> cells = new ArrayList<>();
        writ.cut.forEach((k, st) -> {
            Glyph g = writ.glyphs.get(k);
            int mark = g == null ? Writs.DARK : g.tier() > tier || k.equals(bad) ? Writs.CRACKED : went.contains(k) ? Writs.LIT : Writs.DIM;
            cells.add(com.jams.relicforge.core.rune.works.WritScene.encode(WritGrid.col(k), WritGrid.row(k), mark, WritPage.look(g, tier), st));
        });
        return new String[] {String.join("|", cells), String.join(";", path), String.valueOf(FrameGlyphs.colour(ModuleKind.CRUSH))};
    }

    // --- condensing: a coil before the deed --------------------------------------------------------------------

    /**
     * A Tempered Crusher that condenses before it works: Draw fills a flask, three blank cells cool it for the first Press,
     * then a loop that spirals (three right turns) and crosses its own path (a knot) cools it for the second, Rich; Take,
     * Deed III (which only a Rich flask opens) and Give, the flask paying for the deed.
     */
    private static final String[] COILED = {
            ".  .  .  .  .",
            ".  .  >  .  >",
            "<  PR .  .  >",
            "T  .  PR .  .",
            "3D .  .  .  .",
            "G  .  .  .  .",
            "E  .  .  .  .",
            ".  .  DR .  .",
            ".  .  S  .  ."};
    private static final Map<String, String> COILED_WORDS = Map.ofEntries(Map.entry("T", "take"), Map.entry("G", "give"),
            Map.entry(">", "right"), Map.entry("<", "left"), Map.entry("PR", "condense"), Map.entry("DR", "draw"), Map.entry("3D", "third"),
            Map.entry("E", "end"), Map.entry("S", "seal"));

    private void coil(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writ writ = rows(ModuleKind.CRUSH, COILED, COILED_WORDS, 2, 8, rb, wb);
        Mill mill = new Mill();
        mill.feed("raw_iron", "ore", 1);
        Quill.Trace trace = Quill.run(writ.grid, mill, Glyph.TEMPERED, Quill.BEATS[1], null);
        if (trace.steps().isEmpty()) return;
        float t = time(partial) % (trace.steps().size() * BEAT + HOLD);
        int step = Math.min(trace.steps().size() - 1, (int) (t / BEAT));
        int cs = 14, gx = x + 2, gy = y + 2;
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        writ.wall(c, gx, gy, cs);
        writ.path(c, gx, gy, cs, trace, step, 0, colour);
        for (long k : writ.cut.keySet()) writ.glyph(c, gx, gy, cs, k, Glyph.TEMPERED, colour, 1, false);
        Quill.Step at = trace.steps().get(step);
        writ.quill(c, gx, gy, cs, at, time(partial));
        // Beside it: the beat and glyph, the flask's grade and a gauge of its cooling in the thread's colour, the note.
        int lx = gx + cs * 5 + 10;
        c.text("guide.relicforge.quill.beat", lx, y + 4, Draw.BRASS_LIGHT, step + 1, Quill.BEATS[1]);
        c.text(at.op() == null ? "glyph.relicforge.blank" : WritPage.name(at.op(), at.word()), lx, y + 16, Draw.TEXT);
        int tone = 0xFF000000 | WritPage.thread(at.grade(), at.cool(), colour);
        if (at.grade() >= 0) {
            c.text("guide.relicforge.quill.flask", lx, y + 30, tone, at.grade());
            int gw = Math.max(20, x + w - lx - 4);
            Draw.box(c, lx, y + 42, gw, 6, Draw.STAGE, Draw.EDGE);
            c.fill(lx + 1, y + 43, lx + 1 + (int) Math.round((gw - 2) * at.cool()), y + 47, tone);
        } else {
            c.text("guide.relicforge.quill.no_flask", lx, y + 30, Draw.MUTED);
        }
        hand(c, lx, y + 54, at, trace, colour);
        if (t >= trace.steps().size() * BEAT) c.text("panel.relicforge.writ.ended." + trace.ended(), lx, y + 72, Draw.GOOD);
    }

    // --- memory: a Vessel keeps count ---------------------------------------------------------------------------

    /**
     * A writ that counts its own cycles by fours: Right, the Vessel trades its kept count into the tally, Add IV, round two Lefts,
     * Ring lights the lamp with the count, Left again and back across the Vessel, which keeps the new count; End.
     */
    private static final String[] COUNTING = {
            ".  <  .  R  <",
            ">  VS AD IV <",
            "S  E  .  .  ."};
    private static final Map<String, String> COUNTING_WORDS = Map.ofEntries(Map.entry(">", "right"), Map.entry("<", "left"),
            Map.entry("VS", "vessel"), Map.entry("AD", "add"), Map.entry("IV", "num_4"), Map.entry("R", "ring"), Map.entry("E", "end"),
            Map.entry("S", "seal"));
    /** Cycles the page plays before it starts over. */
    private static final int CYCLES = 4;

    private void memory(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writ writ = rows(ModuleKind.CRUSH, COUNTING, COUNTING_WORDS, 0, 2, rb, wb);
        Mill mill = new Mill();
        Quill.Trace[] traces = new Quill.Trace[CYCLES];
        int total = 0;
        for (int i = 0; i < CYCLES; i++) {
            traces[i] = Quill.run(writ.grid, mill, Glyph.TEMPERED, Quill.BEATS[1], null);
            total += traces[i].steps().size() * BEAT + HOLD / 2;
        }
        float t = time(partial) % total;
        int which = 0;
        while (t >= traces[which].steps().size() * BEAT + HOLD / 2) t -= traces[which++].steps().size() * BEAT + HOLD / 2;
        Quill.Trace trace = traces[which];
        int step = Math.min(trace.steps().size() - 1, (int) (t / BEAT));
        int cs = 16, gx = x + 2, gy = y + 20;
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        writ.wall(c, gx, gy, cs);
        writ.path(c, gx, gy, cs, trace, step, 0, colour);
        for (long k : writ.cut.keySet()) writ.glyph(c, gx, gy, cs, k, Glyph.TEMPERED, colour, 1, false);
        Quill.Step at = trace.steps().get(step);
        writ.quill(c, gx, gy, cs, at, time(partial));
        // What the Vessel keeps as the quill goes: last cycle's count, nothing while the tally holds it, then the new count.
        int swaps = 0, lit = 4 * which;
        for (int i = 0; i <= step; i++) {
            Quill.Step s = trace.steps().get(i);
            if (s.op() == Glyph.Op.VESSEL) swaps++;
            if (s.op() == Glyph.Op.RING) lit = s.tally();
        }
        int keeps = 4 * (swaps == 0 ? which : swaps == 1 ? 0 : which + 1);
        int lx = gx + writ.width() * cs + 12;
        c.text("guide.relicforge.quill.cycle_n", x + 2, y + 4, Draw.BRASS_LIGHT, which + 1);
        c.text("guide.relicforge.quill.beat", lx, y + 4, Draw.BRASS_LIGHT, step + 1, Quill.BEATS[1]);
        c.text(at.op() == null ? "glyph.relicforge.blank" : WritPage.name(at.op(), at.word()), lx, y + 16, Draw.TEXT);
        c.text("panel.relicforge.writ.tally", lx, y + 30, 0xFFF2C14E, at.tally());
        c.text("panel.relicforge.writ.keeps", lx, y + 42, Draw.MUTED, keeps);
        lamp(c, lx, y + 58, Math.min(15, lit));
    }

    /** A lamp lit as brightly as a Ring last rang it (0 to 15), with its number. */
    private static void lamp(Canvas c, int lx, int ly, int lit) {
        Draw.box(c, lx, ly, 16, 16, Draw.STAGE, Draw.EDGE);
        int glow = 0x30 + lit * 13;
        c.fill(lx + 2, ly + 2, lx + 14, ly + 14, 0xFF000000 | glow << 16 | (glow * 3 / 4) << 8 | glow / 4);
        c.text("guide.relicforge.quill.lamp", lx + 20, ly + 4, Draw.MUTED, lit);
    }

    // --- signals: a lever, a bell, a second writ ----------------------------------------------------------------

    /** The lever's writ: Tally the Signal mark (the redstone at its block), then Bell I rings it to the network. */
    private static final String[] LEVER = {"I", "B", "ms", "TL", "S"};
    /** The crusher's: Tally Bell I; Over (more than none) turns to Take, crush and Give, else it Ends. */
    private static final String[] HEARING = {
            "E  .  .  .",
            "OV T  1  G",
            "I  .  .  .",
            "B  .  .  .",
            "TL .  .  .",
            "S  .  .  ."};
    private static final Map<String, String> SIGNAL_WORDS = Map.ofEntries(Map.entry("I", "num_1"), Map.entry("B", "bell"), Map.entry("ms", "redstone"),
            Map.entry("TL", "tally"), Map.entry("S", "seal"), Map.entry("E", "end"), Map.entry("OV", "over"), Map.entry("T", "take"),
            Map.entry("1", "deed0"), Map.entry("G", "give"), Map.entry(">", "right"));
    /** The lever off, then on. */
    private static final int[] LEVERS = {0, 15};

    private void signals(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writ lever = rows(ModuleKind.CRUSH, LEVER, SIGNAL_WORDS, 0, 4, rb, wb);
        Writ crusher = rows(ModuleKind.CRUSH, HEARING, SIGNAL_WORDS, 0, 5, rb, wb);
        // Each phase: the lever's writ runs, then the crusher's hears its bell.
        Quill.Trace[][] runs = new Quill.Trace[LEVERS.length][2];
        int[] lengths = new int[LEVERS.length];
        int total = 0;
        for (int i = 0; i < LEVERS.length; i++) {
            Mill a = new Mill(), b = new Mill();
            a.signal = LEVERS[i];
            b.bells = a.bells;
            b.feed("raw_iron", "ore", 4);
            runs[i][0] = Quill.run(lever.grid, a, Glyph.RESONANT, Quill.BEATS[2], null);
            runs[i][1] = Quill.run(crusher.grid, b, Glyph.RESONANT, Quill.BEATS[2], null);
            lengths[i] = (runs[i][0].steps().size() + runs[i][1].steps().size()) * BEAT + HOLD;
            total += lengths[i];
        }
        float t = time(partial) % total;
        int which = 0;
        while (t >= lengths[which]) t -= lengths[which++];
        int beat = (int) (t / BEAT), first = runs[which][0].steps().size();
        boolean second = beat >= first;
        Quill.Trace trace = runs[which][second ? 1 : 0];
        int step = Math.min(trace.steps().size() - 1, second ? beat - first : beat);
        int cs = 12, colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        int ax = x + 2, ay = y + 22, bx = ax + lever.width() * cs + 14, by = y + 22;
        // The lever beside the first writ's wall.
        boolean on = LEVERS[which] > 0;
        Draw.box(c, ax, y + 2, 16, 14, Draw.STAGE, Draw.EDGE);
        c.fill(ax + 7, y + 5, ax + 9, y + 13, on ? 0xFFE04A3A : 0xFF6A4A3A);
        c.text(on ? "guide.relicforge.quill.lever_on" : "guide.relicforge.quill.lever_off", ax + 20, y + 5, on ? Draw.BRASS_LIGHT : Draw.MUTED);
        lever.wall(c, ax, ay, cs);
        crusher.wall(c, bx, by, cs);
        if (!second) lever.path(c, ax, ay, cs, trace, step, 0, colour);
        else {
            lever.path(c, ax, ay, cs, runs[which][0], runs[which][0].steps().size() - 1, 0, colour);
            crusher.path(c, bx, by, cs, trace, step, 0, colour);
        }
        for (long k : lever.cut.keySet()) lever.glyph(c, ax, ay, cs, k, Glyph.RESONANT, colour, 1, false);
        for (long k : crusher.cut.keySet()) crusher.glyph(c, bx, by, cs, k, Glyph.RESONANT, colour, 1, false);
        Quill.Step at = trace.steps().get(step);
        (second ? crusher : lever).quill(c, second ? bx : ax, second ? by : ay, cs, at, time(partial));
        // Bell I as the lever's writ has rung it so far.
        int bell = 0;
        Quill.Trace rang = runs[which][0];
        for (int i = 0; i <= (second ? rang.steps().size() - 1 : step); i++) if (rang.steps().get(i).op() == Glyph.Op.BELL) bell = rang.steps().get(i).tally();
        int lx = bx + crusher.width() * cs + 10;
        c.text("guide.relicforge.quill.beat", lx, y + 4, Draw.BRASS_LIGHT, step + 1, Quill.BEATS[2]);
        c.text(at.op() == null ? "glyph.relicforge.blank" : WritPage.name(at.op(), at.word()), lx, y + 16, Draw.TEXT);
        c.text("panel.relicforge.writ.tally", lx, y + 28, 0xFFF2C14E, at.tally());
        c.text("guide.relicforge.quill.bell", lx, y + 40, Draw.MUTED, bell);
        hand(c, lx, y + 52, at, trace, colour);
    }

    // --- ligatures and great glyphs ---------------------------------------------------------------------------

    /**
     * Left: a Crusher's Take run on into its Deed I, drawn as one stroke over the cell edge (a ligature, one beat). Right:
     * Deed I drawn across a whole block face (a great glyph). Each is drawn stroke by stroke, then held.
     */
    private void joins(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        int colour = 0xFF000000 | FrameGlyphs.colour(ModuleKind.CRUSH);
        String take = own("take", ModuleKind.CRUSH, rb, wb), deed = own("deed0", ModuleKind.CRUSH, rb, wb);
        if (take == null || deed == null) return;
        float t = time(partial) % (CUT * 4 + HOLD * 2);
        float first = Math.min(1, t / (CUT * 1.4f)), second = Math.max(0, Math.min(1, (t - CUT * 1.4f) / (CUT * 1.4f)));
        float big = Math.max(0, Math.min(1, (t - CUT * 2.8f) / (CUT * 1.2f)));
        int cs = 30, lx = x + 4, ly = y + 6;
        Draw.box(c, lx - 2, ly - 2, cs * 2 + 4, cs + 4, Draw.STAGE, Draw.EDGE);
        int[] tip = cartouche(c, centred(take), 'v', lx, ly, cs, colour, first);
        if (second > 0) {
            Stroke b = centred(deed);
            int[] from = cartouche(c, b, 'v', lx + cs, ly, cs, colour, second);
            double[] fit = WritPage.fit(b, GlyphArt.INSET_FIT), start = at(b.points().get(0), fit, lx + cs, ly, cs);
            // The awl never lifts: the groove runs on over the edge, one cartouche round both.
            List<GlyphArt.Prim> run = new ArrayList<>();
            double gw = Math.max(0.8, cs * 0.042);
            if (tip != null && from != null) {
                run.add(new GlyphArt.Line(tip[0], tip[1], start[0], start[1], gw * 3, (colour & 0xFFFFFF) | 0x38000000));
                run.add(new GlyphArt.Line(tip[0], tip[1], start[0], start[1], gw, colour));
            }
            // One rounded frame round the pair.
            int edge = (colour & 0xFFFFFF) | 0x70000000;
            double x0 = lx + 2.5, y0 = ly + 2.5, x1 = lx + cs * 2 - 2.5, y1 = ly + cs - 2.5;
            run.add(new GlyphArt.Line(x0, y0, x1, y0, 1, edge));
            run.add(new GlyphArt.Line(x1, y0, x1, y1, 1, edge));
            run.add(new GlyphArt.Line(x1, y1, x0, y1, 1, edge));
            run.add(new GlyphArt.Line(x0, y1, x0, y0, 1, edge));
            c.shapes(run);
        }
        c.text("guide.relicforge.quill.ligature", lx, ly + cs + 6, first >= 1 && second >= 1 ? Draw.TEXT : Draw.MUTED);
        c.text("guide.relicforge.quill.one_beat", lx, ly + cs + 16, Draw.MUTED);
        int gx = x + w / 2 + 8, gy = y + 6;
        Draw.box(c, gx - 2, gy - 2, cs * 2 + 4, cs * 2 + 4, Draw.STAGE, Draw.EDGE);
        if (big > 0) cartouche(c, centred(deed), 'v', gx, gy, cs * 2, colour, big);
        c.text("guide.relicforge.quill.great", gx, gy + cs * 2 + 6, big >= 1 ? Draw.TEXT : Draw.MUTED);
        c.text("guide.relicforge.quill.whole_hand", gx, gy + cs * 2 + 16, Draw.MUTED);
    }

    // --- a compound wall --------------------------------------------------------------------------------------

    /** A Crusher and a Kiln side by side, one writ across both: Take, a Right turn, Struck, the Kiln's own deed, Give. */
    private static final String[][] COMPOUND_WRIT = {{"seal", "crush", "0", "2"}, {"take", "crush", "0", "1"}, {"right", "crush", "0", "0"},
            {"deed0", "crush", "1", "0"}, {"deed0", "kiln", "2", "0"}, {"give", "crush", "3", "0"}};

    private void compound(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        int cs = 26, gx = x + (w - cs * 4) / 2 + 20, gy = y + 4;
        ModuleKind[] kinds = {ModuleKind.CRUSH, ModuleKind.KILN};
        for (int b = 0; b < 2; b++) {
            int bx = gx + b * cs * 2;
            Draw.box(c, bx, gy, cs * 2, cs * 3, Draw.STAGE, 0xFF000000 | FrameGlyphs.colour(kinds[b]));
            // Each frame named beside it.
            String name = "works.relicforge.module." + kinds[b].id;
            c.text(name, b == 0 ? bx - 6 - c.width(name) : bx + cs * 2 + 6, gy + cs, 0xFF000000 | FrameGlyphs.colour(kinds[b]));
        }
        int at = (int) (time(partial) / BEAT) % (COMPOUND_WRIT.length + 3);
        for (int i = 0; i < COMPOUND_WRIT.length; i++) {
            String[] g = COMPOUND_WRIT[i];
            ModuleKind kind = ModuleKind.byId(g[1]);
            String shape = own(g[0], kind, rb, wb);
            if (shape == null) continue;
            int cx = gx + Integer.parseInt(g[2]) * cs, cy = gy + Integer.parseInt(g[3]) * cs;
            if (i == at) c.shapes(List.of(new GlyphArt.Disc(cx + cs / 2.0, cy + cs / 2.0, cs * 0.56, 0x30F2C14E)));
            int colour = 0xFF000000 | FrameGlyphs.colour(kind);
            cartouche(c, centred(shape), i == 0 ? 's' : 'v', cx, cy, cs, i == at ? DOT_LIT : colour);
        }
        Draw.centred(c, "guide.relicforge.quill.compound", x + w / 2, gy + cs * 3 + 6, Draw.MUTED);
    }

    // --- a module's own glyphs --------------------------------------------------------------------------------

    private void modules(Canvas c, int x, int y, int w, int h, RuneBook rb, WritBook wb) {
        List<ModuleKind> kinds = ModuleKind.ordinary();
        ModuleKind kind = kinds.get(Math.floorMod(kindAt, kinds.size()));
        int colour = 0xFF000000 | FrameGlyphs.colour(kind);
        int pw = 120;
        picker(c, x + 2, y + 1, pw, "works.relicforge.module." + kind.id);
        // Its seal large, under the picker.
        String seal = own("seal", kind, rb, wb);
        Draw.box(c, x + 2 + (pw - 64) / 2, y + 18, 64, 64, Draw.STAGE, Draw.EDGE);
        if (seal != null) cartouche(c, centred(seal), 's', x + 4 + (pw - 64) / 2, y + 20, 60, colour);
        Draw.centred(c, "guide.relicforge.quill.role.seal", x + 2 + pw / 2, y + 86, Draw.MUTED);
        // Beside it: its deeds, Take and Give, each named.
        String[] roles = {"deed0", "deed1", "take", "give"};
        int lx = x + pw + 10, row = 26;
        for (int i = 0; i < roles.length; i++) {
            int ry = y + 2 + i * row;
            String shape = own(roles[i], kind, rb, wb);
            Draw.box(c, lx, ry, 22, 22, Draw.STAGE, Draw.EDGE);
            if (shape != null) cartouche(c, centred(shape), 'v', lx + 1, ry + 1, 20, colour);
            c.text("guide.relicforge.quill.role." + roles[i], lx + 26, ry + 2, Draw.TEXT);
            c.text(shape == null ? "guide.relicforge.quill.role.none" : "rune.relicforge.name." + word(roles[i], kind, wb), lx + 26, ry + 12, shape == null ? Draw.MUTED : colour);
        }
    }

    private void picker(Canvas c, int x, int y, int w, String key) {
        int bw = 11;
        arrow(c, x + 1, y + 1, bw, "=<", 0);
        arrow(c, x + w - bw - 1, y + 1, bw, "=>", 1);
        Draw.centred(c, key, x + w / 2, y + 3, Draw.TEXT);
    }

    private void arrow(Canvas c, int x, int y, int bw, String label, int what) {
        boolean over = c.hovering(x, y, bw, 11);
        Draw.box(c, x, y, bw, 11, over ? Draw.INSET : Draw.CARD, over ? Draw.BRASS_LIGHT : Draw.EDGE);
        Draw.centred(c, label, x + bw / 2 + 1, y + 2, over ? Draw.BRASS_LIGHT : Draw.BRASS);
        buttons.add(new int[] {x - originX, y - originY, bw, 11, what});
    }

    // --- a grand writ: the crown calls its folio --------------------------------------------------------------

    /**
     * Folio I as a condenser: Draw, three cells to cool, Press; a loop that spirals and knots back over its own path,
     * Press again (Rich); Left, and Feed hands the flask to the work; its word, and off the wall's foot.
     */
    private static final String[] CONDENSING = {
            ".  .  >  .  >",
            "<  PR .  .  >",
            "FD .  PR .  .",
            "W  .  .  .  .",
            ".  .  .  .  .",
            ".  .  .  .  .",
            ".  .  DR .  .",
            ".  .  I  .  .",
            ".  .  F  .  ."};

    private void grand(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb, boolean condense) {
        ModuleKind kind = ModuleKind.GATEHOUSE;
        WritBook.Grand g = wb.grand(kind);
        if (g == null || g.folios().isEmpty()) return;
        List<String> sign = new ArrayList<>();
        for (String m : List.of("el_fire", "rank_rare")) if (wb.shape(m, rb) != null) sign.add(m);
        List<String> crownWords = g.crown().stream().filter(s -> wb.shape(s, rb) != null).limit(2).toList();
        List<String> folioWords = g.folios().get(0).stream().filter(s -> wb.shape(s, rb) != null).limit(condense ? 1 : 3).toList();
        // The crown: a column up from the seal, its countersign, its words, a Call to folio I, End.
        List<String> crownCol = new ArrayList<>(List.of("seal"));
        crownCol.addAll(sign);
        crownCol.addAll(crownWords);
        crownCol.addAll(List.of("call", "num_1", "end"));
        Writ crown = new Writ(kind, wallOf(2, (crownCol.size() + 1) / 2), new WritLattice.Spot(0, 0));
        for (int i = 0; i < crownCol.size(); i++) crown.cut(0, 1 - i, own(crownCol.get(i), kind, rb, wb), rb, wb);
        crown.read(rb, wb);
        // Folio I: its numeral over its Folio glyph, a Draw, then its words up the column, round a Right turn, a Feed
        // to hand the work its flask, and off the edge. As a condenser, the coil above.
        Writ folio = condense ? rows(kind, CONDENSING, Map.ofEntries(Map.entry(">", "right"), Map.entry("<", "left"), Map.entry("PR", "condense"),
                Map.entry("DR", "draw"), Map.entry("FD", "feed"), Map.entry("I", "num_1"), Map.entry("F", "folio"), Map.entry("W", folioWords.get(0))),
                2, 8, rb, wb, true) : new Writ(kind, wallOf(2, 3), null);
        if (!condense) {
        folio.cut(0, 1, own("folio", kind, rb, wb), rb, wb);
        folio.cut(0, 0, own("num_1", kind, rb, wb), rb, wb);
        folio.cut(0, -1, own("draw", kind, rb, wb), rb, wb);
        int[][] fspots = {{0, -2}, {0, -3}, {1, -4}};
        for (int i = 0; i < folioWords.size(); i++) folio.cut(fspots[i][0], fspots[i][1], own(folioWords.get(i), kind, rb, wb), rb, wb);
        folio.cut(0, -4, own("right", kind, rb, wb), rb, wb);
        folio.cut(2, -4, own("feed", kind, rb, wb), rb, wb);
        folio.readFolio(rb, wb);
        }
        Map<Integer, WritGrid> folios = Map.of(1, folio.grid);
        Quill.Trace trace = Quill.run(crown.grid, folios, GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
        float t = time(partial) % (trace.steps().size() * BEAT + HOLD * 2);
        int step = Math.min(trace.steps().size() - 1, (int) (t / BEAT));
        Quill.Step at = trace.steps().get(step);
        int cs = condense ? 10 : 12, colour = FrameGlyphs.colour(kind);
        int cx = x + 4, cy = y + 10;
        int fx = cx + crown.width() * cs + 18, fy = cy + Math.max(0, crown.height() - folio.height()) * cs;
        Draw.centred(c, "guide.relicforge.writ.crown", cx + crown.width() * cs / 2, y, at.writ() == 0 ? Draw.BRASS_LIGHT : Draw.MUTED);
        Draw.centred(c, "guide.relicforge.quill.folio", fx + folio.width() * cs / 2, fy - 10, at.writ() == 1 ? Draw.BRASS_LIGHT : Draw.MUTED, "I");
        crown.wall(c, cx, cy, cs);
        folio.wall(c, fx, fy, cs);
        crown.path(c, cx, cy, cs, trace, step, 0, colour);
        folio.path(c, fx, fy, cs, trace, step, 1, colour);
        for (long k : crown.cut.keySet()) crown.glyph(c, cx, cy, cs, k, Glyph.GRAND, colour, 1, false);
        for (long k : folio.cut.keySet()) folio.glyph(c, fx, fy, cs, k, Glyph.GRAND, colour, 1, false);
        if (at.writ() == 0) crown.quill(c, cx, cy, cs, at, time(partial));
        else folio.quill(c, fx, fy, cs, at, time(partial));
        // Beside them: the beat, the glyph, what it did, then the verdict once the run is done.
        int lx = fx + folio.width() * cs + 10;
        c.text("guide.relicforge.quill.beat", lx, y + 2, Draw.BRASS_LIGHT, step + 1, GrandLang.BEATS);
        c.text(at.op() == null ? "glyph.relicforge.blank" : WritPage.name(at.op(), at.word()), lx, y + 14, Draw.TEXT);
        if (at.note() != null) c.text("panel.relicforge.writ.note." + at.note(), lx, y + 24, 0xFF000000 | colour);
        if (condense && at.grade() >= 0)
            c.text("guide.relicforge.quill.flask", lx, y + 36, 0xFF000000 | WritPage.thread(at.grade(), at.cool(), colour), at.grade());
        if (t >= trace.steps().size() * BEAT) {
            List<List<String>> wanted = List.of(crownWords, folioWords);
            GrandLang.Verdict v = GrandLang.check(trace, folios, sign, wanted, Set.of());
            c.paragraph(v.whole() ? "panel.relicforge.writ.grand.whole" : "guide.relicforge.quill.grand_short", lx, y + 50, x + w - lx - 2, v.whole() ? Draw.GOOD : Draw.BAD);
            if (condense && v.whole()) {
                double grade = GrandLang.grade(trace, folios, 1);
                c.text("guide.relicforge.quill.fed", lx, y + 76, 0xFF000000 | WritPage.thread((int) grade, 1, colour), (int) grade);
                c.text("guide.relicforge.quill.upkeep", lx, y + 88, Draw.TEXT, Math.round(100 * com.jams.relicforge.core.rune.works.GrandRules.fed(grade)) + "%");
            }
        }
        c.text("guide.relicforge.quill.countersign", lx, y + h - 20, Draw.MUTED);
        int sx = lx;
        for (String s : sign) {
            cartouche(c, centred(wb.shape(s, rb)), 'm', sx, y + h - 11, 10, 0xFF000000 | colour);
            sx += 12;
        }
    }

    // --- a writ on a wall --------------------------------------------------------------------------------------

    /** A wall, the strokes cut on its cells, and the grid they read as. */
    private static final class Writ {
        final ModuleKind kind;
        final Set<WritLattice.Spot> wall;
        final WritLattice.Spot keystone;
        final Map<Long, Stroke> cut = new LinkedHashMap<>();
        final Map<Long, Glyph> glyphs = new LinkedHashMap<>();
        final int c0, r0, c1, r1;
        WritGrid grid;

        Writ(ModuleKind kind, Set<WritLattice.Spot> wall, WritLattice.Spot keystone) {
            this.kind = kind;
            this.wall = wall;
            this.keystone = keystone;
            int lc = Integer.MAX_VALUE, lr = Integer.MAX_VALUE, hc = Integer.MIN_VALUE, hr = Integer.MIN_VALUE;
            for (long k : WritGrid.cells(wall)) {
                lc = Math.min(lc, WritGrid.col(k));
                lr = Math.min(lr, WritGrid.row(k));
                hc = Math.max(hc, WritGrid.col(k));
                hr = Math.max(hr, WritGrid.row(k));
            }
            c0 = lc;
            r0 = lr;
            c1 = hc;
            r1 = hr;
        }

        int width() {
            return c1 - c0 + 1;
        }

        int height() {
            return r1 - r0 + 1;
        }

        void cut(int col, int row, String shape, RuneBook rb, WritBook wb) {
            if (shape != null) cut.put(WritGrid.key(col, row), centred(shape));
        }

        void read(RuneBook rb, WritBook wb) {
            cut.forEach((k, st) -> {
                Glyph g = wb.glyph(st, kind, rb);
                if (g != null) glyphs.put(k, g);
            });
            grid = WritGrid.of(wall, glyphs, keystone);
        }

        void readFolio(RuneBook rb, WritBook wb) {
            cut.forEach((k, st) -> {
                Glyph g = wb.glyph(st, kind, rb);
                if (g != null) glyphs.put(k, g);
            });
            grid = GrandLang.folio(wall, glyphs);
        }

        /** The wall's blocks, each its own patch of stone, the cells showing faintly. */
        void wall(Canvas c, int x, int y, int cs) {
            for (WritLattice.Spot s : wall) {
                int bx = x + (s.a() * 2 - c0) * cs, by = y + (s.b() * 2 - r0) * cs, tile = cs * 2;
                int n = (int) ((s.a() * 73 + s.b() * 151 + 17) * 2654435761L >>> 28) & 15;
                int g = 0x50 + n * 2;
                c.fill(bx, by, bx + tile, by + tile, 0xFF000000 | g << 16 | (g - 2) << 8 | (g - 5));
                // Grain: flecks of lighter and darker stone, the same on every frame.
                long seed = (s.a() * 341873128712L + s.b() * 132897987541L) ^ 0x5DEECE66DL;
                for (int f = 0; f < tile / 3; f++) {
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    int fx = (int) ((seed >>> 33) % (tile - 2)), fy = (int) ((seed >>> 17) % (tile - 2));
                    int sz = 1 + (int) ((seed >>> 50) & 1);
                    c.fill(bx + 1 + fx, by + 1 + fy, bx + 1 + fx + sz, by + 1 + fy + sz, (seed & 1) == 0 ? 0x18FFF4E0 : 0x22000000);
                }
                // A chiselled edge: lit above and left, shadowed below and right.
                c.fill(bx, by, bx + tile, by + 1, 0x30FFF4E0);
                c.fill(bx, by + 1, bx + 1, by + tile, 0x20FFF4E0);
                c.fill(bx, by + tile - 1, bx + tile, by + tile, 0x60000000);
                c.fill(bx + tile - 1, by, bx + tile, by + tile - 1, 0x50000000);
                c.fill(bx + cs, by + 2, bx + cs + 1, by + tile - 2, 0x22E8DCC4);
                c.fill(bx + 2, by + cs, bx + tile - 2, by + cs + 1, 0x22E8DCC4);
            }
            Draw.outline(c, x - 1, y - 1, width() * cs + 2, height() * cs + 2, Draw.FRAME);
        }

        /** The quill's thread on this grid ({@code writ}) up to step {@code upto}. */
        void path(Canvas c, int x, int y, int cs, Quill.Trace t, int upto, int writ, int colour) {
            List<GlyphArt.Prim> thread = new ArrayList<>();
            Quill.Step last = null;
            for (int i = 0; i <= upto && i < t.steps().size(); i++) {
                Quill.Step s = t.steps().get(i);
                if (s.writ() != writ) {
                    last = null;
                    continue;
                }
                if (last != null && last.quill() == s.quill() && Math.abs(last.col() - s.col()) + Math.abs(last.row() - s.row()) == 1) {
                    double ax = x + (last.col() - c0) * cs + cs / 2.0, ay = y + (last.row() - r0) * cs + cs / 2.0;
                    double bx = x + (s.col() - c0) * cs + cs / 2.0, by = y + (s.row() - r0) * cs + cs / 2.0;
                    int tc = WritPage.thread(s.grade(), s.cool(), colour);
                    double wide = WritPage.threadWidth(s.grade());
                    thread.add(new GlyphArt.Line(ax, ay, bx, by, 4 * wide, 0x30000000 | tc));
                    thread.add(new GlyphArt.Line(ax, ay, bx, by, 1.5 * wide, 0xB0000000 | tc));
                }
                last = s;
            }
            c.shapes(thread);
        }

        /** The cell's glyph in its cartouche; {@code part} of its stroke drawn, an awl at its tip while it's going in. */
        void glyph(Canvas c, int x, int y, int cs, long k, int tier, int colour, float part, boolean awl) {
            Stroke st = cut.get(k);
            if (st == null) return;
            Glyph g = glyphs.get(k);
            int lit = g == null ? SCRATCH : g.tier() > tier ? DULL : part < 1 ? Draw.MUTED : 0xFF000000 | colour;
            int px = x + (WritGrid.col(k) - c0) * cs, py = y + (WritGrid.row(k) - r0) * cs;
            char look = g == null ? 'x' : g.tier() > tier ? 'v' : look(g.op());
            int[] tip = QuillDemo.cartouche(c, st, part < 1 ? 'x' : look, px, py, cs, lit, part);
            if (awl && tip != null) Draw.cursor(c, tip[0], tip[1], true);
        }

        /** Where the quill stands. */
        void quill(Canvas c, int x, int y, int cs, Quill.Step s, float time) {
            double cx = x + (s.col() - c0) * cs + cs / 2.0, cy = y + (s.row() - r0) * cs + cs / 2.0;
            double pulse = 1.5 + Math.sin(time / 3.0) * 0.8;
            c.shapes(List.of(new GlyphArt.Disc(cx, cy, pulse + 2, 0x40FFF6E0), new GlyphArt.Disc(cx, cy, pulse + 1, 0x60FFF6E0),
                    new GlyphArt.Disc(cx, cy, pulse, DOT_LIT)));
        }
    }

    /** A writ from rows of symbols ({@code words} maps each to a role or glyph id), the seal's cell at {@code sc, sr}. */
    private static Writ rows(ModuleKind kind, String[] rows, Map<String, String> words, int sc, int sr, RuneBook rb, WritBook wb) {
        return rows(kind, rows, words, sc, sr, rb, wb, false);
    }

    /** {@link #rows}, read as a folio (its quill starting at its Folio glyph) when {@code folio}. */
    private static Writ rows(ModuleKind kind, String[] rows, Map<String, String> words, int sc, int sr, RuneBook rb, WritBook wb, boolean folio) {
        Set<WritLattice.Spot> wall = new LinkedHashSet<>();
        for (int r = 0; r < rows.length; r++) {
            int cols = rows[r].trim().split("\\s+").length;
            for (int c = 0; c < cols; c++) wall.add(new WritLattice.Spot(Math.floorDiv(c - sc, 2), Math.floorDiv(r - sr, 2)));
        }
        Writ writ = new Writ(kind, wall, folio ? null : new WritLattice.Spot(0, 0));
        for (int r = 0; r < rows.length; r++) {
            String[] t = rows[r].trim().split("\\s+");
            for (int c = 0; c < t.length; c++) {
                String word = words.get(t[c]);
                if (word != null) writ.cut(c - sc, r - sr, own(word, kind, rb, wb), rb, wb);
            }
        }
        if (folio) writ.readFolio(rb, wb);
        else writ.read(rb, wb);
        return writ;
    }

    /**
     * A glyph's shape: a module's own ("seal", "take", "give", "deed0", "deed1": its rune, its Intake's and Outflow's, its
     * deed words; null where it has none), else a language glyph's or a word's.
     */
    private static String own(String role, ModuleKind kind, RuneBook rb, WritBook wb) {
        if (role.equals("seal")) {
            RuneDef r = Writs.seal(kind, rb);
            return r == null ? null : r.shape();
        }
        String w = word(role, kind, wb);
        if (w == null && role.startsWith("deed")) return null;
        if (w != null && !w.equals(WritBook.NONE) && rb.get(w) != null) return rb.get(w).shape();
        return switch (role) {
            case "take", "give", "deed0", "deed1" -> null;
            default -> wb.shape(role, rb);
        };
    }

    /** The word behind a module's own role, or null. */
    private static String word(String role, ModuleKind kind, WritBook wb) {
        WritBook.Entry e = wb.entry(kind);
        return switch (role) {
            case "take" -> e.takes();
            case "give" -> e.gives();
            case "deed0" -> e.deed().isEmpty() ? null : e.deed().get(0);
            case "deed1" -> e.deed().size() < 2 ? null : e.deed().get(1);
            default -> null;
        };
    }

    // --- drawing ----------------------------------------------------------------------------------------------

    /** How a glyph's cartouche is drawn, as the Writ page draws it: v a verb (round), m a mark (hexagon), n a numeral (square). */
    private static char look(Glyph.Op op) {
        return switch (op) {
            case SEAL -> 's';
            case MARK, WORD -> 'm';
            case NUM -> 'n';
            default -> 'v';
        };
    }

    private static int[] cartouche(Canvas c, Stroke st, char look, int x, int y, int cs, int colour) {
        return cartouche(c, st, look, x, y, cs, colour, 1);
    }

    /** A cell's glyph in its cartouche, {@code part} of its stroke drawn; where the stroke's drawn end is. */
    private static int[] cartouche(Canvas c, Stroke st, char look, int x, int y, int cs, int colour, float part) {
        // As the Writ page draws it (core.rune.works.GlyphArt), so the book and the page look alike.
        c.shapes(GlyphArt.cartouche(look, st, x, y, cs, colour & 0xFFFFFF, part));
        if (part <= 0) return null;
        double[] t = GlyphArt.tip(st, x, y, cs, part);
        return new int[] {(int) Math.round(t[0]), (int) Math.round(t[1])};
    }

    private static double[] at(Hex h, double[] fit, int x, int y, int cs) {
        double[] uv = Slate.uv(h);
        return new double[] {x + (fit[0] + uv[0] * fit[2]) * cs, y + (fit[1] + uv[1] * fit[2]) * cs};
    }


    /** A shape drawn about the slate's middle. */
    static Stroke centred(String shape) {
        Stroke s = Stroke.draw(shape, new Hex(0, 0), 0);
        double su = 0, sv = 0;
        for (Hex h : s.points()) {
            double[] uv = Slate.uv(h);
            su += uv[0];
            sv += uv[1];
        }
        su = su / s.points().size() - 0.5;
        sv = sv / s.points().size() - 0.5;
        return Stroke.draw(shape, Hex.nearest(-su, -sv, Slate.SPACING), 0);
    }

    /** Every spot of a wall {@code blocks} square round its middle block. */
    private static Set<WritLattice.Spot> square(int blocks) {
        Set<WritLattice.Spot> out = new LinkedHashSet<>();
        int half = blocks / 2;
        for (int a = -half; a <= half; a++) for (int b = -half; b <= half; b++) out.add(new WritLattice.Spot(a, b));
        return out;
    }

    /** A wall {@code wide} blocks across and {@code high} up, its bottom-left block the anchor (0, 0). */
    private static Set<WritLattice.Spot> wallOf(int wide, int high) {
        Set<WritLattice.Spot> out = new LinkedHashSet<>();
        for (int b = -high + 1; b <= 0; b++) for (int a = 0; a < wide; a++) out.add(new WritLattice.Spot(a, b));
        return out;
    }

    /** A Crusher in miniature: Deed I grinds ore to twice as much grit, Deed II stone to sand. */
    private static class Mill implements Quill.Machine<String[]> {
        final Deque<String[]> waiting = new ArrayDeque<>();

        void feed(String item, String kind, int n) {
            waiting.add(new String[] {item, kind, Integer.toString(n)});
        }

        /** The icon for a hand's name ("item|count"), or null. */
        static Icon icon(String name) {
            if (name == null) return null;
            String[] p = name.split("\\|");
            int n = p.length > 1 ? Integer.parseInt(p[1]) : 1;
            return switch (p[0]) {
                case "grit", "dust" -> Icon.of(p[0], n).detail("minecraft:iron_ingot");
                default -> Icon.of("minecraft:" + p[0], n);
            };
        }

        public int waiting() {
            return waiting.size();
        }

        /** Its vessels' numbers and its cells' rung power by cell, the redstone reaching it, and its network's bells. */
        final Map<Long, Integer> vessels = new LinkedHashMap<>(), rings = new LinkedHashMap<>();
        int signal;
        int[] bells = new int[Quill.BELLS + 1];

        public int vessel(int writ, long cell) {
            return vessels.getOrDefault(cell, 0);
        }

        public void vessel(int writ, long cell, int value) {
            vessels.put(cell, value);
        }

        public void ring(int writ, long cell, int power) {
            rings.put(cell, power);
        }

        public int signal(int writ, long cell) {
            return signal;
        }

        public int bell(int n) {
            return bells[n];
        }

        public void ringBell(int n, int value) {
            bells[n] = value;
        }

        /** Its keystone never runs dry on the page. */
        public double draw(double want) {
            return want;
        }

        public String[] take(int port) {
            return waiting.poll();
        }

        public String deed(String[] h, int which, Quill.Bend bend) {
            if (which == 0 && h[1].equals("ore")) {
                h[0] = "grit";
                h[1] = "grit";
                h[2] = Integer.toString(Integer.parseInt(h[2]) * 2);
                return null;
            }
            if (which == 2 && h[1].equals("ore")) {
                h[0] = "dust";
                h[1] = "dust";
                h[2] = "1";
                return null;
            }
            if (which == 1 && h[1].equals("stone")) {
                h[0] = "sand";
                h[1] = "sand";
                return null;
            }
            return "cant_work";
        }

        public boolean give(String[] h, int port) {
            return true;
        }

        public boolean is(String[] h, String kind) {
            return h[1].equals(kind);
        }

        public String[] split(String[] h) {
            return null;
        }

        public void putBack(String[] h) {
            waiting.addFirst(h);
        }

        public String name(String[] h) {
            return h[0] + "|" + h[2];
        }

        public String item(String[] h) {
            return switch (h[0]) {
                case "grit", "dust" -> "minecraft:iron_ingot";
                default -> "minecraft:" + h[0];
            };
        }

        public int count(String[] h) {
            return Integer.parseInt(h[2]);
        }
    }
}
