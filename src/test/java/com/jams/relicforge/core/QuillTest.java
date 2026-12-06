package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneData;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritLattice;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The writ language's reader (design automation/writ-language): the doc's three example writs and every glyph. */
class QuillTest {
    /** A hand: so many of an item, of a kind. */
    static final class Hand {
        String item, kind;
        int n;

        Hand(String item, String kind, int n) {
            this.item = item;
            this.kind = kind;
            this.n = n;
        }
    }

    /** A Crusher in miniature: Deed I crushes ore to twice as much grit, Deed II grinds stone to sand. */
    static class Mill implements Quill.Machine<Hand> {
        final Deque<Hand> waiting = new ArrayDeque<>();
        final Map<Integer, List<String>> out = new HashMap<>();
        final List<Quill.Bend> bends = new ArrayList<>();
        int room = 99;

        Mill feed(String item, String kind, int n) {
            waiting.add(new Hand(item, kind, n));
            return this;
        }

        public int waiting() {
            return waiting.size();
        }

        public Hand take(int port) {
            return waiting.poll();
        }

        public String deed(Hand h, int which, Quill.Bend bend) {
            bends.add(bend);
            if (which == 0 && h.kind.equals("ore")) {
                h.item = "grit";
                h.kind = "grit";
                h.n *= 2;
                return null;
            }
            if (which == 2 && h.kind.equals("ore")) {
                h.item = "dust";
                h.kind = "dust";
                return null;
            }
            if (which == 1 && h.kind.equals("stone")) {
                h.item = "sand";
                h.kind = "sand";
                return null;
            }
            return "cant_work";
        }

        public boolean give(Hand h, int port) {
            if (room <= 0) return false;
            room--;
            out.computeIfAbsent(port, k -> new ArrayList<>()).add(h.n + " " + h.item);
            return true;
        }

        public boolean is(Hand h, String kind) {
            return h.kind.equals(kind);
        }

        public Hand split(Hand h) {
            if (h.n < 2) return null;
            int half = h.n / 2;
            h.n -= half;
            return new Hand(h.item, h.kind, half);
        }

        public void putBack(Hand h) {
            waiting.addFirst(h);
        }

        public String name(Hand h) {
            return h.item + " x" + h.n;
        }

        final Map<Long, Integer> vessels = new HashMap<>(), rings = new HashMap<>();
        final Deque<Hand> shelf = new ArrayDeque<>();
        final int[] bells = new int[7];
        int signal, gauge;

        public int count(Hand h) {
            return h.n;
        }

        public Hand part(Hand h, int n) {
            if (n <= 0 || n >= h.n) return null;
            h.n -= n;
            return new Hand(h.item, h.kind, n);
        }

        public int gauge() {
            return gauge;
        }

        public int signal(int writ, long cell) {
            return signal;
        }

        public void ring(int writ, long cell, int power) {
            rings.put(cell, power);
        }

        public int bell(int n) {
            return bells[n];
        }

        public void ringBell(int n, int value) {
            bells[n] = value;
        }

        public int vessel(int writ, long cell) {
            return vessels.getOrDefault(cell, 0);
        }

        public void vessel(int writ, long cell, int value) {
            vessels.put(cell, value);
        }

        public boolean stow(Hand h) {
            if (shelf.size() >= 4) return false;
            shelf.push(h);
            return true;
        }

        public Hand fetch() {
            return shelf.poll();
        }

        public int shelf() {
            return shelf.size();
        }

        public boolean same(Hand h) {
            return !shelf.isEmpty() && shelf.peek().item.equals(h.item);
        }

        double charge = 100, vented;

        public double draw(double want) {
            double got = Math.min(want, charge);
            charge -= got;
            return got;
        }

        public void vent(double mana) {
            vented += mana;
        }
    }

    private static Glyph g(Glyph.Op op) {
        return new Glyph(op, 0, null, tierOf(op), op.name().toLowerCase());
    }

    private static int tierOf(Glyph.Op op) {
        return switch (op) {
            case IS, MARK, NUM, AGAIN, HUSH, TALLY, ADD, LESS, OVER, VESSEL, STOW, FETCH, RING, DRAW, PRESS, VENT, THIRD -> Glyph.TEMPERED;
            case SPLIT, IMBUE, HASTE, THRIFT, GATE, WEIGH, SKIP, BELL -> Glyph.RESONANT;
            default -> Glyph.CRUDE;
        };
    }

