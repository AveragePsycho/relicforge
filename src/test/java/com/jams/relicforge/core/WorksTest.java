package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Grooves;
import com.jams.relicforge.core.rune.works.ManaFlow;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Runeworks' core: module shapes, how grooves join and route, Mana over a network, the numbers and the data. */
class WorksTest {
    /** A little world: frame blocks by tier, water, grates and stone; everything else is air. */
    static final class World implements Terrain {
        final Map<Cell, Kind> kinds = new HashMap<>();
        final Map<Cell, Integer> tiers = new HashMap<>();

        World frame(int x, int y, int z, int tier) {
            Cell c = new Cell(x, y, z);
            kinds.put(c, Kind.FRAME);
            tiers.put(c, tier);
            return this;
        }

        World put(int x, int y, int z, Kind k) {
            kinds.put(new Cell(x, y, z), k);
            return this;
        }

        /** Frame blocks filling a box, both corners in. */
        World box(int x0, int y0, int z0, int x1, int y1, int z1, int tier) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) frame(x, y, z, tier);
            return this;
        }

        World clear(int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) kinds.remove(new Cell(x, y, z));
            return this;
        }

        @Override
        public Kind kind(Cell c) {
            return kinds.getOrDefault(c, Kind.AIR);
        }

        @Override
        public int tier(Cell c) {
            return kind(c) == Kind.FRAME ? tiers.getOrDefault(c, 0) : -1;
        }

        /** Hot cells (fire, lava) and cold ones (1 water to 4 blue ice), for Cauldrons, Stills and Chillers. */
        final Set<Cell> hot = new java.util.HashSet<>();
        final Map<Cell, Integer> cold = new HashMap<>();

        @Override
        public boolean heat(Cell c) {
            return hot.contains(c);
        }

        @Override
        public int chill(Cell c) {
            return cold.getOrDefault(c, 0);
        }

        /** Inscription Tables, for Etchers (rf353). */
        final Set<Cell> tables = new java.util.HashSet<>();

        @Override
        public boolean table(Cell c) {
            return tables.contains(c);
        }
    }

    private static final Cell O = new Cell(0, 0, 0);

    @Test
    void aWheelIsTheWidestWholeDiscRoundItsHub() {
        World w = new World();
        // A 5-wide disc standing in the x-y plane, keystone on its south face.
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) if (Shapes.inDisc(u, v, 2)) w.frame(u, v, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.CRUSH, w, O, Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(5, s.size());
        assertEquals(1, s.tier());
        assertFalse(s.blocks().contains(new Cell(2, 2, 0)), "the corners are cut off");
        // A Crude block anywhere in it drops the whole wheel to Crude.
        w.frame(0, 2, 0, 0);
        assertEquals(0, Shapes.find(ModuleKind.CRUSH, w, O, Side.SOUTH).tier());
        // Take a rim block away: only the 3-wide disc is whole.
        w.clear(-2, 0, 0, -2, 0, 0);
        assertEquals(3, Shapes.find(ModuleKind.CRUSH, w, O, Side.SOUTH).size());
        // Carved facing along the disc, there's no disc across that face.
        assertEquals("crush_disc", Shapes.find(ModuleKind.CRUSH, new World().frame(0, 0, 0, 0), O, Side.SOUTH).problem());
        assertEquals("not_frame", Shapes.find(ModuleKind.CRUSH, new World(), O, Side.UP).problem());
    }

    @Test
    void aBasinIsWaterFlooredAndWalledWithFrameBlocks() {
        World w = new World().box(0, 0, 0, 3, 1, 2, 0);
        w.put(1, 1, 1, Terrain.Kind.WATER).put(2, 1, 1, Terrain.Kind.WATER);
        // Keystone on the outside of the west wall, facing west; the water is behind it.
        Shapes.Shape s = Shapes.find(ModuleKind.WASH, w, new Cell(0, 1, 1), Side.WEST);
        assertTrue(s.ok(), s.problem());
        assertEquals(2, s.size());
        assertEquals(Set.of(new Cell(1, 1, 1), new Cell(2, 1, 1)), s.space());
        assertEquals("wash_side", Shapes.find(ModuleKind.WASH, w, new Cell(0, 1, 1), Side.UP).problem());
        w.put(3, 1, 1, Terrain.Kind.SOLID);
        assertEquals("wash_walls", Shapes.find(ModuleKind.WASH, w, new Cell(0, 1, 1), Side.WEST).problem());
        w.frame(3, 1, 1, 0).put(2, 0, 1, Terrain.Kind.SOLID);
        assertEquals("wash_floor", Shapes.find(ModuleKind.WASH, w, new Cell(0, 1, 1), Side.WEST).problem());
        World one = new World().box(0, 0, 0, 2, 1, 2, 0).put(1, 1, 1, Terrain.Kind.WATER);
        assertEquals("wash_small", Shapes.find(ModuleKind.WASH, one, new Cell(0, 1, 1), Side.WEST).problem());
        World dry = new World().box(0, 0, 0, 2, 1, 2, 0).clear(1, 1, 1, 1, 1, 1);
        assertEquals("wash_water", Shapes.find(ModuleKind.WASH, dry, new Cell(0, 1, 1), Side.WEST).problem());
    }

    @Test
    void aSifterIsGratesBesideItsKeystoneOverADrop() {
        World w = new World().frame(0, 1, 0, 0).put(1, 1, 0, Terrain.Kind.GRATE).put(2, 1, 0, Terrain.Kind.GRATE);
        Shapes.Shape s = Shapes.find(ModuleKind.SIFT, w, new Cell(0, 1, 0), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(2, s.size());
        w.put(2, 0, 0, Terrain.Kind.SOLID);
        assertEquals("sift_drop", Shapes.find(ModuleKind.SIFT, w, new Cell(0, 1, 0), Side.UP).problem());
        assertEquals("sift_mesh", Shapes.find(ModuleKind.SIFT, new World().frame(0, 1, 0, 0), new Cell(0, 1, 0), Side.UP).problem());
        World big = new World().frame(0, 5, 0, 0);
        for (int x = 1; x <= 10; x++) big.put(x, 5, 0, Terrain.Kind.GRATE);
        assertEquals("sift_big", Shapes.find(ModuleKind.SIFT, big, new Cell(0, 5, 0), Side.UP).problem());
    }

    @Test
    void aKilnIsAWalledFlueAtLeastThreeTall() {
        // A 3x3 chimney, 5 tall, its flue at x=1,z=1 from y=1; the keystone on the outside of its south wall at the foot.
        World w = new World().box(0, 0, 0, 2, 5, 2, 1).clear(1, 1, 1, 1, 6, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.KILN, w, new Cell(1, 1, 2), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(5, s.size());
        assertEquals(1, s.tier());
        World low = new World().box(0, 0, 0, 2, 2, 2, 0).clear(1, 1, 1, 1, 3, 1);
        assertEquals("kiln_short", Shapes.find(ModuleKind.KILN, low, new Cell(1, 1, 2), Side.SOUTH).problem());
        assertEquals("kiln_flue", Shapes.find(ModuleKind.KILN, new World().box(0, 0, 0, 2, 5, 2, 0), new Cell(1, 1, 2), Side.SOUTH).problem());
    }

    @Test
    void aCisternIsAClosedHollowAndAnAnchorAResonantBoxAtLeastThreeEachWay() {
        World w = new World().box(0, 0, 0, 4, 4, 4, 2).clear(1, 1, 1, 3, 3, 3);
        Shapes.Shape c = Shapes.find(ModuleKind.CISTERN, w, new Cell(0, 2, 2), Side.WEST);
        assertTrue(c.ok(), c.problem());
        assertEquals(27, c.size());
        Shapes.Shape a = Shapes.find(ModuleKind.ANCHOR, w, new Cell(0, 2, 2), Side.WEST);
        assertTrue(a.ok(), a.problem());
        // The ring of conduits goes on its walls' outward faces: 6 walls of 3x3 (the shell's edges aren't walls).
        assertEquals(54, Shapes.outerFaces(a, w).size());
        World crude = new World().box(0, 0, 0, 4, 4, 4, 2).clear(1, 1, 1, 3, 3, 3).frame(4, 2, 2, 1);
        assertEquals("anchor_tier", Shapes.find(ModuleKind.ANCHOR, crude, new Cell(0, 2, 2), Side.WEST).problem());
        World thin = new World().box(0, 0, 0, 3, 4, 4, 2).clear(1, 1, 1, 2, 3, 3);
        assertEquals("anchor_small", Shapes.find(ModuleKind.ANCHOR, thin, new Cell(0, 2, 2), Side.WEST).problem());
        World ell = new World().box(0, 0, 0, 4, 4, 4, 2).clear(1, 1, 1, 3, 3, 3).frame(3, 3, 3, 2);
        assertEquals("anchor_box", Shapes.find(ModuleKind.ANCHOR, ell, new Cell(0, 2, 2), Side.WEST).problem());
        World leak = new World().box(0, 0, 0, 4, 4, 4, 0).clear(1, 1, 1, 3, 3, 3).clear(4, 2, 2, 4, 2, 2);
        assertEquals("hollow_leak", Shapes.find(ModuleKind.CISTERN, leak, new Cell(0, 2, 2), Side.WEST).problem());
    }

    @Test
    void groovesJoinFlatAroundOutsideCornersAndIntoInsideOnes() {
        // A floor of stone along x, a wall rising at x=3.
        World w = new World();
        for (int x = 0; x <= 3; x++) w.put(x, 0, 0, Terrain.Kind.SOLID);
        w.put(3, 1, 0, Terrain.Kind.SOLID);
        Set<Cell.Face> carved = new LinkedHashSet<>(List.of(
                new Cell(0, 0, 0).face(Side.UP), new Cell(1, 0, 0).face(Side.UP), new Cell(2, 0, 0).face(Side.UP),
                new Cell(3, 1, 0).face(Side.WEST), new Cell(0, 0, 0).face(Side.WEST)));
        assertEquals(List.of(new Cell(0, 0, 0).face(Side.WEST), new Cell(1, 0, 0).face(Side.UP)),
                Grooves.links(new Cell(0, 0, 0).face(Side.UP), carved::contains, w), "flat along, and over the ledge");
        assertTrue(Grooves.links(new Cell(2, 0, 0).face(Side.UP), carved::contains, w).contains(new Cell(3, 1, 0).face(Side.WEST)),
                "up the wall");
        assertTrue(Grooves.links(new Cell(3, 1, 0).face(Side.WEST), carved::contains, w).contains(new Cell(2, 0, 0).face(Side.UP)),
                "and back down");
        // The floor under the wall is covered: nothing joins to it.
        carved.add(new Cell(3, 0, 0).face(Side.UP));
        assertFalse(Grooves.links(new Cell(2, 0, 0).face(Side.UP), carved::contains, w).contains(new Cell(3, 0, 0).face(Side.UP)));
        assertEquals(1, Grooves.networks(Set.of(new Cell(0, 0, 0).face(Side.UP), new Cell(1, 0, 0).face(Side.UP),
                new Cell(3, 1, 0).face(Side.WEST), new Cell(2, 0, 0).face(Side.UP)), w).size());
        assertEquals(2, Grooves.networks(Set.of(new Cell(0, 0, 0).face(Side.UP), new Cell(2, 0, 0).face(Side.UP)), w).size(), "a gap splits it");
    }

    @Test
    void routesFindTheNearestEndsAndWaypointsRideTheGroove() {
        World w = new World();
        for (int x = 0; x <= 6; x++) w.put(x, 0, 0, Terrain.Kind.SOLID);
        Set<Cell.Face> channel = new LinkedHashSet<>();
        for (int x = 1; x <= 5; x++) channel.add(new Cell(x, 0, 0).face(Side.UP));
        Cell.Face from = new Cell(0, 0, 0).face(Side.UP), near = new Cell(6, 0, 0).face(Side.UP);
        List<List<Cell.Face>> routes = Grooves.routes(from, channel::contains, near::equals, w, 100);
        assertEquals(1, routes.size());
        assertEquals(7, routes.get(0).size());
        assertEquals(from, routes.get(0).get(0));
        assertEquals(near, routes.get(0).get(6));
        assertEquals(List.of(), Grooves.routes(from, f -> false, near::equals, w, 100), "no channel, no route");
        List<double[]> pts = Grooves.waypoints(List.of(from, new Cell(1, 0, 0).face(Side.UP)));
        assertEquals(3, pts.size());
        assertArrayEquals(new double[] {1.0, 1.06, 0.5}, pts.get(1), 1e-9, "the shared edge, lifted");
        // Over an outside corner the edge point sits proud of both faces.
        List<double[]> ledge = Grooves.waypoints(List.of(from, new Cell(0, 0, 0).face(Side.WEST)));
        assertArrayEquals(new double[] {-0.06, 1.06, 0.5}, ledge.get(1), 1e-9);
    }

    @Test
    void aKilnKeepsItsReserveAndTopsItUpFromCisterns() {
        ManaFlow.Member kiln = new ManaFlow.Member(ManaFlow.Kind.MAKER, 10, 200);
        kiln.keep = 48;
        ManaFlow.Member cistern = new ManaFlow.Member(ManaFlow.Kind.STORE, 100, 1000);
        ManaFlow.balance(List.of(kiln, cistern), 1);
        assertEquals(48, kiln.charge, 1e-9);
        assertEquals(62, cistern.charge, 1e-9);
        kiln.charge = 100;
        ManaFlow.balance(List.of(kiln, cistern), 1);
        assertEquals(48, kiln.charge, 1e-9, "it gives only what's over its reserve");
        assertEquals(114, cistern.charge, 1e-9);
    }

    @Test
    void manaGoesFromMakersToSpendersThenIntoStoreAndLosesOverLongNetworks() {
        ManaFlow.Member kiln = new ManaFlow.Member(ManaFlow.Kind.MAKER, 100, 200);
        ManaFlow.Member cistern = new ManaFlow.Member(ManaFlow.Kind.STORE, 0, 1000);
        ManaFlow.Member wheel = new ManaFlow.Member(ManaFlow.Kind.SPENDER, 150, 200);
        ManaFlow.balance(List.of(kiln, cistern, wheel), 1);
        assertEquals(200, wheel.charge, 1e-9);
        assertEquals(50, cistern.charge, 1e-9);
        assertEquals(0, kiln.charge, 1e-9);
        wheel.charge = 0;
        ManaFlow.balance(List.of(kiln, cistern, wheel), 0.5);
        assertEquals(25, wheel.charge, 1e-9, "half of what the cistern sends arrives");
        assertEquals(0, cistern.charge, 1e-9);
        assertEquals(1, WorksRules.efficiency(16), 1e-9);
        assertEquals(0.9, WorksRules.efficiency(26), 1e-9);
        assertEquals(1 - WorksRules.MAX_LOSS, WorksRules.efficiency(1000), 1e-9);
    }

    @Test
    void theOreChainComesToTwoPerOreAndBiggerFasterModulesGoFaster() {
        Random rng = new Random(7);
        double grit = 0, washed = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) {
            int g = WorksRules.roll(WorksRules.CRUSH_YIELD, rng);
            grit += g;
            for (int k = 0; k < g; k++) washed += WorksRules.roll(WorksRules.WASH_YIELD, rng);
        }
        assertEquals(1.5, grit / n, 0.02);
        assertEquals(2.0, washed / n, 0.03);
        assertTrue(WorksRules.rate(ModuleKind.CRUSH, 7, 0) > WorksRules.rate(ModuleKind.CRUSH, 3, 0));
        assertTrue(WorksRules.rate(ModuleKind.CRUSH, 3, 2) > WorksRules.rate(ModuleKind.CRUSH, 3, 0));
        assertEquals(0.2, WorksRules.rate(ModuleKind.KILN, 3, 0), 1e-9, "twice a furnace");
        assertEquals(27 * WorksRules.CISTERN_PER_BLOCK, WorksRules.keystoneCap(ModuleKind.CISTERN, 27, 200), 1e-9);
    }

    @Test
    void processDataLoadsAndReportsWhatsWrong() {
        List<PoolLoader.RawFile> files = List.of(
                new PoolLoader.RawFile("relicforge", "process/crush/cobble.json",
                        "{\"input\":\"minecraft:cobblestone\",\"outputs\":[{\"item\":\"minecraft:gravel\"}]}"),
                new PoolLoader.RawFile("relicforge", "process/melt/x.json", "{}"),
                new PoolLoader.RawFile("relicforge", "byproduct/iron.json",
                        "{\"source\":\"minecraft:iron_ingot\",\"outputs\":[{\"item\":\"minecraft:gold_nugget\",\"chance\":0.2}]}"),
                new PoolLoader.RawFile("relicforge", "burn/shard.json", "{\"input\":\"#relicforge:shards\",\"mana\":20}"),
                new PoolLoader.RawFile("relicforge", "burn/bad.json", "{\"input\":\"minecraft:dirt\",\"mana\":0}"));
        ProcessBook.Result r = ProcessBook.load(files);
        assertEquals(2, r.errors().size(), String.valueOf(r.errors()));
        assertEquals("minecraft:gravel", r.book().find("crush", "minecraft:cobblestone"::equals).outputs().get(0).item());
        assertNull(r.book().find("wash", in -> true));
        assertEquals(0.2, r.book().byproducts("minecraft:iron_ingot").get(0).chance(), 1e-9);
        assertEquals(20, r.book().fuel("#relicforge:shards"::equals).mana(), 1e-9);
    }

    @Test
    void shippedProcessDataLoadsCleanly() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        java.nio.file.Path root = java.nio.file.Path.of("src/main/resources/data/relicforge/relicforge");
        for (String dir : List.of("process", "byproduct", "burn", "works_focus")) {
            try (var walk = java.nio.file.Files.walk(root.resolve(dir))) {
                for (java.nio.file.Path f : walk.filter(java.nio.file.Files::isRegularFile).toList()) {
                    files.add(new PoolLoader.RawFile("relicforge", root.relativize(f).toString().replace('\\', '/'), java.nio.file.Files.readString(f)));
                }
            }
        }
        ProcessBook.Result r = ProcessBook.load(files);
        assertEquals(List.of(), r.errors());
        assertFalse(r.book().recipes("crush").isEmpty());
        assertFalse(r.book().recipes("sift").isEmpty());
        for (String op : List.of("mill", "press", "chill")) assertFalse(r.book().recipes(op).isEmpty(), op);
        com.jams.relicforge.core.rune.works.FocusTable.Result focus = com.jams.relicforge.core.rune.works.FocusTable.load(files);
        assertEquals(List.of(), focus.errors());
        assertEquals(18, focus.table().size(), "a file for every element");
    }

    // --- the works grammar ---------------------------------------------------------------------------

    private static final Awl AWL = new Awl(4, 4, Set.of("lapidary", "wright", "verdant", "grave"));

    private static ArrayCompiler.Result compile(RuneBook book, String... ids) {
        List<Stroke> out = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            RuneDef r = book.get(ids[i]);
            assertNotNull(r, ids[i]);
            out.add(Stroke.draw(r.shape(), new Hex(0, i * 3), i % 6));
        }
        return ArrayCompiler.compile(out, book, AWL, null);
    }

    private static Set<String> problems(ArrayCompiler.Result r) {
        Set<String> out = new TreeSet<>();
        for (ArrayCompiler.Problem p : r.problems()) out.add(p.key());
        return out;
    }

    @Test
    void worksFacesNeedNoTriggerAndKeepTheirOwnGrammar() throws Exception {
        RuneBook book = RuneTest.shipped();
        Program wheel = compile(book, "crush").program();
        assertNotNull(wheel);
        assertEquals(Works.Role.MODULE, Works.role(wheel));
        assertEquals(ModuleKind.CRUSH, Works.module(wheel));
        assertEquals(0, wheel.cost(), 1e-9);
        Program gated = compile(book, "powered", "kiln").program();
        assertEquals(List.of("powered"), gated.triggers().stream().map(Program.Step::type).toList());
        Program out = compile(book, "measure", "filter", "outflow", "split").program();
        assertNotNull(out);
        assertEquals(Works.Role.OUTFLOW, Works.role(out));
        assertTrue(Works.split(out) && Works.filtered(out) && !Works.overflow(out));
        assertTrue(Works.overflow(compile(book, "intake", "overflow").program()));
        assertEquals(Works.Role.CHANNEL, Works.role(compile(book, "channel").program()));

        assertEquals(Set.of("groove_alone"), problems(compile(book, "powered", "channel")));
        assertEquals(Set.of("works_alone"), problems(compile(book, "crush", "signal")));
        assertEquals(Set.of("works_gate"), problems(compile(book, "ward", "wash")));
        assertEquals(Set.of("works_who"), problems(compile(book, "filter", "crush")));
        assertEquals(Set.of("works_how"), problems(compile(book, "intake", "split")));
        assertEquals(Set.of("filter_port"), problems(compile(book, "struck", "filter", "signal")));
        assertNull(Works.role(compile(book, "pulse", "signal").program()), "an ordinary array");
    }
}
