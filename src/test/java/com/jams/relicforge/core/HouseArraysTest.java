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
            }
    }
}
