package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.GrandLang;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.GrandWrits;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritJoins;
import com.jams.relicforge.core.rune.works.WritStone;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritPage;
import com.jams.relicforge.core.rune.works.WritPanel;
import com.jams.relicforge.core.rune.works.Writs;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writs in the world (design automation/inscriptions/writs-design.md): a module carved since writs came in sleeps until
 * the writ cut across its wall reads whole. Its focus's element is only bent into it while the writ names it; every
 * blot in it costs its works a tenth more Mana. The writ is cut from a Writ page on any face of the wall.
 * <p>A grand work carved since grand writs came in needs a writ on each wall of its frame ({@link GrandWrits}): its
 * crown on the keystone's wall, the others' folios wherever its other walls are, each read against whichever folio of
 * its data it says best. Then its waking rite ({@link GrandRite}) wakes it.
 */
public final class WritService {
    private WritService() {}

    /** The problem a module waiting on its writ shows (works.relicforge.problem.writ). */
    public static final String PROBLEM = "writ";

    /**
     * The shape a module works with: its frame's, or (a module that needs a writ and hasn't a whole one) the "writ"
     * problem. Reads the writ again into {@code ins.module}.
     */
    static Shapes.Shape gate(ModuleKind kind, Inscription ins, Terrain t, Shapes.Shape formed) {
        ModuleState m = ins.module;
        m.formed = formed;
        if (!formed.ok() || !ins.needsWrit) {
            m.reading = null;
            m.grid = null;
            // A broken machine's writ stops: clients drop its last run (the lit path, the bead) with it.
            if (!formed.ok()) m.trace = Quill.Trace.NONE;
            m.folioReadings = List.of();
            m.folioOf = new int[0];
            m.bound = List.of();
            return formed;
        }
        if (lang(ins, kind) && kind.grand()) {
            // A grand writ in the writ language: run once, it holds when it speaks all it must.
            m.reading = null;
            m.folioReadings = List.of();
            m.folioOf = new int[0];
            m.grid = null;
            LangGrand g = langGrand(ins, kind, t, formed);
            m.trace = g.trace();
            m.verdict = g.verdict();
            m.langWhich = g.which();
            m.bound = g.bound();
            m.fedGrade = g.verdict().whole() ? g.grade() : 0;
            // P14b (Q26 A), the writ language's side: each new try at a lost word that still misses leaks a little of the
            // wake charge, as a wrong word cut in a ring writ's lost chamber does: a word spoken that wasn't at the last
            // miss is a new guess. The first miss only shows a word is lost; drawing lines that speak nothing new is free.
            if ("lost".equals(g.verdict().problem())) {
                Set<String> said = spoken(g.trace());
                if (m.lostTry != null && !m.lostTry.containsAll(said)) ins.charge = Math.max(0, ins.charge - GrandRules.wake(kind) * LOST_MISS_LEAK);
                m.lostTry = said;
            } else m.lostTry = null;
            return g.verdict().whole() ? formed : new Shapes.Shape(kind, PROBLEM, Set.of(), Set.of(), 0, 0);
        }
        if (lang(ins, kind)) {
            // The writ language: it works once a seal is cut on its keystone; what it then does is the quill's business.
            m.reading = null;
            m.folioReadings = List.of();
            m.folioOf = new int[0];
            m.bound = List.of();
            m.grid = ins.writ == null ? null : grid(ins.writ, kind, wall(ins.writ.cell(), ins.writ.side, t, formed), m.compoundKinds);
            if (m.grid == null || m.grid.seal() == null) m.trace = Quill.Trace.NONE;
            return m.grid != null && m.grid.seal() != null ? formed : new Shapes.Shape(kind, PROBLEM, Set.of(), Set.of(), 0, 0);
        }
        m.grid = null;
        if (kind.grand()) {
            List<GrandWrits.Lost> lost = lost(kind, t);
            int before = crackedLost(m.reading, m.folioReadings, m.folioOf, lost);
            Grand g = grand(ins, kind, t, formed);
            m.reading = g.crown();
            m.folioReadings = g.folios();
            // P14b (Q26 A): a wrong word cut in a lost chamber costs something: a little of the wake charge leaks.
            if (crackedLost(m.reading, m.folioReadings, g.of(), lost) > before) ins.charge = Math.max(0, ins.charge - GrandRules.wake(kind) * LOST_MISS_LEAK);
            m.folioOf = g.of();
            m.bound = g.bound();
            return g.whole() ? formed : new Shapes.Shape(kind, PROBLEM, Set.of(), Set.of(), 0, 0);
        }
        m.reading = read(ins, kind, t, formed);
        return m.reading.whole() ? formed : new Shapes.Shape(kind, PROBLEM, Set.of(), Set.of(), 0, 0);
    }

    /** Every word a run spoke. */
    static Set<String> spoken(Quill.Trace t) {
        Set<String> out = new java.util.HashSet<>();
        for (Quill.Step st : t.steps()) if (st.op() == com.jams.relicforge.core.rune.works.Glyph.Op.WORD && st.word() != null) out.add(st.word());
        return out;
    }

    /** P14b: the share of the wake charge a wrong word in a lost chamber leaks. */
    static final double LOST_MISS_LEAK = 0.05;

    /** How many lost chambers read cracked (a wrong word cut there) across a grand writ's crown and folios. */
    static int crackedLost(Writs.Reading crown, List<Writs.Reading> folios, int[] of, List<GrandWrits.Lost> lost) {
        int n = 0;
        for (GrandWrits.Lost l : lost) {
            Writs.Reading r = l.writ() == 0 ? crown : null;
            for (int i = 0; r == null && i < Math.min(of.length, folios.size()); i++) if (of[i] == l.writ()) r = folios.get(i);
            if (r == null) continue;
            int stroke = r.chamber(l.chamber());
            if (stroke >= 0 && stroke < r.marks().length && r.marks()[stroke] == Writs.CRACKED) n++;
        }
        return n;
    }

    /** Whether its writ is (or will be) in the writ language: every module's, unless a ring writ (or a grand work's ring folio) is already cut. */
    static boolean lang(Inscription ins, ModuleKind kind) {
        if (ins.writ != null && !ins.writ.lang) return false;
        for (Writ f : ins.folios) if (!f.lang) return false;
        return true;
    }