    /**
     * A grid from the doc's notation, one row per string: S seal, T Take, G Give, 1 and 2 the deeds, &gt; Right, &lt; Left,
     * E End, ? Is, o the Ore mark, s the Stone mark, I to IV numerals, h Hush, A Again, ~ Imbue, f the Fire mark,
     * = a Gate, / Split, + Haste, - Thrift, TL Tally, AD Add, LS Less, OV Over, WG Weigh, VS Vessel, SK Skip, ST Stow, FT Fetch,
     * R Ring, B Bell, DR Draw, PR Press, VT Vent, 3D Deed III, mh mw mm mt ms mf the hand/wait/mana/heat/signal/shelf marks, . an empty cell. The wall is just big
     * enough to hold it.
     */
    static WritGrid grid(String... rows) {
        Map<Long, Glyph> glyphs = new HashMap<>();
        Set<WritLattice.Spot> wall = new LinkedHashSet<>();
        WritLattice.Spot key = null;
        for (int r = 0; r < rows.length; r++) {
            String[] t = rows[r].trim().split("\\s+");
            for (int c = 0; c < t.length; c++) {
                wall.add(new WritLattice.Spot(Math.floorDiv(c, 2), Math.floorDiv(r, 2)));
                Glyph gl = switch (t[c]) {
                    case "S" -> g(Glyph.Op.SEAL);
                    case "T" -> g(Glyph.Op.TAKE);
                    case "G" -> g(Glyph.Op.GIVE);
                    case "1" -> new Glyph(Glyph.Op.DEED, 0, null, 0, "struck");
                    case "2" -> new Glyph(Glyph.Op.DEED, 1, null, 0, "pressure");
                    case ">" -> g(Glyph.Op.RIGHT);
                    case "<" -> g(Glyph.Op.LEFT);
                    case "E" -> g(Glyph.Op.END);
                    case "?" -> g(Glyph.Op.IS);
                    case "o" -> new Glyph(Glyph.Op.MARK, 0, "ore", 1, "ore");
                    case "s" -> new Glyph(Glyph.Op.MARK, 0, "stone", 1, "stone");
                    case "f" -> new Glyph(Glyph.Op.MARK, 0, "fire", 2, "el_fire");
                    case "I", "II", "III", "IV" -> new Glyph(Glyph.Op.NUM, t[c].equals("IV") ? 4 : t[c].length(), null, 1, "num");
                    case "h" -> g(Glyph.Op.HUSH);
                    case "A" -> g(Glyph.Op.AGAIN);
                    case "~" -> g(Glyph.Op.IMBUE);
                    case "=" -> g(Glyph.Op.GATE);
                    case "/" -> g(Glyph.Op.SPLIT);
                    case "+" -> g(Glyph.Op.HASTE);
                    case "-" -> g(Glyph.Op.THRIFT);
                    case "TL" -> g(Glyph.Op.TALLY);
                    case "AD" -> g(Glyph.Op.ADD);
                    case "LS" -> g(Glyph.Op.LESS);
                    case "OV" -> g(Glyph.Op.OVER);
                    case "WG" -> g(Glyph.Op.WEIGH);
                    case "VS" -> g(Glyph.Op.VESSEL);
                    case "SK" -> g(Glyph.Op.SKIP);
                    case "ST" -> g(Glyph.Op.STOW);
                    case "FT" -> g(Glyph.Op.FETCH);
                    case "R" -> g(Glyph.Op.RING);
                    case "B" -> g(Glyph.Op.BELL);
                    case "DR" -> g(Glyph.Op.DRAW);
                    case "PR" -> g(Glyph.Op.PRESS);
                    case "VT" -> g(Glyph.Op.VENT);
                    case "3D" -> g(Glyph.Op.THIRD);
                    case "mh", "mw", "mm", "mt", "ms", "mf" -> {
                        String of = Map.of("mh", "hand", "mw", "wait", "mm", "mana", "mt", "heat", "ms", "signal", "mf", "shelf").get(t[c]);
                        yield new Glyph(Glyph.Op.MARK, 0, of, 1, of);
                    }
                    default -> null;
                };
                if (gl == null) continue;
                glyphs.put(WritGrid.key(c, r), gl);
                if (gl.op() == Glyph.Op.SEAL) key = new WritLattice.Spot(Math.floorDiv(c, 2), Math.floorDiv(r, 2));
            }
        }
        return WritGrid.of(wall, glyphs, key);
    }

