package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.BoneShape;
import com.jams.relicforge.core.visual.ScorchShape;
import com.jams.relicforge.core.visual.TabletShape;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Fire scorch, lightning burns, bone spurs and rune tablets (rf133). */
class ElementMarksTest {

    @Test
    void lichtenbergStaysInsideItsRadiusThinsOutwardAndIsBounded() {
        for (long seed = 0; seed < 100; seed++) {
            double radius = 0.8 + seed % 5 * 0.6;
            List<ScorchShape.Burn> burns = ScorchShape.lichtenberg(new Random(seed), radius);
            assertTrue(burns.size() >= 8, "a figure, not a dot");
            assertTrue(burns.size() <= ScorchShape.MAX_BURNS);
            for (ScorchShape.Burn b : burns) {
                assertTrue(Math.hypot(b.x1(), b.z1()) <= radius * 1.05 + 1e-9);
                assertTrue(b.width() > 0 && b.width() < 0.12);
                if (b.depth() > 0) assertTrue(b.width() < 0.075);
            }
        }
    }

    @Test
    void blotchIsSolidInTheMiddleAndGoneOutsideItsRadius() {
        for (long seed = 0; seed < 50; seed++) {
            assertTrue(ScorchShape.blotch(0, 0, 1.5, seed) > 0.5);
            for (int a = 0; a < 16; a++) {
                double q = a * Math.PI / 8;
                assertEquals(0, ScorchShape.blotch(Math.cos(q) * 1.6, Math.sin(q) * 1.6, 1.5, seed), 1e-9);
            }
        }
        assertEquals(0, ScorchShape.blotch(0, 0, 0, 1));
    }

    @Test
    void marksFadeInStayAndFadeOutAndEmbersGoOut() {
        assertEquals(0, ScorchShape.presence(-1));
        assertEquals(1, ScorchShape.presence(100), 1e-9);
        assertTrue(ScorchShape.presence(ScorchShape.LIFE_TICKS - 10) < 0.2);
        assertEquals(0, ScorchShape.presence(ScorchShape.LIFE_TICKS));
        assertEquals(1, ScorchShape.heat(0), 1e-9);
        assertEquals(0, ScorchShape.heat(ScorchShape.COOL_TICKS));
        for (ScorchShape.Ember e : ScorchShape.embers(new Random(3), 1.4)) {
            assertTrue(Math.hypot(e.x(), e.z()) < 1.4);
            assertEquals(0, ScorchShape.emberGlow(e, ScorchShape.EMBER_TICKS));
            double g = ScorchShape.emberGlow(e, 5);
            assertTrue(g >= 0 && g <= 1);
        }
    }

    @Test
    void spursTaperToAPointAndRiseStandAndSink() {
        for (long seed = 0; seed < 100; seed++) {
            for (BoneShape.Spur s : BoneShape.cluster(new Random(seed), 1.3)) {
                assertEquals(0, BoneShape.thickness(s, 1), 1e-9);
                assertTrue(BoneShape.thickness(s, 0.12) > BoneShape.thickness(s, 0.5));
                double[] tip = BoneShape.spine(s, 1);
                assertTrue(tip[1] > 0);
                // Bends outward, the way it faces.
                assertTrue(tip[0] * s.dirX() + tip[2] * s.dirZ() > 0);
            }
            for (BoneShape.Spur s : BoneShape.ribcage(new Random(seed), 3, 1.6)) {
                double[] tip = BoneShape.spine(s, 1);
                // Ribs curl in over the middle without crossing it.
                double tx = s.ox() + tip[0], tz = s.oz() + tip[2];
                assertTrue(Math.hypot(tx, tz) < Math.hypot(s.ox(), s.oz()));
                assertTrue(Math.hypot(tx, tz) > 0.5);
            }
        }
        assertEquals(0, BoneShape.risen(0, 30));
        assertEquals(1, BoneShape.risen(BoneShape.GROW_TICKS + 10, 30), 1e-9);
        assertEquals(0, BoneShape.risen(BoneShape.lifetime(30), 30), 1e-9);
    }

    @Test
    void tabletsRiseFromBelowHangAboveTheGroundThenDrop() {
        for (long seed = 0; seed < 100; seed++) {
            List<TabletShape.Tablet> all = TabletShape.cluster(new Random(seed), 1.4);
            all.addAll(TabletShape.circle(new Random(seed), 3, 1.4));
            for (TabletShape.Tablet t : all) {
                assertTrue(TabletShape.pose(t, 0, 60)[1] + t.height() / 2 <= 0.01, "starts in the ground");
                double[] held = TabletShape.pose(t, 30, 60);
                assertTrue(held[1] - t.height() / 2 > -0.05, "hangs clear of the ground");
                assertTrue(TabletShape.pose(t, 60, 60)[1] < held[1]);
                assertTrue(t.glyph().size() >= 5);
                for (double[] p : t.glyph()) {
                    if (Double.isNaN(p[0])) continue;
                    assertTrue(Math.abs(p[0]) <= 0.71 && Math.abs(p[1]) <= 0.71);
                }
            }
        }
    }
}
