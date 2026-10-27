package com.jams.relicforge.core.explain;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.effect.SecondaryKind;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The test suite: hand-built relics that each isolate one delivery, payload, motif or modifier,
 * so what a power should do can be checked against what it does. Each has a short test note
 * (lang key {@code demo.relicforge.<id>}) on top of the generated explanation.
 *
 * Seeds are fixed, except where a seeded roll matters (stack payoffs, secondary kinds): then the
 * first seed that rolls the wanted outcome is used, so the demo always shows that outcome.
 */
public final class DemoRelics {
    private DemoRelics() {}

    public record Demo(String id, RelicGenome genome) {}

    private record Spec(String id, Rarity rarity, String delivery, String form, List<String> payloads, List<String> motifs,
                        List<String> modifiers, List<String> elements, Predicate<EffectProfile> wanted, List<String> roles,
                        String trigger, String boon) {
        Spec(String id, Rarity rarity, String delivery, String form, List<String> payloads, List<String> motifs,
             List<String> modifiers, List<String> elements, Predicate<EffectProfile> wanted) {
            this(id, rarity, delivery, form, payloads, motifs, modifiers, elements, wanted, List.of("active"), "", "");
        }
    }

    private static final List<Spec> SPECS = List.of(
            // --- deliveries ---------------------------------------------------------------------
            spec("bolt", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), none(), e("fire")),
            // rf201: shots as data (core.cast.ProjectileSpec), one demo for each new shot delivery and shot modifier
            spec("piercing_lance", Rarity.RARE, "piercing_lance", p("burst_damage"), none(), none(), e("lightning")),
            spec("rebound_orb", Rarity.UNCOMMON, "rebound_orb", p("burst_damage", "knockback"), none(), none(), e("force")),
            spec("cluster_shot", Rarity.RARE, "cluster_shot", p("burst_damage"), none(), none(), e("fire")),
            spec("boomerang", Rarity.RARE, "boomerang", p("burst_damage", "slow"), none(), none(), e("ice")),
            spec("sticky_charge", Rarity.RARE, "sticky_charge", p("burst_damage", "ignite"), none(), none(), e("fire")),
            spec("scattershot", Rarity.UNCOMMON, "scattershot", p("burst_damage"), none(), none(), e("earth")),
            spec("piercing_bolt", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("piercing"), e("void")),
            spec("rebounding_bolt", Rarity.UNCOMMON, "bolt", p("stacking_affliction"), none(), m("rebounding"), e("water")),
            spec("splintering_bolt", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("splintering"), e("ice")),
            spec("beam", Rarity.UNCOMMON, "beam", p("burst_damage"), none(), none(), e("lightning")),
            spec("eruption", Rarity.RARE, "ground_eruption", p("burst_damage", "terrain_spikes"), none(), none(), e("earth", "ice")),
            spec("rain", Rarity.RARE, "rain_zone", p("burst_damage", "slow"), none(), none(), e("water")),
            spec("aura", Rarity.UNCOMMON, "aura", p("damage_over_time"), none(), none(), e("fire")),
            spec("touch", Rarity.UNCOMMON, "touch", p("burst_damage", "knockback"), none(), none(), e("force")),
            spec("orbit", Rarity.RARE, "orbiting_constructs", p("burst_damage"), none(), none(), e("ice")),
            spec("cone", Rarity.UNCOMMON, "cone", p("burst_damage", "freeze"), none(), none(), e("ice")),
            spec("chain", Rarity.RARE, "chain", p("burst_damage"), none(), none(), e("lightning")),
            spec("self", Rarity.RARE, "self_transform", p("haste", "barrier"), none(), none(), e("psychic")),
            spec("domain", Rarity.MYTHIC, "domain", p("burst_damage", "drain_mana"), none(), m("enemies_only"), e("void", "psychic")),
            spec("dash", Rarity.UNCOMMON, "dash_strike", p("burst_damage"), none(), none(), e("force")),
            spec("dash_far", Rarity.UNCOMMON, "dash_strike", p("burst_damage"), none(), m("extended_range"), e("lightning")),
            spec("blink", Rarity.UNCOMMON, "blink", p("burst_damage"), none(), none(), e("void")),
            spec("wall", Rarity.RARE, "wall", p("knockback"), none(), none(), e("ice")),
            spec("rampart", Rarity.RARE, "rampart", p("knockback"), none(), none(), e("earth")),
            spec("trap", Rarity.UNCOMMON, "ground_trap", p("burst_damage", "freeze"), none(), none(), e("ice")),
            spec("arc", Rarity.UNCOMMON, "sweeping_arc", p("burst_damage"), none(), m("lifesteal"), e("blood")),
            spec("sentinel", Rarity.RARE, "sentinel", p("burst_damage"), none(), m("homing"), e("lightning")),
            // --- afflictions and payoffs -------------------------------------------------------------
            stacks("cascade", "beam", e("water"), "cascade"),
            stacks("prison", "bolt", e("ice"), "prison"),
            stacks("rupture", "bolt", e("fire"), "rupture"),
            stacks("sunder", "bolt", e("earth"), "sunder"),
            // --- motifs ---------------------------------------------------------------------------
            spec("delayed", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("delayed_detonation"), none(), e("fire")),
            spec("echo", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("echo_recast"), none(), e("psychic")),
            spec("split", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("split_cast"), none(), e("water")),
            spec("overcharge", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("overcharge"), none(), e("lightning")),
            spec("chain_reaction", Rarity.RARE, "bolt", p("burst_damage", "stacking_affliction"), mo("chain_reaction"), none(), e("fire")),
            spec("execute", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("execute_threshold"), none(), e("blood")),
            spec("shatter", Rarity.RARE, "ground_eruption", p("terrain_spikes"), mo("on_shatter_trigger"), none(), e("ice")),
            spec("residue", Rarity.UNCOMMON, "ground_eruption", p("burst_damage", "damage_over_time"), mo("lingering_residue"), none(), e("corrosive")),
            spec("convert", Rarity.RARE, "cone", p("burst_damage"), mo("damage_to_healing"), none(), e("water")),
            new Spec("secondary_convert", Rarity.RARE, "beam", "", p("burst_damage"), mo("secondary_activation"), none(), e("corrosive"),
                    fx -> fx.secondary() == SecondaryKind.CONVERT),
            new Spec("secondary_detonate", Rarity.RARE, "beam", "", p("stacking_affliction"), mo("secondary_activation"), none(), e("lightning"),
                    fx -> fx.secondary() == SecondaryKind.DETONATE),
            // --- conjured forms: wielded ---------------------------------------------------------
            conj("blade", Rarity.UNCOMMON, "conjured_armament", "blade", p("burst_damage"), none(), none(), e("fire")),
            conj("greataxe", Rarity.UNCOMMON, "conjured_armament", "greataxe", p("burst_damage"), none(), none(), e("ice")),
            conj("hammer", Rarity.UNCOMMON, "conjured_armament", "hammer", p("burst_damage"), none(), none(), e("earth")),
            conj("spear", Rarity.UNCOMMON, "conjured_armament", "spear", p("burst_damage"), none(), none(), e("lightning")),
            conj("bow", Rarity.UNCOMMON, "conjured_armament", "bow", p("burst_damage"), none(), none(), e("lightning")),
            conj("chakram", Rarity.UNCOMMON, "conjured_armament", "chakram", p("burst_damage"), none(), none(), e("water")),
            conj("shield", Rarity.UNCOMMON, "conjured_armament", "shield", p("knockback"), none(), none(), e("force")),
            conj("gauntlet", Rarity.UNCOMMON, "conjured_armament", "gauntlet", p("burst_damage"), none(), none(), e("force")),
            conj("dagger", Rarity.UNCOMMON, "conjured_armament", "dagger", p("burst_damage"), none(), none(), e("void")),
            conj("greatsword", Rarity.UNCOMMON, "conjured_armament", "greatsword", p("burst_damage"), none(), none(), e("earth")),
            conj("katana", Rarity.UNCOMMON, "conjured_armament", "katana", p("burst_damage"), none(), none(), e("lightning")),
            conj("rapier", Rarity.UNCOMMON, "conjured_armament", "rapier", p("burst_damage"), none(), none(), e("psychic")),
            conj("scythe", Rarity.UNCOMMON, "conjured_armament", "scythe", p("burst_damage"), none(), none(), e("necrotic")),
            conj("mace", Rarity.UNCOMMON, "conjured_armament", "mace", p("burst_damage"), none(), none(), e("force")),
            conj("halberd", Rarity.UNCOMMON, "conjured_armament", "halberd", p("burst_damage"), none(), none(), e("ice")),
            conj("staff", Rarity.UNCOMMON, "conjured_armament", "staff", p("burst_damage"), none(), none(), e("water")),
            conj("claws", Rarity.UNCOMMON, "conjured_armament", "claws", p("burst_damage"), none(), none(), e("blood")),
            // rf89: what an orbit carries
            conj("orbit_spears", Rarity.RARE, "orbiting_constructs", "spears", p("burst_damage"), none(), none(), e("lightning")),
            conj("orbit_boulders", Rarity.RARE, "orbiting_constructs", "boulders", p("knockback"), none(), none(), e("earth")),
            // rf96: the verdant element
            spec("verdant_bolt", Rarity.RARE, "bolt", p("burst_damage"), none(), none(), e("verdant")),
            spec("verdant_eruption", Rarity.RARE, "ground_eruption", p("burst_damage"), none(), none(), e("verdant", "earth")),
            // rf255: the data elements' own hits (and, below, their riders)
            spec("wind_bolt", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), none(), e("wind")),
            spec("sound_cone", Rarity.UNCOMMON, "cone", p("burst_damage"), none(), none(), e("sound")),
            spec("metal_scattershot", Rarity.UNCOMMON, "scattershot", p("burst_damage"), none(), none(), e("metal")),
            spec("radiance_beam", Rarity.UNCOMMON, "beam", p("burst_damage"), none(), none(), e("radiance")),
            spec("shadow_dash", Rarity.UNCOMMON, "dash_strike", p("burst_damage"), none(), none(), e("shadow")),
            // rf99: element kinesis, one per material
            spec("kinesis_earth", Rarity.RARE, "kinesis", p("burst_damage"), none(), none(), e("earth")),
            spec("kinesis_water", Rarity.RARE, "kinesis", p("burst_damage"), none(), none(), e("water")),
            spec("kinesis_ice", Rarity.RARE, "kinesis", p("burst_damage"), none(), none(), e("ice")),
            spec("kinesis_blood", Rarity.RARE, "kinesis", p("burst_damage"), none(), none(), e("blood")),
            spec("kinesis_lava", Rarity.RARE, "kinesis", p("burst_damage", "ignite"), none(), none(), e("fire")),
            conj("orbit_shards", Rarity.RARE, "orbiting_constructs", "shards", p("burst_damage"), none(), none(), e("ice")),
            // --- conjured forms: throwables ------------------------------------------------------
            conj("javelin", Rarity.UNCOMMON, "thrown_spear", "javelin", p("burst_damage"), none(), m("armor_piercing"), e("earth")),
            conj("harpoon", Rarity.UNCOMMON, "thrown_spear", "harpoon", p("burst_damage"), none(), none(), e("blood")),
            conj("flask", Rarity.UNCOMMON, "lobbed_flask", "flask", p("damage_over_time"), none(), none(), e("corrosive")),
            conj("grenade", Rarity.UNCOMMON, "lobbed_flask", "grenade", p("burst_damage"), none(), none(), e("fire")),
            // --- conjured forms: traps -----------------------------------------------------------
            conj("glyph", Rarity.UNCOMMON, "conjured_trap", "glyph", p("freeze"), none(), none(), e("ice")),
            conj("mine", Rarity.UNCOMMON, "conjured_trap", "mine", p("burst_damage"), none(), none(), e("fire")),
            conj("totem", Rarity.UNCOMMON, "conjured_trap", "totem", p("burst_damage"), none(), none(), e("lightning")),
            conj("snare", Rarity.UNCOMMON, "conjured_trap", "snare", p("burst_damage"), none(), none(), e("void")),
            // rf242: forms written as data.
            conj("nodachi", Rarity.UNCOMMON, "conjured_armament", "nodachi", p("burst_damage"), none(), none(), e("lightning")),
            conj("war_fan", Rarity.UNCOMMON, "conjured_armament", "war_fan", p("burst_damage"), none(), none(), e("force")),
            conj("hatchet", Rarity.UNCOMMON, "thrown_spear", "hatchet", p("burst_damage"), none(), none(), e("earth")),
            conj("caltrops", Rarity.UNCOMMON, "conjured_trap", "caltrops", p("burst_damage"), none(), none(), e("corrosive")),
            // rf252: more forms written as data, each with its own model and sound.
            conj("earthsplitter", Rarity.UNCOMMON, "conjured_armament", "earthsplitter", p("burst_damage"), none(), none(), e("earth")),
            conj("kusarigama", Rarity.UNCOMMON, "conjured_armament", "kusarigama", p("burst_damage"), none(), none(), e("void")),
            conj("sai", Rarity.UNCOMMON, "conjured_armament", "sai", p("burst_damage"), none(), none(), e("ice")),
            conj("cestus", Rarity.UNCOMMON, "conjured_armament", "cestus", p("burst_damage"), none(), none(), e("force")),
            conj("throwing_knives", Rarity.UNCOMMON, "thrown_spear", "throwing_knives", p("burst_damage"), none(), none(), e("blood")),
            conj("shuriken", Rarity.UNCOMMON, "thrown_spear", "shuriken", p("burst_damage"), none(), none(), e("lightning")),
            conj("bear_trap", Rarity.UNCOMMON, "conjured_trap", "bear_trap", p("burst_damage"), none(), none(), e("necrotic")),
            conj("minefield", Rarity.UNCOMMON, "conjured_trap", "minefield", p("burst_damage"), none(), none(), e("fire")),
            // Nether/End step 7: the Plenum's and the Interstice's forms.
            conj("vent", Rarity.UNCOMMON, "conjured_trap", "vent", p("burst_damage"), none(), none(), e("fire")),
            conj("valve", Rarity.UNCOMMON, "conjured_trap", "valve", p("burst_damage"), none(), none(), e("fire")),
            conj("pipe_run", Rarity.UNCOMMON, "conjured_structure", "pipe_run", p("knockback"), none(), none(), e("metal")),
            conj("strand", Rarity.UNCOMMON, "conjured_structure", "strand", p("slow"), none(), none(), e("void")),
            conj("strand_knot", Rarity.UNCOMMON, "lobbed_flask", "strand_knot", p("burst_damage"), none(), none(), e("void")),
            // --- conjured forms: structures ------------------------------------------------------
            conj("pillar", Rarity.UNCOMMON, "conjured_structure", "pillar", p("burst_damage"), none(), none(), e("earth")),
            conj("barricade", Rarity.UNCOMMON, "conjured_structure", "barricade", p("knockback"), none(), none(), e("earth")),
            conj("bridge", Rarity.UNCOMMON, "conjured_structure", "bridge", p("slow"), none(), none(), e("ice")),
            conj("dome", Rarity.UNCOMMON, "conjured_structure", "dome", p("barrier"), none(), none(), e("psychic")),
            // --- form motifs and conjuring modifiers ---------------------------------------------
            conj("momentum", Rarity.RARE, "conjured_armament", "greataxe", p("burst_damage"), mo("momentum"), none(), e("blood")),
            conj("riposte", Rarity.RARE, "conjured_armament", "shield", p("burst_damage"), mo("riposte"), none(), e("force")),
            conj("ricochet", Rarity.RARE, "conjured_armament", "chakram", p("burst_damage"), mo("ricochet"), none(), e("lightning")),
            conj("volley", Rarity.RARE, "conjured_armament", "bow", p("burst_damage"), mo("volley"), none(), e("fire")),
            conj("aftershock", Rarity.RARE, "conjured_armament", "hammer", p("burst_damage"), mo("aftershock"), none(), e("earth")),
            conj("tether", Rarity.RARE, "thrown_spear", "harpoon", p("burst_damage"), mo("tether"), none(), e("void")),
            conj("resonance", Rarity.RARE, "conjured_structure", "pillar", p("burst_damage"), mo("resonance"), none(), e("lightning")),
            conj("last_rites", Rarity.RARE, "conjured_armament", "blade", p("burst_damage"), mo("last_rites"), none(), e("fire")),
            conj("tripwire", Rarity.RARE, "conjured_trap", "glyph", p("burst_damage"), mo("tripwire"), none(), e("lightning")),
            conj("shared", Rarity.UNCOMMON, "conjured_armament", "blade", p("burst_damage"), none(), m("shared_conjuring"), e("water")),
            conj("stockpiled", Rarity.UNCOMMON, "thrown_spear", "javelin", p("burst_damage"), none(), m("stockpiled"), e("ice")),
            conj("honed", Rarity.UNCOMMON, "conjured_armament", "blade", p("burst_damage"), none(), m("honed"), e("blood")),
            // --- composed payloads: control, debuffs, support, exotic ----------------------------
            spec("root", Rarity.UNCOMMON, "bolt", p("burst_damage", "root"), none(), none(), e("earth")),
            spec("fear", Rarity.UNCOMMON, "cone", p("fear"), none(), none(), e("psychic")),
            spec("levitate", Rarity.UNCOMMON, "bolt", p("levitate"), none(), none(), e("force")),
            spec("disarm", Rarity.UNCOMMON, "bolt", p("disarm"), none(), none(), e("force")),
            spec("confuse", Rarity.UNCOMMON, "ground_eruption", p("confuse"), none(), none(), e("psychic")),
            spec("vulnerability", Rarity.UNCOMMON, "bolt", p("vulnerability"), none(), none(), e("void")),
            spec("weaken", Rarity.UNCOMMON, "bolt", p("weaken"), none(), none(), e("corrosive")),
            spec("shred", Rarity.UNCOMMON, "bolt", p("burst_damage", "shred"), none(), none(), e("corrosive")),
            spec("mark", Rarity.UNCOMMON, "bolt", p("mark"), none(), none(), e("lightning")),
            spec("ward", Rarity.UNCOMMON, "aura", p("ward"), none(), none(), e("water")),
            spec("rally", Rarity.UNCOMMON, "self_transform", p("rally"), none(), none(), e("fire")),
            spec("cleanse", Rarity.UNCOMMON, "self_transform", p("cleanse"), none(), none(), e("water")),
            spec("puppet", Rarity.RARE, "bolt", p("puppet"), none(), none(), e("psychic")),
            spec("gravity_well", Rarity.RARE, "lobbed_flask", p("burst_damage", "gravity_well"), none(), none(), e("void")),
            spec("swap", Rarity.UNCOMMON, "bolt", p("swap"), none(), none(), e("void")),
            spec("time_slow", Rarity.UNCOMMON, "bolt", p("time_slow"), none(), none(), e("ice")),
            // --- composed motifs: triggers, costs, rhythm, echoes ------------------------------
            spec("reaping", Rarity.RARE, "bolt", p("burst_damage"), mo("reaping"), none(), e("blood")),
            spec("last_stand", Rarity.RARE, "bolt", p("burst_damage"), mo("last_stand"), none(), e("fire")),
            spec("triad", Rarity.RARE, "bolt", p("burst_damage"), mo("triad"), none(), e("lightning")),
            spec("precision", Rarity.RARE, "bolt", p("burst_damage"), mo("precision"), none(), e("earth")),
            spec("blood_pact", Rarity.RARE, "bolt", p("burst_damage"), mo("blood_pact"), none(), e("blood")),
            spec("glass_cannon", Rarity.RARE, "bolt", p("burst_damage"), mo("glass_cannon"), none(), e("ice")),
            spec("conservation", Rarity.RARE, "bolt", p("burst_damage"), mo("conservation"), none(), e("water")),
            spec("crescendo", Rarity.RARE, "bolt", p("burst_damage"), mo("crescendo"), none(), e("lightning")),
            spec("attunement", Rarity.RARE, "bolt", p("burst_damage"), mo("attunement"), none(), e("fire", "ice")),
            spec("focus", Rarity.RARE, "beam", p("burst_damage"), mo("focus"), none(), e("psychic")),
            spec("afterimage", Rarity.RARE, "bolt", p("burst_damage"), mo("afterimage"), none(), e("void")),
            spec("mirror", Rarity.RARE, "self_transform", p("barrier"), mo("mirror"), none(), e("psychic")),
            spec("rewind", Rarity.RARE, "dash_strike", p("burst_damage"), mo("rewind"), none(), e("void")),
            // --- rf203: motifs that ask about the target and the world --------------------------
            spec("smiting", Rarity.RARE, "bolt", p("burst_damage"), mo("smiting"), none(), e("fire")),
            spec("ambush", Rarity.RARE, "touch", p("burst_damage"), mo("ambush"), none(), e("void")),
            spec("giantsbane", Rarity.RARE, "bolt", p("burst_damage"), mo("giantsbane"), none(), e("earth")),
            spec("kindling", Rarity.RARE, "bolt", p("burst_damage", "ignite"), mo("kindling"), none(), e("fire")),
            spec("first_blood", Rarity.RARE, "bolt", p("burst_damage"), mo("first_blood"), none(), e("lightning")),
            spec("predation", Rarity.RARE, "bolt", p("burst_damage", "slow"), mo("predation"), none(), e("ice")),
            spec("long_shot", Rarity.RARE, "piercing_lance", p("burst_damage"), mo("long_shot"), none(), e("lightning")),
            spec("point_blank", Rarity.RARE, "scattershot", p("burst_damage"), mo("point_blank"), none(), e("earth")),
            spec("skyfall", Rarity.RARE, "bolt", p("burst_damage"), mo("skyfall"), none(), e("force")),
            spec("nocturne", Rarity.RARE, "bolt", p("burst_damage"), mo("nocturne"), none(), e("void")),
            spec("high_noon", Rarity.RARE, "beam", p("burst_damage"), mo("high_noon"), none(), e("fire")),
            spec("squall", Rarity.RARE, "chain", p("burst_damage"), mo("squall"), none(), e("lightning")),
            spec("riptide", Rarity.RARE, "bolt", p("burst_damage"), mo("riptide"), none(), e("water")),
            spec("gloom", Rarity.RARE, "bolt", p("burst_damage"), mo("gloom"), none(), e("void")),
            // --- rf204: the world primitives -------------------------------------------------------
            spec("call_the_pack", Rarity.RARE, "lobbed_flask", p("burst_damage", "call_the_pack"), none(), none(), e("verdant")),
            spec("thunderhead", Rarity.RARE, "bolt", p("burst_damage", "thunderhead"), none(), none(), e("lightning")),
            spec("stone_cage", Rarity.RARE, "bolt", p("burst_damage", "stone_cage"), none(), none(), e("earth")),
            spec("rimewalk", Rarity.RARE, "lobbed_flask", p("burst_damage", "rimewalk"), none(), none(), e("ice")),
            spec("ironhide", Rarity.RARE, "bolt", p("burst_damage", "ironhide"), none(), none(), e("earth")),
            spec("enfeeble", Rarity.RARE, "bolt", p("burst_damage", "enfeeble"), none(), none(), e("necrotic")),
            spec("far_grasp", Rarity.RARE, "touch", p("burst_damage", "far_grasp"), none(), none(), e("spatial")),
            spec("lightfoot", Rarity.RARE, "bolt", p("burst_damage", "lightfoot"), none(), none(), e("force")),
            spec("shadow_step", Rarity.RARE, "bolt", p("burst_damage", "shadow_step"), none(), none(), e("void")),
            spec("homeward", Rarity.RARE, "bolt", p("burst_damage", "homeward"), none(), none(), e("spatial")),
            // --- rf209: damage rules and links ----------------------------------------------------
            spec("emberskin", Rarity.RARE, "bolt", p("burst_damage", "emberskin"), none(), none(), e("fire")),
            spec("stormproof", Rarity.RARE, "bolt", p("burst_damage", "stormproof"), none(), none(), e("lightning")),
            spec("brittle", Rarity.RARE, "bolt", p("burst_damage", "brittle"), none(), none(), e("ice")),
            spec("bodyguard", Rarity.RARE, "bolt", p("burst_damage", "bodyguard"), none(), none(), e("earth")),
            spec("pain_split", Rarity.RARE, "bolt", p("burst_damage", "pain_split"), none(), none(), e("blood")),
            spec("soul_chain", Rarity.RARE, "bolt", p("burst_damage", "soul_chain"), none(), none(), e("necrotic")),
            // --- rf213: modifiers and boons written as rules ---------------------------------------
            spec("overcharged", Rarity.RARE, "bolt", p("burst_damage"), none(), List.of("overcharged"), e("lightning")),
            spec("featherweight", Rarity.RARE, "bolt", p("burst_damage"), none(), List.of("featherweight"), e("force")),
            spec("broadened", Rarity.RARE, "ground_eruption", p("burst_damage"), none(), List.of("broadened"), e("earth")),
            passive("stoneskin", Rarity.RARE, "stoneskin", e("earth")),
            passive("sanctuary", Rarity.RARE, "sanctuary", e("psychic")),
            passive("regrowth", Rarity.RARE, "regrowth", e("necrotic")),
            // --- rf218: the sky ------------------------------------------------------------------
            spec("rain_call", Rarity.RARE, "bolt", p("burst_damage", "rain_call"), none(), none(), e("water")),
            spec("clear_skies", Rarity.RARE, "bolt", p("burst_damage", "clear_skies"), none(), none(), e("fire")),
            spec("stormcall", Rarity.RARE, "bolt", p("burst_damage", "stormcall"), List.of("squall"), none(), e("lightning")),
            spec("eclipse", Rarity.RARE, "bolt", p("burst_damage", "eclipse"), List.of("nocturne"), none(), e("void")),
            spec("dawnbreak", Rarity.RARE, "bolt", p("burst_damage", "dawnbreak"), none(), none(), e("fire")),
            // --- rf220: items ---------------------------------------------------------------------
            spec("pickpocket", Rarity.RARE, "bolt", p("burst_damage", "pickpocket"), none(), none(), e("void")),
            spec("snatch", Rarity.RARE, "touch", p("burst_damage", "snatch"), none(), none(), e("force")),
            spec("flame_imbue", Rarity.RARE, "bolt", p("burst_damage", "flame_imbue"), none(), none(), e("fire")),
            spec("warding_weave", Rarity.RARE, "bolt", p("burst_damage", "warding_weave"), none(), none(), e("earth")),
            spec("mending_light", Rarity.RARE, "bolt", p("burst_damage", "mending_light"), none(), none(), e("psychic")),
            spec("quiver", Rarity.RARE, "bolt", p("burst_damage", "quiver"), none(), none(), e("force")),
            spec("crucible", Rarity.RARE, "bolt", p("burst_damage"), List.of("crucible"), none(), e("fire")),
            spec("midas", Rarity.RARE, "bolt", p("burst_damage"), List.of("midas"), none(), e("earth")),
            // --- rf223: mob control and shapes -------------------------------------------------------
            spec("challenge", Rarity.RARE, "bolt", p("burst_damage", "challenge"), none(), none(), e("fire")),
            spec("war_cry", Rarity.RARE, "ground_eruption", p("burst_damage", "war_cry"), none(), none(), e("force")),
            spec("lull", Rarity.RARE, "bolt", p("burst_damage", "lull"), none(), none(), e("psychic")),
            spec("beast_bond", Rarity.RARE, "touch", p("beast_bond"), none(), none(), e("blood")),
            spec("wolfskin", Rarity.RARE, "bolt", p("burst_damage", "wolfskin"), none(), none(), e("blood")),
            spec("horde_mask", Rarity.RARE, "bolt", p("burst_damage", "horde_mask"), none(), none(), e("necrotic")),
            // --- rf225: senses and illusions --------------------------------------------------------
            spec("hunters_sight", Rarity.RARE, "bolt", p("burst_damage", "hunters_sight"), none(), none(), e("psychic")),
            spec("deep_sight", Rarity.RARE, "bolt", p("burst_damage", "deep_sight"), none(), none(), e("earth")),
            spec("hoard_sense", Rarity.RARE, "bolt", p("burst_damage", "hoard_sense"), none(), none(), e("spatial")),
            spec("clairvoyance", Rarity.RARE, "bolt", p("clairvoyance"), none(), none(), e("psychic")),
            spec("sleight", Rarity.RARE, "bolt", p("burst_damage", "sleight"), none(), none(), e("void")),
            spec("phantom_double", Rarity.RARE, "bolt", p("burst_damage", "phantom_double"), none(), none(), e("psychic")),
            spec("mirror_image", Rarity.RARE, "bolt", p("burst_damage", "mirror_image"), none(), none(), e("water")),
            // --- rf226: healing over time and coming back ----------------------------------------------
            spec("renewal", Rarity.RARE, "bolt", p("burst_damage", "renewal"), none(), none(), e("verdant")),
            spec("respite", Rarity.RARE, "bolt", p("burst_damage", "respite"), none(), none(), e("water")),
            spec("deathless", Rarity.RARE, "bolt", p("burst_damage", "deathless"), none(), none(), e("blood")),
            spec("guardian_angel", Rarity.RARE, "bolt", p("burst_damage", "guardian_angel"), none(), none(), e("force")),
            spec("resurrection", Rarity.RARE, "bolt", p("resurrection"), none(), none(), e("necrotic")),
            // --- rf236: more inputs ------------------------------------------------------------------
            spec("cadence", Rarity.RARE, "bolt", p("burst_damage", "cadence"), none(), none(), e("force")),
            spec("heavy_hand", Rarity.RARE, "bolt", p("burst_damage", "heavy_hand"), none(), none(), e("earth")),
            spec("feint", Rarity.RARE, "bolt", p("burst_damage", "feint"), none(), none(), e("void")),
            spec("heavens_mark", Rarity.RARE, "bolt", p("burst_damage", "heavens_mark"), none(), none(), e("lightning")),
            // --- rf238: resources beside Mana and Stamina ----------------------------------------------
            spec("fury_unleashed", Rarity.RARE, "bolt", p("burst_damage", "fury_unleashed"), none(), none(), e("blood")),
            spec("soulfire", Rarity.RARE, "bolt", p("burst_damage", "soulfire"), none(), none(), e("necrotic")),
            spec("quickdraw", Rarity.RARE, "bolt", p("burst_damage", "quickdraw"), none(), none(), e("force")),
            spec("overdrive", Rarity.RARE, "bolt", p("burst_damage", "overdrive"), none(), none(), e("fire")),
            spec("wrathful", Rarity.RARE, "bolt", p("burst_damage"), mo("wrathful"), none(), e("blood")),
            // --- rf260: package 9 (mobs, senses, healing, inputs and resources put to use) -------------------
            spec("batform", Rarity.RARE, "bolt", p("burst_damage", "batform"), none(), none(), e("void")),
            spec("creeper_cloak", Rarity.RARE, "bolt", p("burst_damage", "creeper_cloak"), none(), none(), e("verdant")),
            spec("endermask", Rarity.RARE, "bolt", p("burst_damage", "endermask"), none(), none(), e("spatial")),
            spec("peacebringer", Rarity.RARE, "bolt", p("burst_damage", "peacebringer"), none(), none(), e("psychic")),
            spec("soul_sight", Rarity.RARE, "bolt", p("burst_damage", "soul_sight"), none(), none(), e("psychic")),
            spec("debris_sense", Rarity.RARE, "bolt", p("burst_damage", "debris_sense"), none(), none(), e("fire")),
            spec("spawner_sense", Rarity.RARE, "bolt", p("burst_damage", "spawner_sense"), none(), none(), e("necrotic")),
            spec("hall_of_mirrors", Rarity.RARE, "bolt", p("burst_damage", "hall_of_mirrors"), none(), none(), e("psychic")),
            spec("soothing_aura", Rarity.RARE, "aura", p("soothing_aura"), none(), none(), e("verdant")),
            spec("final_stand", Rarity.RARE, "bolt", p("burst_damage", "final_stand"), none(), none(), e("fire")),
            spec("grim_bargain", Rarity.RARE, "bolt", p("burst_damage", "grim_bargain"), none(), none(), e("blood")),
            spec("blade_flurry", Rarity.RARE, "bolt", p("burst_damage", "blade_flurry"), none(), none(), e("lightning")),
            spec("assassinate", Rarity.RARE, "bolt", p("burst_damage", "assassinate"), none(), none(), e("void")),
            spec("meteor_strike", Rarity.RARE, "bolt", p("burst_damage", "meteor_strike"), none(), none(), e("fire")),
            spec("sanctum", Rarity.RARE, "bolt", p("burst_damage", "sanctum"), none(), none(), e("water")),
            spec("mending_hand", Rarity.RARE, "bolt", p("burst_damage", "mending_hand"), none(), none(), e("verdant")),
            spec("stomp", Rarity.RARE, "bolt", p("burst_damage", "stomp"), none(), none(), e("earth")),
            spec("eviscerate", Rarity.RARE, "bolt", p("burst_damage", "eviscerate"), none(), none(), e("blood")),
            spec("arcane_nova", Rarity.RARE, "bolt", p("burst_damage", "arcane_nova"), none(), none(), e("psychic")),
            spec("berserk", Rarity.RARE, "bolt", p("burst_damage", "berserk"), mo("wrathful"), none(), e("blood")),
            spec("reapers_toll", Rarity.RARE, "bolt", p("burst_damage", "reapers_toll"), none(), none(), e("necrotic")),
            spec("flashpoint", Rarity.RARE, "bolt", p("burst_damage", "flashpoint"), mo("overclocked"), none(), e("fire")),
            spec("unload", Rarity.RARE, "bolt", p("burst_damage", "unload"), none(), none(), e("force")),
            spec("overclocked", Rarity.RARE, "bolt", p("burst_damage"), mo("overclocked"), none(), e("lightning")),
            spec("patient", Rarity.RARE, "bolt", p("burst_damage"), mo("patient"), none(), e("water")),
            spec("soul_eater", Rarity.RARE, "bolt", p("burst_damage"), mo("soul_eater"), none(), e("necrotic")),
            spec("spellweaving", Rarity.RARE, "bolt", p("burst_damage"), mo("spellweaving"), none(), e("psychic")),
            spec("unrelenting", Rarity.RARE, "bolt", p("burst_damage"), mo("unrelenting"), none(), e("blood")),
            spec("finale", Rarity.RARE, "bolt", p("burst_damage", "blade_flurry"), mo("finale"), none(), e("lightning")),
            spec("thunderclap", Rarity.RARE, "bolt", p("burst_damage", "heavy_hand"), mo("thunderclap"), none(), e("earth")),
            // rf240: deliveries that are nothing but their settings (core.cast.DeliverySpec).
            spec("fan", Rarity.UNCOMMON, "fan", p("burst_damage"), none(), none(), e("fire")),
            spec("forking_chain", Rarity.RARE, "forking_chain", p("burst_damage"), none(), none(), e("lightning")),
            spec("cataclysm", Rarity.RARE, "cataclysm", p("burst_damage"), none(), none(), e("earth")),
            spec("cleave", Rarity.UNCOMMON, "cleave", p("burst_damage"), none(), none(), e("void")),
            // rf257: shots and deliveries put to use (core.cast.ProjectileSpec looks, DeliverySpec looks), shot motifs and
            // the modifiers that change a delivery's settings.
            spec("magic_missile", Rarity.UNCOMMON, "magic_missile", p("burst_damage"), none(), none(), e("psychic")),
            spec("arrow_storm", Rarity.UNCOMMON, "arrow_storm", p("burst_damage"), none(), none(), e("force")),
            spec("death_orb", Rarity.RARE, "death_orb", p("burst_damage"), none(), none(), e("necrotic")),
            spec("limpet_mine", Rarity.UNCOMMON, "limpet_mine", p("burst_damage"), none(), none(), e("fire")),
            spec("dragons_breath", Rarity.UNCOMMON, "dragons_breath", p("burst_damage", "ignite"), none(), none(), e("fire")),
            spec("nova", Rarity.UNCOMMON, "nova", p("burst_damage", "knockback"), none(), none(), e("lightning")),
            spec("railshot", Rarity.UNCOMMON, "railshot", p("burst_damage"), none(), none(), e("force")),
            spec("searing_lance", Rarity.RARE, "searing_lance", p("burst_damage"), none(), none(), e("fire")),
            spec("long_blink", Rarity.UNCOMMON, "long_blink", p("burst_damage"), none(), none(), e("void")),
            spec("tight_arc", Rarity.COMMON, "tight_arc", p("burst_damage"), none(), none(), e("ice")),
            spec("thornring", Rarity.UNCOMMON, "thornring", p("burst_damage", "slow"), none(), none(), e("verdant")),
            spec("meteor", Rarity.RARE, "meteor", p("burst_damage"), none(), none(), e("fire", "earth")),
            spec("velocity", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("velocity"), none(), e("lightning")),
            spec("hail", Rarity.UNCOMMON, "bolt", p("burst_damage"), mo("hail"), none(), e("ice")),
            spec("carom", Rarity.UNCOMMON, "rebound_orb", p("burst_damage"), mo("carom"), none(), e("force")),
            spec("narrowed", Rarity.UNCOMMON, "cone", p("burst_damage"), none(), m("narrowed"), e("fire")),
            spec("flared", Rarity.UNCOMMON, "cleave", p("burst_damage"), none(), m("flared"), e("blood")),
            spec("leaping", Rarity.UNCOMMON, "chain", p("burst_damage"), none(), m("leaping"), e("lightning")),
            // --- rf254: world, damage, sky and item payloads, and the motifs that ask what nothing asked yet ------------
            spec("vex_swarm", Rarity.RARE, "bolt", p("burst_damage", "vex_swarm"), none(), none(), e("void")),
            spec("iron_sentinel", Rarity.RARE, "bolt", p("burst_damage", "iron_sentinel"), none(), none(), e("earth")),
            spec("earthen_pillar", Rarity.RARE, "bolt", p("burst_damage", "earthen_pillar"), none(), none(), e("earth")),
            spec("bulwark_wall", Rarity.RARE, "bolt", p("burst_damage", "bulwark_wall"), none(), none(), e("earth")),
            spec("dome_of_stone", Rarity.RARE, "bolt", p("burst_damage", "dome_of_stone"), none(), none(), e("earth")),
            spec("blink_bolt", Rarity.RARE, "bolt", p("burst_damage", "blink_bolt"), none(), none(), e("spatial")),
            spec("titans_grip", Rarity.RARE, "touch", p("burst_damage", "titans_grip"), none(), none(), e("force")),
            spec("swift_hands", Rarity.RARE, "touch", p("burst_damage", "swift_hands"), none(), none(), e("lightning")),
            spec("leaden", Rarity.RARE, "bolt", p("burst_damage", "leaden"), none(), none(), e("earth")),
            spec("waystone", Rarity.RARE, "bolt", p("burst_damage", "waystone"), none(), none(), e("spatial")),
            spec("featherfall", Rarity.RARE, "bolt", p("burst_damage", "featherfall"), none(), none(), e("force")),
            spec("lightning_rod", Rarity.RARE, "bolt", p("burst_damage", "lightning_rod"), none(), none(), e("lightning")),
            spec("witchward", Rarity.RARE, "bolt", p("burst_damage", "witchward"), none(), none(), e("psychic")),
            spec("hex_of_ruin", Rarity.RARE, "bolt", p("burst_damage", "hex_of_ruin"), none(), none(), e("necrotic")),
            spec("martyr", Rarity.RARE, "bolt", p("burst_damage", "martyr"), none(), none(), e("blood")),
            spec("blood_oath", Rarity.RARE, "bolt", p("burst_damage", "blood_oath"), none(), none(), e("blood")),
            spec("moonrise", Rarity.RARE, "bolt", p("burst_damage", "moonrise"), none(), none(), e("void")),
            spec("day_of_reckoning", Rarity.RARE, "bolt", p("burst_damage", "day_of_reckoning"), none(), none(), e("lightning")),
            spec("fortunes_favour", Rarity.RARE, "bolt", p("burst_damage", "fortunes_favour"), none(), none(), e("spatial")),
            spec("keen_edge", Rarity.RARE, "bolt", p("burst_damage", "keen_edge"), none(), none(), e("force")),
            spec("frost_stride", Rarity.RARE, "bolt", p("burst_damage", "frost_stride"), none(), none(), e("ice")),
            spec("philosophers_stone", Rarity.RARE, "bolt", p("burst_damage", "philosophers_stone"), none(), none(), e("earth")),
            spec("underdark", Rarity.RARE, "bolt", p("burst_damage"), mo("underdark"), none(), e("earth")),
            spec("inferno", Rarity.RARE, "bolt", p("burst_damage"), mo("inferno"), none(), e("fire")),
            spec("outer_dark", Rarity.RARE, "bolt", p("burst_damage"), mo("outer_dark"), none(), e("void")),
            spec("dunes", Rarity.RARE, "bolt", p("burst_damage"), mo("dunes"), none(), e("earth")),
            spec("tundra", Rarity.RARE, "bolt", p("burst_damage"), mo("tundra"), none(), e("ice")),
            spec("hunters_moon", Rarity.RARE, "bolt", p("burst_damage"), mo("hunters_moon"), none(), e("void")),
            spec("unravelling", Rarity.RARE, "bolt", p("stacking_affliction"), mo("unravelling"), none(), e("corrosive")),
            spec("adrenal", Rarity.RARE, "bolt", p("burst_damage"), mo("adrenal"), none(), e("blood")),
            spec("vigour", Rarity.RARE, "bolt", p("burst_damage"), mo("vigour"), none(), e("verdant")),
            spec("bounty", Rarity.RARE, "bolt", p("burst_damage"), mo("bounty"), none(), e("earth")),
            spec("tempest", Rarity.RARE, "bolt", p("burst_damage"), mo("tempest"), none(), e("lightning")),
            // --- passive relics: one per boon ------------------------------------------------------
            passive("double_jump", Rarity.UNCOMMON, "double_jump", e("force")),
            passive("glide", Rarity.UNCOMMON, "glide", e("fire")),
            passive("wall_cling", Rarity.UNCOMMON, "wall_cling", e("earth")),
            passive("truesight", Rarity.UNCOMMON, "truesight", e("psychic")),
            passive("dash", Rarity.UNCOMMON, "dash", e("void")),
            passive("flight_wings", Rarity.RARE, "flight", e("fire")),
            passive("wind_rider", Rarity.UNCOMMON, "double_jump", e("wind")),
            passive("sound_rider", Rarity.UNCOMMON, "life_sense", e("sound")),
            passive("metal_rider", Rarity.UNCOMMON, "bulwark", e("metal")),
            passive("radiance_rider", Rarity.UNCOMMON, "lantern", e("radiance")),
            passive("flight_hover", Rarity.RARE, "flight", e("force")),
            passive("flight_soar", Rarity.FABLED, "flight", e("ice")),
            passive("slow_fall", Rarity.COMMON, "slow_fall", e("force")),
            passive("stride", Rarity.COMMON, "stride", e("earth")),
            passive("swiftness", Rarity.UNCOMMON, "swiftness", e("lightning")),
            passive("water_walk", Rarity.UNCOMMON, "water_walk", e("ice")),
            passive("night_sight", Rarity.COMMON, "night_sight", e("psychic")),
            passive("gills", Rarity.COMMON, "gills", e("water")),
            passive("fireproof", Rarity.UNCOMMON, "fireproof", e("fire")),
            passive("ore_sense", Rarity.UNCOMMON, "ore_sense", e("earth")),
            passive("life_sense", Rarity.UNCOMMON, "life_sense", e("psychic")),
            passive("lantern", Rarity.COMMON, "lantern", e("fire")),
            passive("quarry", Rarity.UNCOMMON, "quarry", e("earth")),
            passive("magnetism", Rarity.UNCOMMON, "magnetism", e("force")),
            passive("long_reach", Rarity.UNCOMMON, "long_reach", e("void")),
            passive("smelting_touch", Rarity.RARE, "smelting_touch", e("fire")),
            passive("thorns", Rarity.UNCOMMON, "thorns", e("corrosive")),
            passive("bloodthirst", Rarity.UNCOMMON, "bloodthirst", e("blood")),
            passive("bulwark", Rarity.UNCOMMON, "bulwark", e("earth")),
            passive("evasion", Rarity.UNCOMMON, "evasion", e("void")),
            // --- reactive relics: one per trigger --------------------------------------------------
            reactive("when_struck", Rarity.UNCOMMON, "struck", "bolt", p("burst_damage"), e("fire")),
            reactive("when_low", Rarity.RARE, "low_health", "self_transform", p("heal", "barrier"), e("water")),
            reactive("on_kill", Rarity.UNCOMMON, "kill", "ground_eruption", p("burst_damage"), e("blood")),
            reactive("on_block", Rarity.UNCOMMON, "block", "sweeping_arc", p("knockback"), e("force")),
            reactive("on_landing", Rarity.UNCOMMON, "landing", "ground_eruption", p("burst_damage"), e("earth")),
            reactive("on_sprint", Rarity.UNCOMMON, "sprint_start", "cone", p("burst_damage"), e("lightning")),
            reactive("element_hit", Rarity.UNCOMMON, "element_hit", "cone", p("burst_damage"), e("fire")),
            // rf243: modifiers written as data, carrying rules.
            spec("smouldering", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("smouldering"), e("fire")),
            spec("thrifty", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("thrifty"), e("void")),
            spec("staggering", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("staggering"), e("force")),
            // rf241: triggers written as data.
            reactive("pulsing", Rarity.UNCOMMON, "pulsing", "ground_eruption", p("burst_damage"), e("lightning")),
            reactive("opportune", Rarity.UNCOMMON, "opportune", "bolt", p("burst_damage"), e("ice")),
            reactive("nocturnal", Rarity.UNCOMMON, "nocturnal", "bolt", p("burst_damage"), e("void")),
            reactive("cratering", Rarity.UNCOMMON, "cratering", "ground_eruption", p("burst_damage"), e("earth")),
            // --- signature rites (rf58) ----------------------------------------------------------------
            spec("fold", Rarity.RARE, "fold", p("barrier"), none(), none(), e("spatial")),
            spec("fold_mythic", Rarity.MYTHIC, "fold", p("barrier"), m("quilted"), m("spacious"), e("spatial")),
            spec("raise_dead", Rarity.FABLED, "raise_dead", p("burst_damage"), none(), m("mass_grave"), e("necrotic")),
            spec("reanimate", Rarity.FABLED, "bolt", p("burst_damage", "reanimate"), mo("legion"), none(), e("necrotic")),
            spec("banish", Rarity.RARE, "bolt", p("banish"), none(), none(), e("spatial")),
            // --- hemomancy (rf454) ---------------------------------------------------------------------
            spec("bloodshaping", Rarity.RARE, "bloodshaping", p("burst_damage"), none(), none(), e("blood")),
            spec("bloodshaping_mythic", Rarity.MYTHIC, "bloodshaping", p("burst_damage", "exsanguinate"), mo("crimson_tide"), m("clotting"), e("blood")),
            spec("exsanguinate", Rarity.UNCOMMON, "bolt", p("burst_damage", "exsanguinate"), none(), none(), e("blood")),
            // --- more rites (rf63) ---------------------------------------------------------------------
            spec("recall", Rarity.RARE, "recall", p("heal"), none(), none(), e("psychic")),
            spec("waygate", Rarity.FABLED, "waygate", p("haste"), none(), none(), e("spatial")),
            spec("call_storm", Rarity.FABLED, "call_storm", p("burst_damage"), none(), none(), e("lightning")),
            spec("dominate", Rarity.FABLED, "bolt", p("burst_damage", "dominate"), none(), none(), e("psychic")),
            // --- Nullspace, a cornerstone (rf445) --------------------------------------------------------
            spec("null_field", Rarity.RARE, "null_field", p("barrier"), none(), none(), e("spatial")),
            spec("null_field_fabled", Rarity.FABLED, "null_field", p("burst_damage"), mo("refraction"), none(), e("force")),
            spec("null_field_mythic", Rarity.MYTHIC, "null_field", p("burst_damage"), none(), m("vast"), e("void")),
            spec("gravity_point", Rarity.FABLED, "bolt", p("burst_damage", "gravity_point"), mo("refraction"), none(), e("spatial")),
            // --- Arcana (rf456) ---------------------------------------------------------------------------
            spec("deal", Rarity.RARE, "deal", p("burst_damage"), mo("stacked_deck"), none(), e("psychic")),
            spec("deal_fabled", Rarity.FABLED, "deal", p("burst_damage"), none(), none(), e("fire")),
            spec("deal_mythic", Rarity.MYTHIC, "deal", p("burst_damage"), mo("stacked_deck"), m("wild_card"), e("psychic")),
            spec("draw", Rarity.RARE, "bolt", p("burst_damage", "draw"), none(), m("wild_card"), e("fire")),
            // --- the Sonance cornerstone ----------------------------------------------------------------
            spec("sonar", Rarity.RARE, "sonar", p("burst_damage"), none(), none(), e("sound")),
            spec("sonar_chord", Rarity.FABLED, "sonar", p("burst_damage"), none(), none(), e("sound", "metal")),
            spec("sonar_mythic", Rarity.MYTHIC, "sonar", p("burst_damage"), mo("echo"), m("perfect_pitch"), e("sound", "earth")),
            spec("resonate", Rarity.FABLED, "bolt", p("burst_damage", "resonate"), none(), none(), e("sound")),
            // --- intangible forms (rf87) -----------------------------------------------------------------
            spec("veil_shade", Rarity.RARE, "veil", p("damage_over_time"), none(), none(), e("void")),
            spec("veil_gas", Rarity.RARE, "veil", p("stacking_affliction"), none(), none(), e("corrosive")),
            spec("veil_smoke", Rarity.RARE, "veil", p("ignite"), none(), none(), e("fire")),
            spec("veil_lightning", Rarity.FABLED, "veil", p("burst_damage"), none(), none(), e("lightning")),
            spec("veil_thought", Rarity.RARE, "veil", p("haste"), none(), none(), e("psychic")),
            spec("phase", Rarity.RARE, "self_transform", p("phase"), none(), none(), e("necrotic")),
            // --- Shrink and Grow (rf88) ---------------------------------------------------------------------
            spec("resize_grow", Rarity.FABLED, "resize", p("burst_damage"), none(), none(), e("earth")),
            spec("resize_shrink", Rarity.FABLED, "resize", p("haste"), none(), none(), e("void")),
            spec("shrink", Rarity.UNCOMMON, "bolt", p("shrink"), none(), none(), e("psychic")),
            spec("grow", Rarity.UNCOMMON, "self_transform", p("grow"), none(), none(), e("earth")),
            // --- domain establishment (rf91) -------------------------------------------------------------
            spec("domain_expansion", Rarity.MYTHIC, "domain_expansion", p("burst_damage"), none(), none(), e("earth")),
            // --- hybrids: two roles on one relic -----------------------------------------------------
            new Spec("hybrid_cast_struck", Rarity.RARE, "bolt", "", p("burst_damage"), none(), none(), e("ice"), null,
                    List.of("active", "reactive"), "struck", ""),
            new Spec("hybrid_glide_landing", Rarity.RARE, "ground_eruption", "", p("burst_damage"), none(), none(), e("fire"), null,
                    List.of("passive", "reactive"), "landing", "glide"),
            // --- binding and control (rf97) ----------------------------------------------------------
            spec("chained", Rarity.RARE, "bolt", p("chained"), none(), none(), e("earth")),
            spec("grapple", Rarity.UNCOMMON, "grapple", p("burst_damage"), none(), none(), e("force")),
            spec("telekinesis", Rarity.RARE, "telekinesis", p("burst_damage"), none(), none(), e("psychic")),
            spec("flare", Rarity.UNCOMMON, "bolt", p("flare"), none(), none(), e("fire")),
            spec("vanish", Rarity.UNCOMMON, "vanish", none(), none(), none(), e("void")),
            spec("survey", Rarity.UNCOMMON, "survey", none(), none(), none(), e("earth")),
            spec("waymark", Rarity.UNCOMMON, "waymark", none(), none(), none(), e("verdant")),
            spec("world_shaper", Rarity.MYTHIC, "world_shaper", none(), none(), none(), e("earth")),
            // --- Metamorph (rf122) ---------------------------------------------------------------------
            spec("metamorph", Rarity.RARE, "metamorph", p("burst_damage"), none(), none(), e("blood")),
            spec("metamorph_apex", Rarity.MYTHIC, "metamorph", p("burst_damage"), none(), none(), e("earth")),
            // --- rf124: Fabled-only entries ------------------------------------------------------------
            spec("stasis_field", Rarity.FABLED, "stasis_field", p("burst_damage"), none(), none(), e("psychic")),
            spec("inversion", Rarity.FABLED, "inversion", p("burst_damage"), none(), none(), e("spatial")),
            spec("conduit", Rarity.FABLED, "bolt", p("burst_damage"), mo("conduit"), none(), e("lightning")),
            spec("usurp", Rarity.FABLED, "bolt", p("burst_damage", "usurp"), none(), none(), e("void")),
            spec("fault_line", Rarity.FABLED, "fault_line", p("burst_damage"), none(), none(), e("earth")),
            spec("tidal_wall", Rarity.FABLED, "tidal_wall", p("burst_damage"), none(), none(), e("water")),
            passive("foresight", Rarity.FABLED, "foresight", e("psychic")),
            spec("doppelganger", Rarity.FABLED, "doppelganger", p("burst_damage"), none(), none(), e("psychic")), // rf126
            // The Looking-Glass cornerstone: the mirror world at Rare and Mythic, and its payload on anyone's bolt.
            spec("looking_glass", Rarity.RARE, "looking_glass", p("haste"), none(), none(), e("ice")),
            spec("looking_glass_mythic", Rarity.MYTHIC, "looking_glass", p("haste"), m("through_the_glass"), m("silvered"), e("psychic")),
            spec("reflect", Rarity.RARE, "bolt", p("reflect"), none(), none(), e("ice")),
            spec("familiar", Rarity.FABLED, "familiar", p("burst_damage"), none(), none(), e("fire")),
            // Cornerstone puppetry: the strings, a Mythic troupe (boss puppets, every rig), and a bolt that strings what it hits.
            spec("pull_strings", Rarity.FABLED, "pull_strings", p("burst_damage"), mo("hidden_blade"), m("nimble_fingers"), e("psychic")),
            spec("pull_strings_mythic", Rarity.MYTHIC, "pull_strings", p("burst_damage", "string"), mo("hidden_blade"), none(), e("psychic")),
            spec("string", Rarity.RARE, "bolt", p("burst_damage", "string"), none(), none(), e("force")),
            spec("covenant", Rarity.MYTHIC, "covenant", p("burst_damage"), mo("inheritance"), m("kindred"), e("verdant")), // rf447
            spec("forge_heart", Rarity.MYTHIC, "bolt", p("burst_damage"), mo("forge_heart"), none(), e("fire")),
            spec("possession", Rarity.FABLED, "possession", p("burst_damage"), none(), none(), e("psychic")), // rf127
            spec("siege_engine", Rarity.FABLED, "siege_engine", p("burst_damage"), none(), none(), e("earth")),
            spec("slip_stream", Rarity.FABLED, "slip_stream", p("burst_damage"), none(), none(), e("spatial")),
            spec("mimic", Rarity.RARE, "mimic", p("burst_damage"), none(), none(), e("psychic")), // rf443
            spec("read", Rarity.RARE, "bolt", p("burst_damage", "read"), mo("counterfeit"), none(), e("psychic")),
            // --- the Manifest cornerstone ----------------------------------------------------------------
            spec("manifest", Rarity.RARE, "manifest", p("burst_damage"), none(), none(), e("force")),
            spec("manifest_mythic", Rarity.MYTHIC, "manifest", p("burst_damage", "in_sync"), none(), none(), e("psychic")),
            spec("beseech", Rarity.FABLED, "beseech", p("haste"), none(), none(), e("radiance")), // cornerstone 16: the Patron
            // Cornerstones 24-30 (2026-10-24).
            spec("atlas", Rarity.RARE, "atlas", p("haste"), none(), none(), e("earth")),
            spec("atlas_mythic", Rarity.MYTHIC, "atlas", p("haste"), none(), m("fine_nib"), e("earth", "wind")),
            spec("charted", Rarity.RARE, "bolt", p("charted"), mo("cartographer"), none(), e("wind")),
            spec("dreamwalker", Rarity.RARE, "dreamwalk", p("haste"), none(), none(), e("psychic")),
            spec("dreamwalker_mythic", Rarity.MYTHIC, "dreamwalk", p("haste"), none(), m("lucid"), e("psychic", "shadow")),
            spec("drowse", Rarity.RARE, "bolt", p("drowse"), mo("nightmare"), none(), e("psychic")),
            spec("seals", Rarity.RARE, "seal", p("haste"), none(), none(), e("spatial")),
            spec("seals_mythic", Rarity.MYTHIC, "seal", p("haste"), none(), m("iron_seal"), e("spatial", "lightning")),
            spec("seal_mark", Rarity.RARE, "bolt", p("seal_mark"), mo("trap_seal"), none(), e("spatial")),
            spec("magnetism", Rarity.RARE, "polarity", p("haste"), none(), none(), e("metal")),
            spec("magnetism_mythic", Rarity.MYTHIC, "polarity", p("haste"), none(), m("field_strength"), e("metal", "lightning")),
            spec("polarize", Rarity.RARE, "bolt", p("polarize"), mo("attraction"), none(), e("metal")),
            spec("prism", Rarity.RARE, "prism", p("haste"), none(), none(), e("radiance")),
            spec("prism_mythic", Rarity.MYTHIC, "prism", p("haste"), none(), m("wide_lens"), e("radiance", "fire")),
            spec("glare", Rarity.RARE, "bolt", p("glare"), mo("prismatic"), none(), e("radiance")),
            spec("flash_marks", Rarity.RARE, "flash_marks", p("haste"), none(), none(), e("lightning")),
            spec("flash_marks_mythic", Rarity.MYTHIC, "flash_marks", p("haste"), none(), m("many_marks"), e("lightning", "spatial")),
            spec("flash_mark", Rarity.RARE, "bolt", p("flash_mark"), mo("flash_image"), none(), e("lightning")),
            // --- cornerstones 32-40 (ideas file 4) ------------------------------------------------------------
            spec("phoenix", Rarity.FABLED, "bolt", p("burst_damage", "cinder"), mo("last_flame"), none(), e("fire")),
            spec("box_in", Rarity.FABLED, "box_in", p("burst_damage"), mo("crush"), m("true_edge"), e("force")),
            spec("mind_reach", Rarity.FABLED, "mind_reach", p("haste"), none(), m("wide_web"), e("psychic")),
            spec("intrude", Rarity.RARE, "bolt", p("burst_damage", "intrude"), mo("shared_pain"), none(), e("psychic")),
            spec("muster", Rarity.FABLED, "muster", p("haste"), mo("battle_standard"), m("drillmaster"), e("metal")),
            spec("devour", Rarity.FABLED, "bolt", p("burst_damage", "devour"), mo("glut"), m("picky_eater"), e("blood")),
            spec("inscribe", Rarity.FABLED, "inscribe", p("haste"), mo("vigil"), m("quick_rite"), e("earth")),
            spec("star_call", Rarity.MYTHIC, "star_call", p("haste"), mo("alignment"), m("cloudless"), e("radiance")),
            // The Exosuit cornerstone: a Mythic suit (a mode), a light Fabled one, and a motif that wakes inside one.
            spec("exosuit", Rarity.MYTHIC, "exosuit", p("burst_damage"), none(), none(), e("lightning")),
            spec("exosuit_light", Rarity.FABLED, "exosuit", p("burst_damage"), none(), m("light_frame"), e("fire")),
            spec("afterburner", Rarity.RARE, "bolt", p("burst_damage"), mo("afterburner"), none(), e("fire")),
            spec("sow", Rarity.RARE, "sow", p("seedling"), mo("overgrowth"), none(), e("verdant")), // cornerstone: the Grove
            spec("contagion", Rarity.FABLED, "sow_plague", p("patient_zero"), mo("outbreak"), none(), e("corrosive")), // cornerstone 20
            spec("release", Rarity.RARE, "release", p("burst_damage"), none(), none(), e("water")), // Release cornerstone
            spec("release_union", Rarity.MYTHIC, "release", p("burst_damage"), none(), m("quick_release"), e("fire")),
            spec("survey_quarry", Rarity.UNCOMMON, "survey", p("quarry"), none(), none(), e("earth")),
            spec("survey_prospect", Rarity.UNCOMMON, "survey", p("prospect"), none(), none(), e("earth")),
            spec("waymark_grave", Rarity.UNCOMMON, "waymark", p("grave"), none(), none(), e("necrotic")),
            spec("waymark_hearth", Rarity.UNCOMMON, "waymark", p("hearth"), none(), none(), e("fire")),
            spec("quicksand", Rarity.UNCOMMON, "ground_eruption", p("quicksand"), none(), none(), e("earth")),
            spec("quicksand_deep", Rarity.RARE, "ground_eruption", p("quicksand"), mo("deep"), none(), e("earth")),
            spec("nullify", Rarity.UNCOMMON, "bolt", p("nullify"), none(), none(), e("earth")),
            spec("duel_fire", Rarity.RARE, "bolt", p("duel"), none(), none(), e("fire")),
            spec("duel_ice", Rarity.RARE, "touch", p("duel"), none(), none(), e("ice")),
            // --- rf123: martial arts (swing a weapon; bare hands punch) ------------------------------
            spec("heavy_blow", Rarity.COMMON, "heavy_blow", p("burst_damage"), none(), none(), e("earth")),
            spec("flurry", Rarity.COMMON, "flurry", p("burst_damage"), none(), none(), e("lightning")),
            spec("crescent_wave", Rarity.COMMON, "crescent_wave", p("burst_damage"), none(), none(), e("force")),
            spec("shove", Rarity.COMMON, "shove", p("burst_damage"), none(), none(), e("force")),
            spec("whirlwind", Rarity.UNCOMMON, "whirlwind", p("burst_damage"), none(), none(), e("ice")),
            spec("launcher", Rarity.UNCOMMON, "launcher", p("burst_damage"), none(), none(), e("lightning")),
            spec("rend", Rarity.UNCOMMON, "rend", p("burst_damage"), none(), none(), e("blood")),
            spec("weapon_throw", Rarity.UNCOMMON, "weapon_throw", p("burst_damage"), none(), none(), e("fire")),
            spec("impale", Rarity.UNCOMMON, "impale", p("burst_damage"), none(), none(), e("earth")),
            spec("leap_slam", Rarity.UNCOMMON, "leap_slam", p("burst_damage"), none(), none(), e("earth")),
            spec("grab", Rarity.UNCOMMON, "grab", p("burst_damage"), none(), none(), e("void")),
            spec("warcry", Rarity.UNCOMMON, "warcry", p("burst_damage"), none(), none(), e("fire")),
            spec("warcry_fear", Rarity.UNCOMMON, "warcry", p("burst_damage"), none(), none(), e("psychic")),
            spec("execute", Rarity.RARE, "execute", p("burst_damage"), none(), none(), e("blood")),
            spec("riposte", Rarity.RARE, "riposte", p("burst_damage"), none(), none(), e("ice")),
            spec("blade_dance", Rarity.RARE, "blade_dance", p("burst_damage"), none(), none(), e("void")),
            spec("severance", Rarity.MYTHIC, "severance", p("burst_damage"), none(), none(), e("void")),
            spec("thousand_cuts", Rarity.MYTHIC, "thousand_cuts", p("burst_damage"), none(), none(), e("psychic")),
            // --- rf261: the player-side pass (modifiers, data boons, data triggers) ------------------------
            spec("barrage", Rarity.RARE, "bolt", p("burst_damage"), none(), m("barrage"), e("ice")),
            spec("far_reaching", Rarity.RARE, "bolt", p("burst_damage"), none(), m("far_reaching"), e("lightning")),
            spec("lingering_hex", Rarity.RARE, "bolt", p("stacking_affliction"), mo("stack_threshold_payoff"), m("lingering_hex"), e("corrosive")),
            new Spec("hair_trigger", Rarity.RARE, "bolt", "", p("burst_damage"), none(), m("hair_trigger"), e("fire"), null,
                    List.of("reactive"), "struck", ""),
            new Spec("frugal_boon", Rarity.RARE, "", "", none(), none(), m("frugal_boon"), e("earth"), null,
                    List.of("passive"), "", "stoneskin"),
            spec("chain_reacting", Rarity.RARE, "bolt", p("burst_damage"), none(), m("chain_reacting"), e("fire")),
            spec("frostbitten", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("frostbitten"), e("ice")),
            spec("vampiric_echo", Rarity.RARE, "bolt", p("burst_damage"), none(), m("vampiric_echo"), e("blood")),
            spec("stacking_hex", Rarity.RARE, "bolt", p("stacking_affliction"), mo("stack_threshold_payoff"), m("stacking_hex"), e("necrotic")),
            spec("overflow", Rarity.RARE, "bolt", p("burst_damage"), none(), m("overflow"), e("void")),
            spec("soul_harvest", Rarity.RARE, "bolt", p("burst_damage"), none(), m("soul_harvest"), e("necrotic")),
            spec("rattling", Rarity.UNCOMMON, "bolt", p("burst_damage"), none(), m("rattling"), e("psychic")),
            spec("bloodletting", Rarity.RARE, "bolt", p("burst_damage"), none(), m("bloodletting"), e("blood")),
            spec("rallying_howl", Rarity.RARE, "bolt", p("burst_damage"), none(), m("rallying_howl"), e("force")),
            spec("second_wind", Rarity.RARE, "bolt", p("burst_damage"), none(), m("second_wind"), e("verdant")),
            passive("giants_blood", Rarity.RARE, "giants_blood", e("earth")),
            passive("warded", Rarity.UNCOMMON, "warded", e("psychic")),
            passive("battle_hymn", Rarity.RARE, "battle_hymn", e("fire")),
            passive("tireless", Rarity.UNCOMMON, "tireless", e("lightning")),
            passive("aura_of_thorns", Rarity.RARE, "aura_of_thorns", e("verdant")),
            passive("fleetfoot", Rarity.UNCOMMON, "fleetfoot", e("force")),
            passive("fireborn", Rarity.RARE, "fireborn", e("fire")),
            passive("mender", Rarity.RARE, "mender", e("earth")),
            passive("beastfriend", Rarity.RARE, "beastfriend", e("verdant")),
            passive("third_eye", Rarity.RARE, "third_eye", e("psychic")),
            passive("lifebloom", Rarity.RARE, "lifebloom", e("verdant")),
            reactive("executioners", Rarity.UNCOMMON, "executioners", "bolt", p("burst_damage"), e("blood")),
            reactive("desperate", Rarity.UNCOMMON, "desperate", "ground_eruption", p("burst_damage"), e("fire")),
            reactive("overwatch", Rarity.RARE, "overwatch", "bolt", p("burst_damage"), e("lightning")),
            reactive("tidebound", Rarity.UNCOMMON, "tidebound", "bolt", p("burst_damage"), e("water")),
            reactive("infernal", Rarity.UNCOMMON, "infernal", "bolt", p("burst_damage"), e("fire")),
            reactive("dawnbound", Rarity.UNCOMMON, "dawnbound", "bolt", p("burst_damage"), e("fire")),
            reactive("reapers", Rarity.UNCOMMON, "reapers", "ground_eruption", p("burst_damage"), e("necrotic")),
            reactive("duellist", Rarity.UNCOMMON, "duellist", "bolt", p("burst_damage"), e("force")),
            reactive("substitution", Rarity.UNCOMMON, "substitution", "ground_eruption", p("burst_damage"), e("void")),
            reactive("last_breath", Rarity.RARE, "last_breath", "ground_eruption", p("burst_damage"), e("psychic")),
            // rf386: the minimap, and its sixteen motifs spread over four relics.
            passive("minimap", Rarity.COMMON, "minimap", mo("map_watch", "map_bearings"), e("psychic")),
            passive("minimap_prospector", Rarity.RARE, "minimap", mo("map_lodes", "map_hoards", "map_contours"), e("earth")),
            passive("minimap_nightwatch", Rarity.FABLED, "minimap", mo("map_shadows", "map_cages", "map_warning", "map_herd", "map_horizons"), e("void")),
            passive("minimap_wayfarer", Rarity.MYTHIC, "minimap", mo("map_helm", "map_kin", "map_fallen", "map_hearth", "map_footsteps", "map_charts"),
                    e("spatial")),
            // Umbral (core.rite.UmbralRite): the umbral delivery at Fabled (sink, step, the hold), Mythic (the eclipse), and the
            // entries around it.
            spec("umbral", Rarity.FABLED, "umbral", p("burst_damage"), none(), none(), e("shadow")),
            spec("umbral_eclipse", Rarity.MYTHIC, "umbral", p("burst_damage", "shadow_bind"), none(), List.of("deep_shadow"), e("shadow")),
            spec("shadow_bind", Rarity.RARE, "bolt", p("shadow_bind"), none(), none(), e("void")),
            spec("nightfall", Rarity.RARE, "bolt", p("burst_damage"), mo("nightfall"), none(), e("shadow")),
            // rf453: Fortune (cornerstone 18).
            spec("roll_the_bones", Rarity.MYTHIC, "roll_the_bones", p("haste"), none(), m("loaded_dice"), e("radiance")),
            spec("jinx", Rarity.FABLED, "bolt", p("burst_damage", "jinx"), mo("double_or_nothing"), none(), e("metal")),
            // The Swarm cornerstone (core.rite.SwarmRite): a Rare cloud, Fabled queens and shapes, Mythic scattering.
            spec("swarm", Rarity.RARE, "swarm", p("burst_damage"), none(), none(), e("verdant")),
            spec("swarm_fabled", Rarity.FABLED, "swarm", p("burst_damage"), mo("hive_mind"), m("brood"), e("lightning")),
            spec("swarm_mythic", Rarity.MYTHIC, "swarm", p("burst_damage", "infest"), mo("hive_mind"), m("brood"), e("shadow")),
            spec("infest", Rarity.RARE, "bolt", p("burst_damage", "infest"), none(), none(), e("fire")),
            // The Transmutation cornerstone: a circle book, and at Mythic the forbidden circles.
            spec("transmute", Rarity.FABLED, "transmute", p("burst_damage"), none(), none(), e("earth")),
            spec("transmute_mythic", Rarity.MYTHIC, "transmute", p("burst_damage", "deconstruct"), mo("exchange"), m("circleless"), e("earth")),
            // Cornerstones 42, 43, 45, 49 (relic-powers/cornerstone-rites-ideas-5.md): each delivery at Rare and Mythic, and its payload.
            spec("hex_doll", Rarity.RARE, "hex_doll", p("burst_damage"), none(), none(), e("necrotic")),
            spec("hex_doll_mythic", Rarity.MYTHIC, "hex_doll", p("burst_damage"), mo("sympathy"), m("strong_link"), e("necrotic")),
            spec("lock_of_hair", Rarity.RARE, "bolt", p("burst_damage", "lock_of_hair"), none(), none(), e("blood")),
            spec("weave", Rarity.RARE, "weave", p("burst_damage"), none(), none(), e("psychic")),
            spec("weave_mythic", Rarity.MYTHIC, "weave", p("burst_damage"), mo("shared_fate"), m("long_thread"), e("psychic")),
            spec("knot", Rarity.RARE, "bolt", p("burst_damage", "knot"), none(), none(), e("spatial")),
            spec("sculpt", Rarity.RARE, "sculpt", p("burst_damage"), none(), none(), e("earth")),
            spec("sculpt_mythic", Rarity.MYTHIC, "sculpt", p("burst_damage"), mo("chain_blast"), m("fine_clay"), e("fire")),
            spec("clay_seed", Rarity.RARE, "bolt", p("burst_damage", "clay_seed"), none(), none(), e("earth")),
            spec("cultivate", Rarity.RARE, "cultivate", p("burst_damage"), none(), none(), e("force")),
            spec("cultivate_mythic", Rarity.MYTHIC, "cultivate", p("burst_damage"), mo("foundation"), m("steady_heart"), e("lightning")),
            spec("qi_strike", Rarity.RARE, "touch", p("burst_damage", "qi_strike"), none(), none(), e("force")),
            // The damage payloads (2026-10-23): one demo each, alone on its relic, as most will roll.
            spec("wound_rupture", Rarity.COMMON, "bolt", p("rupture"), none(), none(), e("ice")),
            spec("wound_impact", Rarity.COMMON, "touch", p("impact"), none(), none(), e("earth")),
            spec("wound_barbs", Rarity.COMMON, "bolt", p("barbs"), none(), none(), e("metal")),
            spec("wound_lacerate", Rarity.COMMON, "sweeping_arc", p("lacerate"), none(), none(), e("blood")),
            spec("wound_shrapnel", Rarity.COMMON, "bolt", p("shrapnel"), none(), none(), e("earth")),
            spec("wound_hone", Rarity.COMMON, "beam", p("hone"), none(), none(), e("lightning")),
            spec("wound_haymaker", Rarity.COMMON, "bolt", p("haymaker"), none(), none(), e("force")),
            spec("wound_coup_de_grace", Rarity.UNCOMMON, "bolt", p("coup_de_grace"), none(), none(), e("shadow")),
            spec("wound_ambush", Rarity.UNCOMMON, "touch", p("ambush"), none(), none(), e("shadow")),
            spec("wound_giantsbane", Rarity.UNCOMMON, "bolt", p("giantsbane"), none(), none(), e("force")),
            spec("wound_isolate", Rarity.UNCOMMON, "bolt", p("isolate"), none(), none(), e("wind")),
            spec("wound_catalyst", Rarity.FABLED, "bolt", p("slow", "catalyst"), none(), none(), e("fire")),
            spec("wound_spillover", Rarity.RARE, "nova", p("spillover"), none(), none(), e("fire")),
            spec("wound_breach", Rarity.RARE, "bolt", p("breach"), none(), none(), e("metal")),
            spec("wound_grievous", Rarity.RARE, "bolt", p("grievous"), none(), none(), e("necrotic")),
            spec("wound_aftershock", Rarity.RARE, "ground_eruption", p("aftershock"), none(), none(), e("earth")),
            // P7b: one per Backrooms floor (its delivery, one of its payloads and one of its motifs), and Noclip's seam.
            spec("floor_lobby", Rarity.UNCOMMON, "endless_hall", p("burst_damage", "live_outlet"), mo("fluorescent"), none(), e("lightning")),
            spec("floor_parkade", Rarity.UNCOMMON, "sodium_lamp", p("burst_damage"), mo("hit_and_run"), none(), e("fire")),
            spec("floor_boiler_rooms", Rarity.UNCOMMON, "steam_line", p("burst_damage", "tenderised"), mo("firebox"), none(), e("fire")),
            spec("floor_pool_rooms", Rarity.UNCOMMON, "wave_machine", p("burst_damage", "cold_plunge"), mo("splash_zone"), none(), e("water")),
            spec("floor_mall", Rarity.UNCOMMON, "pa_system", p("burst_damage", "posed"), mo("second_helping"), none(), e("force")),
            spec("floor_hotel", Rarity.UNCOMMON, "peephole", p("burst_damage"), mo("bed_and_breakfast"), none(), e("psychic")),
            spec("floor_school", Rarity.UNCOMMON, "paper_planes", p("burst_damage", "spitball"), mo("gold_star"), none(), e("force")),
            spec("floor_library", Rarity.UNCOMMON, "torn_pages", p("burst_damage", "paper_cut"), mo("paper_trail"), none(), e("void")),
            spec("noclip", Rarity.UNCOMMON, "noclip", p("burst_damage"), none(), none(), e("void"))
    );

    private static Spec passive(String id, Rarity r, String boon, List<String> elements) {
        return passive(id, r, boon, none(), elements);
    }

    /** A pure passive with its boon's own motifs (rf386: the minimap's). */
    private static Spec passive(String id, Rarity r, String boon, List<String> motifs, List<String> elements) {
        return new Spec("boon_" + id, r, "", "", none(), motifs, none(), elements, null, List.of("passive"), "", boon);
    }

    private static Spec reactive(String id, Rarity r, String trigger, String delivery, List<String> payloads, List<String> elements) {
        return new Spec(id, r, delivery, "", payloads, none(), none(), elements, null, List.of("reactive"), trigger, "");
    }

    /**
     * Demos whose point is their rank (rf124-rf128): a Mythic for each calamity (Unleash it with B), a Fabled
     * relic for each bargain, an awakened one, and the twins (the creative tab ties that one to its pair).
     */
    private record Ranked(Spec spec, String calamity, String bargain, int level) {}

    private static final List<Ranked> RANKED = List.of(
            calamity("world_stop", "psychic"), calamity("starfall", "fire"), calamity("armoury", "force"),
            calamity("singularity", "void"), calamity("unbound", "lightning"), calamity("pantheon", "necrotic"),
            calamity("blight", "verdant"), calamity("second_sky", "fire"), calamity("undoing", "psychic"),
            calamity("behemoth", "earth"), behemoth("sky", "lightning"), behemoth("sea", "water"),
            bargain(com.jams.relicforge.core.rank.Bargains.FLESH), bargain(com.jams.relicforge.core.rank.Bargains.HUNTED),
            bargain(com.jams.relicforge.core.rank.Bargains.STARVING), bargain(com.jams.relicforge.core.rank.Bargains.UNMENDED),
            bargain(com.jams.relicforge.core.rank.Bargains.SEALED), bargain(com.jams.relicforge.core.rank.Bargains.HUNGERING),
            new Ranked(spec("awakened", Rarity.FABLED, "bolt", p("burst_damage"), none(), none(), e("lightning")), "", "",
                    com.jams.relicforge.core.rank.RankRules.AWAKEN_LEVEL),
            new Ranked(spec("twins", Rarity.FABLED, "bolt", p("burst_damage"), none(), none(), e("ice")), "", "", 1));

    /** The id of the demo the creative tab gives with its twin. */
    public static final String TWINS = "twins";

    private static Ranked calamity(String kind, String element) {
        return new Ranked(spec("calamity_" + kind, Rarity.MYTHIC, "bolt", p("burst_damage"), none(), none(), e(element)), kind, "", 1);
    }

    /** rf135: a Behemoth that always rises with this body ({@code calamity_behemoth_sky}, {@code calamity_behemoth_sea}). */
    private static Ranked behemoth(String body, String element) {
        return new Ranked(spec("calamity_behemoth_" + body, Rarity.MYTHIC, "bolt", p("burst_damage"), none(), none(), e(element)),
                com.jams.relicforge.core.rank.BehemothCalamity.ID + ":" + body, "", 1);
    }

    private static Ranked bargain(String price) {
        return new Ranked(spec("bargain_" + price, Rarity.FABLED, "bolt", p("burst_damage"), none(), none(), e("blood")), "", price, 1);
    }

    public static List<Demo> all(AxisPool pool) {
        List<Demo> out = new ArrayList<>();
        for (Spec s : SPECS) out.add(new Demo(s.id(), build(s, pool)));
        for (Ranked r : RANKED) out.add(new Demo(r.spec().id(), ranked(r, build(r.spec(), pool))));
        return out;
    }

    public static List<String> ids() {
        List<String> out = new ArrayList<>(SPECS.stream().map(Spec::id).toList());
        for (Ranked r : RANKED) out.add(r.spec().id());
        return out;
    }

    private static RelicGenome ranked(Ranked r, RelicGenome g) {
        String[] kind = r.calamity().split(":", 2);
        com.jams.relicforge.core.rite.Rite calamity = r.calamity().isEmpty() ? com.jams.relicforge.core.rite.Rite.NONE
                : com.jams.relicforge.core.rank.Calamities.compose(com.jams.relicforge.core.rank.Calamities.get(kind[0]).orElseThrow(),
                new com.jams.relicforge.core.random.SeededRandom(g.seed()).fork("calamity"), g.elements());
        // (A Behemoth demo with a body always rises with it.)
        if (kind.length > 1) calamity = com.jams.relicforge.core.rank.BehemothCalamity.withBody(calamity, kind[1],
                new com.jams.relicforge.core.random.SeededRandom(g.seed()).fork("demo_body"));
        g = g.withRank(new com.jams.relicforge.core.rank.RankTraits(calamity, r.bargain()));
        return r.level() > 1 ? g.withLevel(r.level()) : g;
    }

    private static RelicGenome build(Spec s, AxisPool pool) {
        long base = Seeds.ofString("relicforge:demo:" + s.id());
        for (int i = 0; i < 10_000; i++) {
            RelicGenome g = genome(s, Seeds.combine(base, i));
            if (s.wanted() == null || s.wanted().test(EffectProfile.of(g, pool))) return g;
        }
        throw new IllegalStateException("no seed gives demo " + s.id() + " its wanted outcome");
    }

    private static RelicGenome genome(Spec s, long seed) {
        return new RelicGenome(seed, s.rarity(), 1, 1.0, s.delivery(), s.form(), s.payloads(), s.motifs(), s.modifiers(),
                s.elements(), List.of(), List.of(), "Test: " + title(s.id()), s.roles(), s.trigger(), s.boon());
    }

    private static String title(String id) {
        StringBuilder sb = new StringBuilder();
        for (String w : id.split("_")) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private static Spec spec(String id, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                             List<String> modifiers, List<String> elements) {
        return new Spec(id, r, delivery, defaultForm(delivery), payloads, motifs, modifiers, elements, null);
    }

    private static Spec conj(String id, Rarity r, String delivery, String form, List<String> payloads, List<String> motifs,
                             List<String> modifiers, List<String> elements) {
        return new Spec(id, r, delivery, form, payloads, motifs, modifiers, elements, null);
    }

    /** The original spear and flask demos keep their classic forms now that both are conjured. */
    private static String defaultForm(String delivery) {
        return switch (delivery) {
            case "thrown_spear" -> "javelin";
            case "lobbed_flask" -> "flask";
            case "orbiting_constructs" -> "blades";
            default -> "";
        };
    }

    private static Spec stacks(String id, String delivery, List<String> elements, String payoff) {
        return new Spec(id, Rarity.RARE, delivery, "", p("stacking_affliction"), mo("stack_threshold_payoff"), none(), elements,
                fx -> fx.payoff().equals(payoff));
    }

    private static List<String> p(String... ids) { return List.of(ids); }
    private static List<String> mo(String... ids) { return List.of(ids); }
    private static List<String> m(String... ids) { return List.of(ids); }
    private static List<String> e(String... ids) { return List.of(ids); }
    private static List<String> none() { return List.of(); }
}
