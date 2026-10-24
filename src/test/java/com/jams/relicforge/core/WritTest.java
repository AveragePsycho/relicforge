package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritExample;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.Writs;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Writs (design automation/inscriptions/writs-design.md): the words, the wall's lattice, and reading what's cut. */
class WritTest {
    private static final Path DATA = Path.of("src/main/resources/data/relicforge/relicforge");

    static WritBook shipped() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        for (String dir : List.of("writ", "writ_mark")) {
            try (var list = Files.list(DATA.resolve(dir))) {
                for (Path f : list.sorted().toList()) files.add(new PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        WritBook.Result r = WritBook.load(files);
        assertEquals(List.of(), r.errors());
        return r.book();
    }

    /** A square wall of spots, {@code half} blocks each way from the anchor. */
    static Set<WritLattice.Spot> square(int half) {
        Set<WritLattice.Spot> out = new LinkedHashSet<>();
        for (int a = -half; a <= half; a++) for (int b = -half; b <= half; b++) out.add(new WritLattice.Spot(a, b));
        return out;
    }

    /** A wheel's disc, as Shapes.inDisc lays it. */
    static Set<WritLattice.Spot> disc(int r) {
        Set<WritLattice.Spot> out = new LinkedHashSet<>();
        for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) if (r == 1 || a * a + b * b <= r * r + r) out.add(new WritLattice.Spot(a, b));
        return out;
    }

    @Test
    void marksAreTheirOwnShapesAndEveryModuleHasWords() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = shipped();
        assertEquals(21, book.marks().size());
        Set<String> shapes = new HashSet<>();
        for (RuneDef r : runes.all()) shapes.add(r.shape());
        for (WritBook.Mark m : book.marks().values()) {
            assertNull(Stroke.draw(m.shape(), new Hex(0, 0), 0).problem(), m.id());
            assertTrue(shapes.add(m.shape()), m.id() + " shares a shape");
            assertNull(runes.get(m.id()), m.id() + " shares a rune's id");
        }
        for (String t : WritBook.TIERS) assertNotNull(book.mark("matter", t), t);
        for (String e : Stats.ELEMENTS) assertNotNull(book.mark("element", e), e);
        for (ModuleKind k : ModuleKind.ordinary()) {
            assertTrue(book.has(k), k.id);
            assertNotNull(Writs.seal(k, runes), k.id);
            for (String w : book.entry(k).deed()) {
                RuneDef r = runes.get(w);
                assertNotNull(r, k.id + " deed " + w);
                assertNull(ModuleKind.byId(r.type()), k.id + " deed " + w + " is a module's rune");
            }
            WritBook.Entry e = book.entry(k);
            for (String w : List.of(e.takes(), e.gives())) assertNotNull(runes.get(w), k.id + " " + w);
        }
    }

