package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.SigilDef;
import com.jams.relicforge.core.artifact.SigilGenome;
import com.jams.relicforge.core.artifact.SigilProfile;
import com.jams.relicforge.core.artifact.Sigils;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Sigil stones (rf270): the shipped sigils, rolling, setting them, and what a set stone adds to its piece. */
class SigilTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(POOL);

    private static boolean knownStat(String id) {
        if (StatLine.isAttribute(id)) return true;
        return Stats.all().stream().anyMatch(d -> d.id().equals(id));
    }

    private static List<MotifRule> rules(SigilDef d) {
        List<MotifRule> out = new ArrayList<>(d.gearRules());
        out.addAll(d.relicRules());
        for (SigilDef.Twist t : d.twists()) {
            out.addAll(t.gearRules());
            out.addAll(t.relicRules());
        }
        return out;
    }

    private static ArtifactGenome piece(ArtifactKind kind, Rarity r) {
        return GEN.generate(kind.ordinal() * 7L + r.ordinal(), ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE).kind(kind)).orElseThrow();
    }

    @Test
    void shippedSigilsAreWellFormed() {
        assertTrue(POOL.sigils().size() >= 20, "sigils: " + POOL.sigils().size());
        assertTrue(POOL.sigils().stream().filter(SigilDef::blighted).count() >= 6, "Blighted sigils");
        Set<String> invoked = new HashSet<>();
        for (SigilDef d : POOL.sigils()) {
            assertFalse(d.categories().isEmpty(), d.id());
            for (ArtifactKind k : d.kinds()) assertTrue(d.categories().contains(k.category), d.id() + " names " + k + " outside its categories");
            assertTrue(!d.stats().isEmpty() || !d.modifiers().isEmpty() || !rules(d).isEmpty() || !d.power().isEmpty(), d.id() + " does nothing");
            assertTrue(d.power().isEmpty() || SigilDef.POWERS.contains(d.power()), d.id());
            // Blighted: Fabled and up, and always a price; plain ones never carry one.
            if (d.blighted()) {
                assertTrue(d.minRarity().atLeast(Sigils.BLIGHTED_MIN), d.id());
                assertFalse(d.costs().isEmpty(), d.id() + " has no cost");
                for (StatLine c : d.costs()) assertTrue(c.min() < 0, d.id() + " cost " + c.stat() + " isn't a loss");
            } else {
                assertTrue(d.costs().isEmpty(), d.id());
            }
            Set<String> twistIds = new HashSet<>();
            for (SigilDef.Twist t : d.twists()) {
                assertTrue(twistIds.add(t.id()), d.id() + " repeats twist " + t.id());
                assertFalse(t.word().isEmpty(), d.id() + "/" + t.id());
                assertTrue(t.weight() > 0, d.id() + "/" + t.id());
            }
            for (String e : Stats.ELEMENTS) {
                List<StatLine> lines = new ArrayList<>(d.stats());
                lines.addAll(d.costs());
                d.twists().forEach(t -> lines.addAll(t.stats()));
                for (StatLine l : lines) assertTrue(knownStat(l.resolve(e)), d.id() + ": unknown stat " + l.stat());
            }
            List<ProfileModifier> mods = new ArrayList<>(d.modifiers());
            d.twists().forEach(t -> mods.addAll(t.modifiers()));
            for (ProfileModifier m : mods) assertTrue(ProfileModifier.STATS.contains(m.stat()), d.id() + ": " + m.stat());
            for (MotifRule r : rules(d)) {
                assertTrue(Primitives.WHEN.contains(r.when()), d.id() + ": " + r.when());
                assertNull(AxisJson.problem(r), d.id());
                for (String k : r.conditions().keySet()) assertTrue(Conditions.KEYS.contains(k), d.id() + ": condition " + k);
                r.actions().forEach(a -> assertTrue(Primitives.known(a.type()), d.id() + ": " + a.type()));
                if (r.when().equals(SigilDef.INVOKE)) {
                    invoked.add(d.id());
                    assertTrue(r.has("cooldown"), d.id() + ": an invoke rule needs a cooldown");
                }
            }
            // Relic rules ride the relic runtime: only triggers relics fire.
            List<MotifRule> relic = new ArrayList<>(d.relicRules());
            d.twists().forEach(t -> relic.addAll(t.relicRules()));
            for (MotifRule r : relic) assertTrue(Primitives.LIVE_WHEN.contains(r.when()), d.id() + ": relic rule on " + r.when());
        }
        assertTrue(invoked.size() >= 6, "sigils invoked at will: " + invoked);
        assertTrue(POOL.sigil("colossus").orElseThrow().invokes(), "the Colossus grows at will");
    }

    @Test
    void sigilsRoundTripThroughTheirFiles() {
        Map<String, String> files = POOL.export();
        assertTrue(files.keySet().stream().anyMatch(p -> p.startsWith("artifact/sigil/")));
        List<PoolLoader.RawFile> raw = new ArrayList<>();
        files.forEach((path, text) -> raw.add(new PoolLoader.RawFile("relicforge", path, text)));
        ArtifactPool.Result r = ArtifactPool.load(raw);
        assertEquals(List.of(), r.errors());
        assertEquals(files, r.pool().export());
        assertEquals(POOL.sigils().size(), r.pool().sigils().size());
    }

    @Test
    void stonesRollTheSameFromTheSameSeed() {
        for (Rarity rank : Rarity.values()) {
            for (long seed = 0; seed < 50; seed++) {
                SigilGenome a = Sigils.generate(POOL, seed, Sigils.Request.of(rank)).orElseThrow();
                assertEquals(a, Sigils.generate(POOL, seed, Sigils.Request.of(rank)).orElseThrow());
                SigilDef d = POOL.sigil(a.id()).orElseThrow();
                assertFalse(d.blighted(), "a plain request rolled " + a.id());
                assertTrue(rank.atLeast(d.minRarity()), a.id() + " at " + rank);
                assertEquals(Math.min(Sigils.twists(rank), d.twists().size()), a.twists().size(), a.id() + " at " + rank);
                assertEquals(a.twists().size(), new HashSet<>(a.twists().stream().map(SigilGenome.Twist::id).toList()).size(), "twist repeated");
                assertEquals(d.elemental(), !a.element().isEmpty(), a.id());
            }
        }
    }

    @Test
    void blightedStonesOnlyComeWhenAskedAndNeverSmall() {
        Set<String> seen = new HashSet<>();
        for (long seed = 0; seed < 400; seed++) {
            SigilGenome g = Sigils.generate(POOL, seed, Sigils.Request.blighted(Rarity.COMMON)).orElseThrow();
            assertTrue(POOL.sigil(g.id()).orElseThrow().blighted());
            assertTrue(g.rarity().atLeast(Sigils.BLIGHTED_MIN));
            seen.add(g.id());
        }
        assertEquals(POOL.sigils().stream().filter(SigilDef::blighted).filter(d -> Rarity.FABLED.atLeast(d.minRarity())).count(), seen.size(),
                "every Fabled Blighted sigil rolls: " + seen);
    }

    @Test
    void settingStonesFollowsTheSocketRules() {
        SigilDef venom = POOL.sigil("venom").orElseThrow();
        SigilDef leech = POOL.sigil("leech").orElseThrow();
        SigilDef bastion = POOL.sigil("bastion").orElseThrow();
        ArtifactGenome blade = piece(ArtifactKind.BLADE, Rarity.RARE);
        assertEquals(1, Sigils.sockets(Rarity.RARE));
        assertEquals(2, Sigils.sockets(Rarity.MYTHIC));
        SigilGenome v = Sigils.roll(venom, 1, Rarity.RARE);
        // Doesn't fit: armour stones stay out of a blade.
        assertEquals("fit", Sigils.refusal(blade, Sigils.roll(bastion, 2, Rarity.RARE), POOL));
        ArtifactGenome one = Sigils.embed(blade, v, POOL).orElseThrow();
        assertEquals(List.of(v), one.sigils());
        // Never the same sigil twice: a better copy replaces the stone in its socket.
        SigilGenome v2 = Sigils.roll(venom, 3, Rarity.MYTHIC);
        assertEquals(v, Sigils.displaced(one, v2).orElseThrow());
        assertEquals(List.of(v2), Sigils.embed(one, v2, POOL).orElseThrow().sigils());
        // A full Rare piece loses its oldest stone to the new one.
        SigilGenome l = Sigils.roll(leech, 4, Rarity.FABLED);
        assertEquals(v, Sigils.displaced(one, l).orElseThrow());
        assertEquals(List.of(l), Sigils.embed(one, l, POOL).orElseThrow().sigils());
        // A Mythic piece keeps two.
        ArtifactGenome mythic = piece(ArtifactKind.BLADE, Rarity.MYTHIC);
        ArtifactGenome two = Sigils.embed(Sigils.embed(mythic, v, POOL).orElseThrow(), l, POOL).orElseThrow();
        assertEquals(List.of(v, l), two.sigils());
        SigilGenome l2 = Sigils.roll(leech, 5, Rarity.MYTHIC);
        assertEquals(List.of(v, l2), Sigils.embed(two, l2, POOL).orElseThrow().sigils(), "replaced in place, the other kept");
        // A piece's other numbers don't move.
        assertEquals(mythic.affixes(), two.affixes());
        assertEquals(mythic.withQuality(mythic.quality()).sigils(), List.of());
        assertEquals(two.sigils(), two.withQuality(two.quality()).sigils(), "re-quality keeps the stones");
    }

    @Test
    void aSetStoneLendsItsPieceEverything() {
        SigilDef heart = POOL.sigil("heart").orElseThrow();
        ArtifactGenome ring = piece(ArtifactKind.RING, Rarity.RARE);
        ArtifactProfile before = ArtifactProfile.of(ring, POOL);
        SigilGenome stone = Sigils.roll(heart, 9, Rarity.MYTHIC);
        ArtifactProfile after = ArtifactProfile.of(Sigils.embed(ring, stone, POOL).orElseThrow(), POOL);
        assertEquals(1, after.sigils().size());
        SigilProfile sp = after.sigils().get(0);
        String stat = stone.element().isEmpty() ? "force_power" : sp.stats().get(0).stat();
        assertTrue(after.stats().getOrDefault(stat, 0.0) > before.stats().getOrDefault(stat, 0.0), stat);
        assertTrue(after.relicBook().modifiers().size() > before.relicBook().modifiers().size(), "modifiers reach the relic book");
        // Numbers scale with the stone's rank, not the piece's.
        SigilGenome rare = new SigilGenome(stone.seed(), stone.id(), Rarity.RARE, stone.element(), stone.rolls(), stone.twists());
        double mythicValue = SigilProfile.of(stone, POOL, "").stats().get(0).value();
        double rareValue = SigilProfile.of(rare, POOL, "").stats().get(0).value();
        assertTrue(mythicValue > rareValue, mythicValue + " vs " + rareValue);
        assertEquals(Rarity.MYTHIC, sp.relic().rarity(), "its rules fire at the stone's rank");
        // A twist lends its word.
        assertEquals(stone.twists().size(), sp.twists().size());
        if (!sp.twists().isEmpty()) assertTrue(sp.name().startsWith(sp.twists().get(0).word()), sp.name());
        assertFalse(sp.name().contains("{"), sp.name());
    }

    @Test
    void blightedCostsArePaidWhateverTheRank() {
        SigilDef unmaking = POOL.sigil("unmaking").orElseThrow();
        SigilProfile p = SigilProfile.of(Sigils.roll(unmaking, 5, Rarity.MYTHIC), POOL, "");
        assertEquals(unmaking.costs().size(), p.costs().size());
        for (int i = 0; i < p.costs().size(); i++) assertEquals(unmaking.costs().get(i).min(), p.costs().get(i).value(), 1e-9);
        ArtifactGenome blade = piece(ArtifactKind.BLADE, Rarity.MYTHIC);
        ArtifactProfile before = ArtifactProfile.of(blade, POOL);
        ArtifactProfile after = ArtifactProfile.of(Sigils.embed(blade, p.genome(), POOL).orElseThrow(), POOL);
        for (var c : p.costs()) {
            assertEquals(before.stats().getOrDefault(c.stat(), 0.0) + c.value(), after.stats().getOrDefault(c.stat(), 0.0), 1e-9, c.stat());
        }
    }

    @Test
    void aStoneGoneFromThePoolIsSkipped() {
        ArtifactGenome blade = piece(ArtifactKind.BLADE, Rarity.RARE);
        ArtifactGenome odd = blade.withSigils(List.of(new SigilGenome(1, "no_such_sigil", Rarity.RARE, "", List.of(), List.of())));
        ArtifactProfile p = ArtifactProfile.of(odd, POOL);
        assertNotNull(p);
        assertEquals(List.of(), p.sigils());
    }
}
