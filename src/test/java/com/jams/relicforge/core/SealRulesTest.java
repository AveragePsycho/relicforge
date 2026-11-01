package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 6: every Fact at a built site is answered by its own line (or knocks), and every clue can be found. */
class SealRulesTest {
    @Test
    void everyCarrierRidesABuiltOne() {
        for (Carrier c : Carrier.values()) assertTrue(SealRules.BUILT.contains(SealRules.inGame(c)), c.name());
    }

    @Test
    void factsAnswerTheirSeal() {
        for (long seed = 0; seed < 60; seed++) {
            SecretWeb w = SecretWeb.roll(seed * 31 + 5, Tuning.STANDARD);
            Set<Integer> open = new HashSet<>(), answered = new HashSet<>();
            for (SecretWeb.Seal s : w.seals) {
                SealRules.Site site = SealRules.site(s.kind());
                if (site == null) continue;
                for (int f : s.facts()) {
                    SecretWeb.Fact fact = w.facts.get(f);
                    // Facts done out in the world (the tactile pass) never light a lamp on a panel.
                    if (com.jams.relicforge.core.secret.ActRules.act(fact.kind())) {
                        answered.add(f);
                        continue;
                    }
                    boolean knock = SealRules.knocked(fact.kind());
                    int[] entered = knock ? SealRules.knocks(fact) : SealRules.answer(w, fact);
                    int got = SealRules.match(w, site, entered, knock, answered, open);
                    // Two Facts at one site may share a line; then either one lights a lamp, never a wrong seal's.
                    assertTrue(got >= 0, "seed " + seed + " fact " + f);
                    assertEquals(site, SealRules.site(w.seals.get(w.facts.get(got).seal()).kind()));
                    answered.add(got);
                }
                // Every Fact of this seal answered (shared lines included) once each line has been keyed as often as it appears.
                for (int f : s.facts()) {
                    if (answered.contains(f)) continue;
                    SecretWeb.Fact fact = w.facts.get(f);
                    boolean knock = SealRules.knocked(fact.kind());
                    answered.add(SealRules.match(w, site, knock ? SealRules.knocks(fact) : SealRules.answer(w, fact), knock, answered, open));
                }
                assertTrue(SealRules.complete(s, answered), "seed " + seed + " seal " + s.id());
            }
        }
    }

    @Test
    void panelsTakeJustTheAnswer() {
        for (long seed = 0; seed < 60; seed++) {
            SecretWeb w = SecretWeb.roll(seed * 17 + 2, Tuning.STANDARD);
            for (SecretWeb.Seal s : w.seals) {
                SealRules.Site site = SealRules.site(s.kind());
                if (site == null) continue;
                Set<Integer> answered = new HashSet<>();
                for (int f : s.facts()) {
                    SecretWeb.Fact fact = w.facts.get(f);
                    if (!SealRules.typed(fact.kind())) continue;
                    int[] k = SealRules.keyed(w, fact);
                    assertTrue(k.length >= SealRules.MIN_KEYED, fact.kind() + " keys " + k.length);
                    int got = SealRules.match(w, site, k, false, answered, Set.of());
                    assertTrue(got >= 0, "seed " + seed + " fact " + f);
                    answered.add(got);
                }
            }
        }
    }

    @Test
    void sitesWithOnlyActsHaveNoKeys() {
        for (long seed = 0; seed < 60; seed++) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.STANDARD);
            for (SealRules.Site site : SealRules.Site.values()) {
                boolean typed = false;
                for (SecretWeb.Seal s : SealRules.at(w, site, Set.of()))
                    for (int f : s.facts()) typed |= SealRules.typed(w.facts.get(f).kind());
                assertEquals(typed, SealRules.keys(w, site, Set.of(), Set.of()));
            }
            for (SealRules.Site site : new SealRules.Site[] {SealRules.Site.THIN, SealRules.Site.ANVIL, SealRules.Site.FURNACE, SealRules.Site.ATHANOR})
                assertTrue(!SealRules.keys(w, site, Set.of(), Set.of()), site.name());
        }
    }

    @Test
    void wrongLinesOpenNothing() {
        SecretWeb w = SecretWeb.roll(7, Tuning.STANDARD);
        for (SealRules.Site site : SealRules.Site.values())
            assertEquals(-1, SealRules.match(w, site, new int[] {39, 39, 39, 39, 39, 39, 39, 39, 39}, false, Set.of(), Set.of()));
    }

    @Test
    void knocksGroupByPauses() {
        assertArrayEquals(new int[] {3, 1, 2}, SealRules.group(List.of(0L, 5L, 10L, 30L, 60L, 66L)));
        assertArrayEquals(new int[] {1}, SealRules.group(List.of(4L)));
    }

    @Test
    void knockPatternsAreTheirCounts() {
        SecretWeb w = SecretWeb.roll(3, Tuning.STANDARD);
        for (SecretWeb.Fact f : w.facts) {
            if (f.kind() != FactKind.KNOCK_PATTERN) continue;
            int[] k = SealRules.knocks(f);
            assertEquals(f.line().length - 1, k.length);
            for (int n : k) assertTrue(n >= 1 && n <= 4);
        }
    }

    @Test
    void cluesAreReachableOnceTheirSealIsOpen() {
        for (long seed = 0; seed < 40; seed++) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.STANDARD);
            Set<Integer> all = new HashSet<>();
            for (int i = 0; i < w.seals.size(); i++) all.add(i);
            for (SecretWeb.Clue c : w.clues) {
                assertTrue(SealRules.reachable(w, c, all));
                if (c.behind() < 0) assertTrue(SealRules.reachable(w, c, Set.of()));
                else if (SealRules.site(w.seals.get(c.behind()).kind()) != null) assertFalse(SealRules.reachable(w, c, Set.of()));
                String home = SealRules.home(w, c);
                if (c.behind() >= 0 && w.seals.get(c.behind()).kind() == SealKind.RESEARCH_DOOR)
                    assertEquals(SealRules.RESEARCH_FLOOR, home);
                else if (home != null && !home.equals(SealRules.OFF_PLAN))
                    assertTrue(List.of(Word.LEVEL_IDS).contains(home), home);
            }
        }
    }
}
