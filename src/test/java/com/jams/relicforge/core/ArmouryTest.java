package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArmorClass;
import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The armour classes (cloth to heavy plate) and the Better Combat weapon archetypes. */
class ArmouryTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(POOL);
    private static final String RES = "src/main/resources";

    private static ArtifactProfile piece(String base, String material, Rarity rarity, Quality quality) {
        ArtifactGenome g = GEN.generate(11, ArtifactGenerator.Request.of(rarity, ArtifactGenerator.Source.FORGE)
                .base(base).material(material).quality(quality)).orElseThrow(() -> new AssertionError(base + " in " + material));
        assertEquals(base, g.base());
        return ArtifactProfile.of(g, POOL);
    }

    private static ArtifactProfile iron(String base) {
        return piece(base, "iron", Rarity.COMMON, Quality.FINE); // Fine is the unscaled piece
    }

    /** A class's four pieces at iron, Fine, Common. */
    private static List<ArtifactProfile> set(ArmorClass c) {
        return POOL.bases().stream().filter(b -> ArmorClass.of(b) == c).map(b -> iron(b.id())).toList();
    }

    private static double total(List<ArtifactProfile> set, String number) {
        return set.stream().mapToDouble(p -> p.number(number)).sum();
    }

    @Test
    void everyArmourBaseHasAClassAndEveryClassDressesEverySlot() {
        Map<ArmorClass, java.util.Set<ArtifactKind>> slots = new EnumMap<>(ArmorClass.class);
        for (ArtifactBase b : POOL.bases()) {
            ArmorClass c = ArmorClass.of(b);
            assertEquals(b.kind().armor(), c != null, b.id());
            if (c != null) slots.computeIfAbsent(c, x -> java.util.EnumSet.noneOf(ArtifactKind.class)).add(b.kind());
        }
        for (ArmorClass c : ArmorClass.values()) assertEquals(ArtifactKind.of(ArtifactCategory.ARMOR).size(), slots.get(c).size(), c.id());
    }

    @Test
    void heavierClassesCarryMoreArmour() {
        double last = 0;
        for (ArmorClass c : List.of(ArmorClass.CLOTH, ArmorClass.LEATHER, ArmorClass.CHAIN, ArmorClass.SCALE, ArmorClass.PLATE)) {
            double armour = total(set(c), "armor");
            assertTrue(armour > last, c.id() + " " + armour + " after " + last);
            last = armour;
        }
        // Leather sits between vanilla leather (7) and chain (12); a chain set matches vanilla chain.
        assertEquals(8.5, total(set(ArmorClass.LEATHER), "armor"), 1e-9);
        assertEquals(12, total(set(ArmorClass.CHAIN), "armor"), 1e-9);
        // Heavy plate: plate's armour (the cap leaves no room for more) but far tougher and steadier.
        List<ArtifactProfile> heavy = set(ArmorClass.HEAVY), plate = set(ArmorClass.PLATE);
        assertEquals(total(plate, "armor"), total(heavy, "armor"), 1e-9);
        assertTrue(total(heavy, "toughness") >= total(plate, "toughness") + 5);
        assertTrue(total(heavy, "knockback_resistance") > total(plate, "knockback_resistance"));
        assertTrue(heavy.stream().anyMatch(p -> p.stats().getOrDefault("resistance", 0.0) > 0));
    }

    @Test
    void lightClassesPayForTheirArmourInStats() {
        List<ArtifactProfile> cloth = set(ArmorClass.CLOTH), leather = set(ArmorClass.LEATHER);
        double intellect = cloth.stream().mapToDouble(p -> p.stats().getOrDefault("intellect", 0.0)).sum();
        assertTrue(intellect >= 2, "cloth is for casters: " + intellect);
        assertTrue(cloth.stream().anyMatch(p -> p.stats().getOrDefault("mana_regen", 0.0) > 0));
        assertTrue(leather.stream().anyMatch(p -> p.stats().getOrDefault("move_speed", 0.0) > 0), "leather is for movement");
        // More implicit lines per piece than plate's one.
        for (ArmorClass c : List.of(ArmorClass.CLOTH, ArmorClass.LEATHER)) {
            int lines = set(c).stream().mapToInt(p -> p.implicits().size()).sum();
            assertTrue(lines > set(ArmorClass.PLATE).stream().mapToInt(p -> p.implicits().size()).sum(), c.id());
        }
    }

    @Test
    void onlyHeavyPlateIsABurdenAndGoodWorkLightensIt() {
        for (ArmorClass c : ArmorClass.values()) {
            for (ArtifactProfile p : set(c)) {
                for (String b : ArtifactProfile.BURDENS) {
                    if (c == ArmorClass.HEAVY) assertTrue(p.number(b) < 0, p.base().id() + " " + b);
                    else assertEquals(0, p.number(b), 1e-9, p.base().id() + " " + b);
                }
            }
        }
        List<ArtifactProfile> heavy = set(ArmorClass.HEAVY);
        assertEquals(-0.10, total(heavy, "move_speed"), 1e-9);
        assertEquals(-0.15, total(heavy, "stamina_regen"), 1e-9);
        // The burden doesn't grow with rank or material, and a better-made piece sits lighter.
        ArtifactProfile plain = iron("heavy_warplate");
        ArtifactProfile mythic = piece("heavy_warplate", "netherite", Rarity.MYTHIC, Quality.FINE);
        assertEquals(plain.number("move_speed"), mythic.number("move_speed"), 1e-9);
        ArtifactProfile flawed = piece("heavy_warplate", "iron", Rarity.COMMON, Quality.FLAWED);
        ArtifactProfile perfect = piece("heavy_warplate", "iron", Rarity.COMMON, Quality.PERFECT);
        assertTrue(perfect.number("move_speed") > flawed.number("move_speed"));
        assertTrue(perfect.number("move_speed") < 0);
        // Burdens are stats the sheet knows (they become modifiers on the same attributes).
        for (String b : ArtifactProfile.BURDENS) assertNotNull(com.jams.relicforge.core.stats.Stats.def(b).vanilla(), b);
    }

    @Test
    void theArchetypesFeelDifferentButNoneOutpacesTheRest() {
        for (ArtifactBase b : POOL.bases()) {
            if (!b.kind().melee() || b.kind().category != ArtifactCategory.WEAPON) continue;
            double dps = b.number("damage") * b.number("speed");
            assertTrue(dps >= 6.5 && dps <= 10, b.id() + " deals " + dps + " a second");
        }
        double dagger = POOL.bases(ArtifactKind.DAGGER).stream().mapToDouble(b -> b.number("speed")).min().orElseThrow();
        double greatsword = POOL.bases(ArtifactKind.GREATSWORD).stream().mapToDouble(b -> b.number("damage")).min().orElseThrow();
        for (ArtifactBase b : POOL.bases()) {
            if (b.kind().category != ArtifactCategory.WEAPON || b.kind() == ArtifactKind.BOW) continue;
            if (b.kind() != ArtifactKind.DAGGER && b.kind() != ArtifactKind.CLAWS) assertTrue(b.number("speed") < dagger, b.id() + " outpaces a dagger");
            if (b.kind() == ArtifactKind.BLADE || b.kind() == ArtifactKind.KATANA || b.kind() == ArtifactKind.RAPIER) {
                assertTrue(b.number("damage") < greatsword, b.id() + " outhits a greatsword");
            }
        }
        // Polearms and scythes reach; daggers and claws don't.
        for (ArtifactKind k : List.of(ArtifactKind.POLEARM, ArtifactKind.SCYTHE)) POOL.bases(k).forEach(b -> assertTrue(b.number("reach") > 0, b.id()));
        for (ArtifactKind k : List.of(ArtifactKind.DAGGER, ArtifactKind.CLAWS)) POOL.bases(k).forEach(b -> assertEquals(0, b.number("reach"), 1e-9, b.id()));
    }

    @Test
    void everyMeleeWeaponHasABetterCombatMovesetAModelAndAName() throws IOException {
        String lang = Files.readString(Path.of(RES, "assets/relicforge/lang/en_us.json"));
        for (ArtifactKind k : ArtifactKind.values()) {
            String item = "artifact_" + k.id();
            assertTrue(Files.exists(Path.of(RES, "assets/relicforge/models/item/" + item + ".json")), item + " has no model");
            assertTrue(lang.contains("\"item.relicforge." + item + "\""), item + " has no name");
            assertTrue(lang.contains("\"artifact.relicforge.kind." + k.id() + "\""), k.id() + " has no kind name");
            if (k.category != ArtifactCategory.WEAPON || k == ArtifactKind.BOW) continue;
            Path attrs = Path.of(RES, "data/relicforge/weapon_attributes/" + item + ".json");
            assertTrue(Files.exists(attrs), item + " has no Better Combat moveset");
            assertTrue(Files.readString(attrs).contains("\"bettercombat:"), item);
        }
        for (ArmorClass c : ArmorClass.values()) assertTrue(lang.contains("\"artifact.relicforge.class." + c.id() + "\""), c.id());
    }

    @Test
    void aBaseCanBeAskedForAndAskingLeavesOtherRollsAlone() {
        ArtifactGenerator.Request any = ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.CHESTPLATE);
        for (long seed = 0; seed < 50; seed++) {
            ArtifactGenome g = GEN.generate(seed, any).orElseThrow();
            ArtifactGenome asked = GEN.generate(seed, any.base(g.base())).orElseThrow();
            assertEquals(g, asked, "asking for the base it would roll anyway changes nothing");
        }
        assertTrue(GEN.generate(1, any.base("dirk")).isEmpty(), "a dagger base is no chestpiece");
    }
}
