package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Backrooms level's Department Head (rf279, backrooms/bosses/backrooms-bosses-design.md): what its boss is built
 * from, what it does with its room, what it carries and how hard it is. One sheet per level; step 1 has the Lobby's.
 *
 * <p>Parts are named {@code slot:id}: {@code fixture:...} goes on a free socket ({@code BodyGenerator.withFixture}),
 * {@code head:...} and {@code legs:...} replace the body's own. The first of {@link #crowns} a boss rolls is what it
 * mostly is; every part may carry one of the level's moves ({@link #partMoves}); {@link #signature} it always has.
 */
public record BossSheet(String level, String role, String origin, double health, double attackScale, Rarity relic,
                        int startParts, List<String> crowns, List<String> parts, Map<String, String> partMoves,
                        String signature, List<String> pulls, String material, String title) {

    /** The Lobby's Custodian (design 3.1). Health and attack from section 5; its relics Uncommon (question 83). */
    public static final BossSheet LOBBY = new BossSheet("lobby", "custodian", "relicforge:lobby", 240, 0.8, Rarity.UNCOMMON, 3,
            List.of("fixture:troffer_carapace", "fixture:cubicle_pauldron", "legs:swivel", "head:crt_head"),
            List.of("fixture:troffer_carapace", "fixture:cubicle_pauldron", "fixture:carpet_mantle", "fixture:ceiling_cables",
                    "head:crt_head", "legs:swivel"),
            Map.of("fixture:troffer_carapace", Moves.LIGHTS_OUT, "fixture:cubicle_pauldron", Moves.REARRANGE,
                    "fixture:carpet_mantle", Moves.DAMP, "fixture:ceiling_cables", Moves.NOCLIP, "head:crt_head", Moves.HUM,
                    "legs:swivel", Moves.NOCLIP),
            Moves.REARRANGE,
            // What each stage pulls off the room, in order, and the part it becomes.
            List.of("fixture:troffer_carapace", "fixture:cubicle_pauldron", "fixture:ceiling_cables", "fixture:carpet_mantle"),
            "relicforge:ceiling_tile_scrap", "the Custodian of Floor %s");

    /** The Lobby's level moves (design 3.1). */
    public static final class Moves {
        private Moves() {}

        public static final String REARRANGE = "rearrange", LIGHTS_OUT = "lights_out", DAMP = "damp", HUM = "hum", NOCLIP = "noclip";
    }

    /**
     * rf282: the Boiler Rooms' Foreman (design 3.3), the processing line stood up and walking. Section 5's numbers (340,
     * the Mutant's attack, Rare relics, 3 parts). Its crowns: a belt spine, a boiler belly, a press for a head.
     */
    public static final BossSheet BOILER = new BossSheet("boiler_rooms", "foreman", "relicforge:boiler_rooms", 340, 1.0, Rarity.RARE, 3,
            List.of("fixture:belt_spine", "fixture:boiler_belly", "head:press_head"),
            List.of("fixture:belt_spine", "fixture:boiler_belly", "head:press_head", "fixture:hooked_forms", "fixture:gauge_eyes",
                    "fixture:steam_pipes", "fixture:band_saw", "fixture:press_ram", "fixture:scald_vat"),
            Map.of("fixture:belt_spine", BoilerMoves.LINE_SPEED, "fixture:band_saw", BoilerMoves.LINE_SPEED,
                    "fixture:boiler_belly", BoilerMoves.PRESSURE, "fixture:gauge_eyes", BoilerMoves.PRESSURE,
                    "head:press_head", BoilerMoves.STAMP, "fixture:press_ram", BoilerMoves.STAMP,
                    "fixture:hooked_forms", BoilerMoves.BATCH, "fixture:steam_pipes", BoilerMoves.SCALD, "fixture:scald_vat", BoilerMoves.SCALD),
            BoilerMoves.LINE_SPEED,
            // Each stage takes belt sections off the lines, then the press, then a vat.
            List.of("fixture:belt_spine", "fixture:press_ram", "fixture:scald_vat", "fixture:hooked_forms", "fixture:steam_pipes"),
            "relicforge:pressure_gauge", "the Foreman of Line %s");

    /** The Boiler Rooms' level moves (design 3.3). Pressure is no move it starts: its gauges climb as it's hurt. */
    public static final class BoilerMoves {
        private BoilerMoves() {}

        public static final String LINE_SPEED = "line_speed", STAMP = "stamp", SCALD = "scald", BATCH = "batch", PRESSURE = "pressure";
    }

    /** Every level's sheet, by level id (rf281: one per level as each is built). */
    public static final Map<String, BossSheet> ALL = Map.of(
            "lobby", LOBBY,
            "boiler_rooms", BOILER);

    /** The level's sheet, or null if its boss isn't built yet. */
    public static BossSheet of(String level) {
        return ALL.get(level);
    }

    /**
     * The parts a boss rises with, from its seed: a crown, then others (no slot twice, so one head and one pair of
     * legs) until it has {@link #startParts} and at least that many moves counting its signature, or none are left.
     */
    public List<String> startParts(long seed) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("boss_parts")));
        List<String> out = new ArrayList<>();
        out.add(crowns.get(r.nextInt(crowns.size())));
        List<String> rest = new ArrayList<>(parts);
        for (int i = rest.size() - 1; i > 0; i--) java.util.Collections.swap(rest, i, r.nextInt(i + 1));
        for (String p : rest) {
            if (out.size() >= startParts && moves(out).size() >= startParts) break;
            if (canAdd(out, p) && !moves(out).contains(partMoves.get(p))) out.add(p);
        }
        for (String p : rest) {
            if (out.size() >= startParts) break;
            if (canAdd(out, p)) out.add(p);
        }
        return out;
    }

    /**
     * The part a stage takes from the room: the first of {@link #pulls} it hasn't got, else any fixture it hasn't (only
     * fixtures: a new head or legs would take the fixtures already on the old ones with them).
     */
    public String pull(List<String> has, int stage) {
        for (String p : pulls) if (canAdd(has, p) && slot(p).equals("fixture")) return p;
        for (String p : parts) if (canAdd(has, p) && slot(p).equals("fixture")) return p;
        return null;
    }

    /** Whether a part can go on a body that has {@code has}: not twice, and fixtures aside, one per slot. */
    public static boolean canAdd(List<String> has, String part) {
        if (has.contains(part)) return false;
        String slot = slot(part);
        if (slot.equals("fixture")) return true;
        for (String h : has) if (slot(h).equals(slot)) return false;
        return true;
    }

    /** The signature first, then each part's move, no repeats. */
    public Set<String> moves(List<String> has) {
        Set<String> out = new LinkedHashSet<>();
        out.add(signature);
        for (String p : has) {
            String m = partMoves.get(p);
            if (m != null) out.add(m);
        }
        return out;
    }

    /** The number in its title ("the Custodian of Floor 12"): 1 to 99, from the lair's seed. */
    public int titleNumber(long seed) {
        return 1 + new SeededRandom(Seeds.combine(seed, Seeds.ofString("boss_title"))).nextInt(99);
    }

    public static String slot(String part) {
        int i = part.indexOf(':');
        return i < 0 ? "fixture" : part.substring(0, i);
    }

    public static String id(String part) {
        int i = part.indexOf(':');
        return i < 0 ? part : part.substring(i + 1);
    }
}
