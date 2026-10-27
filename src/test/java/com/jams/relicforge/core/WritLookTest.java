package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.visual.QuillDemo;
import com.jams.relicforge.core.guide.visual.WritDemo;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GlyphArt;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritLook;
import com.jams.relicforge.core.rune.works.WritPage;
import com.jams.relicforge.core.rune.works.WritScene;
import com.jams.relicforge.core.rune.works.Writs;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/** How writ-language writs look in the world (writ visuals wave 1: cartouches, glow, distances). */
class WritLookTest {
    static final Stroke STROKE = Stroke.decode("0,0;1,0;1,1;0,2");

    @Test
    void detailFallsAwayWithDistanceAndTheSetting() {
        assertEquals(WritLook.Detail.FULL, WritLook.detail(10, WritLook.Setting.FULL));
        assertEquals(WritLook.Detail.NEAR, WritLook.detail(20, WritLook.Setting.FULL));
        assertEquals(WritLook.Detail.GROOVES, WritLook.detail(40, WritLook.Setting.FULL));
        assertEquals(WritLook.Detail.NEAR, WritLook.detail(4, WritLook.Setting.LOW));
        assertEquals(WritLook.Detail.GROOVES, WritLook.detail(4, WritLook.Setting.OFF));
    }

    @Test
    void cellsAndPathRoundTrip() {
        String cells = WritScene.encode(3, -2, Writs.LIT, 'm', STROKE) + "|" + WritScene.encode(1, 1, Writs.DIM | Writs.GREAT, 's', STROKE);
        List<WritScene.Cell> got = WritScene.cells(cells);
        assertEquals(2, got.size());
        assertEquals(new WritScene.Cell(3, -2, Writs.LIT, 'm', false, STROKE).look(), got.get(0).look());
        assertEquals(Writs.LIT, got.get(0).mark());
        assertFalse(got.get(0).great());
        assertTrue(got.get(1).great());
        assertEquals(Writs.DIM, got.get(1).mark());
        assertArrayEquals(new double[] {1.5, -1}, got.get(0).corner(), 1e-9);
        assertArrayEquals(new double[] {0, 0}, got.get(1).corner(), 1e-9, "a great glyph fills its block's face");
        List<WritScene.Beat> path = WritScene.path(WritScene.encode(0, 1, 2, 0.5) + ";" + WritScene.encode(1, 1, -1, 0));
        assertEquals(2, path.size());
        assertEquals(0.25, path.get(0).u(), 1e-9);
        assertEquals(0.75, path.get(0).v(), 1e-9);
        assertEquals(2, path.get(0).grade());
        assertEquals(0.5, path.get(0).cool(), 1e-9);
    }

    @Test
    void litCellsGlowAndColdOnesTakeTheWorldsLight() {
        List<WritLook.Part> lit = WritLook.parts(List.of(new WritScene.Cell(0, 0, Writs.LIT, 'v', false, STROKE)), 0x40C0FF);
        List<WritLook.Part> cold = WritLook.parts(List.of(new WritScene.Cell(0, 0, Writs.DIM, 'v', false, STROKE)), 0x40C0FF);
        assertTrue(lit.stream().anyMatch(p -> p.layer() == WritLook.Layer.GLOW));
        assertTrue(lit.stream().anyMatch(p -> p.layer() == WritLook.Layer.BRIGHT));
        assertTrue(cold.stream().noneMatch(p -> p.layer() != WritLook.Layer.BASE), "a cold cartouche is all lit by the world");
        assertTrue(lit.stream().anyMatch(WritLook.Part::fine), "ticks are fine detail");
        assertTrue(WritLook.bright(Writs.LIT) && WritLook.bright(Writs.HOT) && !WritLook.bright(Writs.DIM));
        assertEquals(WritLook.ICY, WritLook.fill(Writs.DIM, 0x40C0FF));
        assertEquals(0, WritLook.fill(Writs.DARK, 0x40C0FF));
        // Ticks drop out past the near range.
        long near = lit.stream().filter(p -> WritLook.shows(p, WritLook.Detail.NEAR)).count();
        assertTrue(near < lit.size() && near > 0);
    }

    @Test
    void aGutteringWordFlickers() {
        List<WritLook.Part> parts = WritLook.parts(List.of(new WritScene.Cell(0, 0, Writs.GUTTER, 'v', false, STROKE)), 0x40C0FF);
        assertTrue(parts.stream().anyMatch(WritLook.Part::flicker));
    }

