package com.jams.relicforge.core;

import com.jams.relicforge.core.alchemy.AlchemyStage;
import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Base;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.BrewPlan;
import com.jams.relicforge.core.alchemy.BrewState;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.Reagent;
import com.jams.relicforge.core.alchemy.ReagentBook;
import com.jams.relicforge.core.alchemy.Toxicity;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureParts;
import com.jams.relicforge.core.workshop.WorkshopTier;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Alchemy (rf106): reagents, plans, composition, grading, toxicity. */
class AlchemyTest {
    private static final Path REAGENTS = Path.of("src/main/resources/data/relicforge/relicforge/reagent");

    static ReagentBook shipped() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (var fs = Files.list(REAGENTS)) {
            for (Path f : fs.sorted().toList()) files.add(new PoolLoader.RawFile("relicforge", "reagent/" + f.getFileName(), Files.readString(f)));
        }
        ReagentBook.Result r = ReagentBook.load(files);
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        return r.book();
    }

    private static BrewPlan plan(ReagentBook book, WorkshopTier tier, int bottles, Object... idAndCount) {
        List<BrewPlan.Input> in = new ArrayList<>();
        for (int i = 0; i < idAndCount.length; i += 2) in.add(new BrewPlan.Input(book.get((String) idAndCount[i]), (Integer) idAndCount[i + 1]));
        return BrewPlan.of(in, bottles, tier);
    }

    @Test
    void everyShippedReagentLoadsAndEveryEffectHasAReagent() throws Exception {
        ReagentBook book = shipped();
        assertTrue(book.size() >= 60, "reagents: " + book.size());
        Set<String> covered = new HashSet<>();
        for (Reagent r : book.all()) {
            covered.addAll(r.aspects().keySet());
            assertNotNull(book.forItem(r.item()), r.id());
        }
        if (covered.contains(Aspects.CORRUPT)) covered.add(Aspects.TAINT); // taint comes with corruption, never on its own
        for (String a : Aspects.effects()) assertTrue(covered.contains(a), "no reagent lends " + a);
        for (Base b : Base.values()) assertTrue(book.all().stream().anyMatch(r -> r.base() == b), "no reagent is the base " + b);
    }

    @Test
    void aPackCanAddReplaceAndRemoveReagents() {
        List<PoolLoader.RawFile> files = List.of(
                new PoolLoader.RawFile("relicforge", "reagent/sugar.json", "{\"item\": \"minecraft:sugar\", \"aspects\": {\"stamina\": 1}}"),
                new PoolLoader.RawFile("mypack", "reagent/sugar.json", "{\"item\": \"minecraft:sugar\", \"aspects\": {\"quicken\": 2}}"),
                new PoolLoader.RawFile("relicforge", "reagent/lapis.json", "{\"item\": \"minecraft:lapis_lazuli\", \"aspects\": {\"mana\": 1}}"),
                new PoolLoader.RawFile("mypack2", "reagent/x.json", "{\"item\": \"minecraft:stick\", \"aspects\": {\"nonsense\": 1}}"),
                new PoolLoader.RawFile("zz", "reagent/lapis_off.json", "{\"disabled\": true}"));
        ReagentBook.Result r = ReagentBook.load(files);
        assertEquals(1, r.errors().size(), r.errors().toString());
        assertTrue(r.errors().get(0).contains("nonsense"));
        assertEquals(2.0, r.book().forItem("minecraft:sugar").aspect("quicken"));
        assertNotNull(r.book().forItem("minecraft:lapis_lazuli"));
    }

    @Test
    void plansNeedABaseSomethingToDoAndBottles() throws Exception {
        ReagentBook b = shipped();
        assertEquals(BrewPlan.Problem.EMPTY, BrewPlan.of(List.of(), 1, WorkshopTier.CRUDE).problem());
        assertEquals(BrewPlan.Problem.NO_BASE, plan(b, WorkshopTier.CRUDE, 1, "lapis", 3).problem());
        assertEquals(BrewPlan.Problem.TWO_BASES, plan(b, WorkshopTier.CRUDE, 1, "water", 1, "honey", 1, "lapis", 3).problem());
        assertEquals(BrewPlan.Problem.NO_ASPECTS, plan(b, WorkshopTier.CRUDE, 1, "water", 1, "redstone", 3).problem());
        assertEquals(BrewPlan.Problem.NO_BOTTLES, plan(b, WorkshopTier.CRUDE, 0, "water", 1, "lapis", 3).problem());
        assertEquals(BrewPlan.Problem.UNKNOWN_ITEM, BrewPlan.of(List.of(new BrewPlan.Input(null, 1)), 1, WorkshopTier.CRUDE).problem());
        // A Mutant heart lends Rare: a Crude lab can't brew it, a Tempered one can.
        assertEquals(BrewPlan.Problem.TIER, plan(b, WorkshopTier.CRUDE, 1, "water", 1, "mutant_heart", 1).problem());
        BrewPlan ok = plan(b, WorkshopTier.TEMPERED, 9, "water", 1, "mutant_heart", 1);
        assertTrue(ok.ok());
        assertEquals(Rarity.RARE, ok.rarity());
        assertEquals(4, ok.flasks(), "a Tempered lab fills four flasks at most");
        // Only four of a stack count.
        assertEquals(4, plan(b, WorkshopTier.CRUDE, 1, "water", 1, "lapis", 40).uses().get(1).count());
    }

    @Test
    void essencesSetTheRankAndTheElement() {
        Reagent fire = Reagent.essence("fire", Rarity.FABLED);
        assertEquals("fire", fire.element());
        assertEquals(Rarity.FABLED, fire.rarity());
        Reagent ice = Reagent.essence("ice", Rarity.UNCOMMON);
        BrewPlan p = BrewPlan.of(List.of(new BrewPlan.Input(new Reagent("w", "minecraft:water_bucket", Map.of(), "", null, 0, 0.5, 0.5, 0, Base.WATER), 1),
                new BrewPlan.Input(new Reagent("g", "minecraft:ghast_tear", Map.of("mend", 1.0), "", null, 1, 0.5, 0.5, 0, null), 3),
                new BrewPlan.Input(fire, 2), new BrewPlan.Input(ice, 1)), 2, WorkshopTier.RESONANT);
        assertTrue(p.ok(), p.problem().id());
        assertEquals(Rarity.FABLED, p.rarity());
        assertEquals(List.of("fire", "ice"), p.elements());
        assertTrue(p.resonant(), "two elements call for the altar");
    }

    @Test
    void aManaDraughtRestoresItsShareAndNamesItself() throws Exception {
        BrewPlan p = plan(shipped(), WorkshopTier.CRUDE, 1, "water", 1, "lapis", 3);
        Brew brew = Brewing.preview(p, 1);
        assertEquals(1, brew.effects().size());
        BrewEffect mana = brew.effect("mana");
        assertEquals(Brewing.RESTORE[0] * Quality.FINE.scale(), mana.value(), 1e-9, "full saturation at three lapis");
        assertEquals("Draught of Mana", brew.name());
        assertEquals(Brewing.name(Form.SPLASH, brew.effects()), brew.withForm(Form.SPLASH).name());
    }

    @Test
    void theRankLimitsHowManyEffectsFitAndTheyShareTheBudget() throws Exception {
        ReagentBook b = shipped();
        // Common: one slot, the heaviest wins (ghast tear 1.5 x 3 over lapis 1 x 3).
        Brew common = Brewing.preview(plan(b, WorkshopTier.CRUDE, 1, "water", 1, "ghast_tear", 3, "lapis", 3), 1);
        assertEquals(List.of("mend"), common.effects().stream().map(BrewEffect::aspect).toList());
        // Rare (a carapace): two slots, each at 0.65 of the budget.
        Brew rare = Brewing.preview(plan(b, WorkshopTier.TEMPERED, 1, "water", 1, "mutant_carapace", 2, "ghast_tear", 3), 1);
        assertEquals(2, rare.effects().size());
        double ref = SignatureParts.FACET_REFERENCE.get("shell") * SignatureParts.BUDGET[Rarity.RARE.ordinal()] * 0.65;
        assertEquals(Math.min(SignatureParts.FACET_CAP.get("shell"), ref), rare.effect("shell").value(), 1e-4);
        // Earth favours ward: worth a tenth more led by earth than with no element.
        Map<String, Double> w = Map.of("ward", 3.0);
        double favoured = Brewing.effects(Rarity.RARE, Base.WATER, List.of("earth"), w, 1, false).get(0).value();
        double plain = Brewing.effects(Rarity.RARE, Base.WATER, List.of(), w, 1, false).get(0).value();
        assertEquals(Brewing.FAVOUR_VALUE, favoured / plain, 1e-3);
    }

    @Test
    void aFermentedEyeTurnsFacetsIntoTheirOpposites() throws Exception {
        ReagentBook b = shipped();
        Brew brew = Brewing.preview(plan(b, WorkshopTier.CRUDE, 1, "water", 1, "ghast_tear", 3, "fermented_eye", 1), 1);
        assertNotNull(brew.effect("rot"), brew.effects().toString());
        assertNull(brew.effect("mend"));
        for (Map.Entry<String, String> e : Aspects.OPPOSITE.entrySet()) {
            assertEquals(e.getKey(), Aspects.OPPOSITE.get(e.getValue()), "opposites go both ways");
            // Facets, and the Blight's pair (a fermented eye turns corruption into Blightward).
            assertTrue(Aspects.facet(e.getKey()) || e.getKey().equals(Aspects.CORRUPT) || e.getKey().equals(Aspects.BLIGHTWARD));
        }
    }

    @Test
    void noPotionFacetBeatsTheStrongestRelicOfItsRank() {
        for (Rarity r : Rarity.values()) {
            for (String f : SignatureParts.BLESSING_FACETS) check(r, f);
            for (String f : SignatureParts.AFFLICTION_FACETS) check(r, f);
        }
    }

    private static void check(Rarity r, String facet) {
        // The richest brew possible: one effect, saturated, Perfect, spirit, full potency, favoured.
        Map<String, Double> weights = Map.of(facet, 99.0, Aspects.POTENCY, 99.0);
        String element = "";
        for (Map.Entry<String, Set<String>> e : SignatureParts.FAVOURS.entrySet()) if (e.getValue().contains(facet)) element = e.getKey();
        double best = 0;
        for (Base base : Base.values()) {
            List<BrewEffect> e = Brewing.effects(r, base, element.isEmpty() ? List.of() : List.of(element), weights, Quality.PERFECT.scale(), false);
            best = Math.max(best, e.get(0).value());
        }
        double relic = 0;
        double rate = 0;
        for (double v : SignatureParts.TRIGGER_RATE.values()) rate = Math.max(rate, v);
        for (String scaling : SignatureParts.SCALINGS) {
            for (int n = SignatureParts.MIN_STACKS[r.ordinal()]; n <= SignatureParts.MAX_STACKS[r.ordinal()]; n++) {
                relic = Math.max(relic, SignatureParts.FACET_REFERENCE.get(facet) * SignatureParts.BUDGET[r.ordinal()] * rate
                        / SignatureParts.scalingWeight(scaling, n));
            }
        }
        relic = Math.min(relic, SignatureParts.FACET_CAP.get(facet));
        assertTrue(best <= relic + 1e-9, facet + " at " + r + ": potion " + best + " > relic " + relic);
    }

    @Test
    void everyStageScoredPerfectIsAPerfectBrewAndTheAltarOnlyForTwoElements() throws Exception {
        BrewPlan p = plan(shipped(), WorkshopTier.TEMPERED, 3, "water", 1, "golden_apple", 1, "blaze_powder", 2, "prismarine_shard", 2);
        assertEquals(2, p.elements().size());
        BrewState s = BrewState.of(p, WorkshopTier.TEMPERED, 7);
        List<AlchemyStage> order = new ArrayList<>();
        while (!s.finished()) {
            AlchemyStage st = s.next();
            order.add(st);
            s.scores.put(st, 1.0);
        }
        assertEquals(List.of(AlchemyStage.GRIND, AlchemyStage.STEEP, AlchemyStage.RESONANCE, AlchemyStage.DISTIL, AlchemyStage.SEAL), order);
        Brewing.Outcome o = Brewing.grade(s);
        assertEquals(Quality.PERFECT, o.quality());
        assertEquals(Rarity.RARE, o.rarity(), "a Perfect Uncommon brew is promoted");
        s.retried.add(AlchemyStage.STEEP);
        assertEquals(Rarity.RARE, Brewing.grade(s).rarity(), "a retried stage still promotes below Fabled (rf487)");
        s.rarity = Rarity.RARE;
        s.tier = WorkshopTier.RESONANT;
        assertEquals(Rarity.RARE, Brewing.grade(s).rarity(), "but never into Fabled");
        s.retried.clear();
        assertEquals(Rarity.FABLED, Brewing.grade(s).rarity(), "as an unretried Perfect Rare would");
        s.rarity = Rarity.UNCOMMON;
        s.tier = WorkshopTier.TEMPERED;
        s.retried.clear();
        Brew brew = Brewing.finish(s);
        assertEquals(15, brew.keepDays());
        assertEquals(3, Brewing.flasks(s));

        BrewState one = BrewState.of(plan(shipped(), WorkshopTier.CRUDE, 3, "water", 1, "lapis", 3), WorkshopTier.CRUDE, 7);
        one.scores.put(AlchemyStage.GRIND, 0.3);
        one.scores.put(AlchemyStage.STEEP, 0.9);
        assertEquals(AlchemyStage.DISTIL, one.next(), "one element skips the altar");
        assertEquals(2, Brewing.flasks(one), "a poor grind loses a flask");
        one.skipped = true;
        assertEquals(Quality.PLAIN, Brewing.grade(one).quality());
    }

    @Test
    void clarityAndQualitySetToxicityWithinBounds() throws Exception {
        BrewPlan p = plan(shipped(), WorkshopTier.CRUDE, 1, "water", 1, "rotten_flesh", 4);
        List<BrewEffect> e = Brewing.effects(p.rarity(), p.base(), p.elements(), p.weights(), 1, false);
        double clear = Brewing.toxicity(p.rarity(), p.base(), p.rawToxicity(), e, 1, Quality.FINE);
        double murky = Brewing.toxicity(p.rarity(), p.base(), p.rawToxicity(), e, 0, Quality.FINE);
        double flawed = Brewing.toxicity(p.rarity(), p.base(), p.rawToxicity(), e, 0, Quality.FLAWED);
        assertTrue(clear < murky && murky < flawed, clear + " " + murky + " " + flawed);
        assertTrue(flawed <= Brewing.MAX_TOXICITY && clear >= Brewing.MIN_TOXICITY);
    }

    @Test
    void aScorchedGrindSoursTheBrew() throws Exception {
        BrewState s = BrewState.of(plan(shipped(), WorkshopTier.CRUDE, 1, "water", 1, "ghast_tear", 3), WorkshopTier.CRUDE, 1);
        s.scorched = true;
        for (AlchemyStage st : List.of(AlchemyStage.GRIND, AlchemyStage.STEEP, AlchemyStage.DISTIL, AlchemyStage.SEAL)) s.scores.put(st, 0.8);
        Brew brew = Brewing.finish(s);
        assertNotNull(brew.effect("sour"));
        assertEquals("Draught of Mending", brew.name(), "the drawback isn't the name");
    }

    @Test
    void brewFacetsBecomeSignaturesForTheStackDisplay() throws Exception {
        ReagentBook b = shipped();
        Brew brew = Brewing.preview(plan(b, WorkshopTier.TEMPERED, 1, "water", 1, "mutant_carapace", 1, "rotten_flesh", 4), 1);
        Signature bless = Brewing.signature(brew, Signature.Side.BLESSING, 1, 600);
        Signature curse = Brewing.signature(brew, Signature.Side.AFFLICTION, 1, 600);
        assertNotNull(bless);
        assertNotNull(curse);
        assertEquals(1, bless.maxStacks());
        assertEquals(bless.facets().get(0).atFull(), bless.value(bless.facets().get(0).kind(), 1), 1e-9, "a draught is full at once");
        Signature oil = Brewing.signature(brew.withForm(Form.OIL), Signature.Side.AFFLICTION, 1, Brewing.OIL_STACK_TICKS);
        assertEquals(Brewing.OIL_STACKS, oil.maxStacks());
        assertEquals("blow", oil.trigger());
        assertNull(Brewing.signature(Brewing.preview(plan(b, WorkshopTier.CRUDE, 1, "water", 1, "lapis", 3), 1),
                Signature.Side.BLESSING, 1, 600));
    }

    @Test
    void toxicityKeepsAsEffectTimeAndBrewsFadeAfterTheirKeep() {
        assertEquals(30.0, Toxicity.fromTicks(Toxicity.toTicks(30)), 1e-9);
        assertFalse(Toxicity.poisoned(Toxicity.CAP));
        assertTrue(Toxicity.poisoned(Toxicity.CAP + 1));
        assertEquals(0, Toxicity.extraDrainPerSecond(0));
        assertTrue(Toxicity.extraDrainPerSecond(20) > 0);
        Brew b = new Brew(1, "x", Rarity.COMMON, Quality.FINE, Form.DRAUGHT, Base.WATER, List.of(), List.of(), 5, 4, "", "");
        assertEquals(1, b.freshness(4));
        assertEquals(0.9, b.freshness(5), 1e-9);
        assertEquals(0.5, b.freshness(100));
    }

    @Test
    void sampleBrewsCoverEveryFormAndKind() {
        Set<Form> forms = new HashSet<>();
        Set<Aspects.Kind> kinds = new HashSet<>();
        for (Brew b : com.jams.relicforge.core.alchemy.SampleBrews.all()) {
            assertFalse(b.effects().isEmpty(), b.name());
            assertTrue(b.toxicity() >= Brewing.MIN_TOXICITY && b.toxicity() <= Brewing.MAX_TOXICITY, b.name());
            assertTrue(b.name().startsWith(b.form().title + " of "), b.name());
            forms.add(b.form());
            for (BrewEffect e : b.effects()) kinds.add(e.kind());
        }
        assertEquals(Set.of(Form.values()), forms);
        for (Aspects.Kind k : Aspects.Kind.values()) if (k != Aspects.Kind.SPECIAL) assertTrue(kinds.contains(k), "no sample " + k);
    }
}
