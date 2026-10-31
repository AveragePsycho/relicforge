package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.LoungeRules;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The last seal sites: the Staff Lounge's vendor, a Head's portrait, a thin wall. */
class SealSitesTest {
    @Test
    void everySealHasASite() {
        for (SealKind k : SealKind.values()) assertNotNull(SealRules.site(k), k.name());
    }

    @Test
    void recipePicksAreDistinctAndOrdered() {
        List<String> ids = List.of("tin", "copper", "iron", "gold");
        assertEquals(List.of("copper", "gold"), com.jams.relicforge.core.secret.DeepRules.picks(new int[] {1, 2}, ids));
        assertEquals(List.of("copper", "gold"), com.jams.relicforge.core.secret.DeepRules.picks(new int[] {1, 1}, ids));
        assertEquals(3, com.jams.relicforge.core.secret.DeepRules.picks(new int[] {9, 9, 9}, ids).size());
        assertTrue(com.jams.relicforge.core.secret.DeepRules.inOrder(List.of("a", "x", "b", "c"), List.of("a", "b", "c")));
        assertTrue(!com.jams.relicforge.core.secret.DeepRules.inOrder(List.of("b", "a", "c"), List.of("a", "b", "c")));
    }

    @Test
    void vendorTakesOnlyWordsItSells() {
        SecretWeb w = SecretWeb.roll(11, Tuning.STANDARD);
        assertNotNull(LoungeRules.ware(w.script, new int[] {w.script.glyph(Word.BELL)}));
        assertNull(LoungeRules.ware(w.script, new int[] {w.script.glyph(Word.SEVEN)}));
        assertNull(LoungeRules.ware(w.script, new int[] {w.script.glyph(Word.BELL), w.script.glyph(Word.BELL)}));
    }

    @Test
    void placedSitesStandInALevelAndWeaknessesAreSane() {
        List<String> levels = List.of(Word.LEVEL_IDS);
        for (long seed = 0; seed < 300; seed++) {
            SecretWeb w = SecretWeb.roll(seed * 7 + 3, Tuning.STANDARD);
            for (SecretWeb.Seal s : w.seals) {
                if (s.kind() == SealKind.HEAD_WEAKNESS) {
                    SealRules.Weakness k = SealRules.weakness(w, s);
                    assertTrue(levels.contains(k.level()));
                    assertTrue(k.move() >= 0 && k.move() <= 3 && k.seconds() >= 2 && k.seconds() <= 5, k.toString());
                }
                if (s.kind() == SealKind.THIN_PLACE) {
                    assertTrue(levels.contains(SealRules.siteLevel(w, s, FactKind.THIN_WALL)));
                    int h = SealRules.thinHour(w, s);
                    assertTrue(h >= -1 && h <= 3);
                }
            }
        }
    }

    @Test
    void timesOfDay() {
        assertEquals(0, SealRules.timeOfDay(23500));
        assertEquals(0, SealRules.timeOfDay(1000));
        assertEquals(1, SealRules.timeOfDay(6000));
        assertEquals(2, SealRules.timeOfDay(12000));
        assertEquals(3, SealRules.timeOfDay(18000));
        assertEquals(3, SealRules.timeOfDay(18000 + 24000 * 5));
    }
}