    @Test
    void theCartoucheIsItsFrameAndItsGlyph() {
        List<GlyphArt.Prim> whole = GlyphArt.cartouche('m', STROKE, 0, 0, 20, 0x40C0FF);
        List<GlyphArt.Prim> frame = GlyphArt.frame('m', 0, 0, 20, 0xFF40C0FF);
        List<GlyphArt.Prim> glyph = GlyphArt.glyph(STROKE, 0, 0, 20, GlyphArt.INSET_FIT, 0x40C0FF, true);
        assertEquals(frame.size() + glyph.size(), whole.size());
        assertEquals(frame, whole.subList(0, frame.size()));
    }

    /** The world maps a whole wall through its anchor face (WritScene.world): its blocks must step the way the face's u and v run. */
    @Test
    void aWallIsOnePlane() {
        Cell anchor = new Cell(10, 64, -5);
        for (Side face : Side.values()) {
            String name = face.name().toLowerCase(Locale.ROOT);
            for (int[] s : new int[][] {{1, 0}, {0, 1}, {-2, 3}}) {
                Cell c = WritLattice.cell(anchor, face, new WritLattice.Spot(s[0], s[1]));
                double[] p = WritScene.world(name, s[0] + 0.5, s[1] + 0.5), q = Slate.point(name, 0.5, 0.5);
                assertEquals(c.x() - anchor.x(), p[0] - q[0], 1e-9, face + " u/v x");
                assertEquals(c.y() - anchor.y(), p[1] - q[1], 1e-9, face + " u/v y");
                assertEquals(c.z() - anchor.z(), p[2] - q[2], 1e-9, face + " u/v z");
            }
        }
    }

    @Test
    void theBooksSorterDrawsLitAndColdCells() throws Exception {
        List<com.jams.relicforge.core.data.PoolLoader.RawFile> data = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runes = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var writs = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        WritDemo.source(() -> runes, () -> writs);
        try {
            String[] s = QuillDemo.scene("sorter", 0);
            List<WritScene.Cell> cells = WritScene.cells(s[0]);
            assertTrue(cells.stream().anyMatch(c -> c.mark() == Writs.LIT));
            assertTrue(cells.stream().anyMatch(c -> c.mark() == Writs.DIM), "the stone branch is cold while ore runs");
            assertTrue(cells.stream().anyMatch(c -> c.look() == 'm'), "Is reads as a mark");
            assertTrue(cells.stream().anyMatch(c -> c.look() == 's'));
            assertTrue(WritScene.path(s[1]).size() >= 4);
        } finally {
            WritDemo.source(com.jams.relicforge.core.rune.RuneBook::new, () -> com.jams.relicforge.core.rune.works.WritBook.EMPTY);
        }
    }

    @Test
    void theThreadRunsBetweenCartouchesAndSkipsAGatesHop() {
        List<WritScene.Cell> cells = List.of(new WritScene.Cell(0, 0, Writs.LIT, 's', false, STROKE), new WritScene.Cell(0, 3, Writs.LIT, 'v', false, STROKE));
        // Up from the seal through two blank cells to the verb, then a hop (a Gate) across the wall.
        List<WritScene.Beat> path = List.of(new WritScene.Beat(0.25, 0.25, -1, 0), new WritScene.Beat(0.25, 0.75, -1, 0),
                new WritScene.Beat(0.25, 1.25, 1, 0.5), new WritScene.Beat(0.25, 1.75, 1, 0.6), new WritScene.Beat(2.25, 1.75, 1, 0.7));
        List<WritLook.Part> thread = WritLook.thread(cells, path, 0x40C0FF);
        List<GlyphArt.Line> bright = new ArrayList<>();
        for (WritLook.Part p : thread) if (p.layer() == WritLook.Layer.BRIGHT && p.prim() instanceof GlyphArt.Line l && !p.fine()) bright.add(l);
        assertEquals(3, bright.size(), "three steps along the wall, no line for the hop");
        // The first stretch starts at the seal's ring, not its middle.
        assertTrue(bright.get(0).y0() > 0.25 + 0.2, "drawn back out of the seal's cartouche");
        assertEquals(0.75, bright.get(1).y0(), 1e-9, "a blank cell's stretch runs from its middle");
        assertTrue(WritPage.threadWidth(1) > 1);
    }