    @Test
    void aFirstCrusherTakesCrushesAndGivesThenRunsOffTheTop() {
        WritGrid w = grid(
                ". . G . . .",
                ". . 1 . . .",
                ". . T . . .",
                ". . S . . .",
                ". . . . . .",
                ". . . . . .");
        Mill m = new Mill().feed("raw_iron", "ore", 8);
        Quill.Trace t = Quill.run(w, m, Glyph.CRUDE, 16, null);
        assertEquals(List.of("16 grit"), m.out.get(0));
        assertEquals("edge", t.ended());
        assertNull(t.error());
        assertEquals(4 * Quill.INK, t.ink(), 1e-9, "four glyphs stepped on");
        assertEquals(4, t.beats());
        assertEquals("took", t.steps().get(1).note());
        assertEquals("worked", t.steps().get(2).note());
    }

    @Test
    void theSorterSendsOreRightAndStoneOn() {
        WritGrid w = grid(
                ". . . . II . . . .",
                ". . . . G  . . . .",
                ". . . . 2  . . . .",
                ". . . . o  1 G I E",
                ". . . . ?  . . . .",
                ". . . . T  . . . .",
                ". . . . S  . . . .");
        Mill ore = new Mill().feed("raw_iron", "ore", 8);
        Quill.Trace a = Quill.run(w, ore, Glyph.TEMPERED, 32, null);
        assertEquals(List.of("16 grit"), ore.out.get(1));
        assertEquals("end", a.ended());
        assertEquals(8 * Quill.INK, a.ink(), 1e-9, "the doc's count: the ore path steps on 8 glyphs");
        Mill stone = new Mill().feed("cobblestone", "stone", 4);
        Quill.Trace b = Quill.run(w, stone, Glyph.TEMPERED, 32, null);
        assertEquals(List.of("4 sand"), stone.out.get(2));
        assertEquals("edge", b.ended());
        assertEquals(7 * Quill.INK, b.ink(), 1e-9, "and the stone path on 7");
    }

    @Test
    void aLeanFireCrusherHushesWhenIdleAndBatchesWithItsElement() {
        WritGrid w = grid(
                ". . . . . . . . . . . . . .",
                ". . . . . > ~ f A III 1 G E",
                ". . . . . T . . . . . . . .",
                ". . . . . h . . . . . . . .",
                ". . . . . S . . . . . . . .");
        Mill idle = new Mill();
        Quill.Trace quiet = Quill.run(w, idle, Glyph.RESONANT, 64, "fire");
        assertTrue(quiet.hushed());
        assertEquals(0, quiet.ink(), 1e-9, "an idle machine costs nothing");
        Mill busy = new Mill().feed("raw_gold", "ore", 4);
        Quill.Trace t = Quill.run(w, busy, Glyph.RESONANT, 64, "fire");
        assertEquals("end", t.ended());
        assertEquals(new Quill.Bend(4, "fire", 1, 1), busy.bends.get(0), "Again III works it four times, bent with fire");
        Mill water = new Mill().feed("raw_gold", "ore", 4);
        Quill.run(w, water, Glyph.RESONANT, 64, "water");
        assertNull(water.bends.get(0).element(), "Imbue reads dim with another relic: no bend");
    }

    @Test
    void glyphsAboveTheFrameReadAsNothingAndSaySo() {
        WritGrid w = grid(
                ". h .",
                ". T .",
                ". S .");
        Quill.Trace t = Quill.run(w, new Mill().feed("raw_iron", "ore", 1), Glyph.CRUDE, 16, null);
        assertEquals("tier", t.error());
        assertEquals(2, t.errorStep());
        assertEquals(2 * Quill.INK, t.ink(), 1e-9, "an unread glyph costs no ink");
    }

    @Test
    void whatsStillInHandGoesBackAndTheCycleSaysSo() {
        WritGrid w = grid(
                ". E .",
                ". T .",
                ". S .");
        Mill m = new Mill().feed("raw_iron", "ore", 3);
        Quill.Trace t = Quill.run(w, m, Glyph.CRUDE, 16, null);
        assertEquals("end", t.ended());
        assertEquals("raw_iron x3", t.holding());
        assertEquals(1, m.waiting(), "nothing is lost");
    }

    @Test
    void aDeedThatCantWorkTheHandNamesTheStep() {
        WritGrid w = grid(
                ". G .",
                ". 1 .",
                ". T .",
                ". S .");
        Quill.Trace t = Quill.run(w, new Mill().feed("cobblestone", "stone", 1), Glyph.CRUDE, 16, null);
        assertEquals("cant_work", t.error());
        assertEquals(Glyph.Op.DEED, t.steps().get(t.errorStep()).op());
    }

