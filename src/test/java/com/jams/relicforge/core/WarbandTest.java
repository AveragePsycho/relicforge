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
 * Warband (cornerstone 33): the roster, ranks, formations and orders.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class WarbandTest {
    @Test
    void warbandRosterKeepsItsFallenAndFormationsSpread() {
        Roster r = Roster.EMPTY;
        for (int i = 0; i < 6; i++) r = r.recruit("id" + i, "S" + i, "minecraft:villager", 4);
        assertEquals(4, r.size(), "a Rare squad of four");
        r = r.lost("id0", true).lost("id1", false);
        assertEquals(List.of("S0"), r.fallen(), "only the dead are on the roll");
        r = r.gained("id2", 130);
        assertEquals(Rank.VETERAN, r.soldiers().get(0).rank());
        assertEquals(r, Roster.fromJson(r.toJson()));
        Roster held = r.at("minecraft:overworld", 1, 64, 2, 90, Roster.HOLD);
        assertTrue(held.hasPoint());
        for (String f : Formation.IDS) {
            Set<String> spots = new HashSet<>();
            for (int i = 0; i < 12; i++) {
                double[] d = Formation.slot(f, i, 12, 37);
                spots.add(Math.round(d[0] * 4) + "," + Math.round(d[1] * 4));
            }
            assertEquals(12, spots.size(), f + " puts every soldier somewhere of its own");
        }
        // Orders other than guarding need a place to hold.
        WarbandSpec spec = new WarbandSpec(4, true, false, 1, false);
        Panel p = new Panel("relic:1", Txt.lit("T"), 0xFFFFFF, List.of(WarbandPanel.page(r, spec, Set.of())));
        assertNotNull(new PanelAction(WarbandPanel.PAGE, WarbandPanel.ORDER, Roster.HOLD).check(p));
        WarbandPanel.Result res = WarbandPanel.apply(r, spec, new PanelAction(WarbandPanel.PAGE, WarbandPanel.DISMISS + "0", ""));
        assertEquals("id2", res.dismissed());
        assertTrue(res.after().fallen().equals(r.fallen()), "a soldier sent home isn't fallen");
        for (Rarity t : CornerstoneFixtures.TIERS) {
            Rite rite = CornerstoneFixtures.relic(5, t, WarbandRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("metal")).signature().rite();
            WarbandSpec s = WarbandSpec.of(rite);
            int base = t == Rarity.RARE ? 4 : t == Rarity.FABLED ? 8 : 12;
            assertTrue(s.squad() == base || s.squad() == base + 2, t + " squad " + s.squad());
            assertEquals(t != Rarity.RARE, s.banners());
            assertEquals(t == Rarity.MYTHIC, s.holdsAway());
        }
    }

}
