package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.TrapPlanner;
import com.jams.relicforge.core.secret.HouseArrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The Research Floor's own arrays are real carvings: every role plans with the shipped runes, whatever the seed. */
class HouseArraysTest {
    @Test
    void everyRoleCarves() throws Exception {
        RuneBook book = RuneTest.shipped();
        for (HouseArrays.Role role : HouseArrays.Role.values())
            for (long seed = 1; seed <= 60; seed++) {
                TrapPlanner.Carving c = HouseArrays.plan(role, book, seed * 7919);
                assertNotNull(c, role + " seed " + seed);
                assertEquals(role.runes, c.runes(), role + " keeps its sentence");
                assertNotNull(c.program());
                if (role == HouseArrays.Role.CONDUIT)
                    assertEquals(com.jams.relicforge.core.rune.works.Works.Role.CONDUIT, com.jams.relicforge.core.rune.works.Works.role(c.program()), "a real Runeworks conduit");
            }
    }

    @Test
    void everyMachineWritHasWordsToCut() throws Exception {
        var data = QuillTest.data();
        RuneBook runes = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var book = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        for (String line : new String[] {"defender", "rune", "specimen", "beam", "press", "capacitor", "typesetter", "incubator", "attuner", "test_rig"}) {
            int n = 0;
            for (String w : HouseArrays.CELL_WORDS)
                n += com.jams.relicforge.core.rune.works.WritStencil.palette(java.util.List.of(w), HouseArrays.machine(line),
                        com.jams.relicforge.core.rune.works.Glyph.GRAND, book, runes).size();
            assertTrue(n >= 8, line + "'s machine writ cuts " + n + " words");
        }
    }

    @Test
    void everyCellWordIsAGlyph() throws Exception {
        var data = QuillTest.data();
        RuneBook runes = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var book = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        for (String w : HouseArrays.CELL_WORDS) {
            var e = com.jams.relicforge.core.rune.works.WritStencil.palette(java.util.List.of(w), com.jams.relicforge.core.rune.works.ModuleKind.WARD,
                    com.jams.relicforge.core.rune.works.Glyph.GRAND, book, runes);
            assertEquals(1, e.size(), w + " cuts as a glyph");
        }
    }
}