    /**
     * A grand writ in the writ language as last run: its trace, how it reads, which writ (0 the crown, 1 + a folio's
     * index) each grid of the run is, and the order its writs were reached in (0 the crown, then 1 + folio index).
     */
    record LangGrand(Quill.Trace trace, GrandLang.Verdict verdict, int[] which, List<Integer> bound, double grade) {}

    /** Each folio's grid by its numeral (the first folio with a numeral keeps it), with which folio each is (1 + its index). */
    static Map<Integer, WritGrid> folioGrids(Inscription ins, ModuleKind kind, Terrain t, Shapes.Shape formed, Map<Integer, Integer> whichOf) {
        Map<Integer, WritGrid> out = new java.util.TreeMap<>();
        for (int i = 0; i < ins.folios.size(); i++) {
            Writ w = ins.folios.get(i);
            Map<Long, Glyph> glyphs = glyphs(w, kind);
            WritGrid g = joined(w, glyphs, GrandLang.folio(wall(w.cell(), w.side, t, formed), glyphs));
            int n = GrandLang.numeral(g);
            if (n <= 0 || out.containsKey(n)) continue;
            out.put(n, g);
            whichOf.put(n, i + 1);
        }
        return out;
    }

    static LangGrand langGrand(Inscription ins, ModuleKind kind, Terrain t, Shapes.Shape formed) {
        if (ins.writ == null) return new LangGrand(Quill.Trace.NONE, GrandLang.Verdict.NO_SEAL, new int[] {0}, List.of(0), 0);
        WritBook book = RelicContent.writs();
        WritGrid crown = grid(ins.writ, kind, wall(ins.writ.cell(), ins.writ.side, t, formed));
        Map<Integer, Integer> whichOf = new HashMap<>();
        Map<Integer, WritGrid> folios = folioGrids(ins, kind, t, formed, whichOf);
        Quill.Trace tr = Quill.run(crown, folios, GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, element(ins));
        List<GrandWrits.Lost> lost = lost(kind, t);
        List<List<String>> wanted = new ArrayList<>();
        for (int k = 0; k < GrandWrits.count(kind, book); k++) wanted.add(GrandWrits.words(kind, k, formed.tier(), lost, book));
        Set<String> secret = new HashSet<>();
        for (GrandWrits.Lost l : lost) secret.add(l.word());
        GrandLang.Verdict v = GrandLang.check(tr, folios, countersign(ins, kind), wanted, secret);
        List<Integer> nums = GrandLang.numerals(folios);
        int[] which = new int[1 + nums.size()];
        for (int i = 0; i < nums.size(); i++) which[i + 1] = whichOf.get(nums.get(i));
        List<Integer> bound = new ArrayList<>();
        for (int n : GrandLang.reached(tr, folios)) bound.add(n == 0 ? 0 : whichOf.get(n));
        if (bound.isEmpty()) bound.add(0);
        return new LangGrand(tr, v, which, List.copyOf(bound), GrandLang.grade(tr, folios, GrandWrits.count(kind, book) - 1));
    }

    /** Writ {@code which}'s own steps of a run (a grand writ's trace keeps every wall's), numbered afresh. */
    static Quill.Trace stepsOn(Quill.Trace t, int[] gridWhich, int which) {
        if (t == null) return Quill.Trace.NONE;
        if (gridWhich.length <= 1 && which == 0) return t;
        List<Quill.Step> own = new ArrayList<>();
        int err = -1;
        for (int i = 0; i < t.steps().size(); i++) {
            Quill.Step st = t.steps().get(i);
            int w = st.writ() < gridWhich.length ? gridWhich[st.writ()] : -1;
            if (w != which) continue;
            if (i == t.errorStep()) err = own.size();
            own.add(st);
        }
        return new Quill.Trace(own, t.ink(), err >= 0 ? t.error() : null, err, t.ended(), t.holding(), Map.of(), own.size());
    }

    /** A grand writ's verdict as a line for its pages. */
    static Map<String, Object> verdictLine(GrandLang.Verdict v) {
        if (v == null) return null;
        if (v.whole()) return Txt.colored(Txt.of("panel.relicforge.writ.grand.whole"), 0x8FD98F);
        Object word = v.word() == null ? "" : "error".equals(v.problem()) ? Txt.of("panel.relicforge.writ.note." + v.word())
                : Txt.of(WritPage.name(Glyph.Op.WORD, v.word()));
        Object where = v.writ() == 0 ? Txt.of("panel.relicforge.writ.grand.crown") : Txt.of("panel.relicforge.writ.grand.folio", Txt.of("glyph.relicforge.num_" + v.writ()));
        return Txt.colored(Txt.of("panel.relicforge.writ.grand." + v.problem(), word, where), 0xFF6B5E);
    }

    /** What each cell of {@code w} reads as. */
    static Map<Long, Glyph> glyphs(Writ w, ModuleKind kind) {
        return glyphs(w, kind, Map.of());
    }

    /** What each cell of {@code w} reads as, a cell on a compound wall's partner as that partner's glyph ({@code partners}). */
    static Map<Long, Glyph> glyphs(Writ w, ModuleKind own, Map<Long, ModuleKind> partners) {
        Map<Long, Glyph> out = new java.util.LinkedHashMap<>();
        if (w == null) return out;
        WritBook book = RelicContent.writs();
        RuneBook runes = RelicContent.runes();
        w.cells.forEach((k, st) -> {
            if (w.cracked.contains(k)) return; // cracked by heat: it reads as nothing till recut
            Glyph g = book.glyph(st, partners.getOrDefault(k, own), runes);
            if (g == null) return;
            if (!w.great.contains(k)) out.put(k, g);
            else if (g.op() == Glyph.Op.DEED) for (long c : WritJoins.cellsOf(k)) out.put(c, g); // a great deed fills its face
        });
        return out;
    }

    /** A writ-language writ as its grid, on {@code wall} (its keystone at spot 0, 0). */
    static WritGrid grid(Writ w, ModuleKind kind, Set<WritLattice.Spot> wall) {
        return grid(w, kind, wall, Map.of());
    }

    /** {@link #grid}, its cells on a compound wall's partners read as theirs. */
    static WritGrid grid(Writ w, ModuleKind kind, Set<WritLattice.Spot> wall, Map<Long, ModuleKind> partners) {
        Map<Long, Glyph> glyphs = glyphs(w, kind, partners);
        return joined(w, glyphs, WritGrid.of(wall, glyphs, KEYSTONE));
    }

