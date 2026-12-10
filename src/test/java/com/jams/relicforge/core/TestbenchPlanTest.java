package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.visual.StationViewer;
import com.jams.relicforge.core.testbench.TestbenchPlan;
import com.jams.relicforge.core.workshop.StationLevel;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The testbench (/relicforge testbench): every station is on it at its top level, nothing overlaps, every block of the
 * mod's it names exists, and it fits the GameTest plot that builds it in CI.
 */
class TestbenchPlanTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");

    private final TestbenchPlan.Plan plan = TestbenchPlan.build();

    @Test
    void itFitsItsGameTestPlot() {
        assertTrue(plan.sx() <= TestbenchPlan.MAX_X, "x " + plan.sx());
        assertTrue(plan.sy() <= TestbenchPlan.MAX_Y, "y " + plan.sy());
        assertTrue(plan.sz() <= TestbenchPlan.MAX_Z, "z " + plan.sz());
        for (TestbenchPlan.Block b : all())
            assertTrue(b.x() >= 0 && b.x() < plan.sx() && b.y() >= 0 && b.y() < plan.sy() && b.z() >= 0 && b.z() < plan.sz(),
                    b.id() + " at " + b.x() + "," + b.y() + "," + b.z());
    }

    @Test
    void everyStationStandsAtItsTopLevel() {
        Set<String> want = new HashSet<>(StationViewer.STATIONS);
        Set<String> got = new HashSet<>();
        for (TestbenchPlan.Core c : plan.cores()) {
            got.add(c.station());
            assertEquals(StationLevel.MAX, c.level(), c.station() + " is built to its top level");
        }
        assertEquals(want, got);
    }

    @Test
    void nothingStandsInAnotherBlocksPlace() {
        Map<Long, String> at = new HashMap<>();
        for (TestbenchPlan.Block b : all()) {
            if (b.y() == 0) continue; // the floor is laid round what stands on layer 0
            String was = at.put(TestbenchPlan.pos(b.x(), b.y(), b.z()), b.id());
            assertTrue(was == null, b.id() + " over " + was + " at " + b.x() + "," + b.y() + "," + b.z());
        }
        for (TestbenchPlan.Chest c : plan.chests())
            assertFalse(at.containsKey(TestbenchPlan.pos(c.x(), c.y(), c.z())), "a chest's place is free");
    }

    @Test
    void everyBlockOfTheModsIsReal() {
        for (TestbenchPlan.Block b : all()) {
            if (!b.id().startsWith("relicforge:")) continue;
            String path = b.id().substring("relicforge:".length());
            assertTrue(Files.exists(ASSETS.resolve("blockstates/" + path + ".json")), "no block " + b.id());
        }
    }

    @Test
    void itHasMobsAndAStore() {
        assertTrue(plan.chests().size() >= 2 && plan.chests().size() % 2 == 0, "double chests");
        List<String> kinds = plan.pens().stream().map(TestbenchPlan.Pen::kind).distinct().toList();
        assertTrue(kinds.containsAll(List.of("hostile", "passive", "dummy")), kinds.toString());
    }

    private List<TestbenchPlan.Block> all() {
        List<TestbenchPlan.Block> out = new java.util.ArrayList<>(plan.blocks());
        out.addAll(plan.createOnly());
        return out;
    }
}
