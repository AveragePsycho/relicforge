package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.role.DataBoons;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The sigils the mod ships (rf270), written out with the artifact pool by ExportShippedData. Everything is the
 * artifact effect language: gear rules fire at the stone's rank, relic rules and modifiers go into the wearer's
 * relic book, and "invoke" rules answer the Invoke Sigil key. Twists add to a sigil; Blighted sigils carry costs.
 *
 * <p>Plain sigils come from the hardest fights (Hegemons, Mutants, Hold Hearts' vaults); Blighted ones only from the
 * Annex ({@code relicforge:gameplay/sigils_annex}).
 */
public final class DefaultSigils {
    private DefaultSigils() {}

    private static final Set<ArtifactCategory> WEAPON = EnumSet.of(ArtifactCategory.WEAPON);
    private static final Set<ArtifactCategory> ARMOR = EnumSet.of(ArtifactCategory.ARMOR);
    private static final Set<ArtifactCategory> TRINKET = EnumSet.of(ArtifactCategory.TRINKET);
    private static final Set<ArtifactCategory> WEAPON_TRINKET = EnumSet.of(ArtifactCategory.WEAPON, ArtifactCategory.TRINKET);
    private static final Set<ArtifactCategory> ARMOR_TRINKET = EnumSet.of(ArtifactCategory.ARMOR, ArtifactCategory.TRINKET);
    private static final Set<ArtifactCategory> WEAPON_ARMOR = EnumSet.of(ArtifactCategory.WEAPON, ArtifactCategory.ARMOR);
    /** Every melee weapon (the bow can't grow, and is no hammer). */
    private static final Set<ArtifactKind> MELEE = EnumSet.of(ArtifactKind.BLADE, ArtifactKind.BATTLEAXE, ArtifactKind.HAMMER,
            ArtifactKind.SPEAR, ArtifactKind.DAGGER, ArtifactKind.GREATSWORD, ArtifactKind.KATANA, ArtifactKind.RAPIER,
            ArtifactKind.SCYTHE, ArtifactKind.MACE, ArtifactKind.POLEARM, ArtifactKind.STAFF, ArtifactKind.CLAWS);
    private static final Set<ArtifactKind> ANY = Set.of();

    public static void create(Map<String, SigilDef> s) {
        // --- weapons ---------------------------------------------------------------------------
        // The weapon grows at will: Invoke Sigil toggles it (sigil.SigilPowers): bigger, harder, longer, slower, and
        // every swing carves the ground around what it hits.
        sigil(s, new B("colossus", "Sigil of the Colossus", 4, Rarity.UNCOMMON, WEAPON, MELEE, 0x8A6A48)
                .stats(StatLine.of("might", 2, 4))
                .power("grow", "damage", 0.5, "reach", 1.5, "speed", -0.2, "sweep", 3.0, "share", 0.45)
                .twist("quaking", "Quaking", 4, List.of(), List.of(), List.of(rule("crit", cond(),
                        area(3, fx("launch", "strength", 1.1), fx("damage", "share", 0.4)))), List.of())
                .twist("toppling", "Toppling", 4, List.of(), List.of(), List.of(rule("kill", cond(),
                        area(4, fx("knockback", "strength", 1.6), fx("root", "seconds", 1.5)))), List.of())
                .twist("unbowed", "Unbowed", 3, List.of(StatLine.of("knockback_res", 0.1, 0.2), StatLine.of("toughness", 1, 2)),
                        List.of(), List.of(), List.of()));

        // Potent poisons: Poison III on most hits, Wither on crits.
        sigil(s, new B("venom", "Sigil of Venom", 6, Rarity.COMMON, WEAPON, ANY, 0x5FA83A)
                .gear(rule("hit", cond("chance", 0.5), fx("mob_effect", "effect", "minecraft:poison", "seconds", 6, "amplifier", 2)),
                        rule("crit", cond(), fx("mob_effect", "effect", "minecraft:wither", "seconds", 5, "amplifier", 1)))
                .twist("spreading", "Spreading", 4, List.of(), List.of(), List.of(rule("kill", cond(),
                        area(4, fx("mob_effect", "effect", "minecraft:poison", "seconds", 6, "amplifier", 1)))), List.of())
                .twist("paralytic", "Paralytic", 3, List.of(), List.of(), List.of(rule("hit", cond("chance", 0.15),
                        fx("root", "seconds", 1.5))), List.of())
                .twist("corroding", "Corroding", 3, List.of(), List.of(), List.of(rule("hit", cond("chance", 0.3),
                        fx("shred", "seconds", 4, "amplifier", 1))), List.of())
                .twist("virulent", "Virulent", 3, List.of(), List.of(), List.of(rule("hit", cond("target_effect", "minecraft:poison"),
                        fx("vulnerable", "seconds", 3, "amplifier", 1))), List.of()));

        sigil(s, new B("executioner", "Sigil of the Executioner", 5, Rarity.UNCOMMON, WEAPON, ANY, 0x7A1E22)
                .gear(rule("hit", cond("target_health_below", 0.3, "target", "!boss"), fx("damage", "share", 1.0)),
                        rule("kill", cond(), fx("restore", "resource", "stamina", "share", 0.25), fx("heal", "share", 0.2, "target", "self")))
                .twist("grim", "Grim", 4, List.of(), List.of(), List.of(rule("kill", cond(), area(5, fx("fear", "seconds", 3)))), List.of())
                .twist("merciless", "Merciless", 4, List.of(StatLine.of("crit_damage", 0.1, 0.2)), List.of(), List.of(), List.of()));

        sigil(s, new B("tempest", "Sigil of the Tempest", 5, Rarity.UNCOMMON, WEAPON, ANY, 0x9FC8FF)
                .stats(StatLine.of("lightning_power", 0.08, 0.15))
                .gear(rule("crit", cond("cooldown", 1.5), fx("summon", "entity", "minecraft:lightning_bolt", "count", 1, "spare_caster", true)),
                        rule("hit", cond("chance", 0.2), area(2.5, fx("damage", "share", 0.4),
                                fx("mob_effect", "effect", "minecraft:slowness", "seconds", 2, "amplifier", 1))))
                .twist("thundering", "Thundering", 3, List.of(), List.of(), List.of(rule("kill", cond("world", "thunder"),
                        fx("summon", "entity", "minecraft:lightning_bolt", "count", 2, "spare_caster", true))), List.of())
                .twist("galvanic", "Galvanic", 4, List.of(), List.of(ProfileModifier.multiply("damage", 1.15, Scope.anyOf("element:lightning"))),
                        List.of(), List.of()));

        // Combo: every few seconds a weapon blow fires your selected relic at what it hit.
        sigil(s, new B("spellblade", "Sigil of the Spellblade", 4, Rarity.RARE, WEAPON, MELEE, 0x6F5BD8)
                .stats(StatLine.of("intellect", 1, 3))
                .gear(rule("hit", cond("cooldown", 3), fx("cast_relic", "power", 0.35)))
                .relic(new MotifRule("kill", cond(), List.of(EffectSpec.of("refund", "share", 0.5)), Scope.anyOf("relic")))
                .twist("twinned", "Twinned", 3, List.of(), List.of(), List.of(rule("crit", cond("cooldown", 4), fx("cast_relic", "power", 0.5))),
                        List.of())
                .twist("arcane", "Arcane", 4, List.of(StatLine.of("element_power", 0.06, 0.12)), List.of(), List.of(), List.of()));

        // World bending: step through the gap to where you look.
        sigil(s, new B("riftblade", "Sigil of the Rift", 4, Rarity.RARE, WEAPON, MELEE, 0x3A2A6E)
                .stats(StatLine.of("move_speed", 0.03, 0.06))
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 8), fx("teleport", "to", "point"),
                        area(3, fx("damage", "share", 0.6), fx("knockback", "strength", 1.0))))
                .twist("severing", "Severing", 3, List.of(), List.of(), List.of(rule("crit", cond("chance", 0.25, "target", "!boss"),
                        fx("banish", "seconds", 2))), List.of())
                .twist("phantom", "Phantom", 4, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 8),
                        fx("images", "count", 2, "seconds", 6, "target", "self"))), List.of()));

        sigil(s, new B("leech", "Sigil of the Leech", 6, Rarity.COMMON, WEAPON, ANY, 0x9E1B32)
                .stats(StatLine.of("vitality", 1, 3))
                .gear(rule("hit", cond(), fx("heal", "share", 0.12, "target", "self")))
                .twist("gorging", "Gorging", 4, List.of(), List.of(), List.of(rule("kill", cond(),
                        fx("mend", "share", 0.6, "seconds", 4, "target", "self"))), List.of())
                .twist("sanguine", "Sanguine", 3, List.of(StatLine.of("health_regen", 0.1, 0.2)), List.of(), List.of(), List.of()));

        // Combo for archers: arrows fire your relic, and your shots fork.
        sigil(s, new B("volley", "Sigil of the Volley", 5, Rarity.UNCOMMON, WEAPON, Set.of(ArtifactKind.BOW), 0xC9A15A)
                .modifiers(ProfileModifier.add("targets", 1, Scope.anyOf("projectile")))
                .gear(rule("hit", cond("chance", 0.35, "cooldown", 1), fx("cast_relic", "power", 0.4)))
                .twist("pinning", "Pinning", 4, List.of(), List.of(), List.of(rule("hit", cond("chance", 0.25), fx("root", "seconds", 2))), List.of())
                .twist("marking", "Marking", 4, List.of(), List.of(), List.of(rule("hit", cond(), fx("mark", "seconds", 4))), List.of()));

        // Faultline: bring the ground up around where you look; on boots, the ground answers your landings.
        sigil(s, new B("faultline", "Sigil of the Faultline", 4, Rarity.RARE, WEAPON_ARMOR,
                EnumSet.of(ArtifactKind.HAMMER, ArtifactKind.MACE, ArtifactKind.BATTLEAXE, ArtifactKind.GREATSWORD, ArtifactKind.BOOTS), 0x8C6B3E)
                .stats(StatLine.of("might", 1, 3))
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 14), area(5, fx("launch", "strength", 1.2), fx("damage", "share", 0.5)),
                        fx("set_block", "block", "element", "shape", "ring", "radius", 5, "height", 2, "seconds", 8, "target", "point")))
                .twist("sundering", "Sundering", 4, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 14),
                        fx("quicksand", "radius", 3, "seconds", 6, "target", "point"))), List.of())
                .twist("tremoring", "Tremoring", 4, List.of(), List.of(), List.of(rule("landing", cond(),
                        area(3, fx("damage", "share", 0.4), fx("knockback", "strength", 0.8)))), List.of()));

        // --- trinkets --------------------------------------------------------------------------
        sigil(s, new B("well", "Sigil of the Well", 4, Rarity.RARE, TRINKET, ANY, 0x2B2F5E)
                .modifiers(ProfileModifier.multiply("radius", 1.15, Scope.anyOf("relic")))
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 20), fx("gravity_well", "radius", 7, "seconds", 4, "strength", 1.2, "target", "point")))
                .twist("crushing", "Crushing", 4, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 20),
                        area(4, fx("damage", "share", 0.5)))), List.of())
                .twist("singular", "Singular", 3, List.of(), List.of(ProfileModifier.add("targets", 1, Scope.anyOf("projectile"))),
                        List.of(), List.of()));

        sigil(s, new B("hourglass", "Sigil of the Hourglass", 3, Rarity.FABLED, TRINKET, ANY, 0xD9C27A)
                .stats(StatLine.of("cooldown_recovery", 0.05, 0.1))
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 30), area(8, fx("time_slow", "seconds", 4))))
                .twist("stilled", "Stilled", 4, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 30),
                        area(8, fx("root", "seconds", 1.5)))), List.of())
                .twist("hastened", "Hastened", 4, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 30),
                        fx("attribute", "attribute", "minecraft:generic.movement_speed", "amount", 0.3, "operation", "multiply", "seconds", 6,
                                "target", "self"))), List.of()));

        sigil(s, new B("stormcaller", "Sigil of the Stormcaller", 3, Rarity.FABLED, TRINKET, Set.of(ArtifactKind.CHARM, ArtifactKind.AMULET), 0x4B6E9C)
                .stats(StatLine.of("lightning_power", 0.1, 0.18))
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 120), fx("weather", "to", "thunder", "seconds", 120, "target", "self"),
                        fx("summon", "entity", "minecraft:lightning_bolt", "count", 3, "target", "point", "spare_caster", true)))
                .twist("galvanic", "Galvanic", 4, List.of(), List.of(ProfileModifier.multiply("damage", 1.15, Scope.anyOf("element:lightning"))),
                        List.of(), List.of()));

        sigil(s, new B("rampart", "Sigil of the Rampart", 5, Rarity.UNCOMMON, ARMOR_TRINKET,
                EnumSet.of(ArtifactKind.RING, ArtifactKind.CHESTPLATE), 0x9A8F7E)
                .stats(StatLine.of("resistance", 0.03, 0.06))
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 12), fx("set_block", "block", "element", "shape", "wall", "width", 7, "height", 3,
                        "seconds", 10, "target", "point")))
                .twist("domed", "Domed", 3, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 12),
                        fx("set_block", "block", "crystal", "shape", "dome", "radius", 4, "seconds", 6, "target", "self"))), List.of())
                .twist("crystalline", "Crystalline", 4, List.of(StatLine.of("toughness", 1, 2)), List.of(), List.of(), List.of()));

        sigil(s, new B("displacement", "Sigil of Displacement", 5, Rarity.UNCOMMON, TRINKET, Set.of(ArtifactKind.RING), 0x5AC8C8)
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 8, "target", "!boss"), fx("swap")))
                .twist("disorienting", "Disorienting", 4, List.of(), List.of(), List.of(rule(SigilDef.INVOKE, cond("cooldown", 8, "target", "!boss"),
                        fx("confuse", "seconds", 3))), List.of())
                .twist("ambushing", "Ambushing", 4, List.of(StatLine.of("crit_chance", 0.03, 0.06)), List.of(), List.of(), List.of()));

        // Combo for casters: casts sometimes echo; casts in a row build.
        sigil(s, new B("echo", "Sigil of the Echo", 4, Rarity.RARE, TRINKET, Set.of(ArtifactKind.RING, ArtifactKind.AMULET), 0xB7A6E8)
                .relic(new MotifRule("cast", cond("chance", 0.25), List.of(EffectSpec.of("afterimage", "delay", 1.0, "power", 0.6)), Scope.anyOf("relic")))
                .twist("resonant", "Resonant", 4, List.of(), List.of(ProfileModifier.multiply("cooldown", 0.9, Scope.anyOf("relic"))), List.of(), List.of()));

        sigil(s, new B("crescendo", "Sigil of the Crescendo", 4, Rarity.RARE, WEAPON_TRINKET,
                EnumSet.of(ArtifactKind.STAFF, ArtifactKind.AMULET, ArtifactKind.CHARM), 0xE07A5F)
                .stats(StatLine.of("element_power", 0.05, 0.1))
                .relic(new MotifRule("cast", cond(), List.of(EffectSpec.of("crescendo", "per", 0.08, "max", 0.6, "window", 3)), Scope.anyOf("relic")))
                .twist("fortissimo", "Fortissimo", 3, List.of(), List.of(), List.of(),
                        List.of(new MotifRule("crit", cond(), List.of(EffectSpec.of("hit_power", "multiplier", 1.3)), Scope.anyOf("relic")))));

        // Elemental focus: one element's stacks build faster and pay off sooner.
        sigil(s, new B("heart", "Sigil of the {Element} Heart", 5, Rarity.UNCOMMON, WEAPON_TRINKET, ANY, 0xC0C0C0)
                .stats(StatLine.of("{element}_power", 0.12, 0.22))
                .modifiers(ProfileModifier.add("stacks_per_hit", 1, Scope.anyOf("element:{element}")),
                        ProfileModifier.add("threshold", -1, Scope.anyOf("element:{element}")))
                .twist("abiding", "Abiding", 4, List.of(), List.of(ProfileModifier.multiply("stack_duration", 1.5, Scope.anyOf("element:{element}"))),
                        List.of(), List.of()));

        // --- armour ----------------------------------------------------------------------------
        sigil(s, new B("bastion", "Sigil of the Bastion", 5, Rarity.UNCOMMON, ARMOR, Set.of(ArtifactKind.CHESTPLATE, ArtifactKind.LEGGINGS), 0x6B7A8F)
                .stats(StatLine.of("resistance", 0.04, 0.08))
                .gear(rule("struck", cond("cooldown", 12), fx("ward", "share", 0.8, "seconds", 6, "target", "self")))
                .twist("reflecting", "Reflecting", 4, List.of(), List.of(), List.of(rule("struck", cond("chance", 0.3), fx("damage", "share", 0.5))),
                        List.of()));

        sigil(s, new B("phoenix", "Sigil of the Phoenix", 3, Rarity.FABLED, ARMOR_TRINKET, Set.of(ArtifactKind.HELMET, ArtifactKind.AMULET), 0xFF7A2A)
                .stats(StatLine.of("fire_power", 0.08, 0.15))
                .gear(rule("low_health", cond("cooldown", 240), fx("undying", "seconds", 6, "health", 0.4, "target", "self"),
                        area(4, fx("ignite", "seconds", 4), fx("knockback", "strength", 1.2))))
                .twist("rekindled", "Rekindled", 4, List.of(), List.of(), List.of(rule("low_health", cond("cooldown", 240),
                        fx("mend", "share", 1.5, "seconds", 6, "target", "self"))), List.of()));

        sigil(s, new B("skystrider", "Sigil of the Skystrider", 5, Rarity.UNCOMMON, ARMOR, Set.of(ArtifactKind.BOOTS), 0xBFE3F2)
                .stats(StatLine.of("move_speed", 0.06, 0.1))
                .gear(rule("landing", cond(), area(3.5, fx("damage", "share", 0.5), fx("launch", "strength", 0.8))),
                        rule("sprint_start", cond(), fx("mob_effect", "effect", "minecraft:speed", "seconds", 4, "amplifier", 1, "target", "self")))
                .twist("featherfall", "Featherfall", 4, List.of(), List.of(), List.of(rule("sprint_start", cond(),
                        fx("resist", "damage", "fall", "share", 1.0, "seconds", 10, "target", "self"))), List.of()));

        // Combo for melee: slip a blow and the next ones land harder.
        sigil(s, new B("momentum", "Sigil of Momentum", 5, Rarity.UNCOMMON, ARMOR, Set.of(ArtifactKind.BOOTS, ArtifactKind.LEGGINGS), 0x58B39A)
                .stats(StatLine.of("finesse", 1, 3))
                .gear(rule("dodge", cond("cooldown", 4),
                        fx("attribute", "attribute", "minecraft:generic.attack_damage", "amount", 0.35, "operation", "multiply_total", "seconds", 3,
                                "target", "self"),
                        fx("mob_effect", "effect", "minecraft:speed", "seconds", 3, "amplifier", 1, "target", "self")))
                .twist("flowing", "Flowing", 4, List.of(), List.of(), List.of(rule("dodge", cond("cooldown", 4),
                        fx("restore", "resource", "stamina", "share", 0.3))), List.of()));

        // --- Blighted (the Annex only, Fabled and Mythic; each carries a cost and counts as a Mark) ----
        sigil(s, new B("accretion", "Blighted Sigil of Accretion", 4, Rarity.FABLED, WEAPON, ANY, 0x3FD0FF).blighted()
                .gear(rule("hit", cond("chance", 0.35, "cooldown", 1), fx("set_block", "block", "crystal", "shape", "pillar", "height", 2,
                        "seconds", 3, "target", "point"), area(2.5, fx("damage", "share", 0.5))))
                .costs(StatLine.fixed("healing_power", -0.15))
                .twist("budding", "Budding", 4, List.of(), List.of(), List.of(rule("kill", cond(),
                        fx("set_block", "block", "crystal", "shape", "ring", "radius", 3, "height", 2, "seconds", 4, "target", "point"),
                        area(3, fx("damage", "share", 0.6)))), List.of()));

        sigil(s, new B("recursion", "Blighted Sigil of Recursion", 4, Rarity.FABLED, TRINKET, ANY, 0x3FD0FF).blighted()
                .relic(new MotifRule("kill", cond(), List.of(EffectSpec.of("afterimage", "delay", 0.5, "power", 0.4)), Scope.anyOf("relic")))
                .stats(StatLine.of("element_power", 0.08, 0.14))
                .costs(StatLine.fixed("max_mana", -15))
                .twist("self_similar", "Self-similar", 3, List.of(), List.of(),
                        List.of(), List.of(new MotifRule("cast", cond("chance", 0.15), List.of(EffectSpec.of("afterimage", "delay", 0.75, "power", 0.4)),
                                Scope.anyOf("relic")))));

        sigil(s, new B("conduit", "Blighted Sigil of the Conduit", 4, Rarity.FABLED, WEAPON_TRINKET, ANY, 0x3FD0FF).blighted()
                .gear(rule("hit", cond("chance", 0.4, "cooldown", 2), fx("link", "mode", "echo", "share", 0.35, "seconds", 6)))
                .stats(StatLine.of("crit_chance", 0.03, 0.06))
                .costs(StatLine.fixed("resistance", -0.05))
                .twist("on_the_beat", "Beating", 4, List.of(), List.of(), List.of(rule("crit", cond(),
                        area(5, fx("damage", "share", 0.3), fx("vulnerable", "seconds", 2, "amplifier", 1)))), List.of()));

        sigil(s, new B("blueprint", "Blighted Sigil of the Blueprint", 4, Rarity.FABLED, WEAPON, ANY, 0x3FD0FF).blighted()
                .gear(rule("hit", cond("chance", 0.3, "cooldown", 4, "target", "!boss"), fx("root", "seconds", 2),
                        fx("set_block", "block", "crystal", "shape", "dome", "radius", 2, "seconds", 2, "target", "point")))
                .costs(StatLine.fixed("move_speed", -0.05))
                .twist("drafted", "Drafted", 4, List.of(), List.of(), List.of(rule("hit", cond("target_effect", "relicforge:rooted"),
                        fx("amplify", "seconds", 3, "multiplier", 1.3))), List.of()));

        sigil(s, new B("hive_sight", "Blighted Sigil of Hive Sight", 3, Rarity.FABLED, ARMOR, Set.of(ArtifactKind.HELMET), 0x3FD0FF).blighted()
                .gear(rule("interval", cond("seconds", 3), fx("reveal", "what", "monsters", "radius", 24, "seconds", 4, "target", "self",
                        DataBoons.HELD_FLAG, true)))
                .stats(StatLine.of("crit_damage", 0.1, 0.2))
                .costs(StatLine.fixed("status_resist", -0.1)));

        sigil(s, new B("rewrite", "Blighted Sigil of Rewrite", 3, Rarity.FABLED, ARMOR, Set.of(ArtifactKind.CHESTPLATE), 0x3FD0FF).blighted()
                .gear(rule("low_health", cond("cooldown", 120), fx("heal", "share", 3.0, "target", "self"), fx("cleanse", "target", "self"),
                        fx("resist", "damage", "any", "share", 1.0, "seconds", 2, "target", "self")))
                .costs(StatLine.fixed("vitality", -2))
                .twist("flaking", "Flaking", 4, List.of(), List.of(), List.of(rule("low_health", cond("cooldown", 120),
                        area(4, fx("damage", "share", 0.8), fx("knockback", "strength", 1.5)))), List.of()));

        sigil(s, new B("tessellate", "Blighted Sigil of Tessellation", 3, Rarity.FABLED, ARMOR, Set.of(ArtifactKind.BOOTS, ArtifactKind.LEGGINGS), 0x3FD0FF)
                .blighted()
                .gear(rule(SigilDef.INVOKE, cond("cooldown", 16), fx("set_block", "block", "crystal", "shape", "floor", "radius", 4,
                        "replace", List.of("air", "water", "lava"), "seconds", 8, "target", "point"),
                        area(4, fx("root", "seconds", 2), fx("damage", "share", 0.4))))
                .costs(StatLine.fixed("stamina_regen", -0.1)));

        sigil(s, new B("unmaking", "Blighted Sigil of Unmaking", 3, Rarity.MYTHIC, WEAPON, ANY, 0x3FD0FF).blighted()
                .gear(rule("hit", cond(), fx("shred", "seconds", 4, "amplifier", 1)),
                        rule("crit", cond("cooldown", 2), fx("amplify", "seconds", 4, "multiplier", 1.35)),
                        rule("kill", cond(), area(3.5, fx("damage", "share", 0.6))))
                .costs(StatLine.fixed("armor", -3), StatLine.fixed("health_regen", -0.2)));
    }

    // --- builders -------------------------------------------------------------------------------

    private static void sigil(Map<String, SigilDef> s, B b) {
        s.put(b.id, b.build());
    }

    static MotifRule rule(String when, Map<String, Object> conditions, EffectSpec... actions) {
        return new MotifRule(when, conditions, List.of(actions));
    }

    /** Conditions in the order written (Map.of's order changes from run to run, and the shipped files must not). */
    static Map<String, Object> cond(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static EffectSpec fx(Object... kv) {
        return EffectSpec.of((String) kv[0], java.util.Arrays.copyOfRange(kv, 1, kv.length));
    }

    static EffectSpec area(double radius, EffectSpec... effects) {
        return EffectSpec.of("area", "radius", radius, "effects", List.of(effects));
    }

    /** A sigil being written. */
    private static final class B {
        final String id, name;
        final int weight, tint;
        final Rarity min;
        final Set<ArtifactCategory> cats;
        final Set<ArtifactKind> kinds;
        boolean blighted;
        List<StatLine> stats = List.of(), costs = List.of();
        List<ProfileModifier> mods = List.of();
        List<MotifRule> gear = List.of(), relic = List.of();
        String power = "";
        Map<String, Object> params = new LinkedHashMap<>();
        final List<SigilDef.Twist> twists = new ArrayList<>();

        B(String id, String name, int weight, Rarity min, Set<ArtifactCategory> cats, Set<ArtifactKind> kinds, int tint) {
            this.id = id;
            this.name = name;
            this.weight = weight;
            this.min = min;
            this.cats = cats;
            this.kinds = kinds;
            this.tint = tint;
        }

        B blighted() {
            blighted = true;
            return this;
        }

        B stats(StatLine... l) {
            stats = List.of(l);
            return this;
        }

        B costs(StatLine... l) {
            costs = List.of(l);
            return this;
        }

        B modifiers(ProfileModifier... m) {
            mods = List.of(m);
            return this;
        }

        B gear(MotifRule... r) {
            gear = List.of(r);
            return this;
        }

        B relic(MotifRule... r) {
            relic = List.of(r);
            return this;
        }

        B power(String id, Object... kv) {
            power = id;
            for (int i = 0; i + 1 < kv.length; i += 2) params.put((String) kv[i], kv[i + 1]);
            return this;
        }

        B twist(String id, String word, int weight, List<StatLine> stats, List<ProfileModifier> mods, List<MotifRule> gear, List<MotifRule> relic) {
            twists.add(new SigilDef.Twist(id, word, weight, stats, mods, gear, relic));
            return this;
        }

        SigilDef build() {
            return new SigilDef(id, name, weight, min, blighted, cats, kinds, tint, stats, mods, gear, relic, power, params, costs, twists);
        }
    }
}
