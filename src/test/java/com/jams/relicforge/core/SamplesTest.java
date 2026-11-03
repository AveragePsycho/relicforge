package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.Samples;
import com.jams.relicforge.core.secret.Script;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Sampler's stations (rf675): each sample is answered by the input its sign describes, through the real checks. */
class SamplesTest {
    static final String HERE = Word.LEVEL_IDS[0];

    @Test
    void everyStationIsSolvableAsItsSignSays() {
        Script script = Script.roll(42);
        Set<Integer> ids = new HashSet<>();
        for (Samples.Station st : Samples.ALL) {
            if (st.fact() == null) continue;
            assertTrue(st.fact().id() < 0, "sample ids are negative");
            assertTrue(ids.add(st.fact().id()));
            int[] l = st.fact().line();
            switch (st.use()) {
                case PANEL -> {
                    int[] all = new int[l.length];
                    for (int i = 0; i < l.length; i++) all[i] = FactKind.glyph(script, l[i]);
                    int[] span = SealRules.answerSpan(st.fact().kind(), all.length);
                    assertTrue(Samples.answers(script, st, all, false), st.name() + " whole line");
                    assertTrue(Samples.answers(script, st, java.util.Arrays.copyOfRange(all, span[0], span[1]), false), st.name() + " answer only");
                    assertFalse(Samples.answers(script, st, new int[] {all[0]}, false));
                }
                case KNOCK, ANVIL -> {
                    assertTrue(Samples.answers(script, st, SealRules.knocks(st.fact()), true), st.name());
                    assertFalse(Samples.answers(script, st, new int[] {1, 1}, true));
                }
                case ACT -> {
                    boolean ok = switch (st.fact().kind()) {
                        case BELL_SEQUENCE -> ActRules.bell(l, HERE, new int[] {3, 1, 2});
                        case THIN_WALL -> ActRules.thinWall(l, HERE, 0, 2, 2);
                        case HOUR -> ActRules.hour(l, HERE, 1);
                        case SLEEP_SPOT -> ActRules.sleep(l, HERE, 1, 3);
                        case WAIT_TIME -> ActRules.waited(l, HERE, 12) && !ActRules.waited(l, HERE, 11);
                        case RITE -> ActRules.rite(l, Word.OPEN, HERE, 3) && !ActRules.rite(l, Word.OPEN, HERE, 2);
                        case PLACE -> ActRules.atPlace(l, 40, 0) && !ActRules.atPlace(l, 0, 0);
                        case LIFT_CALL -> ActRules.liftCall(l, HERE, new int[] {Word.UP.ordinal(), Word.THREE.ordinal(), Word.ZERO.ordinal(), Word.SEVEN.ordinal()});
                        default -> false;
                    };
                    assertTrue(ok, st.name());
                    assertTrue(ActRules.act(st.fact().kind()), st.name());
                }
                default -> fail(st.name());
            }
        }
        assertEquals(Samples.ALL.size() - 1, ids.size());
        assertEquals(8, Samples.acts());
    }

    @Test
    void waitingSkipsSolved() {
        Samples.Station bell = Samples.ALL.stream().filter(s -> s.name().equals("Bell")).findFirst().orElseThrow();
        assertEquals(1, Samples.waiting(FactKind.BELL_SEQUENCE, Set.of()).size());
        assertEquals(0, Samples.waiting(FactKind.BELL_SEQUENCE, Set.of(bell.fact().id())).size());
    }
}
