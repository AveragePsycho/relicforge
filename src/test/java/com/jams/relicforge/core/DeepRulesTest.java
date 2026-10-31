package com.jams.relicforge.core;

import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.secret.DeepRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 10: the deep layer's sites and what they give. */
class DeepRulesTest {
    @Test
    void deepSealsHaveSites() {
        assertEquals(SealRules.Site.HATCH, SealRules.site(SealKind.SKY_HATCH));
        assertEquals(SealRules.Site.BREACH_GATE, SealRules.site(SealKind.BREACH_WORD));
        assertEquals(SealRules.Site.JOURNAL, SealRules.site(SealKind.ARCHIVIST_NAME));
        assertEquals(SealRules.Site.ANVIL, SealRules.site(SealKind.CANON_RECIPE));
        assertEquals(SealRules.Site.INDEX, SealRules.site(SealKind.THE_AUTHOR));
    }

    @Test
    void forgingRhythmIsStruck() {
        assertTrue(SealRules.knocked(FactKind.FORGE_SEQUENCE));
        for (long seed = 0; seed < 300; seed++) {
            SecretWeb w = SecretWeb.roll(seed * 13 + 1, Tuning.STANDARD);
            for (SecretWeb.Fact f : w.facts) {
                if (f.kind() != FactKind.FORGE_SEQUENCE) continue;
                int[] blows = SealRules.knocks(f);
                assertEquals(f.line().length, blows.length);
                for (int b : blows) assertTrue(b >= 1 && b <= 3);
            }
        }
    }

    @Test
    void hatchIsHighInTheWall() {
        int radius = 15000, out = 12, thick = 48, top = 320;
        assertTrue(DeepRules.hatch(radius + 3, radius, out, thick, 310, top));
        assertTrue(DeepRules.hatch(radius - out, radius, out, thick, 300, top));
        assertFalse(DeepRules.hatch(radius + 3, radius, out, thick, 200, top));
        assertFalse(DeepRules.hatch(radius - 100, radius, out, thick, 310, top));
        assertFalse(DeepRules.hatch(radius + thick + 10, radius, out, thick, 310, top));
    }

    @Test
    void nameOnlyBeforeActOne() {
        assertTrue(DeepRules.beforeActOne(Stage.DORMANT));
        assertTrue(DeepRules.beforeActOne(Stage.PRELUDE));
        assertFalse(DeepRules.beforeActOne(Stage.OPENING));
        assertFalse(DeepRules.beforeActOne(Stage.CURED));
        for (int r = 0; r < 50; r++) {
            int a = DeepRules.anchor(r, 3, 9);
            assertTrue(a >= 0 && a < 9);
            assertEquals(a, DeepRules.anchor(r, 3, 9));
        }
    }

    @Test
    void canonIsStableAndSpread() {
        List<String> ids = List.of("burn", "freeze", "shock", "heal", "pull", "push", "blink", "root");
        List<String> shuffled = List.of("root", "blink", "push", "pull", "heal", "shock", "freeze", "burn");
        Set<String> seen = new HashSet<>();
        for (int roll = 0; roll < 200; roll++) {
            String c = DeepRules.canon(ids, roll, 4);
            assertNotNull(c);
            assertEquals(c, DeepRules.canon(shuffled, roll, 4));
            seen.add(c);
        }
        assertTrue(seen.size() >= 6, "canon picks spread over the book: " + seen);
        assertNull(DeepRules.canon(List.of(), 1, 1));
    }
}
