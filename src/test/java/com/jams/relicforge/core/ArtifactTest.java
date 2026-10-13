package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.ArtifactSet;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ArtifactTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(POOL);

    private static List<PoolLoader.RawFile> raw(Map<String, String> files) {
        List<PoolLoader.RawFile> out = new ArrayList<>();
        files.forEach((path, text) -> out.add(new PoolLoader.RawFile("relicforge", path, text)));
        return out;
    }

    private static boolean knownStat(String id) {
        if (StatLine.isAttribute(id) || ArtifactProfile.UTILITY_STATS.contains(id)) return true;
        return Stats.all().stream().anyMatch(d -> d.id().equals(id));
    }

    @Test
    void exportedPoolLoadsBackIdentically() {
        Map<String, String> files = POOL.export();
        ArtifactPool.Result r = ArtifactPool.load(raw(files));
        assertEquals(List.of(), r.errors());
        assertEquals(files, r.pool().export());
        assertEquals(POOL.size(), r.pool().size());
        // And rolls the same pieces.
        ArtifactGenerator other = new ArtifactGenerator(r.pool());
        for (long seed = 0; seed < 200; seed++) {
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE);
            assertEquals(GEN.generate(seed, req), other.generate(seed, req));
        }
    }

    @Test
    void everyStatModifierAndRuleIsKnown() {
        for (String e : Stats.ELEMENTS) {
            List<StatLine> lines = new ArrayList<>();
            POOL.bases().forEach(b -> lines.addAll(b.implicits()));
            POOL.materials().forEach(m -> lines.addAll(m.leanings()));
            POOL.affixes().forEach(a -> lines.addAll(a.stats()));
            POOL.sets().forEach(s -> s.bonuses().values().forEach(b -> lines.addAll(b.stats())));
            for (StatLine l : lines) assertTrue(knownStat(l.resolve(e)), "unknown stat " + l.stat());
        }
        List<ProfileModifier> mods = new ArrayList<>();
        List<MotifRule> rules = new ArrayList<>();
        POOL.affixes().forEach(a -> { mods.addAll(a.modifiers()); rules.addAll(a.rules()); });
        POOL.sets().forEach(s -> s.bonuses().values().forEach(b -> { mods.addAll(b.modifiers()); rules.addAll(b.rules()); }));
        for (ProfileModifier m : mods) assertTrue(ProfileModifier.STATS.contains(m.stat()), m.stat());
        for (MotifRule r : rules) {
            assertTrue(Primitives.WHEN.contains(r.when()), r.when());
            r.actions().forEach(a -> assertTrue(Primitives.known(a.type()), a.type()));
        }
        for (ArtifactMaterial m : POOL.materials()) {
            assertFalse(m.repair().isEmpty(), m.id() + " has no repair item");
            assertTrue(m.set().isEmpty() || POOL.set(m.set()).isPresent(), m.id() + " names a missing set");
        }
        for (ArtifactAffix a : POOL.affixes()) {
            int kinds = a.stats().isEmpty() ? 0 : 1;
            assertTrue(a.kind() != ArtifactAffix.Kind.STAT || kinds == 1, a.id());
            assertTrue(a.kind() == ArtifactAffix.Kind.STAT || !a.rules().isEmpty() || !a.modifiers().isEmpty(), a.id());
            assertFalse(a.prefix().isEmpty() && a.suffix().isEmpty(), a.id() + " lends no name");
        }
    }

    @Test
    void everyKindAndRarityCanBeForged() {
        for (ArtifactKind k : ArtifactKind.values()) {
            for (Rarity r : Rarity.values()) {
                if (k == ArtifactKind.KEY && r == Rarity.COMMON) continue; // rf322: the Staff Key starts at uncommon
                Optional<ArtifactGenome> g = GEN.generate(k.ordinal() * 31L + r.ordinal(),
                        ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE).kind(k));
                assertTrue(g.isPresent(), k + " " + r);
                assertEquals(k, g.get().kind());
                assertNotNull(ArtifactProfile.of(g.get(), POOL));
            }
        }
    }

    @Test
    void theBlightDropsIchor() {
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.BLIGHT)).orElseThrow();
                assertEquals("blight_ichor", g.material());
                assertNotNull(ArtifactProfile.of(g, POOL));
            }
        }
    }

    @Test
    void dropsComeOutOfWhatTheirSourceCarries() {
        for (ArtifactGenerator.Source s : List.of(ArtifactGenerator.Source.BEARER, ArtifactGenerator.Source.FACSIMILE, ArtifactGenerator.Source.MUTANT)) {
            Set<String> mats = new HashSet<>();
            for (long seed = 0; seed < 400; seed++) {
                ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.RARE, s)).orElseThrow();
                assertTrue(POOL.material(g.material()).orElseThrow().sources().contains(s.id()), s + " gave " + g.material());
                mats.add(g.material());
            }
            assertTrue(mats.size() >= 3, s + " only ever gives " + mats);
        }
        // Facsimiles give their own parts, Mutants theirs.
        assertTrue(POOL.material("facsimile_plate").orElseThrow().sources().contains("facsimile"));
        assertFalse(POOL.material("mutant_carapace").orElseThrow().sources().contains("bearer"));
    }

    @Test
    void affixSlotsFollowRarityAndQuality() {
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 60; seed++) {
                ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE).quality(Quality.FINE)).orElseThrow();
                assertEquals(r.ordinal() + 1, g.affixes().size(), g.toString());
                Set<String> ids = new HashSet<>();
                for (ArtifactGenome.Affix a : g.affixes()) {
                    assertTrue(ids.add(a.id()), "duplicate affix " + a.id());
                    ArtifactAffix def = POOL.affix(a.id()).orElseThrow();
                    assertTrue(def.fits(g.kind(), r), a.id() + " on " + g.kind() + " " + r);
                    assertEquals(def.stats().size(), a.rolls().size());
                }
                ArtifactGenome mw = GEN.generate(seed, ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE).quality(Quality.MASTERWORK)).orElseThrow();
                assertEquals(r.ordinal() + 2, mw.affixes().size());
            }
        }
    }

    @Test
    void generationIsDeterministicAndNamesAreFilledIn() {
        for (long seed = 0; seed < 300; seed++) {
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(Rarity.values()[(int) (seed % 5)], ArtifactGenerator.Source.FORGE);
            ArtifactGenome a = GEN.generate(seed, req).orElseThrow(), b = GEN.generate(seed, req).orElseThrow();
            assertEquals(a, b);
            assertFalse(a.name().isEmpty());
            assertFalse(a.name().contains("{"), a.name());
            ArtifactProfile p = ArtifactProfile.of(a, POOL);
            for (String stat : p.stats().keySet()) {
                assertFalse(stat.contains("{"), stat);
                assertTrue(knownStat(stat), stat);
            }
            p.relicBook().modifiers().forEach(m -> assertFalse(m.scope().any().toString().contains("{"), m.toString()));
            p.relicBook().rules().forEach(r -> assertFalse(r.scope().any().toString().contains("{"), r.toString()));
            if (POOL.material(a.material()).orElseThrow().elemental()) assertFalse(a.element().isEmpty());
        }
    }

    @Test
    void numbersFollowMaterialQualityAndKind() {
        ArtifactGenerator.Request req = ArtifactGenerator.Request.of(Rarity.COMMON, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.BLADE).quality(Quality.PLAIN);
        ArtifactProfile iron = ArtifactProfile.of(GEN.generate(1, req.material("iron")).orElseThrow(), POOL);
        ArtifactProfile diamond = ArtifactProfile.of(GEN.generate(1, req.material("diamond").quality(Quality.PLAIN)).orElse(null) == null
                ? GEN.generate(1, ArtifactGenerator.Request.of(Rarity.UNCOMMON, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.BLADE)
                .quality(Quality.PLAIN).material("diamond")).orElseThrow() : GEN.generate(1, req.material("diamond")).orElseThrow(), POOL);
        assertTrue(diamond.number("damage") > iron.number("damage"));
        assertTrue(diamond.durability() > 4 * iron.durability());
        assertTrue(iron.number("speed") > 0);

        ArtifactGenome g = GEN.generate(7, req.material("iron")).orElseThrow();
        ArtifactProfile flawed = ArtifactProfile.of(g.withQuality(Quality.FLAWED), POOL), perfect = ArtifactProfile.of(g.withQuality(Quality.PERFECT), POOL);
        assertTrue(perfect.number("damage") > flawed.number("damage"));
        assertTrue(perfect.durability() > flawed.durability());

        ArtifactProfile ring = ArtifactProfile.of(GEN.generate(3, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.RING)).orElseThrow(), POOL);
        assertEquals(0, ring.durability());
        assertFalse(ring.stats().isEmpty());

        ArtifactProfile chest = ArtifactProfile.of(GEN.generate(3, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.CHESTPLATE).base("plate_cuirass").material("netherite")).orElseThrow(), POOL);
        assertTrue(chest.number("armor") >= 7);
        assertTrue(chest.number("toughness") > 2);
        ArtifactProfile pick = ArtifactProfile.of(GEN.generate(3, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.PICKAXE).material("netherite")).orElseThrow(), POOL);
        assertEquals(4.0, pick.number("tier"));
        assertTrue(pick.number("mining_speed") > 7);
    }

    @Test
    void elementalSetsAndAffixesTakeTheirElement() {
        for (long seed = 0; seed < 50; seed++) {
            ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                    .kind(ArtifactKind.HELMET).material("relic_shard")).orElseThrow();
            ArtifactProfile p = ArtifactProfile.of(g, POOL);
            assertEquals("attuned/" + g.element(), p.setKey());
            // rf255: a data element (wind...) rolls here too, and its power stat is its like's (force_power feeds wind)
            String power = com.jams.relicforge.core.element.ElementBook.base(g.element()) + "_power";
            assertTrue(p.stats().containsKey(power), g.element());
            List<ArtifactProfile.SetBonus> two = ArtifactProfile.setBonuses(POOL, p.setKey(), 2);
            assertEquals(2, two.size());
            assertTrue(two.get(0).active());
            assertFalse(two.get(1).active());
            assertEquals(power, two.get(0).stats().get(0).stat());
            String name = ArtifactProfile.setName(POOL, p.setKey());
            assertFalse(name.contains("{"), name);
            assertTrue(ArtifactProfile.setBonuses(POOL, p.setKey(), 4).get(1).book().modifiers().get(0).scope().any()
                    .contains("element:" + g.element()));
        }
        // An elemental affix on a plain piece rolls its own element.
        boolean saw = false;
        for (long seed = 0; seed < 400 && !saw; seed++) {
            ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.MYTHIC, ArtifactGenerator.Source.FORGE)
                    .kind(ArtifactKind.AMULET).material("amethyst")).orElseThrow();
            for (ArtifactGenome.Affix a : g.affixes()) {
                if (POOL.affix(a.id()).orElseThrow().elemental()) {
                    assertFalse(a.element().isEmpty());
                    saw = true;
                }
            }
        }
        assertTrue(saw);
    }

    @Test
    void affixKindsLandInTheRightPlace() {
        int relic = 0, gear = 0;
        for (long seed = 0; seed < 300; seed++) {
            ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.MYTHIC, ArtifactGenerator.Source.FORGE)).orElseThrow();
            ArtifactProfile p = ArtifactProfile.of(g, POOL);
            for (ArtifactProfile.Rolled r : p.affixes()) {
                if (r.affix().kind() == ArtifactAffix.Kind.GEAR) {
                    gear++;
                    for (MotifRule rule : r.rules()) assertTrue(p.gearRules().contains(rule));
                } else if (r.affix().kind() == ArtifactAffix.Kind.RELIC) {
                    relic++;
                    for (ProfileModifier m : r.modifiers()) assertTrue(p.relicBook().modifiers().contains(m));
                    for (MotifRule rule : r.rules()) assertTrue(p.relicBook().rules().contains(rule));
                }
            }
            assertNotNull(p.relic());
        }
        assertTrue(relic > 50 && gear > 50, relic + " relic, " + gear + " gear");
    }

    @Test
    void packsDisableAndOverride() {
        List<PoolLoader.RawFile> files = raw(POOL.export());
        files.add(new PoolLoader.RawFile("relicforge", "artifact/affix/keen.json", "{\"disabled\": true}"));
        files.add(new PoolLoader.RawFile("mypack", "artifact/material/bone.json",
                "{\"weight\": 50, \"categories\": [\"trinket\"], \"sources\": [\"bearer\"], \"repair\": \"minecraft:bone\", \"tint\": \"#EEEEDD\", \"words\": [\"Bone\"]}"));
        files.add(new PoolLoader.RawFile("relicforge", "artifact/base/broken.json", "{\"kind\": \"wand\"}"));
        ArtifactPool.Result r = ArtifactPool.load(files);
        assertEquals(1, r.errors().size());
        assertTrue(r.pool().affix("keen").isEmpty());
        assertTrue(r.pool().material("mypack:bone").isPresent());
        // A piece whose affix a pack removed still works; the affix just stops counting.
        ArtifactGenome g = new ArtifactGenome(1, Rarity.COMMON, Quality.PLAIN, ArtifactKind.BLADE, "longsword", "iron", "", List.of(), List.of(),
                List.of(new ArtifactGenome.Affix("keen", "", List.of(1.0))), "Keen Iron Longsword");
        assertTrue(ArtifactProfile.of(g, r.pool()).affixes().isEmpty());
        assertEquals(1, ArtifactProfile.of(g, POOL).affixes().size());
        assertTrue(ArtifactProfile.of(g, POOL).stats().get("crit_chance") > 0);
    }

    @Test
    void qualityScales() {
        double last = 0;
        for (Quality q : Quality.values()) {
            assertTrue(q.scale() > last);
            last = q.scale();
        }
        assertEquals(0.85, Quality.FLAWED.scale(), 1e-9);
        assertEquals(1.15, Quality.PERFECT.scale(), 1e-9);
        assertEquals(0, Quality.PERFECT.dropWeight);
        for (ArtifactCategory c : ArtifactCategory.values()) assertFalse(ArtifactKind.of(c).isEmpty());
        assertEquals("attuned", ArtifactSet.idOf("attuned/fire"));
    }

    @Test
    void everyRuleExplainsItself() {
        var axes = com.jams.relicforge.core.axis.DefaultAxisPool.create();
        for (long seed = 0; seed < 200; seed++) {
            ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.MYTHIC, ArtifactGenerator.Source.FORGE)).orElseThrow();
            ArtifactProfile p = ArtifactProfile.of(g, POOL);
            List<MotifRule> rules = new ArrayList<>(p.gearRules());
            rules.addAll(p.relicBook().rules());
            var lines = com.jams.relicforge.core.explain.PowerExplainer.ruleLines(rules, p.relic(), axes);
            int actions = rules.stream().mapToInt(r -> r.actions().size()).sum();
            assertEquals(actions, lines.size());
            for (var line : lines) assertFalse(line.args().toString().contains("effect.unknown"), line.toString());
        }
        for (var set : POOL.sets()) {
            for (String e : List.of("fire", "")) {
                String key = ArtifactSet.key(set.id(), e);
                for (ArtifactProfile.SetBonus b : ArtifactProfile.setBonuses(POOL, key, 4)) {
                    assertEquals(b.pieces() <= 4, b.active());
                    for (ArtifactProfile.Line l : b.stats()) assertTrue(knownStat(l.stat()), l.stat());
                }
                // rf321: a material's own perk (the Fixtures').
                for (String m : set.materials().keySet()) {
                    ArtifactProfile.SetBonus b = ArtifactProfile.materialBonus(POOL, key, m, true);
                    for (ArtifactProfile.Line l : b.stats()) assertTrue(knownStat(l.stat()), l.stat());
                    var relic = ArtifactProfile.of(GEN.generate(1, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)).orElseThrow(), POOL).relic();
                    var lines = com.jams.relicforge.core.explain.PowerExplainer.ruleLines(b.rules(), relic, axes);
                    assertEquals(b.rules().stream().mapToInt(r -> r.actions().size()).sum(), lines.size(), m);
                    for (var line : lines) assertFalse(line.args().toString().contains("effect.unknown"), m + ": " + line);
                }
            }
        }
    }

    // --- balance guards (depth pass, step 5) --------------------------------------------------------

    /** A Fine piece (quality scale 1) of this kind, material and base, at the lowest rank the material comes in. */
    private static ArtifactProfile fine(ArtifactKind kind, String material, String base) {
        Rarity lowest = POOL.material(material).orElseThrow().minRarity();
        for (long seed = 0; seed < 2000; seed++) {
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(lowest, ArtifactGenerator.Source.FORGE)
                    .kind(kind).material(material).quality(Quality.FINE);
            Optional<ArtifactGenome> g = GEN.generate(seed, req);
            if (g.isPresent() && g.get().base().equals(base) && g.get().material().equals(material)) return ArtifactProfile.of(g.get(), POOL);
        }
        throw new AssertionError("no fine " + material + " " + base);
    }

    /** A piece's armour or damage without its rank's bonus (4% a rank). */
    private static double unranked(ArtifactProfile p, String number) {
        return p.number(number) / (1 + 0.04 * p.genome().rarity().ordinal());
    }

    private static void near(double vanilla, double actual, double tolerance, String what) {
        assertTrue(Math.abs(actual - vanilla) <= vanilla * tolerance, what + ": " + actual + " vs vanilla " + vanilla);
    }

    @Test
    void finePiecesTrackTheirVanillaTier() {
        // material -> vanilla sword damage, full armour set, sword durability (-1: no vanilla match)
        Map<String, double[]> vanilla = Map.of(
                "gold", new double[]{4, 11, -1},
                "iron", new double[]{6, 15, 250},
                "diamond", new double[]{7, 20, 1561},
                "netherite", new double[]{8, 20, 2031});
        for (Map.Entry<String, double[]> e : vanilla.entrySet()) {
            String m = e.getKey();
            double[] v = e.getValue();
            ArtifactProfile sword = fine(ArtifactKind.BLADE, m, "longsword");
            near(v[0], unranked(sword, "damage"), 0.10, m + " longsword damage");
            assertEquals(1.6, sword.number("speed"), 1e-9, "a longsword swings like a sword");
            if (v[2] > 0) near(v[2], sword.number("durability"), 0.10, m + " longsword durability");
            double set = unranked(fine(ArtifactKind.HELMET, m, "plate_helm"), "armor")
                    + unranked(fine(ArtifactKind.CHESTPLATE, m, "plate_cuirass"), "armor")
                    + unranked(fine(ArtifactKind.LEGGINGS, m, "plate_greaves"), "armor")
                    + unranked(fine(ArtifactKind.BOOTS, m, "plate_sabatons"), "armor");
            near(v[1], set, 0.15, m + " plate set armour");
        }
        // A Fine iron recurve shoots like a vanilla bow.
        assertEquals(1.0, fine(ArtifactKind.BOW, "iron", "recurve").number("damage"), 1e-9);
    }

    @Test
    void droppedArmourNeverPassesTheArmourCap() {
        // The best a drop can be (Mythic, Masterwork) in the strongest material, heaviest bases.
        double best = 0;
        for (ArtifactMaterial m : POOL.materials()) {
            double set = 0;
            for (ArtifactKind k : ArtifactKind.of(ArtifactCategory.ARMOR)) {
                double heaviest = 0;
                for (long seed = 0; seed < 400; seed++) {
                    Optional<ArtifactGenome> g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.MYTHIC, ArtifactGenerator.Source.MUTANT)
                            .kind(k).material(m.id()).quality(Quality.MASTERWORK));
                    if (g.isEmpty() || !g.get().material().equals(m.id())) continue;
                    ArtifactProfile p = ArtifactProfile.of(g.get(), POOL);
                    heaviest = Math.max(heaviest, p.number("armor"));
                }
                set += heaviest;
            }
            best = Math.max(best, set);
        }
        assertTrue(best > 20, "the best drops beat vanilla netherite: " + best);
        assertTrue(best <= 30, "vanilla caps armour at 30: " + best);
    }
}
