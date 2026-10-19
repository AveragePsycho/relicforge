package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.covenant.Covenant;
import com.jams.relicforge.core.covenant.CovenantPanel;
import com.jams.relicforge.core.covenant.CovenantSpec;
import com.jams.relicforge.core.covenant.Spirit;
import com.jams.relicforge.core.covenant.SpiritTraits;
import com.jams.relicforge.core.covenant.Trials;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.CovenantRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.summon.Remains;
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

/** The Covenant (rf446): its rite, trials, roster, deaths, fusion and panel page. */
class CovenantTest {
    private static final PanelLayout.Sizer SIZER = (t, w) -> {
        int chars = Math.max(1, Txt.plain(t).length());
        return 10 * Math.max(1, (int) Math.ceil(chars * 6.0 / Math.max(6, w)));
    };

    private static Remains zombie(long seed) {
        return new Remains("minecraft:zombie", "entity.minecraft.zombie", 20, 3, 0.6, 1.95, Remains.LAND, "", seed);
    }

    private static Remains wolf(long seed) {
        return new Remains("minecraft:wolf", "entity.minecraft.wolf", 8, 4, 0.6, 0.85, Remains.LAND, "", seed);
    }

    private static Covenant roster(int n) {
        Covenant c = Covenant.EMPTY;
        for (int i = 0; i < n; i++) c = c.join(i % 2 == 0 ? zombie(i) : wolf(i), List.of(i % 2 == 0 ? SpiritTraits.FIERCE : SpiritTraits.SWIFT), 100 + i, 10);
        return c;
    }

    private static Rite rite(Rarity rarity, String... components) {
        List<String> comps = new ArrayList<>(List.of("covenant"));
        comps.addAll(List.of(components));
        RiteContext ctx = Rites.context(7, rarity, List.of("active"), List.of("verdant"), Signature.Side.BLESSING, "covenant", comps);
        return Rites.roll(ctx, new SeededRandom(7), 1.0);
    }

    @Test
    void onlyTheCovenantDeliveryPerformsItFromRareUp() {
        assertTrue(rite(Rarity.UNCOMMON).none(), "no covenant below Rare");
        Rite r = rite(Rarity.RARE);
        assertEquals(CovenantRite.ID, r.kind());
        assertEquals(Rite.CAST, r.trigger());
        CovenantSpec rare = CovenantSpec.of(r);
        assertEquals(3, rare.capacity());
        assertEquals(1, rare.called());
        assertFalse(rare.fusion());
        assertFalse(rare.mantle());
        CovenantSpec fabled = CovenantSpec.of(rite(Rarity.FABLED));
        assertTrue(fabled.fusion() && !fabled.mantle() && !fabled.worthy());
        assertTrue(fabled.capacity() > rare.capacity() && fabled.power() > rare.power());
        CovenantSpec mythic = CovenantSpec.of(rite(Rarity.MYTHIC));
        assertTrue(mythic.mantle() && mythic.worthy() && mythic.fusion());
        assertEquals(4, mythic.maxTraits());
        // A bolt relic never gets one, even a verdant Mythic.
        RiteContext bolt = Rites.context(7, Rarity.MYTHIC, List.of("active"), List.of("verdant"), Signature.Side.BLESSING, "bolt", List.of("bolt"));
        assertNotEquals(CovenantRite.ID, Rites.roll(bolt, new SeededRandom(7), 1.0).kind());
    }

    @Test
    void kindredAndInheritanceChangeTheRite() {
        CovenantSpec plain = CovenantSpec.of(rite(Rarity.FABLED));
        CovenantSpec both = CovenantSpec.of(rite(Rarity.FABLED, "kindred", "inheritance"));
        assertEquals(plain.called() + 1, both.called());
        assertEquals(0.5, plain.inheritance());
        assertEquals(1.0, both.inheritance());
        assertFalse(plain.heirship());
        assertTrue(both.heirship());
    }

