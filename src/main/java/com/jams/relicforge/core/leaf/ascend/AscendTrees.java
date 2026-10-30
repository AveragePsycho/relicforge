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
        // Unbound: borrowed Crowns, the plain Margin, every page's lessons.
        tree(Path.UNBOUND, List.of("borrower", "plainsong", "student"),
                List.of(stats("plain_hand", Stats.ELEMENT_POWER, 0.05, Stats.PHYSICAL_POWER, 0.05), stats("plain_body", Stats.TOUGHNESS, 0.05, Stats.HEALTH_REGEN, 0.2),
                        stats("plain_mind", Stats.MAX_MANA, 10, Stats.MAX_STAMINA, 10)),
                List.of(rule("worn_paths"), when("old_habits", Cond.RECENT_KILL, Stats.ATTACK_SPEED, 0.08), stats("well_read", Stats.COOLDOWN_RECOVERY, 0.06),
                        rule("borrowed_crown"), rule("palimpsest_soul")),
                List.of(rule("plain_strokes"), stats("even_tempo", Stats.CRIT_CHANCE, 0.04), stats("measured", Stats.STATUS_RESIST, 0.08, Stats.TOUGHNESS, 0.05),
                        rule("full_margin"), rule("unwritten")),
                List.of(rule("lesson_learned"), stats("notes_in_margin", Stats.BOON_EFFICIENCY, 0.08, Stats.REACTIVE_RECOVERY, 0.08), rule("crib_sheet"),
                        when("study_group", Cond.NEAR_CREW, Stats.COOLDOWN_RECOVERY, 0.08), rule("every_page")),
                trial("unbound_crowns", 3), trial("unbound_head", 1), trial("unbound_boss", 1), trial("unbound_elites", 30));
        // Hunted: the prey that hides, the rival that turns, the trophies kept.
        tree(Path.HUNTED, List.of("prey", "rival", "trophy"),
                List.of(when("hunted_nerves", Cond.RECENT_HIT_TAKEN, Stats.MOVE_SPEED, 0.08), stats("watchful", Stats.STATUS_RESIST, 0.06, Stats.TOUGHNESS, 0.04),
                        stats("quarry_sense", Stats.CRIT_CHANCE, 0.04)),
                List.of(when("light_sleeper", Cond.OUT_OF_COMBAT, Stats.MOVE_SPEED, 0.06, Stats.HEALTH_REGEN, 0.3), rule("cold_trail"),
                        when("doubling_back", Cond.SPRINTING, Stats.MOVE_SPEED, 0.06), rule("lie_low"), rule("gone_to_ground")),
                List.of(rule("know_thyself"), rule("rivalry"), rule("spoils"), rule("sparring"), rule("better_copy")),
                List.of(rule("pelt"), when("grim_collection", Cond.RECENT_KILL, Stats.CRIT_DAMAGE, 0.15), stats("hunting_lodge", Stats.ARMOR, 3),
                        rule("fresh_kill"), rule("mounted_head")),
                trial("hunted_lesson", 1), trial("hunted_three", 3), trial("hunted_clean", 1), trial("hunted_elites", 15));
        // Lost: the way out, the late shift, the keys.
        tree(Path.LOST, List.of("wayfinder", "night_shift", "keyholder"),
                List.of(when("lobby_legs", Cond.IN_BACKROOMS, Stats.MOVE_SPEED, 0.06), when("worn_badge", Cond.IN_BACKROOMS, Stats.TOUGHNESS, 0.06, Stats.STATUS_RESIST, 0.06),
                        when("clocked_in", Cond.IN_BACKROOMS, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06)),
                List.of(rule("mapped_halls"), when("familiar_hum", Cond.IN_BACKROOMS, Stats.COOLDOWN_RECOVERY, 0.08), rule("sure_footing"),
                        rule("known_doors"), rule("exit_sense")),
                List.of(rule("dark_adapted"), rule("late_hours"), rule("union_rules"), rule("graveyard_shift"), rule("overtimer")),
                List.of(stats("janitors_keys", Stats.ARMOR, 2, Stats.KNOCKBACK_RES, 0.2), rule("pass_card"),
                        when("pocket_change", Cond.IN_BACKROOMS, Stats.CRIT_CHANCE, 0.05), rule("quick_exit"), rule("master_key")),
                trial("lost_overtime", 1), trial("lost_floors", 5), trial("lost_head", 1), trial("lost_deeds", 20));
        // Blightborn: kin of the Hive, the spore, the siphon.
        tree(Path.BLIGHTBORN, List.of("hivekin", "spore", "siphon"),
                List.of(stats("chitin_skin", Stats.ARMOR, 3), when("hive_sense", Cond.IN_BLIGHT, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06),
                        stats("strain_blood", Stats.STATUS_RESIST, 0.10)),
                List.of(rule("kin_scent"), rule("swarm_tongue"), when("brood_ward", Cond.IN_BLIGHT, Stats.TOUGHNESS, 0.08), stats("royal_jelly", Stats.HEALTH_REGEN, 0.4),
                        rule("crowned")),
                List.of(rule("spore_touch"), when("rot", Cond.RECENT_KILL, Stats.ELEMENT_POWER, 0.10), rule("mycelial"), stats("fruiting", Stats.CRIT_CHANCE, 0.04),
                        rule("bloom")),
                List.of(rule("ichor_tap"), stats("thick_ichor", Stats.HEALING_POWER, 0.15), rule("drain_strain"),
                        when("vein_reader", Cond.LOW_HEALTH, Stats.TOUGHNESS, 0.10), rule("ichor_heart")),
                trial("blightborn_hold", 120), trial("blightborn_kills", 100), trial("blightborn_boss", 1), trial("blightborn_ichor", 64));
        // Hollow: the quirks, the nameless, the mask.
        tree(Path.HOLLOW, List.of("quirkwright", "nameless", "mask"),
                List.of(stats("empty_vessel", Stats.MAX_MANA, 10, Stats.MAX_STAMINA, 10), stats("blank_face", Stats.STATUS_RESIST, 0.08),
                        when("quiet_steps", Cond.SPRINTING, Stats.MOVE_SPEED, 0.05)),
                List.of(rule("odd_habits"), rule("oddities"), when("tic", Cond.RECENT_CAST, Stats.ATTACK_SPEED, 0.08),
                        stats("nervous_energy", Stats.COOLDOWN_RECOVERY, 0.06), rule("every_quirk_twice")),
                List.of(rule("forgettable"), when("no_face", Cond.OUT_OF_COMBAT, Stats.MOVE_SPEED, 0.08), rule("slip_away"), rule("faceless_strike"),
                        rule("unnamed")),
                List.of(rule("half_mask"), stats("masquerade", Stats.BOON_EFFICIENCY, 0.10), when("stage_presence", Cond.NEAR_CREW, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06),
                        when("quick_change", Cond.RECENT_KILL, Stats.MOVE_SPEED, 0.08), rule("borrowed_face")),
                trial("hollow_title", 1), trial("hollow_grown", 1), trial("hollow_findings", 25), trial("hollow_unseen", 30));
        // Hearthbound: the homestead, the long tether, the open door.
        tree(Path.HEARTHBOUND, List.of("homestead", "long_tether", "hospitality"),
                List.of(stats("home_cooking", Stats.HEALTH_REGEN, 0.3), stats("stout_door", Stats.ARMOR, 2),
                        when("warm_heart", Cond.OUT_OF_COMBAT, Stats.HEALTH_REGEN, 1.0)),
                List.of(rule("hearth_mend"), rule("barricade"), stats("doorstep", Stats.TOUGHNESS, 0.05), rule("watchful_home"), rule("keep")),
                List.of(rule("wide_hearth"), stats("road_rations", Stats.MAX_STAMINA, 15, Stats.STAMINA_REGEN, 0.15), rule("homesick"),
                        when("wanderer", Cond.SPRINTING, Stats.MOVE_SPEED, 0.06), rule("hearth_lantern")),
                List.of(rule("welcome_mat"), rule("shared_table"), when("good_host", Cond.NEAR_CREW, Stats.HEALING_POWER, 0.10),
                        stats("full_board", Stats.BOON_EFFICIENCY, 0.08), rule("open_door")),
                trial("hearth_kills", 100), trial("hearth_far", 1), trial("hearth_build", 500), trial("hearth_crew", 1));
        // Phantom Arms: the armoury, the thrower, the ghost temper.
        tree(Path.PHANTOM_ARMS, List.of("armoury", "thrower", "ghost_temper"),
                List.of(stats("phantom_grip", Stats.ATTACK_SPEED, 0.06), stats("spectral_body", Stats.TOUGHNESS, 0.05), stats("ghost_sight", Stats.CRIT_CHANCE, 0.04)),
                List.of(when("keen_edge", Cond.RECENT_KILL, Stats.MELEE_DAMAGE, 0.10), rule("spectral_reach"), stats("heavy_phantom", Stats.MELEE_DAMAGE, 0.10),
                        rule("war_chest"), rule("arsenal")),
                List.of(stats("light_hands", Stats.ATTACK_SPEED, 0.08), rule("quick_hands"), when("steady_aim", Cond.STILL, Stats.CRIT_CHANCE, 0.06),
                        rule("return_flight"), rule("boomerang")),
                List.of(stats("cold_iron", Stats.ARMOR_PEN, 0.08), when("spirit_edge", Cond.RECENT_CAST, Stats.ELEMENT_POWER, 0.08), rule("tempered_ghost"),
                        rule("phantom_guard"), rule("ghost_steel")),
                trial("phantom_kills", 200), trial("phantom_elite", 1), trial("phantom_boss", 1), trial("phantom_growth", 1));
        // Glasswork: the pane, the shard, the lens.
        tree(Path.GLASSWORK, List.of("pane", "shard", "lens"),
                List.of(stats("clear_view", Stats.CRIT_CHANCE, 0.04), stats("thin_walls", Stats.MOVE_SPEED, 0.05), stats("annealed", Stats.HEALTH_REGEN, 0.3)),
                List.of(rule("quick_glaze"), rule("frosted"), stats("thick_glass", Stats.ARMOR, 2), rule("glazier"), rule("leaded_glass")),
                List.of(rule("splinters"), when("sharp_edges", Cond.RECENT_HIT_TAKEN, Stats.CRIT_DAMAGE, 0.15), rule("glass_rain"),
                        stats("brittle_strike", Stats.CRIT_CHANCE, 0.05), rule("shatter")),
                List.of(rule("lens_flare"), when("magnify", Cond.HIGH_HEALTH, Stats.ELEMENT_POWER, 0.08), stats("clear_mind", Stats.COOLDOWN_RECOVERY, 0.06),
                        when("focal_point", Cond.STILL, Stats.CRIT_CHANCE, 0.08), rule("burning_glass")),
                trial("glass_panes", 100), trial("glass_full", 50), trial("glass_boss", 1), trial("glass_edge", 20));
        // Skyborn: the gale, the stoop, the kite.
        tree(Path.SKYBORN, List.of("gale", "stoop", "kite"),
                List.of(stats("hollow_bones", Stats.MOVE_SPEED, 0.05), stats("keen_eye", Stats.CRIT_CHANCE, 0.04), when("thin_air", Cond.AIRBORNE, Stats.ATTACK_SPEED, 0.08)),
                List.of(rule("updraft"), when("crosswind", Cond.AIRBORNE, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06), rule("gust"),
                        stats("second_wind", Stats.STAMINA_REGEN, 0.25), rule("tailwind")),
                List.of(when("talons", Cond.AIRBORNE, Stats.CRIT_DAMAGE, 0.15), rule("plunge"), stats("heavy_landing", Stats.KNOCKBACK_RES, 0.3),
                        when("falling_star", Cond.AIRBORNE, Stats.CRIT_CHANCE, 0.06), rule("meteor")),
                List.of(rule("spotter"), rule("kite_string"), when("windbreak", Cond.NEAR_CREW, Stats.TOUGHNESS, 0.06),
                        stats("high_watch", Stats.COOLDOWN_RECOVERY, 0.06), rule("lift")),
                trial("sky_fall", 1), trial("sky_kills", 50), trial("sky_glide", 1000), trial("sky_boss", 1));
        // Revenant: the grave, the wraith, the lich.
        tree(Path.REVENANT, List.of("grave", "wraith", "lich"),
                List.of(stats("grave_dirt", Stats.ARMOR, 2), stats("cold_blood", Stats.STATUS_RESIST, 0.08), stats("dead_weight", Stats.KNOCKBACK_RES, 0.2)),
                List.of(rule("chill_touch"), when("frost_breath", Cond.LOW_HEALTH, Stats.ELEMENT_POWER, 0.10), rule("shallow_grave"),
                        stats("grave_cold", Stats.TOUGHNESS, 0.06), rule("cold_hands")),
                List.of(when("pale", Cond.OUT_OF_COMBAT, Stats.MOVE_SPEED, 0.08), rule("haunt"), rule("restless"), stats("ghost_touch", Stats.CRIT_CHANCE, 0.05),
                        rule("unseen_rise")),
                List.of(rule("bone_ward"), stats("soul_jar", Stats.MAX_MANA, 15), rule("grave_bargain"),
                        when("lich_mind", Cond.LOW_HEALTH, Stats.COOLDOWN_RECOVERY, 0.10), rule("phylactery")),
                trial("rev_rise", 5), trial("rev_rise_kill", 1), trial("rev_boss", 1), trial("rev_low", 60));
        // Staff: housekeeping, security, management.
        tree(Path.STAFF, List.of("housekeeping", "security", "management"),
                List.of(stats("name_badge", Stats.MOVE_SPEED, 0.04), stats("uniform", Stats.ARMOR, 2), stats("clipboard", Stats.COOLDOWN_RECOVERY, 0.04)),
                List.of(stats("fresh_linens", Stats.HEALTH_REGEN, 0.3), rule("master_list"), when("spotless", Cond.IN_BACKROOMS, Stats.RESISTANCE, 0.05),
                        rule("night_porter"), rule("turn_down")),
                List.of(stats("patrol", Stats.KNOCKBACK_RES, 0.2), rule("keycard"), rule("riot_gear"), rule("blight_watch"), rule("lockdown")),
                List.of(stats("chain_of_command", Stats.MAX_MANA, 10), rule("overtime_pay"),
                        when("quarterly", Cond.RECENT_KILL, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06), rule("memo"), rule("middle_manager")),
                trial("staff_calm", 600), trial("staff_head", 1), trial("staff_blight", 50), trial("staff_floors", 4));
        // Oathbound: the penitent, the zealot, the knight.
        tree(Path.OATHBOUND, List.of("penitent", "zealot", "knight"),
                List.of(stats("steadfast", Stats.TOUGHNESS, 0.04), stats("pious", Stats.STATUS_RESIST, 0.06), stats("oath_ink", Stats.MAX_MANA, 10)),
                List.of(stats("contrition", Stats.HEALTH_REGEN, 0.3), rule("scourge"), when("vigil", Cond.NIGHT, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06),
                        rule("penance"), rule("hair_shirt")),
                List.of(stats("fervour", Stats.ATTACK_SPEED, 0.05), rule("witness"), when("zeal", Cond.RECENT_KILL, Stats.CRIT_CHANCE, 0.05), rule("banner"),
                        rule("crusade")),
                List.of(stats("squire", Stats.ARMOR, 2), rule("chivalry"), when("honour_bound", Cond.HIGH_HEALTH, Stats.CRIT_DAMAGE, 0.12), rule("sworn_blade"),
                        rule("unbroken_word")),
                trial("oath_kept", 3), trial("oath_stacks", 8), trial("oath_streak", 3), trial("oath_boss", 1));
        // Contractor: the fixer, the broker, the enforcer.
        tree(Path.CONTRACTOR, List.of("fixer", "broker", "enforcer"),
                List.of(stats("fine_print", Stats.CRIT_CHANCE, 0.03), stats("hard_bargain", Stats.ELEMENT_POWER, 0.04, Stats.PHYSICAL_POWER, 0.04),
                        stats("on_the_clock", Stats.MOVE_SPEED, 0.04)),
                List.of(stats("quiet_work", Stats.ARMOR_PEN, 0.05), rule("no_witnesses"), rule("tidy_up"), stats("professional", Stats.COOLDOWN_RECOVERY, 0.05),
                        rule("clean_job")),
                List.of(stats("middleman", Stats.MANA_REGEN, 0.2), rule("commission"), when("networking", Cond.NEAR_CREW, Stats.TOUGHNESS, 0.05), rule("retainer"),
                        rule("subcontract")),
                List.of(stats("muscle", Stats.PHYSICAL_POWER, 0.05), rule("collections"), when("strongarm", Cond.RECENT_HIT_TAKEN, Stats.PHYSICAL_POWER, 0.08),
                        rule("intimidation"), rule("hostile_takeover")),
                trial("con_done", 5), trial("con_risky", 1), trial("con_clean", 1), trial("con_dethrone", 1));
        // Bonded: the shield, the blood, the soul.
        tree(Path.BONDED, List.of("shield_bond", "blood_bond", "soul_bond"),
                List.of(stats("kin_ties", Stats.TOUGHNESS, 0.04), stats("twin_step", Stats.MOVE_SPEED, 0.04), stats("shared_breath", Stats.STAMINA_REGEN, 0.2)),
                List.of(rule("interpose"), stats("shared_plate", Stats.ARMOR, 2), when("bulwark_pair", Cond.NEAR_CREW, Stats.TOUGHNESS, 0.06),
                        stats("guard_stance", Stats.KNOCKBACK_RES, 0.2), rule("take_the_blow")),
                List.of(rule("lifeline"), stats("pulse_link", Stats.HEALTH_REGEN, 0.3), rule("loving_cup"), rule("last_breath"), rule("one_pulse")),
                List.of(rule("shared_sight"), when("kindred", Cond.NEAR_CREW, Stats.ELEMENT_POWER, 0.06, Stats.PHYSICAL_POWER, 0.06), rule("mirror_ink"),
                        rule("soul_tether"), rule("one_soul")),
                trial("bond_head", 1), trial("bond_revive", 2), trial("bond_travel", 2000), trial("bond_hold", 1));
        // Scrivener: the calligrapher, the rubricator, the copyist.
        tree(Path.SCRIVENER, List.of("calligrapher", "rubricator", "copyist"),
                List.of(stats("quill_hand", Stats.MAX_MANA, 10), stats("ink_stained", Stats.MANA_REGEN, 0.2), stats("ruled_lines", Stats.ARMOR, 2)),
                List.of(stats("fine_nib", Stats.CRIT_CHANCE, 0.04), rule("light_hand"), when("steady_line", Cond.STILL, Stats.ELEMENT_POWER, 0.08), rule("blotting"),
                        rule("clean_line")),
                List.of(rule("red_ink"), stats("gilt", Stats.ELEMENT_POWER, 0.05), when("illuminated", Cond.HIGH_HEALTH, Stats.CRIT_DAMAGE, 0.12), rule("heavy_stroke"),
                        rule("grand_hand")),
                List.of(stats("tracing", Stats.COOLDOWN_RECOVERY, 0.05), rule("margin_note"), when("duplicate", Cond.RECENT_CAST, Stats.ELEMENT_POWER, 0.06),
                        rule("carbon"), rule("fair_copy")),
                trial("scriv_fires", 300), trial("scriv_kills", 50), trial("scriv_full", 1), trial("scriv_boss", 1));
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
