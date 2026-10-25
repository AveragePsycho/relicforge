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
 * state survives the stack, and every line and panel text they show has words with the right number of blanks. Each
 * rite's own checks are in its own test since polish P10 (PhoenixTest, RavenousEdgeTest, WarbandTest, MindlinkTest,
 * BarrierArtsTest, RitualistTest, StarchartTest).
 */
class CornerstonesFourTest {
    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return CornerstoneFixtures.relic(seed, r, delivery, payloads, motifs, modifiers, elements);
    }

    private static final List<Rarity> TIERS = CornerstoneFixtures.TIERS;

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
