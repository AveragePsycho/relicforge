package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Reactions;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 8: remembered places, near-solved Facts, stalled servers, plain clues. */
class ReactionsTest {
    @Test
    void placesMergeAndForgetTheLightestOldest() {
        List<Reactions.Place> ps = new ArrayList<>();
        ps = Reactions.remember(ps, new Reactions.Place("o", 0, 64, 0, Reactions.Kind.BED, 1));
        ps = Reactions.remember(ps, new Reactions.Place("o", 3, 64, 2, Reactions.Kind.DEATH, 2));
        assertEquals(1, ps.size(), "same place");
        assertEquals(Reactions.Kind.DEATH, ps.get(0).kind(), "the heavier kind wins");
        ps = Reactions.remember(ps, new Reactions.Place("n", 3, 64, 2, Reactions.Kind.BED, 3));
        assertEquals(2, ps.size(), "another dimension is another place");
        for (int i = 0; i < 40; i++) ps = Reactions.remember(ps, new Reactions.Place("o", 100 * i + 100, 64, 0, Reactions.Kind.BED, 10 + i));
        assertEquals(Reactions.MOST_PLACES, ps.size());
        assertTrue(ps.stream().anyMatch(p -> p.kind() == Reactions.Kind.DEATH), "a death outlasts beds");
        assertFalse(ps.stream().anyMatch(p -> p.at() == 10), "the oldest bed went");
    }

    @Test
    void nearSolvedNeedsTwoButNotAll() {
        SecretWeb w = SecretWeb.roll(11, Tuning.STANDARD);
        SecretWeb.Fact f = w.facts.get(0);
        assertTrue(Reactions.nearSolved(w, List.of(f.clues()[0])).isEmpty());
        assertEquals(Set.of(0), Reactions.nearSolved(w, List.of(f.clues()[0], f.clues()[1])));
        List<Integer> all = new ArrayList<>();
        for (int c : f.clues()) all.add(c);
        assertTrue(Reactions.nearSolved(w, all).isEmpty(), "a Fact fully pinned has nothing left to tidy");
        assertEquals(List.of(f.clues()[2]), Reactions.unpinned(w, 0, List.of(f.clues()[0], f.clues()[1])));
    }

    @Test
    void stallsAfterFourSharedHours() {
        assertFalse(Reactions.stalled(Reactions.STALL - 1, 0));
        assertTrue(Reactions.stalled(Reactions.STALL + 500, 500));
    }

    @Test
    void plainShowsTheWholeLine() {
        SecretWeb w = SecretWeb.roll(5, Tuning.STANDARD);
        for (SecretWeb.Clue c : w.clues) {
            int[] plain = Reactions.plain(w, c), shown = w.glyphs(c);
            assertEquals(plain.length, shown.length);
            for (int i = 0; i < plain.length; i++) {
                assertTrue(plain[i] >= 0);
                if (shown[i] >= 0) assertEquals(shown[i], plain[i]);
            }
        }
        assertArrayEquals(Reactions.plain(w, w.clues.get(0)), Reactions.plain(w, w.clues.get(1)));
    }
}
