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
 * Mindlink (cornerstone 38): the web, its links and (polish P10) the one-mind press against the link press.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class MindlinkTest {
    @Test
    void mindlinkWebGrowsAndFitsItsLinks() {
        Web w = Web.EMPTY;
        for (int i = 0; i < 4; i++) w = w.linked(Web.Link.fresh("u" + i, "N" + i, "minecraft:wolf"), 2);
        assertEquals(2, w.size(), "Rare holds two");
        assertEquals(0.5, w.links().get(0).strengthShare(), 1e-9);
        w = w.held(Set.of("u0"), Web.FULL_TICKS);
        assertEquals(1, w.links().get(0).strengthShare(), 1e-9);
        assertEquals(0.5, w.links().get(1).strengthShare(), 1e-9);
        w = w.tuned(1, "pain", false);
        assertFalse(w.links().get(1).pain());
        assertEquals(w, Web.fromJson(w.toJson()));
        MindlinkSpec rare = new MindlinkSpec(2, 32, 0.3, false, 0, 0.2, 100);
        Panel p = new Panel("relic:1", Txt.lit("T"), 0xFFFFFF, List.of(MindlinkPanel.page(w, rare, Set.of("u0"))));
        assertNotNull(new PanelAction(MindlinkPanel.PAGE, "sight:0", "true").check(p), "no sight at Rare");
        assertNull(new PanelAction(MindlinkPanel.PAGE, "pain:1", "true").check(p));
        assertEquals(1, MindlinkPanel.apply(w, new PanelAction(MindlinkPanel.PAGE, MindlinkPanel.UNLINK + "0", "")).size());
        int[] links = {2, 5, 6};
        for (int t = 0; t < 3; t++) {
            Rite rite = CornerstoneFixtures.relic(9, CornerstoneFixtures.TIERS.get(t), MindlinkRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("psychic")).signature().rite();
            MindlinkSpec s = MindlinkSpec.of(rite);
            assertTrue(s.links() == links[t] || s.links() == links[t] + 1, "links at " + CornerstoneFixtures.TIERS.get(t));
            assertEquals(t >= 1, s.sight());
            assertEquals(t == 2, s.oneMind());
            Rite wide = CornerstoneFixtures.relic(9, CornerstoneFixtures.TIERS.get(t), MindlinkRite.DELIVERY, List.of("haste"), List.of(), List.of("wide_web"), List.of("psychic")).signature().rite();
            assertEquals(s.links() + 2, MindlinkSpec.of(wide).links());
        }
    }


    /** Polish P10: with one mind on the relic, a link or cut needs an ally held in the crosshair first. */
    @Test
    void oneMindIsNeverLostToAPassingAlly() {
        assertTrue(MindlinkRite.LINK_DWELL_TICKS >= 4 && MindlinkRite.LINK_DWELL_TICKS <= 10, "about a third of a second");
        var b = CastBindings.assign(MindlinkRite.actions(false, true));
        assertEquals(MindlinkRite.ONE_MIND, b.idFor(Input.SNEAK_CAST));
        assertEquals(MindlinkRite.LINK, CastBindings.assign(MindlinkRite.actions(true, true)).idFor(Input.SNEAK_CAST));
        assertEquals(MindlinkRite.THOUGHT, b.idFor(Input.CAST));
    }
}
