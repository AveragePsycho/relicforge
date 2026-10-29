package com.jams.relicforge.core.leaf.ascend;

import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.margin.MarginContent.Cond;
import com.jams.relicforge.core.leaf.margin.MarginContent.Proc;
import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every Path's Ascendancy (New Leaf depth pass, step 5; roster in the design doc's "Ascendancy roster" tab). Nodes with
 * no stats are rules, coded by id in {@code leaf.ascend}. Paths whose trees aren't written yet have none.
 */
public final class AscendTrees {
    private AscendTrees() {}

    private static final Map<Path, AscendTree> TREES = new EnumMap<>(Path.class);

    static {
        // Bloodcaster: the health they cast from, the bleeding they lay, the crew they pay for.
        tree(Path.BLOODCASTER, List.of("haemomancer", "sanguine_ward", "tithe"),
                List.of(rule("vein_tap"), rule("thin_blood"), when("sanguine_crown", Cond.HIGH_HEALTH, Stats.ELEMENT_POWER, 0.15, Stats.PHYSICAL_POWER, 0.15)),
                List.of(rule("open_wound"), rule("clotted_spear"), rule("arterial"), rule("exsanguinate"), rule("red_tide")),
                List.of(rule("scab"), when("thick_blood", Cond.LOW_HEALTH, Stats.KNOCKBACK_RES, 0.5, Stats.TOUGHNESS, 0.05),
                        proc("transfusion", Proc.OVERHEAL_ABSORB, 4), rule("second_pulse"), rule("clot")),
                List.of(rule("blood_price"), rule("shared_vein"), rule("haemal_sight"), rule("tithe_collector"), rule("red_tithe")),
                trial("blood_low_cast", 1), trial("blood_dry_boss", 1), trial("blood_casts", 200), trial("blood_keeper", 1));
        // Bare Soul: the ward, light feet, arts with nothing to lose.
        tree(Path.BARE_SOUL, List.of("unbowed", "lightfoot", "open_hand"),
                List.of(when("bare_nerve", Cond.WARDED, Stats.MOVE_SPEED, 0.05, Stats.ATTACK_SPEED, 0.05),
                        stats("open_palms", Stats.TOUGHNESS, 0.06, Stats.STATUS_RESIST, 0.05), rule("second_hide")),
                List.of(when("stand_bare", Cond.WARDED, Stats.RESISTANCE, 0.08), stats("hard_skin", Stats.ARMOR, 4), rule("breathe_in"),
                        rule("wardstone"), rule("bare_bastion")),
                List.of(stats("light_step", Stats.MOVE_SPEED, 0.06), when("unburdened", Cond.SPRINTING, Stats.ATTACK_SPEED, 0.10, Stats.MOVE_SPEED, 0.04),
                        when("slip_aside", Cond.RECENT_HIT_TAKEN, Stats.MOVE_SPEED, 0.15), rule("soft_landing"),
                        when("unencumbered", Cond.SPRINTING, Stats.STAMINA_REGEN, 1.0)),
                List.of(rule("empty_hands"), when("knuckle_down", Cond.LOW_HEALTH, Stats.MELEE_DAMAGE, 0.15, Stats.PHYSICAL_POWER, 0.10),
                        rule("ward_breaker"), rule("shatter_back"), rule("nothing_to_lose")),
                trial("bare_head", 1), trial("bare_arts", 50), trial("bare_regrow", 20), trial("bare_fall", 1));
        // Duelist: the parry, the mark, the ring.
        tree(Path.DUELIST, List.of("riposte", "marked", "arena"),
                List.of(stats("en_garde", Stats.CRIT_CHANCE, 0.04), rule("measure"), when("footwork", Cond.RECENT_HIT_TAKEN, Stats.MOVE_SPEED, 0.12)),
                List.of(when("parry_stance", Cond.SHIELD, Stats.ARMOR, 4, Stats.KNOCKBACK_RES, 0.3), rule("counter"), rule("bind"),
                        rule("quick_return"), rule("perfect_riposte")),
                List.of(rule("marked_prey"), stats("keen_grudge", Stats.CRIT_DAMAGE, 0.20), rule("read_the_guard"), rule("called_target"),
                        rule("death_mark")),
                List.of(when("ring_sense", Cond.ALONE, Stats.TOUGHNESS, 0.08), rule("hold_the_line"), rule("cleared_floor"),
                        rule("scratch_the_ring"), rule("ring_out")),
                trial("duel_elites", 10), trial("duel_crowd", 20), trial("duel_blocks", 100), trial("duel_alone", 1));
        // Tidebound: the deep, the current, the rain.
        tree(Path.TIDEBOUND, List.of("depths", "current", "rain"),
                List.of(when("gills", Cond.IN_WATER, Stats.MANA_REGEN, 0.30, Stats.STAMINA_REGEN, 0.30),
                        stats("salt_skin", Stats.resistance("water"), 0.15, Stats.resistance("ice"), 0.10), stats("brine", Stats.HEALING_POWER, 0.10)),
                List.of(when("deep_breath", Cond.IN_WATER, Stats.TOUGHNESS, 0.10), when("pressure_ward", Cond.DEEP_WATER, Stats.RESISTANCE, 0.10, Stats.TOUGHNESS, 0.05),
                        rule("abyssal_sight"), rule("crush_depth"), rule("pressure_native")),
                List.of(when("undercurrent", Cond.IN_WATER, Stats.ATTACK_SPEED, 0.10, Stats.COOLDOWN_RECOVERY, 0.05), rule("drag"),
                        stats("wake", Stats.power("water"), 0.15), rule("eddy"), rule("undertow")),
                List.of(when("petrichor", Cond.IN_RAIN, Stats.HEALTH_REGEN, 0.5), when("storm_blood", Cond.IN_RAIN, Stats.power("lightning"), 0.15, Stats.power("water"), 0.10),
                        rule("downpour"), when("cloudburst", Cond.IN_RAIN, Stats.ELEMENT_POWER, 0.10, Stats.MOVE_SPEED, 0.05), rule("raincaller")),
                trial("tide_abyss", 500), trial("tide_swim", 5000), trial("tide_storm", 30), trial("tide_boss", 1));
        // Alchemist: poisons and flasks, the crew's physician, the dose turned to power.
        tree(Path.ALCHEMIST, List.of("toxicologist", "physician", "transmuter"),
                List.of(stats("strong_stomach", Stats.STATUS_RESIST, 0.10, Stats.resistance("corrosive"), 0.15), rule("measured_dose"),
                        rule("lingering_draught")),
                List.of(stats("bitter_edge", Stats.power("corrosive"), 0.15), rule("tolerance"), rule("fumes"), rule("wide_splash"), rule("plague_flask")),
                List.of(stats("bedside", Stats.HEALING_POWER, 0.12), rule("shared_cup"), when("triage", Cond.NEAR_CREW, Stats.HEALTH_REGEN, 0.4),
                        rule("steady_pulse"), rule("field_surgery")),
                List.of(stats("reagent_sense", Stats.ELEMENT_POWER, 0.08), when("quick_brew", Cond.DOSED, Stats.ELEMENT_POWER, 0.10, Stats.PHYSICAL_POWER, 0.10),
                        rule("catalyst"), when("volatile_mix", Cond.DOSED, Stats.CRIT_CHANCE, 0.08), rule("philosophers_draught")),
                trial("alch_brink", 1), trial("alch_doses", 50), trial("alch_kinds", 8), trial("alch_boss", 1));
        // Afterimage: stronger echoes, slipping about, being somewhere else.
        tree(Path.AFTERIMAGE, List.of("echo", "phase", "fade"),
                List.of(rule("lingering_shade"), rule("quick_echo"), stats("light_trace", Stats.COOLDOWN_RECOVERY, 0.06)),
                List.of(when("bright_echo", Cond.RECENT_CAST, Stats.ELEMENT_POWER, 0.10), rule("resonant_echo"), rule("thin_veil"),
                        rule("returned_breath"), rule("second_afterimage")),
                List.of(stats("shade_step", Stats.MOVE_SPEED, 0.06), when("slip", Cond.RECENT_CAST, Stats.MOVE_SPEED, 0.10), rule("fade_hit"),
                        when("phase_guard", Cond.RECENT_CAST, Stats.TOUGHNESS, 0.10), rule("swap_places")),
                List.of(stats("half_seen", Stats.CRIT_CHANCE, 0.04), rule("sidelong"), rule("out_of_sight"),
                        when("ghostwalk", Cond.RECENT_CAST, Stats.STATUS_RESIST, 0.10, Stats.MOVE_SPEED, 0.04), rule("never_here")),
                trial("after_kill", 1), trial("after_images", 300), trial("after_untouched", 25), trial("after_triple", 1));
        // Few Relics: the one relic cast most, the three woven together, room for Commons.
        tree(Path.FEW_RELICS, List.of("devoted", "triad", "collector"),
                List.of(stats("steady_three", Stats.ELEMENT_POWER, 0.06), stats("sharp_focus", Stats.COOLDOWN_RECOVERY, 0.06),
                        stats("few_hands", Stats.MAX_MANA, 15, Stats.MAX_STAMINA, 10)),
                List.of(rule("favourite"), stats("devout", Stats.BOON_EFFICIENCY, 0.10, Stats.REACTIVE_RECOVERY, 0.10),
                        stats("practised_hand", Stats.CRIT_CHANCE, 0.05), rule("litany"), rule("devotion")),
                List.of(rule("interlace"), when("three_notes", Cond.RECENT_CAST, Stats.ATTACK_SPEED, 0.08, Stats.COOLDOWN_RECOVERY, 0.08),
                        rule("braided"), stats("balanced_load", Stats.MAX_MANA, 10, Stats.MAX_STAMINA, 10), rule("tight_weave")),
                List.of(stats("keepsake", Stats.BOON_EFFICIENCY, 0.08), rule("common_touch"), stats("pocket_charm", Stats.REACTIVE_RECOVERY, 0.12),
                        rule("humble_kit"), rule("fourth_hand")),
                trial("few_one", 1), trial("few_casts", 300), trial("few_kills", 150), trial("few_level", 1));
        // Iron Hands: the fist school, the iron body, the pressure points.
        tree(Path.IRON_HANDS, List.of("fist_school", "iron_body", "pressure_points"),
                List.of(stats("iron_breath", Stats.MAX_STAMINA, 20), stats("hard_palms", Stats.MELEE_DAMAGE, 0.08, Stats.PHYSICAL_POWER, 0.05),
                        when("steady_stance", Cond.STILL, Stats.KNOCKBACK_RES, 0.4, Stats.TOUGHNESS, 0.06)),
                List.of(rule("first_form"), when("flowing_strikes", Cond.RECENT_KILL, Stats.ATTACK_SPEED, 0.12, Stats.STAMINA_REGEN, 0.3),
                        rule("closing_distance"), stats("stamina_well", Stats.STAMINA_REGEN, 0.25), rule("thousand_palms")),
                List.of(stats("stone_skin", Stats.ARMOR, 4), stats("rooted_feet", Stats.KNOCKBACK_RES, 0.3, Stats.STATUS_RESIST, 0.06),
                        when("breath_control", Cond.LOW_HEALTH, Stats.STAMINA_REGEN, 0.5, Stats.TOUGHNESS, 0.10), rule("unbreaking"), rule("iron_skin")),
                List.of(rule("nerve_strike"), stats("vital_point", Stats.CRIT_CHANCE, 0.05), rule("shatter_point"), rule("numbing_blow"),
                        rule("severed_meridian")),
                trial("iron_elite", 1), trial("iron_arts", 1000), trial("iron_streak", 30), trial("iron_head", 1));
        // Feral: the pack, the burrow, the apex shape.
        tree(Path.FERAL, List.of("pack", "burrower", "apex"),
                List.of(stats("thick_pelt", Stats.ARMOR, 3, Stats.TOUGHNESS, 0.05), when("night_eyes", Cond.NIGHT, Stats.CRIT_CHANCE, 0.05, Stats.MOVE_SPEED, 0.04),
                        stats("claws_out", Stats.MELEE_DAMAGE, 0.10)),
                List.of(rule("howl"), rule("pack_hunt"), rule("den_mother"), rule("feeding"), rule("alpha")),
                List.of(rule("stone_claws"), stats("earth_sense", Stats.resistance("earth"), 0.15), stats("burrow_skin", Stats.ARMOR, 2, Stats.KNOCKBACK_RES, 0.2),
                        rule("deep_dig"), rule("tunneller")),
                List.of(when("hunger", Cond.RECENT_KILL, Stats.MELEE_DAMAGE, 0.15), when("wild_heart", Cond.LOW_HEALTH, Stats.ATTACK_SPEED, 0.15),
                        rule("shape_memory"), rule("bloodied_maw"), rule("true_shape")),
                trial("feral_climb", 200), trial("feral_bare", 100), trial("feral_dig", 1000), trial("feral_boss", 1));
        // Warden of Beasts: tamed beasts, conjured arms, the flock of summons.
        tree(Path.WARDEN_OF_BEASTS, List.of("beastmaster", "conjurer", "flock"),
                List.of(rule("kinship"), stats("keepers_calm", Stats.STATUS_RESIST, 0.08, Stats.TOUGHNESS, 0.05), rule("fed_by_the_pack")),
                List.of(rule("strong_bond"), rule("quick_fang"), rule("venom_fang"), rule("leash_snap"), rule("pack_law")),
                List.of(rule("steady_arms"), rule("honed_arms"), rule("sentinel_watch"), rule("arms_ward"), rule("standing_arms")),
                List.of(rule("swarm_call"), rule("wingbeat"), rule("one_more"), rule("shelter"), rule("murmuration")),
                trial("warden_hands_off", 1), trial("warden_allies", 100), trial("warden_tame", 5), trial("warden_boss", 1));
        // Smith-Born: the weapon, the armour, the alloy.
        tree(Path.SMITH_BORN, List.of("weaponsmith", "armourer", "alloyist"),
                List.of(rule("steady_anvil"), stats("forge_hardened", Stats.resistance("fire"), 0.15, Stats.TOUGHNESS, 0.04), rule("shard_sense")),
                List.of(stats("true_edge", Stats.MELEE_DAMAGE, 0.10), stats("balanced_blade", Stats.ATTACK_SPEED, 0.08), rule("whetted"),
                        when("blooded_steel", Cond.RECENT_KILL, Stats.MELEE_DAMAGE, 0.15), rule("living_steel")),
                List.of(stats("riveted", Stats.ARMOR, 3), stats("padded", Stats.KNOCKBACK_RES, 0.2, Stats.TOUGHNESS, 0.05), stats("mail_sense", Stats.RESISTANCE, 0.06),
                        rule("field_repair"), rule("second_skin")),
                List.of(rule("flux"), rule("tempering"), stats("assay", Stats.ARMOR_PEN, 0.08), stats("smelters_eye", Stats.CRIT_DAMAGE, 0.15),
                        rule("named_metal")),
                trial("smith_perfect", 1), trial("smith_forge", 10), trial("smith_steel", 200), trial("smith_boss", 1));
    }

