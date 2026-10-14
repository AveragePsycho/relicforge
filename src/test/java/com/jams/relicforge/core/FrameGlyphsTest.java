package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The inscriptions on formed machines' frames (rf355): where they're cut, and that each face's are its own. */
class FrameGlyphsTest {
    private static String key(double[] s) {
        // Either way round, rounded.
        String a = Math.round(s[0] * 1000) + "," + Math.round(s[1] * 1000), b = Math.round(s[2] * 1000) + "," + Math.round(s[3] * 1000);
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    private static boolean same(double[] a, double[] b) {
        boolean fwd = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]) + Math.abs(a[3] - b[3]) < 1e-6;
        boolean back = Math.abs(a[0] - b[2]) + Math.abs(a[1] - b[3]) + Math.abs(a[2] - b[0]) + Math.abs(a[3] - b[1]) < 1e-6;
        return fwd || back;
    }

    @Test
    void everyLineStaysOnItsFaceAndTheSigilIsMirrored() {
        for (long seed = 0; seed < 400; seed++) {
            for (int tier = 0; tier < 3; tier++) {
                List<double[]> all = FrameGlyphs.face(seed, FrameGlyphs.Edges.ALL, tier);
                for (double[] s : all) for (double x : s) assertTrue(x >= 0 && x <= 1, "seed " + seed);
                assertEquals(all.size(), FrameGlyphs.face(seed, FrameGlyphs.Edges.ALL, tier).size(), "the same face cuts the same lines");
                List<double[]> sigil = FrameGlyphs.face(seed, new FrameGlyphs.Edges(false, false, false, false), tier);
                assertTrue(sigil.size() >= 4, "seed " + seed + " tier " + tier + " cut only " + sigil.size());
                Set<String> lines = new HashSet<>();
                for (double[] s : sigil) {
                    lines.add(key(s));
                    // Clear of the trim.
                    for (double x : s) assertTrue(x > FrameGlyphs.TRIM2 && x < 1 - FrameGlyphs.TRIM2, "seed " + seed);
                }
                for (double[] s : sigil) {
                    double[] m = {1 - s[0], s[1], 1 - s[2], s[3]};
                    assertTrue(sigil.stream().anyMatch(o -> same(o, m)), "mirrored, seed " + seed);
                }
            }
        }
    }

    @Test
    void theTrimOutlinesOnlyTheOpenEdgesAndBetterFramesCutMore() {
        long seed = 42;
        int bare = FrameGlyphs.face(seed, new FrameGlyphs.Edges(false, false, false, false), 0).size();
        assertEquals(bare + 1, FrameGlyphs.face(seed, new FrameGlyphs.Edges(true, false, false, false), 0).size());
        assertEquals(bare + 4, FrameGlyphs.face(seed, FrameGlyphs.Edges.ALL, 0).size());
        int temperedBare = FrameGlyphs.face(seed, new FrameGlyphs.Edges(false, false, false, false), 1).size();
        assertEquals(temperedBare + 4 + 4, FrameGlyphs.face(seed, FrameGlyphs.Edges.ALL, 1).size(), "trim and four corner notches");
        int resonantBare = FrameGlyphs.face(seed, new FrameGlyphs.Edges(false, false, false, false), 2).size();
        assertEquals(resonantBare + 8 + 4, FrameGlyphs.face(seed, FrameGlyphs.Edges.ALL, 2).size(), "two trims and the notches");
        // Neighbouring faces wear different sigils.
        List<String> seen = new ArrayList<>();
        for (long s = 0; s < 20; s++) {
            StringBuilder b = new StringBuilder();
            for (double[] l : FrameGlyphs.face(s, new FrameGlyphs.Edges(false, false, false, false), 1)) b.append(key(l)).append(';');
            seen.add(b.toString());
        }
        assertTrue(new HashSet<>(seen).size() >= 15);
        for (ModuleKind k : ModuleKind.values()) assertNotEquals(0, FrameGlyphs.colour(k));
    }
}
