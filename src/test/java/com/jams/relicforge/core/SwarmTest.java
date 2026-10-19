package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.SwarmRite;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.swarm.Colony;
import com.jams.relicforge.core.swarm.Food;
import com.jams.relicforge.core.swarm.Queen;
import com.jams.relicforge.core.swarm.SwarmLook;
import com.jams.relicforge.core.swarm.SwarmPanel;
import com.jams.relicforge.core.swarm.SwarmRules;
import com.jams.relicforge.core.swarm.SwarmSpec;
import com.jams.relicforge.core.swarm.SwarmSpecies;
import com.jams.relicforge.core.swarm.Trait;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.PanelLayout;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The Swarm cornerstone: tiers, the colony's feeding and breeding, presses, the panel page, entries and demos. */
class SwarmTest {
    private static final AxisPool POOL = DefaultAxisPool.create();
    private static final PanelLayout.Sizer SIZER = (t, w) -> {
        int chars = Math.max(1, Txt.plain(t).length());
        return 10 * Math.max(1, (int) Math.ceil(chars * 6.0 / Math.max(6, w)));
    };

    private static Rite compose(Rarity r, String delivery, String element, boolean alone, String... extra) {
        List<String> comps = new ArrayList<>(List.of(delivery));
        comps.addAll(List.of(extra));
        RiteContext ctx = Rites.context(42, r, List.of("active"), List.of(element), Signature.Side.AFFLICTION, delivery, comps);
        if (alone) ctx = ctx.alone();
        return new SwarmRite().compose(ctx, new SeededRandom(7), 1.0);
    }

    private static SwarmSpec spec(Rarity r) {
        return SwarmSpec.of(compose(r, "swarm", "verdant", false));
    }

    @Test
    void tiersGiveTheCloudThenShapesAndQueensThenScatter() {
        SwarmSpec rare = spec(Rarity.RARE), fabled = spec(Rarity.FABLED), mythic = spec(Rarity.MYTHIC);
        assertEquals(SwarmSpecies.WASPS, rare.species());
        assertEquals(1, rare.squads());
        assertEquals(0, rare.queens());
        assertFalse(rare.shapes());
        assertFalse(rare.scatter());
        assertTrue(fabled.shapes());
        assertFalse(fabled.scatter());
        assertEquals(2, fabled.queens());
        assertEquals(2, fabled.squads());
        assertTrue(mythic.scatter());
        assertEquals(3, mythic.queens());
        assertEquals(List.of(SwarmSpec.SHIELD, SwarmSpec.SPEAR, SwarmSpec.WINGS, SwarmSpec.SCATTER), mythic.shapeList());
        assertTrue(rare.cap() < fabled.cap() && fabled.cap() < mythic.cap());
        // Alone: more motes, harder stings, a squad and a queen slot more.
        SwarmSpec alone = SwarmSpec.of(compose(Rarity.FABLED, "swarm", "verdant", true));
        assertTrue(alone.cap() > fabled.cap());
        assertTrue(alone.sting() > fabled.sting());
        assertEquals(fabled.squads() + 1, alone.squads());
        assertEquals(fabled.queens() + 1, alone.queens());
        // Brood and hive mind are read from the relic's entries.
        SwarmSpec brood = SwarmSpec.of(compose(Rarity.FABLED, "swarm", "verdant", false, "brood", "hive_mind"));
        assertTrue(brood.brood() && brood.hive());
        assertTrue(brood.cap() > fabled.cap());
    }

    @Test
    void otherDeliveriesSendItAfterTheirHits() {
        Rite r = compose(Rarity.RARE, "bolt", "fire", false, "infest");
        assertEquals(Rite.HIT, r.trigger());
        assertTrue(r.num("chance", 0) > 0 && r.cooldownSeconds() > 0);
        SwarmSpec s = SwarmSpec.of(r);
        assertEquals(SwarmSpecies.EMBERS, s.species());
        assertFalse(s.shapes(), "shapes are the swarm delivery's");
        // The infest payload binds the rite; the swarm delivery casts it.
        RiteContext ctx = Rites.context(1, Rarity.RARE, List.of("active"), List.of("fire"), Signature.Side.AFFLICTION, "bolt", List.of("bolt", "infest"));
        assertTrue(ctx.bound().contains(SwarmRite.ID));
        assertTrue(Rites.castBound("swarm", SwarmRite.ID));
        assertEquals(SwarmRite.ID, Rites.pick(ctx, new SeededRandom(3)).id());
    }

