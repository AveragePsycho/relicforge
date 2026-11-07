package com.jams.relicforge.core;

import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.guide.visual.ForgePath;
import com.jams.relicforge.core.workshop.Stage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** rf767: the guide's path page walks the stations in the order a cast work really visits them. */
class ForgePathTest {
    /** The stages the path's stations run, after the kiln and the table (the cast) and leaving out the Fitter's Bench. */
    private static List<Stage> stages(List<ForgePath.Stop> path) {
        List<Stage> out = new ArrayList<>(List.of(Stage.CAST));
        for (ForgePath.Stop s : path.subList(2, path.size())) {
            Station st = Station.valueOf(s.station().toUpperCase(Locale.ROOT));
            if (st != Station.FITTERS_BENCH) out.add(st.stage);
        }
        return out;
    }

    @Test
    void theGearPathFollowsTheCastOrder() {
        assertEquals("relic_forge", ForgePath.GEAR.get(0).station());
        assertEquals("casting_table", ForgePath.GEAR.get(1).station());
        assertEquals(Stage.CAST_ORDER, stages(ForgePath.GEAR));
    }

    @Test
    void theRelicPathFollowsTheRelicOrder() {
        assertEquals("relic_forge", ForgePath.RELIC.get(0).station());
        assertEquals("casting_table", ForgePath.RELIC.get(1).station());
        assertEquals(Stage.RELIC_ORDER, stages(ForgePath.RELIC));
    }
}
