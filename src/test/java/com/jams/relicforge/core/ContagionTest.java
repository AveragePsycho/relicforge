package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.plague.PlagueRules;
import com.jams.relicforge.core.plague.Strain;
import com.jams.relicforge.core.plague.StrainPanel;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ContagionRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Widget;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Contagion, cornerstone 20: the rite, the strain, its evolution, who can catch it, and its panel page. */
class ContagionTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static Rite sown(long seed, Rarity r, List<String> motifs, List<String> modifiers) {
        return relic(seed, r, ContagionRite.DELIVERY, List.of("burst_damage"), motifs, modifiers, List.of("corrosive")).signature().rite();
    }

    private static Map<String, String> lang() throws Exception {
        String json = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new java.util.HashMap<>();
        var m = java.util.regex.Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }

    private static int placeholders(String template) {
        return template.replace("%%", "").split("%s", -1).length - 1;
    }

    private static void assertLang(Map<String, String> lang, String key, List<?> args) {
        String t = lang.get(key);
        assertNotNull(t, "missing lang " + key);
        assertEquals(args.size(), placeholders(t), key + " argument count");
        for (Object a : args) if (a instanceof Map<?, ?> m) assertTxt(lang, m);
    }

    /** A panel text: a key with its arguments (all the way down), or a literal. */
    private static void assertTxt(Map<String, String> lang, Map<?, ?> t) {
        if (t.containsKey("s")) return;
        assertLang(lang, String.valueOf(t.get("k")), t.get("a") instanceof List<?> l ? l : List.of());
    }

    @Test
    void sowPlagueAlwaysSowsAPlagueFromRareUp() {
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = sown(seed, r, List.of(), List.of());
                assertEquals(ContagionRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertFalse(ContagionRite.base(rite).symptoms().isEmpty(), rite.describe());
                assertFalse(ContagionRite.base(rite).vectors().isEmpty(), rite.describe());
            }
        }
        assertEquals(Set.of(ContagionRite.ID), Rites.castKinds(ContagionRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, ContagionRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        assertTrue(pool.require(AxisType.PAYLOAD, "patient_zero").minRarity().atLeast(Rarity.RARE));
    }

    @Test
    void patientZeroBindsTheRiteOnAnyRelic() {
        for (long seed = 0; seed < 200; seed++) {
            Rite rite = relic(seed, Rarity.RARE, "bolt", List.of("patient_zero"), List.of(), List.of(), List.of("fire")).signature().rite();
            assertEquals(ContagionRite.ID, rite.kind());
            assertNotEquals(Rite.CAST, rite.trigger(), "a bolt doesn't sow on cast");
        }
    }

    @Test
    void ranksAddEvolutionThenThePandemic() {
        for (long seed = 0; seed < 100; seed++) {
            Rite rare = sown(seed, Rarity.RARE, List.of(), List.of()), fabled = sown(seed, Rarity.FABLED, List.of(), List.of()),
                    mythic = sown(seed, Rarity.MYTHIC, List.of(), List.of());
            assertFalse(rare.flag("evolve"));
            assertFalse(rare.flag("pandemic"));
            assertTrue(fabled.flag("evolve"));
            assertFalse(fabled.flag("pandemic"));
            assertTrue(mythic.flag("evolve") && mythic.flag("pandemic"));
            assertTrue(rare.num("hosts", 0) < fabled.num("hosts", 0) && fabled.num("hosts", 0) < mythic.num("hosts", 0));
            assertTrue(ContagionRite.base(mythic).symptoms().size() >= ContagionRite.base(rare).symptoms().size());
        }
        assertEquals(PlagueRules.cap(24, false) * 3, PlagueRules.cap(24, true));
    }

    @Test
    void aLoneStrainIsStronger() {
        for (long seed = 0; seed < 200; seed++) {
            RiteContext ctx = Rites.context(seed, Rarity.FABLED, List.of("active"), List.of("corrosive"), Signature.Side.AFFLICTION,
                    ContagionRite.DELIVERY, List.of(ContagionRite.DELIVERY, "burst_damage"));
            ContagionRite kind = new ContagionRite();
            Rite stacked = kind.compose(ctx, new SeededRandom(seed).fork("c"), 1.0);
            Rite alone = kind.compose(ctx.alone(), new SeededRandom(seed).fork("c"), 1.0);
            assertTrue(alone.num("hosts", 0) > stacked.num("hosts", 0));
            assertTrue(alone.num("seconds", 0) > stacked.num("seconds", 0));
            assertTrue(alone.num("points", 0) > stacked.num("points", 0));
            assertEquals(ContagionRite.base(stacked).symptoms().size() + 1, ContagionRite.base(alone).symptoms().size());
            assertEquals(2, ContagionRite.base(alone).vectors().values().iterator().next(), "a lone strain spreads better");
        }
    }

    @Test
    void everyStrainIsDifferentAndLeansOnItsElements() {
        Set<String> strains = new HashSet<>();
        int rot = 0, n = 300;
        for (long seed = 0; seed < n; seed++) {
            Strain s = ContagionRite.base(sown(seed, Rarity.MYTHIC, List.of(), List.of()));
            strains.add(s.encode());
            if (s.tier(PlagueRules.ROT) > 0) rot++;
        }
        assertTrue(strains.size() > 40, "only " + strains.size() + " different strains");
        assertTrue(rot > n * 0.5, "a corrosive plague usually rots: " + rot);
    }

    @Test
    void evolvingCostsPointsAndStopsAtTheTop() {
        Strain base = Strain.base("rot:1", "air:1");
        assertNull(base.evolve(PlagueRules.FEVER), "no points yet");
        Strain s = base;
        for (int i = 0; i < 2; i++) s = s.caught(1);
        assertEquals(2, s.infected());
        Strain fever = s.evolve(PlagueRules.FEVER);
        assertNotNull(fever);
        assertEquals(1, fever.tier(PlagueRules.FEVER));
        assertEquals(0, fever.points(), 1e-9);
        Strain rich = base.caught(100);
        rich = rich.evolve(PlagueRules.ROT).evolve(PlagueRules.ROT);
        assertEquals(3, rich.tier(PlagueRules.ROT));
        assertEquals(100 - 5 - 10, rich.points(), 1e-9);
        assertNull(rich.evolve(PlagueRules.ROT), "tier 3 is the top");
        assertEquals(-1, rich.nextCost(PlagueRules.ROT));
        assertNull(rich.evolve("sneezing"), "no such symptom");
        // Resetting goes back to the roll and returns half.
        assertEquals(15, rich.spentFrom(base));
        Strain reset = rich.resetTo(base);
        assertEquals(1, reset.tier(PlagueRules.ROT));
        assertEquals(85 + 7, reset.points(), 1e-9);
        assertEquals(rich.infected(), reset.infected());
    }

    @Test
    void strainsSurviveSavingAndNeverDropBelowTheirRoll() {
        Strain s = Strain.base("rot:2,madness:1", "touch:1,water:3").caught(3.5).withPandemic(true);
        Strain back = Strain.decode(s.encode(), Strain.base("", ""));
        assertEquals(s, back);
        Strain weak = Strain.base("rot:1", "");
        assertEquals(3, weak.atLeast(Strain.base("rot:3", "blood:1")).tier(PlagueRules.ROT));
        assertEquals(1, weak.atLeast(Strain.base("rot:3", "blood:1")).tier(PlagueRules.BLOOD));
        assertEquals(Strain.base("fever:1", ""), Strain.decode("garbage", Strain.base("fever:1", "")));
        assertEquals(PlagueRules.MAX_TIER, new Strain(Strain.tiers("rot:9", true), Map.of(), 0, 0, false).tier(PlagueRules.ROT));
        assertFalse(Strain.tiers("rot:9,bogus:2", true).containsKey("bogus"));
    }

    @Test
    void peopleAndFriendsNeverCatchItWithoutTheRule() {
        assertTrue(PlagueRules.mayCatch(PlagueRules.Kind.CREATURE, false, true));
        assertTrue(PlagueRules.mayCatch(PlagueRules.Kind.BOSS, false, true));
        assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.PLAYER, false, true));
        assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.VILLAGER, false, true));
        assertTrue(PlagueRules.mayCatch(PlagueRules.Kind.PLAYER, true, true));
        assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.PLAYER, true, false), "PvP still has its say");
        assertTrue(PlagueRules.mayCatch(PlagueRules.Kind.VILLAGER, true, true));
        assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.OWNED, false, true), "another player's pets are safe without the rule");
        assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.OWNED, true, false));
        for (boolean rule : List.of(false, true)) {
            assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.FRIEND, rule, true));
            assertFalse(PlagueRules.mayCatch(PlagueRules.Kind.UNLIVING, rule, true));
        }
    }

    @Test
    void sowAndFlareAreBothReachable() {
        CastBindings.Bindings b = CastBindings.assign(ContagionRite.actions(true, true));
        assertEquals(ContagionRite.SOW, b.idFor(CastBindings.Input.CAST));
        assertEquals(ContagionRite.FLARE, b.idFor(CastBindings.Input.SNEAK_CAST));
        assertTrue(b.unbound().isEmpty());
        assertFalse(CastBindings.assign(ContagionRite.actions(false, true)).reachable(ContagionRite.FLARE), "Rare strains don't flare");
        assertTrue(CastBindings.assign(ContagionRite.actions(false, false)).reachable(ContagionRite.SOW));
    }

    @Test
    void thePanelEvolvesOnlyWhatItOffers() {
        Rite rare = sown(1, Rarity.RARE, List.of(), List.of()), mythic = sown(1, Rarity.MYTHIC, List.of(), List.of());
        Strain rareBase = ContagionRite.base(rare);
        Page rarePage = StrainPanel.page("The Grey Plague", rare, rareBase.caught(50), rareBase, 2, 10);
        assertTrue(rarePage.body().flatten().stream().noneMatch(w -> w.id().startsWith(StrainPanel.EVOLVE)), "a Rare strain doesn't evolve");
        assertNull(StrainPanel.apply(rare, rareBase.caught(50), rareBase, new PanelAction(StrainPanel.PAGE, "evolve.rot", "")));

        Strain base = ContagionRite.base(mythic);
        Page poor = StrainPanel.page("The Grey Plague", mythic, base, base, 0, 10);
        for (Widget w : poor.body().flatten()) if (w.id().startsWith(StrainPanel.EVOLVE + ".")) assertFalse(w.enabled(), w.id());
        assertFalse(poor.body().find(StrainPanel.PURGE).enabled(), "nothing to purge");
        assertNotNull(poor.body().find(StrainPanel.PANDEMIC));

        Strain rich = base.caught(20);
        Page page = StrainPanel.page("The Grey Plague", mythic, rich, base, 3, 10);
        String missing = PlagueRules.SYMPTOMS.stream().filter(id -> rich.tier(id) == 0).findFirst().orElseThrow();
        assertTrue(page.body().find("evolve." + missing).enabled());
        StrainPanel.Change c = StrainPanel.apply(mythic, rich, base, new PanelAction(StrainPanel.PAGE, "evolve." + missing, ""));
        assertEquals(new StrainPanel.Change(StrainPanel.EVOLVE, missing), c);
        Strain evolved = StrainPanel.changed(rich, base, c);
        assertEquals(1, evolved.tier(missing));
        StrainPanel.Change on = StrainPanel.apply(mythic, evolved, base, new PanelAction(StrainPanel.PAGE, StrainPanel.PANDEMIC, "true"));
        assertTrue(StrainPanel.changed(evolved, base, on).pandemic());
        assertNull(StrainPanel.apply(sown(1, Rarity.FABLED, List.of(), List.of()), evolved, base,
                new PanelAction(StrainPanel.PAGE, StrainPanel.PANDEMIC, "true")), "only Mythic strains go pandemic");
    }

    @Test
    void everyLineAndPanelTextIsInTheLang() throws Exception {
        Map<String, String> lang = lang();
        for (long seed = 0; seed < 60; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = sown(seed, r, List.of("outbreak"), List.of("dormant"));
                assertTrue(rite.flag("outbreak"));
                assertEquals(ContagionRite.DORMANT_SECONDS, rite.integer("dormant", 0));
                for (SignatureText.Line l : new ContagionRite().explain(rite, "The Grey Plague", 10)) assertLang(lang, l.key(), l.args());
                Strain base = ContagionRite.base(rite);
                Strain all = base.caught(1000);
                for (String id : PlagueRules.SYMPTOMS) while (all.canEvolve(id)) all = all.evolve(id);
                for (String id : PlagueRules.VECTORS) while (all.canEvolve(id)) all = all.evolve(id);
                for (Strain s : List.of(base, all)) {
                    Page p = StrainPanel.page("The Grey Plague", rite, s, base, 1, 10);
                    assertTxt(lang, p.title());
                    for (Widget w : p.body().flatten()) {
                        for (String k : List.of("text", "label")) if (w.prop(k) instanceof Map<?, ?> t) assertTxt(lang, t);
                    }
                }
            }
        }
        for (String k : List.of("relicforge.delivery.sow_plague", "relicforge.payload.patient_zero", "relicforge.motif.outbreak",
                "relicforge.modifier.dormant", "explain.relicforge.effect.infect", "gamerule.relicforgeContagionPeople")) {
            assertTrue(lang.containsKey(k), k);
        }
    }
}