    /** {@code grid} with its writ's ligatures and great glyphs. */
    static WritGrid joined(Writ w, Map<Long, Glyph> glyphs, WritGrid grid) {
        if (w == null) return grid;
        Map<Long, Long> covered = WritJoins.covered(w.great);
        return grid.joined(WritJoins.ligatures(w.cells, glyphs.keySet(), covered, w.stamped), covered);
    }

    static final WritLattice.Spot KEYSTONE = new WritLattice.Spot(0, 0);

    /** The beats a cycle has at frame tier {@code tier}. */
    static int beats(int tier) {
        return Quill.BEATS[Math.max(0, Math.min(Quill.BEATS.length - 1, tier))];
    }

    /** Its writ as it reads on its wall now. */
    static Writs.Reading read(Inscription ins, ModuleKind kind, Terrain t, Shapes.Shape formed) {
        if (ins.writ == null || ins.writ.lang || ins.writ.strokes.isEmpty()) return Writs.Reading.NONE;
        Writs.Spec spec = Writs.Spec.of(kind, formed.tier(), element(ins), RelicContent.writs(), RelicContent.runes());
        return Writs.read(ins.writ.strokes, wall(ins.writ.cell(), ins.writ.side, t, formed), spec, RelicContent.writs(), RelicContent.runes());
    }

    /** A grand work's writ as read: its crown, each other folio (in its folios' order) and which folio of the data it is (-1: none yet). */
    /**
     * A grand work's writ as read: its crown, each other folio (in its folios' order) and which folio of the data it is
     * (-1: none yet); {@code bound}, the writs (0 the crown, then 1 + each folio) bound to the crown, in the order the
     * bonds reach them.
     */
    record Grand(Writs.Reading crown, List<Writs.Reading> folios, int[] of, List<Integer> bound, boolean whole) {}

    /** A crown on a wall under seven blocks across, or a folio on one under five, is cut narrow (a Crude writ's rings). */
    static final int CROWN_WIDE = 7, FOLIO_WIDE = 5;

    static Grand grand(Inscription ins, ModuleKind kind, Terrain t, Shapes.Shape formed) {
        WritBook book = RelicContent.writs();
        RuneBook runes = RelicContent.runes();
        List<GrandWrits.Lost> lost = lost(kind, t);
        List<String> cs = countersign(ins, kind);
        int tier = formed.tier(), count = GrandWrits.count(kind, book);
        Set<Long> claimed = new HashSet<>();
        Writs.Reading crown = Writs.Reading.NONE;
        List<List<double[]>> ends = new ArrayList<>();
        if (ins.writ != null && !ins.writ.strokes.isEmpty()) {
            Set<WritLattice.Spot> wall = wall(ins.writ.cell(), ins.writ.side, t, formed);
            Writs.Spec spec = GrandWrits.spec(kind, 0, tier, false, narrow(wall, CROWN_WIDE), cs, lost, book, runes);
            crown = Writs.read(ins.writ.strokes, wall, spec, book, runes);
            claim(ins.writ, wall, claimed);
        }
        ends.add(ends(ins.writ, crown));
        boolean[] taken = new boolean[Math.max(1, count)];
        List<Writs.Reading> out = new ArrayList<>();
        int[] of = new int[ins.folios.size()];
        Arrays.fill(of, -1);
        for (int i = 0; i < ins.folios.size(); i++) {
            Writ w = ins.folios.get(i);
            Set<WritLattice.Spot> wall = wall(w.cell(), w.side, t, formed);
            boolean eye = eye(t, w), distinct = !overlaps(w, wall, claimed), narrow = narrow(wall, FOLIO_WIDE);
            Writs.Reading best = Writs.Reading.NONE;
            int bestScore = -1;
            for (int k = 1; k < count; k++) {
                if (taken[k]) continue;
                Writs.Reading r = Writs.read(w.strokes, wall, GrandWrits.spec(kind, k, tier, eye, narrow, cs, lost, book, runes), book, runes);
                int score = (r.whole() ? 1000 : 0) + lit(r);
                if (score > bestScore) {
                    best = r;
                    bestScore = score;
                    of[i] = k;
                }
            }
            // A second folio on a wall another already holds counts for nothing.
            if (!distinct) best = best.with(false);
            if (best.whole()) taken[of[i]] = true;
            if (distinct) claim(w, wall, claimed);
            out.add(best);
            ends.add(best.whole() ? ends(w, best) : List.of());
        }
        // Only whole writs bind: the crown's bonds, then each whole folio's, meeting across the frame's edges.
        if (!crown.whole()) ends.set(0, List.of());
        List<Integer> bound = GrandWrits.bound(ends);
        int whole = 0;
        for (int w : bound) if (w > 0 && out.get(w - 1).whole()) whole++;
        return new Grand(crown, List.copyOf(out), of, bound, crown.whole() && count > 0 && whole >= count - 1);
    }

    /** Whether {@code wall} is under {@code wide} blocks across one way or the other. */
    static boolean narrow(Set<WritLattice.Spot> wall, int wide) {
        if (wall.isEmpty()) return false;
        int loA = Integer.MAX_VALUE, hiA = Integer.MIN_VALUE, loB = Integer.MAX_VALUE, hiB = Integer.MIN_VALUE;
        for (WritLattice.Spot s : wall) {
            loA = Math.min(loA, s.a());
            hiA = Math.max(hiA, s.a());
            loB = Math.min(loB, s.b());
            hiB = Math.max(hiB, s.b());
        }
        return Math.min(hiA - loA, hiB - loB) + 1 < wide;
    }

    /** Where a writ's bonds end, as points in the world. */
    static List<double[]> ends(Writ w, Writs.Reading r) {
        List<double[]> out = new ArrayList<>();
        if (w == null) return out;
        Side[] ax = WritLattice.axes(WorksTerrain.side(w.side));
        for (com.jams.relicforge.core.rune.Hex h : r.bondEnds()) {
            double[] uv = WritLattice.uv(h);
            WritLattice.Spot s = WritLattice.spot(uv[0], uv[1]);
            BlockPos b = w.pos(s);
            double fu = uv[0] - s.a() - 0.5, fv = uv[1] - s.b() - 0.5;
            out.add(new double[] {
                    b.getX() + 0.5 + w.side.getStepX() * 0.5 + ax[0].dx * fu + ax[1].dx * fv,
                    b.getY() + 0.5 + w.side.getStepY() * 0.5 + ax[0].dy * fu + ax[1].dy * fv,
                    b.getZ() + 0.5 + w.side.getStepZ() * 0.5 + ax[0].dz * fu + ax[1].dz * fv});
        }
        return out;
    }

