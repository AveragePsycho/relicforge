package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.workshop.CastGame;
import com.jams.relicforge.core.workshop.ShapeGame;
import com.jams.relicforge.core.workshop.StageReport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every line on a results card names a lang key that exists, whether the game gave it short or whole. */
class StageReportLangTest {
    private static void check(StageReport r) {
        for (StageReport.Line l : r.lines()) {
            assertTrue(l.langKey().startsWith("report.relicforge.") && !l.langKey().startsWith("report.relicforge.report."), l.langKey());
            TestLang.assertHas(l.langKey());
        }
    }

    @Test
    void castAndShapeCardsReadAsWords() {
        CastGame pour = new CastGame(ArtifactKind.BLADE, 1);
        while (!pour.done()) pour.tick(pour.tiltFor(pour.ideal()));
        check(pour.report(0.9));
        check(new ShapeGame(ArtifactKind.BLADE, 3, 0.8, 10, 1, 1).report());
    }

    @Test
    void shortKeysStillGetTheirPrefix() {
        assertTrue(new StageReport.Line("heat.band", "1", StageReport.Tone.PLAIN).langKey().equals("report.relicforge.heat.band"));
    }
}
