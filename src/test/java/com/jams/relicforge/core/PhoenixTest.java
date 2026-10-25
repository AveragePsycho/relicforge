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
 * The Phoenix (cornerstone 36): its long sleep, its Ashen price and the ash it keeps.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class PhoenixTest {
    @Test
    void phoenixSleepsLongAndNothingShortensIt() {
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : CornerstoneFixtures.TIERS) {
                Rite rite = CornerstoneFixtures.relic(seed, r, "bolt", List.of("burst_damage", "cinder"), List.of(), List.of(), List.of("fire")).signature().rite();
                assertEquals(PhoenixRite.ID, rite.kind());
                assertEquals(Rite.FATAL, rite.trigger());
                PhoenixSpec s = PhoenixSpec.of(rite);
                double days = r == Rarity.RARE ? 3 : r == Rarity.FABLED ? 2.5 : 2;
                assertEquals(days, s.sleepDays(), 1e-9, r + " sleeps");
                assertEquals(r != Rarity.RARE, s.gifts());
                assertEquals(r == Rarity.MYTHIC, s.allyHeal() > 0);
                Rite slow = CornerstoneFixtures.relic(seed, r, "bolt", List.of("burst_damage", "cinder"), List.of(), List.of("slow_ash"), List.of("fire")).signature().rite();
                assertEquals(days + 1, PhoenixSpec.of(slow).sleepDays(), 1e-9, "slow ash sleeps a day longer");
                assertTrue(PhoenixSpec.of(slow).ashenTicks() < s.ashenTicks());
            }
        }
        // Sleep only runs down with play, and a rebirth while it sleeps is impossible (rise() checks asleep()).
        Ashes a = Ashes.FRESH.reborn(72000, "dmg:fall", true);
        assertTrue(a.asleep());
        assertEquals(1, a.embers());
        assertTrue(a.slept(71999).asleep());
        assertFalse(a.slept(72000).asleep());
        assertEquals(0, a.rested().embers());
        assertEquals(1, a.records("dmg:fall"));
        assertEquals(a, Ashes.fromJson(a.toJson()));
        PhoenixSpec spec = PhoenixSpec.of(Rite.of(PhoenixRite.ID, Rite.FATAL, "gifts", true, "resist", 0.2));
        assertEquals(0.8, spec.resistMultiplier(1), 1e-9);
        assertTrue(spec.resistMultiplier(10) >= 0.4 - 1e-9, "resistance never makes it immune");
    }

}
