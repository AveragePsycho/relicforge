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
                    "fixture:carpet_mantle", Moves.DAMP, "fixture:ceiling_cables", Moves.HUM, "head:crt_head", Moves.REPLY_ALL,
                    "legs:swivel", Moves.NOCLIP),
            Moves.REARRANGE,
            // What each stage pulls off the room, in order, and the part it becomes.
            List.of("fixture:troffer_carapace", "fixture:cubicle_pauldron", "fixture:ceiling_cables", "fixture:carpet_mantle"),
            "relicforge:ceiling_tile_scrap", "the Custodian of Floor %s");

    /** The Lobby's level moves (design 3.1; rf724 Reply All, its CRT head's: the office doors open and lesser ones step out). */
    public static final class Moves {
        private Moves() {}

        public static final String REARRANGE = "rearrange", LIGHTS_OUT = "lights_out", DAMP = "damp", HUM = "hum", NOCLIP = "noclip",
                REPLY_ALL = "reply_all";
    }

    /**
     * rf282: the Pool Rooms' Lifeguard (design 3.4), grown into its lifeguard chair; a springboard for a jaw or a drain
     * for a face instead. Section 5's numbers: 340 health, the Mutant's attack, Rare relics.
     */
    public static final BossSheet POOL_ROOMS = new BossSheet("pool_rooms", "lifeguard", "relicforge:pool_rooms", 340, 1.0, Rarity.RARE, 3,
            List.of("legs:lifeguard_chair", "head:springboard_jaw", "head:drain_face"),
            List.of("legs:lifeguard_chair", "head:springboard_jaw", "head:drain_face", "fixture:tile_hide", "fixture:pool_light_eyes",
                    "fixture:lane_ropes", "fixture:gills", "fixture:rescue_float", "fixture:high_board", "fixture:lounger_cage"),
            Map.ofEntries(Map.entry("legs:lifeguard_chair", PoolMoves.WHISTLE), Map.entry("head:springboard_jaw", PoolMoves.BELLY_FLOP),
                    Map.entry("head:drain_face", PoolMoves.UNDERTOW), Map.entry("fixture:tile_hide", PoolMoves.BELLY_FLOP),
                    Map.entry("fixture:pool_light_eyes", PoolMoves.QUIET), Map.entry("fixture:lane_ropes", PoolMoves.LANE_ROPE),
                    Map.entry("fixture:gills", PoolMoves.QUIET), Map.entry("fixture:rescue_float", PoolMoves.WHISTLE),
                    Map.entry("fixture:high_board", PoolMoves.BELLY_FLOP), Map.entry("fixture:lounger_cage", PoolMoves.LANE_ROPE)),
            PoolMoves.UNDERTOW,
            // The walls' tiles, the high board, the loungers, then the lights (the water goes dark).
            List.of("fixture:tile_hide", "fixture:high_board", "fixture:lounger_cage", "fixture:pool_light_eyes"),
            "relicforge:lane_rope_float", "the Lifeguard of Lane %s");

    /** The Pool Rooms' level moves (design 3.4). */
    public static final class PoolMoves {
        private PoolMoves() {}

        public static final String UNDERTOW = "undertow", WHISTLE = "whistle", LANE_ROPE = "lane_rope", BELLY_FLOP = "belly_flop",
                QUIET = "quiet";
    }

    /**
     * rf282: the Parkade's Attendant (design 3.2), on the roof deck. Health and attack from section 5; Rare relics. Its
     * car is the crown it mostly wears (listed twice), and the car comes with the hand-legs it's carried on. The three
     * crowns are only ever crowns (not among the parts): the car rides a crawler's back, the booth a biped's chest, the
     * coil a back, so no two of them go on one body.
     */
    public static final BossSheet PARKADE = new BossSheet("parkade", "attendant", "relicforge:parkade", 340, 1.0, Rarity.RARE, 3,
            List.of("fixture:car_shell+legs:hand_feet", "fixture:car_shell+legs:hand_feet", "fixture:ticket_booth", "fixture:ramp_coil"),
            List.of("fixture:headlight_eyes", "fixture:barrier_arm", "fixture:sodium_lure", "fixture:payment_machine",
                    "fixture:car_doors", "legs:hand_feet"),
            Map.of("fixture:car_shell", ParkadeMoves.EXHAUST, "fixture:ticket_booth", ParkadeMoves.PAY_AND_DISPLAY,
                    "fixture:ramp_coil", ParkadeMoves.EXHAUST, "fixture:headlight_eyes", ParkadeMoves.HIGH_BEAMS,
                    "fixture:barrier_arm", ParkadeMoves.BARRIER, "fixture:sodium_lure", ParkadeMoves.CAR_ALARM,
                    "fixture:payment_machine", ParkadeMoves.PAY_AND_DISPLAY, "fixture:car_doors", ParkadeMoves.BARRIER),
            ParkadeMoves.HIGH_BEAMS,
            // Whole cars first (the bays go empty), then a lamp, then the ticket booth.
            List.of("fixture:car_doors", "fixture:sodium_lure", "fixture:ticket_booth"),
            "relicforge:headlight_lens", "the Attendant of Bay %s");

    /** The Parkade's level moves (design 3.2). */
    public static final class ParkadeMoves {
        private ParkadeMoves() {}

        public static final String HIGH_BEAMS = "high_beams", BARRIER = "barrier", PAY_AND_DISPLAY = "pay_and_display",
                CAR_ALARM = "car_alarm", EXHAUST = "exhaust";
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

    /**
     * rf289: the Hotel's Night Manager (design 3.6), tall and stooping in a velvet tailcoat. Its crowns: a guest door for
     * a chest with the lit room in miniature behind it, wall sconces on brass arms (Jams's revision, no chandelier), or a
     * luggage cart for a body with its legs folded under (the cart's legs and its frame come together). Section 5's
     * numbers: 420 health, attack x1.1, Rare relics, 4 parts and 4 moves to start.
     */
    public static final BossSheet HOTEL = new BossSheet("hotel", "night_manager", "relicforge:hotel", 420, 1.1, Rarity.RARE, 4,
            List.of("fixture:door_chest", "fixture:brass_sconces", "legs:luggage_cart+fixture:cart_frame"),
            List.of("fixture:brass_sconces", "head:dumbwaiter_head", "fixture:key_fobs", "fixture:dnd_card", "fixture:service_bell",
                    "fixture:guest_doors"),
            Map.of("fixture:door_chest", HotelMoves.CHECK_OUT, "legs:luggage_cart", HotelMoves.CHECK_OUT,
                    "fixture:cart_frame", HotelMoves.CHECK_OUT, "fixture:guest_doors", HotelMoves.CHECK_OUT,
                    "fixture:brass_sconces", HotelMoves.LIGHTS_DOWN, "head:dumbwaiter_head", HotelMoves.WAKE_UP_CALL,
                    "fixture:service_bell", HotelMoves.WAKE_UP_CALL, "fixture:key_fobs", HotelMoves.DO_NOT_DISTURB,
                    "fixture:dnd_card", HotelMoves.DO_NOT_DISTURB),
            HotelMoves.ROOM_SERVICE,
            // The doors off their frames, the chandeliers, then the reception desk (its bell, then its keys).
            List.of("fixture:guest_doors", "fixture:brass_sconces", "fixture:service_bell", "fixture:key_fobs"),
            "relicforge:hotel_room_key", "the Night Manager of Room %s");

    /** The Hotel's level moves (design 3.6). */
    public static final class HotelMoves {
        private HotelMoves() {}

        public static final String ROOM_SERVICE = "room_service", DO_NOT_DISTURB = "do_not_disturb", CHECK_OUT = "check_out",
                WAKE_UP_CALL = "wake_up_call", LIGHTS_DOWN = "lights_down";
    }

    /**
     * rf289: the Mall's Floorwalker (design 3.5, Jams's revised look): a pale knot of arms hung head-down from a ceiling
     * track, a shutter on its chest and a mannequin's blank head, working mannequins on strings ({@link Puppets}). Every
     * crown is the knot (its arms, its shutter, its head, its mannequin skin) on one of three tracks: a ceiling trolley
     * (listed twice, the default), an escalator's handrail down its back, or a shop sign it hangs from. Section 5's
     * numbers: 420 health, the Mutant's attack x1.1, Rare relics, four moves at the start.
     */
    public static final BossSheet MALL = new BossSheet("mall", "floorwalker", "relicforge:mall", 420, 1.1, Rarity.RARE, 4,
            List.of("legs:trolley_hangers+" + MallMoves.KNOT, "legs:trolley_hangers+" + MallMoves.KNOT,
                    "fixture:escalator_spine+" + MallMoves.KNOT, "fixture:hung_sign+" + MallMoves.KNOT),
            List.of("fixture:price_gun", "fixture:escalator_spine", "fixture:hung_sign"),
            Map.of("legs:trolley_hangers", MallMoves.ESCALATOR, "fixture:escalator_spine", MallMoves.ESCALATOR,
                    "fixture:hung_sign", MallMoves.MARK_DOWN, "fixture:price_gun", MallMoves.MARK_DOWN,
                    "fixture:shutter_chest", MallMoves.CLOSING_TIME, "fixture:shutter_cape", MallMoves.CLOSING_TIME,
                    "head:mannequin_head", MallMoves.CLEARANCE, "fixture:arm_knot", MallMoves.DISPLAY,
                    "fixture:mannequin_limbs", MallMoves.DISPLAY),
            MallMoves.DISPLAY,
            // The shops' mannequins (the shops empty out and it gets more puppets), the shutters, then a shop sign.
            List.of("fixture:mannequin_limbs", "fixture:shutter_cape", "fixture:hung_sign", "fixture:price_gun"),
            "relicforge:mannequin_hand", "the Floorwalker of Unit %s");

    /** The Mall's level moves (design 3.5). */
    public static final class MallMoves {
        private MallMoves() {}

        public static final String DISPLAY = "display", CLOSING_TIME = "closing_time", CLEARANCE = "clearance",
                ESCALATOR = "escalator", MARK_DOWN = "mark_down";
        /** What every crown brings with its track: the shutter on its chest, the mannequin's head, the knot of arms, the pale skin. */
        static final String KNOT = "fixture:shutter_chest+head:mannequin_head+fixture:arm_knot+skin:mannequin";
    }

    /**
     * rf291: the Library's Archivist (design 3.8, Jams's revised look): stooped over its own shelves on ladder legs, one
     * tall bookcase for a body with two catalogue drawers pulled out as toothed mouths, a banker's lamp on its crown and
     * lamp-lens eyes, a ruff of pages, a finger to its lips and an open book in the other hand. Every crown brings that
     * look (the head, the ruff, the book); the crowns are the bookcase with its ladders (listed twice, the default), the
     * ladders alone, or a card catalogue for a body. It hunts by sound (entity.boss.LibraryRoom, {@link Hearing}).
     * Section 5's numbers: 500 health, the Mutant's attack x1.2, Rare relics, four moves at the start.
     */
    public static final BossSheet LIBRARY = new BossSheet("library", "archivist", "relicforge:library", 500, 1.2, Rarity.RARE, 4,
            List.of("fixture:bookcase_torso+legs:ladder_legs+" + LibraryMoves.LOOK, "fixture:bookcase_torso+legs:ladder_legs+" + LibraryMoves.LOOK,
                    "legs:ladder_legs+" + LibraryMoves.LOOK, "fixture:card_catalogue+" + LibraryMoves.LOOK),
            List.of("fixture:card_catalogue", "fixture:fallen_shelves", "fixture:reading_lamps", "fixture:date_stamp"),
            Map.of("fixture:bookcase_torso", LibraryMoves.AVALANCHE, "legs:ladder_legs", LibraryMoves.AVALANCHE,
                    "fixture:fallen_shelves", LibraryMoves.AVALANCHE, "fixture:card_catalogue", LibraryMoves.CARD_FAN,
                    "fixture:page_ruff", LibraryMoves.CARD_FAN, "head:lamp_head", LibraryMoves.REWRITE,
                    "fixture:reading_lamps", LibraryMoves.REWRITE, "fixture:open_book", LibraryMoves.OVERDUE,
                    "fixture:date_stamp", LibraryMoves.OVERDUE),
            LibraryMoves.SHUSH,
            // The bookcases (the aisles open up), the reading lamps (the hall goes darker), then the card catalogue (the
            // reading tables' drawers).
            List.of("fixture:fallen_shelves", "fixture:reading_lamps", "fixture:card_catalogue", "fixture:date_stamp"),
            "relicforge:library_card", "the Under-Archivist of Stack %s");

    /** The Library's level moves (design 3.8). */
    public static final class LibraryMoves {
        private LibraryMoves() {}

        public static final String SHUSH = "shush", CARD_FAN = "card_fan", AVALANCHE = "avalanche", OVERDUE = "overdue",
                REWRITE = "rewrite";
        /** What every crown brings: the lamp head with its finger to its lips, the ruff of pages, the open book. */
        static final String LOOK = "head:lamp_head+fixture:page_ruff+fixture:open_book";
    }

    /**
     * rf291: the School's Principal (design 3.7), hunched or upright and broad, built of the school. Its crowns: a bank of
     * lockers for a torso, their doors banging open and shut as it breathes and eyes inside (it needs a biped's chest); a
     * PA horn for a head; a chalkboard on its back. Section 5's numbers: 500 health, attack x1.2, Rare relics, 4 parts and
     * 4 moves to start.
     */
    public static final BossSheet SCHOOL = new BossSheet("school", "principal", "relicforge:school", 500, 1.2, Rarity.RARE, 4,
            List.of("fixture:locker_bank", "head:pa_horn", "fixture:chalkboard_back"),
            List.of("fixture:locker_bank", "head:pa_horn", "fixture:chalkboard_back", "legs:desk_legs", "fixture:hand_bell",
                    "fixture:chair_stack"),
            Map.of("fixture:locker_bank", SchoolMoves.DETENTION, "fixture:locker_stack", SchoolMoves.DETENTION,
                    "head:pa_horn", SchoolMoves.ROLL_CALL, "fixture:scoreboard", SchoolMoves.ROLL_CALL,
                    "fixture:chalkboard_back", SchoolMoves.POP_QUIZ, "legs:desk_legs", SchoolMoves.POP_QUIZ,
                    "fixture:chair_stack", SchoolMoves.DODGEBALL, "fixture:bleacher_spine", SchoolMoves.DODGEBALL,
                    "fixture:hand_bell", SchoolMoves.THE_BELL),
            SchoolMoves.THE_BELL,
            // The gym's lockers (bigger and louder), its bleachers, then the scoreboard (wired up as a second head).
            List.of("fixture:locker_stack", "fixture:bleacher_spine", "fixture:scoreboard", "fixture:chair_stack"),
            "relicforge:locker_key", "the Principal of Homeroom %s");

    /** The School's level moves (design 3.7). */
    public static final class SchoolMoves {
        private SchoolMoves() {}

        public static final String THE_BELL = "the_bell", DETENTION = "detention", DODGEBALL = "dodgeball", ROLL_CALL = "roll_call",
                POP_QUIZ = "pop_quiz";
    }

    /**
     * Abyss step 5: the Abyss's Leviathan (abyss-design.md section 5). It isn't a Facsimile wearing parts
     * (core.backrooms.boss.LeviathanBody rolls it), so only its numbers, origin, title and material count here: health
     * between a Department Head's and a Hegemon's, Rare relics of the Abyss.
     */
    public static final BossSheet ABYSS = new BossSheet("abyss", "leviathan", "relicforge:abyss", 720, 1.4, Rarity.RARE, 0,
            List.of("fixture:exit_lure"), List.of("fixture:exit_lure", "fixture:throat_lift", "fixture:fin_chandelier",
                    "fixture:screen_gill", "fixture:spine_pipes"), Map.of(), LeviathanMoves.LUNGE, List.of(),
            "relicforge:leviathan_baleen", "the Leviathan of Intake %s");

    /** The Leviathan's moves (design 5): the hunt's, the Sump's, and the swallow. */
    public static final class LeviathanMoves {
        private LeviathanMoves() {}

        public static final String LUNGE = "lunge", COIL = "coil", DIVE = "dive", CALL = "call", SUCTION = "suction",
                LIGHTS_OUT = "lights_out", TEAR = "tear", SWALLOW = "swallow";
        public static final java.util.List<String> ALL = java.util.List.of(LUNGE, COIL, DIVE, CALL, SUCTION, LIGHTS_OUT, TEAR, SWALLOW);
    }

    /**
     * Plan 3 (Jams 2026-10-31): the Research Floor's Head of Security, asleep in its cradle over the Security hall
     * (secret.Security wakes it). Not a Backrooms level's Head, so not in {@link #ALL} (no Requisition, no Fixtures piece,
     * no lair): {@link #of} finds it apart. A Mutant's body stripped to plating, a security head always, in lab white; its
     * crowns are what it mostly is: a blast shutter for a chest (listed twice, the default), a searchlight, or arc coils.
     * 560 health, attack x1.25, Rare relics, four parts and four moves to start. Its material is the Security Keycard
     * (which also wakes it early).
     */
    public static final BossSheet RESEARCH_FLOOR = new BossSheet("research_floor", "head_of_security", "relicforge:research_floor", 560, 1.25,
            Rarity.RARE, 4,
            List.of("head:security_head+skin:lab_white+fixture:blast_shutter", "head:security_head+skin:lab_white+fixture:blast_shutter",
                    "head:security_head+skin:lab_white+fixture:searchlight", "head:security_head+skin:lab_white+fixture:arc_coils"),
            List.of("fixture:blast_shutter", "fixture:searchlight", "fixture:arc_coils", "fixture:turret_pod", "fixture:alarm_beacon",
                    "legs:piston_leg", "arm:stun_baton"),
            Map.of("head:security_head", SecurityMoves.LOCKDOWN, "fixture:blast_shutter", SecurityMoves.LOCKDOWN,
                    "fixture:searchlight", SecurityMoves.SWEEP, "fixture:arc_coils", SecurityMoves.ARC, "arm:stun_baton", SecurityMoves.ARC,
                    "fixture:turret_pod", SecurityMoves.SUPPRESS, "fixture:alarm_beacon", SecurityMoves.DEPLOY,
                    "legs:piston_leg", SecurityMoves.DEPLOY),
            SecurityMoves.LOCKDOWN,
            // The hall's turrets (its iron), the alarm lamps, the floodlights, then the monitor screens.
            List.of("fixture:turret_pod", "fixture:alarm_beacon", "fixture:searchlight", "fixture:arc_coils"),
            "relicforge:security_keycard", "the Head of Security of Wing %s");

    /** The Head of Security's moves (plan 3). */
    public static final class SecurityMoves {
        private SecurityMoves() {}

        public static final String LOCKDOWN = "lockdown", SWEEP = "sweep", ARC = "arc", SUPPRESS = "suppress", DEPLOY = "deploy";
        public static final List<String> ALL = List.of(LOCKDOWN, SWEEP, ARC, SUPPRESS, DEPLOY);
    }

    /** Heads that aren't a Backrooms level's (plan 3: the Research Floor's), found by {@link #of} but kept out of {@link #ALL}. */
    public static final Map<String, BossSheet> OTHERS = Map.of("research_floor", RESEARCH_FLOOR);

    /** Every level's sheet, by level id (rf282: one per level as each is built). */
    public static final Map<String, BossSheet> ALL = Map.of(
            "lobby", LOBBY,
            "pool_rooms", POOL_ROOMS,
            "parkade", PARKADE,
            "boiler_rooms", BOILER,
            "hotel", HOTEL,   // rf289
            // rf289
            "mall", MALL,
            "library", LIBRARY,   // rf291
            "school", SCHOOL,   // rf291
            "abyss", ABYSS);   // Abyss step 5

    /** The level's sheet, or null if its boss isn't built yet. */
    public static BossSheet of(String level) {
        BossSheet s = ALL.get(level);
        return s != null ? s : OTHERS.get(level);
    }

    /**
     * The parts a boss rises with, from its seed: a crown, then others (no slot twice, so one head and one pair of
     * legs) until it has {@link #startParts} and at least that many moves counting its signature, or none are left.
     * rf282: a crown may bring parts with it, joined by "+" (the Attendant's car and the hand-legs that carry it); its
     * first part is the crown itself.
     */
    public List<String> startParts(long seed) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("boss_parts")));
        List<String> out = new ArrayList<>();
        for (String p : crowns.get(r.nextInt(crowns.size())).split("\\+")) if (canAdd(out, p)) out.add(p);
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