    @Test
    void speciesFollowTheLeadingElement() {
        assertEquals(SwarmSpecies.WASPS, SwarmSpecies.forElement("verdant"));
        assertEquals(SwarmSpecies.SPARKS, SwarmSpecies.forElement("lightning"));
        assertEquals(SwarmSpecies.EMBERS, SwarmSpecies.forElement("fire"));
        assertEquals(SwarmSpecies.CROWS, SwarmSpecies.forElement("shadow"));
        assertEquals(SwarmSpecies.MOTHS, SwarmSpecies.forElement("ice"));
        assertEquals(SwarmSpecies.MOTES, SwarmSpecies.forElement("spatial"));
    }

    @Test
    void feedingGrowsTheColonyAndFillsTheJelly() {
        SwarmSpec rare = spec(Rarity.RARE), fabled = spec(Rarity.FABLED);
        Colony c = Colony.fresh(rare);
        assertEquals(rare.start(), c.motes());
        // Wasps like flowers best: a flower is worth double.
        Colony bloom = c.fed(Food.BLOOM, 1, rare), glow = c.fed(Food.GLOW, 1, rare);
        assertEquals(c.motes() + 2, bloom.motes());
        assertEquals(c.motes() + 1, glow.motes());
        assertEquals(0, bloom.jelly(), "no jelly without queens");
        Colony full = c;
        for (int i = 0; i < 200; i++) full = full.fed(Food.FLESH, 1, rare);
        assertEquals(rare.cap(), full.motes(), "capped");
        // Jelly fills from food points; a queen takes Colony.JELLY_COST of them.
        Colony f = Colony.fresh(fabled);
        for (int i = 0; i < 10; i++) f = f.fed(Food.FLESH, 1, fabled);
        assertEquals(20.0 / Colony.JELLY_COST, f.jelly(), 1e-9);
        assertEquals(Food.FLESH, f.dominant());
        // Recovering on its own stops at the start.
        Colony starved = c.lost(c.motes());
        assertEquals(0, starved.motes());
        assertEquals(1, starved.recovered(rare).motes());
        assertEquals(c.motes(), c.recovered(rare).motes());
    }

    @Test
    void queensComeFromWhatItAteAndCrossIntoDaughters() {
        SwarmSpec fabled = spec(Rarity.FABLED);
        Colony c = Colony.fresh(fabled);
        assertEquals("jelly", c.raiseWhy(fabled));
        for (int i = 0; i < 20; i++) c = c.fed(Food.ORE, 1, fabled);
        assertNull(c.raiseWhy(fabled));
        Colony one = c.raise(fabled, 99);
        assertEquals(1, one.queens().size());
        assertEquals(0, one.reigning());
        assertEquals(Map.of(Trait.ARMOUR, 1), one.queens().get(0).traits(), "ore raises armour");
        assertEquals(1, one.trait(Trait.ARMOUR));
        assertEquals(0, one.jelly());
        assertTrue(one.eaten().isEmpty());
        assertEquals("jelly", one.raiseWhy(fabled));
        // A second queen, from glowing things.
        for (int i = 0; i < 40; i++) one = one.fed(Food.GLOW, 1, fabled);
        Colony two = one.raise(fabled, 99);
        assertEquals(Map.of(Trait.LIGHT, 1), two.queens().get(1).traits());
        assertEquals("full", two.raiseWhy(fabled), "two slots at Fabled");
        assertEquals("full", two.crossWhy(0, 1, fabled));
        // Mythic: a third slot, and a daughter with both traits.
        SwarmSpec mythic = spec(Rarity.MYTHIC);
        Colony m = two.within(mythic);
        for (int i = 0; i < 40; i++) m = m.fed(Food.GLOW, 1, mythic);
        assertNull(m.crossWhy(0, 1, mythic));
        assertEquals("pair", m.crossWhy(1, 1, mythic));
        Colony three = m.cross(0, 1, mythic, 99);
        assertEquals(Map.of(Trait.ARMOUR, 1, Trait.LIGHT, 1), three.queens().get(2).traits());
        assertEquals(0, three.reigning(), "the reign stays");
        assertEquals(2, three.reign(2).reigning());
        // Letting the reigning queen go passes the reign on.
        Colony less = three.reign(2).released(2);
        assertEquals(2, less.queens().size());
        assertEquals(0, less.reigning());
        assertEquals(-1, Colony.fresh(mythic).reigning());
    }