    @Test
    void supportingEntriesOnlyRollBesideACovenant() {
        var pool = DefaultAxisPool.create();
        AxisEntry kindred = pool.entries(AxisType.MODIFIER).stream().filter(e -> e.id().equals("kindred")).findFirst().orElseThrow();
        AxisEntry inheritance = pool.entries(AxisType.MOTIF).stream().filter(e -> e.id().equals("inheritance")).findFirst().orElseThrow();
        AxisEntry mark = pool.entries(AxisType.PAYLOAD).stream().filter(e -> e.id().equals("trial_mark")).findFirst().orElseThrow();
        assertEquals(Set.of("covenant"), kindred.requiresAny());
        assertEquals(Set.of("covenant"), inheritance.requiresAny());
        assertTrue(mark.excludes().contains("covenant"), "a trial mark is for your other relics");
        assertTrue(Rites.castBound("covenant", CovenantRite.ID));
    }

    @Test
    void creaturesBringTraitsFromWhatTheyWere() {
        assertEquals(List.of(SpiritTraits.FIERCE), SpiritTraits.of(new SpiritTraits.Creature(20, 3, 0.23, "land", true, false, false)));
        assertEquals(List.of(SpiritTraits.VENOMOUS, SpiritTraits.SWIFT),
                SpiritTraits.of(new SpiritTraits.Creature(16, 2, 0.3, "land", true, false, true)));
        assertEquals(List.of(SpiritTraits.BURNING, SpiritTraits.FIERCE), SpiritTraits.of(new SpiritTraits.Creature(20, 6, 0.23, "land", true, true, false)));
        assertEquals(List.of(SpiritTraits.WINGED, SpiritTraits.BURNING), SpiritTraits.of(new SpiritTraits.Creature(20, 6, 0.23, "air", true, true, false)));
        assertEquals(List.of(SpiritTraits.WARDING), SpiritTraits.of(new SpiritTraits.Creature(10, 0, 0.25, "land", false, false, false)));
        for (int i = 0; i < 200; i++) {
            var rng = new SeededRandom(i);
            List<String> t = SpiritTraits.of(new SpiritTraits.Creature(rng.nextDouble(1, 300), rng.nextDouble(0, 20), rng.nextDouble(0.1, 0.4),
                    List.of("land", "air", "sea").get(rng.nextInt(3)), rng.chance(0.5), rng.chance(0.2), rng.chance(0.2)));
            assertTrue(!t.isEmpty() && t.size() <= SpiritTraits.FROM_TRIAL, "1 or 2 traits: " + t);
        }
    }

    @Test
    void aCovenantHoldsNoMoreThanItsCapacityAndNamesEachSpiritApart() {
        Covenant c = Covenant.EMPTY;
        for (int i = 0; i < 5; i++) c = c.join(zombie(i), List.of(SpiritTraits.FIERCE), 3, 5);
        assertEquals(5, c.size());
        assertNull(c.join(zombie(9), List.of(), 9, 5), "full");
        assertEquals(5, c.spirits().stream().map(Spirit::epithet).distinct().count(), "same seed, still five names");
        assertEquals(5, c.spirits().stream().map(Spirit::id).distinct().count());
        Covenant back = Covenant.fromJson(c.withLead(c.spirits().get(2).id()).toJson());
        assertEquals(c.withLead(c.spirits().get(2).id()), back);
        assertEquals(Covenant.EMPTY, Covenant.fromJson("not json"));
        assertEquals(c.spirits().get(2).id(), back.callOrder(2).get(0).id(), "the lead is called first");
        assertEquals(2, back.callOrder(2).size());
    }