    @Test
    void beatsRunOut() {
        WritGrid w = grid(
                "> . . >",
                ". . . .",
                "S . . .",
                "> . . >");
        Quill.Trace t = Quill.run(w, new Mill(), Glyph.CRUDE, 16, null);
        assertEquals("beats", t.ended());
        assertEquals(16, t.beats());
        assertTrue(t.heat().values().stream().anyMatch(n -> n > 1), "a loop steps on cells more than once");
    }

    @Test
    void gatesHopAndSplitsMakeTwoQuills() {
        WritGrid gate = grid(
                ". . . G",
                ". . . 1",
                "= . . =",
                "T . . .",
                "S . . .");
        Mill m = new Mill().feed("raw_iron", "ore", 2);
        Quill.Trace t = Quill.run(gate, m, Glyph.RESONANT, 64, null);
        assertEquals(List.of("4 grit"), m.out.get(0));
        WritGrid split = grid(
                ". . . . .",
                "G . / . G",
                ". . T . .",
                ". . S . .");
        Mill s = new Mill().feed("raw_iron", "ore", 6);
        Quill.Trace u = Quill.run(split, s, Glyph.RESONANT, 64, null);
        assertEquals(2, s.out.get(0).size(), "each half given at its own Give");
        assertTrue(u.steps().stream().anyMatch(st -> st.quill() == 1));
    }

    @Test
    void noSealNoRun() {
        Quill.Trace t = Quill.run(grid(". T .", ". . ."), new Mill(), Glyph.CRUDE, 16, null);
        assertEquals("no_seal", t.ended());
        assertTrue(t.steps().isEmpty());
    }

    // --- the shipped glyphs ------------------------------------------------------------------------------

    static List<PoolLoader.RawFile> data() throws IOException {
        List<PoolLoader.RawFile> data = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        return data;
    }

    @Test
    void shippedGlyphsLoadAndReadTheirOwnShapesOnly() throws IOException {
        List<PoolLoader.RawFile> data = data();
        RuneBook runes = RuneData.load(data).book();
        WritBook.Result loaded = WritBook.load(data);
        assertTrue(loaded.errors().isEmpty(), loaded.errors().toString());
        WritBook book = loaded.book();
        assertEquals(51, book.glyphs().size());
        // A glyph named like a rune would stand in for that word wherever a word is looked up by name (a grand writ's
        // words, the Writ Stencil's palette). Split was named first and stays.
        for (String id : book.glyphs().keySet()) if (!id.equals("split")) assertNull(runes.get(id), id + " is also a rune's name");
        Set<String> seen = new HashSet<>();
        for (WritBook.GlyphDef d : book.glyphs().values()) {
            Stroke s = Stroke.draw(d.shape(), new Hex(0, 0), 0);
            assertNull(runes.read(s), d.id() + " reads as a rune");
            assertTrue(seen.add(s.canonical()), d.id() + " shares a shape");
            Glyph g = book.glyph(s, ModuleKind.CRUSH, runes);
            assertNotNull(g, d.id());
            assertEquals(d.op(), g.op(), d.id());
            // Turned and drawn from the other end, it's the same glyph.
            Stroke turned = Stroke.draw(Stroke.reversed(d.shape()), new Hex(2, -1), 3);
            assertEquals(d.op(), book.glyph(turned, ModuleKind.CRUSH, runes).op(), d.id() + " turned");
        }
        // A Crusher's own runes: its seal, Struck and Pressure, Intake and Outflow.
        assertEquals(Glyph.Op.SEAL, read(book, runes, runes.get("crush").shape()).op());
        assertEquals(new Glyph(Glyph.Op.DEED, 0, null, 0, "struck"), read(book, runes, runes.get("struck").shape()));
        assertEquals(1, read(book, runes, runes.get("pressure").shape()).arg());
        assertEquals(Glyph.Op.TAKE, read(book, runes, runes.get("intake").shape()).op());
        assertEquals(Glyph.Op.GIVE, read(book, runes, runes.get("outflow").shape()).op());
        assertEquals("fire", read(book, runes, book.shape("el_fire", runes)).of());
        assertNull(read(book, runes, "qwqwqwq"), "a scratch");
    }

    private static Glyph read(WritBook book, RuneBook runes, String shape) {
        return book.glyph(Stroke.draw(shape, new Hex(0, 0), 0), ModuleKind.CRUSH, runes);
    }
}
