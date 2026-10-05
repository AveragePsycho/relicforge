package com.jams.relicforge.core;

import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureParts;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.StackCellArt;
import com.jams.relicforge.core.ui.StackEntry;
import com.jams.relicforge.core.ui.StackGlyphs;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** The stack display (rf71) and the parts it shows. */
class StackDisplayTest {

    @Test
    void everyStackEffectAndPayoffHasAWellFormedGlyph() {
        Stream.of(SignatureParts.AFFLICTION_FACETS, SignatureParts.BLESSING_FACETS, List.of("cascade", "prison", "rupture", "sunder", "dot"))
                .flatMap(List::stream).forEach(id -> assertTrue(StackGlyphs.has(id), "no glyph for " + id));
        for (String id : StackGlyphs.ids()) {
            String[] g = StackGlyphs.glyph(id);
            assertEquals(StackGlyphs.SIZE, g.length, id);
            for (String row : g) assertTrue(row.matches("[.#+]{9}"), id + ": " + row);
        }
        assertSame(StackGlyphs.glyph("stacks"), StackGlyphs.glyph("a_packs_own_payoff"), "unknown ids fall back to the bars");
    }

    @Test
    void blessingsComeFirstThenAfflictionsThenTheRest() {
        List<StackEntry> list = new ArrayList<>(List.of(
                entry(StackEntry.Kind.SUNDER, 0, 0, 0),
                entry(StackEntry.Kind.MARK, 1, 2, 6),
                entry(StackEntry.Kind.RELIC, 2, 3, 6),
                entry(StackEntry.Kind.MARK, 3, 6, 6),
                entry(StackEntry.Kind.BLESSING, 4, 1, 5)));
        list.sort(StackEntry.ORDER);
        assertEquals(StackEntry.Kind.BLESSING, list.get(0).kind());
        assertEquals(3, list.get(1).key(), "the fuller affliction first");
        assertEquals(1, list.get(2).key());
        assertEquals(StackEntry.Kind.RELIC, list.get(3).kind());
        assertEquals(StackEntry.Kind.SUNDER, list.get(4).kind());
    }

    @Test
    void onlyRealChangesResend() {
        StackEntry a = entry(StackEntry.Kind.MARK, 1, 2, 6);
        StackEntry later = new StackEntry(a.kind(), a.key(), a.icon(), a.name(), a.colour(), a.stacks(), a.max(), 0, 7, false);
        StackEntry more = new StackEntry(a.kind(), a.key(), a.icon(), a.name(), a.colour(), 3, a.max(), 0, a.ticksLeft(), false);
        assertEquals(StackEntry.changeKey(List.of(a)), StackEntry.changeKey(List.of(later)), "the timer alone isn't a change");
        assertNotEquals(StackEntry.changeKey(List.of(a)), StackEntry.changeKey(List.of(more)));
        assertNotEquals(StackEntry.changeKey(List.of(a)), StackEntry.changeKey(List.of()));
        assertEquals(1, StackEntry.timeLeft(200, 100));
        assertEquals(0.5, StackEntry.timeLeft(50, 100), 1e-9);
        assertEquals(0, StackEntry.timeLeft(-5, 100));
    }

    @Test
    void aCellStaysInsideItsSquare() {
        for (StackEntry e : List.of(entry(StackEntry.Kind.BLESSING, 1, 3, 6), entry(StackEntry.Kind.RELIC, 2, 14, 20),
                new StackEntry(StackEntry.Kind.RELIC, 3, "cascade", "Water Cascade", 0x3A8DFF, 2, 6, 3, 40, false),
                entry(StackEntry.Kind.PRISON, 0, 0, 0))) {
            List<int[]> fills = new ArrayList<>();
            StackCellArt.draw((x0, y0, x1, y1, c) -> fills.add(new int[]{x0, y0, x1, y1}), 10, 20, e, 0.4, false);
            for (int[] f : fills) {
                assertTrue(f[0] >= 10 && f[1] >= 20 && f[2] <= 10 + StackCellArt.CELL && f[3] <= 20 + StackCellArt.CELL, e.toString());
            }
        }
    }

    @Test
    void newPartsAreExplainedAndNamed() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (String f : SignatureParts.AFFLICTION_FACETS) assertTrue(lang.contains("\"signature.relicforge.facet." + f + "\""), f);
        for (String f : SignatureParts.BLESSING_FACETS) assertTrue(lang.contains("\"signature.relicforge.facet." + f + "\""), f);
        for (String t : SignatureParts.AFFLICTION_TRIGGERS) assertTrue(lang.contains("\"signature.relicforge.affliction.gain." + t + "\""), t);
        for (String t : SignatureParts.BLESSING_TRIGGERS) assertTrue(lang.contains("\"signature.relicforge.blessing.gain." + t + "\""), t);
        for (String c : SignatureParts.AFFLICTION_CONSUMES) {
            assertTrue(lang.contains("\"signature.relicforge.consume." + c + "\""), c);
            assertTrue(lang.contains("\"message.relicforge.signature." + c + "\""), c);
        }
        for (String c : SignatureParts.BLESSING_CONSUMES) {
            assertTrue(lang.contains("\"signature.relicforge.consume." + c + "\""), c);
            assertTrue(lang.contains("\"message.relicforge.signature." + c + "\""), c);
        }
        for (StackEntry.Kind k : StackEntry.Kind.values()) {
            assertTrue(lang.contains("\"stack.relicforge." + k.name().toLowerCase(java.util.Locale.ROOT) + "\""), k.name());
        }
        // Every facet has a reference and a cap, and every consume rule too.
        Stream.concat(SignatureParts.AFFLICTION_FACETS.stream(), SignatureParts.BLESSING_FACETS.stream()).forEach(f -> {
            assertTrue(SignatureParts.FACET_REFERENCE.containsKey(f) && SignatureParts.FACET_CAP.containsKey(f), f);
        });
        Stream.concat(SignatureParts.AFFLICTION_CONSUMES.stream(), SignatureParts.BLESSING_CONSUMES.stream()).forEach(c -> {
            assertTrue(SignatureParts.CONSUME_REFERENCE.containsKey(c) && SignatureParts.CONSUME_CAP.containsKey(c), c);
        });
    }

    @Test
    void atOnceRulesGoOffByThemselves() {
        Signature rally = sig("rally");
        assertTrue(rally.consumesAtOnce());
        assertTrue(rally.consumeNeedsFull());
        assertFalse(sig("guard").consumesAtOnce());
        assertTrue(sig("overdrive").consumesAtOnce());
        // Numbers read sensibly.
        List<SignatureText.Line> lines = SignatureText.explain(sig("overdrive"), 10);
        assertTrue(lines.stream().anyMatch(l -> l.key().endsWith("consume.overdrive") && l.args().get(0).equals("6.0")), lines.toString());
    }

    private static Signature sig(String consume) {
        return new Signature(4, "Test", Signature.Side.BLESSING, "fire", "sprint", List.of(new Signature.Facet("keen", 0.2)),
                consume, 6, SignatureParts.STEADY, SignatureParts.FADE, 5, 200, "");
    }

    private static StackEntry entry(StackEntry.Kind kind, long key, int stacks, int max) {
        return new StackEntry(kind, key, kind == StackEntry.Kind.BLESSING ? "ward" : "slow", "x", 0x7FD8FF, stacks, max, 0, 100, false);
    }
}