    @Test
    void theFallenAreGoneTheirBondPassesOnAndTheirNamesStay() {
        Covenant c = roster(3);
        int dead = c.spirits().get(0).id();
        c = c.addBond(dead, 100).withLead(dead);
        Covenant after = c.fall(dead, 0.5, false, 2);
        assertEquals(2, after.size());
        assertNull(after.get(dead));
        assertEquals(-1, after.lead(), "a fallen lead leaves no lead");
        for (Spirit s : after.spirits()) assertEquals(25, s.bond(), 1e-9);
        assertEquals(1, after.fallen().size());
        assertTrue(after.fallen().get(0).endsWith("|entity.minecraft.zombie"));
        // Inheritance: all of it, and the strongest takes a trait.
        Covenant heirs = c.addBond(c.spirits().get(1).id(), 10).fall(dead, 1.0, true, 3);
        Spirit heir = heirs.get(c.spirits().get(1).id());
        assertEquals(List.of(SpiritTraits.SWIFT, SpiritTraits.FIERCE), heir.traits(), "the heir took the fallen's trait");
        assertEquals(List.of(SpiritTraits.FIERCE), heirs.get(c.spirits().get(2).id()).traits(), "only the heir");
        assertEquals(10 + 50, heir.bond(), 1e-9);
        // A fallen id that was reused never comes back: the next spirit has a fresh id.
        Covenant joined = after.join(zombie(77), List.of(), 1, 10);
        assertTrue(joined.spirits().get(joined.size() - 1).id() > dead);
        // The remembered are capped.
        Covenant many = roster(10);
        for (Spirit s : List.copyOf(many.spirits())) many = many.fall(s.id(), 0.5, false, 2);
        assertEquals(Covenant.REMEMBERED, many.fallen().size());
        assertEquals(0, many.size());
    }

    @Test
    void fusionMakesOneFromTwo() {
        Covenant c = roster(3);
        Spirit a = c.spirits().get(0), b = c.spirits().get(1);
        c = c.addBond(a.id(), 40).addBond(b.id(), 80).withLead(b.id());
        Covenant f = c.fuse(a.id(), b.id(), "{\"body\":1}", 5, 3);
        assertEquals(2, f.size());
        Spirit fused = f.spirits().get(0);
        assertNull(f.get(a.id()));
        assertNull(f.get(b.id()));
        assertEquals(1, fused.fused());
        assertEquals("entity.minecraft.wolf", fused.kin());
        assertEquals(List.of(SpiritTraits.FIERCE, SpiritTraits.SWIFT), fused.traits());
        assertEquals(90, fused.bond(), 1e-9);
        assertEquals(fused.id(), f.lead(), "the lead follows into the fusion");
        assertTrue(fused.remains().health() >= Math.max(a.remains().health(), b.remains().health()));
        assertEquals("{\"body\":1}", fused.remains().body());
        assertNull(c.fuse(a.id(), a.id(), "", 5, 3));
        assertEquals(1, SpiritTraits.union(List.of("a", "b"), List.of("c"), 1).size());
    }

    @Test
    void bondLevelsAndRestingMend() {
        Spirit s = roster(1).spirits().get(0);
        assertEquals(0, s.level());
        assertEquals(3, s.withBond(100).level());
        assertEquals(Spirit.MAX_LEVEL, s.withBond(99999).level());
        assertEquals(1, s.withBond(99999).toNext());
        Covenant hurt = roster(2);
        hurt = hurt.with(hurt.spirits().get(0).withVigour(0.1)).with(hurt.spirits().get(1).withVigour(0.1));
        Covenant mended = hurt.mend(100, Set.of(hurt.spirits().get(1).id()));
        assertEquals(0.1 + Covenant.MEND_PER_SECOND * 100, mended.spirits().get(0).vigour(), 1e-9);
        assertEquals(0.1, mended.spirits().get(1).vigour(), 1e-9, "a spirit out doesn't mend in the relic");
        CovenantSpec spec = new CovenantSpec(3, 1, 0.6, false, false, false, 0.5, false);
        assertTrue(spec.health(s.withBond(1250), 1, 1) > spec.health(s, 1, 1), "bond makes it stronger");
    }