    /** The Path's Ascendancy, or null while it is unwritten. */
    public static AscendTree tree(Path path) {
        return path == null ? null : TREES.get(path);
    }

    public static List<AscendTree> all() {
        return List.copyOf(TREES.values());
    }

    /** The tree holding node {@code id}, or null. */
    public static AscendTree holding(String id) {
        for (AscendTree t : TREES.values()) if (t.node(id) != null) return t;
        return null;
    }

    // ---- building ----------------------------------------------------------------------------------------------------

    /** A node before its place is known. */
    private record Spec(String id, Cond when, Map<String, Double> stats, Proc proc, double value) {}

    private static void tree(Path path, List<String> branches, List<Spec> roots, List<Spec> b0, List<Spec> b1, List<Spec> b2,
                             AscendTree.Trial... trials) {
        List<AscendNode> nodes = new ArrayList<>();
        for (int i = 0; i < roots.size(); i++) nodes.add(place(roots.get(i), -1, i));
        List<List<Spec>> bs = List.of(b0, b1, b2);
        for (int b = 0; b < bs.size(); b++) for (int i = 0; i < bs.get(b).size(); i++) nodes.add(place(bs.get(b).get(i), b, i));
        TREES.put(path, new AscendTree(path, List.copyOf(branches), List.copyOf(nodes), List.of(trials)));
    }

    private static AscendNode place(Spec s, int branch, int tier) {
        return new AscendNode(s.id(), branch, tier, s.when(), s.stats(), s.proc(), s.value());
    }

    /** A rule node: what it does is coded by id. */
    private static Spec rule(String id) {
        return new Spec(id, Cond.ALWAYS, Map.of(), Proc.NONE, 0);
    }

    private static Spec stats(String id, Object... kv) {
        return new Spec(id, Cond.ALWAYS, map(kv), Proc.NONE, 0);
    }

    private static Spec when(String id, Cond when, Object... kv) {
        return new Spec(id, when, map(kv), Proc.NONE, 0);
    }

    private static Spec proc(String id, Proc proc, double value, Object... kv) {
        return new Spec(id, Cond.ALWAYS, map(kv), proc, value);
    }

    private static AscendTree.Trial trial(String id, int goal) {
        return new AscendTree.Trial(id, goal);
    }

    private static Map<String, Double> map(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return Collections.unmodifiableMap(m);
    }
}