    @Test
    void crossingSharedTraitsRaisesThemAndTheLimitKeepsTheStrongest() {
        Queen a = new Queen(1, Map.of(Trait.VENOM, 2, Trait.SPEED, 1)), b = new Queen(2, Map.of(Trait.VENOM, 1, Trait.FURY, 1));
        Queen d = Queen.cross(a, b, 3, 5);
        assertEquals(3, d.level(Trait.VENOM));
        assertEquals(1, d.level(Trait.SPEED));
        assertEquals(1, d.level(Trait.FURY));
        Queen two = Queen.cross(a, b, 2, 5);
        assertEquals(2, two.traits().size());
        assertEquals(3, two.level(Trait.VENOM), "the strongest stays");
        Queen top = Queen.cross(new Queen(3, Map.of(Trait.VENOM, 3)), new Queen(4, Map.of(Trait.VENOM, 3)), 2, 6);
        assertEquals(Trait.MAX_LEVEL, top.level(Trait.VENOM));
        assertEquals(new Queen(9, Map.of()).name(), new Queen(9, Map.of()).name());
        assertFalse(new Queen(9, Map.of()).name().isEmpty());
    }

    @Test
    void theColonySavesAndLoads() {
        SwarmSpec mythic = spec(Rarity.MYTHIC);
        Colony c = Colony.fresh(mythic);
        for (int i = 0; i < 30; i++) c = c.fed(Food.FLESH, 1, mythic);
        c = c.raise(mythic, 5).withShape(SwarmSpec.SPEAR).withSquads(3).fed(Food.BLOOM, 3, mythic);
        assertEquals(c, Colony.fromJson(c.toJson()));
        assertNull(Colony.fromJson(""));
        assertNull(Colony.fromJson("{not json"));
        // A colony under a lesser rite is trimmed to it.
        Colony rare = c.within(spec(Rarity.RARE));
        assertEquals(0, rare.queens().size());
        assertEquals(1, rare.squads());
        assertEquals("", rare.shape());
        assertTrue(rare.motes() <= spec(Rarity.RARE).cap());
    }

    @Test
    void pressesNeverFightOverAnInput() {
        SwarmSpec rare = spec(Rarity.RARE), fabled = spec(Rarity.FABLED);
        for (SwarmSpec s : List.of(rare, fabled)) {
            for (SwarmRules.Where w : List.of(new SwarmRules.Where(1, 0, ""), new SwarmRules.Where(0, 1, ""),
                    new SwarmRules.Where(1, 1, ""), new SwarmRules.Where(1, 0, SwarmSpec.SPEAR))) {
                CastBindings.Bindings b = CastBindings.assign(SwarmRules.actions(w, s));
                assertTrue(b.unbound().isEmpty(), w + " leaves something unbound");
            }
        }
        CastBindings.Bindings home = CastBindings.assign(SwarmRules.actions(new SwarmRules.Where(1, 0, ""), fabled));
        assertEquals(SwarmRules.SEND, home.idFor(CastBindings.Input.CAST));
        assertEquals(SwarmRules.SHAPE, home.idFor(CastBindings.Input.SNEAK_CAST));
        assertNull(CastBindings.assign(SwarmRules.actions(new SwarmRules.Where(1, 0, ""), rare)).idFor(CastBindings.Input.SNEAK_CAST),
                "no shapes at Rare");
        CastBindings.Bindings out = CastBindings.assign(SwarmRules.actions(new SwarmRules.Where(0, 1, ""), fabled));
        assertEquals(SwarmRules.RECALL, out.idFor(CastBindings.Input.SNEAK_CAST));
        CastBindings.Bindings shaped = CastBindings.assign(SwarmRules.actions(new SwarmRules.Where(1, 0, SwarmSpec.WINGS), fabled));
        assertEquals(SwarmRules.USE, shaped.idFor(CastBindings.Input.CAST));
        assertEquals(SwarmRules.UNSHAPE, shaped.idFor(CastBindings.Input.SNEAK_CAST));
        // Sending from home is a cast; redirecting squads already out, calling back and shapes in use are free.
        assertFalse(SwarmRules.free(SwarmRules.SEND, new SwarmRules.Where(1, 0, "")));
        assertTrue(SwarmRules.free(SwarmRules.SEND, new SwarmRules.Where(0, 2, "")));
        assertTrue(SwarmRules.free(SwarmRules.RECALL, new SwarmRules.Where(0, 1, "")));
        assertFalse(SwarmRules.free(SwarmRules.SHAPE, new SwarmRules.Where(1, 0, "")));
    }

