package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealStamps;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Final review Q1 A: every seal of a secret has its own stamp, and every mark looks different. */
class SealStampsTest {
    @Test
    void sealsOfOneSecretAllDiffer() {
        for (long seed = 1; seed <= 40; seed++) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.values()[0]);
            assertTrue(w.seals.size() <= SealStamps.count(), "a stamp for every seal");
            Set<Integer> seen = new HashSet<>();
            for (SecretWeb.Seal s : w.seals) assertTrue(seen.add(SealStamps.stamp(seed, s.id())), "seed " + seed);
            for (int c = 0; c < w.clues.size(); c++)
                assertEquals(SealStamps.stamp(seed, w.facts.get(w.clues.get(c).fact()).seal()), SealStamps.ofClue(w, c));
        }
        assertEquals(-1, SealStamps.ofClue(SecretWeb.roll(1, Tuning.values()[0]), -1));
    }

    @Test
    void marksDifferEvenTurned() {
        int n = SealStamps.count(), s = SealStamps.SIZE;
        assertTrue(n >= SealKind.values().length, "service pins use one mark per seal kind");
        Set<String> shapes = new HashSet<>();
        for (int m = 0; m < n; m++) {
            Set<String> turns = new HashSet<>();
            for (int t = 0; t < 4; t++) {
                StringBuilder b = new StringBuilder();
                for (int r = 0; r < s; r++)
                    for (int c = 0; c < s; c++) {
                        int cc = c, rr = r;
                        for (int k = 0; k < t; k++) { int tmp = cc; cc = s - 1 - rr; rr = tmp; }
                        b.append(SealStamps.inked(m, cc, rr) ? '#' : '.');
                    }
                turns.add(b.toString());
            }
            for (String x : turns) assertFalse(shapes.contains(x), "mark " + m + " matches another, turned");
            shapes.addAll(turns);
        }
    }
}
