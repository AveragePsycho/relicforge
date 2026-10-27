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
}
