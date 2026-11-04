package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.FocusTable;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Neighbours;
import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Runeworks step 3's core: the new modules' shapes, heat, focus bends, neighbours, and the longer ore chain. */
class WorksModulesTest {
    private static final Cell O = new Cell(0, 0, 0);

    @Test
    void aMillstoneIsAFlatDiscOnASpindle() {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 1, -1, 2, 1, 1, 1).box(-1, 1, -2, 1, 1, 2, 1).frame(0, 0, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.MILL, w, new Cell(0, 1, 0), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(5, s.size());
        assertEquals(1, s.tier());
        assertEquals("mill_top", Shapes.find(ModuleKind.MILL, w, new Cell(0, 1, 0), Side.NORTH).problem());
        // Something under the rim stops it turning: it falls back to the 3-wide disc.
        w.frame(2, 0, 0, 1);
        assertEquals(3, Shapes.find(ModuleKind.MILL, w, new Cell(0, 1, 0), Side.UP).size());
        w.kinds.remove(new Cell(0, 0, 0));
        assertEquals("mill_spindle", Shapes.find(ModuleKind.MILL, w, new Cell(0, 1, 0), Side.UP).problem());
    }

    @Test
    void aPressIsARamOverAGapAndABed() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 2, 0, 1, 2, 1, 0).box(0, 0, 0, 1, 0, 1, 0);
        Shapes.Shape s = Shapes.find(ModuleKind.PRESS, w, new Cell(0, 2, 0), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(4, s.size());
        assertEquals(4, s.space().size());
        w.kinds.remove(new Cell(1, 0, 1));
        assertEquals("press_bed", Shapes.find(ModuleKind.PRESS, w, new Cell(0, 2, 0), Side.UP).problem());
        assertEquals("press_face", Shapes.find(ModuleKind.PRESS, w, new Cell(0, 2, 0), Side.DOWN).problem());
    }

    @Test
    void aMouldIsOpenAboveAndAChillerRingsWaterOrIce() {
        WorksTest.World w = new WorksTest.World();
        w.frame(0, 0, 0, 0);
        assertTrue(Shapes.find(ModuleKind.MOULD, w, O, Side.UP).ok());
        w.put(0, 1, 0, Terrain.Kind.SOLID);
        assertEquals("mould_open", Shapes.find(ModuleKind.MOULD, w, O, Side.UP).problem());

        WorksTest.World c = new WorksTest.World();
        c.box(-1, 0, -1, 1, 0, 1, 2).clear(0, 0, 0, 0, 0, 0);
        assertEquals("chill_core", Shapes.find(ModuleKind.CHILL, c, new Cell(1, 0, 0), Side.EAST).problem());
        c.cold.put(O, 4);
        Shapes.Shape s = Shapes.find(ModuleKind.CHILL, c, new Cell(1, 0, 1), Side.EAST);
        assertTrue(s.ok(), s.problem());
        assertEquals(4, s.size(), "blue ice is the coldest");
        assertEquals(8, s.blocks().size());
        assertTrue(WorksRules.rate(ModuleKind.CHILL, 4, 0) > WorksRules.rate(ModuleKind.CHILL, 1, 0));
    }

    @Test
    void aTenderIsAShortTemperedColumnOpenAbove() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 1, 0, 0, 3, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.TENDER, w, new Cell(0, 1, 0), Side.NORTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals("tender_side", Shapes.find(ModuleKind.TENDER, w, new Cell(0, 1, 0), Side.UP).problem());
        assertEquals("tender_foot", Shapes.find(ModuleKind.TENDER, w, new Cell(0, 2, 0), Side.NORTH).problem());
        WorksTest.World crude = new WorksTest.World();
        crude.box(0, 1, 0, 0, 2, 0, 0);
        assertEquals("tender_tier", Shapes.find(ModuleKind.TENDER, crude, new Cell(0, 1, 0), Side.NORTH).problem());
        WorksTest.World tall = new WorksTest.World();
        tall.box(0, 1, 0, 0, 5, 0, 1);
        assertEquals("tender_tall", Shapes.find(ModuleKind.TENDER, tall, new Cell(0, 1, 0), Side.NORTH).problem());
    }

    @Test
    void theStoneChartShowsABlockOfEachStone() {
        var all = com.jams.relicforge.core.rune.works.WritStone.values();
        assertEquals(all.length, com.jams.relicforge.core.guide.visual.StoneChart.BLOCKS.length);
        for (int i = 0; i < all.length; i++)
            assertEquals(all[i], com.jams.relicforge.core.rune.works.WritStone.of("minecraft:" + com.jams.relicforge.core.guide.visual.StoneChart.BLOCKS[i]));
    }

    @Test
    void aTickerIsItsKeystoneAloneAndWorksNothing() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 1, 0, 0, 1, 0, 0);
        Shapes.Shape s = Shapes.find(ModuleKind.TICKER, w, new Cell(0, 1, 0), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(1, s.blocks().size());
        assertFalse(ModuleKind.TICKER.handlesItems || ModuleKind.TICKER.handlesFluids);
        assertFalse(ModuleKind.ordinary().contains(ModuleKind.TICKER), "it doesn't count toward the Grand Works");
        assertFalse(ModuleKind.unlocking().contains(ModuleKind.CONCORD), "P14b: the Concord binds Emblems, it doesn't count toward the Grand Works");
        assertTrue(ModuleKind.ordinary().contains(ModuleKind.CONCORD), "but the guide still lists it");
    }

    @Test
    void aStillIsAColumnAndACauldronABowlBothWantingHeat() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 1, 0, 0, 4, 0, 0);
        Shapes.Shape still = Shapes.find(ModuleKind.STILL, w, new Cell(0, 1, 0), Side.NORTH);
        assertTrue(still.ok(), still.problem());
        assertEquals(4, still.size());
        assertEquals(16, Shapes.coilFaces(still).size());
        assertFalse(Shapes.heated(still, w));
        w.hot.add(O);
        assertTrue(Shapes.heated(still, w));

        // A 3x3 bowl: frame floor and walls round a 1-cell inside at (0,1,0); keystone on the north wall's outside.
        WorksTest.World b = new WorksTest.World();
        b.box(-1, 0, -1, 1, 1, 1, 1).clear(0, 1, 0, 0, 1, 0);
        Shapes.Shape bowl = Shapes.find(ModuleKind.CAULDRON, b, new Cell(0, 1, -1), Side.NORTH);
        assertTrue(bowl.ok(), bowl.problem());
        assertEquals(1, bowl.size());
        assertEquals(0, Shapes.water(bowl, b));
        assertFalse(Shapes.heated(bowl, b));
        b.hot.add(new Cell(0, -1, 0));
        assertTrue(Shapes.heated(bowl, b));
        b.put(0, 1, 0, Terrain.Kind.WATER);
        assertEquals(1, Shapes.water(Shapes.find(ModuleKind.CAULDRON, b, new Cell(0, 1, -1), Side.NORTH), b));
        assertEquals("cauldron_side", Shapes.find(ModuleKind.CAULDRON, b, new Cell(0, 1, -1), Side.UP).problem());
    }

    @Test
    void troughsAreGroovesAndTheNewModulesTakeFluids() {
        assertEquals(Works.Role.TROUGH, Works.role("trough"));
        assertTrue(Works.Role.TROUGH.groove());
        assertEquals(Works.Role.TROUGH, Works.Role.byCode(Works.Role.TROUGH.code()));
        assertEquals(Works.Role.CONDUIT, Works.Role.byCode(5), "codes already sent stay as they were");
        for (ModuleKind k : List.of(ModuleKind.MOULD, ModuleKind.CHILL, ModuleKind.STILL, ModuleKind.CAULDRON, ModuleKind.CISTERN)) {
            assertTrue(k.handlesFluids, k.id);
        }
        assertFalse(ModuleKind.CRUSH.handlesFluids);
    }

    @Test
    void theLongerChainComesToTwoAndAHalfAndMore() {
        Random rng = new Random(11);
        int n = 40000;
        double pure = 0, milled = 0;
        for (int i = 0; i < n; i++) {
            pure += WorksRules.roll(WorksRules.PURIFY_YIELD, rng);
            milled += WorksRules.roll(WorksRules.MILL_YIELD[2], rng);
        }
        // Per raw ore: crush and wash come to 2, a Cauldron's purifying x1.25 to 2.5, a Resonant Millstone x1.125 to 2.25.
        assertEquals(2.5, 2 * pure / n, 0.03);
        assertEquals(2.25, 2 * milled / n, 0.03);
    }

    @Test
    void focusBendsLoadAndReportWhatsWrong() {
        FocusTable.Result r = FocusTable.load(List.of(
                new PoolLoader.RawFile("relicforge", "works_focus/fire.json", "{\"crush\":{\"presmelt\":true},\"kiln\":{\"fuel\":1.25}}"),
                new PoolLoader.RawFile("relicforge", "works_focus/bad.json", "{\"oven\":{}}"),
                new PoolLoader.RawFile("relicforge", "works_focus/worse.json", "{\"crush\":{\"speed\":9}}")));
        assertEquals(2, r.errors().size(), String.valueOf(r.errors()));
        assertTrue(r.table().bend("fire", ModuleKind.CRUSH).presmelt());
        assertEquals(1.25, r.table().bend("fire", ModuleKind.KILN).fuel(), 1e-9);
        assertTrue(r.table().bend("fire", ModuleKind.WASH).plain());
        assertTrue(r.table().bend(null, ModuleKind.WASH).plain());
        assertTrue(r.table().bend("ice", ModuleKind.WASH).plain());
    }

    @Test
    void neighboursSpeedUpSteamAndWarm() {
        SynergyTable t = new SynergyTable().set("fire", "earth", 2).set("fire", "ice", -2);
        Neighbours.Module kiln = new Neighbours.Module(Set.of(new Cell(0, 0, 0)), null, true);
        Neighbours.Module fire = new Neighbours.Module(Set.of(new Cell(1, 0, 0)), "fire", false);
        Neighbours.Module earth = new Neighbours.Module(Set.of(new Cell(2, 0, 0)), "earth", false);
        Neighbours.Module ice = new Neighbours.Module(Set.of(new Cell(1, 1, 0)), "ice", false);
        Neighbours.Module far = new Neighbours.Module(Set.of(new Cell(9, 9, 9)), "fire", false);
        Map<Neighbours.Module, Neighbours.Effect> e = Neighbours.of(List.of(kiln, fire, earth, ice, far), t);
        Neighbours.Effect f = e.get(fire);
        assertTrue(f.warmed() && f.synergy() && f.steam());
        assertEquals(WorksRules.SYNERGY_SPEED * WorksRules.STEAM_SPEED, f.speed(), 1e-9);
        assertEquals(WorksRules.STEAM_MANA, f.mana(), 1e-9);
        assertTrue(e.get(earth).synergy() && !e.get(earth).steam() && !e.get(earth).warmed());
        assertTrue(e.get(ice).steam());
        assertEquals(Neighbours.Effect.NONE, e.get(far));
        assertFalse(e.get(kiln).warmed(), "a kiln doesn't warm itself");
    }

    @Test
    void pressRecipesTakeACount() {
        ProcessBook.Result r = ProcessBook.load(List.of(
                new PoolLoader.RawFile("relicforge", "process/press/paper.json",
                        "{\"input\":\"minecraft:sugar_cane\",\"count\":3,\"outputs\":[{\"item\":\"minecraft:paper\",\"count\":3}]}"),
                new PoolLoader.RawFile("relicforge", "process/press/bad.json",
                        "{\"input\":\"minecraft:dirt\",\"count\":0,\"outputs\":[{\"item\":\"minecraft:coarse_dirt\"}]}")));
        assertEquals(1, r.errors().size());
        assertEquals(3, r.book().find("press", "minecraft:sugar_cane"::equals).count());
    }
}
