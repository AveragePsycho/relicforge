package com.jams.relicforge.core;

import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Workshop guidance T3: the Traveller draws every stage a work runs, in the order next() walks them. */
class TravellerRouteTest {
    private static WorkState cast(String lean) {
        WorkState w = new WorkState();
        w.kind = JobKind.ARTIFACT;
        w.rules = WorkState.CAST_RULES;
        w.lean = lean;
        return w;
    }

    @Test
    void aBladeIsDoneAfterItsGrind() {
        assertEquals(List.of(Stage.CAST, Stage.SHAPE, Stage.QUENCH, Stage.FINISH), cast("blade").route());
    }

    @Test
    void theSecondLoopAddsSoulAndInscription() {
        WorkState w = cast("blade");
        w.loop = true;
        assertEquals(List.of(Stage.CAST, Stage.SHAPE, Stage.QUENCH, Stage.FINISH, Stage.SOUL, Stage.INSCRIBE), w.route());
        for (Stage s : List.of(Stage.CAST, Stage.SHAPE, Stage.QUENCH, Stage.FINISH)) w.scores.put(s, 0.5);
        assertEquals(Stage.SOUL, w.next());
    }

    @Test
    void theRouteFollowsNext() {
        WorkState w = cast("blade");
        for (Stage s : w.route()) {
            assertEquals(s, w.next());
            w.scores.put(s, 0.5);
        }
        assertNull(w.next());
    }

    @Test
    void aKindWithNoFinishingPassSkipsIt() {
        WorkState w = cast("ring");
        assertFalse(w.route().contains(Stage.FINISH) && w.finish() == null);
    }
}
