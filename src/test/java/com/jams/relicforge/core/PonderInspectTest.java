package com.jams.relicforge.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.guide.demo.AwlDemo;
import com.jams.relicforge.core.guide.demo.BuildDemo;
import com.jams.relicforge.core.guide.demo.Inspect;
import com.jams.relicforge.core.guide.demo.InspectText;
import com.jams.relicforge.core.guide.visual.WritDemo;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneData;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritScene;
import com.jams.relicforge.core.rune.works.Writs;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf795: Ponder's identify mode finds the carved face under the cursor, and every rune and glyph it names has its words. */
class PonderInspectTest {
    static RuneBook runes;
    static WritBook writs;
    static Map<String, String> lang;

    @BeforeAll
    static void load() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) files.add(new PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        runes = RuneData.load(files).book();
        writs = WritBook.load(files).book();
        WritDemo.source(() -> runes, () -> writs);
        lang = new Gson().fromJson(Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json")),
                new TypeToken<Map<String, String>>() {}.getType());
    }

    @AfterAll
    static void reset() {
        WritDemo.source(RuneBook::new, () -> WritBook.EMPTY);
    }

    private static void said(List<InspectText.Line> lines, String what) {
        assertFalse(lines.isEmpty(), what + " says something");
        for (InspectText.Line l : lines) {
            assertTrue(lang.containsKey(l.key()), what + ": " + l.key() + " is in the lang file");
            for (String a : l.args()) if (!a.startsWith("=")) assertTrue(lang.containsKey(a), what + ": " + a + " is in the lang file");
        }
    }

    @Test
    void everyGlyphHasANameAndSaysWhatItDoes() {
        for (WritBook.GlyphDef g : writs.glyphs().values()) {
            Glyph glyph = new Glyph(g.op(), g.arg(), g.of(), g.tier(), g.id());
            assertTrue(lang.containsKey(InspectText.does(glyph)), g.id() + ": " + InspectText.does(glyph));
            assertTrue(lang.containsKey(com.jams.relicforge.core.rune.works.WritPage.name(g.op(), g.id())), g.id() + "'s name");
        }
        for (Glyph.Op op : List.of(Glyph.Op.SEAL, Glyph.Op.DEED, Glyph.Op.TAKE, Glyph.Op.GIVE))
            assertTrue(lang.containsKey(InspectText.does(new Glyph(op, 0, null, Glyph.CRUDE, "crush"))), op + " says what it does");
    }

    @Test
    void theScenesWritsNameEveryCell() {
        for (String name : List.of("first", "first_wrong", "sorter", "counter_many", "memory_3", "signal_on", "coil")) {
            String cells = AwlDemo.writ(name, true)[0];
            List<WritScene.Cell> all = WritScene.cells(cells);
            for (int i = 0; i < all.size(); i++) said(InspectText.writ(cells, i, 0, 0, runes, writs), name + " cell " + i);
            said(InspectText.writ(cells, -1, 0.5, 0.5, runes, writs), name + " seal block");
        }
        // The wrong writ: Hush reads cracked, the stray stroke as a scratch.
        String cells = AwlDemo.writ("first_wrong", true)[0];
        List<WritScene.Cell> all = WritScene.cells(cells);
        boolean cracked = false, scratch = false;
        for (int i = 0; i < all.size(); i++) {
            List<String> keys = InspectText.writ(cells, i, 0, 0, runes, writs).stream().map(InspectText.Line::key).toList();
            if (all.get(i).mark() == Writs.CRACKED) cracked |= keys.contains("glyph.relicforge.state.cracked") && keys.contains("glyph.relicforge.hush");
            scratch |= keys.contains("glyph.relicforge.state.scratch");
        }
        assertTrue(cracked, "Hush reads cracked");
        assertTrue(scratch, "the stray stroke reads as a scratch");
        // The seal names its machine.
        List<InspectText.Line> seal = null;
        for (int i = 0; i < all.size(); i++) if (all.get(i).look() == 's') seal = InspectText.writ(cells, i, 0, 0, runes, writs);
        assertNotNull(seal);
        assertEquals("glyph.relicforge.inspect.seal", seal.get(0).key());
        assertEquals(List.of("rune.relicforge.name.crush"), seal.get(0).args());
    }

    @Test
    void carvedFacesNameTheirRunesAndGrooves() {
        for (BuildDemo d : AwlDemo.all()) {
            Map<String, List<Stroke>> faces = new java.util.LinkedHashMap<>();
            for (BuildDemo.Step s : d.steps()) {
                if (s instanceof BuildDemo.Carve c) {
                    Stroke st = Stroke.decode(c.stroke());
                    if (st != null) faces.computeIfAbsent(java.util.Arrays.toString(c.at()) + c.face(), k -> new ArrayList<>()).add(st);
                } else if (s instanceof BuildDemo.Groove g) said(InspectText.face(List.of(), -1, g.word(), runes), d.id() + " groove " + g.word());
            }
            for (var e : faces.entrySet()) {
                List<Stroke> strokes = e.getValue().stream().distinct().toList();
                for (int near = 0; near < strokes.size(); near++) said(InspectText.face(strokes, near, null, runes), d.id() + " " + e.getKey());
            }
        }
        // The Filter barrel: Intake and Filter both named, the one pointed at with what it does.
        var intake = AwlDemo.rune(1);
        var filter = AwlDemo.beside(AwlDemo.PORT_RUNES[1][1], intake);
        List<String> keys = InspectText.face(List.of(intake, filter), 1, null, runes).stream().map(InspectText.Line::key).toList();
        assertEquals(List.of("rune.relicforge.name.intake", "rune.relicforge.name.filter", "rune.relicforge.who.filter"), keys);
    }

    /** rf803: six topic buttons on a short screen wrap before the bottom bar; a tall screen keeps Ponder's one column. */
    @Test
    void topicButtonsWrapBeforeTheBottomBar() {
        for (int height : new int[] {240, 267, 360, 540}) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < 6; i++) {
                int[] at = Inspect.tagSpot(i, 6, height);
                assertTrue(at[1] + 20 <= height - 55, "button " + i + " clears the bottom bar at height " + height + ": y " + at[1]);
                assertTrue(seen.add(at[0] + "," + at[1]), "no two share a spot");
            }
        }
        assertArrayEquals(new int[] {31, 231}, Inspect.tagSpot(5, 6, 360), "room for all six: Ponder's own column");
        assertArrayEquals(new int[] {61, 111}, Inspect.tagSpot(5, 6, 267), "four rows at GUI scale 4 on 1080p: the sixth is second in the next column");
    }

    /** rf803: every machine frame's own writ names every cell. */
    @Test
    void frameWritsNameEveryCell() {
        for (var m : com.jams.relicforge.core.guide.demo.FrameDemo.MACHINES) {
            String cells = AwlDemo.writ("frame_" + m.id(), true)[0];
            if (cells.isEmpty()) continue;
            List<WritScene.Cell> all = WritScene.cells(cells);
            for (int i = 0; i < all.size(); i++) said(InspectText.writ(cells, i, 0, 0, runes, writs), m.id() + " cell " + i);
        }
    }

    @Test
    void aRayFindsTheFaceSpotItCrosses() {
        // The camera looks from the north-west and above; aim at a spot on block (2, 2, 2)'s north face.
        int[] pos = {2, 2, 2};
        double u = 0.3, v = 0.7;
        double[] p = Slate.point("north", u, v);
        double[] at = {pos[0] + p[0], pos[1] + p[1], pos[2] + p[2]};
        double[] from = {at[0] - 6, at[1] + 5, at[2] - 8}, to = {at[0] + 6, at[1] - 5, at[2] + 8};
        double[] hit = Inspect.onFace(from, to, pos, "north");
        assertNotNull(hit);
        assertEquals(u, hit[0], 1e-9);
        assertEquals(v, hit[1], 1e-9);
        assertArrayEquals(new double[] {2, 2, 2}, new double[] {hit[3], hit[4], hit[5]});
        // Across the wall: the block west of it on the same face reads u past 1 (north faces run u to the west).
        double[] q = Slate.point("north", 1.5, 0.5);
        double[] next = {pos[0] + q[0], pos[1] + q[1], pos[2] + q[2]};
        hit = Inspect.onFace(new double[] {next[0] - 3, next[1] + 2, next[2] - 4}, new double[] {next[0] + 3, next[1] - 2, next[2] + 4}, pos, "north");
        assertNotNull(hit);
        assertEquals(1.5, hit[0], 1e-9);
        assertArrayEquals(new double[] {1, 2, 2}, new double[] {hit[3], hit[4], hit[5]});
        // A ray running along the face crosses nothing.
        assertNull(Inspect.onFace(new double[] {0, 2.5, 2}, new double[] {5, 2.5, 2}, pos, "north"));
    }

    @Test
    void theCursorPicksTheNearestRuneAndTheCellItIsIn() {
        var intake = AwlDemo.rune(1);
        var filter = AwlDemo.beside(AwlDemo.PORT_RUNES[1][1], intake);
        double[] onFilter = Slate.uv(filter.points().get(0)), onIntake = Slate.uv(intake.points().get(0));
        assertEquals(1, Inspect.strokeAt(List.of(intake, filter), onFilter[0], onFilter[1]));
        assertEquals(0, Inspect.strokeAt(List.of(intake, filter), onIntake[0], onIntake[1]));
        List<WritScene.Cell> cells = WritScene.cells(AwlDemo.writ("first", true)[0]);
        for (int i = 0; i < cells.size(); i++) {
            double[] c = cells.get(i).centre();
            assertEquals(i, Inspect.cellAt(cells, c[0], c[1]), "cell " + i + " is under its own middle");
        }
    }
}
