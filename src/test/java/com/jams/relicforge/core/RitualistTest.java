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
 * Ritualist (cornerstone 32): windows, offerings, performers and the grimoire.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class RitualistTest {
    @Test
    void ritualsNeedTheirHourAndGrowWithOfferings() {
        assertTrue(Ritual.Window.NIGHT.open(18000));
        assertFalse(Ritual.Window.NIGHT.open(6000));
        assertTrue(Ritual.Window.DAWN.open(23000));
        assertTrue(Ritual.Window.DAWN.open(24000 + 500), "dawn runs past midnight's wrap");
        assertFalse(Ritual.Window.DAWN.open(12000));
        double coal = RitualMath.offerings(Ritual.KINDLING, Map.of("minecraft:coal", 3));
        double blaze = RitualMath.offerings(Ritual.KINDLING, Map.of("minecraft:blaze_rod", 3));
        assertTrue(blaze > coal, "better offerings make it stronger");
        assertEquals(0, RitualMath.offerings(Ritual.KINDLING, Map.of("minecraft:dirt", 64)), 1e-9);
        assertTrue(RitualMath.offerings(Ritual.GREAT_RITE, Map.of("minecraft:nether_star", 64)) <= RitualMath.OFFERING_CAP);
        double alone = RitualMath.strength(Ritual.KINDLING, coal, 2, 1, 0);
        assertTrue(RitualMath.strength(Ritual.KINDLING, coal, 2, 3, 0) > alone, "performing together is stronger");
        // Pages come with practice, by rank.
        Grimoire g = Grimoire.EMPTY.fitted(Rarity.MYTHIC);
        assertTrue(g.knows(Ritual.KINDLING));
        assertFalse(g.knows(Ritual.HEX));
        Grimoire practised = g;
        for (int i = 0; i < 8; i++) practised = practised.done();
        practised = practised.fitted(Rarity.MYTHIC);
        assertTrue(practised.knows(Ritual.HEX) && practised.knows(Ritual.GREAT_RITE));
        assertFalse(practised.fitted(Rarity.RARE).knows(Ritual.HEX), "a Rare grimoire holds only small rituals");
        assertTrue(g.taught(Ritual.HEX, Rarity.FABLED).knows(Ritual.HEX), "a page can be shared");
        assertFalse(g.taught(Ritual.GREAT_RITE, Rarity.FABLED).knows(Ritual.GREAT_RITE));
        assertEquals(practised, Grimoire.fromJson(practised.toJson()));
        Rite quick = CornerstoneFixtures.relic(2, Rarity.RARE, RitualistRite.DELIVERY, List.of("haste"), List.of(), List.of("quick_rite"), List.of("earth")).signature().rite();
        Rite slow = CornerstoneFixtures.relic(2, Rarity.RARE, RitualistRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("earth")).signature().rite();
        assertTrue(RitualSpec.of(quick).vigilSeconds() < RitualSpec.of(slow).vigilSeconds());
    }

}
