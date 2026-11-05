package com.jams.relicforge.core.journey;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The journey log's first-touch steps (finding 1 of the 2026-11-03 progression review), in the order the funnel report
 * lists them, roughly the order a player meets them. Each step is recorded once per player, the first time it happens.
 *
 * <p>Most steps are already watched by a Relic Forge advancement, so the log listens to advancements earned rather than
 * hooking every system twice. Arriving in a dimension covers the places (Backrooms levels, the Annex, the Plenum, the
 * Interstice, the Research Floor); a few direct calls cover what no advancement sees (the guide opened, a writ cut, a
 * Breach opened). The advancement each step names is also how a player who got there before the log was switched on is
 * filled in at their next login (marked {@code pre}, and left out of the hours medians).
 */
public final class JourneySteps {
    private JourneySteps() {}

    /**
     * A step: its id in the log, the report's name for it, and the advancements (relicforge paths) that fill it in for
     * a player who got there before the log was on. Most of those also mark it live; a few only stand in for it.
     */
    public record Step(String id, String label, List<String> advancements) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static final Map<String, Step> BY_ID = new HashMap<>();
    private static final Map<String, String> BY_ADVANCEMENT = new HashMap<>();
    private static final Map<String, List<String>> BY_DIMENSION = new HashMap<>();

    /** Backrooms levels by their dimension path, in descent order (the Lobby is relicforge:backrooms). */
    private static final String[][] LEVELS = {
            {"lobby", "Lobby", "backrooms"}, {"parkade", "Parkade", "parkade"}, {"boiler_rooms", "Boiler Rooms", "boiler_rooms"},
            {"pool_rooms", "Pool Rooms", "pool_rooms"}, {"abyss", "Abyss", "abyss"}, {"mall", "Mall", "mall"},
            {"hotel", "Hotel", "hotel"}, {"school", "School", "school"}, {"library", "Library", "library"},
            {"off_plan", "Off-Plan floors", "off_plan"}};

    /** Department Heads: advancement name, report name. */
    private static final String[][] HEADS = {
            {"custodian", "Custodian (Lobby)"}, {"attendant", "Attendant (Parkade)"}, {"foreman", "Foreman (Boiler Rooms)"},
            {"lifeguard", "Lifeguard (Pool Rooms)"}, {"floorwalker", "Floorwalker (Mall)"}, {"night_manager", "Night Manager (Hotel)"},
            {"principal", "Principal (School)"}, {"under_archivist", "Under-Archivist (Library)"}};

