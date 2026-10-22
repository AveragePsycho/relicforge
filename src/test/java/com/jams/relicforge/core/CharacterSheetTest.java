package com.jams.relicforge.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.ui.CharacterSheetArt;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CharacterSheetTest {
    @Test
    void numbersKeepThePrecisionThatMatters() {
        assertEquals("0.15", CharacterSheetArt.num(0.15));
        assertEquals("8.85", CharacterSheetArt.num(8.849));
        assertEquals("28", CharacterSheetArt.num(28.0));
        assertEquals("91.5", CharacterSheetArt.num(91.5));
        assertEquals("244", CharacterSheetArt.num(244.3));
        assertEquals("0", CharacterSheetArt.num(-0.001));
        assertEquals("+0.4%", CharacterSheetArt.amount("crit_chance", 0.004));
        assertEquals("+0.3%", CharacterSheetArt.amount("knockback_res", 0.003));
    }

    @Test
    void everyKeyTheSheetDrawsIsTranslated() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<Attribute, Double> attrs = new EnumMap<>(Attribute.class);
        List<CharacterSheetArt.Attr> rows = new ArrayList<>();
        for (Attribute a : Attribute.values()) {
            attrs.put(a, 12.0);
            rows.add(new CharacterSheetArt.Attr(a, a.id(), 10, 12));
        }
        List<CharacterSheetArt.Line> lines = new ArrayList<>();
        for (StatSheet.Line l : StatSheet.of(attrs, StatRules.fromAttributes(attrs))) lines.add(new CharacterSheetArt.Line(l, l.stat(), Double.NaN));
        for (int unspent : new int[] {0, 3, 3104}) {
            TestCanvas c = new TestCanvas();
            for (int scroll = 0; scroll < 40; scroll += 5) {
                CharacterSheetArt.draw(c, new CharacterSheetArt.Sheet(35, 104, 1529, 0.07, unspent, rows, lines), 0, 0, 1, scroll, false, 0);
            }
            assertTrue(c.keys.stream().anyMatch(k -> k.equals("=" + String.format(java.util.Locale.ROOT, "%,d", unspent))), "the count is drawn");
            for (String k : c.keys) if (!k.startsWith("=")) assertTrue(lang.contains("\"" + k + "\""), k);
        }
    }
}