    @Test
    void traitsBendTheNumbers() {
        SwarmSpec fabled = spec(Rarity.FABLED);
        Colony plain = Colony.fresh(fabled);
        Colony fast = plain.within(spec(Rarity.MYTHIC));
        for (int i = 0; i < 40; i++) fast = fast.fed(Food.BLOOM, 1, spec(Rarity.MYTHIC));
        Colony q = fast.raise(spec(Rarity.MYTHIC), 1);
        Trait t = q.queen().traits().keySet().iterator().next();
        assertTrue(t == Trait.SPEED || t == Trait.FECUND, "flowers raise speed or fecund");
        Colony armoured = new Colony(10, Map.of(), 0, List.of(new Queen(1, Map.of(Trait.ARMOUR, 2, Trait.SPEED, 2, Trait.FURY, 1))), 0, "", 1, 1);
        assertTrue(SwarmRules.lossChance(armoured) < SwarmRules.lossChance(plain));
        assertTrue(SwarmRules.stingTicks(armoured) < SwarmRules.stingTicks(plain));
        assertTrue(SwarmRules.flightSpeed(armoured) > SwarmRules.flightSpeed(plain));
        assertTrue(SwarmRules.shieldShare(armoured) > SwarmRules.shieldShare(plain));
        assertTrue(SwarmRules.stingShare(fabled, plain, 1) > SwarmRules.stingShare(fabled, plain, 0.1));
        // A sting's share is the rite's per-second share for its interval (Fury on top).
        assertEquals(fabled.sting() * SwarmRules.stingTicks(plain) / 20.0, SwarmRules.stingShare(fabled, plain, 1), 1e-9);
        assertArrayEquals(new int[] {4, 3, 3}, SwarmRules.split(10, 3));
        assertEquals(1, SwarmRules.stingTargets(0));
        assertEquals(6, SwarmRules.stingTargets(500));
    }

    @Test
    void theLookCodesRoundTrip() {
        for (int squad = 0; squad < 12; squad++) {
            for (int mode = 0; mode <= SwarmLook.SCATTER; mode++) {
                int code = SwarmLook.code(squad, mode);
                assertEquals(squad, SwarmLook.squad(code));
                assertEquals(mode, SwarmLook.mode(code));
            }
        }
        assertEquals(0, SwarmLook.drawn(0));
        assertTrue(SwarmLook.drawn(64) <= 90 && SwarmLook.drawn(64) > SwarmLook.drawn(10));
    }

    private static Panel panelOf(Page page) {
        return new Panel("relic:3", Txt.lit("Swarm"), 0xF2C230, List.of(page));
    }

    private static List<Colony> colonies(SwarmSpec s) {
        List<Colony> out = new ArrayList<>();
        Colony c = Colony.fresh(s);
        out.add(c);
        for (int i = 0; i < 40; i++) c = c.fed(Food.FLESH, 1, s);
        out.add(c);
        if (s.queens() > 0) {
            c = c.raise(s, 1);
            out.add(c);
            for (int i = 0; i < 40; i++) c = c.fed(Food.ORE, 1, s);
            c = c.raise(s, 1);
            out.add(c);
        }
        return out;
    }