    static {
        step("first_cast", "First relic cast", "relics/cast");
        step("guide", "Opened the Smith's Guide");
        step("torn_page", "Read a torn page");
        step("hearth", "Got a Hearth", "main/hearth");
        // Forged at the Hearth (a direct call): main/artifact is any artifact in hand, a chest's too, so it only fills in.
        step("forge", "Forged an artifact");
        backfill("forge", "main/artifact");
        step("pocket", "Opened the Sub-space Pocket", "workshop/pocket");
        step("level_10", "Level 10", "relics/level_10");
        step("athanor", "Built an Athanor", "main/athanor");
        step("keystone", "Carved a Runeworks keystone", "main/runeworks");
        step("writ", "Cut a writ");
        step("emblem", "Bound an emblem", "main/emblem");
        step("sundry", "Used a sundry");   // audit 2026-11-04 finding 9: the newer layers
        step("backrooms", "Entered the Backrooms", "main/backrooms");
        dimension("backrooms", "relicforge:backrooms");
        for (String[] l : LEVELS) {
            String id = "level_" + l[0];
            // The Lobby has no level advancement of its own (main/backrooms is it); the Abyss's is main/abyss.
            String adv = l[0].equals("lobby") ? "main/backrooms" : l[0].equals("abyss") ? "main/abyss" : l[0].equals("off_plan") ? null : "personnel/level_" + l[0];
            if (adv == null) step(id, "Backrooms: " + l[1]);
            else step(id, "Backrooms: " + l[1], adv);
            dimension(id, "relicforge:" + l[2]);
        }
        for (String[] h : HEADS) step("head_" + h[0], "Killed the " + h[1], "personnel/head_" + h[0]);
        step("head_leviathan", "Killed the Leviathan (Abyss)", "main/leviathan");
        step("casebook", "Filed a first Casebook card");
        step("seal_answer", "Answered one of a seal's Facts");
        step("seal_opened", "Was there when a seal gave way", "incidents/research_door", "incidents/off_plan_door", "incidents/staff_lounge", "incidents/sky_hatch", "incidents/breach_word", "incidents/archivist_name", "incidents/head_weakness", "incidents/thin_place", "incidents/canon_recipe", "incidents/unwritten_glyphs", "incidents/named_alloy", "incidents/hidden_brew", "incidents/the_author", "incidents/hive_cell",
                "incidents/vault_dome", "incidents/vault_renovation", "incidents/vault_blind_main", "incidents/vault_knot", "incidents/vault_bathysphere",
                "incidents/vault_line", "incidents/vault_cell_zero", "incidents/vault_drawer");
        step("vault_filed", "Filed a Vault's suite at its Index Cabinet", "incidents/filed");
        step("level_20", "Level 20", "relics/level_20");
        step("hive_work", "Broke a Hive's Work", "main/works");
        step("hive_broken", "Destroyed a whole Hive", "ledger/hive_cleared");
        step("hold", "Went down into a Hold", "main/hold");
        step("hegemon", "Killed a Hegemon", "main/hegemon");
        step("plenum", "Entered the Plenum (Nether)", "plenum/root");
        dimension("plenum", "minecraft:the_nether");
        step("level_30", "Level 30", "relics/level_30");
        step("breach", "Opened a Breach");
        backfill("breach", "main/annex");
        step("annex", "Entered the Annex", "main/annex");
        dimension("annex", "relicforge:annex");
        step("interstice", "Entered the Interstice (End)", "interstice/root");
        dimension("interstice", "minecraft:the_end");
        step("research_floor", "Reached the Research Floor");
        dimension("research_floor", "relicforge:research_floor");
        step("level_40", "Level 40", "relics/level_40");
        step("level_50", "Level 50", "relics/level_50");
        step("level_60", "Level 60", "relics/level_60");
        step("new_leaf", "Turned over a New Leaf", "relics/new_leaf");
        step("margin", "Wrote in the Margin");
        step("illumination", "Cleared an Illumination trial");
    }

    private static void step(String id, String label, String... advancements) {
        if (BY_ID.containsKey(id)) throw new IllegalStateException("duplicate journey step " + id);
        Step s = new Step(id, label, List.of(advancements));
        STEPS.add(s);
        BY_ID.put(id, s);
        for (String a : advancements) BY_ADVANCEMENT.put(a, id);
    }

    /** An advancement that only stands in for a step at login, for time before the log (never marks it live). */
    private static void backfill(String id, String advancement) {
        Step s = BY_ID.get(id);
        List<String> l = new ArrayList<>(s.advancements());
        l.add(advancement);
        Step t = new Step(id, s.label(), List.copyOf(l));
        STEPS.set(STEPS.indexOf(s), t);
        BY_ID.put(id, t);
    }

    private static void dimension(String id, String dimension) {
        BY_DIMENSION.computeIfAbsent(dimension, k -> new ArrayList<>()).add(id);
    }

    /** Every step, in funnel order. */
    public static List<Step> all() {
        return Collections.unmodifiableList(STEPS);
    }

    /** The step, or null for an unknown id. */
    public static Step of(String id) {
        return BY_ID.get(id);
    }

    /** The step a Relic Forge advancement (its path, e.g. {@code relics/cast}) marks, or null. */
    public static String forAdvancement(String path) {
        return BY_ADVANCEMENT.get(path);
    }

    /** The steps arriving in a dimension (its full id, e.g. {@code relicforge:parkade}) marks; empty for most. */
    public static List<String> forDimension(String dimension) {
        List<String> l = BY_DIMENSION.get(dimension);
        return l == null ? List.of() : l;
    }
}
