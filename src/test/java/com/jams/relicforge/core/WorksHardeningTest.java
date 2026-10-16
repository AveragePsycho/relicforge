package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.guide.visual.ShapeModels;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.rune.works.WorksRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Runeworks hardening pass (rf391): Split ratios, awl ghosts, Anchor caps and the shipped yields. */
class WorksHardeningTest {
    @Test
    void splitRatiosShareByTheirWeights() {
        assertArrayEquals(new int[] {4, 12}, WorksRules.ratioShares(2, 3, 16, 0));
        // One item a cycle still keeps the ratio over a whole turn of the pattern.
        int[] total = new int[2];
        for (int t = 0; t < 8; t++) {
            int[] one = WorksRules.ratioShares(2, 3, 1, t);
            total[0] += one[0];
            total[1] += one[1];
        }
        assertArrayEquals(new int[] {2, 6}, total);
        int[] three = WorksRules.ratioShares(3, 2, 10, 0);
        assertEquals(10, Arrays.stream(three).sum());
        assertArrayEquals(new int[] {2, 4, 4}, three);
        assertArrayEquals(new int[] {7}, WorksRules.ratioShares(1, 4, 7, 3));
        for (int t = 0; t < 5; t++) {
            int[] mb = WorksRules.ratioAmounts(3, 4, 1001, t);
            assertEquals(1001, Arrays.stream(mb).sum());
            assertTrue(Math.abs(mb[0] - 1001 / 9.0) <= 3 && Math.abs(mb[1] - 4004 / 9.0) <= 3, Arrays.toString(mb));
        }
        assertEquals(1, WorksPanel.ratio(null));
        assertEquals(4, WorksPanel.ratio("9"));
        assertEquals(1, WorksPanel.ratio("x"));
        assertEquals("3", WorksPanel.setting(WorksPanel.RATIO, "3"));
    }

    @Test
    void awlGhostsFormWhereverTheyAreTurned() {
        assertEquals(List.of(), ShapeModels.ghostProblems());
        for (ModuleKind k : ModuleKind.values()) {
            if (k == ModuleKind.MOULD) continue; // one block, its own keystone: nothing to outline
            boolean any = false;
            for (Side s : Side.values()) any |= !ShapeModels.ghost(k, s).isEmpty();
            assertTrue(any, k + " has a ghost some way round");
        }
        // A Millstone's keystone is carved on top: carved on a side, the book has no ghost for it.
        assertTrue(ShapeModels.ghost(ModuleKind.MILL, Side.SOUTH).isEmpty());
        assertFalse(ShapeModels.ghost(ModuleKind.CRUSH, Side.EAST).isEmpty());
        for (ShapeModels.Ghost g : ShapeModels.ghost(ModuleKind.CRUSH, Side.EAST)) {
            assertFalse(g.dx() == 0 && g.dy() == 0 && g.dz() == 0, "the keystone itself is left out");
        }
    }

    @Test
    void anchorsAreCappedByAwlAndServer() {
        assertEquals(0, Works.anchors(0, 2));
        assertEquals(0, Works.anchors(1, 2));
        assertEquals(1, Works.anchors(2, 2));
        assertEquals(1, Works.anchors(3, 2));
        assertEquals(2, Works.anchors(4, 2));
        assertEquals(1, Works.anchors(4, 1), "the server's cap wins");
        assertEquals(0, Works.anchors(4, 0));
    }

    @Test
    void shippedYieldsStayNearVanilla() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        java.nio.file.Path root = java.nio.file.Path.of("src/main/resources/data/relicforge/relicforge");
        try (var walk = java.nio.file.Files.walk(root.resolve("process"))) {
            for (java.nio.file.Path f : walk.filter(java.nio.file.Files::isRegularFile).toList()) {
                files.add(new PoolLoader.RawFile("relicforge", root.relativize(f).toString().replace('\\', '/'), java.nio.file.Files.readString(f)));
            }
        }
        ProcessBook book = ProcessBook.load(files).book();
        // A crafting table gives 3 bone meal a bone and 2 powder a rod: machines may give one more at most.
        for (String op : List.of("crush", "mill")) {
            assertTrue(count(book, op, "minecraft:bone", "minecraft:bone_meal") <= 4, op);
            assertTrue(count(book, op, "minecraft:blaze_rod", "minecraft:blaze_powder") <= 3, op);
        }
        // Cobblestone crushes to gravel without end: sifting it is a trickle of metal, not a mine.
        for (WorksRules.Output o : book.find("sift", "minecraft:gravel"::equals).outputs()) {
            if (o.item().endsWith("_nugget")) assertTrue(o.chance() <= 0.03, o.item());
        }
        for (WorksRules.Output o : book.find("sift", "minecraft:sand"::equals).outputs()) {
            if (o.item().endsWith("_nugget")) assertTrue(o.chance() <= 0.03, o.item());
        }
        String debris = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/data/relicforge/tags/items/works/no_ore_chain.json"));
        assertTrue(debris.contains("minecraft:ancient_debris"), "netherite stays out of the grit chain");
    }

    private static int count(ProcessBook book, String op, String in, String out) {
        ProcessBook.Recipe r = book.find(op, in::equals);
        assertNotNull(r, op + " " + in);
        return r.outputs().stream().filter(o -> o.item().equals(out)).mapToInt(WorksRules.Output::count).sum();
    }
}
