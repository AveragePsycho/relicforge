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
 * Barrier Arts (cornerstone 40): boxes fitted by aim, techniques learned by practice.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class BarrierArtsTest {
    @Test
    void barrierBoxesFitByAimAndTechniquesComeWithPractice() {
        assertTrue(BoxMath.margin(0, false) < BoxMath.margin(10, false));
        assertTrue(BoxMath.margin(10, true) <= BoxMath.margin(0, false) + 1e-9, "true edge fits as closely as a box can");
        BarrierArts a = BarrierArts.FRESH;
        assertTrue(a.known(Rarity.RARE).contains(Technique.BOX));
        assertFalse(a.known(Rarity.RARE).contains(Technique.CAGE));
        assertFalse(Technique.CAGE.known(Rarity.MYTHIC, 0));
        assertTrue(Technique.CAGE.known(Rarity.MYTHIC, 24));
        assertEquals(a, BarrierArts.fromJson(a.toJson()));
        BarrierSpec spec = BarrierSpec.of(CornerstoneFixtures.relic(1, Rarity.FABLED, BarrierRite.DELIVERY, List.of("burst_damage"), List.of(), List.of(),
                List.of("force")).signature().rite());
        Panel p = new Panel("relic:1", Txt.lit("T"), 0xFFFFFF, List.of(BarrierPanel.page(a, spec, Rarity.FABLED, 0)));
        assertNull(new PanelAction(BarrierPanel.PAGE, BarrierPanel.SLOT + "0", "slab").check(p));
        assertNotNull(new PanelAction(BarrierPanel.PAGE, BarrierPanel.SLOT + "0", "cage").check(p), "not learned yet");
        assertNotNull(new PanelAction(BarrierPanel.PAGE, BarrierPanel.RELEASE, "").check(p), "nothing to let go");
    }

}