    @Test
    void trialsAreWonLostAndMarked() {
        assertEquals(Trials.STRENGTH, Trials.kindFor(true, false));
        assertEquals(Trials.PATIENCE, Trials.kindFor(false, false));
        assertEquals(Trials.WORTH, Trials.kindFor(true, true));
        Trials.Goal g = Trials.goal(Trials.STRENGTH, false);
        assertEquals(Trials.Outcome.ONGOING, Trials.check(g, 0.8, 100, 3, false, true));
        assertEquals(Trials.Outcome.WON, Trials.check(g, 0.2, 100, 3, true, true), "striking doesn't matter in a fight");
        assertEquals(Trials.Outcome.FLED, Trials.check(g, 0.2, 100, g.ring() + 1, false, true));
        assertEquals(Trials.Outcome.TIMED_OUT, Trials.check(g, 0.8, g.seconds() * 20, 3, false, true));
        assertEquals(Trials.Outcome.LOST, Trials.check(g, 0.2, 10, 3, false, false));
        assertTrue(Trials.goal(Trials.STRENGTH, true).healthBelow() > g.healthBelow(), "a marked one gives in sooner");
        Trials.Goal p = Trials.goal(Trials.PATIENCE, false);
        assertEquals(Trials.Outcome.STRUCK, Trials.check(p, 1, 20, 2, true, true));
        assertEquals(Trials.Outcome.WON, Trials.check(p, 1, p.seconds() * 20, 2, false, true));
        assertTrue(Trials.goal(Trials.PATIENCE, true).seconds() < p.seconds());
        assertEquals(1, Trials.progress(g, 0, 10), 1e-9);
    }

    @Test
    void pressesAreBoundWithoutClashing() {
        var idle = CastBindings.assign(CovenantRite.actions(false, true, false, false));
        assertEquals(CovenantRite.CALL, idle.idFor(CastBindings.Input.CAST));
        var full = CastBindings.assign(CovenantRite.actions(true, false, true, true));
        assertEquals(CovenantRite.RECALL, full.idFor(CastBindings.Input.CAST));
        assertEquals(CovenantRite.CHALLENGE, full.idFor(CastBindings.Input.SNEAK_CAST));
        var wearing = CastBindings.assign(CovenantRite.actions(true, false, false, true));
        assertEquals(CovenantRite.MANTLE, wearing.idFor(CastBindings.Input.SNEAK_CAST));
        // One of two out: cast calls the second, sneak-cast calls them back.
        var half = CastBindings.assign(CovenantRite.actions(true, true, false, false));
        assertEquals(CovenantRite.CALL, half.idFor(CastBindings.Input.CAST));
        assertEquals(CovenantRite.RECALL, half.idFor(CastBindings.Input.SNEAK_CAST));
        assertTrue(CastBindings.assign(CovenantRite.actions(false, false, false, false)).bound().isEmpty());
    }

