package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.DataBoons;
import com.jams.relicforge.core.role.RoleProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.jams.relicforge.core.RulesFixture.*;
import static org.junit.jupiter.api.Assertions.*;

/** rf213: modifiers that are only number changes and boons written as held effects and interval rules; effects checked at load. */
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
        assertEquals(CastProfile.of(over, bare).damage() * factor("overcharged", "damage"), CastProfile.of(over, pool).damage(), 1e-6);
        assertEquals(CastProfile.of(over, bare).cooldownTicks() * factor("overcharged", "cooldown"), CastProfile.of(over, pool).cooldownTicks(), 1.0);
        RelicGenome light = bolt(List.of("featherweight"));
        assertEquals(CastProfile.of(light, bare).cost() * factor("featherweight", "cost"), CastProfile.of(light, pool).cost(), 1e-6);
        assertEquals(CastProfile.of(light, bare).damage() * factor("featherweight", "damage"), CastProfile.of(light, pool).damage(), 1e-6);
    }

    /** What the modifier's own tweaks multiply {@code stat} by. */
    private double factor(String modifier, String stat) {
        double f = 1;
        for (ProfileModifier m : pool.require(AxisType.MODIFIER, modifier).tweaks()) if (m.stat().equals(stat)) f *= m.multiply();
        assertNotEquals(1, f, modifier + " tweaks " + stat);
        return f;
    }

    @Test
    void aDatapackModifierReadsAndIsValidated() {
        String json = """
                {"weight": 3, "requires_any": ["projectile"],
                 "tweaks": [{"stat": "targets", "add": 1}, {"stat": "damage", "multiply": 0.75}]}""";
        AxisEntry e = AxisJson.read(AxisType.MODIFIER, "scatter", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        assertEquals(2, e.tweaks().size());
        assertNotNull(AxisJson.problem(e.withTweaks(List.of(ProfileModifier.multiply("dmg", 2, null)))), "unknown stat");
        assertNotNull(AxisJson.problem(e.withTweaks(List.of(ProfileModifier.multiply("damage", -1, null)))), "negative multiply");
    }

    @Test
    void dataBoonsAreKnownAndGrowWithRarity() {
        assertTrue(Boons.isData("stoneskin") && Boons.isData("sanctuary") && Boons.isData("regrowth"));
        assertFalse(Boons.isData("dash"));
        assertTrue(Boons.get("stoneskin").orElseThrow().physical());
        assertEquals(pool.require(AxisType.BOON, "sanctuary").boon().cost(), Boons.get("sanctuary").orElseThrow().cost(), 1e-9,
                "its own block's cost");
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

    /** Effects written wrong, or aimed where they can't act, are refused at load; written right, they pass. */
    @Test
    void misspeltOrMisplacedEffectsAreRefused() {
        List<Case> cases = List.of(
                // rf218: weather and time of day
                ok(EffectSpec.of("weather", "to", "thunder", "seconds", 60)),
                bad(EffectSpec.of("weather", "to", "snow")),
                bad(EffectSpec.of("weather")),
                bad(EffectSpec.of("weather", "to", "rain", "seconds", 6000)),
                ok(EffectSpec.of("time", "to", "dusk")),
                ok(EffectSpec.of("time", "hours", -6, "seconds", 20)),
                bad(EffectSpec.of("time", "to", "evening")),
                bad(EffectSpec.of("time")),
                bad(EffectSpec.of("time", "to", "noon", "hours", 2)),
                bad(EffectSpec.of("time", "hours", 48)),
                bad(EffectSpec.of("time", "to", "noon", "seconds", 9999)),
                // rf204: summon, set_block, attribute and teleport
                ok(EffectSpec.of("summon", "entity", "minecraft:wolf", "count", 2)),
                bad(EffectSpec.of("summon")),
                bad(EffectSpec.of("summon", "entity", "minecraft:falling_block")),
                bad(EffectSpec.of("summon", "entity", "minecraft:chest_boat")),
                ok(EffectSpec.of("summon", "entity", "minecraft:lightning_bolt")),
                ok(EffectSpec.of("set_block", "block", "minecraft:packed_ice", "shape", "floor", "replace", List.of("water", "#minecraft:leaves"))),
                ok(EffectSpec.of("set_block")),
                bad(EffectSpec.of("set_block", "shape", "pyramid")),
                bad(EffectSpec.of("set_block", "block", "Stone")),
                bad(EffectSpec.of("set_block", "replace", "Grass Block")),
                ok(EffectSpec.of("attribute", "attribute", "forge:entity_reach", "amount", 2)),
                bad(EffectSpec.of("attribute", "amount", 2)),
                bad(EffectSpec.of("attribute", "attribute", "minecraft:generic.armor", "operation", "divide")),
                ok(EffectSpec.of("teleport", "to", "behind")),
                bad(EffectSpec.of("teleport", "to", "home")),
                // rf209: resist, guard and link
                ok(EffectSpec.of("resist", "damage", List.of("fire", "#minecraft:is_projectile", "minecraft:cactus", "shock"))),
                bad(EffectSpec.of("resist")),
                bad(EffectSpec.of("resist", "damage", List.of("flames"))),
                bad(EffectSpec.of("resist", "damage", List.of("minecraft:in fire"))),
                bad(EffectSpec.of("resist", "damage", "fire", "share", 1.5)),
                ok(EffectSpec.of("resist", "damage", "fire", "share", -0.5)),
                bad(EffectSpec.of("guard", "target", "self")),
                ok(EffectSpec.of("guard", "target", "allies")),
                bad(EffectSpec.of("link", "mode", "mirror")),
                bad(EffectSpec.of("link", "share", 0)),
                // rf220: steal, transmute, enchant, repair and give
                ok(EffectSpec.of("steal", "mode", "pickpocket")),
                bad(EffectSpec.of("steal", "mode", "mug")),
                bad(EffectSpec.of("steal", "target", "self")),
                ok(EffectSpec.of("transmute", "smelt", true)),
                bad(EffectSpec.of("transmute")),
                bad(EffectSpec.of("transmute", "smelt", true, "into", Map.of("a", "b"))),
                bad(EffectSpec.of("transmute", "into", Map.of("stone", "#minecraft:logs"))),
                bad(EffectSpec.of("transmute", "smelt", true, "radius", 40)),
                ok(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness", "level", 3, "target", "self")),
                bad(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness")),
                bad(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness", "level", 9, "target", "self")),
                bad(EffectSpec.of("enchant", "level", 1, "target", "self")),
                bad(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness", "slot", "feet", "target", "self")),
                ok(EffectSpec.of("repair", "share", 0.2, "slot", "armor", "target", "allies")),
                bad(EffectSpec.of("repair", "share", 0.2)),
                bad(EffectSpec.of("repair", "share", 2, "target", "self")),
                ok(EffectSpec.of("give", "item", "minecraft:torch", "count", 16, "target", "self")),
                bad(EffectSpec.of("give", "item", "minecraft:torch", "count", 64, "target", "self")),
                // rf223: taunt, pacify, tame and shapes
                ok(EffectSpec.of("taunt", "seconds", 8)),
                bad(EffectSpec.of("taunt", "seconds", 80)),
                bad(EffectSpec.of("taunt", "target", "self")),
                ok(EffectSpec.of("pacify")),
                bad(EffectSpec.of("pacify", "seconds", 0)),
                ok(EffectSpec.of("tame", "chance", 0.25)),
                bad(EffectSpec.of("tame", "chance", 2)),
                ok(EffectSpec.of("shape", "entity", "minecraft:spider", "target", "self")),
                bad(EffectSpec.of("shape", "entity", "minecraft:spider")),
                bad(EffectSpec.of("shape", "target", "self")),
                bad(EffectSpec.of("shape", "entity", "ender_dragon", "target", "self")),
                bad(EffectSpec.of("shape", "entity", "minecraft:spider", "seconds", 9000, "target", "self")),
                bad(EffectSpec.of("shape", "entity", "minecraft:spider", "ignored_by", List.of("Big Spiders"), "target", "self")),
                // rf225: reveal, scry, decoys and mirror images
                ok(EffectSpec.of("reveal", "what", "monsters", "radius", 40, "target", "self")),
                bad(EffectSpec.of("reveal", "what", "monsters")),
                bad(EffectSpec.of("reveal", "what", "ghosts", "target", "self")),
                bad(EffectSpec.of("reveal", "what", "ores", "radius", 40, "target", "self")),
                bad(EffectSpec.of("reveal", "what", "blocks", "target", "self")),
                bad(EffectSpec.of("reveal", "what", "ores", "blocks", List.of("chest"), "target", "self")),
                bad(EffectSpec.of("reveal", "what", "blocks", "blocks", List.of("Big Chest"), "target", "self")),
                bad(EffectSpec.of("reveal", "seconds", 600, "target", "self")),
                ok(EffectSpec.of("scry", "seconds", 10)),
                bad(EffectSpec.of("scry", "seconds", 60)),
                bad(EffectSpec.of("scry", "target", "self")),
                ok(EffectSpec.of("decoy", "target", "point", "hits", 3)),
                ok(EffectSpec.of("decoy", "target", "self")),
                bad(EffectSpec.of("decoy")),
                bad(EffectSpec.of("decoy", "target", "point", "hits", 0)),
                bad(EffectSpec.of("decoy", "target", "point", "radius", 50)),
                ok(EffectSpec.of("images", "count", 5, "target", "self")),
                bad(EffectSpec.of("images", "count", 9, "target", "self")),
                bad(EffectSpec.of("images", "target", "allies")),
                // rf226: mend, undying and revive
                ok(EffectSpec.of("mend", "share", 0.5, "seconds", 6, "target", "allies")),
                ok(EffectSpec.of("mend")),
                bad(EffectSpec.of("mend", "target", "point")),
                bad(EffectSpec.of("mend", "seconds", 90)),
                bad(EffectSpec.of("mend", "share", 0)),
                ok(EffectSpec.of("undying", "target", "self")),
                bad(EffectSpec.of("undying", "health", 1.5, "target", "self")),
                bad(EffectSpec.of("undying", "seconds", 600, "target", "self")),
                ok(EffectSpec.of("revive", "target", "point")),
                ok(EffectSpec.of("revive", "target", "self", "radius", 6)),
                bad(EffectSpec.of("revive")),
                bad(EffectSpec.of("revive", "target", "point", "window", 900)),
                bad(EffectSpec.of("revive", "target", "point", "radius", 30)),
                // rf236: press gates, on a payload's own effects only
                ok(EffectSpec.of("root", "input", "hold")),
                ok(EffectSpec.of("root", "step", 3)),
                bad(EffectSpec.of("root", "input", "double_tap")),
                bad(EffectSpec.of("root", "step", 4)),
                bad(EffectSpec.of("damage", "share", 1, "input", "hold")),
                bad(EffectSpec.of("area", "radius", 3, "effects", List.of(EffectSpec.of("root", "input", "hold")))),
                ok(EffectSpec.of("aim", "range", 40, "window", 4)),
                bad(EffectSpec.of("aim", "range", 200)),
                bad(EffectSpec.of("aim", "window", 30)));
        assertCases(cases);
        for (Case c : cases) assertTrue(Primitives.known(((EffectSpec) c.input()).type()), c.input().toString());
        assertTrue(Primitives.known("recall"));
        AxisEntry motif = new AxisEntry("m", AxisType.MOTIF, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(),
                List.of(), List.of(), List.of(MotifRule.of("cast", Map.of(), EffectSpec.of("root", "input", "hold"))), "");
        assertNotNull(AxisJson.problem(motif), "a motif's rules have no press of their own");
    }
}
