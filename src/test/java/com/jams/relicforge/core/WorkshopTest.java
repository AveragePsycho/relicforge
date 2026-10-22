package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.core.workshop.ResonanceGame;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.Volatility;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.WorkshopTier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.jams.relicforge.core.TestRelics.relic;
import static org.junit.jupiter.api.Assertions.*;

/** The forge workshop (depth pass, step 4): tiers, stages, the five minigames, grading, and forging outcomes. */
class WorkshopTest {
    private static final ArtifactPool ARTIFACTS = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(ARTIFACTS);
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);
    private final Fusion fusion = new Fusion(pool);

    @Test
    void tiersCapRarityAndWidenWindows() {
        assertEquals(Rarity.UNCOMMON, WorkshopTier.CRUDE.cap(Rarity.MYTHIC));
        assertEquals(Rarity.FABLED, WorkshopTier.TEMPERED.cap(Rarity.MYTHIC));
        assertEquals(Rarity.MYTHIC, WorkshopTier.RESONANT.cap(Rarity.MYTHIC));
        assertEquals(WorkshopTier.TEMPERED, WorkshopTier.forRarity(Rarity.RARE));
        assertTrue(WorkshopTier.RESONANT.window > WorkshopTier.TEMPERED.window && WorkshopTier.TEMPERED.window > WorkshopTier.CRUDE.window);
    }

    @Test
    void stagesRunInOrderAndResonanceNeedsTwoElements() {
        WorkState w = new WorkState();
        w.elements = List.of("fire");
        assertEquals(Stage.HEAT, w.next());
        w.scores.put(Stage.HEAT, 1.0);
        w.scores.put(Stage.SHAPE, 1.0);
        assertEquals(Stage.INSCRIBE, w.next(), "one element: nothing to align");
        w.elements = List.of("fire", "ice");
        assertEquals(Stage.RESONANCE, w.next());
        w.scores.put(Stage.RESONANCE, 1.0);
        w.scores.put(Stage.INSCRIBE, 1.0);
        assertEquals(Stage.QUENCH, w.next());
        w.scores.put(Stage.QUENCH, 1.0);
        assertTrue(w.finished());
        assertTrue(Stage.SHAPE.needsHeat() && Stage.QUENCH.needsHeat() && !Stage.INSCRIBE.needsHeat());
    }

    /** Pumps whenever the fire is below the band's middle, at most every {@code gap} ticks. */
    private static HeatGame playHeat(double volatility, double window, int gap, boolean steer) {
        HeatGame g = new HeatGame(volatility, window, 42);
        int last = -100;
        for (int t = 0; !g.done(); t++) {
            boolean want = steer ? g.temperature() < g.centre() : true;
            if (want && t - last >= gap) {
                g.pump();
                last = t;
            }
            g.tick();
        }
        return g;
    }

    @Test
    void theFurnaceRewardsHoldingTheBand() {
        HeatGame good = playHeat(0.3, 1.0, 4, true);
        assertFalse(good.disaster());
        assertTrue(good.purity() > 0.7, "a steady hand follows the band: " + good.purity());
        HeatGame lazy = new HeatGame(0.3, 1.0, 42);
        for (int t = 0; !lazy.done(); t++) {
            // A rhythm tuned to the band's middle, ignoring where the band has wandered to.
            if (t % 9 == 0) lazy.pump();
            lazy.tick();
        }
        assertTrue(lazy.purity() < good.purity() - 0.2, "the band wanders, so a fixed rhythm loses it: " + lazy.purity());
        HeatGame drifting = new HeatGame(0.3, 1.0, 9);
        double lo = 9, hi = -9;
        for (int t = 0; t < HeatGame.DURATION; t++) {
            lo = Math.min(lo, drifting.centreAt(t));
            hi = Math.max(hi, drifting.centreAt(t));
        }
        assertTrue(hi - lo > 0.15, "the band moves: " + (hi - lo));
        assertTrue(hi + drifting.half < HeatGame.MELT, "it never asks for a melt");
        HeatGame idle = new HeatGame(0.3, 1.0, 42);
        while (!idle.done()) idle.tick();
        assertEquals(0, idle.purity(), 1e-9, "an unpumped fire never reaches the band");
        HeatGame spam = playHeat(0.3, 1.0, 2, false);
        assertTrue(spam.disaster(), "ten pumps a second melts the work");
        HeatGame volatileFire = new HeatGame(Volatility.of("lightning"), 1.0, 1);
        HeatGame steady = new HeatGame(Volatility.of("earth"), 1.0, 1);
        assertTrue(volatileFire.half < steady.half);
        HeatGame wide = new HeatGame(0.3, WorkshopTier.RESONANT.window, 1);
        HeatGame narrow = new HeatGame(0.3, WorkshopTier.CRUDE.window, 1);
        assertTrue(wide.half > narrow.half);
    }

    @Test
    void theAnvilRewardsStrikesOnTheMark() {
        AnvilGame perfect = new AnvilGame(1.0, 7);
        while (!perfect.done()) {
            double best = Double.MAX_VALUE;
            // Step until the marker sits on the mark, then strike.
            for (int i = 0; i < 4000 && !perfect.done(); i++) {
                double err = Math.abs(perfect.marker() - perfect.mark());
                if (err < 0.01) break;
                perfect.advance(0.05);
                best = Math.min(best, err);
            }
            perfect.strike(perfect.heavy());
        }
        assertTrue(perfect.form() > 0.97, "on the mark every time, with the right hammer: " + perfect.form());

        AnvilGame absent = new AnvilGame(1.0, 7);
        for (int i = 0; i < 100000 && !absent.done(); i++) absent.advance(1);
        assertTrue(absent.done());
        assertEquals(0, absent.form(), 1e-9);

        AnvilGame early = new AnvilGame(1.0, 7);
        while (!early.done()) {
            // Strike as far from the mark as the bar allows.
            for (int i = 0; i < 4000; i++) {
                if (Math.abs(early.marker() - early.mark()) > 0.4) break;
                early.advance(0.05);
            }
            early.strike();
        }
        assertEquals(0, early.form(), 1e-9);
    }

    @Test
    void theAltarRewardsAlignmentAndClashesCanCollapseIt() {
        SynergyTable t = new SynergyTable().set("fire", "ice", -3).set("fire", "earth", 2);
        ResonanceGame aligned = new ResonanceGame(List.of("fire", "earth"), t, 1.0, 3);
        // Coupled rings drag each other, so lining them up takes a few passes.
        for (int pass = 0; pass < 12; pass++) for (int i = 0; i < aligned.rings(); i++) aligned.turn(i, -aligned.angle(i));
        for (int k = 0; k < 40; k++) aligned.tick();
        aligned.seal();
        assertFalse(aligned.collapsed());
        assertTrue(aligned.stability() > 0.95);
        assertEquals(1, aligned.synergies());

        ResonanceGame calm = new ResonanceGame(List.of("fire", "earth"), t, 1.0, 3);
        while (!calm.done()) calm.tick();
        assertFalse(calm.collapsed(), "no clash, no strain");

        ResonanceGame clash = new ResonanceGame(List.of("fire", "ice"), t, 1.0, 3);
        while (!clash.done()) clash.tick();
        assertTrue(clash.collapsed(), "clashing rings left out of line tear the altar apart");

        ResonanceGame held = new ResonanceGame(List.of("fire", "ice"), t, 1.0, 3);
        while (!held.done()) {
            for (int i = 0; i < held.rings(); i++) held.turn(i, -held.angle(i));
            held.tick();
        }
        assertFalse(held.collapsed(), "held in line, the clash is survivable");
        assertTrue(held.stability() > 0.9);
    }

    @Test
    void quenchingTradesHardnessForBrittleness() {
        // Held under throughout: as hard as it gets, and strained brittle.
        QuenchGame hold = held(Medium.WATER, 0.9);
        assertEquals(1, hold.speed(), 1e-9);
        assertTrue(hold.brittleness() > 0.3, "a held plunge strains it: " + hold.brittleness());
        assertTrue(hold.score() < 0.3);

        // Pulsed at the line: nearly as hard, sound, and a top score.
        QuenchGame pulse = pulsed(Medium.WATER, 0.9);
        assertTrue(pulse.hardness() > 0.9 && pulse.hardness() <= hold.hardness(), "pulsed hardness " + pulse.hardness());
        assertTrue(pulse.brittleness() < 0.1);
        assertTrue(pulse.score() > 0.9);
        assertTrue(pulse.toggles().size() > 6, "it takes several dips");

        // Left in the air it falls in on its own, late and soft.
        QuenchGame air = new QuenchGame(Medium.WATER, 0.9, 1.0);
        while (!air.done()) air.tick();
        assertTrue(air.ticks() > QuenchGame.MAX_TICKS);
        assertTrue(air.hardness() < pulse.hardness() && air.score() < 0.1);

        // Oil forgives a held plunge but sets softer; essence strains soonest.
        assertTrue(held(Medium.OIL, 0.9).brittleness() < hold.brittleness());
        assertTrue(pulsed(Medium.OIL, 0.9).hardness() < pulse.hardness(), "oil is less hard");
        assertTrue(held(Medium.ESSENCE, 0.9).brittleness() > hold.brittleness());

        // The server's replay of the dips lands exactly where the client did.
        QuenchGame replay = QuenchGame.replay(Medium.WATER, 0.9, 1.0, pulse.toggles());
        assertEquals(pulse.ticks(), replay.ticks());
        assertEquals(pulse.hardness(), replay.hardness(), 0);
        assertEquals(pulse.brittleness(), replay.brittleness(), 0);
        assertEquals(pulse.score(), replay.score(), 0);
        assertTrue(replay.score(QuenchGame.window(2)) >= replay.score(), "a wider window never scores lower");
    }

    private static QuenchGame held(Medium m, double heat) {
        QuenchGame g = new QuenchGame(m, heat, 1.0);
        g.dip(true);
        while (!g.done()) g.tick();
        return g;
    }

    /** A smith who lifts at the line and dips again once the gap eases. */
    private static QuenchGame pulsed(Medium m, double heat) {
        QuenchGame g = new QuenchGame(m, heat, 1.0);
        while (!g.done()) {
            g.dip(g.dipped() ? g.gap() < g.line() : g.gap() < g.line() * QuenchGame.EASE);
            g.tick();
        }
        return g;
    }

    private static WorkState scored(double s, Rarity r, WorkshopTier tier) {
        WorkState w = new WorkState();
        w.rarity = r;
        w.tier = tier;
        w.elements = List.of("fire", "earth");
        for (Stage st : Stage.values()) w.scores.put(st, s);
        w.hardness = 0.7;
        return w;
    }

    @Test
    void gradingFollowsTheStageScores() {
        assertEquals(Quality.PERFECT, Grading.grade(scored(1, Rarity.RARE, WorkshopTier.TEMPERED)).quality());
        WorkState relic = scored(1, Rarity.RARE, WorkshopTier.TEMPERED);
        relic.kind = JobKind.FUSION;
        assertEquals(Rarity.FABLED, Grading.grade(relic).rarity(), "Perfect promotes");
        assertEquals(Rarity.RARE, Grading.grade(scored(1, Rarity.UNCOMMON, WorkshopTier.TEMPERED)).rarity(), "an artifact too");
        assertEquals(Rarity.RARE, Grading.grade(scored(1, Rarity.RARE, WorkshopTier.TEMPERED)).rarity(),
                "but never into Fabled (rf325: only Lattice Ingots make one)");
        assertEquals(Rarity.UNCOMMON, Grading.grade(scored(1, Rarity.UNCOMMON, WorkshopTier.CRUDE)).rarity(), "not past the tier");
        assertEquals(Quality.MASTERWORK, Grading.grade(scored(0.85, Rarity.RARE, WorkshopTier.TEMPERED)).quality());
        assertEquals(Quality.FINE, Grading.grade(scored(0.7, Rarity.RARE, WorkshopTier.TEMPERED)).quality());
        assertEquals(Quality.PLAIN, Grading.grade(scored(0.5, Rarity.RARE, WorkshopTier.TEMPERED)).quality());
        Grading.Outcome bad = Grading.grade(scored(0.2, Rarity.RARE, WorkshopTier.TEMPERED));
        assertEquals(Quality.FLAWED, bad.quality());
        assertEquals(1, bad.flaws());

        WorkState partial = scored(0.9, Rarity.FABLED, WorkshopTier.RESONANT);
        partial.scores.put(Stage.RESONANCE, 0.3);
        assertEquals(Rarity.RARE, Grading.grade(partial).rarity(), "a barely stable Fabled forms partially");

        WorkState brittle = scored(0.7, Rarity.RARE, WorkshopTier.TEMPERED);
        brittle.brittleness = 0.9;
        assertEquals(2, Grading.grade(brittle).flaws());

        WorkState skipped = scored(0, Rarity.RARE, WorkshopTier.TEMPERED);
        skipped.skipped = true;
        Grading.Outcome plain = Grading.grade(skipped);
        assertEquals(Quality.PLAIN, plain.quality());
        assertEquals(Rarity.RARE, plain.rarity());
        assertEquals(0, plain.flaws());

        assertTrue(Grading.potency(1.0, Grading.grade(scored(1, Rarity.RARE, WorkshopTier.TEMPERED)))
                > Grading.potency(1.0, Grading.grade(scored(0.5, Rarity.RARE, WorkshopTier.TEMPERED))));
        assertTrue(Grading.xp(Rarity.MYTHIC, Quality.PERFECT) > Grading.xp(Rarity.COMMON, Quality.FLAWED));
        assertEquals(2, Grading.shatterShards(5));
        assertTrue(JobKind.FUSION.relic() && !JobKind.ARTIFACT.relic());
    }

    @Test
    void aRetriedWorkNeverRisesIntoFabled() {
        // rf486: a Phoenix Cinder buys a better work at its own rank, never a sure Fabled or Mythic.
        WorkState relic = scored(1, Rarity.RARE, WorkshopTier.TEMPERED);
        relic.kind = JobKind.FUSION;
        relic.retried.add(Stage.SHAPE);
        assertEquals(Rarity.RARE, Grading.grade(relic).rarity());
        assertEquals(Quality.PERFECT, Grading.grade(relic).quality());
        WorkState fabled = scored(1, Rarity.FABLED, WorkshopTier.RESONANT);
        fabled.kind = JobKind.FUSION;
        fabled.retried.add(Stage.QUENCH);
        assertEquals(Rarity.FABLED, Grading.grade(fabled).rarity(), "nor Fabled into Mythic");
        WorkState low = scored(1, Rarity.UNCOMMON, WorkshopTier.TEMPERED);
        low.retried.add(Stage.HEAT);
        assertEquals(Rarity.RARE, Grading.grade(low).rarity(), "below Fabled a Perfect still promotes");
    }

    @Test
    void reheatingCostsALittlePurity() {
        WorkState w = new WorkState();
        w.scores.put(Stage.HEAT, 1.0);
        w.reheat();
        assertEquals(0.95, w.score(Stage.HEAT), 1e-9);
        assertEquals(1, w.reheats);
    }

    private ArtifactGenome rare(long seed) {
        return GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.BLADE).material("iron").quality(Quality.FINE)).orElseThrow();
    }

    @Test
    void theInscriptionTableOffersFittingChoices() {
        for (long seed = 1; seed < 40; seed++) {
            ArtifactGenome g = rare(seed);
            for (int slot = 0; slot < g.affixes().size(); slot++) {
                List<ArtifactGenome.Affix> c = GEN.choices(g, slot, 3);
                assertEquals(g.affixes().get(slot), c.get(0), "the rolled affix comes first");
                assertEquals(c.size(), new HashSet<>(c.stream().map(ArtifactGenome.Affix::id).toList()).size());
                for (int k = 1; k < c.size(); k++) {
                    String id = c.get(k).id();
                    ArtifactAffix a = ARTIFACTS.affixes().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
                    assertTrue(a.fits(g.kind(), g.rarity()) && !a.flaw());
                    assertTrue(g.affixes().stream().noneMatch(x -> x.id().equals(id)));
                }
                assertEquals(c, GEN.choices(g, slot, 3), "the same offer every time");
            }
        }
        ArtifactGenome g = rare(5);
        String alt = GEN.choices(g, 0, 3).get(1).id();
        ArtifactGenome picked = GEN.forge(g, List.of(alt), List.of(), 0);
        assertEquals(alt, picked.affixes().get(0).id());
        assertEquals(g.affixes().size(), picked.affixes().size());
    }

    @Test
    void forgingAddsFlawsAndInscriptionMovesRolls() {
        ArtifactGenome g = rare(11);
        ArtifactGenome flawed = GEN.forge(g, List.of(), List.of(), 2);
        assertEquals(g.affixes().size() + 2, flawed.affixes().size());
        long flaws = flawed.affixes().stream().filter(a -> a.id().startsWith(ArtifactAffix.FLAW_PREFIX)).count();
        assertEquals(2, flaws);
        for (long seed = 1; seed < 400; seed++) {
            ArtifactGenome d = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.MYTHIC, ArtifactGenerator.Source.BEARER)).orElseThrow();
            assertTrue(d.affixes().stream().noneMatch(a -> a.id().startsWith(ArtifactAffix.FLAW_PREFIX)), "flaws never roll");
        }
        for (double r = 0; r <= 1; r += 0.1) {
            assertTrue(ArtifactGenerator.inscribe(r, 1) >= r - 1e-9);
            assertTrue(ArtifactGenerator.inscribe(r, 0) <= r + 1e-9);
            assertTrue(ArtifactGenerator.inscribe(r, 1) >= ArtifactGenerator.inscribe(r, 0.5));
        }
        ArtifactGenome strong = GEN.forge(g, List.of(), List.of(1.0), 0);
        for (int i = 0; i < g.affixes().size(); i++)
            for (int k = 0; k < g.affixes().get(i).rolls().size(); k++)
                assertTrue(strong.affixes().get(i).rolls().get(k) >= g.affixes().get(i).rolls().get(k));
        ArtifactGenome essence = GEN.generate(3, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.BLADE).material("iron").element("ice")).orElseThrow();
        assertEquals("ice", essence.element(), "the essence infuses an element into any material");
    }

    @Test
    void fusionOptionsSetRarityAndLeanTheDelivery() {
        List<RelicGenome> in = List.of(relic(Rarity.RARE, 1), relic(Rarity.RARE, 2));
        assertEquals(fusion.fuse(in, 77), fusion.fuse(in, 77, Fusion.Options.NONE), "no options, no change");
        assertEquals(Rarity.MYTHIC, fusion.fuse(in, 77, new Fusion.Options(Rarity.MYTHIC, "")).rarity());
        // Two inputs with different delivery families: leaning picks the leaned one far more often.
        int leaned = 0, plain = 0, tries = 0;
        for (long s = 1; s < 4000 && tries < 60; s++) {
            RelicGenome a = relic(Rarity.UNCOMMON, s), b = relic(Rarity.UNCOMMON, s + 10000);
            if (!a.hasDelivery() || !b.hasDelivery()) continue;
            Set<String> pa = provides(a), pb = provides(b);
            if (!pa.contains("projectile") || pb.contains("projectile")) continue;
            tries++;
            for (long salt = 0; salt < 6; salt++) {
                if (provides(fusion.fuse(List.of(a, b), salt, new Fusion.Options(null, "projectile"))).contains("projectile")) leaned++;
                if (provides(fusion.fuse(List.of(a, b), salt)).contains("projectile")) plain++;
            }
        }
        assertTrue(tries >= 10, "found pairs: " + tries);
        assertTrue(leaned > plain * 1.3, "leaned " + leaned + " vs " + plain);
    }

    @Test
    void shardVariantsKeepThePlainResult() {
        List<RelicGenerator.Shard> shards = new ArrayList<>();
        for (int i = 0; i < 10; i++) shards.add(new RelicGenerator.Shard(Seeds.mix(i), Rarity.UNCOMMON, Set.of()));
        assertEquals(generator.fromShards(shards), generator.fromShards(shards, null, 0));
        assertNotEquals(generator.fromShards(shards).seed(), generator.fromShards(shards, null, 1).seed());
        assertEquals(Rarity.RARE, generator.fromShards(shards, Rarity.RARE, 0).rarity());
        RelicGenome g = generator.fromShards(shards);
        assertEquals(1.2, g.withPotency(1.2).potency(), 1e-9);
        assertEquals(g.delivery(), g.withPotency(1.2).delivery());
    }

    private Set<String> provides(RelicGenome g) {
        Optional<com.jams.relicforge.core.axis.AxisEntry> d = pool.get(AxisType.DELIVERY, g.delivery());
        return d.map(e -> Set.copyOf(e.provides())).orElse(Set.of());
    }

}