    private static List<PanelAction> offered(Page page) {
        List<PanelAction> out = new ArrayList<>();
        for (Widget w : page.body().flatten()) {
            if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled()) continue;
            if (w.kind().equals(Widgets.BUTTON)) out.add(new PanelAction(page.id(), w.id(), ""));
            else if (w.kind().equals(Widgets.CHOICE)) for (Map<String, Object> o : w.options()) out.add(new PanelAction(page.id(), w.id(), String.valueOf(o.get("value"))));
        }
        return out;
    }

    @Test
    void everyPanelActionDoesWhatItSays() {
        CovenantSpec spec = new CovenantSpec(6, 2, 0.7, true, false, false, 0.5, false);
        Covenant c = roster(4);
        Set<Integer> out = Set.of(c.spirits().get(3).id());
        Map<String, String> view = new HashMap<>();
        for (int round = 0; round < 4; round++) {
            Page page = CovenantPanel.page(c, spec, null, out, view);
            Panel panel = new Panel("relic:42", Txt.lit("Test relic"), 0x66CCFF, List.of(page));
            for (PanelAction a : offered(page)) {
                assertNull(a.check(panel), "offered but refused: " + a);
                if (a.viewOnly(panel)) {
                    view.put(a.widget(), a.value());
                    continue;
                }
                Spirit shown = CovenantPanel.shown(c, view);
                Covenant next = CovenantPanel.apply(c, spec, a, view, out, (x, y) -> "", 9);
                switch (a.widget()) {
                    case CovenantPanel.LEAD -> assertEquals(shown.id(), next.lead());
                    case CovenantPanel.RELEASE -> {
                        if (next.equals(c)) break;
                        assertFalse(out.contains(shown.id()), "a spirit out can't be let go");
                        assertNull(next.get(shown.id()));
                        assertTrue(next.fallen().isEmpty(), "set free, not mourned");
                    }
                    case CovenantPanel.FUSE -> {
                        if (next.equals(c)) break;
                        assertEquals(c.size() - 1, next.size());
                        assertFalse(out.contains(shown.id()));
                    }
                    default -> fail("unexpected action " + a);
                }
                assertNotNull(next.get(c.spirits().get(3).id()), "the spirit out is never touched");
                c = next;
                view.remove(CovenantPanel.LET_GO);
            }
        }
        // Without fusion, no fuse button; without arming, no release.
        CovenantSpec rare = new CovenantSpec(3, 1, 0.6, false, false, false, 0.5, false);
        Page page = CovenantPanel.page(roster(2), rare, null, Set.of(), Map.of());
        for (Widget w : page.body().flatten()) {
            assertNotEquals(CovenantPanel.FUSE, w.id());
            if (w.id().equals(CovenantPanel.RELEASE)) assertFalse(w.enabled());
        }
        Covenant two = roster(2);
        assertEquals(two, CovenantPanel.apply(two, rare, new PanelAction(CovenantPanel.PAGE, CovenantPanel.FUSE, ""), Map.of(), Set.of(), (x, y) -> "", 1));
        assertEquals(two, CovenantPanel.apply(two, rare, new PanelAction(CovenantPanel.PAGE, CovenantPanel.RELEASE, ""), Map.of(), Set.of(), (x, y) -> "", 1));
    }

    @Test
    void panelLaysOutAndIsTranslated() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        CovenantSpec spec = new CovenantSpec(7, 2, 0.8, true, true, true, 1, true);
        Covenant fallen = roster(5);
        fallen = fallen.fall(fallen.spirits().get(0).id(), 0.5, false, 4).fuse(fallen.spirits().get(1).id(), fallen.spirits().get(2).id(), "", 1, 4);
        List<Page> pages = List.of(CovenantPanel.page(Covenant.EMPTY, spec, null, Set.of(), Map.of()),
                CovenantPanel.page(roster(1), spec, "{}", Set.of(), Map.of()),
                CovenantPanel.page(fallen, spec, "{}", Set.of(fallen.spirits().get(0).id()), Map.of(CovenantPanel.LET_GO, CovenantPanel.FREE)),
                CovenantPanel.page(roster(7), new CovenantSpec(7, 1, 0.6, false, false, false, 0.5, false), "{}", Set.of(), Map.of()));
        Set<String> keys = new TreeSet<>();
        for (Page page : pages) {
            collect(page.toMap(), keys);
            for (int width : new int[] {200, 352}) {
                List<PanelLayout.Placed> placed = PanelLayout.layout(page.body(), 10, 20, width, SIZER);
                PanelLayout.Placed root = placed.get(0);
                for (PanelLayout.Placed p : placed) {
                    assertTrue(p.x() >= root.x() && p.x() + p.w() <= root.x() + root.w(), p.widget().kind() + " spills sideways");
                    assertTrue(p.y() >= root.y() && p.y() + p.h() <= root.y() + root.h(), p.widget().kind() + " spills down");
                }
            }
        }
        keys.removeIf(k -> k.startsWith("entity.minecraft."));
        for (String t : SpiritTraits.ALL) keys.add("covenant.relicforge.trait." + t);
        for (String k : List.of("trial", "roster", "call", "death", "heirship", "fusion", "mantle", "worthy")) keys.add("rite.relicforge.covenant." + k);
        for (String k : List.of("no_target", "empty", "too_weak", "refused.busy", "refused.taken", "refused.owned", "refused.boss", "refused.unbound", "refused.full",
                "refused.spurned", "trial.strength", "trial.patience", "trial.worth", "progress.strength", "progress.patience", "progress.worth",
                "lost.fled", "lost.time", "lost.struck", "lost.lost", "lost.relic", "joined", "joined_line", "fallen", "mantle")) {
            keys.add("message.relicforge.covenant." + k);
        }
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
}