    private static int lit(Writs.Reading r) {
        int n = 0;
        for (byte b : r.marks()) if (b == Writs.LIT) n++;
        return n;
    }

    private static void claim(Writ w, Set<WritLattice.Spot> wall, Set<Long> claimed) {
        for (WritLattice.Spot s : wall) claimed.add(w.pos(s).asLong() * 6 + w.side.ordinal());
    }

    private static boolean overlaps(Writ w, Set<WritLattice.Spot> wall, Set<Long> claimed) {
        for (WritLattice.Spot s : wall) if (claimed.contains(w.pos(s).asLong() * 6 + w.side.ordinal())) return true;
        return false;
    }

    /** Whether a folio's anchor face is carved (a conduit): its eye, the writ round it with no seal. */
    static boolean eye(Terrain t, Writ w) {
        if (!(t instanceof WorksTerrain wt) || !(wt.level() instanceof ServerLevel level)) return false;
        Inscription at = InscriptionData.get(level).get(w.anchor, w.side);
        return at != null && !at.strokes.isEmpty();
    }

    /** This world's lost words of {@code kind}'s writ. */
    static List<GrandWrits.Lost> lost(ModuleKind kind, Terrain t) {
        long seed = t instanceof WorksTerrain wt && wt.level() instanceof ServerLevel level ? level.getSeed() : 0;
        return GrandWrits.lost(kind, seed, RelicContent.writs());
    }

    /** Its countersign: read off the relic set in it, or its kind's own (null: no relic set, none can be right). */
    static List<String> countersign(Inscription ins, ModuleKind kind) {
        if (GrandRules.coreRarity(kind) < 0) return GrandWrits.countersign(kind, RelicContent.writs());
        var g = ins.focusGenome();
        if (g == null) return null;
        return GrandWrits.countersign(g.elements().isEmpty() ? null : g.elements().get(0), g.rarity().name(), g.trigger(), RelicContent.writs());
    }

    /** Writ {@code which} of a module: 0 its crown (an ordinary module's one writ), then a grand work's folios; null when not begun. */
    static Writ writ(Inscription ins, int which) {
        if (which == 0) return ins.writ;
        return which - 1 < ins.folios.size() ? ins.folios.get(which - 1) : null;
    }

    /** How writ {@code which} read when its module last looked (NONE when it hasn't). */
    static Writs.Reading reading(Inscription ins, int which) {
        ModuleState m = ins.module;
        if (m == null) return Writs.Reading.NONE;
        if (which == 0) return m.reading == null ? Writs.Reading.NONE : m.reading;
        return which - 1 < m.folioReadings.size() ? m.folioReadings.get(which - 1) : Writs.Reading.NONE;
    }

    /** The wall a writ anchored at {@code anchor} on side {@code side} is cut on, for a module of {@code formed}'s blocks. */
    static Set<WritLattice.Spot> wall(Cell anchor, Direction side, Terrain t, Shapes.Shape formed) {
        return WritLattice.wall(t, anchor, WorksTerrain.side(side), formed.blocks());
    }

    /** Its focus's element, or null. */
    static String element(Inscription ins) {
        var g = ins.focusGenome();
        return g == null || g.elements().isEmpty() ? null : g.elements().get(0);
    }

    /** Its Mana costs are multiplied by this: a tenth more for each blot in its writ. */
    static double blots(Inscription ins) {
        return ins.module == null || ins.module.reading == null ? 1 : ins.module.reading.cost();
    }

    /** Whether its writ's bent names another element than its focus's (the focus is then not bent in). */
    static boolean stale(Inscription ins) {
        return ins.module != null && ins.module.reading != null && ins.module.reading.stale();
    }

