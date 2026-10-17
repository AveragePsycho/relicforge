package com.jams.relicforge.core;

import com.jams.relicforge.core.archivist.writing.ArtifactWriting;
import com.jams.relicforge.core.archivist.writing.RelicWriting;
import com.jams.relicforge.core.archivist.writing.WritingDraft;
import com.jams.relicforge.core.archivist.writing.WritingSheet;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Roles;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Archivist's rewards: Original Ink writes a relic, Vellum an artifact, every choice inside the roll rules. */
class ArchivistWritingTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicWriting relics = new RelicWriting(pool);
    private final ArtifactPool artifactPool = DefaultArtifactPool.create();
    private final ArtifactWriting artifacts = new ArtifactWriting(artifactPool);

    /** Fills a draft line by line, as a player clicking at random would, until it can be written. */
    private WritingDraft randomRelic(Rarity rarity, long seed) {
        SeededRandom rng = new SeededRandom(seed);
        WritingDraft d = WritingDraft.blank(WritingDraft.Kind.RELIC, seed).with(RelicWriting.RANK, rarity.id());
        for (int step = 0; step < 200; step++) {
            WritingSheet s = relics.resolve(d);
            d = s.draft();
            WritingSheet.Line next = null;
            for (WritingSheet.Line l : s.lines()) {
                if (l.form() != WritingSheet.Form.CHOICE || l.filled() || l.options().isEmpty()) continue;
                if (l.required() || rng.chance(0.5)) {
                    next = l;
                    break;
                }
            }
            if (next == null) break;
            d = d.with(next.id(), rng.pick(next.options()));
        }
        if (rng.chance(0.5)) d = d.with(RelicWriting.POTENCY, rng.nextDouble(0.5, 1.5));
        d = d.with(RelicWriting.SIGNATURE, String.valueOf(rng.nextInt(RelicWriting.SIGNATURES)));
        return relics.resolve(d).draft();
    }

    @Test
    void randomWritingsAlwaysWriteCoherentRelicsWithinTheRules() {
        int mythics = 0, passives = 0, reactives = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 1; seed <= 300; seed++) {
                WritingDraft d = randomRelic(r, seed * 104729 + r.ordinal());
                WritingSheet s = relics.resolve(d);
                assertTrue(s.complete(), "not finished: " + d);
                Optional<RelicGenome> written = relics.write(d);
                assertTrue(written.isPresent(), "refused: " + d);
                RelicGenome g = written.get();
                assertNull(CoreTestSupport.firstIncoherence(pool, g), g.toString());
                assertEquals(r, g.rarity());
                assertEquals(1, g.level());
                assertTrue(g.potency() >= RelicWriting.LOW_POTENCY && g.potency() <= RelicWriting.TOP_POTENCY, "potency " + g.potency());
                assertTrue(g.payloads().size() <= r.payloadSlots && g.modifiers().size() <= r.modifierSlots && g.elements().size() <= r.elementSlots);
                assertEquals(2, g.dormant().size());
                if (g.isReactive()) {
                    reactives++;
                    for (String t : pool.require(AxisType.DELIVERY, g.delivery()).provides()) assertFalse(Roles.REACTIVE_EXCLUDES.contains(t), g.toString());
                }
                if (g.isPassive()) {
                    passives++;
                    assertFalse(g.boon().isEmpty());
                }
                if (r == Rarity.MYTHIC) {
                    mythics++;
                    assertTrue(g.rank().hasCalamity(), "a Mythic always carries a calamity");
                } else {
                    assertFalse(g.rank().hasCalamity());
                }
                if (!r.atLeast(Rarity.FABLED)) assertFalse(g.rank().hasBargain());
                if (!g.isActive() && !g.isReactive()) assertTrue(g.payloads().isEmpty() && g.delivery().isEmpty());
                // Writing the same draft twice writes the same relic.
                assertEquals(g, relics.write(d).orElseThrow());
            }
        }
        assertTrue(mythics > 0 && passives > 0 && reactives > 0);
    }

    /** A rolled relic's choices, written down as a draft. */
    private WritingDraft draftOf(RelicGenome g) {
        WritingDraft d = WritingDraft.blank(WritingDraft.Kind.RELIC, g.seed()).with(RelicWriting.RANK, g.rarity().id());
        for (int i = 0; i < g.roles().size(); i++) d = d.with(RelicWriting.ROLE + ":" + i, g.roles().get(i));
        d = d.with(RelicWriting.DELIVERY, g.delivery()).with(RelicWriting.FORM, g.form()).with(RelicWriting.TRIGGER, g.trigger())
                .with(RelicWriting.BOON, g.boon());
        for (int i = 0; i < g.payloads().size(); i++) d = d.with(RelicWriting.PAYLOAD + ":" + i, g.payloads().get(i));
        for (int i = 0; i < g.motifs().size(); i++) d = d.with(RelicWriting.MOTIF + ":" + i, g.motifs().get(i));
        for (int i = 0; i < g.modifiers().size(); i++) d = d.with(RelicWriting.MODIFIER + ":" + i, g.modifiers().get(i));
        for (int i = 0; i < g.elements().size(); i++) d = d.with(RelicWriting.ELEMENT + ":" + i, g.elements().get(i));
        for (int i = 0; i < g.dormant().size(); i++) {
            Mutation m = g.dormant().get(i);
            d = d.with(RelicWriting.SHIFT + ":" + i, m.kind() == Mutation.Kind.ADD_ENTRY ? m.axis().id() + ":" + m.entryId() : m.kind().id());
        }
        if (g.rank().hasCalamity()) d = d.with(RelicWriting.CALAMITY, g.rank().calamity().kind());
        if (g.rank().hasBargain()) d = d.with(RelicWriting.BARGAIN, g.rank().bargain());
        return d.with(RelicWriting.POTENCY, g.potency());
    }

    @Test
    void everyRelicTheGeneratorRollsCanBeWrittenExactly() {
        RelicGenerator gen = new RelicGenerator(pool);
        int checked = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 600; seed++) {
                RelicGenome g = gen.generate(r, seed * 7919 + r.ordinal(), Set.of());
                WritingDraft d = draftOf(g);
                WritingSheet s = relics.resolve(d);
                assertEquals(d.values().keySet(), s.draft().values().keySet().stream().filter(d.values()::containsKey)
                        .collect(java.util.stream.Collectors.toSet()), "the rules dropped a rolled choice: " + g);
                assertTrue(s.complete(), "a rolled relic leaves a line empty: " + g + "\n" + s.lines());
                RelicGenome w = relics.write(s.draft()).orElseThrow();
                assertEquals(g.roles(), w.roles());
                assertEquals(g.delivery(), w.delivery());
                assertEquals(g.form(), w.form());
                assertEquals(g.payloads(), w.payloads());
                assertEquals(g.motifs(), w.motifs());
                assertEquals(g.modifiers(), w.modifiers());
                assertEquals(g.elements(), w.elements());
                assertEquals(g.dormant(), w.dormant());
                assertEquals(g.rank().calamity(), w.rank().calamity(), "a written calamity composes on the rolled one's fork");
                assertEquals(g.signature(), w.signature(), "signature 0 is the one the seed rolls");
                checked++;
            }
        }
        assertEquals(3000, checked);
    }

    @Test
    void aDraftWithAnythingOutsideTheRulesIsRefused() {
        WritingDraft good = randomRelic(Rarity.RARE, 77);
        assertTrue(relics.write(good).isPresent());
        assertTrue(relics.write(good.with(RelicWriting.PAYLOAD + ":0", "no_such_payload")).isEmpty());
        assertTrue(relics.write(good.with(RelicWriting.POTENCY, "1.400")).isEmpty(), "past the top of the range");
        assertTrue(relics.write(good.with(RelicWriting.CALAMITY, "starfall")).isEmpty(), "a calamity below Mythic");
        assertTrue(relics.write(good.with(RelicWriting.PAYLOAD + ":0", "")).isEmpty(), "an empty slot the generator would fill");
        // A Common relic has no motif slots: one written in anyway is dropped, so the draft is refused.
        WritingDraft common = randomRelic(Rarity.COMMON, 78);
        assertTrue(relics.write(common.with(RelicWriting.MOTIF + ":0", pool.entries(AxisType.MOTIF).get(0).id())).isEmpty());
        // A name is the writer's own, cut to length.
        RelicGenome named = relics.write(good.with(RelicWriting.NAME, "  The Last Word ")).orElseThrow();
        assertEquals("The Last Word", named.name());
    }

    @Test
    void changingAnEarlierChoiceDropsLaterOnesThatNoLongerFit() {
        // A conjured active relic carries a form; written reactive instead, it can't keep a conjured delivery or its form.
        WritingDraft d = WritingDraft.blank(WritingDraft.Kind.RELIC, 5).with(RelicWriting.RANK, "rare").with(RelicWriting.ROLE + ":0", "active");
        WritingSheet s = relics.resolve(d);
        String conjured = null;
        for (String id : s.line(RelicWriting.DELIVERY).options()) {
            if (pool.require(AxisType.DELIVERY, id).provides().contains("conjured")) conjured = id;
        }
        if (conjured == null) return;
        d = relics.resolve(d.with(RelicWriting.DELIVERY, conjured)).draft();
        String form = relics.resolve(d).line(RelicWriting.FORM).options().get(0);
        d = relics.resolve(d.with(RelicWriting.FORM, form)).draft();
        assertEquals(form, d.get(RelicWriting.FORM));
        WritingDraft reactive = relics.resolve(d.with(RelicWriting.ROLE + ":0", "reactive")).draft();
        assertEquals("", reactive.get(RelicWriting.DELIVERY));
        assertEquals("", reactive.get(RelicWriting.FORM));
    }

    // --- Vellum ---------------------------------------------------------------------------------------------------------

    @Test
    void randomArtifactWritingsWriteValidPiecesAtTheTopOfTheirRanges() {
        int written = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 1; seed <= 200; seed++) {
                SeededRandom rng = new SeededRandom(seed * 31 + r.ordinal());
                WritingDraft d = WritingDraft.blank(WritingDraft.Kind.ARTIFACT, seed).with(ArtifactWriting.RANK, r.id());
                for (int step = 0; step < 100; step++) {
                    WritingSheet s = artifacts.resolve(d);
                    d = s.draft();
                    WritingSheet.Line next = null;
                    for (WritingSheet.Line l : s.lines()) {
                        if (l.form() == WritingSheet.Form.CHOICE && !l.filled() && l.required() && !l.options().isEmpty()) {
                            next = l;
                            break;
                        }
                    }
                    if (next == null) break;
                    d = d.with(next.id(), rng.pick(next.options()));
                }
                d = artifacts.resolve(d).draft();
                ArtifactGenome g = artifacts.write(d).orElseThrow(() -> new AssertionError("refused"));
                written++;
                assertEquals(r, g.rarity());
                // Every slot is filled unless the kind runs out of affixes (a Staff Key has three).
                assertTrue(g.affixes().size() <= r.ordinal() + 1 + g.quality().bonusAffixes(), g.toString());
                if (!g.kind().utility()) assertEquals(r.ordinal() + 1 + g.quality().bonusAffixes(), g.affixes().size(), g.toString());
                assertEquals(g.affixes().size(), g.affixes().stream().map(ArtifactGenome.Affix::id).distinct().count());
                for (ArtifactGenome.Affix a : g.affixes()) {
                    assertFalse(a.id().startsWith("flaw_"));
                    assertTrue(artifactPool.affix(a.id()).orElseThrow().fits(g.kind(), r));
                    for (double roll : a.rolls()) assertEquals(1.0, roll, "rolls start at the top");
                }
                assertTrue(artifactPool.material(g.material()).orElseThrow().fits(g.kind()));
                assertFalse(g.name().isEmpty());
                // A roll can be written lower, never higher.
                String rollKey = d.values().keySet().stream().filter(k -> k.startsWith("roll:")).findFirst().orElse(null);
                if (rollKey != null) {
                    assertTrue(artifacts.write(d.with(rollKey, "0.250")).isPresent());
                    assertTrue(artifacts.write(d.with(rollKey, "1.500")).isEmpty());
                }
            }
        }
        assertEquals(1000, written);
    }

    @Test
    void everyPieceTheForgeCanMakeCanBeWritten() {
        ArtifactGenerator gen = new ArtifactGenerator(artifactPool);
        int checked = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 300; seed++) {
                Optional<ArtifactGenome> rolled = gen.generate(seed * 131 + r.ordinal(), ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE));
                if (rolled.isEmpty()) continue;
                ArtifactGenome g = rolled.get();
                WritingDraft d = WritingDraft.blank(WritingDraft.Kind.ARTIFACT, g.seed()).with(ArtifactWriting.RANK, r.id())
                        .with(ArtifactWriting.KIND, g.kind().id()).with(ArtifactWriting.BASE, g.base()).with(ArtifactWriting.MATERIAL, g.material())
                        .with(ArtifactWriting.ELEMENT, g.element()).with(ArtifactWriting.QUALITY, g.quality().id());
                for (int i = 0; i < g.affixes().size(); i++) {
                    ArtifactGenome.Affix a = g.affixes().get(i);
                    boolean own = artifactPool.affix(a.id()).orElseThrow().elemental() && g.element().isEmpty();
                    d = d.with(ArtifactWriting.AFFIX + ":" + i, own ? a.id() + "@" + a.element() : a.id());
                    for (int j = 0; j < a.rolls().size(); j++) d = d.with("roll:affix:" + i + ":" + j, a.rolls().get(j));
                }
                for (int j = 0; j < g.baseRolls().size(); j++) d = d.with("roll:base:" + j, g.baseRolls().get(j));
                for (int j = 0; j < g.materialRolls().size(); j++) d = d.with("roll:material:" + j, g.materialRolls().get(j));
                d = d.with(ArtifactWriting.NAME, g.name());
                ArtifactGenome w = artifacts.write(d).orElseThrow(() -> new AssertionError("a forged piece can't be written: " + g));
                assertEquals(g, w);
                checked++;
            }
        }
        assertTrue(checked > 1000, "checked " + checked);
    }

    @Test
    void draftsKeepNoMoreThanAPacketsWorth() {
        java.util.Map<String, String> huge = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 500; i++) huge.put("k" + i, "x".repeat(200));
        WritingDraft d = new WritingDraft(WritingDraft.Kind.RELIC, 1, huge);
        assertEquals(WritingDraft.MAX_LINES, d.values().size());
        assertEquals(WritingDraft.MAX_VALUE, d.values().get("k0").length());
        assertEquals(List.of(), relics.resolve(WritingDraft.blank(WritingDraft.Kind.RELIC, 1)).draft().values().keySet().stream().toList());
    }
}
