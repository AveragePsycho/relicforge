package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.DataBoons;
import com.jams.relicforge.core.role.RoleProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf213: modifiers that are only number changes, and boons written as held effects and interval rules. */
class RulesAsDataTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @AfterEach
    void back() {
        Boons.reset();
    }

    private static RelicGenome bolt(List<String> modifiers) {
        return new RelicGenome(7, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), modifiers, List.of("fire"),
                List.of(), List.of(), "x");
    }

    private static RelicGenome passive(Rarity r, String boon) {
        return new RelicGenome(1, r, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of("earth"), List.of(), List.of(), "x",
                List.of("passive"), "", boon);
    }

    @Test
    void tweakedModifiersChangeTheNumbers() {
        // Against the same relic with the modifier's tweaks taken out, so only the tweaks differ.
        AxisPool bare = DefaultAxisPool.create();
        for (String id : List.of("overcharged", "featherweight")) bare.replace(bare.require(AxisType.MODIFIER, id).withTweaks(List.of()));
        RelicGenome over = bolt(List.of("overcharged"));
        assertEquals(CastProfile.of(over, bare).damage() * 1.3, CastProfile.of(over, pool).damage(), 1e-6);
        assertEquals(CastProfile.of(over, bare).cooldownTicks() * 1.5, CastProfile.of(over, pool).cooldownTicks(), 1.0);
        RelicGenome light = bolt(List.of("featherweight"));
        assertEquals(CastProfile.of(light, bare).cost() * 0.6, CastProfile.of(light, pool).cost(), 1e-6);
        assertEquals(CastProfile.of(light, bare).damage() * 0.8, CastProfile.of(light, pool).damage(), 1e-6);
    }

    @Test
    void aDatapackModifierReadsValidatesAndRoundTrips() {
        String json = """
                {"weight": 3, "requires_any": ["projectile"],
                 "tweaks": [{"stat": "targets", "add": 1}, {"stat": "damage", "multiply": 0.75}]}""";
        AxisEntry e = AxisJson.read(AxisType.MODIFIER, "scatter", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        assertEquals(2, e.tweaks().size());
        AxisEntry back = AxisJson.read(AxisType.MODIFIER, "scatter", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.tweaks(), back.tweaks());
        assertNotNull(AxisJson.problem(e.withTweaks(List.of(ProfileModifier.multiply("dmg", 2, null)))), "unknown stat");
        assertNotNull(AxisJson.problem(e.withTweaks(List.of(ProfileModifier.multiply("damage", -1, null)))), "negative multiply");
    }

    @Test
    void dataBoonsAreKnownAndGrowWithRarity() {
        assertTrue(Boons.isData("stoneskin") && Boons.isData("sanctuary") && Boons.isData("regrowth"));
        assertFalse(Boons.isData("dash"));
        assertTrue(Boons.get("stoneskin").orElseThrow().physical());
        assertEquals(0.2, Boons.get("sanctuary").orElseThrow().cost(), 1e-9, "its own block's cost");
        double last = -1;
        for (Rarity r : Rarity.values()) {
            double m = RoleProfile.of(passive(r, "stoneskin"), pool).magnitude();
            assertTrue(m > last && m <= 2 + 1e-9, r + " " + m);
            last = m;
        }
    }

    @Test
    void heldEffectsScaleAndRenew() {
        EffectSpec armour = pool.require(AxisType.BOON, "stoneskin").effects().get(0);
        EffectSpec held = DataBoons.held(armour, 1.5);
        assertEquals(3.0, held.num("amount", 0), 1e-9);
        assertEquals(DataBoons.HELD_SECONDS, held.num("seconds", 0), 1e-9);
        assertEquals(Boolean.TRUE, held.params().get(DataBoons.HELD_FLAG));
        EffectSpec fixed = EffectSpec.of("attribute", "amount", 2);
        assertSame(fixed, DataBoons.scaled(fixed, 3), "nothing named in scales leaves it as written");
    }

    @Test
    void boonsKeepToHeldEffectsAndIntervalRules() {
        String good = """
                {"weight": 2, "provides": ["boon", "boon:stance"],
                 "boon": {"group": "stance", "cost": 0.15, "base": 1, "per_tier": 0.5, "cap": 3},
                 "effects": [{"type": "mob_effect", "effect": "minecraft:night_vision", "target": "self"}],
                 "rules": [{"when": "interval", "if": {"seconds": 6}, "do": [{"type": "cleanse", "target": "self"}]}]}""";
        AxisEntry e = AxisJson.read(AxisType.BOON, "clear_sight", Json.parseObject(good));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.BOON, "clear_sight", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.boon(), back.boon());
        assertEquals(e.rules(), back.rules());

        assertNotNull(boonProblem("""
                {"effects": [{"type": "damage", "share": 0.2}]}"""), "a strike isn't held");
        assertNotNull(boonProblem("""
                {"effects": [{"type": "attribute", "attribute": "minecraft:generic.armor", "amount": 2}]}"""), "held on what it hits");
        assertNotNull(boonProblem("""
                {"effects": [{"type": "attribute", "attribute": "minecraft:generic.armor", "amount": 2, "target": "self",
                              "scales": ["seconds"]}]}"""), "scales a number it doesn't have");
        assertNotNull(boonProblem("""
                {"rules": [{"when": "struck", "do": [{"type": "heal", "target": "self"}]}]}"""),
                "reactive triggers stay with reactive relics");
        assertNotNull(boonProblem("""
                {"boon": {"cost": 0.9}, "effects": [{"type": "resist", "damage": "fire", "target": "self"}]}"""), "too dear");
        assertNotNull(boonProblem("""
                {"boon": {"group": "dance"}, "effects": [{"type": "resist", "damage": "fire", "target": "self"}]}"""));
    }

    private static String boonProblem(String json) {
        return AxisJson.problem(AxisJson.read(AxisType.BOON, "b", Json.parseObject(json)));
    }

    @Test
    void theNewEntriesAreValidAndRoll() {
        Set<String> mods = Set.of("overcharged", "featherweight", "broadened");
        Set<String> boons = Set.of("stoneskin", "sanctuary", "regrowth");
        for (String id : mods) assertNull(AxisJson.problem(pool.require(AxisType.MODIFIER, id)), id);
        for (String id : boons) assertNull(AxisJson.problem(pool.require(AxisType.BOON, id)), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        Set<String> wanted = new HashSet<>(mods);
        wanted.addAll(boons);
        for (long seed = 0; seed < 20000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                rolled.addAll(g.modifiers());
                rolled.add(g.boon());
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
