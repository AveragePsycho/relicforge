package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.Scope;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Alloying's shipped data (rf490): every material's property and the named alloys. Jams (2026-10-22): properties only for
 * pure pieces and named alloys, a plain mix just blends leanings; "we need quite a number of named alloys".
 *
 * <p>Properties are small and each its own: one stat line, a modifier or one rule with a cooldown, a few with a cost. They
 * show in the world by their flash ({@code "cue"}), never in chat. The Fixtures carry none here: their Fixtures perk
 * (the set's, by material) is already theirs.
 *
 * <p>A named alloy's recipe names each material's share: the first part is the base metal (the most units, at least
 * three), so its range starts at a half for two materials and at three eighths for three. Nothing tells a player the
 * recipes; the Smith's Guide fills one in once they have made it.
 */
public final class DefaultAlloys {
    private DefaultAlloys() {}

    /** Gives every material its property. */
    static void properties(Map<String, ArtifactMaterial> m) {
        // --- metals and gems -----------------------------------------------------------------------
        prop(m, "copper", "Conductive", lines(StatLine.fixed("lightning_power", 0.04)), List.of(),
                rule("hit", cond("chance", 0.15, "cooldown", 4), EffectSpec.of("area", "radius", 3, "cue", "storm", "effects",
                        List.of(EffectSpec.of("damage", "share", 0.25, "type", "shock")))));
        prop(m, "iron", "Steadfast", lines(StatLine.fixed("knockback_res", 0.1)), List.of());
        prop(m, "gold", "Gilded", List.of(), mods(ProfileModifier.multiply("cost", 0.95, Scope.anyOf("relic"))),
                rule("kill", cond("chance", 0.15), EffectSpec.of("give", "item", "minecraft:gold_nugget", "count", 1, "top_up", false, "target", "self")));
        prop(m, "diamond", "Unyielding", lines(StatLine.fixed("toughness", 0.04), StatLine.fixed("resistance", 0.02)), List.of());
        prop(m, "netherite", "Fireproof", List.of(), List.of(),
                rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("fire"), "share", 0.3, "seconds", 2, "target", "self",
                        "held", true)));
        prop(m, "amethyst", "Ringing", List.of(), List.of(),
                rule("crit", cond("cooldown", 6), EffectSpec.of("restore", "resource", "mana", "share", 0.05, "cue", "mana")));
        prop(m, "emerald", "Verdant", List.of(), List.of(),
                rule("interval", cond("seconds", 20, "world", "open_sky"), EffectSpec.of("repair", "share", 0.02, "slot", "all", "target", "self")));
        prop(m, "quartz", "Lucid", lines(StatLine.fixed("status_resist", 0.03)), List.of(),
                rule("interval", cond("seconds", 15, "self_effect", "minecraft:blindness"), EffectSpec.of("cleanse", "target", "self")),
                rule("interval", cond("seconds", 15, "self_effect", "minecraft:darkness"), EffectSpec.of("cleanse", "target", "self")));
        prop(m, "relic_shard", "Attuned", List.of(), List.of(), rule("hit", cond("chance", 0.2), EffectSpec.of("add_stacks", "amount", 1)));
        // --- the Facsimiles' -----------------------------------------------------------------------
        prop(m, "facsimile_plate", "Plated", List.of(), List.of(),
                rule("struck", cond("cooldown", 10), EffectSpec.of("ward", "share", 0.2, "seconds", 3, "target", "self")));
        prop(m, "facsimile_sinew", "Sprung", List.of(), List.of(),
                rule("dodge", cond("cooldown", 4), EffectSpec.of("restore", "resource", "stamina", "share", 0.1)));
        prop(m, "facsimile_tooth", "Biting", List.of(), List.of(),
                rule("hit", cond("target", "full_health"), EffectSpec.of("damage", "share", 0.3, "cue", "hunt")));
        prop(m, "facsimile_eye", "Watching", List.of(), List.of(),
                rule("interval", cond("seconds", 20), EffectSpec.of("reveal", "what", "monsters", "radius", 16, "seconds", 4, "target", "self",
                        "cue", "farsight")));
        prop(m, "facsimile_membrane", "Winged", List.of(), List.of(),
                rule("interval", cond("seconds", 1, "self", "airborne"), EffectSpec.of("resist", "damage", List.of("fall"), "share", 0.4,
                        "seconds", 2, "target", "self", "held", true)));
        prop(m, "facsimile_gill", "Gilled", List.of(), List.of(),
                rule("interval", cond("seconds", 5, "self", "underwater"), EffectSpec.of("mob_effect", "effect", "minecraft:water_breathing",
                        "seconds", 7, "amplifier", 0, "target", "self")));
        prop(m, "facsimile_fin", "Finned", List.of(), List.of(),
                rule("interval", cond("seconds", 2, "self", "in_water"), EffectSpec.of("mob_effect", "effect", "minecraft:dolphins_grace",
                        "seconds", 3, "amplifier", 0, "target", "self")));
        prop(m, "facsimile_rib", "Caged", List.of(), List.of(),
                rule("low_health", cond("cooldown", 60), EffectSpec.of("ward", "share", 0.5, "seconds", 6, "target", "self")));
        prop(m, "facsimile_bile", "Corroding", List.of(), List.of(),
                rule("hit", cond("chance", 0.2), EffectSpec.of("shred", "seconds", 4, "amplifier", 0)));
        prop(m, "facsimile_cord", "Tethered", List.of(), List.of(),
                rule("hit", cond("chance", 0.15, "cooldown", 3), EffectSpec.of("pull", "strength", 0.6)));
        prop(m, "facsimile_fang", "Serrated", List.of(), List.of(),
                rule("crit", cond(), EffectSpec.of("later", "seconds", 1, "effects", List.of(EffectSpec.of("damage", "share", 0.3, "cue", "blood")))));
        prop(m, "facsimile_scale", "Sleek", List.of(), List.of(),
                rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("projectile"), "share", 0.12, "seconds", 2,
                        "target", "self", "held", true)));
        prop(m, "facsimile_fluke", "Darting", List.of(), List.of(),
                rule("sprint_start", cond("cooldown", 8), EffectSpec.of("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 0,
                        "target", "self")));
        prop(m, "facsimile_lure", "Luring", List.of(), List.of(),
                rule("hit", cond("target", "unaware"), EffectSpec.of("damage", "share", 0.4, "cue", "deep")));
        prop(m, "facsimile_barbel", "Feeling", List.of(), List.of(),
                rule("interval", cond("seconds", 15, "light_below", 6), EffectSpec.of("reveal", "what", "creatures", "radius", 10, "seconds", 4,
                        "target", "self", "cue", "gloom")));
        prop(m, "megalodon_jaw", "Frenzied", List.of(), List.of(),
                rule("hit", cond("target_health_below", 0.5), EffectSpec.of("damage", "share", 0.25, "cue", "blood")));
        // --- bosses, Mutants and the Blight --------------------------------------------------------
        prop(m, "mutant_carapace", "Hardened", lines(StatLine.fixed("knockback_res", 0.1)), List.of(),
                rule("struck", cond("chance", 0.15), EffectSpec.of("knockback", "strength", 1)));
        prop(m, "mutant_heart", "Heartbound", List.of(), List.of(),
                rule("low_health", cond("cooldown", 120), EffectSpec.of("mend", "share", 1.0, "seconds", 6, "target", "self", "cue", "life")));
        // A trade: it heals, and the Blight's poisons take better.
        prop(m, "blight_ichor", "Hivebound", lines(StatLine.fixed("health_regen", 0.15), StatLine.fixed("status_resist", -0.05)), List.of(),
                rule("kill", cond(), EffectSpec.of("heal", "share", 0.1, "target", "self")));
        prop(m, "leviathan_jaw", "Engulfing", List.of(), List.of(),
                rule("kill", cond("cooldown", 6), EffectSpec.of("area", "radius", 4, "cue", "deep", "effects",
                        List.of(EffectSpec.of("pull", "strength", 0.8)))));
        prop(m, "hegemon_kernel", "Unmade", List.of(), List.of(),
                rule("kill", cond("cooldown", 5), EffectSpec.of("mob_effect", "effect", "minecraft:strength", "seconds", 4, "amplifier", 0,
                        "target", "self", "cue", "void")));
        prop(m, "annex_lattice", "Annexed", lines(StatLine.fixed("element_power", 0.06)), List.of(),
                rule("hit", cond("chance", 0.1, "cooldown", 3), EffectSpec.of("area", "radius", 2.5, "cue", "rune", "effects",
                        List.of(EffectSpec.of("damage", "share", 0.3)))));
        // Mid-game D1: a Sovereign's Regalia, each Aspect's alike: a kill makes those near you kneel.
        for (String id : com.jams.relicforge.core.blight.Regalia.ids())
            prop(m, id, "Crowned", List.of(), List.of(),
                    rule("kill", cond("cooldown", 8), EffectSpec.of("area", "radius", 4, "cue", "gloom", "effects",
                            List.of(EffectSpec.of("knockback", "strength", 1.0), EffectSpec.of("mob_effect", "effect", "minecraft:slowness",
                                    "seconds", 2, "amplifier", 1)))));
        // --- Nether/End step 7: the Plenum's and the Interstice's ------------------------------------------
        prop(m, "mainsteel", "Heavy", lines(StatLine.fixed("knockback_res", 0.15)), List.of(),
                rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("fire"), "share", 0.25, "seconds", 2,
                        "target", "self", "held", true)));
        prop(m, "strand_fibre", "Taut", List.of(), List.of(),
                rule("hit", cond("chance", 0.3, "cooldown", 2), EffectSpec.of("pull", "strength", 0.4)));
        // Step 8: the bosses' materials.
        prop(m, "knot_scale", "Knot-Held", lines(StatLine.fixed("knockback_res", 0.1)), List.of(),
                rule("hit", cond("chance", 0.2, "cooldown", 4), EffectSpec.of("pull", "strength", 0.6)));
        prop(m, "incinerator_ash", "Withering", List.of(), List.of(),
                rule("hit", cond("chance", 0.2, "cooldown", 2), EffectSpec.of("mob_effect", "effect", "minecraft:wither", "seconds", 3, "amplifier", 0)));
        prop(m, "blaze_rod", "Kindled", List.of(), List.of(), rule("hit", cond("chance", 0.15), EffectSpec.of("ignite", "seconds", 3)));
        prop(m, "ghast_tear", "Weeping", List.of(), List.of(),
                rule("low_health", cond("cooldown", 90), EffectSpec.of("mob_effect", "effect", "minecraft:regeneration", "seconds", 5, "amplifier", 1,
                        "target", "self", "cue", "life")));
        prop(m, "magma_cream", "Molten", List.of(), List.of(), rule("struck", cond("chance", 0.2), EffectSpec.of("ignite", "seconds", 3)));
        prop(m, "crying_obsidian", "Crying", List.of(), List.of(),
                rule("struck", cond("cooldown", 15), EffectSpec.of("ward", "share", 0.25, "seconds", 3, "target", "self", "cue", "void")));
        prop(m, "shulker_shell", "Shelled", lines(StatLine.fixed("resistance", 0.03)), List.of());
        prop(m, "chorus_fruit", "Blinking", List.of(), List.of(),
                rule("crit", cond("cooldown", 10), EffectSpec.of("teleport", "to", "behind", "cue", "void")));
        prop(m, "purpur", "Citied", lines(StatLine.fixed("max_mana", 4)), List.of());
        prop(m, "dragon_breath", "Draconic", List.of(), List.of(),
                rule("kill", cond("cooldown", 8), EffectSpec.of("cloud", "radius", 2.5, "seconds", 4, "target", "point", "effects",
                        List.of(EffectSpec.of("damage", "share", 0.2)))));
        prop(m, "phantom_membrane", "Night-Winged", List.of(), List.of(),
                rule("interval", cond("seconds", 1, "self", "airborne"), EffectSpec.of("mob_effect", "effect", "minecraft:slow_falling", "seconds", 2,
                        "amplifier", 0, "target", "self")));
    }

    /** The named alloys. */
    static void alloys(Map<String, ArtifactAlloy> a) {
        // --- metals ------------------------------------------------------------------------------------
        alloy(a, "rose_gold", "Rose Gold", 0xE8A08A, property("rose_gold", "Charming", List.of(), List.of(),
                        rule("struck", cond("chance", 0.15, "cooldown", 10), EffectSpec.of("pacify", "seconds", 4, "cue", "sun"))),
                words("Rose Gold", "Rosegilt"), part(0.5, 0.8, "copper"), part(0.2, 0.5, "gold"));
        alloy(a, "electrum", "Electrum", 0xE6D27A, property("electrum", "Arcing", lines(StatLine.fixed("lightning_power", 0.06)), List.of(),
                        rule("hit", cond("chance", 0.2, "cooldown", 3), EffectSpec.of("area", "radius", 3, "cue", "storm", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.3, "type", "shock"), EffectSpec.of("stun", "seconds", 0.5))))),
                words("Electrum"), part(0.5, 0.8, "gold"), part(0.2, 0.5, "copper"));
        alloy(a, "bell_bronze", "Bell Bronze", 0xB8865A, property("bell_bronze", "Tolling", List.of(), List.of(),
                        rule("crit", cond("cooldown", 8), EffectSpec.of("area", "radius", 4, "cue", "mana", "effects",
                                List.of(EffectSpec.of("confuse", "seconds", 2))))),
                words("Bell Bronze", "Tolling"), part(0.5, 0.8, "copper"), part(0.2, 0.5, "amethyst"));
        alloy(a, "crucible_steel", "Crucible Steel", 0xA9B4BE, property("crucible_steel", "Keen-Edged", lines(StatLine.fixed("armor_pen", 0.06)),
                        List.of(), rule("crit", cond(), EffectSpec.of("shred", "seconds", 4, "amplifier", 0))),
                words("Crucible", "Steel"), part(0.6, 0.9, "iron"), part(0.1, 0.4, "diamond"));
        alloy(a, "damascus", "Damascus", 0x6E6A70, property("damascus", "Watered", lines(StatLine.fixed("crit_damage", 0.1)), List.of(),
                        rule("crit", cond("cooldown", 2), EffectSpec.of("damage", "share", 0.35, "cue", "hunt"))),
                words("Damascus", "Watered"), part(0.5, 0.8, "iron"), part(0.2, 0.5, "netherite"));
        alloy(a, "blacksteel", "Blacksteel", 0x3A3438, property("blacksteel", "Smouldering", lines(StatLine.fixed("melee_damage", 0.05)), List.of(),
                        rule("struck", cond("chance", 0.25), EffectSpec.of("ignite", "seconds", 4))),
                words("Blacksteel"), part(0.5, 0.8, "netherite"), part(0.2, 0.5, "iron"));
        alloy(a, "infernal_gilt", "Infernal Gilt", 0xC9752E, property("infernal_gilt", "Hellfast", lines(StatLine.fixed("fire_power", 0.06)), List.of(),
                        rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("fire"), "share", 0.5, "seconds", 2,
                                "target", "self", "held", true)),
                        rule("hit", cond("chance", 0.2), EffectSpec.of("ignite", "seconds", 3))),
                words("Infernal", "Hellgilt"), part(0.5, 0.8, "netherite"), part(0.2, 0.5, "gold"));
        alloy(a, "black_diamond", "Black Diamond", 0x2E3A44, property("black_diamond", "Adamantine", lines(StatLine.fixed("toughness", 0.06)),
                        List.of(), rule("struck", cond("chance", 0.1, "cooldown", 15), EffectSpec.of("ward", "share", 0.4, "seconds", 4,
                                "target", "self", "cue", "holy"))),
                words("Black Diamond", "Jet"), part(0.5, 0.8, "diamond"), part(0.2, 0.5, "netherite"));
        alloy(a, "patina", "Patina", 0x6FB59A, property("patina", "Weathered", lines(StatLine.fixed("health_regen", 0.15)), List.of(),
                        rule("interval", cond("seconds", 10), EffectSpec.of("heal", "share", 0.05, "target", "self"))),
                words("Patinated", "Verdigrised"), part(0.5, 0.8, "copper"), part(0.2, 0.5, "emerald"));
        alloy(a, "merchants_gold", "Merchant's Gold", 0xD6C35A, property("merchants_gold", "Prosperous", List.of(), List.of(),
                        rule("kill", cond("chance", 0.25), EffectSpec.of("give", "item", "minecraft:gold_nugget", "count", 2, "top_up", false,
                                "target", "self", "cue", "sun"))),
                words("Merchant's", "Tradesgold"), part(0.5, 0.8, "gold"), part(0.2, 0.5, "emerald"));
        alloy(a, "moonsilver", "Moonsilver", 0xC9C3E8, property("moonsilver", "Moonlit", lines(StatLine.fixed("mana_regen", 0.08)), List.of(),
                        rule("hit", cond("world", "night"), EffectSpec.of("damage", "share", 0.3, "cue", "moon"))),
                words("Moonsilver", "Moonlit"), part(0.5, 0.8, "quartz"), part(0.2, 0.5, "amethyst"));
        alloy(a, "sunstone", "Sunstone", 0xF2B84B, property("sunstone", "Sunlit", lines(StatLine.fixed("healing_power", 0.06)), List.of(),
                        rule("hit", cond("world", "day"), EffectSpec.of("damage", "share", 0.25, "cue", "sun"))),
                words("Sunstone", "Sunlit"), part(0.5, 0.8, "gold"), part(0.2, 0.5, "quartz"));
        alloy(a, "starglass", "Starglass", 0x9EC8F0, property("starglass", "Starlit", lines(StatLine.fixed("element_power", 0.05)), List.of(),
                        rule("crit", cond("cooldown", 5), EffectSpec.of("restore", "resource", "mana", "share", 0.08, "cue", "mana"))),
                words("Starglass"), part(0.5, 0.8, "diamond"), part(0.2, 0.5, "amethyst"));
        alloy(a, "prism", "Prism", 0xE6F2FF, property("prism", "Prismatic", List.of(), List.of(),
                        rule("crit", cond("cooldown", 4), EffectSpec.of("area", "radius", 3, "cue", "rune", "effects",
                                List.of(EffectSpec.of("add_stacks", "amount", 1))))),
                words("Prismatic", "Prism"), part(0.375, 0.6, "diamond"), part(0.125, 0.375, "quartz"), part(0.125, 0.375, "amethyst"));
        alloy(a, "tri_bronze", "Tri-Bronze", 0xB07040, property("tri_bronze", "Grounded", lines(StatLine.fixed("lightning_resistance", 0.15)),
                        List.of(), rule("struck", cond("chance", 0.2, "cooldown", 6), EffectSpec.of("area", "radius", 3, "cue", "storm", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.3, "type", "shock"))))),
                words("Tri-Bronze"), part(0.375, 0.6, "copper"), part(0.125, 0.375, "iron"), part(0.125, 0.375, "gold"));
        // --- flesh and bone ------------------------------------------------------------------------------
        alloy(a, "bonesteel", "Bonesteel", 0xD4CAB0, property("bonesteel", "Spined", List.of(), List.of(),
                        rule("struck", cond("chance", 0.2), EffectSpec.of("damage", "share", 0.4, "cue", "blood"))),
                words("Bonesteel", "Ossified"), part(0.5, 0.8, "iron", "netherite"), part(0.2, 0.5, "facsimile_rib", "facsimile_tooth"));
        alloy(a, "sharksteel", "Sharksteel", 0xBFC6C8, property("sharksteel", "Bloodwake", List.of(), List.of(),
                        rule("kill", cond("cooldown", 4), EffectSpec.of("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 0,
                                "target", "self"), EffectSpec.of("heal", "share", 0.1, "target", "self"))),
                words("Sharksteel"), part(0.5, 0.8, "iron", "netherite"), part(0.2, 0.5, "facsimile_fang", "megalodon_jaw"));
        alloy(a, "caustic_iron", "Caustic Iron", 0x9AA04A, property("caustic_iron", "Weeping", List.of(), List.of(),
                        rule("hit", cond("chance", 0.2, "cooldown", 4), EffectSpec.of("cloud", "radius", 2, "seconds", 3, "effects",
                                List.of(EffectSpec.of("mob_effect", "effect", "minecraft:poison", "seconds", 2, "amplifier", 0))))),
                words("Caustic", "Weeping"), part(0.5, 0.8, "iron", "copper"), part(0.2, 0.5, "facsimile_bile"));
        alloy(a, "tethercopper", "Tethercopper", 0xA8584A, property("tethercopper", "Snaring", List.of(), List.of(),
                        rule("hit", cond("chance", 0.12, "cooldown", 5), EffectSpec.of("root", "seconds", 1.5, "cue", "storm"))),
                words("Tethered", "Corded"), part(0.5, 0.8, "copper"), part(0.2, 0.5, "facsimile_cord", "facsimile_sinew"));
        alloy(a, "sinewsilk", "Sinewsilk", 0xB8706A, property("sinewsilk", "Supple", lines(StatLine.fixed("move_speed", 0.03)), List.of(),
                        rule("dodge", cond("cooldown", 3), EffectSpec.of("restore", "resource", "stamina", "share", 0.15))),
                words("Sinewsilk"), part(0.5, 0.8, "facsimile_membrane", "facsimile_sinew"), part(0.2, 0.5, "facsimile_membrane", "facsimile_sinew"));
        alloy(a, "gillmesh", "Gillmesh", 0x8FB2A6, property("gillmesh", "Amphibious", List.of(), List.of(),
                        rule("interval", cond("seconds", 3, "self", "in_water"), EffectSpec.of("mob_effect", "effect", "minecraft:water_breathing",
                                "seconds", 6, "amplifier", 0, "target", "self"), EffectSpec.of("mob_effect", "effect", "minecraft:dolphins_grace",
                                "seconds", 4, "amplifier", 0, "target", "self"))),
                words("Gillmesh", "Amphibious"), part(0.5, 0.8, "facsimile_gill", "facsimile_fin", "facsimile_fluke", "facsimile_scale"),
                part(0.2, 0.5, "facsimile_gill", "facsimile_fin", "facsimile_fluke", "facsimile_scale"));
        alloy(a, "anglerglass", "Anglerglass", 0x8FE8D2, property("anglerglass", "Lamplit", List.of(), List.of(),
                        rule("interval", cond("seconds", 15, "light_below", 8), EffectSpec.of("reveal", "what", "creatures", "radius", 20, "seconds", 5,
                                "target", "self", "cue", "deep"))),
                words("Anglerglass", "Lamplit"), part(0.5, 0.8, "facsimile_lure", "facsimile_eye"), part(0.2, 0.5, "facsimile_lure", "facsimile_eye",
                        "quartz"));
        alloy(a, "gilt_eye", "Gilt Eye", 0xD9C770, property("gilt_eye", "Seeing", lines(StatLine.fixed("crit_chance", 0.03)), List.of(),
                        rule("hit", cond("target", "unaware"), EffectSpec.of("damage", "share", 0.35, "cue", "farsight"))),
                words("Gilt-Eyed", "All-Seeing"), part(0.5, 0.8, "gold"), part(0.2, 0.5, "facsimile_eye"));
        alloy(a, "whisker_bronze", "Whisker Bronze", 0x9E8A5E, property("whisker_bronze", "Rumbling", lines(StatLine.fixed("earth_power", 0.06)),
                        List.of(), rule("landing", cond("cooldown", 6), EffectSpec.of("area", "radius", 3, "cue", "crater", "effects",
                                List.of(EffectSpec.of("knockback", "strength", 1))))),
                words("Whiskered", "Rumbling"), part(0.5, 0.8, "copper", "iron"), part(0.2, 0.5, "facsimile_barbel"));
        alloy(a, "fanged_sinew", "Fanged Sinew", 0xE0C8B0, property("fanged_sinew", "Rending", lines(StatLine.fixed("crit_chance", 0.03)),
                        List.of(), rule("crit", cond("cooldown", 3), EffectSpec.of("mob_effect", "effect", "minecraft:wither", "seconds", 3,
                                "amplifier", 0))),
                words("Rending", "Fanged"), part(0.5, 0.8, "facsimile_tooth", "facsimile_fang"), part(0.2, 0.5, "facsimile_sinew", "facsimile_cord"));
        alloy(a, "grown_plate", "Grown Plate", 0x8A7E6E, property("grown_plate", "Regrowing", lines(StatLine.fixed("health_regen", 0.2)), List.of(),
                        rule("struck", cond("cooldown", 12), EffectSpec.of("mend", "share", 0.4, "seconds", 5, "target", "self", "cue", "life"))),
                words("Grown", "Fleshwrought"), part(0.5, 0.8, "facsimile_plate", "facsimile_scale"), part(0.2, 0.5, "#facsimile"));
        alloy(a, "mutant_plate", "Mutant Plate", 0x6E7A48, property("mutant_plate", "Bulwarked", lines(StatLine.fixed("toughness", 0.05)),
                        List.of(), rule("struck", cond("chance", 0.2), EffectSpec.of("knockback", "strength", 1.5))),
                words("Chitin-Plated", "Bulwarked"), part(0.5, 0.8, "mutant_carapace"), part(0.2, 0.5, "facsimile_plate", "iron"));
        alloy(a, "heartsteel", "Heartsteel", 0x9A3040, property("heartsteel", "Pulsing", List.of(), List.of(),
                        rule("kill", cond(), EffectSpec.of("heal", "share", 0.2, "target", "self", "cue", "life"))),
                words("Heartsteel"), part(0.5, 0.8, "iron", "netherite", "mutant_carapace"), part(0.2, 0.5, "mutant_heart"));
        alloy(a, "apex_ivory", "Apex Ivory", 0xEAE0C4, property("apex_ivory", "Apex", lines(StatLine.fixed("crit_damage", 0.15)), List.of(),
                        rule("crit", cond("target", "large"), EffectSpec.of("damage", "share", 0.4, "cue", "deep"))),
                words("Apex", "Ivory"), part(0.5, 0.8, "megalodon_jaw", "leviathan_jaw"), part(0.2, 0.5, "megalodon_jaw", "leviathan_jaw",
                        "facsimile_fang"));
        alloy(a, "leviathan_iron", "Leviathan Iron", 0x6A7680, property("leviathan_iron", "Undertow", List.of(), List.of(),
                        rule("crit", cond("cooldown", 6), EffectSpec.of("area", "radius", 3, "cue", "deep", "effects",
                                List.of(EffectSpec.of("pull", "strength", 0.8))))),
                words("Undertow", "Leviathan"), part(0.5, 0.8, "iron", "netherite"), part(0.2, 0.5, "leviathan_jaw"));
        // --- the Blight -------------------------------------------------------------------------------
        alloy(a, "hivesteel", "Hivesteel", 0x2A3A34, property("hivesteel", "Swarming", lines(StatLine.fixed("health_regen", 0.1)), List.of(),
                        rule("kill", cond("cooldown", 3), EffectSpec.of("area", "radius", 3, "cue", "gloom", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.4))))),
                words("Hivesteel", "Swarmforged"), part(0.5, 0.8, "iron", "netherite"), part(0.2, 0.5, "blight_ichor"));
        alloy(a, "blighted_chitin", "Blighted Chitin", 0x3E4A30, property("blighted_chitin", "Festering", List.of(), List.of(),
                        rule("struck", cond("chance", 0.25), EffectSpec.of("area", "radius", 3, "cue", "gloom", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.35), EffectSpec.of("mob_effect", "effect", "minecraft:poison", "seconds", 2,
                                        "amplifier", 0))))),
                words("Festering", "Blighted"), part(0.5, 0.8, "mutant_carapace"), part(0.2, 0.5, "blight_ichor"));
        alloy(a, "black_heart", "Black Heart", 0x3A1A22, property("black_heart", "Undying", List.of(), List.of(),
                        rule("low_health", cond("cooldown", 180), EffectSpec.of("undying", "seconds", 5, "health", 0.25, "target", "self", "cue", "gloom"))),
                words("Black-Hearted", "Undying"), part(0.5, 0.8, "mutant_heart"), part(0.2, 0.5, "blight_ichor"));
        alloy(a, "unmade_glass", "Unmade Glass", 0x7FA8E0, property("unmade_glass", "Vanishing", List.of(), List.of(),
                        rule("kill", cond("cooldown", 10), EffectSpec.of("mob_effect", "effect", "minecraft:invisibility", "seconds", 3, "amplifier", 0,
                                "target", "self", "cue", "void"))),
                words("Unmade", "Hollowglass"), part(0.5, 0.8, "diamond", "quartz"), part(0.2, 0.5, "hegemon_kernel"));
        alloy(a, "hegemony", "Hegemony", 0x6FC4FF, property("hegemony", "Sovereign", lines(StatLine.fixed("element_power", 0.08)), List.of(),
                        rule("kill", cond("cooldown", 4), EffectSpec.of("area", "radius", 4, "cue", "void", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.5))))),
                words("Hegemonic", "Sovereign"), part(0.5, 0.8, "annex_lattice", "hegemon_kernel"), part(0.2, 0.5, "annex_lattice", "hegemon_kernel"));
        alloy(a, "lattice_steel", "Lattice Steel", 0x9AD0F0, property("lattice_steel", "Gridded", lines(StatLine.fixed("resistance", 0.04)),
                        List.of(), rule("struck", cond("chance", 0.15, "cooldown", 8), EffectSpec.of("ward", "share", 0.4, "seconds", 4, "target", "self",
                                "cue", "rune"))),
                words("Lattice-Steel", "Gridded"), part(0.5, 0.8, "annex_lattice"), part(0.2, 0.5, "iron", "netherite", "diamond"));
        // Mid-game D1: any Sovereign's Regalia let down with ichor.
        alloy(a, "usurpers_gold", "Usurper's Gold", 0x8A7A3A, property("usurpers_gold", "Usurping", lines(StatLine.fixed("might", 3)), List.of(),
                        rule("kill", cond("cooldown", 5), EffectSpec.of("heal", "share", 0.12, "target", "self", "cue", "gloom"))),
                words("Usurping", "Throne-Cast"), part(0.5, 0.8, com.jams.relicforge.core.blight.Regalia.ids().toArray(new String[0])),
                part(0.2, 0.5, "blight_ichor"));
        // --- the Backrooms' Fixtures ----------------------------------------------------------------------
        alloy(a, "fluorescent", "Fluorescent", 0xE8E4B0, property("fluorescent", "Humming", lines(StatLine.fixed("status_resist", 0.05)), List.of(),
                        rule("interval", cond("seconds", 20), EffectSpec.of("reveal", "what", "monsters", "radius", 12, "seconds", 4, "target", "self",
                                "cue", "farsight"))),
                words("Fluorescent", "Humming"), part(0.5, 0.8, "ceiling_tile_scrap"), part(0.2, 0.5, "iron", "copper", "quartz"));
        alloy(a, "high_beam_glass", "High-Beam Glass", 0xF6EAB0, property("high_beam_glass", "Dazzling", List.of(), List.of(),
                        rule("hit", cond("light_below", 8, "cooldown", 6), EffectSpec.of("confuse", "seconds", 2, "cue", "sun"))),
                words("Dazzling", "High-Beam"), part(0.5, 0.8, "headlight_lens"), part(0.2, 0.5, "quartz", "diamond"));
        alloy(a, "boiler_brass", "Boiler Brass", 0xC08A48, property("boiler_brass", "Venting", List.of(), List.of(),
                        rule("struck", cond("cooldown", 10), EffectSpec.of("cloud", "radius", 2, "seconds", 3, "effects",
                                List.of(EffectSpec.of("confuse", "seconds", 1), EffectSpec.of("ignite", "seconds", 1))))),
                words("Boiler-Brass", "Venting"), part(0.5, 0.8, "pressure_gauge"), part(0.2, 0.5, "copper", "gold"));
        alloy(a, "chlorine", "Chlorine", 0xE87068, property("chlorine", "Buoyant", List.of(), List.of(),
                        rule("interval", cond("seconds", 2, "self", "in_water"), EffectSpec.of("mob_effect", "effect", "minecraft:dolphins_grace",
                                "seconds", 3, "amplifier", 0, "target", "self"), EffectSpec.of("cleanse", "target", "self"))),
                words("Chlorinated", "Lane-Lined"), part(0.5, 0.8, "lane_rope_float"), part(0.2, 0.5, "facsimile_scale", "facsimile_fin", "facsimile_gill"));
        alloy(a, "porcelain", "Porcelain", 0xF0E2D4, property("porcelain", "Posed", List.of(), List.of(),
                        rule("dodge", cond("cooldown", 15), EffectSpec.of("images", "count", 2, "seconds", 5, "target", "self"))),
                words("Porcelain", "Posed"), part(0.5, 0.8, "mannequin_hand"), part(0.2, 0.5, "quartz"));
        alloy(a, "room_service", "Room Service", 0xD0A850, property("room_service", "Complimentary", List.of(), List.of(),
                        rule("kill", cond("chance", 0.1), EffectSpec.of("give", "item", "minecraft:bread", "count", 1, "top_up", false, "target", "self")),
                        rule("interval", cond("seconds", 10, "still_for", 3), EffectSpec.of("heal", "share", 0.08, "target", "self"))),
                words("Turned-Down", "Room-Service"), part(0.5, 0.8, "hotel_room_key"), part(0.2, 0.5, "gold"));
        alloy(a, "hall_pass", "Hall Pass", 0x9AA4AC, property("hall_pass", "Excused", List.of(), List.of(),
                        rule("sprint_start", cond("cooldown", 10), EffectSpec.of("mob_effect", "effect", "minecraft:speed", "seconds", 5, "amplifier", 0,
                                "target", "self"))),
                words("Excused", "Hall-Pass"), part(0.5, 0.8, "locker_key"), part(0.2, 0.5, "iron", "copper"));
        alloy(a, "overdue", "Overdue", 0xD8C8A0, property("overdue", "Annotated", lines(StatLine.fixed("intellect", 2)),
                        mods(ProfileModifier.multiply("cooldown", 0.95, Scope.ALL))),
                words("Annotated", "Overdue"), part(0.5, 0.8, "library_card"), part(0.2, 0.5, "amethyst", "quartz"));
        alloy(a, "filter_bone", "Filter Bone", 0x4A443C, property("filter_bone", "Filter-Fed", List.of(), List.of(),
                        rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("drowning"), "share", 0.6, "seconds", 2,
                                "target", "self", "held", true))),
                words("Filter-Bone", "Baleen"), part(0.5, 0.8, "leviathan_baleen"), part(0.2, 0.5, "facsimile_rib", "leviathan_jaw", "megalodon_jaw"));
        alloy(a, "abyssal_brass", "Abyssal Brass", 0x8A6A40, property("abyssal_brass", "Pressurised", lines(StatLine.fixed("water_power", 0.06)),
                        List.of(), rule("interval", cond("seconds", 5, "self", "underwater"), EffectSpec.of("mob_effect", "effect",
                                "minecraft:night_vision", "seconds", 16, "amplifier", 0, "target", "self"))),
                words("Abyssal", "Deep-Gauged"), part(0.5, 0.8, "pressure_gauge"), part(0.2, 0.5, "leviathan_baleen"));
        alloy(a, "staff_alloy", "Staff Alloy", 0xB0A890, property("staff_alloy", "On the Clock", List.of(), List.of(),
                        rule("hit", cond("dimension", "relicforge:backrooms"), EffectSpec.of("damage", "share", 0.2))),
                words("Staff", "Clocked-In"), part(0.375, 0.6, "#fixtures"), part(0.125, 0.375, "#fixtures"), part(0.125, 0.375, "#fixtures"));
        // --- Nether/End step 7: Mainsteel and strand fibre ------------------------------------------------------
        alloy(a, "firebox_steel", "Firebox Steel", 0xB0552A, property("firebox_steel", "Stoked", lines(StatLine.fixed("fire_power", 0.06)), List.of(),
                        rule("hit", cond("chance", 0.25), EffectSpec.of("ignite", "seconds", 4)),
                        rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("fire"), "share", 0.4, "seconds", 2,
                                "target", "self", "held", true))),
                words("Firebox", "Stoked"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "blaze_rod"));
        alloy(a, "weeping_steel", "Weeping Steel", 0x9CB4B8, property("weeping_steel", "Mourning", lines(StatLine.fixed("health_regen", 0.2)),
                        List.of(), rule("low_health", cond("cooldown", 60), EffectSpec.of("heal", "share", 0.25, "target", "self", "cue", "life"))),
                words("Weeping", "Mourning"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "ghast_tear"));
        alloy(a, "slag_iron", "Slag Iron", 0x5A3A2A, property("slag_iron", "Clinkered", lines(StatLine.fixed("toughness", 0.05)), List.of(),
                        rule("struck", cond("chance", 0.25), EffectSpec.of("area", "radius", 2.5, "cue", "crater", "effects",
                                List.of(EffectSpec.of("ignite", "seconds", 3), EffectSpec.of("knockback", "strength", 0.8))))),
                words("Slag", "Clinkered"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "magma_cream"));
        alloy(a, "sealed_main", "Sealed Main", 0x3E2E52, property("sealed_main", "Pressure-Sealed", lines(StatLine.fixed("knockback_res", 0.2)),
                        List.of(), rule("struck", cond("cooldown", 12), EffectSpec.of("ward", "share", 0.4, "seconds", 4, "target", "self", "cue", "void"))),
                words("Sealed", "Pressure-Tight"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "crying_obsidian"));
        alloy(a, "boiler_plate", "Boiler Plate", 0x8A6E5A, property("boiler_plate", "Blowdown", List.of(), List.of(),
                        rule("struck", cond("cooldown", 8), EffectSpec.of("area", "radius", 3, "cue", "storm", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.3, "type", "steam"), EffectSpec.of("knockback", "strength", 1.0))))),
                words("Boiler-Plate", "Venting"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "netherite", "iron"));
        alloy(a, "shellweave", "Shellweave", 0x9E7FA0, property("shellweave", "Lifting", lines(StatLine.fixed("resistance", 0.03)), List.of(),
                        rule("struck", cond("chance", 0.2, "cooldown", 6), EffectSpec.of("mob_effect", "effect", "minecraft:levitation", "seconds", 1,
                                "amplifier", 1, "cue", "void"))),
                words("Shellweave", "Lifting"), part(0.5, 0.8, "strand_fibre"), part(0.2, 0.5, "shulker_shell"));
        alloy(a, "chorus_weave", "Chorus Weave", 0x9A78B0, property("chorus_weave", "Unbound", lines(StatLine.fixed("spatial_power", 0.05)),
                        List.of(), rule("crit", cond("cooldown", 6), EffectSpec.of("teleport", "to", "behind", "cue", "void"))),
                words("Chorus-Woven", "Unbound"), part(0.5, 0.8, "strand_fibre"), part(0.2, 0.5, "chorus_fruit"));
        alloy(a, "city_cord", "City Cord", 0xB08AB4, property("city_cord", "Citied", lines(StatLine.fixed("max_mana", 6)), List.of(),
                        rule("kill", cond("cooldown", 6), EffectSpec.of("restore", "resource", "mana", "share", 0.1, "cue", "mana"))),
                words("City-Corded", "Purpur-Spun"), part(0.5, 0.8, "strand_fibre"), part(0.2, 0.5, "purpur"));
        alloy(a, "breath_line", "Breath Line", 0xB060C0, property("breath_line", "Lingering", lines(StatLine.fixed("void_power", 0.06)), List.of(),
                        rule("hit", cond("chance", 0.15, "cooldown", 4), EffectSpec.of("cloud", "radius", 2, "seconds", 3, "target", "point", "effects",
                                List.of(EffectSpec.of("damage", "share", 0.2))))),
                words("Breath-Lined", "Draconic"), part(0.5, 0.8, "strand_fibre"), part(0.2, 0.5, "dragon_breath"));
        alloy(a, "night_rigging", "Night Rigging", 0xA8B8B0, property("night_rigging", "Rigged", lines(StatLine.fixed("move_speed", 0.04)), List.of(),
                        rule("interval", cond("seconds", 1, "self", "airborne"), EffectSpec.of("mob_effect", "effect", "minecraft:slow_falling", "seconds", 2,
                                "amplifier", 0, "target", "self")),
                        rule("hit", cond("self", "airborne"), EffectSpec.of("pull", "strength", 0.6))),
                words("Rigged", "Night-Strung"), part(0.5, 0.8, "strand_fibre"), part(0.2, 0.5, "phantom_membrane"));
        alloy(a, "spliced_steel", "Spliced Steel", 0x8A8E96, property("spliced_steel", "Spliced", lines(StatLine.fixed("knockback_res", 0.1)), List.of(),
                        rule("hit", cond("chance", 0.2, "cooldown", 3), EffectSpec.of("link", "mode", "echo", "share", 0.3, "seconds", 6))),
                words("Spliced", "Strand-Bound"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "strand_fibre"));
        alloy(a, "glue_glass", "Glue Glass", 0xC8CCE0, property("glue_glass", "Between", lines(StatLine.fixed("element_power", 0.05)), List.of(),
                        rule("struck", cond("chance", 0.15, "cooldown", 10), EffectSpec.of("teleport", "to", "unseen", "cue", "void"))),
                words("Glue-Glass", "Between"), part(0.5, 0.8, "strand_fibre"), part(0.2, 0.5, "shulker_shell", "chorus_fruit"), part(0.1, 0.3, "dragon_breath"));
        // --- Nether/End step 8: the bosses' materials ----------------------------------------------------------
        alloy(a, "incinerator_steel", "Incinerator Steel", 0x4A3A36, property("incinerator_steel", "Grate-Forged", lines(StatLine.fixed("fire_power", 0.05)),
                        List.of(), rule("hit", cond("chance", 0.25, "cooldown", 2), EffectSpec.of("mob_effect", "effect", "minecraft:wither", "seconds", 4,
                                "amplifier", 0)),
                        rule("interval", cond("seconds", 1), EffectSpec.of("resist", "damage", List.of("fire"), "share", 0.5, "seconds", 2,
                                "target", "self", "held", true))),
                words("Incinerator", "Grate-Forged"), part(0.5, 0.8, "mainsteel"), part(0.2, 0.5, "incinerator_ash"));
        alloy(a, "keeper_mail", "Keeper's Mail", 0x6A4A86, property("keeper_mail", "Knot-Tied", lines(StatLine.fixed("spatial_power", 0.06)), List.of(),
                        rule("struck", cond("cooldown", 12), EffectSpec.of("teleport", "to", "unseen", "cue", "void")),
                        rule("hit", cond("chance", 0.2, "cooldown", 4), EffectSpec.of("pull", "strength", 0.8))),
                words("Keeper's", "Knot-Tied"), part(0.5, 0.8, "knot_scale"), part(0.2, 0.5, "strand_fibre"), part(0.1, 0.3, "dragon_breath"));    }

    // --- builders ---------------------------------------------------------------------------------------

    private static void prop(Map<String, ArtifactMaterial> m, String id, String name, List<StatLine> stats, List<ProfileModifier> mods,
                             MotifRule... rules) {
        ArtifactMaterial a = m.get(id);
        if (a != null) m.put(id, a.withProperty(property(id, name, stats, mods, rules)));
    }

    private static ArtifactProperty property(String id, String name, List<StatLine> stats, List<ProfileModifier> mods, MotifRule... rules) {
        return new ArtifactProperty(id, name, stats, mods, List.of(rules));
    }

    private static void alloy(Map<String, ArtifactAlloy> a, String id, String name, int tint, ArtifactProperty property, List<String> words,
                              ArtifactAlloy.Part... parts) {
        a.put(id, new ArtifactAlloy(id, name, List.of(parts), property, words, tint));
    }

    private static ArtifactAlloy.Part part(double min, double max, String... materials) {
        return new ArtifactAlloy.Part(List.of(materials), min, max);
    }

    private static List<String> words(String... w) {
        return List.of(w);
    }

    private static List<StatLine> lines(StatLine... l) {
        return List.of(l);
    }

    private static List<ProfileModifier> mods(ProfileModifier... m) {
        return List.of(m);
    }

    private static Map<String, Object> cond(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
        return out;
    }

    private static MotifRule rule(String when, Map<String, Object> conds, EffectSpec... actions) {
        return new MotifRule(when, conds, List.of(actions));
    }
}
