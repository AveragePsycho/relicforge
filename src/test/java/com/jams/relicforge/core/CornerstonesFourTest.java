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
 * Cornerstones 32-40 from ideas file 4: Ritualist, Warband, Ravenous Edge, Phoenix, Starchart, Mindlink and Barrier Arts.
 * Their rites roll where they should with the numbers their ranks promise, their presses never share an input, their
 * state survives the stack, and every line and panel text they show has words with the right number of blanks.
 */
class CornerstonesFourTest {
    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static final List<Rarity> TIERS = List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC);

    // --- rolling ---------------------------------------------------------------------------------------------

    @Test
    void eachDeliveryPerformsItsRite() {
        Map<String, String> bound = Map.of(BarrierRite.DELIVERY, BarrierRite.ID, MindlinkRite.DELIVERY, MindlinkRite.ID, WarbandRite.DELIVERY,
                WarbandRite.ID, RitualistRite.DELIVERY, RitualistRite.ID, StarchartRite.DELIVERY, StarchartRite.ID);
        for (Map.Entry<String, String> e : bound.entrySet()) {
            assertEquals(Set.of(e.getValue()), Rites.castKinds(e.getKey()), e.getKey());
            assertTrue(DefaultAxisPool.create().require(AxisType.DELIVERY, e.getKey()).minRarity().atLeast(Rarity.RARE));
            for (long seed = 0; seed < 60; seed++) {
                for (Rarity r : TIERS) {
                    List<String> payloads = e.getKey().equals(BarrierRite.DELIVERY) ? List.of("burst_damage") : List.of("haste");
                    Rite rite = relic(seed, r, e.getKey(), payloads, List.of(), List.of(), List.of("force")).signature().rite();
                    assertEquals(e.getValue(), rite.kind(), e.getKey() + " " + r);
                    assertEquals(Rite.CAST, rite.trigger());
                }
            }
        }
    }

    @Test
    void phoenixSleepsLongAndNothingShortensIt() {
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : TIERS) {
                Rite rite = relic(seed, r, "bolt", List.of("burst_damage", "cinder"), List.of(), List.of(), List.of("fire")).signature().rite();
                assertEquals(PhoenixRite.ID, rite.kind());
                assertEquals(Rite.FATAL, rite.trigger());
                PhoenixSpec s = PhoenixSpec.of(rite);
                double days = r == Rarity.RARE ? 3 : r == Rarity.FABLED ? 2.5 : 2;
                assertEquals(days, s.sleepDays(), 1e-9, r + " sleeps");
                assertEquals(r != Rarity.RARE, s.gifts());
                assertEquals(r == Rarity.MYTHIC, s.allyHeal() > 0);
                Rite slow = relic(seed, r, "bolt", List.of("burst_damage", "cinder"), List.of(), List.of("slow_ash"), List.of("fire")).signature().rite();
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
        Rite rite = relic(3, Rarity.FABLED, "bolt", List.of("burst_damage", "devour"), List.of(), List.of(), List.of("blood")).signature().rite();
        assertEquals(RavenousRite.ID, rite.kind());
        assertEquals(Rite.KILL, rite.trigger());
        assertTrue(RavenousSpec.of(rite).fusion());
    }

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
        for (Rarity t : TIERS) {
            Rite rite = relic(5, t, WarbandRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("metal")).signature().rite();
            WarbandSpec s = WarbandSpec.of(rite);
            int base = t == Rarity.RARE ? 4 : t == Rarity.FABLED ? 8 : 12;
            assertTrue(s.squad() == base || s.squad() == base + 2, t + " squad " + s.squad());
            assertEquals(t != Rarity.RARE, s.banners());
            assertEquals(t == Rarity.MYTHIC, s.holdsAway());
        }
    }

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
            Rite rite = relic(9, TIERS.get(t), MindlinkRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("psychic")).signature().rite();
            MindlinkSpec s = MindlinkSpec.of(rite);
            assertTrue(s.links() == links[t] || s.links() == links[t] + 1, "links at " + TIERS.get(t));
            assertEquals(t >= 1, s.sight());
            assertEquals(t == 2, s.oneMind());
            Rite wide = relic(9, TIERS.get(t), MindlinkRite.DELIVERY, List.of("haste"), List.of(), List.of("wide_web"), List.of("psychic")).signature().rite();
            assertEquals(s.links() + 2, MindlinkSpec.of(wide).links());
        }
    }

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
        BarrierSpec spec = BarrierSpec.of(relic(1, Rarity.FABLED, BarrierRite.DELIVERY, List.of("burst_damage"), List.of(), List.of(),
                List.of("force")).signature().rite());
        Panel p = new Panel("relic:1", Txt.lit("T"), 0xFFFFFF, List.of(BarrierPanel.page(a, spec, Rarity.FABLED, 0)));
        assertNull(new PanelAction(BarrierPanel.PAGE, BarrierPanel.SLOT + "0", "slab").check(p));
        assertNotNull(new PanelAction(BarrierPanel.PAGE, BarrierPanel.SLOT + "0", "cage").check(p), "not learned yet");
        assertNotNull(new PanelAction(BarrierPanel.PAGE, BarrierPanel.RELEASE, "").check(p), "nothing to let go");
    }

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
        Rite quick = relic(2, Rarity.RARE, RitualistRite.DELIVERY, List.of("haste"), List.of(), List.of("quick_rite"), List.of("earth")).signature().rite();
        Rite slow = relic(2, Rarity.RARE, RitualistRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("earth")).signature().rite();
        assertTrue(RitualSpec.of(quick).vigilSeconds() < RitualSpec.of(slow).vigilSeconds());
    }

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

    // --- presses ---------------------------------------------------------------------------------------------

    @Test
    void pressesNeverShareAnInput() {
        List<List<CastBindings.Action>> sets = new ArrayList<>();
        for (boolean a : List.of(false, true)) {
            sets.add(BarrierRite.actions(a));
            sets.add(WarbandRite.actions(a));
            for (boolean b : List.of(false, true)) {
                sets.add(MindlinkRite.actions(a, b));
                sets.add(RitualistRite.actions(a, b));
                sets.add(StarchartRite.actions(a, b));
            }
        }
        for (List<CastBindings.Action> acts : sets) {
            for (boolean secondary : List.of(false, true)) {
                List<CastBindings.Action> all = new ArrayList<>(acts);
                if (secondary) all.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
                var b = CastBindings.assign(all);
                for (CastBindings.Action act : acts) {
                    assertTrue(b.reachable(act.id()), act.id() + " is reachable");
                }
            }
        }
    }

    // --- words -----------------------------------------------------------------------------------------------

    @Test
    void everyLineAndPanelTextHasWords() {
        List<RelicGenome> relics = new ArrayList<>();
        for (Rarity r : TIERS) {
            for (long seed = 0; seed < 30; seed++) {
                relics.add(relic(seed, r, BarrierRite.DELIVERY, List.of("burst_damage"), List.of("crush"), List.of("true_edge"), List.of("force")));
                relics.add(relic(seed, r, "bolt", List.of("burst_damage", "encase"), List.of(), List.of(), List.of("force")));
                relics.add(relic(seed, r, MindlinkRite.DELIVERY, List.of("haste"), List.of(), List.of("wide_web"), List.of("psychic")));
                relics.add(relic(seed, r, "bolt", List.of("burst_damage", "intrude"), List.of("shared_pain"), List.of(), List.of("psychic")));
                relics.add(relic(seed, r, WarbandRite.DELIVERY, List.of("haste"), List.of("battle_standard"), List.of("drillmaster"), List.of("metal")));
                relics.add(relic(seed, r, "bolt", List.of("burst_damage", "devour"), List.of("glut"), List.of("picky_eater"), List.of("blood")));
                relics.add(relic(seed, r, RitualistRite.DELIVERY, List.of("haste"), List.of("vigil"), List.of("quick_rite"), List.of("earth")));
                relics.add(relic(seed, r, StarchartRite.DELIVERY, List.of("haste"), List.of("alignment"), List.of("cloudless"), List.of("radiance")));
                relics.add(relic(seed, r, "bolt", List.of("burst_damage", "cinder"), List.of("last_flame"), List.of("slow_ash"), List.of("fire")));
                relics.add(relic(seed, r, "bolt", List.of("burst_damage", "call_to_arms", "anoint", "starmark"), List.of(), List.of(), List.of("earth")));
            }
        }
        var pool = DefaultAxisPool.create();
        for (RelicGenome g : relics) {
            for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) TestLang.assertHas(line.key());
            TestLang.checkLines(com.jams.relicforge.core.explain.PowerExplainer.explain(g, pool), g.delivery());
        }

        List<Page> pages = new ArrayList<>();
        Ashes ash = Ashes.FRESH.reborn(1000, "dmg:fall", true).reborn(0, "by:minecraft:zombie", true);
        for (Rarity r : TIERS) {
            PhoenixSpec ps = PhoenixSpec.of(relic(1, r, "bolt", List.of("burst_damage", "cinder"), List.of(), List.of(), List.of("fire")).signature().rite());
            pages.add(PhoenixPanel.page(Ashes.FRESH, ps, 0));
            pages.add(PhoenixPanel.page(ash, ps, 1200));
            BarrierSpec bs = BarrierSpec.of(relic(1, r, BarrierRite.DELIVERY, List.of("burst_damage"), List.of(), List.of(), List.of("force")).signature().rite());
            pages.add(BarrierPanel.page(BarrierArts.FRESH.fitted(r, bs.slots()), bs, r, 1));
            pages.add(BarrierPanel.page(new BarrierArts(40, List.of("box", "cage", "nested"), 1, 3).fitted(r, bs.slots()), bs, r, 0));
            MindlinkSpec ms = MindlinkSpec.of(relic(1, r, MindlinkRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("psychic")).signature().rite());
            pages.add(MindlinkPanel.page(Web.EMPTY, ms, Set.of()));
            pages.add(MindlinkPanel.page(Web.EMPTY.linked(Web.Link.fresh("a", "Rex", "minecraft:wolf"), 5).linked(Web.Link.fresh("b", "Sam", ""), 5), ms, Set.of("a")));
            WarbandSpec ws = WarbandSpec.of(relic(1, r, WarbandRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("metal")).signature().rite());
            Roster ro = Roster.EMPTY.recruit("a", "Bram", "", 9).recruit("b", "Cora", "", 9).gained("b", 999).lost("a", true)
                    .at("minecraft:overworld", 0, 64, 0, 0, Roster.HOLD);
            pages.add(WarbandPanel.page(Roster.EMPTY, ws, Set.of()));
            pages.add(WarbandPanel.page(ro, ws, Set.of("b")));
            RavenousSpec rs = RavenousSpec.of(relic(1, r, "bolt", List.of("burst_damage", "devour"), List.of(), List.of(), List.of("blood")).signature().rite());
            Hunger h = Hunger.EMPTY.ate(Diet.UNDEAD, 200, 20, 5, null).ate(Diet.BOSS, 3, 20, 5, "minecraft:wither").ate(Diet.BEAST, 5, 20, 5, null)
                    .fusing("undead+boss");
            pages.add(RavenousPanel.page(Hunger.EMPTY, rs, null));
            pages.add(RavenousPanel.page(h, rs, Txt.of("entity.minecraft.wither")));
            pages.add(RavenousPanel.page(h.formed(), rs, Txt.of("entity.minecraft.wither")));
            RitualSpec qs = RitualSpec.of(relic(1, r, RitualistRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("earth")).signature().rite());
            Grimoire g = Grimoire.EMPTY;
            for (int i = 0; i < 9; i++) g = g.done();
            pages.add(RitualPanel.page(Grimoire.EMPTY.fitted(r), qs, r, -1, false));
            pages.add(RitualPanel.page(g.fitted(r), qs, r, 5, true));
            StarSpec ss = StarSpec.of(relic(1, r, StarchartRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("radiance")).signature().rite());
            Chart c = Chart.EMPTY;
            for (int s = 0; s < 8; s++) c = c.charting(s * 11).drafting(s * 11, true);
            Chart drawn = c.drawn(true, 9, 4, true);
            for (int s = 0; s < 3; s++) drawn = drawn.charting(s * 11 + 1).drafting(s * 11 + 1, true);
            pages.add(StarPanel.page(Chart.EMPTY, ss, 0.5f));
            pages.add(StarPanel.page(c, ss, 0.2f));
            pages.add(StarPanel.page(drawn, ss, 0.6f));
        }
        for (Page page : pages) walk(page.toMap(), page.id());
        for (Chart.Constellation k : List.<Chart.Constellation>of()) assertNotNull(k);
        for (String name : Chart.NAMES) TestLang.assertHas("panel.relicforge.starchart.name." + name);
        for (Diet d : Diet.values()) TestLang.assertHas("panel.relicforge.ravenous.form." + d.id());
        TestLang.assertHas("message.relicforge.phoenix.reborn", "message.relicforge.barrier.no_room", "message.relicforge.mindlink.alone",
                "message.relicforge.mindlink.full", "message.relicforge.mindlink.one_mind", "message.relicforge.warband.full",
                "message.relicforge.warband.distrust", "message.relicforge.warband.none", "message.relicforge.ravenous.form",
                "message.relicforge.ritual.busy", "message.relicforge.ritual.no_page", "message.relicforge.ritual.wrong_time",
                "message.relicforge.ritual.candles", "message.relicforge.ritual.offerings", "message.relicforge.starchart.no_constellation",
                "tooltip.relicforge.phoenix.asleep", "tooltip.relicforge.phoenix.awake", "tooltip.relicforge.phoenix.embers");
        for (String d : List.of(BarrierRite.DELIVERY, MindlinkRite.DELIVERY, WarbandRite.DELIVERY, RitualistRite.DELIVERY, StarchartRite.DELIVERY)) {
            TestLang.assertHas("tooltip.relicforge.delivery_hint." + d, "explain.relicforge.delivery." + d, "demo.relicforge." + d);
        }
    }

    /** Every translated text in a page has words taking as many blanks as it's given. */
    @SuppressWarnings("unchecked")
    private static void walk(Object o, String where) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) {
                List<Object> args = m.get("a") instanceof List<?> l ? (List<Object>) l : List.of();
                if (!k.startsWith("entity.") && !k.startsWith("item.minecraft.") && !k.startsWith("biome.minecraft.")) {
                    assertTrue(TestLang.has(k), where + ": missing lang " + k);
                    assertEquals(args.size(), TestLang.placeholders(TestLang.map().get(k)), where + ": " + k + " argument count");
                }
            }
            for (Object v : m.values()) walk(v, where);
        } else if (o instanceof List<?> l) {
            for (Object v : l) walk(v, where);
        }
    }
}
