package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.ui.panel.Page;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class WithheldPagesTest {
    @Test
    void schematicDrawsTheRunEndToEnd() {
        List<double[]> lines = List.of(new double[] {0, 0, 10, 0, 1}, new double[] {10, 0, 10, 5, 1});
        int[][] g = WithheldPages.raster(lines, List.<double[]>of(new double[] {0, 0, 7}), 11, 6);
        assertEquals(7, g[0][0], "the mark sits over the line's start");
        assertEquals(1, g[0][10]);
        assertEquals(1, g[5][10], "the bend runs down to its end");
        assertEquals(0, g[5][0]);
    }

    @Test
    void emptySchematicIsBlank() {
        int[][] g = WithheldPages.raster(List.of(), List.of(), 4, 3);
        for (int[] r : g) for (int c : r) assertEquals(0, c);
    }

    @Test
    void figuresAreNamedBySize() {
        assertEquals("triangle", WithheldPages.figure(3));
        assertEquals("square", WithheldPages.figure(4));
        assertEquals("star", WithheldPages.figure(5));
        assertEquals("web", WithheldPages.figure(9));
        assertTrue(WithheldPages.FIGURE_NAMES.containsAll(List.of("triangle", "square", "star", "web")));
    }

    @Test
    void deepDivesGrowTheGauge() {
        assertEquals(0, BallastRules.deepBonus(BallastRules.DEEP_DIVE - 1));
        assertEquals(1, BallastRules.deepBonus(BallastRules.DEEP_DIVE));
    }

    @Test
    void indexOfRoomsKeepsMoreAtFabled() {
        assertEquals(1, RefilingRules.rooms(RefilingRules.half(0)));
        assertEquals(3, RefilingRules.rooms(RefilingRules.half(1)));
    }

    /** Every page builds, empty and full, and every key it shows has English. */
    @Test
    void everyPageBuildsAndIsWorded() throws Exception {
        Map<String, Object> name = com.jams.relicforge.core.ui.panel.Txt.lit("Zombie");
        List<Page> pages = new ArrayList<>();
        pages.add(WithheldPages.riggingPlot(List.of(), 1, 0, 1, false));
        pages.add(WithheldPages.riggingPlot(List.of(new WithheldPages.Hung(name, 6, 3, "k")), 3, 2, 1.4, true));
        pages.add(WithheldPages.shelf(List.of(), 2, 0, false, false, 0));
        pages.add(WithheldPages.shelf(List.of(new ConfiscationRules.Lot(ConfiscationRules.Kind.EFFECT, "minecraft:speed", 1, "minecraft:zombie", 72000),
                new ConfiscationRules.Lot(ConfiscationRules.Kind.FIRE, "", 0, "minecraft:blaze", 72000)), 2, 0, true, true, 4));
        pages.add(WithheldPages.pipePlan(List.of(), 6, false, 1, 2, false));
        pages.add(WithheldPages.pipePlan(List.of(new double[] {0, 64, 0}, new double[] {4, 64, 0}, new double[] {4, 66, 6}), 20, true, 1.8, 3, true));
        pages.add(WithheldPages.figures(List.of(), 2, false, Set.of()));
        pages.add(WithheldPages.figures(List.of(new WithheldPages.Strung(name, name, 0, 0, 5, 5, 7, -1),
                new WithheldPages.Strung(name, name, 5, 5, 0, 5, 5, 12)), 6, true, Set.of("triangle")));
        pages.add(WithheldPages.diveLog(0, 2, 0, new WithheldPages.Log(0, 0, 0, 0)));
        pages.add(WithheldPages.diveLog(-2, 3, 1, new WithheldPages.Log(4, 300, 120, 170)));
        pages.add(WithheldPages.platingSheet(0, 2, 4, 4, false, 0));
        pages.add(WithheldPages.platingSheet(6, 6, 1, 12, true, 4));
        pages.add(WithheldPages.indexOfRooms(null, null, 1, List.of(), 1));
        pages.add(WithheldPages.indexOfRooms(new int[] {1, 2, 3}, null, 2, List.of(new int[] {9, 64, 9, 20}, new int[] {9, 64, 9, -1}), 3));
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (Page p : pages) {
            String dump = p.toMap().toString();
            Matcher m = Pattern.compile("(panel\\.relicforge\\.[a-z_.]+[a-z])").matcher(dump);
            int seen = 0;
            while (m.find()) {
                seen++;
                assertTrue(lang.contains("\"" + m.group(1) + "\""), "no English for " + m.group(1) + " on " + p.id());
            }
            assertTrue(seen > 0, p.id());
        }
    }
}