    @Test
    void thePanelLaysOutIsTranslatedAndEveryActionWorks() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> keys = new TreeSet<>();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            SwarmSpec s = spec(r);
            for (Colony c : colonies(s)) {
                Map<String, String> view = new HashMap<>();
                Page page = SwarmPanel.page(c, s, 11, view);
                for (int width : new int[] {200, 352}) {
                    List<PanelLayout.Placed> placed = PanelLayout.layout(page.body(), 10, 20, width, SIZER);
                    PanelLayout.Placed root = placed.get(0);
                    for (PanelLayout.Placed q : placed) {
                        assertTrue(q.x() >= root.x() && q.x() + q.w() <= root.x() + root.w(), q.widget().kind() + " spills sideways");
                    }
                }
                Panel panel = panelOf(page);
                for (Widget w : page.body().flatten()) {
                    if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled()) continue;
                    if (w.kind().equals(Widgets.BUTTON)) {
                        PanelAction a = new PanelAction(page.id(), w.id(), "");
                        assertNull(a.check(panel));
                        Colony after = SwarmPanel.apply(c, s, 11, a, view);
                        if (w.id().equals(SwarmPanel.RAISE)) assertEquals(c.queens().size() + 1, after.queens().size());
                        if (w.id().equals(SwarmPanel.RELEASE)) assertEquals(c.queens().size() - 1, after.queens().size());
                    }
                }
                assertEquals(page.toMap().toString(), Page.fromMap(page.toMap()).toMap().toString());
                collect(page.toMap(), keys);
                if (s.squads() > 1) {
                    PanelAction a = new PanelAction(SwarmPanel.PAGE, SwarmPanel.SQUADS, Integer.toString(s.squads()));
                    assertNull(a.check(panel));
                    assertEquals(s.squads(), SwarmPanel.apply(c, s, 11, a, view).squads());
                    assertNotNull(new PanelAction(SwarmPanel.PAGE, SwarmPanel.SQUADS, Integer.toString(s.squads() + 1)).check(panel));
                }
                if (s.shapes()) {
                    PanelAction a = new PanelAction(SwarmPanel.PAGE, SwarmPanel.SHAPE, SwarmSpec.WINGS);
                    assertNull(a.check(panel));
                    assertEquals(SwarmSpec.WINGS, SwarmPanel.apply(c, s, 11, a, view).shape());
                    assertEquals(s.scatter(), new PanelAction(SwarmPanel.PAGE, SwarmPanel.SHAPE, SwarmSpec.SCATTER).check(panel) == null);
                }
            }
        }
        // Raising is refused without jelly.
        SwarmSpec fabled = spec(Rarity.FABLED);
        Panel hungry = panelOf(SwarmPanel.page(Colony.fresh(fabled), fabled, 1, Map.of()));
        assertNotNull(new PanelAction(SwarmPanel.PAGE, SwarmPanel.RAISE, "").check(hungry));
        // Every word on it is in the language file, the shapes', foods', traits' and species' too.
        for (SwarmSpecies sp : SwarmSpecies.values()) keys.add("swarm.relicforge.species." + sp.id());
        for (Food f : Food.values()) keys.add("swarm.relicforge.food." + f.id());
        for (Trait t : Trait.values()) keys.add("swarm.relicforge.trait." + t.id());
        for (String w : List.of("no_queens", "full", "jelly", "hungry", "pair")) keys.add("panel.relicforge.swarm.why." + w);
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
    }

    private static void collect(Object o, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collect(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collect(v, out);
        }
    }

    @Test
    void theEntriesAndDemosAreThere() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        AxisEntry swarm = POOL.get(AxisType.DELIVERY, "swarm").orElseThrow();
        assertTrue(swarm.provides().contains("rite:swarm") && swarm.provides().contains("rite_cast"));
        assertTrue(POOL.get(AxisType.PAYLOAD, "infest").orElseThrow().provides().contains("rite:swarm"));
        assertTrue(POOL.get(AxisType.MOTIF, "hive_mind").orElseThrow().requiresAny().contains("rite:swarm"));
        assertTrue(POOL.get(AxisType.MODIFIER, "brood").orElseThrow().requiresAny().contains("rite:swarm"));
        for (String k : List.of("relicforge.delivery.swarm", "relicforge.payload.infest", "relicforge.motif.hive_mind", "relicforge.modifier.brood",
                "gamerule.relicforgeSwarmSpreads")) {
            assertTrue(lang.contains("\"" + k + "\""), k);
        }
        int found = 0;
        for (DemoRelics.Demo d : DemoRelics.all(POOL)) {
            if (!d.id().startsWith("swarm") && !d.id().equals("infest")) continue;
            found++;
            Rite r = d.genome().signature().rite();
            assertEquals(SwarmRite.ID, r.kind(), d.id());
            for (var line : new SwarmRite().explain(r, "x", 5)) assertTrue(lang.contains("\"" + line.key() + "\""), line.key());
        }
        assertEquals(4, found);
    }
}
