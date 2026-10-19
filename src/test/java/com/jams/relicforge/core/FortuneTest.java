package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.fortune.Charm;
import com.jams.relicforge.core.fortune.Fortune;
import com.jams.relicforge.core.fortune.FortunePanel;
import com.jams.relicforge.core.fortune.FortuneSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.FortuneRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** rf443: the Fortune rite (cornerstone 18): luck, charms, debt, its panel page and its entries. */
class FortuneTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static Rite rite(Rarity r, boolean alone, String... components) {
        var ctx = Rites.context(7, r, List.of("active"), List.of("radiance"), Signature.Side.BLESSING, FortuneRite.DELIVERY,
                List.of(components));
        return new FortuneRite().compose(alone ? ctx.alone() : ctx, new SeededRandom(3), 1);
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void itsEntriesExistAndBindIt() {
        assertTrue(pool.get(AxisType.DELIVERY, FortuneRite.DELIVERY).isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, "jinx").isPresent());
        assertTrue(pool.get(AxisType.MOTIF, "double_or_nothing").isPresent());
        assertTrue(pool.get(AxisType.MODIFIER, FortuneRite.LOADED_DICE).isPresent());
        assertTrue(Rites.castBound(FortuneRite.DELIVERY, FortuneRite.ID));
        assertTrue(Rites.bindings().get("jinx").contains(FortuneRite.ID));
        assertTrue(Rites.bindings().get("double_or_nothing").contains(FortuneRite.ID));
    }

    @Test
    void rollTheBonesAlwaysCastsFortuneFromRare() {
        for (long seed = 0; seed < 60; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                RelicGenome g = relic(seed, r, FortuneRite.DELIVERY, List.of("haste"), List.of(), List.of(), List.of("radiance"));
                Rite rite = g.signature().rite();
                assertEquals(FortuneRite.ID, rite.kind(), "seed " + seed + " " + r);
                assertEquals(Rite.CAST, rite.trigger());
                assertTrue(FortuneSpec.of(rite).streak() > 0);
            }
        }
        // A jinx relic on a bolt gets it too, fed by its kills.
        RelicGenome g = relic(4, Rarity.FABLED, "bolt", List.of("jinx"), List.of(), List.of(), List.of("fire"));
        assertEquals(FortuneRite.ID, g.signature().rite().kind());
        assertEquals(Rite.KILL, g.signature().rite().trigger());
        assertTrue(FortuneSpec.of(g.signature().rite()).relicKill() > 0);
        // Below Rare the payload is only a jinx.
        assertTrue(relic(4, Rarity.UNCOMMON, "bolt", List.of("jinx"), List.of(), List.of(), List.of("fire")).signature().rite().none());
    }

    @Test
    void ranksGrowAndLoneRitesAreStronger() {
        FortuneSpec rare = FortuneSpec.of(rite(Rarity.RARE, false)), fabled = FortuneSpec.of(rite(Rarity.FABLED, false)),
                mythic = FortuneSpec.of(rite(Rarity.MYTHIC, false));
        assertTrue(rare.maxLuck() < fabled.maxLuck() && fabled.maxLuck() < mythic.maxLuck());
        assertEquals(List.of(2, 3, 4), List.of(rare.slots(), fabled.slots(), mythic.slots()));
        assertFalse(rare.fabled());
        assertTrue(fabled.fabled() && mythic.fabled());
        assertEquals(0, fabled.rerolls());
        assertEquals(1, mythic.rerolls());
        FortuneSpec alone = FortuneSpec.of(rite(Rarity.FABLED, true));
        assertTrue(alone.maxLuck() > fabled.maxLuck());
        assertTrue(alone.regenSeconds() < fabled.regenSeconds());
        assertTrue(alone.costMult() < fabled.costMult());
        assertEquals(fabled.slots() + 1, alone.slots());
        assertTrue(alone.streak() > fabled.streak());
        FortuneSpec loaded = FortuneSpec.of(rite(Rarity.FABLED, false, FortuneRite.LOADED_DICE));
        assertTrue(loaded.edge() > 0);
        assertTrue(loaded.costMult() < fabled.costMult());
        assertTrue(loaded.coinOdds() > 0.5);
    }

    @Test
    void aNewRelicGetsItsStarterCharmsOnce() {
        FortuneSpec spec = FortuneSpec.of(rite(Rarity.RARE, false));
        Fortune f = Fortune.EMPTY.fitted(spec);
        for (Charm c : Charm.starter()) assertEquals(1, f.copies(c));
        assertEquals(spec.slots(), f.slots().size());
        // Fitting again gives nothing more.
        assertEquals(f, f.fitted(spec));
        assertEquals(f, Fortune.fromJson(f.toJson()).fitted(spec));
    }

    @Test
    void bendsPayLuckThenBorrowUpToTheCap() {
        FortuneSpec spec = FortuneSpec.of(rite(Rarity.FABLED, false));
        Fortune f = Fortune.EMPTY.fitted(spec).withLuck(5);
        assertNotNull(f.setFor(Charm.Bend.CRIT));
        int cost = spec.cost(Charm.RABBIT_FOOT, 0);
        // A losing roll never bends; a winning one pays.
        assertFalse(f.bend(Charm.Bend.CRIT, spec, 0.99, false).bent());
        Fortune.Bent b = f.bend(Charm.Bend.CRIT, spec, 0.0, false);
        assertTrue(b.bent());
        assertFalse(b.borrowed());
        assertEquals(5 - cost, b.after().luck(), 1e-9);
        // A streak makes it sure.
        assertTrue(f.bend(Charm.Bend.CRIT, spec, 0.99, true).bent());
        // Short of luck: borrows the shortfall.
        Fortune broke = f.withLuck(1);
        Fortune.Bent borrowed = broke.bend(Charm.Bend.CRIT, spec, 0, false);
        assertTrue(borrowed.bent() && borrowed.borrowed());
        assertEquals(cost - 1, borrowed.after().debt(), 1e-9);
        assertEquals(0, borrowed.after().luck(), 1e-9);
        // Not when it mustn't, nor past the cap.
        assertFalse(broke.withBorrow(false).bend(Charm.Bend.CRIT, spec, 0, false).bent());
        assertFalse(broke.withDebt(spec.debtCap()).bend(Charm.Bend.CRIT, spec, 0, false).bent());
        // A charm that isn't set bends nothing.
        assertNull(f.setFor(Charm.Bend.FATE));
        assertFalse(f.bend(Charm.Bend.FATE, spec, 0, true).bent());
    }

    @Test
    void luckPaysDebtFirstAndDebtBringsMisfortune() {
        FortuneSpec spec = FortuneSpec.of(rite(Rarity.FABLED, false));
        Fortune f = Fortune.EMPTY.fitted(spec).withDebt(10);
        assertTrue(f.misfortune(spec) >= Fortune.MISFORTUNE_FLOOR);
        assertTrue(f.withDebt(spec.debtCap()).misfortune(spec) > f.misfortune(spec));
        assertEquals(Fortune.MISFORTUNE_AT_CAP, f.withDebt(spec.debtCap()).misfortune(spec), 1e-9);
        Fortune g = f.gain(4, spec);
        assertEquals(6, g.debt(), 1e-9);
        assertEquals(0, g.luck(), 1e-9);
        Fortune h = g.gain(10, spec);
        assertEquals(0, h.debt(), 1e-9);
        assertEquals(4, h.luck(), 1e-9);
        assertEquals(0, h.misfortune(spec));
        assertEquals(spec.maxLuck(), h.gain(10_000, spec).luck(), 1e-9);
        assertEquals(1, f.levelsToClear());
        assertEquals(0, f.payWithLevels(1).debt(), 1e-9);
    }

    @Test
    void copiesRaiseTheGradeAndGradesBendMore() {
        assertEquals(-1, Charm.grade(0));
        assertEquals(0, Charm.grade(1));
        assertEquals(1, Charm.grade(Charm.SILVER));
        assertEquals(2, Charm.grade(Charm.GOLD));
        for (Charm c : Charm.values()) {
            assertTrue(c.chance(0) <= c.chance(1) && c.chance(1) <= c.chance(2), c.id());
            assertTrue(c.cost(0) >= c.cost(2), c.id());
        }
        FortuneSpec spec = FortuneSpec.of(rite(Rarity.MYTHIC, false));
        Fortune f = Fortune.EMPTY.fitted(spec);
        for (int i = 0; i < Charm.SILVER - 1; i++) f = f.withFound(Charm.HORSESHOE, spec);
        assertEquals(1, f.grade(Charm.HORSESHOE));
        // A new charm goes into a free slot.
        Fortune w = f.withFound(Charm.WISHBONE, spec);
        assertTrue(w.set(Charm.WISHBONE));
    }

    @Test
    void slotsSwapAndNeverHoldACharmTwice() {
        FortuneSpec spec = FortuneSpec.of(rite(Rarity.RARE, false));
        Fortune f = Fortune.EMPTY.fitted(spec);
        assertEquals(List.of("rabbit_foot", "horseshoe"), f.slots());
        Fortune g = f.withSlot(0, Charm.FOUR_LEAF_CLOVER, spec);
        assertEquals(List.of("four_leaf_clover", "horseshoe"), g.slots());
        Fortune h = g.withSlot(0, Charm.HORSESHOE, spec);
        assertEquals(List.of("horseshoe", "four_leaf_clover"), h.slots());
        // Not found: refused. Past the slots: refused.
        assertEquals(f, f.withSlot(0, Charm.WISHBONE, spec));
        assertEquals(f, f.withSlot(spec.slots(), Charm.FOUR_LEAF_CLOVER, spec));
        assertEquals(List.of("horseshoe"), f.withSlot(0, null, spec).slots());
    }

    @Test
    void rareRelicsOnlyFindTheStarterCharmsAndBossesAlwaysGiveOne() {
        FortuneSpec rare = FortuneSpec.of(rite(Rarity.RARE, false)), mythic = FortuneSpec.of(rite(Rarity.MYTHIC, false));
        Fortune.Quarry monster = new Fortune.Quarry(true, false, false, false, false), bird = new Fortune.Quarry(false, true, true, false, false);
        SeededRandom rng = new SeededRandom(9);
        java.util.Set<Charm> seen = new java.util.HashSet<>();
        for (int i = 0; i < 400; i++) {
            assertTrue(Charm.starter().contains(Fortune.pick(rare, i % 2 == 0 ? monster : bird, rng.fork("r" + i))));
            seen.add(Fortune.pick(mythic, i % 2 == 0 ? monster : bird, rng.fork("m" + i)));
        }
        assertEquals(Charm.values().length, seen.size(), "a Mythic finds every charm");
        assertEquals(1, Fortune.findChance(rare, new Fortune.Quarry(true, false, false, true, false)));
        assertTrue(Fortune.findChance(rare, new Fortune.Quarry(true, false, false, false, true)) > Fortune.findChance(rare, monster));
    }

    @Test
    void castActionsAreReachable() {
        var calm = CastBindings.assign(FortuneRite.actions(false));
        assertEquals(FortuneRite.STREAK, calm.idFor(CastBindings.Input.CAST));
        var owing = CastBindings.assign(FortuneRite.actions(true));
        assertEquals(FortuneRite.STREAK, owing.idFor(CastBindings.Input.CAST));
        assertEquals(FortuneRite.PASS, owing.idFor(CastBindings.Input.SNEAK_CAST));
        assertTrue(owing.unbound().isEmpty());
        FortuneRite.Curse shallow = FortuneRite.curse(2, 40), deep = FortuneRite.curse(40, 40);
        assertTrue(deep.seconds() > shallow.seconds() && deep.strength() > shallow.strength());
    }

    @Test
    void thePanelOffersWhatItAppliesAndHasText() throws Exception {
        String lang = lang();
        for (Rarity r : List.of(Rarity.RARE, Rarity.MYTHIC)) {
            FortuneSpec spec = FortuneSpec.of(rite(r, false));
            Fortune f = Fortune.EMPTY.fitted(spec).withFound(Charm.WISHBONE, spec).withDebt(12).withLuck(spec.maxLuck());
            List<Map<String, Object>> shifts = List.of(Txt.of("panel.relicforge.fortune.shift", 5, Txt.of("panel.relicforge.fortune.shift_potency")));
            Page page = FortunePanel.page(f, spec, 3, 2, shifts);
            Panel panel = new Panel("relic:1", Txt.lit("R"), 0, List.of(page));
            // Every key the page shows has text.
            Matcher m = Pattern.compile("\"k\":\\s*\"([^\"]+)\"").matcher(Json.write(page.toMap()));
            int keys = 0;
            while (m.find()) {
                assertTrue(lang.contains("\"" + m.group(1) + "\""), "missing lang key " + m.group(1));
                keys++;
            }
            assertTrue(keys > 10);
            // Slots, borrowing and paying are offered and do what they say.
            assertNull(new PanelAction(FortunePanel.PAGE, FortunePanel.SLOT + "0", "four_leaf_clover").check(panel));
            assertNotNull(new PanelAction(FortunePanel.PAGE, FortunePanel.SLOT + "0", "lucky_coin").check(panel), "not found yet");
            assertEquals("four_leaf_clover", FortunePanel.apply(f, spec,
                    new PanelAction(FortunePanel.PAGE, FortunePanel.SLOT + "0", "four_leaf_clover")).after().slots().get(0));
            assertFalse(FortunePanel.apply(f, spec, new PanelAction(FortunePanel.PAGE, FortunePanel.BORROW, "false")).after().borrow());
            assertNull(new PanelAction(FortunePanel.PAGE, FortunePanel.PAY, "").check(panel));
            assertEquals(FortunePanel.PAY, FortunePanel.apply(f, spec, new PanelAction(FortunePanel.PAGE, FortunePanel.PAY, "")).change().what());
            assertEquals(2, FortunePanel.payable(f, 2));
            // Only a Mythic offers its reroll, and only with a full meter.
            boolean offered = new PanelAction(FortunePanel.PAGE, FortunePanel.REROLL + "0", "").check(panel) == null;
            assertEquals(r == Rarity.MYTHIC, offered);
            if (r == Rarity.MYTHIC) {
                Panel empty = new Panel("relic:1", Txt.lit("R"), 0, List.of(FortunePanel.page(f.withLuck(0), spec, 0, 2, shifts)));
                assertNotNull(new PanelAction(FortunePanel.PAGE, FortunePanel.REROLL + "0", "").check(empty));
                assertNull(FortunePanel.apply(f.withReroll(), spec, new PanelAction(FortunePanel.PAGE, FortunePanel.REROLL + "0", "")).change());
            }
        }
    }

    @Test
    void everyFortuneLineHasText() throws Exception {
        String lang = lang();
        List<RelicGenome> relics = new ArrayList<>();
        for (long seed = 0; seed < 80; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                relics.add(relic(seed, r, FortuneRite.DELIVERY, List.of("haste"), List.of(), List.of(FortuneRite.LOADED_DICE), List.of("radiance")));
                relics.add(relic(seed, r, "bolt", List.of("jinx"), List.of("double_or_nothing"), List.of(), List.of("metal")));
            }
        }
        int lines = 0;
        for (RelicGenome g : relics) {
            for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) {
                assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                lines++;
            }
        }
        assertTrue(lines > 500);
        for (Charm c : Charm.values()) {
            assertTrue(lang.contains("\"" + FortunePanel.charmKey(c) + "\""), c.id());
            assertTrue(lang.contains("\"panel.relicforge.fortune.bend." + c.bend().name().toLowerCase(java.util.Locale.ROOT) + "\""), c.id());
        }
        for (String g : Charm.GRADES) assertTrue(lang.contains("\"charm.relicforge.grade." + g + "\""));
        for (String k : List.of("relicforge.delivery.roll_the_bones", "relicforge.payload.jinx", "relicforge.motif.double_or_nothing",
                "relicforge.modifier.loaded_dice", "explain.relicforge.effect.jinx", "explain.relicforge.motif.double_or_nothing",
                "tooltip.relicforge.delivery_hint.roll_the_bones")) assertTrue(lang.contains("\"" + k + "\""), k);
    }
}
