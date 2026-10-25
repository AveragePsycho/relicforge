package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.barrier.BarrierArts;
import com.jams.relicforge.core.barrier.BarrierPanel;
import com.jams.relicforge.core.barrier.BarrierSpec;
import com.jams.relicforge.core.barrier.BoxMath;
import com.jams.relicforge.core.barrier.Technique;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.mind.MindlinkPanel;
import com.jams.relicforge.core.mind.MindlinkSpec;
import com.jams.relicforge.core.mind.Web;
import com.jams.relicforge.core.phoenix.Ashes;
import com.jams.relicforge.core.phoenix.PhoenixPanel;
import com.jams.relicforge.core.phoenix.PhoenixSpec;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.ravenous.Diet;
import com.jams.relicforge.core.ravenous.Hunger;
import com.jams.relicforge.core.ravenous.RavenousPanel;
import com.jams.relicforge.core.ravenous.RavenousSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.BarrierRite;
import com.jams.relicforge.core.rite.MindlinkRite;
import com.jams.relicforge.core.rite.PhoenixRite;
import com.jams.relicforge.core.rite.RavenousRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.RitualistRite;
import com.jams.relicforge.core.rite.StarchartRite;
import com.jams.relicforge.core.rite.WarbandRite;
import com.jams.relicforge.core.ritual.Grimoire;
import com.jams.relicforge.core.ritual.Ritual;
import com.jams.relicforge.core.ritual.RitualMath;
import com.jams.relicforge.core.ritual.RitualPanel;
import com.jams.relicforge.core.ritual.RitualSpec;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.star.Chart;
import com.jams.relicforge.core.star.Shape;
import com.jams.relicforge.core.star.StarField;
import com.jams.relicforge.core.star.StarPanel;
import com.jams.relicforge.core.star.StarSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.warband.Formation;
import com.jams.relicforge.core.warband.Rank;
import com.jams.relicforge.core.warband.Roster;
import com.jams.relicforge.core.warband.WarbandPanel;
import com.jams.relicforge.core.warband.WarbandSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Starchart (cornerstone 37): the turning field, shapes and constellations, and (polish P10) the chart press.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class StarchartTest {
    @Test
    void starsTurnWithTheSkyAndConstellationsTakeShape() {
        // Noon: the sun is overhead and the sky's "up" (local +Y) points straight up.
        double[] up = new double[3];
        int above = 0;
        for (int i = 0; i < StarField.COUNT; i++) {
            double[] l = StarField.local(i);
            double[] w = StarField.world(i, 0);
            assertEquals(1, Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]), 1e-9);
            assertEquals(l[1], w[1], 1e-9, "at time 0 heights are the sky's own");
            if (StarField.up(i, 0.5f)) above++;
        }
        assertTrue(above > StarField.COUNT / 4 && above < StarField.COUNT * 3 / 4, "about half the field is up at midnight");
        // Aiming at a star finds it.
        for (int i = 0; i < StarField.COUNT; i++) {
            double[] w = StarField.world(i, 0.5f);
            if (w[1] <= StarField.HORIZON + 0.05) continue;
            assertEquals(i, StarField.aimed(w[0], w[1], w[2], 0.5f, 1));
        }
        assertEquals(Shape.PAIR, Shape.of(2, false));
        assertEquals(Shape.WARD, Shape.of(3, true));
        assertEquals(Shape.ARROW, Shape.of(3, false));
        assertEquals(Shape.CROWN, Shape.of(5, true));
        assertEquals(Shape.HUNTER, Shape.of(6, false));
        Chart c = Chart.EMPTY;
        for (int s = 0; s < 6; s++) c = c.charting(s * 7);
        for (int s = 0; s < 6; s++) c = c.drafting(s * 7, true);
        assertSame(c, c.drawn(false, 4, 2, true), "too many stars for Rare");
        Chart drawn = c.drawn(false, 7, 3, true);
        assertEquals(1, drawn.constellations().size());
        assertTrue(drawn.constellations().get(0).named(), "big ones take names at Fabled");
        assertTrue(drawn.linked(0) && !drawn.drafting(0, true).draft().contains(0), "a star belongs to one constellation");
        assertEquals(drawn, Chart.fromJson(drawn.toJson()));
        StarSpec spec = new StarSpec(7, 3, true, false, 0.5, false, false);
        Panel p = new Panel("relic:1", Txt.lit("T"), 0xFFFFFF, List.of(StarPanel.page(c, spec, 0.5f)));
        assertNull(new PanelAction(StarPanel.PAGE, StarPanel.DRAW_CLOSED, "").check(p));
        assertEquals(1, StarPanel.apply(c, spec, new PanelAction(StarPanel.PAGE, StarPanel.DRAW_OPEN, "")).constellations().size());
        Chart.Constellation k = drawn.constellations().get(0);
        assertEquals(spec.dayShare() * StarSpec.NAMED, spec.strength(k, false, 0.5f), 1e-9);
    }


    /** Polish P10: a chart needs a look well up into the sky, so a call aimed at a foe never turns into one. */
    @Test
    void chartingNeedsALookUpAndNeverShadowsTheStarfall() {
        assertEquals(Math.sin(Math.toRadians(25)), StarchartRite.CHART_LOOK_UP, 0.01);
        for (boolean star : List.of(false, true)) {
            for (boolean fall : List.of(false, true)) {
                var b = CastBindings.assign(StarchartRite.actions(star, fall));
                assertEquals(star ? StarchartRite.CHART : StarchartRite.CALL, b.idFor(Input.CAST));
                if (fall) assertEquals(StarchartRite.STARFALL, b.idFor(Input.SNEAK_CAST), "the starfall keeps sneak-cast");
            }
        }
    }
}
