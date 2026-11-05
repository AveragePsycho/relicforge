package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The tactile pass: every act Fact is done by doing what its line says, and not by doing something else. */
class ActRulesTest {
    static String lv(int token) {
        return Word.LEVEL_IDS[token - Word.LOBBY.ordinal()];
    }

    static String other(String level) {
        return level.equals("lobby") ? "hotel" : "lobby";
    }

    @Test
    void everyActFactIsDoneByItsLine() {
        int seen = 0;
        for (long seed = 0; seed < 80; seed++) {
            SecretWeb w = SecretWeb.roll(seed * 17 + 3, Tuning.STANDARD);
            for (SecretWeb.Fact f : w.facts) {
                int[] l = f.line();
                switch (f.kind()) {
                    case BELL_SEQUENCE -> {
                        int[] g = new int[l.length - 3];
                        for (int i = 3; i < l.length; i++) g[i - 3] = l[i];
                        assertTrue(ActRules.bell(l, lv(l[0]), g));
                        assertFalse(ActRules.bell(l, other(lv(l[0])), g));
                        g[0]++;
                        assertFalse(ActRules.bell(l, lv(l[0]), g));
                    }
                    case THIN_WALL -> {
                        int d = l[1] - Word.NORTH.ordinal(), t = l[3] - Word.DAWN.ordinal();
                        assertTrue(ActRules.thinWall(l, lv(l[0]), d, t, 2));
                        assertFalse(ActRules.thinWall(l, lv(l[0]), d, t, 1));
                        assertFalse(ActRules.thinWall(l, lv(l[0]), (d + 1) % 4, t, 3));
                        assertFalse(ActRules.thinWall(l, lv(l[0]), d, (t + 1) % 4, 3));
                    }
                    case PLACE -> {
                        int[] p = ActRules.place(l);
                        assertTrue(ActRules.atPlace(l, p[0] + 5, p[1] - 5));
                        assertFalse(ActRules.atPlace(l, p[0] + 40, p[1]));
                        assertTrue(Math.abs(p[0]) + Math.abs(p[1]) >= 100, "at least ten tens out");
                    }
                    case RITE -> {
                        Word verb = ActRules.riteVerb(l);
                        int n = Math.max(1, l[3]);
                        assertTrue(ActRules.rite(l, verb, lv(l[2]), n));
                        assertFalse(ActRules.rite(l, verb, lv(l[2]), n - 1));
                        assertFalse(ActRules.rite(l, verb, other(lv(l[2])), n));
                        assertFalse(ActRules.rite(l, Word.verb(verb.ordinal() - Word.OPEN.ordinal() + 1), lv(l[2]), n));
                    }
                    case HOUR -> {
                        int t = l[1] - Word.DAWN.ordinal();
                        assertTrue(ActRules.hour(l, lv(l[0]), t));
                        assertFalse(ActRules.hour(l, lv(l[0]), (t + 2) % 4));
                    }
                    case SLEEP_SPOT -> {
                        int d = l[2] - Word.NORTH.ordinal(), t = l[3] - Word.DAWN.ordinal();
                        assertTrue(ActRules.sleep(l, lv(l[1]), d, t));
                        assertFalse(ActRules.sleep(l, lv(l[1]), (d + 2) % 4, t));
                    }
                    case WAIT_TIME -> {
                        int s = l[1] * 10 + l[2];
                        assertTrue(ActRules.waited(l, lv(l[3]), s));
                        assertTrue(ActRules.waited(l, lv(l[3]), s + ActRules.WAIT_SLACK));
                        assertFalse(ActRules.waited(l, lv(l[3]), s - 1));
                        assertFalse(ActRules.waited(l, lv(l[3]), s + ActRules.WAIT_SLACK + 1));
                    }
                    case HEAD_TELL -> {
                        assertTrue(ActRules.headTell(l, lv(l[0]), l[1], 4));
                        assertFalse(ActRules.headTell(l, lv(l[0]), (l[1] + 1) % 4, 4));
                        // A Head with fewer moves: the digit counts round them (audit rf675).
                        assertTrue(ActRules.headTell(l, lv(l[0]), l[1] % 3, 3));
                        assertFalse(ActRules.headTell(l, lv(l[0]), l[1], 0));
                    }
                    default -> {
                        continue;
                    }
                }
                seen++;
            }
        }
        assertTrue(seen > 100, "acts rolled: " + seen);
    }

    @Test
    void placeBearings() {
        int[] north = {Word.NORTH.ordinal(), Word.ONE.ordinal(), Word.TWO.ordinal(), Word.ZERO.ordinal()};
        assertArrayEquals(new int[] {0, -120}, ActRules.place(north));
        int[] west = {Word.WEST.ordinal(), Word.TWO.ordinal(), Word.ZERO.ordinal(), Word.ZERO.ordinal()};
        assertArrayEquals(new int[] {-200, 0}, ActRules.place(west));
    }

    @Test
    void onlyDeedsAreActs() {
        for (FactKind k : FactKind.values()) {
            boolean written = k == FactKind.NAME || k == FactKind.WRIT_WORD || k == FactKind.REGION_CODE || k == FactKind.ROOM_NUMBER;
            if (written) assertFalse(ActRules.act(k), k.name());
        }
        assertEquals(12, ActRules.ACTS.size());   // + lift call (audit Q6 A), + way (Withheld Index)
    }
}
