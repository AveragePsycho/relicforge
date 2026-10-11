package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.LastingStatus;
import com.jams.relicforge.core.ui.StackEntry;
import com.jams.relicforge.core.ui.StackGlyphs;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Lasting status on the stack display (rf258). */
class LastingStatusTest {

    private static String lang() throws Exception {
        return Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void everyStatusHasItsOwnGlyphAndAName() throws Exception {
        String lang = lang();
        for (LastingStatus s : LastingStatus.values()) {
            assertTrue(StackGlyphs.has(s.glyph()), "no glyph for " + s);
            assertNotSame(StackGlyphs.glyph("stacks"), StackGlyphs.glyph(s.glyph()), s + " falls back to the bars");
            assertTrue(lang.contains("\"" + s.langKey() + "\""), "no lang line for " + s);
            assertEquals(s.harmful() ? StackEntry.Kind.HEX : StackEntry.Kind.STATUS, s.kind());
            assertEquals(s.harmful(), s.kind().harmful(), "the frame matches");
        }
        for (String id : List.of("stoneskin", "sanctuary", "regrowth")) assertEquals(id, LastingStatus.boonGlyph(id));
        assertEquals(LastingStatus.BOON.glyph(), LastingStatus.boonGlyph("a_packs_own_boon"));
    }

    @Test
    void namesCarryTheirArguments() throws Exception {
        String text = LastingStatus.RESIST.text(LastingStatus.damageArgs(List.of("fire", "#minecraft:is_explosion", "relicforge:shock")));
        List<String> parts = LastingStatus.parts(text);
        assertEquals(List.of("status.relicforge.resist", "#status.relicforge.damage.fire", "Is Explosion", "Shock"), parts);
        assertEquals("status.relicforge.damage.fire", LastingStatus.key(parts.get(1)));
        assertNull(LastingStatus.key(parts.get(2)), "a literal argument");
        assertEquals(List.of("status.relicforge.guarded"), LastingStatus.parts(LastingStatus.GUARDED.text()));
        assertEquals(List.of("status.relicforge.boon", "a/b"), LastingStatus.parts(LastingStatus.BOON.text("a|b")), "a separator in an argument can't split it");
        assertEquals("Armor Toughness", LastingStatus.fallback("attribute.name.generic.armor_toughness"));
        assertEquals("Wolf", LastingStatus.fallback("entity.minecraft.wolf"));
        // Every plain damage word resist knows has a line; so does every reveal.
        String lang = lang();
        for (String w : List.of("any", "fire", "freezing", "lightning", "explosion", "fall", "projectile", "magic", "wither", "drowning",
                "melee", "relic")) {
            assertTrue(lang.contains("\"status.relicforge.damage." + w + "\""), w);
        }
        for (String what : com.jams.relicforge.core.compose.IllusionRules.REVEAL) {
            assertTrue(lang.contains("\"" + LastingStatus.key(LastingStatus.revealArg(what)) + "\""), what);
        }
    }

    @Test
    void statusSitsWithBlessingsAndHexesAfterAfflictions() {
        List<StackEntry> list = new ArrayList<>(List.of(
                new StackEntry(StackEntry.Kind.HEX, 1, "taunted", "", 0xFFFFFF, 0, 0, 0, 40, false),
                new StackEntry(StackEntry.Kind.MARK, 2, "slow", "", 0xFFFFFF, 2, 6, 0, 40, false),
                new StackEntry(StackEntry.Kind.STATUS, 3, "resist", "", 0xFFFFFF, 0, 0, 0, 40, false)));
        list.sort(StackEntry.ORDER);
        assertEquals(StackEntry.Kind.STATUS, list.get(0).kind());
        assertEquals(StackEntry.Kind.MARK, list.get(1).kind());
        assertEquals(StackEntry.Kind.HEX, list.get(2).kind());
    }
}
