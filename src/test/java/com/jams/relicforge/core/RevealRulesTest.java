package com.jams.relicforge.core;

import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.RevealRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf481: opening a Research Satchel builds to its best find. */
class RevealRulesTest {
    @Test
    void bestComesLast() {
        List<Integer> ranks = List.of(1, -1, 3, -1, 0, 2);
        List<Integer> order = RevealRules.order(ranks);
        assertEquals(List.of(1, 3, 4, 0, 5, 2), order);
        int last = Integer.MIN_VALUE;
        for (int i : order) {
            assertTrue(ranks.get(i) >= last);
            last = ranks.get(i);
        }
    }

    @Test
    void goodCardsWaitLonger() {
        List<Integer> dealt = List.of(-1, -1, 0, 2, 3);
        int prev = -1;
        List<Integer> gaps = new ArrayList<>();
        for (int n = 0; n < dealt.size(); n++) {
            int at = RevealRules.dealAt(dealt, n);
            assertTrue(at > prev);
            if (n > 0) gaps.add(at - prev);
            prev = at;
        }
        assertTrue(gaps.get(3) > gaps.get(2) && gaps.get(2) > gaps.get(1));
        assertTrue(RevealRules.totalMs(dealt) > RevealRules.dealAt(dealt, 4) + RevealRules.HOLD_MS);
        assertTrue(RevealRules.cardScale(RevealRules.FABLED) > RevealRules.cardScale(RevealRules.RARE));
        assertTrue(RevealRules.bigMoment(RevealRules.FABLED) && !RevealRules.bigMoment(RevealRules.RARE));
    }

    @Test
    void betterSealsTakeLonger() {
        for (Grade g : Grade.values()) {
            assertTrue(RevealRules.openTicks(g) >= 8 && RevealRules.openTicks(g) <= 30);
            if (g.ordinal() > 0) assertTrue(RevealRules.openTicks(g) > RevealRules.openTicks(Grade.values()[g.ordinal() - 1]));
        }
        assertTrue(RevealRules.rustlePitch(1) > RevealRules.rustlePitch(0));
    }
}