    /** How each line of writ {@code which} reads, for clients; a word its waking rite has guttering shows as such. */
    static String marks(Inscription ins, int which) {
        Writ w = writ(ins, which);
        if (w == null) return "";
        byte[] m = reading(ins, which).marks();
        int gutter = GrandRite.guttering(ins, which);
        boolean dark = GrandRite.unlit(ins, which);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.strokes.size(); i++) b.append(dark ? Writs.DARK : i == gutter ? Writs.GUTTER : i < m.length ? m[i] : Writs.DARK);
        return b.toString();
    }

    /**
     * Its writs as clients draw them, "~" between: each its anchor, side, its module's colour, how each line reads, the
     * lines, "#" between (empty for none).
     */
    static String encoded(Inscription ins) {
        ModuleKind kind = ins.live() ? Works.module(ins.compiled().program()) : null;
        int colour = kind == null ? 0xE8C46A : com.jams.relicforge.core.rune.works.FrameGlyphs.colour(kind);
        List<String> out = new ArrayList<>();
        if (ins.writ != null ? ins.writ.lang : !ins.folios.isEmpty() && ins.folios.get(0).lang) {
            for (int which = 0; which <= ins.folios.size(); which++) {
                Writ w = writ(ins, which);
                if (w != null && !w.empty()) out.add(encodedLang(ins, kind, colour, which));
            }
            return String.join("~", out);
        }
        for (int which = 0; which <= ins.folios.size(); which++) {
            Writ w = writ(ins, which);
            if (w == null || w.strokes.isEmpty()) continue;
            out.add(w.anchor.asLong() + "#" + w.side.get3DDataValue() + "#" + colour + "#" + marks(ins, which) + "#" + w.encoded());
        }
        return String.join("~", out);
    }

    /**
     * A writ-language writ as clients draw it: "L", its anchor, side and colour, then each cell as "c:r:mark:look:stroke"
     * ("|" between; lit where the quill went last cycle, dim where it didn't, cracked where it went wrong or the frame
     * can't read it, bare for a scratch), then the quill's last path (core.rune.works.WritScene, ";" between), then the
     * focus's element (the writ's dialect, empty for none), "#" between all.
     */
    static String encodedLang(Inscription ins, ModuleKind kind, int colour, int which) {
        Writ w = writ(ins, which);
        ModuleState m = ins.module;
        Quill.Trace t = m == null ? Quill.Trace.NONE : stepsOn(m.trace, m.langWhich, which);
        int tier = kind != null && kind.grand() ? Glyph.GRAND : m != null && m.formed != null ? m.formed.tier() : 0;
        Long gutter = GrandRite.gutterCell(ins, which);
        boolean dark = GrandRite.unlit(ins, which);
        Map<Long, Glyph> glyphs = kind == null ? Map.of() : glyphs(w, kind);
        Set<Long> went = new HashSet<>();
        List<String> path = new ArrayList<>();
        for (Quill.Step st : t.steps()) {
            went.add(WritGrid.key(st.col(), st.row()));
            if (st.quill() == 0) path.add(com.jams.relicforge.core.rune.works.WritScene.encode(st.col(), st.row(), st.grade(), st.cool(), st.note(), st.item()));
        }
        Long bad = t.errorStep() >= 0 ? WritGrid.key(t.steps().get(t.errorStep()).col(), t.steps().get(t.errorStep()).row()) : null;
        List<String> cells = new ArrayList<>();
        w.cells.forEach((k, st) -> {
            Glyph g = glyphs.get(k);
            // A great glyph is all four of its face's cells: lit, hot or wrong where any of them is.
            List<Long> under = w.great.contains(k) ? WritJoins.cellsOf(k) : List.of(k);
            boolean hot = false, lit = false, wrong = false;
            for (long u : under) {
                hot |= which == 0 && m != null && m.writHeat.glows(u);
                lit |= went.contains(u);
                wrong |= Long.valueOf(u).equals(bad);
            }
            int mark = w.cracked.contains(k) ? Writs.CRACKED : dark || g == null ? Writs.DARK : k.equals(gutter) ? Writs.GUTTER
                    : g.tier() > tier || wrong ? Writs.CRACKED : hot ? Writs.HOT : lit ? Writs.LIT : Writs.DIM;
            if (w.great.contains(k)) mark |= Writs.GREAT;
            cells.add(com.jams.relicforge.core.rune.works.WritScene.encode(WritGrid.col(k), WritGrid.row(k), mark, com.jams.relicforge.core.rune.works.WritPage.look(g, tier), st));
        });
        String dialect = stale(ins) ? null : element(ins);
        return "L#" + w.anchor.asLong() + "#" + w.side.get3DDataValue() + "#" + colour + "#" + String.join("|", cells) + "#" + String.join(";", path)
                + "#" + (dialect == null ? "" : dialect);
    }

    /** The quill's path for clients, to tell when it changed. */
    static String path(Quill.Trace t) {
        StringBuilder b = new StringBuilder();
        for (Quill.Step st : t.steps()) b.append(st.quill()).append(':').append(st.col()).append(':').append(st.row()).append(st.note() == null ? "" : st.note()).append(';');
        if (t.error() != null) b.append('!').append(t.errorStep());
        return b.toString();
    }

    // --- the page --------------------------------------------------------------------------------------

    /** The module whose writ a face holds, or could. */
    record Found(BlockPos keyPos, Direction keyFace, Inscription ins, ModuleKind kind, Shapes.Shape formed, BlockPos anchor, Direction side,
                 Set<WritLattice.Spot> wall, int which) {}

    /**
     * The module a face is on the wall of: the one whose writ is cut across it, or one waiting on a writ that it belongs
     * to or touches. Null when none.
     */
    static Found find(ServerLevel level, BlockPos pos, Direction face) {
        InscriptionData data = InscriptionData.get(level);
        WorksTerrain t = new WorksTerrain(level);
        Found loose = null;
        for (InscriptionData.Face f : WorksRuntime.nearby(data, pos)) {
            Inscription ins = f.inscription();
            if (!ins.needsWrit || ins.worksRole() != Works.Role.MODULE) continue;
            ModuleKind kind = Works.module(ins.compiled().program());
            if (kind == null) continue;
            Shapes.Shape formed = ins.module != null && ins.module.formed != null ? ins.module.formed
                    : Shapes.find(kind, t, WorksTerrain.cell(f.pos()), WorksTerrain.side(f.face()));
            if (!formed.ok()) continue;
            if (lang(ins, kind)) {
                // A writ-language writ lies on the keystone's own face, across the wall of the frame round it.
                if (face == f.face()) {
                    Set<WritLattice.Spot> wall = wall(WorksTerrain.cell(f.pos()), face, t, formed);
                    WritLattice.Spot at = WritLattice.spot(WorksTerrain.cell(f.pos()), WorksTerrain.side(face), WorksTerrain.cell(pos));
                    if (at != null && wall.contains(at)) return new Found(f.pos(), f.face(), ins, kind, formed, f.pos(), face, wall, 0);
                }
                if (!kind.grand()) continue;
                // A grand work's other walls each take a folio, anchored on the face it's first cut from.
                for (int i = 0; i < ins.folios.size(); i++) {
                    Writ w = ins.folios.get(i);
                    if (w.side != face) continue;
                    Set<WritLattice.Spot> wall = wall(w.cell(), w.side, t, formed);
                    WritLattice.Spot at = w.spot(pos);
                    if (at != null && wall.contains(at)) return new Found(f.pos(), f.face(), ins, kind, formed, w.anchor, w.side, wall, i + 1);
                }
                if (loose == null && ins.folios.size() < GrandWrits.count(kind, RelicContent.writs())) {
                    Set<WritLattice.Spot> wall = wall(WorksTerrain.cell(pos), face, t, formed);
                    if (!wall.isEmpty()) loose = new Found(f.pos(), f.face(), ins, kind, formed, pos, face, wall, ins.folios.size() + 1);
                }
                continue;
            }
            int writs = kind.grand() ? 1 + ins.folios.size() : 1;
            boolean begun = false;
            for (int which = 0; which < writs; which++) {
                Writ w = writ(ins, which);
                if (w == null || w.strokes.isEmpty()) continue;
                if (which == 0) begun = true;
                if (w.side != face) continue;
                Set<WritLattice.Spot> wall = wall(w.cell(), w.side, t, formed);
                WritLattice.Spot at = w.spot(pos);
                if (at != null && wall.contains(at)) return new Found(f.pos(), f.face(), ins, kind, formed, w.anchor, w.side, wall, which);
            }
            if (loose != null) continue;
            // A writ not begun: anchored where its stencil lies, else on the face it's first cut from.
            BlockPos anchor = stencilAnchor(ins, pos, face, t, formed);
            Set<WritLattice.Spot> wall = wall(WorksTerrain.cell(anchor), face, t, formed);
            if (wall.isEmpty()) continue;
            if (!kind.grand()) {
                if (!begun) loose = new Found(f.pos(), f.face(), ins, kind, formed, anchor, face, wall, 0);
                continue;
            }
            // A grand work's crown lies on its keystone's wall; any other wall of its frame takes a folio.
            WritLattice.Spot key = WritLattice.spot(WorksTerrain.cell(anchor), WorksTerrain.side(face), WorksTerrain.cell(f.pos()));
            boolean crownWall = face == f.face() && key != null && wall.contains(key);
            if (crownWall && !begun) loose = new Found(f.pos(), f.face(), ins, kind, formed, anchor, face, wall, 0);
            else if (!crownWall && ins.folios.size() < GrandWrits.count(kind, RelicContent.writs()) + 1) {
                loose = new Found(f.pos(), f.face(), ins, kind, formed, anchor, face, wall, ins.folios.size() + 1);
            }
        }
        return loose;
    }

    /** The anchor of the stencil writ lying over {@code pos}'s face {@code face}, or {@code pos} when none does. */
    private static BlockPos stencilAnchor(Inscription ins, BlockPos pos, Direction face, Terrain t, Shapes.Shape formed) {
        if (ins.stencil == null) return pos;
        for (Writ s : ins.stencil) {
            if (s.side != face) continue;
            WritLattice.Spot at = s.spot(pos);
            if (at != null && wall(s.cell(), s.side, t, formed).contains(at)) return s.anchor;
        }
        return pos;
    }

    /** The stencil's lines for the writ anchored at {@code anchor} on {@code side} (empty for none). */
    private static List<Stroke> ghosts(Inscription ins, BlockPos anchor, Direction side) {
        if (ins.stencil == null) return List.of();
        for (Writ s : ins.stencil) if (s.side == side && s.anchor.equals(anchor)) return s.strokes;
        return List.of();
    }

    /** A grand writ's reading as last worked out for its page, and what it was worked out from (audit 2026-10-25, P3). */
    private record PageReading(int key, long at, Grand grand) {}

    private static final Map<Inscription, PageReading> PAGE_READINGS = new java.util.WeakHashMap<>();
    /** How long a page's reading stands with nothing carved or scraped (lost words and the wall round it can change). */
    private static final long PAGE_READING_TICKS = 40;

    /**
     * The grand writ's reading for its open page: worked out again only when a folio or the crown is carved or scraped,
     * the frame changes, or every couple of seconds, not on each of the page's four rebuilds a second per viewer.
     */
    private static Grand grandForPage(Inscription ins, ModuleKind kind, ServerLevel level, Shapes.Shape formed) {
        int key = java.util.Objects.hash(kind, formed.tier(), formed.size(), formed.blocks().size(), writKey(ins.writ));
        for (Writ w : ins.folios) key = 31 * key + writKey(w);
        long now = level.getGameTime();
        PageReading last = PAGE_READINGS.get(ins);
        if (last != null && last.key() == key && now - last.at() >= 0 && now - last.at() < PAGE_READING_TICKS) return last.grand();
        Grand g = grand(ins, kind, new WorksTerrain(level), formed);
        PAGE_READINGS.put(ins, new PageReading(key, now, g));
        return g;
    }

    private static int writKey(Writ w) {
        return w == null ? 0 : java.util.Objects.hash(w.anchor, w.side, w.strokes);
    }

    private static WritPanel.State state(ServerPlayer player, ServerLevel level, Found f) {
        Writ w = writ(f.ins(), f.which());
        List<Stroke> carved = w == null ? List.of() : w.strokes;
        Writs.Reading r;
        if (f.kind().grand()) {
            Grand g = grandForPage(f.ins(), f.kind(), level, f.formed());
            r = f.which() == 0 ? g.crown() : f.which() - 1 < g.folios().size() ? g.folios().get(f.which() - 1) : Writs.Reading.NONE;
        } else {
            r = read(f.ins(), f.kind(), new WorksTerrain(level), f.formed());
        }
        String block = String.valueOf(ForgeRegistries.BLOCKS.getKey(level.getBlockState(f.anchor()).getBlock()));
        byte[] marks = r.marks().length == carved.size() ? r.marks() : new byte[carved.size()];
        // A guttering word is gone from the page: its chamber stands blank for the word to be retraced from memory.
        int gutter = GrandRite.guttering(f.ins(), f.which());
        if (gutter >= 0 && gutter < carved.size()) {
            List<Stroke> shown = new ArrayList<>(carved);
            shown.remove(gutter);
            byte[] m = new byte[marks.length - 1];
            for (int i = 0, j = 0; i < marks.length; i++) if (i != gutter) m[j++] = marks[i];
            carved = shown;
            marks = m;
        }
        return new WritPanel.State(block, f.wall(), carved, marks, InscriptionService.heldAwl(player) != null,
                WorksAllies.ally(player.server, f.ins().owner, player), r.whole(), r.blots(), ghosts(f.ins(), f.anchor(), f.side()), gutter >= 0);
    }

    private static WritPage.State langState(ServerPlayer player, ServerLevel level, Found f) {
        Writ w = writ(f.ins(), f.which());
        Map<Long, Glyph> glyphs = glyphs(w, f.kind(), f.which() == 0 && f.ins().module != null ? f.ins().module.compoundKinds : Map.of());
        WritGrid grid = joined(w, glyphs, f.which() == 0 ? WritGrid.of(f.wall(), glyphs, KEYSTONE) : GrandLang.folio(f.wall(), glyphs));
        String block = String.valueOf(ForgeRegistries.BLOCKS.getKey(level.getBlockState(f.anchor()).getBlock()));
        ModuleState m = f.ins().module;
        boolean grand = f.kind().grand();
        int tier = grand ? Glyph.GRAND : f.formed().tier();
        Quill.Trace trace = m == null ? Quill.Trace.NONE : stepsOn(m.trace, m.langWhich, f.which());
        return new WritPage.State(block, f.wall(), w == null ? Map.of() : w.cells, glyphs, grid.seal(), tier, grand ? GrandLang.BEATS : beats(tier),
                InscriptionService.heldAwl(player) != null, WorksAllies.ally(player.server, f.ins().owner, player), trace,
                GrandRite.gutterCell(f.ins(), f.which()), grand && m != null ? verdictLine(m.verdict) : null, w == null ? Set.of() : w.great,
                stencil(player, f.kind(), tier), m == null || f.which() != 0 ? Map.of() : m.vessels, langGhosts(f));
    }

    /** A grand rubbing's glyphs for this wall, to trace (empty for none). */
    private static Map<Long, Stroke> langGhosts(Found f) {
        if (f.ins().stencil == null) return Map.of();
        BlockPos anchor = f.which() == 0 ? f.keyPos() : f.anchor();
        Direction side = f.which() == 0 ? f.keyFace() : f.side();
        for (Writ s : f.ins().stencil) if (s.lang && s.side == side && s.anchor.equals(anchor)) return s.cells;
        return Map.of();
    }

    // --- the Writ Stencil (design automation/writ-language) --------------------------------------------

    /** Under Player.PERSISTED_NBT_TAG (kept over death): every glyph word the player has cut by hand. */
    private static final String KNOWN = "RelicforgeGlyphsCut";

    private static CompoundTag persisted(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (!data.contains(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)) data.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
    }

    /** The glyph words {@code p} has cut by hand, in the order first cut. */
    static List<String> known(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        for (net.minecraft.nbt.Tag t : persisted(p).getList(KNOWN, net.minecraft.nbt.Tag.TAG_STRING)) out.add(t.getAsString());
        return out;
    }

    /** {@code p} has cut a stroke that reads as glyph {@code g}: their Stencil can stamp it from now on. */
    static void learn(ServerPlayer p, Glyph g) {
        if (g == null || g.word() == null) return;
        net.minecraft.nbt.ListTag list = persisted(p).getList(KNOWN, net.minecraft.nbt.Tag.TAG_STRING);
        for (net.minecraft.nbt.Tag t : list) if (t.getAsString().equals(g.word())) return;
        list.add(net.minecraft.nbt.StringTag.valueOf(g.word()));
        persisted(p).put(KNOWN, list);
    }

    /** The Stencil in {@code p}'s off hand as the page shows it, or null. */
    private static WritPage.Stencil stencil(ServerPlayer p, ModuleKind kind, int tier) {
        net.minecraft.world.item.ItemStack held = com.jams.relicforge.item.WritStencilItem.held(p);
        if (held.isEmpty()) return null;
        boolean refill = com.jams.relicforge.item.RelicShardItem.count(p.getInventory(), com.jams.relicforge.core.relic.Rarity.COMMON) > 0;
        return new WritPage.Stencil(com.jams.relicforge.item.WritStencilItem.ink(held),
                com.jams.relicforge.core.rune.works.WritStencil.palette(known(p), kind, tier, RelicContent.writs(), RelicContent.runes()), refill);
    }

    static Page page(ServerPlayer player, ServerLevel level, Found f, Map<String, String> view) {
        if (lang(f.ins(), f.kind())) return WritPage.page(langState(player, level, f), view);
        return WritPanel.page(state(player, level, f), view);
    }

    /** A writ-language writ's page action: a glyph cut in a cell, or scraped out of one. */
    private static void applyLang(ServerPlayer player, ServerLevel level, BlockPos pos, Found f, PanelAction action, Map<String, String> view) {
        WritPage.Change c = WritPage.apply(langState(player, level, f), action, view);
        if (c == null) return;
        Inscription ins = f.ins();
        switch (c.what()) {
            case "crumble" -> {
                InscriptionService.bar(player, Component.translatable("message.relicforge.rune.crumble." + c.value()));
                level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.4f, 1.6f);
            }
            case "refill" -> {
                // A Common shard fills a dry Stencil.
                var held = com.jams.relicforge.item.WritStencilItem.held(player);
                if (held.isEmpty()) return;
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    var st = inv.getItem(i);
                    if (com.jams.relicforge.item.RelicShardItem.rarity(st).filter(r -> r == com.jams.relicforge.core.relic.Rarity.COMMON).isEmpty()) continue;
                    st.shrink(1);
                    com.jams.relicforge.item.WritStencilItem.fill(held);
                    level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
                    return;
                }
            }
            case "retrace" -> {
                int bar = c.value().indexOf('|');
                // With a Stencil's ghost to trace by, the retrace spends a charge.
                var stencil = com.jams.relicforge.item.WritStencilItem.held(player);
                if (!stencil.isEmpty()) com.jams.relicforge.item.WritStencilItem.spend(stencil);
                GrandRite.retraceLang(player, level, f, Long.parseLong(c.value().substring(0, bar)), Stroke.decode(c.value().substring(bar + 1), WritPanel.LINE_CHARS));
            }
            case "cut", "great", "stamp" -> {
                int bar = c.value().indexOf('|');
                long key = Long.parseLong(c.value().substring(0, bar));
                Stroke st = Stroke.decode(c.value().substring(bar + 1), WritPanel.LINE_CHARS);
                Writ w = writ(ins, f.which());
                boolean fresh = w == null;
                if (fresh) w = f.which() == 0 ? Writ.lang(f.keyPos(), f.keyFace()) : Writ.lang(f.anchor(), f.side());
                BlockPos on = w.pos(WritGrid.spot(key));
                if (st == null || !WorksAllies.ally(player.server, ins.owner, player) || InscriptionService.heldAwl(player) == null
                        || !InscriptionService.mayCarve(player, level, f.keyPos()) || !InscriptionService.mayCarve(player, level, on)) {
                    InscriptionService.bar(player, Component.translatable("message.relicforge.rune.not_here"));
                    return;
                }
                if (!c.what().equals("great") && w.great.contains(WritJoins.face(key))) return; // under a great glyph
                if (c.what().equals("stamp") && (w.cells.containsKey(key) || !com.jams.relicforge.item.WritStencilItem.spend(com.jams.relicforge.item.WritStencilItem.held(player)))) {
                    InscriptionService.bar(player, Component.translatable("message.relicforge.writ.stencil_dry"));
                    return;
                }
                if (c.what().equals("great")) {
                    // A great glyph covers its whole face: every cell of it must be bare and carvable.
                    for (long k : WritJoins.cellsOf(key))
                        if (w.cells.containsKey(k) || !InscriptionService.mayCarve(player, level, w.pos(WritGrid.spot(k)))) return;
                    if (fresh && f.which() == 0) ins.writ = w;
                    else if (fresh) ins.folios.add(w);
                    w.cells.put(key, st);
                    w.great.add(key);
                    w.stamped.removeAll(WritJoins.cellsOf(key));
                    learn(player, RelicContent.writs().glyph(st, f.kind(), RelicContent.runes()));
                    w.cracked.removeAll(WritJoins.cellsOf(key));
                    player.getMainHandItem().hurtAndBreak(2, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                    level.playSound(null, on, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
                    com.jams.relicforge.journey.Journeys.touch(player, "writ");
                    changed(level, f);
                    return;
                }
                // Recutting a cracked glyph on mud costs the awl nothing.
                boolean mud = w.cracked.contains(key) && WritStone.of(String.valueOf(ForgeRegistries.BLOCKS.getKey(level.getBlockState(on).getBlock()))) == WritStone.MUD;
                if (fresh && f.which() == 0) ins.writ = w;
                else if (fresh) ins.folios.add(w);
                w.cells.put(key, st);
                w.cracked.remove(key);
                // Cut by hand, the player learns the glyph for their Stencil; stamped, it's marked as such.
                if (c.what().equals("stamp")) w.stamped.add(key);
                else {
                    w.stamped.remove(key);
                    learn(player, RelicContent.writs().glyph(st, f.kind(), RelicContent.runes()));
                }
                if (!mud) player.getMainHandItem().hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                level.playSound(null, on, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.7f);
                com.jams.relicforge.journey.Journeys.touch(player, "writ");
                changed(level, f);
            }
            case "scrape" -> {
                Writ w = writ(ins, f.which());
                long key = Long.parseLong(c.value());
                if (w == null || !WorksAllies.ally(player.server, ins.owner, player) || !InscriptionService.mayCarve(player, level, w.pos(WritGrid.spot(key)))) return;
                w.cells.remove(key);
                w.cracked.remove(key);
                w.great.remove(key);
                w.stamped.remove(key);
                if (w.empty()) drop(ins, w);
                level.playSound(null, w.pos(WritGrid.spot(key)), SoundEvents.GRAVEL_HIT, SoundSource.BLOCKS, 1f, 0.6f);
                changed(level, f);
            }
            default -> {
            }
        }
    }

    static void apply(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Found f, PanelAction action, Map<String, String> view) {
        if (lang(f.ins(), f.kind())) {
            applyLang(player, level, pos, f, action, view);
            return;
        }
        WritPanel.Change c = WritPanel.apply(state(player, level, f), action, view);
        if (c == null) return;
        Inscription ins = f.ins();
        switch (c.what()) {
            case "crumble" -> {
                InscriptionService.bar(player, Component.translatable("message.relicforge.rune.crumble." + c.value()));
                level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.4f, 1.6f);
            }
            case WritPanel.RETRACE -> GrandRite.retrace(player, level, f, Stroke.decode(c.value(), WritPanel.LINE_CHARS));
            case WritPanel.CARVE -> {
                // The carver's Crew and allies help cut a writ (audit Q8): the carving is still the carver's.
                if (!WorksAllies.ally(player.server, ins.owner, player) || InscriptionService.heldAwl(player) == null
                        || !InscriptionService.mayCarve(player, level, f.anchor()) || !InscriptionService.mayCarve(player, level, pos)) {
                    InscriptionService.bar(player, Component.translatable("message.relicforge.rune.not_here"));
                    return;
                }
                List<Stroke> draft = WritPanel.draft(view);
                Writ w = writ(ins, f.which());
                if (w == null) {
                    w = new Writ(f.anchor(), f.side());
                    if (f.which() == 0) ins.writ = w;
                    else ins.folios.add(w);
                }
                w.strokes.addAll(draft);
                WritPanel.clearDraft(view);
                player.getMainHandItem().hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.7f);
                com.jams.relicforge.journey.Journeys.touch(player, "writ");
                changed(level, f);
            }
            case WritPanel.SCRAPE -> {
                Writ w = writ(ins, f.which());
                if (!WorksAllies.ally(player.server, ins.owner, player) || w == null || w.strokes.isEmpty()
                        || !InscriptionService.mayCarve(player, level, pos)) return;
                w.strokes.remove(w.strokes.size() - 1);
                if (w.strokes.isEmpty()) drop(ins, w);
                level.playSound(null, pos, SoundEvents.GRAVEL_HIT, SoundSource.BLOCKS, 1f, 0.6f);
                changed(level, f);
            }
            default -> {
            }
        }
    }

    /** An emptied writ is gone: the crown's place stands empty, a folio leaves the list. */
    static void drop(Inscription ins, Writ w) {
        if (ins.writ == w) ins.writ = null;
        else ins.folios.remove(w);
    }

    /** Its writ changed: the module reads it again next cycle, and clients redraw it. */
    static void changed(ServerLevel level, Found f) {
        if (f.ins().module != null) f.ins().module.sinceShaped = WorksRules.RESHAPE_CYCLES;
        InscriptionData.get(level).setDirty();
        InscriptionService.sync(level, f.keyPos(), f.keyFace());
    }

    /** A block of a wall is gone: every line of a writ that ran over it goes too. */
    static void lose(ServerLevel level, BlockPos pos) {
        InscriptionData data = InscriptionData.get(level);
        Set<InscriptionData.Face> touched = new HashSet<>();
        for (InscriptionData.Face f : WorksRuntime.nearby(data, pos)) {
            Inscription ins = f.inscription();
            List<Writ> all = new ArrayList<>(ins.folios);
            if (ins.writ != null) all.add(0, ins.writ);
            boolean any = false;
            for (Writ w : all) {
                boolean lost = w.lang ? w.cells.keySet().removeIf(k -> w.pos(WritGrid.spot(k)).equals(pos)) : w.strokes.removeIf(s -> w.touches(pos, s));
                if (!lost) continue;
                if (w.empty()) drop(ins, w);
                any = true;
            }
            if (!any) continue;
            if (ins.module != null) ins.module.sinceShaped = WorksRules.RESHAPE_CYCLES;
            touched.add(f);
        }
        if (touched.isEmpty()) return;
        data.setDirty();
        for (InscriptionData.Face f : touched) InscriptionService.sync(level, f.pos(), f.face());
    }
}
