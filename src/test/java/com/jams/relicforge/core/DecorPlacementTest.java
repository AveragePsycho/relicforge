package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.DecorAudit;
import com.jams.relicforge.core.backrooms.LevelPlan;
import org.junit.jupiter.api.Test;

import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

/**
 * The decor audit (2026-10-25): in every walkable level, clocks, noticeboards, paintings, sconces, lamps, payphones,
 * valves and lockers hang on real wall (never a door, a doorway, a shop window or a grille) and in sight; ceiling lamps
 * hang from a ceiling; furniture stands on a floor. Three regions square, two epochs, two seeds.
 */
class DecorPlacementTest {
    @Test
    void decorHangsAndStandsRight() {
        for (LongFunction<LevelPlan> make : BackroomsLevelsTest.WALKABLE) {
            for (long seed = 3; seed <= 4; seed++) {
                LevelPlan plan = make.apply(seed);
                DecorAudit.Report r = DecorAudit.run(plan, 3, 2);
                assertTrue(r.clean(), plan.id() + " seed " + seed + ": " + r.problems() + " e.g. " + r.where());
            }
        }
    }

    /** Generation step 1: every one of the Lobby's wall fittings turns up, the light switches no more often than the rest put together. */
    @Test
    void lobbyWallsHaveThings() {
        DecorAudit.Report r = DecorAudit.run(new BackroomsLayout(5), 3, 1);
        int hung = 0;
        for (String part : List.of("clock", "poster", "print", "cork", "whiteboard", "plan", "alarm", "extinguisher", "thermostat")) {
            int n = r.placed().getOrDefault("office." + part, 0);
            assertTrue(n > 0, "no " + part + " on the Lobby's walls");
            hung += n;
        }
        int switches = r.placed().getOrDefault("office.switch", 0);
        assertTrue(switches > 0 && switches < hung, switches + " switches, " + hung + " other fittings");
    }
}