    @Test
    void everyGuideWritReadsWhole() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = shipped();
        for (ModuleKind k : ModuleKind.ordinary()) {
            for (int tier = 0; tier <= 2; tier++) {
                for (String el : new String[] {null, "fire"}) {
                    Writs.Spec spec = Writs.Spec.of(k, tier, el, book, runes);
                    List<Stroke> writ = WritExample.of(spec, book, runes);
                    Writs.Reading r = Writs.read(writ, square(6), spec, book, runes);
                    String what = k.id + " tier " + tier + " " + el + " " + r;
                    assertTrue(r.whole(), what);
                    assertEquals(0, r.blots(), what);
                    assertFalse(r.stale(), what);
                    assertEquals(spec.words(), r.words(), what);
                    for (byte b : r.marks()) assertEquals(Writs.LIT, b, what);
                }
            }
        }
    }

    @Test
    void guideWritsFitTheirWheels() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = shipped();
        // A Crude writ fits a 3-wide wheel, a Tempered one a 5-wide wheel, a Resonant one a 7-wide square of frame.
        List<Set<WritLattice.Spot>> walls = List.of(disc(1), disc(2), square(3));
        for (int tier = 0; tier <= 2; tier++) {
            Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, tier, null, book, runes);
            Writs.Reading r = Writs.read(WritExample.of(spec, book, runes), walls.get(tier), spec, book, runes);
            assertTrue(r.whole(), "tier " + tier + " " + r);
        }
        // But a Tempered writ doesn't fit a 3-wide wheel: off the stone, its lines are blots.
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 1, null, book, runes);
        assertFalse(Writs.read(WritExample.of(spec, book, runes), disc(1), spec, book, runes).whole());
    }

    @Test
    void tellsWhatsWrong() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = shipped();
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 1, "earth", book, runes);
        List<Stroke> writ = WritExample.of(spec, book, runes);
        // The ring left out: the seal and hub light, nothing past them does.
        List<Stroke> noRing = new ArrayList<>(writ);
        noRing.remove(2);
        Writs.Reading r = Writs.read(noRing, square(6), spec, book, runes);
        assertFalse(r.whole());
        assertTrue(r.hub());
        assertFalse(r.ring());
        assertEquals(Writs.LIT, r.marks()[0]);
        assertEquals(Writs.DARK, r.marks()[4]);
        // A wrong word cracks, the rest stay lit.
        Writs.Spec wrong = Writs.Spec.of(ModuleKind.MILL, 1, "earth", book, runes);
        // A mill's writ on a crush seal doesn't read: the seal isn't the module's.
        assertFalse(Writs.read(writ, square(6), wrong, book, runes).seal());
        List<Stroke> swapped = new ArrayList<>(writ);
        int deed2 = 3 + 6 + 2; // seal, hub, ring, six spokes, then the words: the third is the second deed word
        Writs.Spec millDeed = Writs.Spec.of(ModuleKind.MILL, 1, "earth", book, runes);
        swapped.set(deed2, WritExample.of(new Writs.Spec(spec.seal(), 1, millDeed.words(), 5), book, runes).get(deed2));
        r = Writs.read(swapped, square(6), spec, book, runes);
        assertFalse(r.whole());
        assertEquals(Writs.CRACKED, r.marks()[deed2]);
        assertEquals("slow", r.words().get(2));
        // The focus swapped for fire: the earth word dims and the module runs plain, but it still wakes.
        Writs.Spec fire = Writs.Spec.of(ModuleKind.CRUSH, 1, "fire", book, runes);
        r = Writs.read(writ, square(6), fire, book, runes);
        assertTrue(r.whole());
        assertTrue(r.stale());
        assertEquals(Writs.DIM, r.marks()[writ.size() - 1]);
        // A stray line inside is a blot: it still wakes, at a tenth more Mana.
        List<Stroke> blotted = new ArrayList<>(writ);
        blotted.add(Stroke.draw("www", new Hex(-1, 4), 0));
        r = Writs.read(blotted, square(6), spec, book, runes);
        assertTrue(r.whole(), r.toString());
        assertEquals(1, r.blots());
        assertEquals(1.1, r.cost(), 1e-9);
        assertEquals(Writs.BLOT, r.marks()[blotted.size() - 1]);
        // Too small a ring stays dim, and nothing wakes.
        List<Stroke> small = new ArrayList<>(writ);
        small.set(2, WritExample.hexagon(5));
        r = Writs.read(small, square(6), spec, book, runes);
        assertFalse(r.whole());
        // One spoke short: the spokes dim and the chambers stay dark.
        List<Stroke> fewer = new ArrayList<>(writ);
        fewer.remove(3);
        r = Writs.read(fewer, square(6), spec, book, runes);
        assertFalse(r.whole());
        assertEquals(5, r.spokes());
        assertEquals(Writs.DIM, r.marks()[3]);
        assertTrue(r.words().isEmpty());
    }

    @Test
    void wallsAreOpenFrameJoinedToTheModule() {
        WorksTest.World w = new WorksTest.World();
        // A 3-wide wheel facing up, and a tablet of frame beside it in the same plane.
        w.box(-1, 0, -1, 1, 0, 1, 0);
        w.box(2, 0, -1, 3, 0, 1, 0);
        Set<Cell> module = new HashSet<>();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) module.add(new Cell(x, 0, z));
        Set<WritLattice.Spot> wall = WritLattice.wall(w, new Cell(0, 0, 0), Side.UP, module);
        assertEquals(15, wall.size());
        // Cut from the tablet, it's the same wall.
        assertEquals(15, WritLattice.wall(w, new Cell(3, 0, 0), Side.UP, module).size());
        // Covered blocks aren't part of it.
        w.put(3, 1, 0, com.jams.relicforge.core.rune.works.Terrain.Kind.SOLID);
        assertEquals(14, WritLattice.wall(w, new Cell(0, 0, 0), Side.UP, module).size());
        // Frame that doesn't touch the module holds no writ for it.
        w.box(10, 0, 10, 12, 0, 12, 0);
        assertTrue(WritLattice.wall(w, new Cell(11, 0, 11), Side.UP, module).isEmpty());
        // Spots map back to blocks both ways.
        WritLattice.Spot s = WritLattice.spot(new Cell(0, 0, 0), Side.NORTH, new Cell(-2, -1, 0));
        assertEquals(new WritLattice.Spot(2, 1), s);
        assertEquals(new Cell(-2, -1, 0), WritLattice.cell(new Cell(0, 0, 0), Side.NORTH, s));
    }

    @Test
    void writPagePencilsThenCarves() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = shipped();
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 0, null, book, runes);
        List<Stroke> writ = WritExample.of(spec, book, runes);
        com.jams.relicforge.core.rune.works.WritPanel.State s = new com.jams.relicforge.core.rune.works.WritPanel.State("minecraft:stone", disc(1),
                List.of(), new byte[0], true, true, false, 0);
        java.util.Map<String, String> view = new java.util.HashMap<>();
        // The ring is longer than any slate stroke, and closes on itself: it pencils in.
        assertNull(com.jams.relicforge.core.rune.works.WritPanel.apply(s, new com.jams.relicforge.core.ui.panel.PanelAction(
                com.jams.relicforge.core.rune.works.WritPanel.PAGE, com.jams.relicforge.core.rune.works.WritPanel.WRIT, writ.get(2).encode()), view));
        assertEquals(1, com.jams.relicforge.core.rune.works.WritPanel.draft(view).size());
        // A line off the wall crumbles.
        var off = com.jams.relicforge.core.rune.works.WritPanel.apply(s, new com.jams.relicforge.core.ui.panel.PanelAction(
                com.jams.relicforge.core.rune.works.WritPanel.PAGE, com.jams.relicforge.core.rune.works.WritPanel.WRIT, WritExample.hexagon(9).encode()), view);
        assertEquals("off_wall", off.value());
        var page = com.jams.relicforge.core.rune.works.WritPanel.page(s, view);
        assertNull(new com.jams.relicforge.core.ui.panel.PanelAction(com.jams.relicforge.core.rune.works.WritPanel.PAGE,
                com.jams.relicforge.core.rune.works.WritPanel.CARVE, "").check(new com.jams.relicforge.core.ui.panel.Panel("x",
                com.jams.relicforge.core.ui.panel.Txt.lit("x"), 0, List.of(page))));
        assertEquals(com.jams.relicforge.core.rune.works.WritPanel.CARVE, com.jams.relicforge.core.rune.works.WritPanel.apply(s,
                new com.jams.relicforge.core.ui.panel.PanelAction(com.jams.relicforge.core.rune.works.WritPanel.PAGE,
                        com.jams.relicforge.core.rune.works.WritPanel.CARVE, ""), view).what());
    }
}