    @Test
    void theBeadRunsThePathThenRests() {
        List<WritScene.Beat> path = List.of(new WritScene.Beat(0.25, 0.25, -1, 0, "minecraft:raw_iron"), new WritScene.Beat(0.25, 0.75, -1, 0, null),
                new WritScene.Beat(0.75, 0.75, -1, 0, null));
        double[] start = WritLook.bead(path, 0);
        assertArrayEquals(new double[] {0.25, 0.25}, new double[] {start[0], start[1]}, 1e-9);
        double[] half = WritLook.bead(path, 0.5 / WritLook.BEATS);
        assertEquals(0.5, half[1], 1e-9, "half way through its first beat, half way along");
        assertEquals("minecraft:raw_iron", WritLook.carried(path, 0.2 / WritLook.BEATS));
        assertNull(WritLook.bead(path, 2.5 / WritLook.BEATS), "it rests at the end");
        assertNotNull(WritLook.bead(path, (path.size() + WritLook.REST) / WritLook.BEATS), "and runs again");
        assertNull(WritLook.bead(path, -0.01), "a moment before the clock started it was resting from the last run");
        assertTrue(WritLook.sinceStart(path, 0.05) >= 0);
        List<WritLook.Part> running = WritLook.running(List.of(new WritScene.Cell(0, 0, Writs.LIT, 's', false, STROKE)), path, 0x40C0FF, 0.05);
        assertTrue(running.stream().anyMatch(p -> p.prim() instanceof GlyphArt.Annulus), "the seal rings out as it sets off");
    }

    @Test
    void stepsCarryTheItemInHand() throws Exception {
        List<com.jams.relicforge.core.data.PoolLoader.RawFile> data = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runes = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var writs = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        WritDemo.source(() -> runes, () -> writs);
        try {
            List<WritScene.Beat> path = WritScene.path(QuillDemo.scene("sorter", 0)[1]);
            assertTrue(path.stream().anyMatch(b -> "minecraft:raw_iron".equals(b.item())), "the bead carries the ore it took");
        } finally {
            WritDemo.source(com.jams.relicforge.core.rune.RuneBook::new, () -> com.jams.relicforge.core.rune.works.WritBook.EMPTY);
        }
    }

    @Test
    void theTrimFollowsTheWallRoundItsCorners() {
        // An L of three blocks: (0,0), (1,0) and (0,1), a glyph in each.
        List<WritScene.Cell> cells = List.of(new WritScene.Cell(0, 0, Writs.LIT, 'v', false, STROKE), new WritScene.Cell(2, 0, Writs.LIT, 'v', false, STROKE),
                new WritScene.Cell(0, 2, Writs.LIT, 'v', false, STROKE));
        List<WritLook.Part> trim = WritLook.trim(cells, List.of(), WritLook.BRASS);
        long sides = trim.stream().filter(p -> p.prim() instanceof GlyphArt.Line && !p.fine()).count();
        long rivets = trim.stream().filter(p -> p.prim() instanceof GlyphArt.Disc && !p.fine()).count();
        assertEquals(8, sides);
        assertEquals(5, rivets, "a rivet at each outer corner, none at the inner one");
        assertTrue(trim.stream().allMatch(p -> p.layer() == WritLook.Layer.BASE), "the trim is lit by the world");
        assertNotEquals(WritLook.BRASS, WritLook.trimOn(0x6A4FA0), "purpur works its colour into the brass");
    }

    @Test
    void aGreatGlyphWiresToItsNeighbours() {
        List<WritScene.Cell> cells = List.of(new WritScene.Cell(0, 0, Writs.LIT, 'v', true, STROKE), new WritScene.Cell(2, 0, Writs.LIT, 'v', false, STROKE),
                new WritScene.Cell(5, 0, Writs.LIT, 'v', false, STROKE));
        List<WritLook.Part> great = WritLook.great(cells, 0x40C0FF);
        assertTrue(great.stream().anyMatch(p -> p.prim() instanceof GlyphArt.Annulus a && a.r0() > 0.46), "a second ring round the great one");
        long dots = great.stream().filter(p -> p.prim() instanceof GlyphArt.Disc).count();
        assertTrue(dots > 0, "dotted wiring to the glyph beside it");
        assertTrue(great.stream().filter(p -> p.prim() instanceof GlyphArt.Disc d).allMatch(p -> ((GlyphArt.Disc) p.prim()).cx() < 1.5),
                "none to the glyph two blocks off");
    }

