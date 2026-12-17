package com.jams.relicforge.core.season;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The keys Relicforge keeps in a player's own data (Entity.getPersistentData and its PlayerPersisted part), sorted
 * into {@link WipeSection}s. A season wipe takes every key that starts with "relic" (any case) or is named here,
 * except {@link #KEEP}: what a key isn't sorted into goes with {@link WipeSection#RITES}.
 *
 * <p>SeasonKeysTest reads every String constant in a file that touches getPersistentData and fails on one that is
 * neither sorted here nor listed in {@link #NOT_PLAYER}, so a new store can't slip past a wipe. Pure.
 */
public final class PlayerKeys {
    private PlayerKeys() {}

    /** Never wiped: where to go back to, a book already given, travel in progress, short-lived timers. */
    public static final Set<String> KEEP = Set.of("RelicforgeReturn", "relicforge_guide_given", "relicforge.waymark",
            "relicforge_lantern", "RelicforgeSlip", "RelicforgeControlOwner", "RelicforgeControlFrom",
            "relicforge_blight_marked", "relicforge_blight_shoved", "relicforge_blight_reel_free", "relicforge_research_from",
            "relicforge_offplan_from", "relicforge_renovation_from", "relicforge_hatch_back", "relicforge_lounge_from",
            "RelicforgeStacksCame", "relicforge_pills", "relicforge_suture_at");
    /** Kept, by start (keys built from a prefix). */
    public static final List<String> KEEP_PREFIXES = List.of("relicforge_resist_grace_");

    /** Relicforge keys that don't start with "relic" but are a player's. */
    public static final Set<String> NAMED = Set.of("ArchivistHand");

    /**
     * String constants in those files that are not a player's key at all: keys on creatures, items and blocks, sub-keys
     * inside a compound, saved-data names and lang keys. Only the source test reads this.
     */
    public static final Set<String> NOT_PLAYER = Set.of(
            "RelicforgeCorpseBorn", "corpse", "relicforge_corpse_purge", "relicforge_vault_guardian", "relicforge_watch", "relicforge_flyman", "relicforge_clerk", "relicforge_pipefitter", "relicforge_pipefitter_door", "relicforge_weaver", "relicforge_weaver_home", "relicforge_diver", "relicforge_diver_home", "relicforge_prototype", "relicforge_prototype_plates", "relicforge_works_clerk", "relicforge_works_clerk_home", "relicforge_filed_away", "relicforge_drawer_runner", "relicforge_drawer_lived",
            ":ground", "relicforge_clue_frame", "_blight_hives", "_blight_holds", "_ledger", "ledger.relicforge.source.board",
            "apo_essence", "relicforge_blightkin", "apo_lean", "apo_paid", "apo_run", "apo_to", "apo_committed", "apo_next_foe", "bar", "op", "double_or_nothing", "flesh:", "worn:",
            "home:", "lens_wear", "writ", "relicforge.element.",
            "RelicBossSealed", "RelicforgeApotheosis", "RelicforgeBolt", "RelicforgeBoltSpares", "RelicforgeBudgetHome",
            "RelicforgeBuilder", "RelicforgeGrave", "RelicforgeGuardian", "RelicforgeKept", "RelicforgeKillShare",
            "RelicforgeKillSpent", "RelicforgeLook", "RelicforgeOffered", "RelicforgePacify", "RelicforgePatronFed",
            "RelicforgePuppet", "RelicforgeReflection", "RelicforgeRisen", "RelicforgeSoldier", "RelicforgeSummon",
            "RelicforgeSummonedThing", "RelicforgeSundryUsed", "RelicforgeTaunt", "relicforge:spawner_born",
            "relicforge_annex_hunter", "relicforge_annex_screeched", "relicforge_annex_site", "relicforge_annex_site_cell",
            "relicforge_archivist_fight", "relicforge_aura_still", "relicforge_blight", "relicforge_blight_armed",
            "relicforge_blight_bud", "relicforge_blight_cells", "relicforge_blight_choir", "relicforge_blight_exposure",
            "relicforge_blight_floor", "relicforge_blight_form", "relicforge_blight_held", "relicforge_blight_home", "relicforge_blight_lull",
            "relicforge_blight_split", "relicforge_blight_stuck", "relicforge_blight_taken", "relicforge_breath",
            "relicforge_chunk_budget", "relicforge_dock_epoch", "relicforge_line_part", "relicforge_line_unit", "relicforge_lost_and_found", "relicforge_lost_owner", "relicforge_death_drop", "relicforge_fight", "relicforge_heads_let_go",
            "relicforge_incinerator", "relicforge_knot", "relicforge_lent_saddle", "relicforge_mob_level",
            "relicforge_offerings", "relicforge_offerings_looked", "relicforge_overtime_shift", "relicforge_tear",
            "relicforge_warband_fallen", "relicforge_open_until",
            "relicforge_badge_clue", "relicforge_badge_roll", "relicforge_badge_glyphs", "relicforge_horde",
            "_city_sites", "groundzero_table", "workshop_empty",
            "relicforge_bloom", "relicforge_bloom_turning", "relicforge_bloom_turned", "_bloom_players",
            "relicforge_bloom_cry", "relicforge_curtain_rustle", "_bloom_dressing", "relicforge_snare_held",
            "relicforge_keep");   // horde W4: an entity tag on a test-spawned Bloomed (the horde leaves it be), never a player's

    private static final Map<String, WipeSection> SORTED = new HashMap<>();

    private static void put(WipeSection s, String... keys) {
        for (String k : keys) SORTED.put(k, s);
    }

    static {
        put(WipeSection.LEVEL, "relicforge_boss_run", "relicforge_boss_paid");
        put(WipeSection.LEAF, "relicforge_hunt");
        put(WipeSection.RELICS, "relicforge_transcend_deeds");
        put(WipeSection.LEDGER, "relicforge_ledger_quarry", "relicforge_ledger_incursion", "relicforge_gauges_read",
                "relicforge_warden_shards");
        put(WipeSection.KNOWLEDGE, "ArchivistHand", "RelicforgeAlloys", "RelicforgeReagentsUsed", "RelicforgeSundriesSeen", "RelicforgeGlyphsCut",
                "relicforge:brewed", "relicforge_brews", "relicforge_encroachment_found", "relicforge_runes_drawn",
                "relicforge_forgings", "relicforge_resonant_stations", "relicforge_index_specimens",
                "relicforge_casebook", "relicforge_casebook_given", "relicforge_casebook_filed", "relicforge_canon", "relicforge_canon_roll",
                "relicforge_canon_page", "relicforge_service_pins", "RelicforgeHouseLeafShift", "relicforge_index_ready");
        put(WipeSection.BACKROOMS, "relicforge_lounge_bought", "relicforge_habits", "relicforge_first_hit", "relicforge_adapt", "relicforge_overtime",
                "RelicforgeBackroomsBody", "RelicforgeBackroomsBodies");
        put(WipeSection.RITES, "relicforge.scrying", "RelicCovenant", "RelicCovenantAt", "RelicCovenantOut", "RelicforgeSpirit",
                "RelicforgeTrialMark", "relicforge_covenant_pending", "RelicDreams", "RelicDreamt", "RelicDreamVisit",
                "relicforge_dream_fear", "RelicFortune", "RelicforgeWishboneReady", "RelicGlass", "RelicOssuary", "RelicPact",
                "RelicPhoenix", "RelicforgeAshen", "RelicRitual", "relicforge_great_rites", "RelicSeals", "RelicShadowHold",
                "RelicforgeShade", "RelicforgeShadowBound", "RelicSpirit", "RelicSpiritCut", "RelicTroupe", "RelicWarband",
                "RelicforgeRations", "RelicforgeRunes", "RelicforgeUndying", "relicforge_calamity_rest", "relicforge_biomass",
                "relicforge_shapes", "relicforge_dive_log", "relicforge_figures", "relicforge_reflection_rest", "relicforge_ascended", "relicforge_font_motes");
    }

    /** Whether a key in a player's data is Relicforge's for a wipe to look at. */
    public static boolean ours(String key) {
        return key.toLowerCase(Locale.ROOT).startsWith("relic") || NAMED.contains(key);
    }

    /** Whether a wipe leaves this key alone. */
    public static boolean kept(String key) {
        if (KEEP.contains(key)) return true;
        for (String p : KEEP_PREFIXES) if (key.startsWith(p)) return true;
        return false;
    }

    /** The section a player key goes with, or null when it's kept or not Relicforge's. */
    public static WipeSection section(String key) {
        if (!ours(key) || kept(key)) return null;
        return SORTED.getOrDefault(key, WipeSection.RITES);
    }

    /** Whether this key (a constant's value, possibly a prefix built from the mod id) has been sorted somewhere. */
    public static boolean known(String constant) {
        String k = constant.startsWith(".") || constant.startsWith(":") || constant.startsWith("_") ? "relicforge" + constant : constant;
        return NOT_PLAYER.contains(constant) || SORTED.containsKey(k) || kept(k) || NAMED.contains(k);
    }
}
