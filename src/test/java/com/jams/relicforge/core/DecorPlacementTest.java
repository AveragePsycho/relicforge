package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.DecorAudit;
import com.jams.relicforge.core.backrooms.LevelPlan;
import org.junit.jupiter.api.Test;

import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