    @Test
    void dialectsDrawTheirOwnThreads() {
        List<WritScene.Cell> none = List.of();
        List<WritScene.Beat> run = List.of(new WritScene.Beat(0.25, 0.25, -1, 0), new WritScene.Beat(0.75, 0.25, -1, 0));
        long plain = WritLook.thread(none, run, 0x40C0FF).stream().filter(p -> p.layer() == WritLook.Layer.BRIGHT).count();
        long water = WritLook.thread(none, run, 0x40C0FF, "water").stream().filter(p -> p.layer() == WritLook.Layer.BRIGHT).count();
        assertEquals(1, plain);
        assertTrue(water > 3, "a water thread runs in waves");
        // A lightning writ leaps two cells a beat, and its leap is still thread, not a hop.
        List<WritScene.Beat> leap = List.of(new WritScene.Beat(0.25, 0.25, -1, 0), new WritScene.Beat(1.25, 0.25, -1, 0));
        assertTrue(WritLook.thread(none, leap, 0x40C0FF, "lightning").stream().anyMatch(p -> p.prim() instanceof GlyphArt.Line));
        assertTrue(WritLook.thread(none, leap, 0x40C0FF).stream().noneMatch(p -> p.prim() instanceof GlyphArt.Line), "elsewhere that's a hop");
    }

    @Test
    void aGatesHopIsADottedArcAndAVoidOneIsMirrored() {
        List<WritScene.Beat> hop = List.of(new WritScene.Beat(0.25, 0.25, -1, 0), new WritScene.Beat(2.25, 0.25, -1, 0));
        long dots = WritLook.thread(List.of(), hop, 0x40C0FF).stream().filter(p -> p.layer() == WritLook.Layer.BRIGHT).count();
        long mirrored = WritLook.thread(List.of(), hop, 0x40C0FF, "void").stream().filter(p -> p.layer() == WritLook.Layer.BRIGHT).count();
        assertTrue(dots >= 6);
        assertEquals(2 * dots, mirrored);
        assertTrue(WritLook.thread(List.of(), hop, 0x40C0FF, "void").stream()
                .anyMatch(p -> p.prim() instanceof GlyphArt.Disc d && (d.argb() & 0xFFFFFF) == WritLook.VOID));
    }

    @Test
    void theBeadSoundsWhatHappenedAtEachBeat() {
        List<WritScene.Beat> path = WritScene.path(String.join(";", WritScene.encode(0, 0, -1, 0, null, null), WritScene.encode(0, 1, -1, 0, "took", "minecraft:raw_iron"),
                WritScene.encode(0, 2, -1, 0, "worked", "minecraft:raw_iron"), WritScene.encode(0, 3, -1, 0, null, "minecraft:raw_iron"),
                WritScene.encode(0, 4, -1, 0, "gave", null)));
        assertEquals("took", path.get(1).note());
        assertEquals("minecraft:raw_iron", path.get(1).item());
        assertNull(path.get(0).note());
        double beat = 1 / WritLook.BEATS;
        assertEquals(List.of("writ_take", "writ_deed", "writ_tick", "writ_give"), WritLook.sounds(path, 0.5 * beat, 4.5 * beat));
        assertEquals(List.of("writ_cycle"), WritLook.sounds(path, (path.size() + WritLook.REST - 0.5) * beat, (path.size() + WritLook.REST + 0.5) * beat),
                "setting off again from the seal");
        assertTrue(WritLook.sounds(path, 5.2 * beat, 6.8 * beat).isEmpty(), "silent while it rests");
    }

    @Test
    void aWhiteHotCellCracksRed() {
        List<WritLook.Part> hot = WritLook.parts(List.of(new WritScene.Cell(0, 0, Writs.HOT, 'v', false, STROKE)), 0x40C0FF);
        List<WritLook.Part> lit = WritLook.parts(List.of(new WritScene.Cell(0, 0, Writs.LIT, 'v', false, STROKE)), 0x40C0FF);
        java.util.function.Predicate<WritLook.Part> crack = p -> p.prim() instanceof GlyphArt.Line l && (l.argb() & 0xFFFFFF) == WritLook.CRACK;
        assertTrue(hot.stream().filter(crack).count() >= 10);
        assertTrue(lit.stream().noneMatch(crack));
        assertEquals(hot.stream().filter(crack).toList().toString(),
                WritLook.parts(List.of(new WritScene.Cell(0, 0, Writs.HOT, 'v', false, STROKE)), 0x40C0FF).stream().filter(crack).toList().toString(),
                "the same cracks every time");
    }
}
