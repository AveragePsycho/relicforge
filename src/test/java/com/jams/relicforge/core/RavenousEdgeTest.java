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
 * Ravenous Edge (cornerstone 34): what it eats, how it grows, and (polish P10) its belly and the gorge press.
 * Split out of CornerstonesFourTest (polish P10), which keeps the seven's shared checks: rolling, presses, words.
 */
class RavenousEdgeTest {
    @Test
    void ravenousEdgeGrowsByWhatItEats() {
        RavenousSpec spec = new RavenousSpec(20, 3, true, 400, false, false);
        Hunger h = Hunger.EMPTY;
        for (int i = 0; i < 19; i++) h = h.ate(Diet.UNDEAD, 1, spec.feed(), spec.branches(), null);
        assertFalse(h.isOpen(Diet.UNDEAD));
        h = h.ate(Diet.UNDEAD, 1, spec.feed(), spec.branches(), null);
        assertEquals(1, h.level(Diet.UNDEAD, spec.feed()));
        h = h.ate(Diet.UNDEAD, 40, spec.feed(), spec.branches(), null);
        assertEquals(2, h.level(Diet.UNDEAD, spec.feed()));
        h = h.ate(Diet.BOSS, 1, spec.feed(), spec.branches(), "minecraft:wither");
        assertTrue(h.isOpen(Diet.BOSS), "one boss is a whole branch");
        assertEquals("minecraft:wither", h.bane());
        h = h.ate(Diet.BEAST, 25, spec.feed(), spec.branches(), null);
        h = h.ate(Diet.ARTHROPOD, 25, spec.feed(), spec.branches(), null);
        assertFalse(h.isOpen(Diet.ARTHROPOD), "three branches at Rare's count");
        assertEquals(Diet.UNDEAD, h.favourite());
        // Fusion takes two branches grown to level 2 only; one boss is level 1, three are level 2.
        h = h.ate(Diet.BOSS, 2, spec.feed(), spec.branches(), "minecraft:wither");
        Panel p = new Panel("relic:1", Txt.lit("T"), 0xFFFFFF, List.of(RavenousPanel.page(h, spec, null)));
        assertNull(new PanelAction(RavenousPanel.PAGE, RavenousPanel.FUSE, "undead+boss").check(p));
        Hunger fused = RavenousPanel.apply(h, spec, new PanelAction(RavenousPanel.PAGE, RavenousPanel.FUSE, "undead+boss"));
        assertEquals(List.of(Diet.UNDEAD, Diet.BOSS), fused.fused());
        assertEquals(h, RavenousPanel.apply(h, spec, new PanelAction(RavenousPanel.PAGE, RavenousPanel.FUSE, "undead+beast")), "beast isn't grown");
        assertEquals(fused, Hunger.fromJson(fused.toJson()));
        assertEquals("undead", fused.formed().form());
        // Picky: the favourite triple, the rest every other time.
        RavenousSpec picky = new RavenousSpec(20, 3, false, 0, true, false);
        assertEquals(3, picky.meals(Diet.UNDEAD, Diet.UNDEAD, false));
        assertEquals(0, picky.meals(Diet.BEAST, Diet.UNDEAD, false));
        assertEquals(1, picky.meals(Diet.BEAST, Diet.UNDEAD, true));
        // The devour payload binds the rite, on a kill.
        Rite rite = CornerstoneFixtures.relic(3, Rarity.FABLED, "bolt", List.of("burst_damage", "devour"), List.of(), List.of(), List.of("blood")).signature().rite();
        assertEquals(RavenousRite.ID, rite.kind());
        assertEquals(Rite.KILL, rite.trigger());
        assertTrue(RavenousSpec.of(rite).fusion());
    }


    @Test
    void itsBellyFillsAndAGorgeSpendsIt() {
        RavenousSpec spec = new RavenousSpec(20, 3, false, 0, false, false);
        Hunger h = Hunger.EMPTY.ate(Diet.UNDEAD, Hunger.GORGE_MEALS - 1, spec.feed(), spec.branches(), null);
        assertEquals(Hunger.GORGE_MEALS - 1, h.belly());
        assertFalse(h.canGorge(), "nothing open yet, and too little stored");
        h = h.ate(Diet.UNDEAD, 30, spec.feed(), spec.branches(), null);
        assertEquals(Hunger.BELLY_MAX, h.belly(), "the belly holds so much and no more");
        assertTrue(h.canGorge());
        Hunger spent = h.gorged();
        assertEquals(0, spent.belly());
        assertEquals(h.eaten(), spent.eaten(), "a gorge spends the belly, never what it has eaten");
        assertEquals(h.level(Diet.UNDEAD, spec.feed()), spent.level(Diet.UNDEAD, spec.feed()));
        assertEquals(h, Hunger.fromJson(h.toJson()));
        assertEquals(0, Hunger.fromJson("{\"eaten\":{\"undead\":5.0},\"open\":[]}").belly(), "an Edge from before the belly starts empty");
        // A full belly bites twice as hard as the least a gorge needs.
        assertEquals(RavenousSpec.GORGE, Hunger.gorgePower(Hunger.GORGE_MEALS), 1e-9);
        assertEquals(RavenousSpec.GORGE * 2, Hunger.gorgePower(Hunger.BELLY_MAX), 1e-9);
        assertTrue(Hunger.gorgePower(20) > Hunger.gorgePower(10));
    }

    @Test
    void theGorgePressSitsAboveTheSecondaryOnlyWhileTheBellyIsFull() {
        assertEquals(List.of(), RavenousRite.actions(false));
        var with = new ArrayList<>(RavenousRite.actions(true));
        with.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
        assertEquals(RavenousRite.GORGE, CastBindings.assign(with).idFor(Input.SNEAK_CAST));
        var without = new ArrayList<>(RavenousRite.actions(false));
        without.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
        assertEquals(CastBindings.SECONDARY, CastBindings.assign(without).idFor(Input.SNEAK_CAST), "an empty belly leaves sneak-cast alone");
    }

    /** Jams (Q20 A): the rf525 numbers were too small to notice, so every branch works twice as hard. */
    @Test
    void itsBranchesWorkHardEnoughToSee() {
        assertEquals(0.12, RavenousSpec.DRAIN, 1e-9);
        assertEquals(0.3, RavenousSpec.EDGE, 1e-9);
        assertEquals(0.16, RavenousSpec.BLEED, 1e-9);
        assertEquals(0.12, RavenousSpec.RIFT_CHANCE, 1e-9);
        TestLang.assertHas("rite.relicforge.ravenous.gorge", "panel.relicforge.ravenous.belly", "panel.relicforge.ravenous.belly_full");
        assertEquals(2, TestLang.placeholders(TestLang.map().get("rite.relicforge.ravenous.gorge")));
    }
}
